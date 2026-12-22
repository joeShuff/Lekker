package app.lekker.client.data

import app.lekker.client.FakeServer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CacheTest {
    private fun TestScope.cache() = Cache(FakeServer(scope = this).lekker)

    @Test
    fun showsAChangeBeforeTheServerAnswers() = runTest {
        var server = setOf("a")
        val cached = cache().entry("list") { server }
        cached.refresh()
        val answer = CompletableDeferred<Unit>()
        cached.change({ it + "b" }) {
            answer.await()
            server = server + "b"
        }
        assertEquals(setOf("a", "b"), cached.value)
        // Fetched before the change arrived, but it still shows.
        cached.refresh()
        assertEquals(setOf("a", "b"), cached.value)
        answer.complete(Unit)
        runCurrent()
        assertEquals(setOf("a", "b"), cached.value)
    }

    @Test
    fun takesBackAChangeThatFails() = runTest {
        val cached = cache().entry("list") { setOf("a") }
        cached.refresh()
        cached.change({ it + "b" }) { throw ApiException("No") }
        assertEquals(setOf("a", "b"), cached.value)
        runCurrent()
        assertEquals(setOf("a"), cached.value)
        assertEquals("No", cached.error)
    }

    @Test
    fun ignoresAnAnswerFromBeforeAChange() = runTest {
        var server = 1
        val slow = CompletableDeferred<Unit>()
        var fetches = 0
        val cached = cache().entry("number") {
            val answer = server
            if (++fetches == 2) slow.await()
            answer
        }
        cached.refresh()
        launch { cached.refresh() }
        runCurrent()
        cached.change({ 2 }) { server = 2 }
        runCurrent()
        slow.complete(Unit)
        runCurrent()
        assertEquals(2, cached.value)
        assertEquals(4, fetches)
    }
}
