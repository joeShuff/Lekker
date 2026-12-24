package app.lekker.sync

import app.lekker.core.db

/** Remembers which changes from phones have been applied, so sending one twice is harmless. */
class SyncService {
    suspend fun receive(userId: Long, changeId: String): Received = db { receiveChange(userId, changeId) }

    /** Keeps the answer to a change that worked, to give again if it's sent again. */
    suspend fun applied(userId: Long, changeId: String, status: Int, body: String?) = db { saveAnswer(userId, changeId, status, body) }

    /** The change didn't work, so sending it again should try again. */
    suspend fun failed(userId: Long, changeId: String) = db { forgetChange(userId, changeId) }
}
