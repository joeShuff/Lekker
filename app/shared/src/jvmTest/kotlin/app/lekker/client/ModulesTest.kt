package app.lekker.client

import androidx.lifecycle.SavedStateHandle
import app.lekker.auth.MeResponse
import com.russhwolf.settings.Settings
import io.ktor.client.engine.HttpClientEngine
import org.koin.dsl.module
import org.koin.test.verify.verify
import kotlin.test.Test

/** Koin only finds out that something is missing when it's needed, so look through everything here instead. */
class ModulesTest {
    @Test
    fun everythingInjectedIsProvided() {
        module { includes(dataModule(), viewModelModule()) }.verify(
            // From the platform, from navigation, and handed over by the screen.
            extraTypes = listOf(Settings::class, HttpClientEngine::class, SavedStateHandle::class, MeResponse::class),
        )
    }
}
