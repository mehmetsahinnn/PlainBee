package com.plainbee.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.plainbee.data.NinovaError
import com.plainbee.data.Page
import com.plainbee.data.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Loading state of one page: shows the cached copy at once, then replaces it with the current one. */
class Resource<T>(private val page: Page<T>, private val app: AppModel) {
    var snapshot by mutableStateOf<Snapshot<T>?>(app.store?.cached(page))
        private set
    var error by mutableStateOf<NinovaError?>(null)
        private set
    private var loading: Job? = null

    val value: T? get() = snapshot?.value

    /**
     * `asksForLogin` is off where the page is only a side note on another screen.
     * The request belongs to the app, so leaving the screen does not throw its answer away.
     */
    suspend fun load(asksForLogin: Boolean = true) {
        val job = loading?.takeIf { it.isActive } ?: app.scope.launch { fetch() }.also { loading = it }
        job.join()
        if (asksForLogin && error == NinovaError.LoginRequired) app.requestLogin(page.site)
    }

    /** For data that rarely changes: fetches only when nothing is cached. */
    suspend fun loadOnce() {
        if (snapshot == null) load()
    }

    private suspend fun fetch() {
        val store = app.store ?: return
        try {
            snapshot = store.load(page)
            error = null
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            error = NinovaError.of(failure)
        }
    }
}
