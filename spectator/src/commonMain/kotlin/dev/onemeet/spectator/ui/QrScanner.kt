package dev.onemeet.spectator.ui

import androidx.compose.runtime.Composable

/**
 * A platform's camera scanner: fills the screen with the camera and calls `onResult` with the text of the
 * first QR code it reads, or `onCancel`. Phones have one (Android: CameraX + ZXing; iOS: AVFoundation);
 * desktops and browsers don't, so the app hides "Scan QR code" there.
 */
typealias QrScanner = @Composable (onResult: (String) -> Unit, onCancel: () -> Unit) -> Unit
