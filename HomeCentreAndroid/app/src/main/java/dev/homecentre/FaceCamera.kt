package dev.homecentre

import android.os.SystemClock
import androidx.lifecycle.LifecycleOwner
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

@Composable
internal fun FaceCamera(enrolling: Member?, finish: (FaceResult) -> Unit) {
    val h = hub
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val view = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
        }
    }
    var guidance by remember { mutableStateOf("Starting the front camera…") }
    AndroidView({ view }, Modifier.fillMaxWidth().height(220.dp).clip(round).background(Color.Black))
    Text(guidance)
    LaunchedEffect(owner, view, enrolling) {
        finish(scanFrontCamera(h, owner, enrolling, view) { guidance = it })
    }
}

// Fast mode streams matches without closing the camera. The dashboard owns
// the session and cancels it when it leaves the foreground.
internal suspend fun scanFrontCamera(
    h: Hub,
    owner: LifecycleOwner,
    enrolling: Member? = null,
    view: PreviewView? = null,
    continuousMatch: ((FaceResult.Found) -> Unit)? = null,
    guide: (String) -> Unit = {}
): FaceResult = withContext(Dispatchers.Main.immediate) {
    val automatic = view == null
    val continuous = continuousMatch != null
    val timeout = when {
        continuous -> Long.MAX_VALUE
        automatic -> 4_000L
        else -> 20_000L
    }
    try {
        withTimeoutOrNull(timeout) {
            val camera = ProcessCameraProvider.awaitInstance(h.storage.context)
            val front = CameraSelector.DEFAULT_FRONT_CAMERA
            if (!camera.hasCamera(front)) return@withTimeoutOrNull FaceResult.Stop("No front camera available.")
            val scan = try {
                withContext(Dispatchers.IO) { FaceScan(h.storage.enrolledFaces(), enrolling, automatic) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return@withTimeoutOrNull FaceResult.Stop("Can’t read saved faces. Choose a profile manually.")
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
            val preview = view?.let { Preview.Builder().build().apply { setSurfaceProvider(it.surfaceProvider) } }
            val useCases = listOfNotNull(preview, analysis).toTypedArray()
            val results = Channel<FaceResult>(Channel.CONFLATED)
            var nextFrame = 0L
            var lastFrame = 0L
            var frames = 0
            var done = false
            try {
                camera.bindToLifecycle(owner, front, *useCases)
                if (!automatic) guide("Centre your face and look at the camera.")
                // CameraX serialises analysis and delivers the next frame after close().
                analysis.setAnalyzer(Dispatchers.Default.asExecutor()) { frame ->
                    try {
                        val now = SystemClock.elapsedRealtime()
                        if (done || !isActive || now < nextFrame) return@setAnalyzer
                        if (now - lastFrame > 2_000) scan.reset("Waiting for a fresh reading")
                        lastFrame = now
                        nextFrame = now + 250
                        val engine = h.faceEngine
                        if (!isActive) return@setAnalyzer
                        val bitmap = frame.toBitmap()
                        val reading = try {
                            engine.analyse(bitmap, frame.imageInfo.rotationDegrees, scan)
                        } finally { bitmap.recycle() }
                        if (continuous && (!scan.inProgress || reading is FaceResult.Found)) nextFrame = now + 750
                        frames++
                        done = if (continuous) reading is FaceResult.Stop
                            else reading !is FaceResult.Guide || (automatic && frames >= 5)
                        results.trySend(if (done && reading is FaceResult.Guide) FaceResult.Stop(reading.message) else reading)
                    } catch (_: Exception) {
                        done = true
                        results.trySend(FaceResult.Stop("Couldn’t process the scan. Try again or choose manually."))
                    } catch (_: LinkageError) {
                        done = true
                        results.trySend(FaceResult.Stop("Face recognition is unavailable on this device."))
                    } finally { frame.close() }
                }
                // Retry a stalled camera even if CameraX still considers it bound.
                suspend fun next() = if (!continuous) results.receive()
                    else withTimeoutOrNull(6_000) { results.receive() } ?: FaceResult.Stop("No camera frames")
                var reading = next()
                while (true) {
                    when (reading) {
                        is FaceResult.Guide -> guide(reading.message)
                        is FaceResult.Found -> if (continuousMatch != null) continuousMatch(reading) else break
                        else -> break
                    }
                    reading = next()
                }
                reading
            } finally {
                results.close()
                analysis.clearAnalyzer()
                camera.unbind(*useCases)
            }
        } ?: FaceResult.Stop("Scan timed out. Try again in good light or choose manually.")
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        android.util.Log.w("FaceCamera", "Front camera setup failed", e)
        FaceResult.Stop("Couldn’t start the scan. Check front camera access and try again.")
    }
}
