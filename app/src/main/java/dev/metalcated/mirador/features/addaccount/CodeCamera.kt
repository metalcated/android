package dev.metalcated.mirador.features.addaccount

import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors
import kotlinx.coroutines.awaitCancellation

/**
 * What the back camera sees (the front one where there is no other), and the text of the QR
 * code in it, given to [saw] on the main thread for each picture that has one. It is read on
 * the phone; nothing is recorded or kept. Needs the camera's permission. [unavailable] when
 * the camera can't be opened.
 */
@Composable
fun CodeCamera(saw: (String) -> Unit, unavailable: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val currentSaw by rememberUpdatedState(saw)
    val currentUnavailable by rememberUpdatedState(unavailable)
    var request by remember { mutableStateOf<SurfaceRequest?>(null) }
    LaunchedEffect(owner) {
        val cameras = ProcessCameraProvider.awaitInstance(context)
        val main = ContextCompat.getMainExecutor(context)
        val thread = Executors.newSingleThreadExecutor()
        val picture = Preview.Builder().build().apply { setSurfaceProvider { request = it } }
        val codes = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(sharp).build())
            .build()
        codes.setAnalyzer(thread) { image ->
            image.use {
                val light = it.planes[0]
                val bytes = ByteArray(light.buffer.remaining()).also(light.buffer::get)
                codeIn(bytes, light.rowStride, it.width, it.height)?.let { text -> main.execute { currentSaw(text) } }
            }
        }
        try {
            val back = CameraSelector.DEFAULT_BACK_CAMERA
            cameras.bindToLifecycle(owner, if (cameras.hasCamera(back)) back else CameraSelector.DEFAULT_FRONT_CAMERA, picture, codes)
            awaitCancellation()
        } catch (_: IllegalArgumentException) {
            // No camera that can do both.
            currentUnavailable()
        } finally {
            cameras.unbind(picture, codes)
            codes.clearAnalyzer()
            thread.shutdown()
        }
    }
    request?.let { CameraXViewfinder(surfaceRequest = it, modifier = modifier) }
}

/** Sharp enough for a code across a room's length of desk, and quick to look through. */
private val sharp = ResolutionStrategy(android.util.Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)

/**
 * The text of the QR code in a picture, from how light each of its points is ([light], rows
 * [stride] bytes apart), or null.
 */
internal fun codeIn(light: ByteArray, stride: Int, width: Int, height: Int): String? {
    // The last row may end at its last point.
    val whole = if (light.size < stride * height) light.copyOf(stride * height) else light
    val source = PlanarYUVLuminanceSource(whole, stride, height, 0, 0, width, height, false)
    return try {
        QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: ReaderException) {
        null
    }
}
