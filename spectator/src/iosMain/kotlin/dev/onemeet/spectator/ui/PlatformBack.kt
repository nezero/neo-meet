package dev.onemeet.spectator.ui

import androidx.compose.runtime.Composable

/** iPhones have no system Back: the screens' own back buttons do it. */
@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = Unit
