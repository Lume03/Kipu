package com.kipu.app.feature.accounts.data

import android.content.Context
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.OperationId
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CreditCard
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.accounts.data.local.AccountEntity
import com.kipu.app.feature.accounts.data.local.CardEntity
import com.kipu.app.feature.accounts.data.remote.CreditProductCatalogDto
import com.kipu.app.feature.accounts.data.remote.FinancialApiResponse
import com.kipu.app.feature.accounts.data.remote.FinancialInstrumentsApi
import com.kipu.app.feature.accounts.data.sync.InstrumentSyncScheduler
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CreditCatalogAndTimestampRoomTest {
    private val owner = "61000000-0000-4000-8000-000000000001"
    private lateinit var db: KipuDatabase
    private lateinit var api: FinancialInstrumentsApi
    private lateinit var repository: OfflineFirstFinancialInstrumentsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, KipuDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        api = mockk(relaxed = true)
        val remote = RemoteSession.Valid(owner, Instant.now().plusSeconds(3600))
        val session = mockk<SessionCoordinator> {
            every { remoteSession } returns MutableStateFlow(remote)
            every { localAccess } returns MutableStateFlow(LocalAccess.Available(owner, remote))
            every { currentOwner } returns LocalOwner(owner)
        }
        repository = OfflineFirstFinancialInstrumentsRepository(
            database = db,
            financialApi = api,
            accountDao = db.accountDao(),
            cardDao = db.cardDao(),
            movementDao = db.financialMovementDao(),
            syncDao = db.instrumentSyncDao(),
            sessionCoordinator = session,
            syncScheduler = mockk<InstrumentSyncScheduler>(relaxed = true),
        )
    }

    @After
    fun tearDown() = db.close()

    private fun creditCard() = CreditCard(
        id = CardId.generate(), userId = UserId(owner), alias = "BCP Visa", issuer = "BCP",
        network = CardNetwork.VISA, lastFourDigits = "1234", currency = Currency.PEN,
        creditLimitMinorUnits = 500_000L, billingDay = 15, dueDay = 5,
    )

    @Test
    fun registrationQueuesPersonalTeaAfterCardCreation() = runBlocking {
        val card = creditCard().copy(personalTeaBps = 4550)
        val operation = OperationId.generate()
        repository.registerCreditCard(card, operation).getOrThrow()
        val dao = db.instrumentSyncDao()
        val tea = requireNotNull(dao.getLatestForAggregate(owner, "CARD", card.id.value))
        assertEquals("UPDATE_CARD_PERSONAL_TEA", tea.commandType)
        assertEquals(operation.value, tea.predecessorOperationId)
        assertEquals(listOf(operation.value), dao.getPendingCommands(owner, Long.MAX_VALUE).map { it.operationId })
        dao.updateState(owner, operation.value, "SYNCED", null, null, 1L)
        assertEquals(listOf(tea.operationId), dao.getPendingCommands(owner, Long.MAX_VALUE).map { it.operationId })
        assertEquals(4550, db.cardDao().getById(owner, card.id.value)?.personalTeaBps)
    }

    @Test
    fun creditRegistrationRejectsTeaOutsideServerContract() = runBlocking {
        val card = creditCard().copy(personalTeaBps = 100_001)
        assertTrue(repository.registerCreditCard(card, OperationId.generate()).isFailure)
        assertNull(db.cardDao().getById(owner, card.id.value))
        assertEquals(0, db.instrumentSyncDao().getPendingCount(owner))
    }

    @Test
    fun rejectingAndDiscardingPrimaryAlsoDiscardsUnsentUsdCompanion() = runBlocking {
        val card = creditCard()
        val operation = OperationId.generate()
        repository.registerCreditCardWithUsd(card, 1000L, operation).getOrThrow()
        val companion = repository.observeCards(activeOnly = false).first().filterIsInstance<CreditCard>()
            .single { it.currency == Currency.USD }
        val dao = db.instrumentSyncDao()
        val companionCommand = requireNotNull(dao.getLatestForAggregate(owner, "CARD", companion.id.value))
        dao.updateState(owner, operation.value, "FAILED_PERMANENT", null, "REJECTED", 1L)
        assertEquals("BLOCKED", dao.getByOperationId(owner, companionCommand.operationId)?.state)
        assertEquals(0, dao.getPendingCount(owner))

        // Older clients left this companion pending even though its predecessor had failed.
        dao.writeState(owner, companionCommand.operationId, "PENDING", null, null, 2L)
        assertEquals(0, dao.getPendingCount(owner))
        assertTrue(dao.getPendingCommands(owner, Long.MAX_VALUE).isEmpty())
        assertTrue(repository.discardLocal(owner, operation.value))
        assertEquals("DISCARDED", dao.getByOperationId(owner, companionCommand.operationId)?.state)
        assertTrue(dao.getPendingCommands(owner, Long.MAX_VALUE).isEmpty())
        assertNull(db.cardDao().getById(owner, companion.id.value))
        assertNull(db.accountDao().getById(owner, companion.liabilityAccountId.value))
    }

    @Test
    fun getCreditProductCatalogAcceptsAnyValidProductCount() = runBlocking {
        coEvery { api.fetchCreditProducts() } returns FinancialApiResponse.Success(
            listOf(
                CreditProductCatalogDto(
                    id = "p1",
                    institutionCode = "BCP",
                    productName = "Visa Clásica",
                    cardNetwork = "VISA",
                ),
                CreditProductCatalogDto(
                    id = "p2",
                    institutionCode = "BBVA",
                    productName = "Visa Cero",
                    cardNetwork = "VISA",
                ),
            ),
        )

        val products = repository.getCreditProductCatalog().getOrThrow()
        assertEquals(listOf("Visa Cero", "Visa Clásica"), products.map { it.productName })
    }

    @Test
    fun observeCardsPreservesCreatedAtStoredInMillisOrMicros() = runBlocking {
        val expected = Instant.parse("2026-06-15T12:00:00Z")
        val millis = expected.toEpochMilli()
        val micros = millis * 1_000L

        db.accountDao().insert(
            AccountEntity(
                id = "61000000-0000-4000-8000-000000000021",
                userId = owner,
                creationOperationId = "op-acc-1",
                alias = "Ahorro BCP",
                type = "SAVINGS",
                currency = "PEN",
                presetId = null,
                color = null,
                icon = null,
                initialBalanceMinorUnits = 0L,
                openedAt = micros,
                createdAt = micros,
                updatedAt = micros,
            ),
        )
        db.accountDao().insert(
            AccountEntity(
                id = "61000000-0000-4000-8000-000000000022",
                userId = owner,
                creationOperationId = "op-acc-2",
                alias = "Pasivo Visa",
                type = "CREDIT_LIABILITY",
                currency = "PEN",
                presetId = null,
                color = null,
                icon = null,
                initialBalanceMinorUnits = 0L,
                openedAt = micros,
                createdAt = micros,
                updatedAt = micros,
            ),
        )
        // Hydrated debit card stored in millis
        db.cardDao().insert(
            CardEntity(
                id = "61000000-0000-4000-8000-000000000031",
                userId = owner,
                creationOperationId = "op-card-1",
                accountId = "61000000-0000-4000-8000-000000000021",
                alias = "Débito",
                type = "DEBIT",
                currency = "PEN",
                network = "VISA",
                issuer = "BCP",
                lastFourDigits = "1234",
                createdAt = millis,
                updatedAt = micros,
            ),
        )
        // Locally created credit card stored in micros
        db.cardDao().insert(
            CardEntity(
                id = "61000000-0000-4000-8000-000000000032",
                userId = owner,
                creationOperationId = "op-card-2",
                accountId = "61000000-0000-4000-8000-000000000022",
                alias = "Crédito",
                type = "CREDIT",
                currency = "PEN",
                network = "VISA",
                issuer = "BCP",
                lastFourDigits = "5678",
                creditLimitMinorUnits = 500_000L,
                billingDay = 25,
                dueDay = 15,
                createdAt = micros,
                updatedAt = micros,
            ),
        )

        val cards = repository.observeCards(activeOnly = false).first().associateBy { it.lastFourDigits }
        assertEquals(expected, cards.getValue("1234").createdAt)
        assertEquals(expected, cards.getValue("5678").createdAt)
    }
}
