# RETripperPod ProGuard Rules

# Add project specific ProGuard rules here.

# Retain the Application class
-keep class com.retripperpod.RETripperPodApp { *; }

# Room
-keep class androidx.room.** { *; }

# Location services
-keep class com.google.android.gms.location.** { *; }

# Compose
-keep class androidx.compose.** { *; }

# Hilt
-keep class com.google.dagger.hilt.** { *; }
