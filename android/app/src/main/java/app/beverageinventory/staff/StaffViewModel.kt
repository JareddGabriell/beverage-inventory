package app.beverageinventory.staff

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.staff.StaffAnswer
import app.beverageinventory.data.staff.StaffError
import app.beverageinventory.data.staff.StaffMember
import app.beverageinventory.data.staff.StaffRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * An invite to share: its [code] and when it [expiresAt], on this phone's
 * clock. [member] is whose password it resets, null for a new-staff invite.
 */
data class InviteToShare(val code: String, val expiresAt: String, val member: StaffMember? = null) {
    /** Leaves the code out, so a log line cannot carry it (security.md). */
    override fun toString(): String = "InviteToShare(expiresAt=$expiresAt, member=$member)"
}

/** [members] is null until the server has answered with the list. */
data class StaffUiState(
    val members: List<StaffMember>? = null,
    /** A request is on its way; the screen takes no other meanwhile. */
    val busy: Boolean = false,
    val error: StaffError? = null,
    /** The member whose deactivation waits for the confirmation. */
    val toDeactivate: StaffMember? = null,
    val invite: InviteToShare? = null,
)

/**
 * The staff management, for the manager only (#68). It needs a connection: the
 * list comes from the server each time the screen resumes, never from Room
 * (StaffRepository). The code of an invite stays in this ViewModel only, so
 * once the process ends or the invite is closed, only a new one helps.
 */
@HiltViewModel
class StaffViewModel @Inject constructor(private val staff: StaffRepository, clock: Clock) : ViewModel() {
    /** Day and time on the phone's clock. A pattern of numbers only: the words stay in strings.xml. */
    private val time = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(clock.zone)

    private val state = MutableStateFlow(StaffUiState())
    val uiState: StateFlow<StaffUiState> = state.asStateFlow()

    private var refresh: Job? = null

    init {
        load()
    }

    fun onRetry() = load()

    /**
     * Reads the list again when the manager comes back, such as from the app
     * where the invite was shared: someone may have joined meanwhile. When it
     * fails, the list stays as it was.
     */
    fun onResume() {
        if (state.value.busy) return
        if (state.value.members == null) return load()
        refresh?.cancel()
        refresh = viewModelScope.launch {
            val answer = staff.list()
            if (answer is StaffAnswer.Done) state.update { it.copy(members = answer.value) }
        }
    }

    private fun load() = request {
        when (val answer = staff.list()) {
            is StaffAnswer.Done -> copy(members = answer.value)
            is StaffAnswer.Refused -> copy(error = answer.error)
        }
    }

    /** Asks before the deactivation: it cannot be undone in the app. */
    fun onDeactivate(member: StaffMember) = state.update { if (it.busy) it else it.copy(toDeactivate = member) }

    fun onDismissDeactivation() = state.update { it.copy(toDeactivate = null) }

    fun onConfirmDeactivation() {
        val member = state.value.toDeactivate ?: return
        request {
            val error = staff.deactivate(member.id)
            if (error == null) withInactive(member) else copy(error = error)
        }
    }

    /** A new-staff invite or, for a [member], one that resets the password. */
    fun onInvite(member: StaffMember?) = request {
        when (val answer = staff.createInvite(member?.id)) {
            is StaffAnswer.Done ->
                copy(invite = InviteToShare(answer.value.code, time.format(answer.value.expiresAt), member))
            is StaffAnswer.Refused -> {
                // The server knows better than the list on the screen.
                val known = if (member != null && answer.error == StaffError.MemberInactive) withInactive(member) else this
                known.copy(error = answer.error)
            }
        }
    }

    fun onCloseInvite() = state.update { it.copy(invite = null) }

    /**
     * Sends one request at a time, and none under an open invite: a second
     * reset invite would replace the first, whose code may be shared by then.
     * [answered] gives the state after its answer. Nothing else changes the
     * state meanwhile: a refresh stops here, because its list may be older
     * than what the request does.
     */
    private fun request(answered: suspend StaffUiState.() -> StaffUiState) {
        if (state.value.busy || state.value.invite != null) return
        refresh?.cancel()
        val before = state.value.copy(toDeactivate = null, error = null)
        state.value = before.copy(busy = true)
        viewModelScope.launch { state.value = before.answered() }
    }

    private fun StaffUiState.withInactive(member: StaffMember) =
        copy(members = members?.map { if (it.id == member.id) it.copy(active = false) else it })
}
