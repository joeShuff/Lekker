package app.lekker.client.offline.data

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.io.IOException
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString

/**
 * Text files the app keeps between launches, in a [folder] of its own that backups leave out.
 * Without one they last as long as this object.
 *
 * It's fine to lose any of them, so a phone that's full or a file that can't be read is never an error.
 */
class SavedFiles(private val folder: Path? = null) {
    private val memory = mutableMapOf<String, String>()

    /** For saving without holding up the screen. One at a time, so the last one to be saved is the one that's kept. */
    internal val background: CoroutineDispatcher = if (folder == null) Dispatchers.Unconfined else Dispatchers.IO.limitedParallelism(1)

    fun read(name: String): String? {
        if (folder == null) return memory[name]
        val file = Path(folder, name)
        return ignoringErrors { if (SystemFileSystem.exists(file)) SystemFileSystem.source(file).buffered().use { it.readString() } else null }
    }

    fun write(name: String, text: String) {
        if (folder == null) {
            memory[name] = text
            return
        }
        ignoringErrors {
            SystemFileSystem.createDirectories(folder)
            // Swapped in once it's complete, so closing the app halfway leaves the old one.
            val new = Path(folder, "new")
            SystemFileSystem.sink(new).buffered().use { it.writeString(text) }
            SystemFileSystem.atomicMove(new, Path(folder, name))
        }
    }

    fun delete(name: String) {
        if (folder == null) memory -= name else ignoringErrors { SystemFileSystem.delete(Path(folder, name), mustExist = false) }
    }

    fun names(): List<String> = when {
        folder == null -> memory.keys.toList()
        else -> ignoringErrors { SystemFileSystem.list(folder).map { it.name } }.orEmpty()
    }

    private inline fun <T> ignoringErrors(block: () -> T): T? = try {
        block()
    } catch (_: IOException) {
        null
    }
}
