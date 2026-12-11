package dev.onemeet.spectator

import androidx.compose.ui.window.ComposeUIViewController
import dev.onemeet.spectator.ui.CameraQrScanner
import dev.onemeet.spectator.ui.QrScanner
import dev.onemeet.spectator.ui.SpectatorApp
import dev.onemeet.spectator.ui.canScan
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import platform.UIKit.UIViewController

/** The results server for meet codes and "Live today"; none until one is hosted. */
val DEFAULT_SERVER: String? = null

private val http by lazy { HttpClient(Darwin) }

/**
 * The spectators' app on iOS: the shared UI, for the Swift shell (iosApp/) to show. Swift calls it
 * `MainViewControllerKt.MainViewController(start:)`. [start] is a meet link to open straight away (the
 * `-meet <link>` launch argument).
 */
fun MainViewController(start: String?): UIViewController {
    // Scan a meet's QR code where there's a camera (not in the simulator).
    val scanner: QrScanner? = if (canScan()) { onResult, onCancel -> CameraQrScanner(onResult, onCancel) } else null
    val store = IosSpectatorStore()
    val meet = start?.let { MeetAddress.parse(it, DEFAULT_SERVER) }
    return ComposeUIViewController { SpectatorApp(store, http, defaultServer = DEFAULT_SERVER, start = meet, scanner = scanner) }
}
