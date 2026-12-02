package com.kipu.app.feature.assistant.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.withTransaction
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.budgets.domain.Budget
import com.kipu.app.feature.budgets.domain.BudgetError
import com.kipu.app.feature.budgets.domain.BudgetOutcome
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow

internal const val SUGGESTED_BUDGET_ROLE = "presupuesto_sugerido"

@Entity(tableName = "assistant_conversation", indices = [Index("ownerId", "updatedAt")])
data class AssistantConversation(
    @PrimaryKey val id: String,
    val ownerId: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val origin: String,
)

@Entity(
    tableName = "assistant_message",
    foreignKeys = [ForeignKey(
        entity = AssistantConversation::class,
        parentColumns = ["id"],
        childColumns = ["conversationId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("conversationId", "createdAt")],
)
data class AssistantMessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val text: String,
    val blocksJson: String,
    val toolResultsJson: String,
    val createdAt: Long,
    val status: String,
    val registeredMovementId: String? = null,
)

@Dao
interface AssistantHistoryDao {
    @Query("SELECT * FROM assistant_conversation WHERE ownerId = :owner ORDER BY updatedAt DESC, id")
    fun list(owner: String): Flow<List<AssistantConversation>>

    @Query("SELECT * FROM assistant_conversation WHERE ownerId = :owner AND id = :id")
    suspend fun get(owner: String, id: String): AssistantConversation?

    @Query("""
        SELECT m.* FROM assistant_message m JOIN assistant_conversation c ON m.conversationId = c.id
        WHERE c.ownerId = :owner AND c.id = :id ORDER BY m.createdAt, m.rowid
    """)
    fun open(owner: String, id: String): Flow<List<AssistantMessageEntity>>

    @Query("""
        SELECT m.* FROM assistant_message m JOIN assistant_conversation c ON m.conversationId = c.id
        WHERE c.ownerId = :owner AND c.id = :id AND m.id != :excludedId
        AND m.role IN ('usuario', 'asistente')
        AND m.status IN ('ready', 'action_claimed', 'action_done', 'action_followed')
        AND (trim(m.text) != '' OR m.blocksJson != '[]')
        ORDER BY m.createdAt DESC, m.rowid DESC LIMIT 11
    """)
    suspend fun recentContext(owner: String, id: String, excludedId: String): List<AssistantMessageEntity>

    @Insert
    suspend fun insert(conversation: AssistantConversation)

    @Insert
    suspend fun insert(message: AssistantMessageEntity)

    @Query("UPDATE assistant_conversation SET title = :title WHERE ownerId = :owner AND id = :id")
    suspend fun rename(owner: String, id: String, title: String)

    @Query("UPDATE assistant_conversation SET updatedAt = :updatedAt WHERE ownerId = :owner AND id = :id")
    suspend fun touch(owner: String, id: String, updatedAt: Long)

    @Query("""
        UPDATE assistant_message SET status = :status WHERE id = :id AND conversationId IN
        (SELECT id FROM assistant_conversation WHERE ownerId = :owner)
    """)
    suspend fun status(owner: String, id: String, status: String)

    @Query("""
        UPDATE assistant_message SET status = 'action_claimed' WHERE id = :id AND role = 'asistente'
        AND status = 'ready' AND conversationId IN (SELECT id FROM assistant_conversation WHERE ownerId = :owner)
    """)
    suspend fun claimAction(owner: String, id: String): Int

    @Query("""
        SELECT EXISTS(SELECT 1 FROM assistant_message m JOIN assistant_conversation c ON m.conversationId = c.id
        WHERE c.ownerId = :owner AND m.id = :id AND m.role = 'asistente' AND m.status = 'ready')
    """)
    suspend fun isActionReady(owner: String, id: String): Boolean

    @Query("""
        UPDATE assistant_message SET status = 'action_done', registeredMovementId = :movementId
        WHERE id = :id AND role = 'asistente' AND status = 'ready'
        AND conversationId IN (SELECT id FROM assistant_conversation WHERE ownerId = :owner)
    """)
    suspend fun registerAction(owner: String, id: String, movementId: String): Int

    @Query("""
        SELECT EXISTS(SELECT 1 FROM assistant_message m JOIN assistant_conversation c ON m.conversationId = c.id
        WHERE c.ownerId = :owner AND m.id = :id AND m.role IN ('presupuesto_sugerido', 'asistente') AND m.status = 'ready')
    """)
    suspend fun isBudgetProposalReady(owner: String, id: String): Boolean

    @Query("""
        UPDATE assistant_message SET status = 'action_followed' WHERE id = :id AND role = 'asistente'
        AND status = 'ready' AND conversationId IN (SELECT id FROM assistant_conversation WHERE ownerId = :owner)
    """)
    suspend fun followAction(owner: String, id: String): Int

    @Query("""
        UPDATE assistant_message SET status = 'failed' WHERE id = :id AND status = 'pending'
        AND conversationId IN (SELECT id FROM assistant_conversation WHERE ownerId = :owner)
    """)
    suspend fun failPendingTurn(owner: String, id: String)

    @Query("DELETE FROM assistant_conversation WHERE ownerId = :owner AND id = :id")
    suspend fun delete(owner: String, id: String)

    @Query("DELETE FROM assistant_conversation WHERE ownerId = :owner")
    suspend fun deleteAll(owner: String)
}

/** Called from the owner lifecycle even when the assistant has never been opened in this process. */
class ClearAssistantHistory @Inject constructor(private val database: KipuDatabase) {
    suspend operator fun invoke(owner: String) = database.assistantHistoryDao().deleteAll(owner)
}

class AssistantHistory @Inject constructor(
    private val database: KipuDatabase,
    private val session: SessionCoordinator,
) {
    private val dao get() = database.assistantHistoryDao()

    fun list(owner: String) = dao.list(owner)
    fun open(owner: String, id: String) = dao.open(owner, id)
    internal suspend fun recentContext(owner: String, id: String, excludedId: String) =
        dao.recentContext(owner, id, excludedId).asReversed()
    suspend fun get(owner: String, id: String) = dao.get(owner, id)

    suspend fun create(owner: String, title: String, origin: String): AssistantConversation = database.withTransaction {
        checkOwner(owner)
        val now = System.currentTimeMillis()
        AssistantConversation(UUID.randomUUID().toString(), owner, title.trim(), now, now, origin).also { dao.insert(it) }
    }

    suspend fun rename(owner: String, id: String, title: String) = dao.rename(owner, id, title.trim())
    internal suspend fun touch(owner: String, id: String) = dao.touch(owner, id, System.currentTimeMillis())
    suspend fun delete(owner: String, id: String) = dao.delete(owner, id)
    suspend fun deleteAll(owner: String) = dao.deleteAll(owner)
    internal suspend fun status(owner: String, id: String, status: String) = dao.status(owner, id, status)
    internal suspend fun failPendingTurn(owner: String, id: String) = dao.failPendingTurn(owner, id)

    internal suspend fun claimAction(owner: String, id: String): Boolean = database.withTransaction {
        checkOwner(owner)
        dao.claimAction(owner, id) == 1
    }

    /** Keep consumption and the local budget write in the same transaction, including saves from Edit. */
    internal suspend fun createSuggestedBudget(
        owner: String, proposalId: String, save: suspend () -> BudgetOutcome<Budget>,
    ): BudgetOutcome<Budget> = database.withTransaction {
        checkOwner(owner)
        if (!dao.isBudgetProposalReady(owner, proposalId)) {
            return@withTransaction BudgetOutcome.Rejected(BudgetError.AlreadyExists)
        }
        save().also { result ->
            if (result is BudgetOutcome.Success) {
                check(result.value.id == proposalId && result.value.ownerId == owner)
                checkOwner(owner)
                if (dao.registerAction(owner, proposalId, result.value.id) == 0) {
                    dao.status(owner, proposalId, "action_done")
                }
            }
        }
    }

    internal suspend fun finishTurn(owner: String, userMessageId: String, reply: AssistantMessageEntity) =
        finishReceiptBatch(owner, userMessageId, listOf(reply))

    internal suspend fun finishReceiptBatch(owner: String, userMessageId: String, replies: List<AssistantMessageEntity>) =
        database.withTransaction {
            for (reply in replies) append(owner, reply)
            dao.status(owner, userMessageId, "ready")
        }

    internal suspend fun followProposal(
        owner: String, previousId: String, answer: AssistantMessageEntity, reply: AssistantMessageEntity,
    ): Boolean = database.withTransaction {
        checkOwner(owner)
        if (dao.followAction(owner, previousId) != 1) return@withTransaction false
        append(owner, answer)
        append(owner, reply)
        true
    }

    internal suspend fun append(owner: String, message: AssistantMessageEntity) = database.withTransaction {
        checkOwner(owner)
        checkNotNull(dao.get(owner, message.conversationId))
        dao.insert(message)
        dao.touch(owner, message.conversationId, message.createdAt)
    }

    private fun checkOwner(owner: String) {
        check((session.localAccess.value as? LocalAccess.Available)?.userId == owner &&
            session.currentOwner?.verifiedUserId == owner)
    }
}
