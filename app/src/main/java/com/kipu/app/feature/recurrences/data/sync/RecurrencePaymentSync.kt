package com.kipu.app.feature.recurrences.data.sync

import com.kipu.app.core.database.DatabaseTransactionRunner
import com.kipu.app.feature.recurrences.data.local.ExpectedPaymentDao
import com.kipu.app.feature.recurrences.data.local.ExpectedPaymentEntity
import com.kipu.app.feature.recurrences.data.remote.RecurrencePaymentResolution
import com.kipu.app.feature.recurrences.domain.GenerateExpectedPayments
import com.kipu.app.feature.recurrences.domain.RecurrenceRepository
import com.kipu.app.feature.recurrences.domain.paymentOperationId
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.first

class RecurrencePaymentSync @Inject constructor(
    private val dao: ExpectedPaymentDao,
    private val transactionRunner: DatabaseTransactionRunner,
    private val repository: RecurrenceRepository,
    private val generate: GenerateExpectedPayments,
    private val clock: Clock,
) {
    suspend fun outgoing(owner: String): List<RecurrencePaymentResolution> = dao.unsettledSync(owner).map {
        RecurrencePaymentResolution(it.recurrenceId, it.dueDate, it.status,
            it.matchedTransactionId, it.expectedAmountMinor, it.currency)
    }

    suspend fun apply(owner: String, resolution: RecurrencePaymentResolution) = transactionRunner {
        require(resolution.status in setOf("ATTENDED", "SKIPPED"))
        val existing = dao.findByDate(owner, resolution.recurrenceId, resolution.dueDate)
        // An offline confirmation may still need to publish its movement and supersede a skip.
        if (existing?.status == "ATTENDED" && resolution.status == "SKIPPED") return@transactionRunner
        val now = clock.millis()
        val updated = ExpectedPaymentEntity(
            id = existing?.id ?: paymentOperationId(resolution.recurrenceId, LocalDate.parse(resolution.dueDate)),
            ownerId = owner, recurrenceId = resolution.recurrenceId, dueDate = resolution.dueDate,
            expectedAmountMinor = resolution.amountMinor, currency = resolution.currency, status = resolution.status,
            matchedTransactionId = resolution.transactionId,
            matchedCandidateId = existing?.matchedCandidateId?.takeIf { existing.matchedTransactionId == resolution.transactionId },
            createdAt = existing?.createdAt ?: now, updatedAt = now, remoteSynced = true,
        )
        if (existing == null) dao.insertIfAbsent(updated) else dao.update(updated)
        repository.observe(owner, resolution.recurrenceId).first()?.let { generate(it) }
    }
}
