import LekkerShared
import SwiftUI

@main
struct iOSApp: App {
    init() {
        Platform_iosKt.startLekker()
    }

    var body: some Scene {
        WindowGroup {
            // Compose handles the safe areas and the keyboard itself.
            ComposeView().ignoresSafeArea()
                .onOpenURL { Platform_iosKt.openUrl(url: $0) }
        }
    }
}

/// The whole app, drawn by the shared Kotlin code.
private struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        Platform_iosKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
