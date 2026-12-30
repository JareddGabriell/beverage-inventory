package app.beverageinventory.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Upsert
import java.util.UUID
import kotlinx.coroutines.flow.Flow

/** A draft with what was typed, also for products that are deleted by now. */
data class CountDraft(
    @Embedded val draft: CountDraftEntity,
    @Relation(parentColumn = "author_id", entityColumn = "author_id")
    val items: List<CountDraftItemEntity>,
)

/** The unfinished counts, one for each person. Deleting a draft deletes its items. */
@Dao
interface CountDraftDao {

    @Transaction
    @Query("SELECT * FROM count_draft WHERE author_id = :authorId")
    fun observe(authorId: UUID): Flow<CountDraft?>

    @Query("SELECT * FROM count_draft WHERE author_id = :authorId")
    suspend fun find(authorId: UUID): CountDraftEntity?

    /** Whether something is typed for a product that is not deleted. */
    @Query(
        "SELECT EXISTS(SELECT 1 FROM count_draft_item i JOIN product p ON p.id = i.product_id " +
            "WHERE i.author_id = :authorId AND p.deleted_at IS NULL)",
    )
    suspend fun hasItems(authorId: UUID): Boolean

    @Insert
    suspend fun insert(draft: CountDraftEntity)

    @Upsert
    suspend fun upsertItem(item: CountDraftItemEntity)

    @Query("DELETE FROM count_draft_item WHERE author_id = :authorId AND product_id = :productId")
    suspend fun deleteItem(authorId: UUID, productId: UUID)

    @Query("DELETE FROM count_draft WHERE author_id = :authorId")
    suspend fun delete(authorId: UUID)
}
