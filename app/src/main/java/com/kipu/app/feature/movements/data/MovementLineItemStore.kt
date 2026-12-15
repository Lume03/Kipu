package com.kipu.app.feature.movements.data

import androidx.room.withTransaction
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.core.sync.OutboxPolicy
import com.kipu.app.feature.movements.data.local.MovementLineItemCommand
import com.kipu.app.feature.movements.data.local.MovementLineItemEntity
import com.kipu.app.feature.movements.data.local.MovementReceiptKey
import com.kipu.app.feature.movements.data.remote.MovementApi
import com.kipu.app.feature.movements.data.remote.MovementApiResponse
import com.kipu.app.feature.movements.data.remote.RemoteMovementLineItem
import com.kipu.app.feature.movements.data.sync.MovementSyncScheduler
import com.kipu.app.feature.movements.data.sync.ownerRequest
import com.kipu.app.feature.movements.data.sync.ownerTransaction
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import com.kipu.app.feature.movements.domain.model.MovementMutationResult
import com.kipu.app.feature.movements.domain.model.MovementRevisionCommand
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class MovementLineItemStore @Inject constructor(
    private val db: KipuDatabase,
    private val session: SessionCoordinator,
    private val api: MovementApi,
    private val scheduler: MovementSyncScheduler,
) {
    private val dao get() = db.movementLineItemDao()
    private val network = Mutex()

    fun observe(owner: String, id: String) = dao.observe(owner, id).map { rows ->
        rows.map { it.toItem() }
    }

    internal suspend fun hasReceipt(owner: String, key: String): Boolean =
        dao.hasReceipt(owner, key) || (ownerRequest(session, owner) {
            api.hasReceipt(owner, key)
        } as? MovementApiResponse.Success)?.data?.isNotEmpty() == true

    internal suspend fun cachedSnapshot(owner: String, id: String): List<MovementLineItem>? =
        db.withTransaction {
            val items = dao.list(owner, id).map { it.toItem() }
            items.takeIf { it.isNotEmpty() || dao.command(owner, id) != null }
        }

    /** Register and consume the local proposal in the same transaction as its optional details. */
    internal suspend fun <T> register(
        owner: String,
        proposalId: String?,
        unavailable: T,
        save: suspend () -> T,
        receiptKeys: List<String?> = emptyList(),
        savedItems: suspend (T) -> List<Pair<String, List<MovementLineItem>>>,
    ): T {
        var committedMovement = false
        val result = db.withTransaction {
            check((session.localAccess.value as? LocalAccess.Available)?.userId == owner)
            val history = db.assistantHistoryDao()
            if (proposalId != null && !history.isActionReady(owner, proposalId)) return@withTransaction unavailable
            val registration = save()
            val saved = savedItems(registration)
            if (saved.isNotEmpty()) {
                if (proposalId != null) check(history.registerAction(owner, proposalId, saved.first().first) == 1)
                for ((index, entry) in saved.withIndex()) {
                    val (id, items) = entry
                    val key = receiptKeys.getOrNull(index)
                    if (key != null) dao.insertReceiptKey(MovementReceiptKey(owner, id, key))
                    if (items.isNotEmpty() || key != null) replaceLocal(owner, id, items)
                }
                check((session.localAccess.value as? LocalAccess.Available)?.userId == owner)
                committedMovement = true
            }
            registration
        }
        // Enqueue after commit so a worker can see both the transaction and its dependent command.
        if (committedMovement) runCatching { scheduler.scheduleSync(owner) }
        return result
    }

    /** Commit the revision and its receipt replacement together, including a receipt cleared by the user. */
    internal suspend fun revise(
        owner: String,
        command: MovementRevisionCommand.Revise,
        original: List<MovementLineItem>,
        replacement: List<MovementLineItem>,
        save: suspend () -> MovementMutationResult,
    ): MovementMutationResult {
        val id = command.transactionId
        val result = ownerTransaction(db, session, owner) {
            check((session.localAccess.value as? LocalAccess.Available)?.userId == owner)
            if (dao.list(owner, id).map { it.toItem() } != original) {
                return@ownerTransaction MovementMutationResult.Rejected("LINE_ITEMS_CHANGED")
            }
            val revision = save()
            if (revision is MovementMutationResult.Success && !revision.isDuplicate) {
                com.kipu.app.feature.movements.data.local.savePreviousUnsentLineItems(db, owner, id, command.idempotencyKey)
                replaceLocal(owner, id, replacement, requestId = command.idempotencyKey)
                check((session.localAccess.value as? LocalAccess.Available)?.userId == owner)
            }
            revision
        }
        if (result is MovementMutationResult.Success && !result.isDuplicate) {
            // Schedule after both commands are visible to the sync worker.
            runCatching { scheduler.scheduleSync(owner) }
        }
        return result
    }

    private suspend fun replaceLocal(
        owner: String,
        id: String,
        items: List<MovementLineItem>,
        requestId: String = UUID.randomUUID().toString(),
    ) {
        require(items.size <= MovementLineItem.MAX_ITEMS && items.all { it.isValid })
        val movement = checkNotNull(db.movementDao().getTransactionById(owner, id))
        dao.delete(owner, id)
        if (items.isNotEmpty()) {
            dao.insert(items.mapIndexed { index, item ->
                MovementLineItemEntity(owner, id, index, item.description.trim(), item.quantity, item.amountMinor, movement.currencyCode)
            })
        }
        dao.enqueue(MovementLineItemCommand(owner, id, requestId))
    }

    private fun MovementLineItemEntity.toItem() = MovementLineItem(description, quantity, amountMinor)

    internal suspend fun push(owner: String): Boolean = network.withLock {
        var retry = false
        for (command in dao.ready(owner)) {
            val (rows, receiptKey) = ownerTransaction(db, session, owner) {
                if (dao.command(owner, command.transactionId) != command) null
                else dao.list(owner, command.transactionId) to dao.receiptKey(owner, command.transactionId)
            } ?: continue
            val payload = rows.map {
                RemoteMovementLineItem(it.position, it.description, it.quantity, it.amountMinor, it.currency)
            }
            val response = ownerRequest(session, owner) {
                api.replaceLineItems(owner, command.transactionId, command.requestId, payload, receiptKey)
            }
            when {
                response is MovementApiResponse.Success && response.data.status in setOf("APPLIED", "DUPLICATE") ->
                    ownerTransaction(db, session, owner) { dao.acknowledge(owner, command.transactionId, command.requestId) }
                response is MovementApiResponse.Error && OutboxPolicy.classify(httpStatus = response.statusCode) in
                    setOf(OutboxPolicy.Failure.PERMANENT, OutboxPolicy.Failure.CONFLICT) ->
                    ownerTransaction(db, session, owner) {
                        dao.reject(owner, command.transactionId, command.requestId, "HTTP_${response.statusCode}")
                    }
                else -> retry = true
            }
        }
        !retry && !dao.waitingForParent(owner)
    }

    internal suspend fun registerCredit(
        owner: String, proposalId: String?, operationId: String, items: List<MovementLineItem>,
        receiptKey: String? = null,
        receiptImage: Boolean = false,
        save: suspend () -> Result<Unit>,
    ): Result<Unit> = register(owner, proposalId, Result.failure(IllegalStateException("Proposal unavailable")), save, listOf(receiptKey)) { result ->
        if (result.isFailure) emptyList()
        else {
            val id = checkNotNull(db.movementDao().getReceipt(owner, operationId)?.transactionId)
            if (receiptImage) db.movementDao().setCaptureSource(owner, id, "OCR")
            listOf(id to items)
        }
    }

    /** Pull a full snapshot for the opened transaction, retaining edits still queued locally. */
    suspend fun refresh(owner: String, id: String): Boolean = network.withLock {
        if (dao.command(owner, id) != null) return@withLock true
        val response = ownerRequest(session, owner) { api.fetchLineItems(owner, id) }
        if (response !is MovementApiResponse.Success) return@withLock false
        ownerTransaction(db, session, owner) {
            if (dao.command(owner, id) != null) return@ownerTransaction true
            val movement = db.movementDao().getTransactionById(owner, id) ?: return@ownerTransaction false
            val items = response.data
            if (items.size > MovementLineItem.MAX_ITEMS || items.withIndex().any { (index, row) ->
                    row.position != index || row.currency != movement.currencyCode || !row.item.isValid
                }) return@ownerTransaction false
            val snapshot = items.map { row ->
                MovementLineItemEntity(owner, id, row.position, row.description, row.quantity, row.amountMinor, row.currency)
            }
            if (dao.list(owner, id) != snapshot) {
                dao.delete(owner, id)
                if (snapshot.isNotEmpty()) dao.insert(snapshot)
            }
            true
        }
    }
}
