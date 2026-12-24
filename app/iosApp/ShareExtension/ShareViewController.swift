import UIKit
import UniformTypeIdentifiers

/// Lekker in the share sheet. It shows nothing itself: it opens the app with what was shared, and the app does the rest.
@objc(ShareViewController)
class ShareViewController: UIViewController {
    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        Task { @MainActor in
            if let shared = await shared(), await openApp(with: shared) {
                finish()
            } else {
                explain()
            }
        }
    }

    /// The page's address, or else the text it's in.
    private func shared() async -> String? {
        let items = extensionContext?.inputItems as? [NSExtensionItem] ?? []
        let attachments = items.flatMap { $0.attachments ?? [] }
        for type in [UTType.url, UTType.plainText] {
            for attachment in attachments where attachment.hasItemConformingToTypeIdentifier(type.identifier) {
                let item = try? await attachment.loadItem(forTypeIdentifier: type.identifier)
                if let url = item as? URL { return url.absoluteString }
                if let text = item as? String { return text }
            }
        }
        return nil
    }

    /// Apple has no official way for a share extension to open its app. Going up to the application itself is what works.
    private func openApp(with shared: String) async -> Bool {
        var link = URLComponents()
        link.scheme = "io.github.joeshuff.lekker"
        link.host = "import"
        link.queryItems = [URLQueryItem(name: "shared", value: shared)]
        guard let url = link.url else { return false }
        var responder: UIResponder? = self
        while let current = responder {
            if let application = current as? UIApplication { return await application.open(url, options: [:]) }
            responder = current.next
        }
        return false
    }

    /// In case an iOS update stops that working.
    private func explain() {
        let alert = UIAlertController(
            title: "Couldn't open Lekker",
            message: "Copy the link instead, then paste it in Lekker under Import, From a link.",
            preferredStyle: .alert
        )
        alert.addAction(UIAlertAction(title: "OK", style: .default) { [weak self] _ in self?.finish() })
        present(alert, animated: true)
    }

    private func finish() {
        extensionContext?.completeRequest(returningItems: nil)
    }
}
