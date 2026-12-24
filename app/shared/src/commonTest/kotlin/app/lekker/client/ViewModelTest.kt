package app.lekker.client

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext

/** Tests a view model signed in to a [FakeServer], which answers in real time. The view model's own timers only move on with [pass]. */
@OptIn(ExperimentalCoroutinesApi::class)
abstract class ViewModelTest {
    private val main = StandardTestDispatcher()
    protected val server = FakeServer()

    @BeforeTest
    fun setMain() = Dispatchers.setMain(main)

    @AfterTest
    fun resetMain() = Dispatchers.resetMain()

    /** Runs [test] on a clock of its own, so waiting in it doesn't move the view model's. */
    protected fun running(test: suspend () -> Unit) = runTest(StandardTestDispatcher(TestCoroutineScheduler())) { test() }

    protected fun signedIn(test: suspend () -> Unit) = running {
        server.session.connect("lekker.test")
        server.session.signIn("joe@example.com", "password123")
        test()
    }

    /** Lets the view model work until [condition] is true. */
    protected suspend fun until(condition: () -> Boolean) {
        repeat(500) {
            main.scheduler.runCurrent()
            if (condition()) return
            withContext(Dispatchers.Default) { delay(10) }
        }
        error("Still waiting")
    }

    /** Lets [time] go by for the view model. */
    protected fun pass(time: Duration) {
        main.scheduler.advanceTimeBy(time)
        main.scheduler.runCurrent()
    }
}
