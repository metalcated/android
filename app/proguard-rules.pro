# The engine's bindings call into libmirador_ffi.so through JNA, which finds its classes,
# callbacks and structures by reflection: keep them as they are.
-keep class com.sun.jna.** { *; }
-keep class * implements com.sun.jna.** { *; }
-keep class dev.metalcated.mirador.core.** { *; }
-dontwarn java.awt.**
