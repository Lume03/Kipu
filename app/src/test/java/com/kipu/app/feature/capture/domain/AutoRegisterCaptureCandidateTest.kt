package com.kipu.app.feature.capture.domain

import com.kipu.app.feature.accounts.domain.usecase.ConfirmCreditPurchase
import com.kipu.app.feature.accounts.data.local.AccountDao
import com.kipu.app.feature.capture.data.CaptureSavedNotifier
import com.kipu.app.feature.movements.domain.RegisterTransaction
import com.kipu.app.feature.settings.data.local.ProfilePreferencesDao
import com.kipu.app.feature.settings.data.local.UserProfileCacheEntity
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.RegisterTransactionCommand
import com.kipu.app.feature.movements.domain.model.RegisterTransactionResult
import com.kipu.app.feature.movements.domain.model.Transaction
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoRegisterCaptureCandidateTest {
    private val owner = "6f1c2d3e-0000-4000-8000-000000000001"
    private val store = FakeCaptureCandidateStore()
    private val gate = FakeCaptureAccessGate(owner)
    private val clock = Clock.fixed(Instant.ofEpochMilli(CAPTURE_NOW), ZoneOffset.UTC)
    private val registered = mutableListOf<RegisterTransactionCommand>()
    private val receipts = mutableMapOf<String, Transaction>()
    private val savedNotices = mutableListOf<String>()
    private val accounts = mockk<AccountDao>()
    private val profiles = mockk<ProfilePreferencesDao> {
        coEvery { findProfile(any()) } returns UserProfileCacheEntity(UUID.fromString(owner), "Ana", hideBalances = false)
    }
    private val registerTransaction = mockk<RegisterTransaction> {
        coEvery { this@mockk.invoke(any()) } answers {
            val command = firstArg<RegisterTransactionCommand>()
            registered += command
            RegisterTransactionResult.Success(
                Transaction("tx-1", command.userId, command.type, command.amountMinor, command.currency,
                    sourceAccountId = command.sourceAccountId, destinationAccountId = command.destinationAccountId,
                    categoryId = command.categoryId, occurredAt = command.occurredAt)
                    .also { receipts[command.idempotencyKey] = it },
            )
        }
    }
    private val creditPurchase = mockk<ConfirmCreditPurchase>(relaxed = true)
    private val receiptStore = CaptureRegistrationReceipts { _, key -> receipts[key] }
    private val savedNotifier = CaptureSavedNotifier(receiptStore, accounts, profiles) { _, _, body -> savedNotices += body }
    private val confirm = testConfirmCaptureCandidate(store, gate, registerTransaction, creditPurchase, { _, _, _ -> null },
        clock, setOf(savedNotifier), receipts = receiptStore)
    private val autoRegister = AutoRegisterCaptureCandidate(store, confirm, clock)
    private val postProcessor = ScoreAndAutoRegisterPostProcessor(store, CaptureConfidenceScorer(), autoRegister, clock)

    private fun stored(record: CaptureCandidateRecord): CaptureCandidateRecord {
        store.rows.value = store.rows.value + ((record.ownerId to record.id) to record)
        return record
    }

    private fun ownLeg(id: String, account: String, direction: CaptureDirection) = captureCandidate(owner, id).copy(
        accountId = account, direction = direction, confidenceReasons = listOf(CaptureReason.OWN_TRANSFER),
    )

    @Test fun `opposite own-account legs register one transfer in either arrival order`() = runTest {
        val outgoing = ownLeg("yape", "bcp", CaptureDirection.EXPENSE)
        val incoming = ownLeg("lemon", "lemon", CaptureDirection.INCOME)
            .copy(occurredAt = outgoing.occurredAt!! + 10 * 60_000L)
        for ((first, second) in listOf(outgoing to incoming, incoming to outgoing)) {
            store.rows.value = emptyMap()
            registered.clear()
            receipts.clear()
            savedNotices.clear()
            coEvery { accounts.getById(owner, "bcp") } returns mockk { io.mockk.every { alias } returns "BCP" }
            coEvery { accounts.getById(owner, "lemon") } returns mockk { io.mockk.every { alias } returns "Lemon Cash" }
            postProcessor.process(stored(first))
            assertTrue(registered.isEmpty())
            postProcessor.process(stored(second))
            assertEquals(MovementType.TRANSFER, registered.single().type)
            assertEquals("bcp", registered.single().sourceAccountId)
            assertEquals("lemon", registered.single().destinationAccountId)
            assertEquals(listOf("S/ 120.00 · BCP → Lemon Cash"), savedNotices)
            assertEquals(listOf("tx-1", "tx-1"), listOf(first, second).map { store.row(owner, it.id)?.resolvedTransactionId })
            postProcessor.process(store.row(owner, first.id)!!)
            assertEquals(1, registered.size)
        }
    }

    @Test fun `two incoming legs stay in review and manual confirmation resolves both`() = runTest {
        val yape = stored(ownLeg("yape", "bcp", CaptureDirection.INCOME))
        postProcessor.process(yape)
        val lemon = stored(ownLeg("lemon", "lemon", CaptureDirection.INCOME))
        postProcessor.process(lemon)
        for (id in listOf(yape.id, lemon.id)) {
            val row = store.row(owner, id)!!
            assertEquals(CaptureCandidateStatus.PENDING, row.status)
            assertTrue(CaptureReason.OWN_TRANSFER_SAME_DIRECTION in row.confidenceReasons)
        }
        assertTrue(registered.isEmpty())
        val command = requireNotNull(ConfirmCaptureCommand.fromCandidate(lemon)).copy(otherTransferAccountId = "bcp")
        assertTrue(confirm(command) is CaptureConfirmationResult.Registered)
        assertEquals(MovementType.TRANSFER, registered.single().type)
        assertEquals("bcp", registered.single().sourceAccountId)
        assertEquals("lemon", registered.single().destinationAccountId)
        assertEquals("tx-1", store.row(owner, yape.id)?.resolvedTransactionId)
    }

    @Test fun `only a HIGH debit expense is registered automatically`() = runTest {
        val candidate = stored(captureCandidate(owner))
        assertEquals(AutoRegisterResult.Registered("tx-1"), autoRegister(candidate))
        val row = store.row(owner, candidate.id)!!
        assertEquals(CaptureCandidateStatus.AUTO_REGISTERED, row.status)
        assertEquals(CaptureResolutionKey.of(owner, candidate.id), registered.single().idempotencyKey)
        assertEquals(MovementType.EXPENSE, registered.single().type)
    }

    @Test fun `medium low ambiguous inferred and uncategorized expense candidates stay pending`() = runTest {
        listOf(
            captureCandidate(owner).copy(confidence = CaptureConfidenceLevel.MEDIUM),
            captureCandidate(owner).copy(confidence = CaptureConfidenceLevel.LOW),
            captureCandidate(owner).copy(instrumentAmbiguous = true),
            captureCandidate(owner).copy(occurredAtInferred = true),
            captureCandidate(owner).copy(categoryId = null),
        ).forEach { candidate ->
            assertEquals(AutoRegisterResult.NotEligible, autoRegister(stored(candidate)))
            assertEquals(CaptureCandidateStatus.PENDING, store.row(owner, candidate.id)!!.status)
        }
        assertTrue(registered.isEmpty())
    }

    @Test fun `HIGH wallet income registers automatically without a category`() = runTest {
        val income = stored(captureCandidate(owner).copy(direction = CaptureDirection.INCOME, categoryId = null))
        assertTrue(autoRegister(income) is AutoRegisterResult.Registered)
    }

    @Test fun `only an automatic save emits the saved notification and replay does not emit again`() = runTest {
        val reviewed = stored(captureCandidate(owner))
        confirm(requireNotNull(ConfirmCaptureCommand.fromCandidate(reviewed)))
        assertTrue(savedNotices.isEmpty())

        val income = stored(captureCandidate(owner, provider = CaptureProvider.YAPE).copy(
            direction = CaptureDirection.INCOME, amountMinor = 100L, merchantSourceText = "Ana Pérez",
        ))
        assertEquals(AutoRegisterResult.Registered("tx-1"), autoRegister(income))
        assertEquals(listOf("+S/ 1.00 · Ana Pérez · Yape"), savedNotices)
        autoRegister(income)
        assertEquals(1, savedNotices.size)
    }

    @Test fun `credit card is never registered automatically even when HIGH`() = runTest {
        val credit = stored(captureCandidate(owner).asCredit())
        assertEquals(AutoRegisterResult.NotEligible, autoRegister(credit))
        coVerify(exactly = 0) { creditPurchase(com.kipu.app.core.finance.domain.model.CardId(credit.cardId!!), any(), any(), any(), any(), com.kipu.app.core.finance.domain.model.OperationId(CaptureResolutionKey.of(owner, credit.id)), any(), any(), any(), any(), any()) }
        assertEquals(CaptureCandidateStatus.PENDING, store.row(owner, credit.id)!!.status)
    }

    @Test fun `plan expired right before saving keeps the candidate pending with a reason`() = runTest {
        val candidate = stored(captureCandidate(owner))
        gate.decision = CaptureAccessDecision.PremiumRequired
        assertEquals(AutoRegisterResult.AccessDenied, autoRegister(candidate))
        assertTrue(registered.isEmpty())
        val row = store.row(owner, candidate.id)!!
        assertEquals(CaptureCandidateStatus.PENDING, row.status)
        assertTrue(CaptureReason.AUTO_REGISTER_DENIED in row.confidenceReasons)
    }

    @Test fun `similar movement keeps the candidate pending as possible duplicate`() = runTest {
        val existing = Transaction("tx-old", owner, MovementType.EXPENSE, 12_000L, "PEN", occurredAt = CAPTURE_NOW, sourceAccountId = "account-1", categoryId = "category-1")
        coEvery { registerTransaction(any()) } returns RegisterTransactionResult.SimilarTransactionWarning(existing, mockk(relaxed = true))
        val candidate = stored(captureCandidate(owner))
        assertEquals(AutoRegisterResult.NeedsReview, autoRegister(candidate))
        val row = store.row(owner, candidate.id)!!
        assertEquals(CaptureCandidateStatus.PENDING, row.status)
        assertEquals(CaptureConfidenceLevel.MEDIUM, row.confidence)
        assertTrue(CaptureReason.POSSIBLE_DUPLICATE in row.confidenceReasons)
        // A rescoring never promotes it back to automatic registration.
        assertEquals(CaptureConfidenceLevel.MEDIUM, CaptureConfidenceScorer().score(row).level)
    }

    @Test fun `post processor persists the definitive confidence before auto registering`() = runTest {
        val low = stored(captureCandidate(owner).copy(confidence = CaptureConfidenceLevel.LOW, confidenceReasons = listOf(CaptureReason.DATE_INFERRED)))
        postProcessor.process(low)
        assertEquals(CaptureCandidateStatus.AUTO_REGISTERED, store.row(owner, low.id)!!.status)

        val inferred = stored(captureCandidate(owner).copy(occurredAtInferred = true, confidence = CaptureConfidenceLevel.LOW))
        postProcessor.process(inferred)
        val row = store.row(owner, inferred.id)!!
        // A notification-time date no longer lowers confidence, but auto-registration still requires a reliable date.
        assertEquals(CaptureCandidateStatus.PENDING, row.status)
        assertEquals(CaptureConfidenceLevel.HIGH, row.confidence)
        assertEquals(listOf(CaptureReason.DATE_INFERRED), row.confidenceReasons)
        assertEquals(1, registered.size)
    }
}
