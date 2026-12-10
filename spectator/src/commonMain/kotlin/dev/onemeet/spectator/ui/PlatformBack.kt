package dev.onemeet.spectator.ui

import androidx.compose.runtime.Composable

/** The system Back (Android's back gesture or button) while [enabled]; nothing on platforms without one. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)
