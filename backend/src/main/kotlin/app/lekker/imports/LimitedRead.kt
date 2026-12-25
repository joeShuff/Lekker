package app.lekker.imports

import java.io.InputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

private val watch = Executors.newSingleThreadScheduledExecutor { Thread(it, "import-deadline").apply { isDaemon = true } }

/** An answer from another server. An [ImportProblem] when it takes longer than [seconds], or is over [max] bytes and isn't to be [cut] there. */
internal fun InputStream.readAnswer(max: Int, seconds: Long = 60, cut: Boolean = false): ByteArray {
    // Reading has no timeout of its own, so a server that sends a byte now and then could hold the import forever.
    val late = watch.schedule({ runCatching { close() } }, seconds, TimeUnit.SECONDS)
    return try {
        use { if (cut) it.readNBytes(max) else it.readUpTo(max) } ?: throw ImportProblem("That answered with more than Lekker can read")
    } catch (e: java.io.IOException) {
        throw ImportProblem("That took too long to answer, or stopped half way")
    } finally {
        late.cancel(false)
    }
}

/** Everything in the stream, or null when there's more than [max] bytes. */
internal fun InputStream.readUpTo(max: Int): ByteArray? = readNBytes(max + 1).takeIf { it.size <= max }
