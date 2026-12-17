package com.kipu.app.feature.debts.data.sync

import androidx.room.withTransaction
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.accounts.data.remote.PullChangesResponseDto
import com.kipu.app.feature.accounts.data.remote.parseFeedInstant
import com.kipu.app.feature.accounts.data.remote.SyncFeedCursor
import com.kipu.app.feature.accounts.data.remote.SyncChangeItemDto
import com.kipu.app.feature.debts.data.local.DebtDao
import com.kipu.app.feature.debts.data.local.DebtEntity
import com.kipu.app.feature.debts.data.local.DebtEventEntity
import com.kipu.app.feature.debts.data.local.DebtInstallmentEntity
import com.kipu.app.feature.debts.data.local.DebtSyncCheckpointEntity
import com.kipu.app.feature.debts.domain.model.DebtEventType
import com.kipu.app.feature.debts.domain.model.DebtLifecycleStatus
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.movements.data.local.MovementDao
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

sealed interface DebtChangeApplyResult {
    data class Applied(val nextSequence: Long, val appliedChanges: Int) : DebtChangeApplyResult
    data class Conflict(val debtId: String, val localRevision: Long, val remoteRevision: Long) : DebtChangeApplyResult
    data class Rejected(val code: String) : DebtChangeApplyResult
}

@Singleton
class DebtChangeFeedApplier @Inject constructor(
    private val database: KipuDatabase,
    private val debtDao: DebtDao,
    private val movementDao: MovementDao,
    private val clock: Clock = Clock.systemUTC(),
) {
    suspend fun applyPage(userId: String, page: PullChangesResponseDto): DebtChangeApplyResult {
        if (userId.isBlank() || page.changes.size > MAX_PAGE_SIZE) {
            return DebtChangeApplyResult.Rejected("INVALID_SYNC_PAGE")
        }
        val checkpoint = debtDao.getSyncCheckpoint(userId)?.sequence ?: 0L
        if (!SyncFeedCursor.isValidPage(checkpoint, page)) return DebtChangeApplyResult.Rejected("SYNC_SEQUENCE_GAP")

        return try {
            database.withTransaction {
                val currentCheckpoint = debtDao.getSyncCheckpoint(userId)?.sequence ?: 0L
                if (currentCheckpoint != checkpoint) throw InvalidDebtChangePage("SYNC_CHECKPOINT_CHANGED")

                var applied = 0
                val conflicted = mutableSetOf<String>()
                page.changes.forEach { change ->
                    val debtId = if(change.entityType.equals("DEBT",true)) change.entityId
                        else (change.payload as? kotlinx.serialization.json.JsonObject)?.get("debt_id")?.jsonPrimitive?.contentOrNull
                    if(change.entityType.uppercase() in setOf("DEBT","DEBT_EVENT","DEBT_INSTALLMENT") && debtId != null && (debtId in conflicted || debtDao.getDebtIncludingDeleted(userId,debtId)?.syncState=="CONFLICT")) {
                        conflicted += debtId
                        saveConflictSnapshot(userId,debtId,change)
                        return@forEach
                    }
                    try {
                        when (change.entityType.uppercase()) {
                            "DEBT" -> if (change.operation.equals("DELETE", ignoreCase = true)) {
                                applyDebtDeleteChange(userId, change)
                            } else {
                                applyDebtChange(userId, change)
                            }
                            "DEBT_EVENT" -> applyEventChange(userId, change)
                            "DEBT_INSTALLMENT" -> applyInstallmentChange(userId, change)
                        }
                        applied += 1
                    } catch(stale: StaleDebtRevision) {
                        debtDao.updateSyncState(userId,stale.debtId,"CONFLICT")
                        database.debtOutboxDao().blockSuccessors(userId,stale.debtId,Long.MIN_VALUE,"")
                        saveConflictSnapshot(userId,stale.debtId,change)
                        conflicted += stale.debtId
                    }
                }
                if (page.changes.isNotEmpty()) {
                    debtDao.upsertSyncCheckpoint(
                        DebtSyncCheckpointEntity(userId, page.nextSequence, clock.millis()),
                    )
                }
                DebtChangeApplyResult.Applied(page.nextSequence, applied)
            }
        } catch (invalid: InvalidDebtChangePage) {
            DebtChangeApplyResult.Rejected(invalid.code)
        } catch(e: kotlinx.coroutines.CancellationException) { throw e
        } catch (_: Exception) {
            DebtChangeApplyResult.Rejected("INVALID_REMOTE_DEBT_CHANGE")
        }
    }

    suspend fun applyPendingSnapshots(userId: String, debtId: String): Boolean = database.withTransaction {
        val outbox = database.debtOutboxDao()
        val snapshots = outbox.getRemoteSnapshots(userId, debtId)
        if (snapshots.isEmpty()) return@withTransaction false
        // Parents and schedules precede the events that reference them; latest entity revision wins.
        val changes = snapshots.map { stored ->
            val value = json.parseToJsonElement(stored.payload).jsonObject
            SyncChangeItemDto(
                sequence = 0L,
                entityType = value.getValue("entity_type").jsonPrimitive.content,
                entityId = value.getValue("entity_id").jsonPrimitive.content,
                revision = value.getValue("revision").jsonPrimitive.content.toLong(),
                operation = value.getValue("operation").jsonPrimitive.content,
                payload = value["snapshot"],
            )
        }.groupBy { it.entityType to it.entityId }.values.map { versions -> versions.maxBy { it.revision } }
            .sortedBy { when (it.entityType.uppercase()) { "DEBT" -> 0; "DEBT_INSTALLMENT" -> 1; else -> 2 } }
        changes.forEach { change ->
            when (change.entityType.uppercase()) {
                "DEBT" -> {
                    val existing = debtDao.getDebtIncludingDeleted(userId, debtId)
                    if (existing == null || change.revision >= existing.revision) {
                        if (change.operation.equals("DELETE", true)) applyDebtDeleteChange(userId, change)
                        else applyDebtChange(userId, change, acceptRemote = true)
                    }
                }
                "DEBT_INSTALLMENT" -> {
                    val existing = debtDao.getInstallment(userId, debtId, change.entityId)
                    // Rollback can cancel a newly applied installment without changing its revision.
                    if (existing == null || change.revision >= existing.revision) {
                        applyInstallmentChange(userId, change, acceptRemote = true)
                    }
                }
                "DEBT_EVENT" -> applyEventChange(userId, change, acceptRemote = true)
                else -> throw InvalidDebtChangePage("INVALID_SNAPSHOT_TYPE")
            }
        }
        snapshots.forEach { outbox.updateResult(userId, it.operationId, "DISCARDED", 0, null, null, clock.millis()) }
        true
    }

    private suspend fun saveConflictSnapshot(
        userId: String,
        debtId: String,
        change: SyncChangeItemDto,
        deferred: Boolean = false,
    ) {
        val remote=change.payload as? kotlinx.serialization.json.JsonObject
            ?: throw InvalidDebtChangePage("DEBT_PAYLOAD_REQUIRED")
        if(remote["user_id"]?.jsonPrimitive?.contentOrNull!=userId || remote["id"]?.jsonPrimitive?.contentOrNull!=change.entityId) {
            throw InvalidDebtChangePage("DEBT_SNAPSHOT_OWNER_MISMATCH")
        }
        val payload=buildJsonObject {
            put("entity_type",change.entityType)
            put("entity_id",change.entityId)
            put("operation",change.operation)
            put("revision",change.revision)
            change.payload?.let { put("snapshot",it) }
        }.toString()
        database.debtOutboxDao().saveRemoteSnapshot(com.kipu.app.feature.debts.data.local.DebtOutboxEntity(
            userId=userId,operationId="remote-snapshot:${change.entityType}:${change.entityId}:${change.revision}",debtId=debtId,
            commandType="REMOTE_SNAPSHOT",requestHash="",payload=payload,state="CONFLICT",
            lastErrorCode=if (deferred) "DEFERRED_PENDING_REVISION" else "REMOTE_REVISION_CONFLICT",
            createdAt=clock.millis(),updatedAt=clock.millis(),
        ))
    }

    internal suspend fun savePrincipalConflict(userId: String, debtId: String, revision: Long, snapshot: kotlinx.serialization.json.JsonObject) {
        saveConflictSnapshot(userId, debtId, SyncChangeItemDto(0L, "DEBT", debtId, revision, "UPSERT", snapshot))
    }

    private suspend fun applyDebtChange(userId: String, change: SyncChangeItemDto, acceptRemote: Boolean = false) {

        val payload = change.payload ?: throw InvalidDebtChangePage("DEBT_PAYLOAD_REQUIRED")
        val remote = json.decodeFromJsonElement<RemoteDebtDto>(payload)
        if (remote.userId != userId || remote.id != change.entityId || remote.revision != change.revision) {
            throw InvalidDebtChangePage("DEBT_OWNER_OR_REVISION_MISMATCH")
        }
        val obligation = runCatching { DebtObligationType.valueOf(remote.obligationType) }.getOrNull()
            ?: throw InvalidDebtChangePage("INVALID_DEBT_TYPE")
        val status = runCatching { DebtLifecycleStatus.valueOf(remote.status) }.getOrNull()
            ?: throw InvalidDebtChangePage("INVALID_DEBT_STATUS")
        if (remote.totalMinor <= 0L || remote.currencyCode !in SUPPORTED_CURRENCIES || remote.revision <= 0L) {
            throw InvalidDebtChangePage("INVALID_DEBT_VALUE")
        }
        val openedOn = runCatching { LocalDate.parse(remote.openedOn) }.getOrNull()
            ?: throw InvalidDebtChangePage("INVALID_DEBT_OPENED_ON")
        val dueDate = remote.dueDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (remote.dueDate != null && dueDate == null) throw InvalidDebtChangePage("INVALID_DEBT_DUE_DATE")
        if (remote.reminderLeadDays != null && remote.reminderLeadDays !in 0..365) {
            throw InvalidDebtChangePage("INVALID_REMINDER_LEAD_DAYS")
        }

        val existing = debtDao.getDebtIncludingDeleted(userId, remote.id)
        if (!acceptRemote && deferPendingDebtChange(existing, change)) return
        if (!acceptRemote && existing != null && remote.revision < existing.revision) {
            if (existing.syncState == "SYNCED") return
            throw StaleDebtRevision(remote.id, existing.revision, remote.revision)
        }
        val entity = DebtEntity(
            id = remote.id,
            userId = userId,
            obligationType = obligation.name,
            counterpartyName = remote.counterpartyName,
            totalMinor = remote.totalMinor,
            currencyCode = remote.currencyCode,
            openedOn = openedOn.toString(),
            openingMode = remote.openingMode,
            dueDate = dueDate?.toString(),
            reminderLeadDays = remote.reminderLeadDays,
            notes = remote.notes,
            status = status.name,
            syncState = "SYNCED",
            revision = remote.revision,
            deletedAt = remote.deletedAt?.let(::parseInstantMillis),
            createdAt = remote.createdAt?.let(::parseInstantMillis) ?: existing?.createdAt ?: clock.millis(),
            updatedAt = remote.updatedAt?.let(::parseInstantMillis) ?: clock.millis(),
            originalLoanPrincipalMinor = remote.originalLoanPrincipalMinor,
            fixedPaymentMinor = remote.fixedPaymentMinor,
            loanPeriodicRate = remote.loanPeriodicRate,
            loanInstallmentCount = remote.loanInstallmentCount,
            loanPreviouslyPaid = remote.loanPreviouslyPaid,
            loanFrequency = remote.loanFrequency,
        )
        if (!acceptRemote && existing != null && remote.revision == existing.revision) {
            if (!sameDebtContent(existing, entity)) {
                if (existing.syncState != "SYNCED") {
                    throw StaleDebtRevision(remote.id, existing.revision, remote.revision)
                }
                throw InvalidDebtChangePage("DEBT_REVISION_REUSED")
            }
            if (existing.syncState != "SYNCED") debtDao.updateDebt(entity.copy(createdAt = existing.createdAt))
            return
        }
        if (!acceptRemote && existing != null && existing.syncState != "SYNCED") {
            throw StaleDebtRevision(remote.id, existing.revision, remote.revision)
        }
        debtDao.upsertDebt(entity.copy(createdAt = existing?.createdAt ?: entity.createdAt))
        if (existing != null && entity.revision > existing.revision &&
            entity.openingMode == "HISTORICAL" && entity.loanInstallmentCount != null &&
            existing.totalMinor != entity.totalMinor
        ) {
            debtDao.getEvents(userId, entity.id).filter { it.isHistoricalDisbursement() }.forEach { opening ->
                debtDao.upsertEvent(opening.copy(amountMinor = entity.totalMinor))
            }
        }
    }

    private suspend fun deferPendingDebtChange(debt: DebtEntity?, change: SyncChangeItemDto): Boolean {
        if (debt?.syncState != "PENDING" || change.revision > debt.revision) return false
        val outbox = database.debtOutboxDao()
        val command = outbox.getEarliestUnresolvedCommand(debt.userId, debt.id)
        if (command != null) {
            val baseRevision = movementDao.getReceipt(debt.userId, command.operationId)?.expectedRevision
            if (baseRevision == null || change.revision > baseRevision) {
                // An equal optimistic revision can describe another device's write, not our own echo.
                saveConflictSnapshot(debt.userId, debt.id, change, deferred = true)
            }
            return true
        }
        if (outbox.hasActiveSettlementVoid(debt.userId, debt.id)) return true
        // Post-ACK window: older pre-void feed rows can arrive before the void's own server revision.
        return change.revision < debt.revision && outbox.hasSyncedSettlementVoid(debt.userId, debt.id)
    }

    private fun DebtEventEntity.isHistoricalDisbursement(): Boolean =
        eventType == DebtEventType.DISBURSEMENT.name && transactionId == null &&
            interestTransactionId == null && installmentId == null && (principalDeltaMinor ?: 0L) == 0L

    private suspend fun applyDebtDeleteChange(userId: String, change: SyncChangeItemDto) {
        val payload = change.payload ?: throw InvalidDebtChangePage("DEBT_DELETE_PAYLOAD_REQUIRED")
        val remote = json.decodeFromJsonElement<RemoteDebtDeletionDto>(payload)
        if (remote.userId != userId || remote.id != change.entityId || remote.revision != change.revision) {
            throw InvalidDebtChangePage("DEBT_DELETE_OWNER_OR_REVISION_MISMATCH")
        }
        val existing = debtDao.getDebtIncludingDeleted(userId, remote.id) ?: return
        if (deferPendingDebtChange(existing, change)) return
        if (remote.revision < existing.revision) throw StaleDebtRevision(remote.id, existing.revision, remote.revision)
        val events = debtDao.getEvents(userId, remote.id)
        if (events.isNotEmpty()) {
            throw InvalidDebtChangePage("REMOTE_DELETE_WOULD_REMOVE_FINANCIAL_HISTORY")
        }
        val installmentIds = debtDao.getInstallments(userId, remote.id).map { it.id }
        debtDao.deleteUnreferencedInstallments(userId, remote.id)
        if (debtDao.deleteDebtIfUnreferenced(userId, remote.id) != 1) {
            throw InvalidDebtChangePage("REMOTE_DELETE_DEBT_STILL_REFERENCED")
        }
        installmentIds.forEach { database.localReminderEventDao().tombstoneSource(userId, it, clock.instant()) }
    }

    private suspend fun applyEventChange(userId: String, change: SyncChangeItemDto, acceptRemote: Boolean = false) {
        if (change.operation.equals("DELETE", ignoreCase = true)) {
            throw InvalidDebtChangePage("DEBT_HISTORY_CANNOT_BE_DELETED")
        }
        val payload = change.payload ?: throw InvalidDebtChangePage("DEBT_EVENT_PAYLOAD_REQUIRED")
        val remote = json.decodeFromJsonElement<RemoteDebtEventDto>(payload)
        if (remote.userId != userId || remote.id != change.entityId) {
            throw InvalidDebtChangePage("DEBT_EVENT_OWNER_MISMATCH")
        }
        val eventType = runCatching { DebtEventType.valueOf(remote.eventType) }.getOrNull()
            ?: throw InvalidDebtChangePage("INVALID_DEBT_EVENT_TYPE")
        if (remote.amountMinor < 0L || debtDao.getDebtIncludingDeleted(userId, remote.debtId) == null) {
            throw InvalidDebtChangePage("INVALID_DEBT_EVENT_REFERENCE")
        }
        if (remote.transactionId != null && movementDao.getTransactionById(userId, remote.transactionId) == null) {
            throw InvalidDebtChangePage("MISSING_LINKED_TRANSACTION")
        }
        if (remote.interestTransactionId != null && movementDao.getTransactionById(userId, remote.interestTransactionId) == null) {
            throw InvalidDebtChangePage("MISSING_LINKED_INTEREST_TRANSACTION")
        }
        if (remote.installmentId != null && debtDao.getInstallment(userId, remote.debtId, remote.installmentId) == null) {
            throw InvalidDebtChangePage("MISSING_LINKED_INSTALLMENT")
        }
        val event = DebtEventEntity(
            id = remote.id,
            userId = userId,
            debtId = remote.debtId,
            transactionId = remote.transactionId,
            interestTransactionId = remote.interestTransactionId,
            installmentId = remote.installmentId,
            eventType = eventType.name,
            amountMinor = remote.amountMinor,
            principalDeltaMinor = remote.principalDeltaMinor,
            occurredAt = parseInstantMillis(remote.occurredAt),
            createdAt = remote.createdAt?.let(::parseInstantMillis) ?: clock.millis(),
        )
        val existing = debtDao.getEvent(userId, remote.id)
        if (!acceptRemote && existing != null && !sameEventContent(existing, event)) {
            val debt = debtDao.getDebtIncludingDeleted(userId, remote.debtId)
            if (existing.isHistoricalDisbursement() && debt?.openingMode == "HISTORICAL" &&
                debt.loanInstallmentCount != null && sameEventContent(existing.copy(amountMinor = event.amountMinor), event)
            ) {
                // The RPC emits the event first, at constant revision 1. Only a newer parent
                // can authorize the amount change, even when it lands on a later page.
                return
            }
            throw InvalidDebtChangePage("DEBT_EVENT_ID_REUSED")
        }
        if (existing == null) {
            debtDao.insertEvent(event)
        } else if (acceptRemote || existing.createdAt != event.createdAt) {
            debtDao.upsertEvent(event)
        }
    }

    private suspend fun applyInstallmentChange(userId: String, change: SyncChangeItemDto, acceptRemote: Boolean = false) {
        if (change.operation.equals("DELETE", ignoreCase = true)) {
            throw InvalidDebtChangePage("DEBT_INSTALLMENT_HISTORY_CANNOT_BE_DELETED")
        }
        val payload = change.payload ?: throw InvalidDebtChangePage("DEBT_INSTALLMENT_PAYLOAD_REQUIRED")
        val remote = json.decodeFromJsonElement<RemoteDebtInstallmentDto>(payload)
        if (remote.userId != userId || remote.id != change.entityId ||
            remote.installmentNumber <= 0 || remote.amountMinor < 0L
        ) throw InvalidDebtChangePage("INVALID_DEBT_INSTALLMENT")
        val parent = debtDao.getDebtIncludingDeleted(userId, remote.debtId)
            ?: throw InvalidDebtChangePage("INVALID_DEBT_INSTALLMENT")
        val dueDate = runCatching { LocalDate.parse(remote.dueDate) }.getOrNull()
            ?: throw InvalidDebtChangePage("INVALID_DEBT_INSTALLMENT_DATE")
        val existing = debtDao.getInstallment(userId, remote.debtId, remote.id)
        // Installments have independent revisions. Keep new/newer rows available for feed events.
        val outbox = database.debtOutboxDao()
        if (!acceptRemote && existing != null && change.revision <= existing.revision &&
            parent.syncState == "PENDING" && outbox.hasActiveSettlementVoid(userId, parent.id)
        ) return
        if (!acceptRemote && outbox.hasUnresolvedDebtCommand(userId, parent.id)) {
            // Rollback can overwrite or cancel even installments already applied from the feed.
            saveConflictSnapshot(userId, parent.id, change, deferred = true)
            // Keep applying new/newer rows so feed events can reference them before resolution.
            if (parent.syncState == "PENDING" && existing != null && change.revision <= existing.revision) return
        }
        if (!acceptRemote && existing != null && change.revision < existing.revision) {
            if (parent.syncState == "SYNCED") return
            if (parent.syncState == "PENDING" && outbox.hasSyncedSettlementVoid(userId, parent.id)) return
            throw StaleDebtRevision(remote.debtId, existing.revision, change.revision)
        }
        val installment = DebtInstallmentEntity(
            id = remote.id,
            userId = userId,
            debtId = remote.debtId,
            installmentNumber = remote.installmentNumber,
            dueDate = dueDate.toString(),
            amountMinor = remote.amountMinor,
            status = remote.status,
            revision = change.revision,
            deletedAt = remote.deletedAt?.let(::parseInstantMillis),
            createdAt = remote.createdAt?.let(::parseInstantMillis) ?: existing?.createdAt ?: clock.millis(),
            updatedAt = remote.updatedAt?.let(::parseInstantMillis) ?: clock.millis(),
            plannedInterestMinor = remote.plannedInterestMinor,
        )
        if (!acceptRemote && existing != null && change.revision == existing.revision &&
            existing.copy(createdAt = installment.createdAt, updatedAt = installment.updatedAt) != installment) {
            throw InvalidDebtChangePage("DEBT_INSTALLMENT_REVISION_REUSED")
        }
        debtDao.upsertInstallment(installment)
    }

    private fun sameDebtContent(left: DebtEntity, right: DebtEntity): Boolean =
        left.obligationType == right.obligationType &&
            left.counterpartyName == right.counterpartyName &&
            left.totalMinor == right.totalMinor &&
            left.currencyCode == right.currencyCode &&
            left.openedOn == right.openedOn &&
            left.openingMode == right.openingMode &&
            left.dueDate == right.dueDate &&
            left.reminderLeadDays == right.reminderLeadDays &&
            left.notes == right.notes &&
            left.status == right.status &&
            left.deletedAt == right.deletedAt &&
            left.originalLoanPrincipalMinor == right.originalLoanPrincipalMinor &&
            left.fixedPaymentMinor == right.fixedPaymentMinor &&
            left.loanPeriodicRate == right.loanPeriodicRate &&
            left.loanInstallmentCount == right.loanInstallmentCount &&
            left.loanPreviouslyPaid == right.loanPreviouslyPaid &&
            left.loanFrequency == right.loanFrequency

    private fun sameEventContent(left: DebtEventEntity, right: DebtEventEntity): Boolean =
        left.userId == right.userId &&
            left.debtId == right.debtId &&
            left.transactionId == right.transactionId &&
            left.interestTransactionId == right.interestTransactionId &&
            left.installmentId == right.installmentId &&
            left.eventType == right.eventType &&
            left.amountMinor == right.amountMinor &&
            left.principalDeltaMinor == right.principalDeltaMinor &&
            left.occurredAt == right.occurredAt

    private fun parseInstantMillis(value: String): Long =
        runCatching { parseFeedInstant(value).toEpochMilli() }.getOrElse {
            runCatching { LocalDate.parse(value).atStartOfDay(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).toInstant().toEpochMilli() }
                .getOrElse { throw InvalidDebtChangePage("INVALID_REMOTE_TIMESTAMP") }
        }

    private class InvalidDebtChangePage(val code: String) : RuntimeException()
    private class StaleDebtRevision(val debtId: String, val localRevision: Long, val remoteRevision: Long) : RuntimeException()

    private companion object {
        const val MAX_PAGE_SIZE = 100
        val SUPPORTED_CURRENCIES = setOf("PEN", "USD")
        val json = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
private data class RemoteDebtDto(
    @SerialName("id") val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("obligation_type") val obligationType: String,
    @SerialName("counterparty_name") val counterpartyName: String,
    @SerialName("total_minor") val totalMinor: Long,
    @SerialName("currency_code") val currencyCode: String,
    @SerialName("opened_on") val openedOn: String,
    @SerialName("opening_mode") val openingMode: String = "HISTORICAL",
    @SerialName("due_date") val dueDate: String? = null,
    @SerialName("reminder_lead_days") val reminderLeadDays: Int? = null,
    @SerialName("notes") val notes: String? = null,
    @SerialName("status") val status: String,
    @SerialName("revision") val revision: Long,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("original_loan_principal_minor") val originalLoanPrincipalMinor: Long? = null,
    @SerialName("fixed_payment_minor") val fixedPaymentMinor: Long? = null,
    @SerialName("loan_periodic_rate") val loanPeriodicRate: Double? = null,
    @SerialName("loan_installment_count") val loanInstallmentCount: Int? = null,
    @SerialName("loan_previously_paid") val loanPreviouslyPaid: Int? = null,
    @SerialName("loan_frequency") val loanFrequency: String? = null,
)

@Serializable
private data class RemoteDebtDeletionDto(
    @SerialName("id") val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("revision") val revision: Long,
)

@Serializable
private data class RemoteDebtEventDto(
    @SerialName("id") val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("debt_id") val debtId: String,
    @SerialName("transaction_id") val transactionId: String? = null,
    @SerialName("interest_transaction_id") val interestTransactionId: String? = null,
    @SerialName("installment_id") val installmentId: String? = null,
    @SerialName("event_type") val eventType: String,
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("principal_delta_minor") val principalDeltaMinor: Long? = null,
    @SerialName("occurred_at") val occurredAt: String,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
private data class RemoteDebtInstallmentDto(
    @SerialName("id") val id: String,
    @SerialName("user_id") val userId: String,
    @SerialName("debt_id") val debtId: String,
    @SerialName("installment_number") val installmentNumber: Int,
    @SerialName("due_date") val dueDate: String,
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("status") val status: String,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("planned_interest_minor") val plannedInterestMinor: Long? = null,
)
