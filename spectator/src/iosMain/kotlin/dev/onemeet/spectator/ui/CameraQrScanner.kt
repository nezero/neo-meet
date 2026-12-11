package dev.onemeet.spectator.ui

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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.UIKitView
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureMetadataOutput
import platform.AVFoundation.AVCaptureMetadataOutputObjectsDelegateProtocol
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVMetadataMachineReadableCodeObject
import platform.AVFoundation.AVMetadataObjectTypeQRCode
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.requestAccessForMediaType
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.QuartzCore.CATransaction
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIView
import platform.darwin.DISPATCH_QUEUE_PRIORITY_HIGH
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_global_queue
import platform.darwin.dispatch_get_main_queue

/** Whether this iPhone or iPad has a camera to scan with (the simulator has none). */
fun canScan(): Boolean = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) != null

/**
 * Scans a meet's QR code with AVFoundation, which reads QR codes itself: asks for the camera once, shows
 * what it sees and calls [onResult] with the first code's text. Without the camera it says why.
 */
@Composable
fun CameraQrScanner(onResult: (String) -> Unit, onCancel: () -> Unit) {
    var status by remember { mutableStateOf(AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) }
    LaunchedEffect(Unit) {
        if (status == AVAuthorizationStatusNotDetermined) {
            AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { _ ->
                dispatch_async(dispatch_get_main_queue()) { status = AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo) }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Scan the meet's QR code", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton(onCancel, Modifier.testTag("cancelScan")) { Text("Cancel") }
        }
        when (status) {
            AVAuthorizationStatusAuthorized -> CameraView(onResult)
            AVAuthorizationStatusNotDetermined -> Unit // the system is asking
            else -> Message("Live Results needs the camera to scan a meet's QR code. Allow it in Settings, or cancel and type the meet's link.", "Open Settings") {
                NSURL.URLWithString(UIApplicationOpenSettingsURLString)?.let { UIApplication.sharedApplication.openURL(it, emptyMap<Any?, Any?>(), null) }
            }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
private fun CameraView(onResult: (String) -> Unit) {
    val report by rememberUpdatedState(onResult)
    val camera = remember { Camera { report(it) } }
    var problem by remember { mutableStateOf<String?>(null) }
    DisposableEffect(camera) {
        problem = camera.start()
        onDispose { camera.stop() }
    }

    val shownProblem = problem
    if (shownProblem != null) {
        Message(shownProblem)
        return
    }
    Box(Modifier.fillMaxSize()) {
        UIKitView(factory = { camera.view }, modifier = Modifier.fillMaxSize().testTag("cameraPreview"))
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

/** The back camera, reading QR codes, shown in [view]; [onCode] gets the first code (on the main thread). */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private class Camera(onCode: (String) -> Unit) {
    private val session = AVCaptureSession()
    private val reader = CodeReader(onCode)
    val view = PreviewView(session)

    /** Starts the camera; returns why it can't, or `null`. */
    fun start(): String? {
        val device = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) ?: return "This device has no camera. Cancel and type the meet's link instead."
        val input = memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            AVCaptureDeviceInput.deviceInputWithDevice(device, error.ptr)
                ?: return "The camera can't be used (${error.value?.localizedDescription ?: "unknown"}). Cancel and type the meet's link instead."
        }
        val output = AVCaptureMetadataOutput()
        if (!session.canAddInput(input) || !session.canAddOutput(output)) return "The camera is in use. Cancel and type the meet's link instead."
        session.addInput(input)
        session.addOutput(output)
        output.setMetadataObjectsDelegate(reader, dispatch_get_main_queue())
        output.metadataObjectTypes = listOf(AVMetadataObjectTypeQRCode)
        // Starting takes a moment and blocks: not on the main thread.
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_HIGH.toLong(), 0u)) { session.startRunning() }
        return null
    }

    fun stop() {
        reader.done = true
        dispatch_async(dispatch_get_global_queue(DISPATCH_QUEUE_PRIORITY_HIGH.toLong(), 0u)) { session.stopRunning() }
    }
}

/** Gets AVFoundation's QR codes; passes on the first one only. */
private class CodeReader(private val onCode: (String) -> Unit) : NSObject(), AVCaptureMetadataOutputObjectsDelegateProtocol {
    var done = false

    override fun captureOutput(output: AVCaptureOutput, didOutputMetadataObjects: List<*>, fromConnection: AVCaptureConnection) {
        if (done) return
        val text = didOutputMetadataObjects.filterIsInstance<AVMetadataMachineReadableCodeObject>().firstNotNullOfOrNull { it.stringValue } ?: return
        done = true
        onCode(text)
    }
}

/** What the camera sees, filling the view. */
@OptIn(ExperimentalForeignApi::class)
private class PreviewView(session: AVCaptureSession) : UIView(frame = CGRectMake(0.0, 0.0, 0.0, 0.0)) {
    private val preview = AVCaptureVideoPreviewLayer(session = session).apply { videoGravity = AVLayerVideoGravityResizeAspectFill }

    init {
        layer.addSublayer(preview)
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true) // follow the view's size without animating
        preview.frame = bounds
        CATransaction.commit()
    }
}

@Composable
private fun Message(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(text, Modifier.testTag("scanMessage"), style = MaterialTheme.typography.bodyLarge)
        if (action != null) Button(onAction, Modifier.testTag("scanAction")) { Text(action) }
    }
}
