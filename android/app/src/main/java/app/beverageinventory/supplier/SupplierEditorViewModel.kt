package app.beverageinventory.supplier

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.beverageinventory.data.local.CatalogRepository
import app.beverageinventory.data.local.CatalogSave
import app.beverageinventory.data.local.SupplierEntity
import app.beverageinventory.data.session.SessionRepository
import app.beverageinventory.domain.SupplierRules
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SupplierEditorUiState(
    /** Whether the supplier is on this device already: only then can it be deleted. */
    val exists: Boolean = false,
    /** The supplier is being read; the fields wait for it. */
    val loading: Boolean = false,
    val name: String = "",
    val whatsapp: String = "",
    val notes: String = "",
    /** The last attempt to save found a number that is not valid. */
    val whatsappRefused: Boolean = false,
    /** A save or a delete is being written. */
    val writing: Boolean = false,
    /** The confirmation of the delete is open. */
    val confirmingDelete: Boolean = false,
    /** The last attempt to save found that another phone deleted the supplier. Nothing was saved, and nothing can be. */
    val deletedElsewhere: Boolean = false,
    /** Nothing is left to do here: the screen closes. */
    val finished: Boolean = false,
) {
    val canSave: Boolean get() = name.isNotBlank() && !loading && !writing && !deletedElsewhere && !finished

    /** Leaves the typed values out, so a log line cannot carry them (security.md). */
    override fun toString(): String = "SupplierEditorUiState(exists=$exists, loading=$loading, " +
        "whatsappRefused=$whatsappRefused, writing=$writing, confirmingDelete=$confirmingDelete, " +
        "deletedElsewhere=$deletedElsewhere, finished=$finished)"
}

/** Creates a supplier, or edits and deletes the one with the id it gets. For the manager only. */
@HiltViewModel(assistedFactory = SupplierEditorViewModel.Factory::class)
class SupplierEditorViewModel @AssistedInject constructor(
    @Assisted existingId: UUID?,
    private val catalog: CatalogRepository,
    private val sessions: SessionRepository,
    private val clock: Clock,
) : ViewModel() {
    // The app generates the id of a new supplier (offline-sync.md), once, so
    // saving again cannot make a second one.
    private val id = existingId ?: UUID.randomUUID()

    private val state =
        MutableStateFlow(SupplierEditorUiState(exists = existingId != null, loading = existingId != null))
    val uiState: StateFlow<SupplierEditorUiState> = state.asStateFlow()

    init {
        if (existingId != null) viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val supplier = catalog.supplier(id)
        state.update {
            // Gone: another phone deleted it.
            if (supplier == null) return@update it.copy(finished = true)
            it.copy(
                loading = false,
                name = supplier.name,
                whatsapp = supplier.whatsapp?.let(SupplierRules::formattedWhatsapp).orEmpty(),
                notes = supplier.notes.orEmpty(),
            )
        }
    }

    fun onNameChange(name: String) = state.update { it.copy(name = name.take(MAX_NAME_LENGTH)) }

    fun onWhatsappChange(whatsapp: String) = state.update { it.copy(whatsapp = whatsapp, whatsappRefused = false) }

    fun onNotesChange(notes: String) = state.update { it.copy(notes = notes.take(MAX_NOTES_LENGTH)) }

    fun onSave() {
        val current = state.value
        if (!current.canSave) return
        val whatsapp = SupplierRules.whatsappOf(current.whatsapp)
        if (whatsapp == null && current.whatsapp.isNotBlank()) {
            state.update { it.copy(whatsappRefused = true) }
            return
        }
        write { managerId ->
            val supplier = SupplierEntity(
                id = id,
                name = current.name.trim(),
                whatsapp = whatsapp,
                notes = current.notes.trim().ifEmpty { null },
                updatedAt = clock.instant(),
                deletedAt = null,
            )
            catalog.saveSupplier(supplier, authorId = managerId)
        }
    }

    fun onDelete() = state.update { it.copy(confirmingDelete = it.exists && !it.loading && !it.writing) }

    fun onDismissDelete() = state.update { it.copy(confirmingDelete = false) }

    fun onConfirmDelete() {
        if (!state.value.confirmingDelete) return
        write { managerId ->
            // Already deleted by another phone is as good: nothing is left to do.
            catalog.deleteSupplier(id, deletedAt = clock.instant(), authorId = managerId)
            CatalogSave.Saved
        }
    }

    /**
     * Runs [change] with the id of the signed-in user, then finishes, unless
     * the supplier is gone. Without a user, the app root leaves this screen.
     */
    private fun write(change: suspend (managerId: UUID) -> CatalogSave) {
        state.update { it.copy(writing = true, confirmingDelete = false) }
        viewModelScope.launch {
            val session = sessions.session.first()
            val result = session?.let { change(UUID.fromString(it.userId)) }
            state.update {
                val ended = it.copy(writing = false)
                when (result) {
                    null -> ended
                    CatalogSave.Saved -> ended.copy(finished = true)
                    CatalogSave.SupplierDeleted, CatalogSave.ProductDeleted ->
                        ended.copy(exists = false, deletedElsewhere = true)
                }
            }
        }
    }

    @AssistedFactory
    interface Factory {
        fun create(existingId: UUID?): SupplierEditorViewModel
    }

    private companion object {
        /** The bounds of the server (PushRules): it refuses a longer text, and the change would never leave this phone. */
        const val MAX_NAME_LENGTH = 200
        const val MAX_NOTES_LENGTH = 2000
    }
}
