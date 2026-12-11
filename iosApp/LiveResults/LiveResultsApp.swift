import SwiftUI
import Spectator

/// The spectators' app on iOS: a window showing the shared Compose UI (Kotlin, the `Spectator` framework).
@main
struct LiveResultsApp: App {
    var body: some Scene {
        WindowGroup {
            SpectatorView()
                // The shared UI keeps clear of the notch, the home indicator and the keyboard itself.
                .ignoresSafeArea(.all)
        }
    }
}

struct SpectatorView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        // `-meet <link>` at launch opens that meet (CI's screenshots; trying the app against a test server).
        MainViewControllerKt.MainViewController(start: UserDefaults.standard.string(forKey: "meet"))
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
