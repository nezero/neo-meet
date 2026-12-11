package dev.onemeet.spectator.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.onemeet.spectator.AndroidSpectatorStore
import dev.onemeet.spectator.MeetAddress
import dev.onemeet.spectator.ui.QrScanner
import dev.onemeet.spectator.ui.SpectatorApp
import io.ktor.client.HttpClient
import io.ktor.client.engine.android.Android

/** The spectators' app on Android: the shared UI, plus opening a meet link shared to the app and scanning QR codes. */
class MainActivity : ComponentActivity() {
    private val http by lazy { HttpClient(Android) }
    private var shared by mutableStateOf<MeetAddress?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        shared = meetIn(intent)
        val store = AndroidSpectatorStore(applicationContext)
        // Scan a meet's QR code where there's a camera.
        val scanner: QrScanner? = if (canScan()) { onResult, onCancel -> CameraQrScanner(onResult, onCancel) } else null
        setContent { SpectatorApp(store, http, defaultServer = DEFAULT_SERVER, start = shared, scanner = scanner) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        meetIn(intent)?.let { shared = it }
    }

    override fun onDestroy() {
        if (isFinishing) http.close()
        super.onDestroy()
    }

    companion object {
        /** The results server for meet codes and "Live today"; none until one is hosted. */
        val DEFAULT_SERVER: String? = null

        /** The meet in a shared text ("Follow the meet: https://live.example.org/meets/K7WQ3P/"), if any. */
        fun meetIn(intent: Intent?): MeetAddress? {
            if (intent?.action != Intent.ACTION_SEND) return null
            return meetInText(intent.getStringExtra(Intent.EXTRA_TEXT) ?: return null)
        }

        fun meetInText(text: String): MeetAddress? =
            text.split(Regex("\\s+")).firstNotNullOfOrNull { word -> word.takeIf { "/" in it || ":" in it }?.let { MeetAddress.parse(it, DEFAULT_SERVER) } }
    }
}
