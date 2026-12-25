package app.lekker.android

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import app.lekker.client.importShared

/**
 * Takes what another app shares, and hands it to the app without showing anything itself.
 * The other app opens this among its own screens, where MainActivity would be a second copy of Lekker.
 */
class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.let { importShared(it.toString()) }
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
