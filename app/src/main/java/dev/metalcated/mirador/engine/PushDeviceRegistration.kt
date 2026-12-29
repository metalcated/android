package dev.metalcated.mirador.engine

import dev.metalcated.mirador.core.PushServer

/**
 * Tells Mirador's push server this phone's FCM token (iOS: `registerPushDevice` with its APNs
 * token), through the engine's own client. Push is on once the build has Firebase's settings
 * ([dev.metalcated.mirador.background.PushConfig.available]). Network (the push server only).
 */
object PushDeviceRegistration {
    fun register(engine: MailEngine, server: PushServer, fcmToken: String) = engine.registerPushDeviceFcm(server, fcmToken)
}
