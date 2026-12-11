package dev.onemeet.spectator.android

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Whether this device has a camera to scan with (phones do; some tablets and TVs don't). */
fun Context.canScan(): Boolean = packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

/**
 * Scans a meet's QR code: asks for the camera once, shows what the camera sees and calls [onResult] with
 * the first QR code's text. Without the camera (refused, or in use elsewhere) it says why; [onCancel] goes back.
 */
@Composable
fun CameraQrScanner(onResult: (String) -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    var refused by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        allowed = ok
        refused = !ok
    }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    // Back from the phone's Settings, where the camera may have been allowed.
    LifecycleResumeEffect(Unit) {
        if (granted()) allowed = true
        onPauseOrDispose {}
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Scan the meet's QR code", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onCancel, Modifier.testTag("cancelScan")) { Text("Cancel") }
        }
        when {
            allowed -> CameraView(onResult)
            refused -> Message(
                "Live Results needs the camera to scan a meet's QR code. Allow it in Settings, or cancel and type the meet's link.",
                "Open Settings",
            ) {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
            }
        }
    }
}

@Composable
private fun CameraView(onResult: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current
    val report by rememberUpdatedState(onResult)
    var problem by remember { mutableStateOf<String?>(null) }
    val preview = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }

    DisposableEffect(lifecycle) {
        val analysing = Executors.newSingleThreadExecutor()
        val main = ContextCompat.getMainExecutor(context)
        val found = AtomicBoolean(false)
        var closed = false
        var provider: ProcessCameraProvider? = null
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (closed) return@addListener
            try {
                val cameras = future.get().also { provider = it }
                val camera = when {
                    cameras.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) -> CameraSelector.DEFAULT_BACK_CAMERA
                    cameras.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) -> CameraSelector.DEFAULT_FRONT_CAMERA
                    else -> error("this device has no camera")
                }
                val shown = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                val decoder = QrDecoder()
                analysis.setAnalyzer(analysing) { frame ->
                    val text = frame.use { if (found.get()) null else decoder.decode(it) }
                    if (text != null && found.compareAndSet(false, true)) main.execute { if (!closed) report(text) }
                }
                cameras.unbindAll()
                cameras.bindToLifecycle(lifecycle, camera, shown, analysis)
            } catch (e: Exception) {
                problem = "The camera can't be used (${e.message ?: e::class.simpleName}). Cancel and type the meet's link instead."
            }
        }, main)
        onDispose {
            closed = true
            provider?.unbindAll()
            analysing.shutdown()
        }
    }

    val shownProblem = problem
    if (shownProblem != null) {
        Message(shownProblem)
        return
    }
    Box(Modifier.fillMaxSize()) {
        AndroidView({ preview }, Modifier.fillMaxSize().testTag("cameraPreview"))
        // Where to put the code; any code the camera sees is read, framed or not.
        Box(Modifier.align(Alignment.Center).size(240.dp).border(3.dp, Color.White, RoundedCornerShape(16.dp)))
        Text(
            "Point the camera at the QR code on the heat sheet, the noticeboard or the meet's computer.",
            Modifier.align(Alignment.BottomCenter).padding(24.dp),
            color = Color.White,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/** A camera frame's brightness (the Y plane), decoded. */
private fun QrDecoder.decode(frame: ImageProxy): String? {
    val plane = frame.planes[0]
    val buffer = plane.buffer
    val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
    return decode(bytes, frame.width, frame.height, plane.rowStride)
}

@Composable
private fun Message(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text, Modifier.testTag("scanMessage"), style = MaterialTheme.typography.bodyLarge)
        if (action != null) Button(onAction, Modifier.testTag("scanAction")) { Text(action) }
    }
}
