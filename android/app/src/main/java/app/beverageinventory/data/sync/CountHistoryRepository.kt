package app.beverageinventory.data.sync

import app.beverageinventory.data.local.AppDatabase
import app.beverageinventory.data.local.CountLine
import app.beverageinventory.data.local.CountSummary
import app.beverageinventory.data.local.EditSummary
import app.beverageinventory.data.local.OutboxStatus
import app.beverageinventory.data.local.observeLines
import app.beverageinventory.data.session.Session
import app.beverageinventory.data.session.SessionRepository
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Whether the server has a count, or an edit of one. Only this phone's outbox knows of one that it does not have. */
sealed interface SendStatus {
    data object Sent : SendStatus

    data object Pending : SendStatus

    /** [reason] is the code of the server's reason. */
    data class Rejected(val reason: String) : SendStatus
}

/** An edit of a count, and whether the server has it. */
data class RecordedEdit(val summary: EditSummary, val status: SendStatus)

/** A count of the history with its lines, by product name, and its edits, newest first. */
data class RecordedCount(
    val summary: CountSummary,
    val lines: List<CountLine>,
    val status: SendStatus,
    val edits: List<RecordedEdit>,
    /** The signed-in user made the count or is the manager: only they see its edits and make one (#135). */
    val isTheirs: Boolean,
) {
    /** The server would refuse the edit of a count it refused. */
    val canBeEdited: Boolean get() = isTheirs && status !is SendStatus.Rejected
}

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
        database.countDao().observeEdits(id),
        database.outboxDao().observeCount(id),
        sessions.session,
    ) { summary, lines, edits, entry, session ->
        summary?.let { count ->
            RecordedCount(
                summary = count.withAuthor(session),
                lines = lines,
                status = statusOf(entry?.status, entry?.rejectionReason),
                edits = edits.map { RecordedEdit(it.withAuthor(session), statusOf(it.status, it.rejectionReason)) },
                isTheirs = session != null && (session.isManager || session.userId == count.authorId.toString()),
            )
        }
    }

    /** The outbox keeps an entry until the server acknowledges it, so what has none is on the server. */
    private fun statusOf(entry: OutboxStatus?, reason: String?): SendStatus = when (entry) {
        null -> SendStatus.Sent
        OutboxStatus.PENDING -> SendStatus.Pending
        OutboxStatus.REJECTED -> SendStatus.Rejected(reason.orEmpty())
    }

    private fun CountSummary.withAuthor(session: Session?): CountSummary =
        copy(authorName = authorName ?: session?.usernameOf(authorId))

    private fun EditSummary.withAuthor(session: Session?): EditSummary =
        copy(authorName = authorName ?: session?.usernameOf(authorId))
}
