package app.lekker.android

import android.app.Application
import app.lekker.client.createLekker

class LekkerApplication : Application() {
    /** Lives as long as the process, so turning the phone doesn't rebuild it. */
    val lekker by lazy { createLekker(this) }
}
