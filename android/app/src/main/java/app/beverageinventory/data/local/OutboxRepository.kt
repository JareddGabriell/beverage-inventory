package app.beverageinventory.data.local

import javax.inject.Inject

/** The changes of this device that the server does not have yet, whoever made them. */
class OutboxRepository @Inject constructor(private val database: AppDatabase) {

    /** How many changes are still to be sent. Rejected ones are not: they are not sent again. */
    suspend fun pendingCount(): Int = database.outboxDao().pendingCount()
}
