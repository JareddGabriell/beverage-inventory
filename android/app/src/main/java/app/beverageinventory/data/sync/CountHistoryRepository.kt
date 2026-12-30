package app.beverageinventory.data.sync

import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CountLine
import app.beverageinventory.data.local.CountSummary
import app.beverageinventory.data.local.OutboxEntryEntity
import app.beverageinventory.data.local.OutboxStatus
import app.beverageinventory.data.local.observeLines
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionRepository
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Whether the server has a count. Only this phone's outbox knows of one that it does not have. */
sealed interface SendStatus {
    data object Sent : SendStatus

    data object Pending : SendStatus

    /** [reason] is the code of the server's reason. */
    data class Rejected(val reason: String) : SendStatus
}

/** A count of the history with its lines, by product name. */
data class RecordedCount(val summary: CountSummary, val lines: List<CountLine>, val status: SendStatus)

/** Every count on this phone, made here or pulled from the server, for the history (#66). It never changes a count. */
class CountHistoryRepository @Inject constructor(
    private val database: AppDatabase,
    private val sessions: SessionRepository,
) {
    /** Newest first. */
    val counts: Flow<List<CountSummary>> =
        combine(database.countDao().observeSummaries(), sessions.session) { counts, session ->
            counts.map { it.withAuthor(session) }
        }

    /** One count as it is sent and as its names arrive, or null when it is not on this phone. */
    fun observeCount(id: UUID): Flow<RecordedCount?> = combine(
        database.countDao().observeSummary(id),
        database.countDao().observeLines(id),
        database.outboxDao().observeCount(id),
        sessions.session,
    ) { summary, lines, entry, session ->
        summary?.let { RecordedCount(it.withAuthor(session), lines, statusOf(entry)) }
    }

    /** The outbox keeps an entry until the server acknowledges it, so a count without one is on the server. */
    private fun statusOf(entry: OutboxEntryEntity?): SendStatus = when (entry?.status) {
        null -> SendStatus.Sent
        OutboxStatus.PENDING -> SendStatus.Pending
        OutboxStatus.REJECTED -> SendStatus.Rejected(entry.rejectionReason.orEmpty())
    }

    private fun CountSummary.withAuthor(session: Session?): CountSummary =
        copy(authorName = authorName ?: session?.usernameOf(authorId))
}
