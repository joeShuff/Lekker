package app.lekker.client.domain

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** For changes that have to finish even when their page has gone, which would stop them in a `viewModelScope`. */
class AppScope : CoroutineScope {
    override val coroutineContext = SupervisorJob() + Dispatchers.Main
}
