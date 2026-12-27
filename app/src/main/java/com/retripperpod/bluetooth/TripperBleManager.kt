package com.retripperpod.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.ArrayDeque
import java.util.UUID

enum class PodPhase { IDLE, CONNECTING, DISCOVERING, ENTER_PIN, VERIFYING, CONNECTED, RECONNECTING, ERROR }
data class PodState(val phase: PodPhase = PodPhase.IDLE, val address: String? = null, val message: String = "", val retryable: Boolean = false)

/** Serializes GATT operations on the main looper. The pod's authorization reply gates CONNECTED. */
@SuppressLint("MissingPermission")
class TripperBleManager(context: Context) {
    private val app = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())
    private val prefs = app.getSharedPreferences("pod_connections", Context.MODE_PRIVATE)
    private val mutableState = MutableStateFlow(PodState())
    val state: StateFlow<PodState> = mutableState
    private var client: BluetoothGatt? = null
    private var server: BluetoothGattServer? = null
    private var characteristic: BluetoothGattCharacteristic? = null
    private var address: String? = null
    private var generation = 0
    private var awaitingWrite = false
    private val writes = ArrayDeque<ByteArray>()
    private var timeout: Runnable? = null
    private var lastNavigation: ByteArray? = null
    private var desiredDisplay: ByteArray? = null
    private var previewActive = false
    private var displayMode: String? = null
    private var displaySource: String? = null
    private val endPreview = Runnable { previewActive = false; renderDisplay() }
    private val keepalive = object : Runnable {
        override fun run() {
            if (mutableState.value.phase != PodPhase.CONNECTED) return
            // Screen packets refresh the pod watchdog. Ping at least every two
            // seconds when no screen is active.
            if (!awaitingWrite && writes.isEmpty()) {
                val nav = lastNavigation
                if (callAlert) {
                    if (++callTicks >= 2) { callTicks = 0; enqueue(frame(0x40, 0x05)) }
                } else if (nav != null) enqueue(nav)
                else if (++idleTicks >= 2) {
                    idleTicks = 0
                    enqueue(frame(0x03))
                }
            }
            handler.postDelayed(this, 1000)
        }
    }
    private var idleTicks = 0
    private var clockMode = false
    private var callAlert = false
    private var callTicks = 0
    private val diagnostics = ArrayDeque<String>()
    private fun record(message: String) {
        Log.d("RETripperBLE", message)
        if (diagnostics.size >= 80) diagnostics.removeFirst()
        diagnostics.addLast("${android.os.SystemClock.elapsedRealtime() / 1000}s $message")
    }
    fun diagnosticReport(): String = diagnostics.joinToString("\n")
    var nightMode: Boolean = false
        private set

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("01FF0100-BA5E-F4EE-5CA1-EB1E5E4B1CE0")
        val CHARACTERISTIC_UUID: UUID = UUID.fromString("01FF0101-BA5E-F4EE-5CA1-EB1E5E4B1CE0")
        private val CCCD = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        fun crc16(data: ByteArray): Int {
            var crc = 0xffff
            for (byte in data) {
                crc = crc xor ((byte.toInt() and 255) shl 8)
                repeat(8) { crc = if (crc and 0x8000 != 0) (crc shl 1) xor 0x1021 else crc shl 1; crc = crc and 0xffff }
            }
            return crc
        }
        fun frame(vararg bytes: Int): ByteArray {
            require(bytes.size <= 18)
            val result = ByteArray(20)
            bytes.forEachIndexed { i, value -> result[i] = value.toByte() }
            val crc = crc16(result.copyOfRange(0, 18))
            result[18] = (crc shr 8).toByte()
            result[19] = crc.toByte()
            return result
        }
    }

    private fun phase(phase: PodPhase, message: String = "", retryable: Boolean = false) {
        record("phase=$phase $message")
        mutableState.value = PodState(phase, address, message, retryable)
    }

    private fun deadline(ms: Long, message: String, retryable: Boolean = false) {
        timeout?.let(handler::removeCallbacks)
        timeout = Runnable { fail(message, retryable) }.also { handler.postDelayed(it, ms) }
    }

    private fun clearDeadline() {
        timeout?.let(handler::removeCallbacks)
        timeout = null
    }

    private fun closeLink() {
        generation++
        clearDeadline()
        clearWriteDeadline()
        handler.removeCallbacks(keepalive)
        lastNavigation = null
        desiredDisplay = null
        previewActive = false
        displayMode = null
        displaySource = null
        handler.removeCallbacks(endPreview)
        idleTicks = 0
        clockMode = false
        callAlert = false
        callTicks = 0
        writes.clear()
        awaitingWrite = false
        characteristic = null
        val old = client
        client = null
        try { old?.disconnect(); old?.close() } catch (_: Exception) {}
        try { server?.close() } catch (_: Exception) {}
        server = null
    }

    private fun fail(message: String, retryable: Boolean = false) {
        closeLink()
        phase(PodPhase.ERROR, message, retryable)
    }

    fun reportError(message: String) { fail(message) }
    fun waitingToReconnect(seconds: Long) {
        phase(PodPhase.RECONNECTING, "Connection lost. Retrying in ${seconds}s…")
    }

    fun getLastConnectedMac(): String? = prefs.getString("last_authorized", null)

    fun connect(device: BluetoothDevice) {
        closeLink()
        address = try { device.address } catch (_: SecurityException) { null }
        if (address == null) { fail("Bluetooth permission is required"); return }
        phase(PodPhase.CONNECTING, "Opening Bluetooth connection")
        deadline(20000, "Connection timed out. Check that the pod is on and nearby.", retryable = true)
        try {
            val manager = app.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
            // The reference implementation also exposes a GATT server for pod-originated writes.
            server = manager.openGattServer(app, serverCallback)
            val service = BluetoothGattService(SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY)
            service.addCharacteristic(BluetoothGattCharacteristic(CHARACTERISTIC_UUID,
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE or BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_READ or BluetoothGattCharacteristic.PERMISSION_WRITE))
            server?.addService(service)
            val attempt = generation
            handler.postDelayed({
                if (generation == attempt && mutableState.value.phase == PodPhase.CONNECTING) {
                    try {
                        client = device.connectGatt(app, false, callback, BluetoothDevice.TRANSPORT_LE)
                        if (client == null) fail("Unable to open Bluetooth connection")
                    } catch (e: Exception) { fail("Bluetooth connection failed: ${e.message ?: "permission unavailable"}") }
                }
            }, 200)
        } catch (e: Exception) { fail("Bluetooth connection failed: ${e.message ?: "permission unavailable"}") }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            handler.post {
                if (gatt !== client) return@post
                record("GATT connection status=$status state=$newState")
                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    phase(PodPhase.DISCOVERING, "Checking pod services")
                    try { if (!gatt.discoverServices()) fail("Service discovery could not start") } catch (_: Exception) { fail("Service discovery failed") }
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                    fail("Pod disconnected (Bluetooth status $status)", retryable = true)
                }
            }
        }
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            handler.post {
                if (gatt !== client) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) { fail("Service discovery failed ($status)"); return@post }
                val chr = gatt.getService(SERVICE_UUID)?.getCharacteristic(CHARACTERISTIC_UUID)
                if (chr == null) { fail("This device does not expose the Tripper service"); return@post }
                characteristic = chr
                val descriptor = chr.getDescriptor(CCCD)
                try {
                    if (descriptor != null) {
                        if (!gatt.setCharacteristicNotification(chr, true)) { fail("Could not enable pod notifications"); return@post }
                        val value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        val started = if (Build.VERSION.SDK_INT >= 33) {
                            gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS
                        } else {
                            descriptor.value = value
                            gatt.writeDescriptor(descriptor)
                        }
                        if (!started) fail("Could not subscribe to pod notifications")
                    } else handler.postDelayed({ if (gatt === client) beginAuthorization() }, 200)
                } catch (_: Exception) { fail("Could not subscribe to pod notifications") }
            }
        }
        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            handler.post {
                if (gatt !== client) return@post
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    handler.postDelayed({ if (gatt === client) beginAuthorization() }, 200)
                } else fail("Pod notification subscription failed ($status)")
            }
        }
        @Deprecated("Legacy Android callback")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) characteristic.value?.copyOf()?.let { bytes -> handler.post { if (gatt === client) receive(bytes) } }
        }
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            val bytes = value.copyOf()
            handler.post { if (gatt === client) receive(bytes) }
        }
        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            handler.post {
                if (gatt !== client) return@post
                awaitingWrite = false
                clearWriteDeadline()
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    record("GATT write status=$status")
                    fail("Pod write failed ($status). Check pod power and close other Tripper apps.",
                        retryable = mutableState.value.phase == PodPhase.CONNECTED && status != 3)
                } else flush()
            }
        }
    }

    private val serverCallback = object : BluetoothGattServerCallback() {
        override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic) {
            try { server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, ByteArray(0)) } catch (_: Exception) {}
        }
        override fun onCharacteristicWriteRequest(device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray) {
            try { if (responseNeeded) server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null) } catch (_: Exception) {}
            val bytes = value.copyOf()
            handler.post { if (device.address == address && client != null) receive(bytes) }
        }
    }

    private fun beginAuthorization() {
        if (mutableState.value.phase != PodPhase.DISCOVERING) return
        val known = prefs.getStringSet("authorized", emptySet()) ?: emptySet()
        if (address in known) {
            phase(PodPhase.VERIFYING, "Resuming previously authorized pod")
            clearDeadline()
            timeout = Runnable {
                if (mutableState.value.phase == PodPhase.VERIFYING) {
                    record("Resume timed out; requesting a fresh pairing code")
                    phase(PodPhase.ENTER_PIN, "Resume was not confirmed. Enter the code shown on the pod.")
                    deadline(120000, "Pairing timed out. Scan and try again.")
                    enqueue(frame(0x21, 0x01))
                }
            }.also { handler.postDelayed(it, 15000) }
            enqueue(frame(0x21, 0x00))
            val time = java.util.Calendar.getInstance()
            enqueue(frame(0x50, time.get(java.util.Calendar.HOUR_OF_DAY), time.get(java.util.Calendar.MINUTE)))
            enqueue(frame(0x03))
        } else {
            phase(PodPhase.ENTER_PIN, "Enter the six-digit code shown on the pod")
            deadline(120000, "Pairing timed out. Scan and try again.")
            enqueue(frame(0x21, 0x01))
        }
    }

    fun sendPin(pin: String) {
        if (mutableState.value.phase != PodPhase.ENTER_PIN || pin.length != 6 || pin.any { it !in '0'..'9' }) return
        phase(PodPhase.VERIFYING, "Waiting for the pod to verify the code")
        deadline(15000, "The pod did not verify the code. Try pairing again.")
        enqueue(frame(0x20, *pin.map { it.code }.toIntArray()))
    }

    private fun receive(bytes: ByteArray) {
        if (bytes.isEmpty()) return
        val first = bytes[0].toInt() and 255
        val current = mutableState.value.phase
        record("Pod RX opcode=0x${first.toString(16).padStart(2, '0')} length=${bytes.size}")
        if (first == 0x03 && bytes.size >= 3 && current == PodPhase.VERIFYING &&
            address in (prefs.getStringSet("authorized", emptySet()) ?: emptySet())) {
            // A previously authorized pod has answered the resume firmware ping.
            authorize()
        } else if (first == 0x20 && bytes.size >= 2 && (current == PodPhase.VERIFYING || current == PodPhase.ENTER_PIN)) {
            if (bytes[1] == 1.toByte()) authorize()
            else {
                phase(PodPhase.ENTER_PIN, "Code rejected. Check the code on the pod and try again.")
                deadline(120000, "Pairing timed out")
            }
        } else if (first == 0x21 && bytes.size >= 2 && bytes[1] == 1.toByte() && current != PodPhase.CONNECTED) {
            phase(PodPhase.ENTER_PIN, "Enter the code shown on the pod")
            deadline(120000, "Pairing timed out")
        } else if (first == 0x02 && current != PodPhase.CONNECTED) {
            fail("Pod rejected the command. Re-pair and try again.")
        }
    }

    private fun authorize() {
        val mac = address ?: return
        val known = (prefs.getStringSet("authorized", emptySet()) ?: emptySet()).toMutableSet()
        known.add(mac)
        prefs.edit().putStringSet("authorized", known).putString("last_authorized", mac).apply()
        clearDeadline()
        phase(PodPhase.CONNECTED, "Pod authorized")
        idleTicks = 0
        handler.removeCallbacks(keepalive)
        handler.postDelayed(keepalive, 1000)
        val time = java.util.Calendar.getInstance()
        enqueue(frame(0x50, time.get(java.util.Calendar.HOUR_OF_DAY), time.get(java.util.Calendar.MINUTE)))
    }

    private var writeDeadline: Runnable? = null
    private fun clearWriteDeadline() { writeDeadline?.let(handler::removeCallbacks); writeDeadline = null }
    private fun enqueue(bytes: ByteArray) {
        if (characteristic == null) return
        writes.addLast(bytes.copyOf())
        flush()
    }
    private fun flush() {
        val gatt = client ?: return
        val chr = characteristic ?: return
        if (awaitingWrite || writes.isEmpty()) return
        val bytes = writes.removeFirst()
        // Tripper reference clients use WRITE_TYPE_NO_RESPONSE. Some pods reject
        // acknowledged writes with GATT_WRITE_NOT_PERMITTED (3).
        val writeType = when {
            chr.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0 ->
                BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            chr.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0 ->
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            else -> { fail("Pod characteristic does not support writes"); return }
        }
        awaitingWrite = true
        try {
            val started = if (Build.VERSION.SDK_INT >= 33) {
                gatt.writeCharacteristic(chr, bytes, writeType) == BluetoothStatusCodes.SUCCESS
            } else {
                chr.writeType = writeType
                chr.value = bytes
                gatt.writeCharacteristic(chr)
            }
            if (!started) { awaitingWrite = false; fail("Bluetooth write could not start"); return }
            clearWriteDeadline()
            writeDeadline = Runnable { fail("Bluetooth write timed out") }.also { handler.postDelayed(it, 8000) }
        } catch (_: Exception) { awaitingWrite = false; fail("Bluetooth write failed") }
    }

    fun sendNavigation(bytes: ByteArray): Boolean {
        if (mutableState.value.phase != PodPhase.CONNECTED || bytes.size != 20) return false
        val oldIcon = lastNavigation?.get(2)
        if (oldIcon != bytes[2]) record("Pod screen icon=0x${(bytes[2].toInt() and 255).toString(16)}")
        lastNavigation = if (bytes[0] == 0x10.toByte() && bytes[2] != 0x1c.toByte()) bytes.copyOf() else null
        idleTicks = 0
        // Keep only the newest pending display frame while a GATT write is in flight.
        val pending = writes.iterator()
        while (pending.hasNext()) {
            val frame = pending.next()
            if (frame.isNotEmpty() && frame[0] == 0x10.toByte()) pending.remove()
        }
        enqueue(bytes)
        return true
    }
    /** Stop screen frames. Some pods drop the link after their screen watchdog
     * expires; the service reconnects and leaves the native clock undisturbed. */
    fun setClockMode(enabled: Boolean) {
        if (mutableState.value.phase != PodPhase.CONNECTED || clockMode == enabled) return
        clockMode = enabled
        idleTicks = 0
        if (enabled) {
            record("Stopping screen frames for native clock; pod may reconnect")
            lastNavigation = null
            val pending = writes.iterator()
            while (pending.hasNext()) {
                val bytes = pending.next()
                if (bytes.isNotEmpty() && bytes[0] == 0x10.toByte()) pending.remove()
            }
        }
    }
    fun applyDisplay(bytes: ByteArray?, mode: String, source: String) {
        if (displaySource != source) {
            record("Pod display source=$source")
            displaySource = source
        }
        val changed = displayMode != null && displayMode != mode
        if (changed) record("Pod display mode=$mode")
        displayMode = mode
        desiredDisplay = bytes?.copyOf()
        if (changed && previewActive) {
            handler.removeCallbacks(endPreview)
            previewActive = false
            lastNavigation = null
            if (bytes == null) clockMode = false
        }
        if (!previewActive) renderDisplay()
    }
    /** Reference call overlay command. Restore the latest desired screen when ringing stops. */
    fun setCallAlert(active: Boolean) {
        if (mutableState.value.phase != PodPhase.CONNECTED || callAlert == active) return
        callAlert = active
        callTicks = 0
        record("Pod call alert=$active")
        if (active) {
            val pending = writes.iterator()
            while (pending.hasNext()) if (pending.next().firstOrNull() == 0x10.toByte()) pending.remove()
            enqueue(frame(0x40, 0x05))
        } else {
            val pending = writes.iterator()
            while (pending.hasNext()) {
                val packet = pending.next()
                if (packet.size >= 2 && packet[0] == 0x40.toByte() && packet[1] == 0x05.toByte()) pending.remove()
            }
            lastNavigation = null
            renderDisplay()
        }
    }
    private fun renderDisplay() {
        if (mutableState.value.phase != PodPhase.CONNECTED || callAlert) return
        val frame = desiredDisplay
        if (frame == null) setClockMode(true)
        else {
            setClockMode(false)
            if (lastNavigation?.contentEquals(frame) != true) sendNavigation(frame)
        }
    }
    fun sendPreview(bytes: ByteArray): Boolean {
        if (mutableState.value.phase != PodPhase.CONNECTED || callAlert || bytes.size != 20) return false
        previewActive = true
        setClockMode(false)
        sendNavigation(bytes)
        handler.removeCallbacks(endPreview)
        handler.postDelayed(endPreview, 15000)
        return true
    }
    fun clearPreview() {
        handler.removeCallbacks(endPreview)
        previewActive = false
        // Force restoration even if the preview used the same mode as the desired display.
        lastNavigation = null
        if (desiredDisplay == null && mutableState.value.phase == PodPhase.CONNECTED) {
            clockMode = false
        }
        renderDisplay()
    }
    fun setNightMode(night: Boolean) { nightMode = night }
    fun forget() {
        prefs.edit().remove("last_authorized").remove("authorized").apply()
        disconnect()
    }
    fun disconnect() {
        clearWriteDeadline()
        closeLink()
        address = null
        phase(PodPhase.IDLE)
    }
    fun shutdown() { disconnect(); handler.removeCallbacksAndMessages(null) }
}

