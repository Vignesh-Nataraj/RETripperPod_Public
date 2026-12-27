package com.retripperpod.engine

import android.annotation.SuppressLint
import android.app.*
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.retripperpod.R
import com.retripperpod.ui.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

data class EngineState(val status: String = "Disconnected", val rpm: Int? = null, val active: Boolean = false)

object EngineSession {
    internal val mutable = MutableStateFlow(EngineState())
    val state: StateFlow<EngineState> = mutable
    fun connect(context: Context, address: String) {
        try {
            ContextCompat.startForegroundService(context, Intent(context, EngineService::class.java).putExtra("address", address))
        } catch (e: Exception) { mutable.value = EngineState(e.message ?: "Could not start engine diagnostics") }
    }
    fun disconnect(context: Context) {
        context.stopService(Intent(context, EngineService::class.java))
        mutable.value = EngineState()
    }
}

/** Connects only to a user-selected, already paired classic Bluetooth SPP ELM adapter. */
@SuppressLint("MissingPermission")
class EngineService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var socket: BluetoothSocket? = null
    private var job: Job? = null
    private val connectTimeout = Runnable { try { socket?.close() } catch (_: Exception) {} }
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        val address = intent?.getStringExtra("address") ?: run { stopSelf(); return START_NOT_STICKY }
        if (job?.isActive == true) return START_NOT_STICKY
        try {
            if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java)
                .createNotificationChannel(NotificationChannel(CHANNEL, "Engine diagnostics", NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(this, 41, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val stop = PendingIntent.getService(this, 42, Intent(this, EngineService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startForeground(1003, NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_ride_notification)
                .setContentTitle("Engine diagnostics").setContentText("Reading engine RPM from OBD adapter")
                .setContentIntent(open).setOngoing(true).addAction(0, "Disconnect", stop).build())
            EngineSession.mutable.value = EngineState("Connecting to adapter", active = true)
            job = scope.launch {
                try {
                    val adapter = (getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
                    val device = adapter.getRemoteDevice(address)
                    require(device.bondState == android.bluetooth.BluetoothDevice.BOND_BONDED) { "Pair the adapter in Android Bluetooth settings first." }
                    val link = device.createRfcommSocketToServiceRecord(SPP)
                    socket = link
                    ensureActive()
                    handler.postDelayed(connectTimeout, 20000)
                    try { link.connect() } finally { handler.removeCallbacks(connectTimeout) }
                    ensureActive()
                    val input = link.inputStream
                    val output = link.outputStream
                    suspend fun command(cmd: String, timeoutMs: Long): String {
                        output.write((cmd + "\r").toByteArray(Charsets.US_ASCII))
                        output.flush()
                        val end = android.os.SystemClock.elapsedRealtime() + timeoutMs
                        val response = StringBuilder()
                        while (android.os.SystemClock.elapsedRealtime() < end && response.length < 8192) {
                            ensureActive()
                            if (input.available() > 0) {
                                val b = input.read()
                                if (b < 0) error("Adapter disconnected")
                                if (b == '>'.code) return response.toString()
                                response.append(b.toChar())
                            } else delay(20)
                        }
                        error("Adapter response timed out")
                    }
                    // Adapter configuration and read-only diagnostics only.
                    for (cmd in listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATH0", "ATSP0")) {
                        val reply = command(cmd, 10000)
                        if (reply.contains("?")) error("Adapter does not support $cmd")
                    }
                    var missing = 0
                    var first = true
                    while (isActive) {
                        val response = command("010C", if (first) 25000 else 7000)
                        first = false
                        val rpm = ObdProtocol.rpm(response)
                        if (rpm == null) {
                            missing++
                            EngineSession.mutable.value = EngineState("Waiting for ECU RPM", active = true)
                            if (missing >= 3) error("No RPM response. Check bike compatibility and ignition.")
                        } else {
                            missing = 0
                            EngineSession.mutable.value = EngineState("Reading RPM", rpm, true)
                        }
                        delay(1000)
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (isActive) {
                        EngineSession.mutable.value = EngineState(e.message ?: "OBD connection failed")
                        stopSelf()
                    }
                } finally {
                    try { socket?.close() } catch (_: Exception) {}
                    socket = null
                }
            }
        } catch (e: Exception) {
            EngineSession.mutable.value = EngineState(e.message ?: "Could not start diagnostics")
            stopSelf()
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        handler.removeCallbacks(connectTimeout)
        scope.cancel()
        try { socket?.close() } catch (_: Exception) {}
        if (EngineSession.state.value.active) EngineSession.mutable.value = EngineState()
        stopForeground(true)
        super.onDestroy()
    }
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        private val SPP = UUID.fromString("00001101-0000-1000-8000-00805f9b34fb")
        private const val CHANNEL = "engine_diagnostics"
        private const val STOP = "com.retripperpod.STOP_ENGINE"
    }
}
