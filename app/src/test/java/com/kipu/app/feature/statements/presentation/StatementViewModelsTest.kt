package com.kipu.app.feature.statements.presentation

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.kipu.app.core.finance.domain.model.*
import com.kipu.app.core.session.*
import com.kipu.app.feature.accounts.domain.model.*
import com.kipu.app.feature.accounts.domain.usecase.ObserveInstruments
import com.kipu.app.feature.categories.domain.usecase.ObserveCategories
import com.kipu.app.feature.categories.domain.usecase.CategoryItem
import com.kipu.app.feature.categories.domain.model.*
import com.kipu.app.feature.statements.domain.*
import com.kipu.app.feature.statements.storedStatement
import io.mockk.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

private const val TEST_OWNER = "11111111-1111-1111-1111-111111111111"
private const val TEST_CARD = "22222222-2222-2222-2222-222222222222"

@OptIn(ExperimentalCoroutinesApi::class)
class StatementViewModelsTest {
    private val session = mockk<SessionCoordinator>()
    private val access = MutableStateFlow<LocalAccess>(LocalAccess.Available(TEST_OWNER, RemoteSession.Absent))
    private val store = mockk<StatementImportStore>(relaxed = true)
    private val importer = mockk<ImportCardStatement>()
    private val premium = mockk<StatementImportAccess>()
    private val prepare = mockk<PrepareStatementImportReview>()
    private val confirm = mockk<ConfirmStatementImport>()
    private val instruments = mockk<ObserveInstruments>()
    private val categories = mockk<ObserveCategories>()
    private val merchantRepository = mockk<com.kipu.app.feature.categories.domain.CategoriesRepository> {
        every { observeMerchantCatalog() } returns flowOf(emptyList())
        every { observeMerchantAliasRules(UserId(TEST_OWNER)) } returns flowOf(emptyList())
        every { observeMerchantCategoryPreferences(UserId(TEST_OWNER)) } returns flowOf(emptyList())
        every { observeCategories(UserId(TEST_OWNER)) } returns flowOf(emptyList())
        every { observePremiumVerified(UserId(TEST_OWNER)) } returns flowOf(true)
    }
    private val uri = mockk<Uri>()
    private val card = CreditCard(CardId(TEST_CARD), UserId(TEST_OWNER), issuer = "BCP", network = CardNetwork.VISA,
        lastFourDigits = "1234", currency = Currency.PEN, creditLimitMinorUnits = 100000, billingDay = 20, dueDay = 5)
    private val line = StatementImportLine("line", "import", TEST_OWNER, "fingerprint", 0, StatementLineKind.PURCHASE,
        LocalDate.of(2026, 9, 20), LocalDate.of(2026, 9, 19), "Compra de prueba", 1000, Currency.PEN, null, true)
    private val snapshot = MutableStateFlow<StatementImportSnapshot?>(null)

    @Before fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
        every { session.localAccess } returns access
        every { store.observePending(TEST_OWNER) } returns flowOf(emptyList())
        every { store.observe(TEST_OWNER, "import") } returns snapshot
        every { instruments.observeAccounts(true) } returns flowOf(emptyList())
        every { instruments.observeCards(true) } returns flowOf(listOf(card))
        every { categories(UserId(TEST_OWNER)) } returns flowOf(emptyList())
        coEvery { premium.canImport(TEST_OWNER) } returns true
        coEvery { prepare(TEST_OWNER, "import") } answers { snapshot.value }
        coEvery { prepare.missingCategoryLineIds(TEST_OWNER, "import") } returns emptyList()
        snapshot.value = StatementImportSnapshot(storedStatement().copy(ownerId = TEST_OWNER, cardId = TEST_CARD), listOf(line))
    }
    @After fun tearDown() { Dispatchers.resetMain() }
    private fun flowVm() = StatementImportViewModel(importer, store, premium, session, confirm)
    private fun reviewVm() = StatementReviewViewModel(SavedStateHandle(mapOf("importId" to "import")),
        store, prepare, confirm, instruments, categories, session, merchantRepository)

    private fun queueFiles(vararg passwords: String?, secrets: MutableList<CharArray> = mutableListOf()) =
        passwords.mapIndexed { index, expected ->
            val name = "estado-${index + 1}.pdf"
            val pdfUri = mockk<Uri>(name = name)
            val document = DocumentRef(pdfUri.toString())
            val draft = requireNotNull(snapshot.value).let {
                it.copy(statement = it.statement.copy(id = name))
            }
            every { store.observe(TEST_OWNER, name) } returns flowOf(draft)
            coEvery { importer(TEST_OWNER, document, true, any()) } answers {
                val secret = arg<CharArray?>(3)
                val supplied = secret?.concatToString()
                if (secret != null) {
                    secrets += secret
                    secret.fill('\u0000')
                }
                when {
                    supplied == expected -> StatementImportResult.Imported(name)
                    supplied == null -> StatementImportResult.PasswordRequired
                    else -> StatementImportResult.WrongPassword
                }
            }
            StatementPdf(pdfUri, name, null)
        }

    private fun TestScope.startQueue(files: List<StatementPdf>): StatementImportViewModel {
        val vm = flowVm()
        advanceUntilIdle()
        vm.requestImport()
        advanceUntilIdle()
        vm.acceptConsent()
        vm.documentsPicked(files)
        advanceUntilIdle()
        return vm
    }

    private fun TestScope.submit(vm: StatementImportViewModel, password: String) {
        vm.passwordChanged(password)
        vm.submitPassword()
        assertEquals("", vm.state.value.password)
        advanceUntilIdle()
    }

    @Test fun `queue detects all protected PDFs and reuses the password even when the reader erases each copy`() = runTest {
        val secrets = mutableListOf<CharArray>()
        val files = queueFiles("comun", null, "comun", secrets = secrets)
        val vm = startQueue(files)
        assertEquals(listOf(files[0].name, files[2].name), vm.state.value.passwordFiles)
        assertEquals(files[1].name, vm.state.value.queue?.statements?.single()?.id)
        assertNull(vm.state.value.openImportId)

        submit(vm, "comun")
        assertFalse(vm.state.value.showPassword)
        assertEquals(files.map { it.name }.toSet(), vm.state.value.queue?.statements?.map { it.id }?.toSet())
        assertNotNull(vm.state.value.openImportId)
        assertEquals(2, secrets.size)
        assertNotSame(secrets[0], secrets[1])
        assertTrue(secrets.all { secret -> secret.all { it == '\u0000' } })
    }

    @Test fun `partial group unlock enters individual flow with the remaining file and result`() = runTest {
        val files = queueFiles("comun", "otra")
        val vm = startQueue(files)
        submit(vm, "comun")

        val partial = vm.state.value
        assertEquals("1 de 2 desbloqueados", partial.passwordBatchResult)
        assertEquals(files[0].name, partial.queue?.statements?.single()?.id)
        assertEquals(files[1].name, partial.fileName)
        assertEquals(2, partial.attemptsLeft)
        assertTrue(partial.wrongPassword)
        assertTrue(partial.showPassword)
        assertTrue(partial.passwordFiles.isEmpty())

        submit(vm, "otra")
        assertFalse(vm.state.value.showPassword)
        assertNull(vm.state.value.passwordBatchResult)
        assertNull(vm.state.value.message)
        assertEquals(2, vm.state.value.queue?.statements?.size)
    }

    @Test fun `a wrong collective password keeps the collective retry and file list visible`() = runTest {
        val files = queueFiles("comun", "comun")
        val vm = startQueue(files)

        submit(vm, "incorrecta")

        val retry = vm.state.value
        assertTrue(retry.showPassword)
        assertEquals(files.map { it.name }, retry.passwordFiles)
        assertEquals("0 de 2 desbloqueados", retry.passwordBatchResult)
        assertEquals(2, retry.attemptsLeft)
        assertTrue(retry.wrongPassword)

        submit(vm, "comun")
        assertFalse(vm.state.value.showPassword)
        assertEquals(files.map { it.name }.toSet(), vm.state.value.queue?.statements?.map { it.id }?.toSet())
    }

    @Test fun `a failed batch counts against each PDF and removes each after its third attempt`() = runTest {
        val files = queueFiles("primera", "segunda")
        val vm = startQueue(files)
        submit(vm, "incorrecta")
        assertEquals("0 de 2 desbloqueados", vm.state.value.passwordBatchResult)
        assertEquals(2, vm.state.value.attemptsLeft)
        assertEquals(files.map { it.name }, vm.state.value.passwordFiles)

        submit(vm, "incorrecta")
        assertEquals(1, vm.state.value.attemptsLeft)
        assertEquals(files.map { it.name }, vm.state.value.passwordFiles)
        submit(vm, "incorrecta")
        assertFalse(vm.state.value.showPassword)
        assertEquals(2, vm.state.value.queue?.issues?.size)
        assertNull(vm.state.value.openImportId)
        coVerify(exactly = 8) { importer(TEST_OWNER, any(), true, any()) }
    }
    @Test fun `choosing an individual PDF affects only its attempts`() = runTest {
        val files = queueFiles("primera", "segunda")
        val vm = startQueue(files)
        vm.passwordChanged("descartar al cambiar")
        vm.choosePasswordFile(1)
        assertEquals(files[1].name, vm.state.value.fileName)
        assertEquals("", vm.state.value.password)
        assertTrue(vm.state.value.passwordFiles.isEmpty())
        submit(vm, "incorrecta")
        assertEquals(2, vm.state.value.attemptsLeft)
        submit(vm, "segunda")
        assertEquals(files[0].name, vm.state.value.fileName)
        assertEquals(3, vm.state.value.attemptsLeft)
        assertFalse(vm.state.value.wrongPassword)
    }

    @Test fun `a selection with only one protected PDF uses the individual prompt`() = runTest {
        val files = queueFiles("secreta", null)
        val vm = startQueue(files)
        assertEquals(files[0].name, vm.state.value.fileName)
        assertTrue(vm.state.value.showPassword)
        assertTrue(vm.state.value.passwordFiles.isEmpty())
        assertEquals(3, vm.state.value.attemptsLeft)
    }

    @Test fun `review exposes checked remembered choices only for premium and eligible changed category`() = runTest {
        val merchant = MerchantCatalogEntry(MerchantId("tambo"), "Tambo", "tambo")
        val cat = Category(CategoryId("food"), null, null, CategoryOrigin.SYSTEM, true)
        val premiumFlow = MutableStateFlow(true)
        val aliasFlow = MutableStateFlow<List<MerchantAliasRule>>(emptyList())
        val preferenceFlow = MutableStateFlow<List<MerchantCategoryPreference>>(emptyList())
        every { merchantRepository.observeMerchantCatalog() } returns flowOf(listOf(merchant))
        every { merchantRepository.observePremiumVerified(UserId(TEST_OWNER)) } returns premiumFlow
        every { merchantRepository.observeMerchantAliasRules(UserId(TEST_OWNER)) } returns aliasFlow
        every { merchantRepository.observeMerchantCategoryPreferences(UserId(TEST_OWNER)) } returns preferenceFlow
        every { categories(UserId(TEST_OWNER)) } returns flowOf(listOf(CategoryItem(cat,
            CategoryPresentation(cat.id, UserId(TEST_OWNER), "Comida", "food", "#000000"))))
        snapshot.value = snapshot.value!!.copy(lines = listOf(line.copy(merchantId = "tambo", merchantReviewed = true, categoryId = "food")))
        val vm = reviewVm(); advanceUntilIdle()
        assertEquals("Recordar Tambo para 'Compra de prueba'", vm.state.value.rememberAliasOptions["line"]?.label)
        assertEquals("Recordar Comida para Tambo", vm.state.value.rememberCategoryOptions["line"]?.label)
        assertTrue(vm.state.value.rememberAliasOptions["line"]!!.checked)
        snapshot.value = snapshot.value!!.copy(lines = listOf(snapshot.value!!.lines.single().copy(rememberMerchantAlias = false, rememberMerchantCategory = false)))
        advanceUntilIdle()
        assertFalse(vm.state.value.rememberAliasOptions["line"]!!.checked)
        assertFalse(vm.state.value.rememberCategoryOptions["line"]!!.checked)
        aliasFlow.value = listOf(MerchantAliasRule(MerchantAliasRuleId("rule"), UserId(TEST_OWNER), "compra de prueba", merchant.id))
        preferenceFlow.value = listOf(MerchantCategoryPreference(UserId(TEST_OWNER), merchant.id, cat.id))
        advanceUntilIdle()
        assertTrue(vm.state.value.rememberAliasOptions.isEmpty()); assertTrue(vm.state.value.rememberCategoryOptions.isEmpty())
        aliasFlow.value = emptyList(); preferenceFlow.value = emptyList(); premiumFlow.value = false
        advanceUntilIdle()
        assertTrue(vm.state.value.rememberAliasOptions.isEmpty()); assertTrue(vm.state.value.rememberCategoryOptions.isEmpty())
    }

    @Test fun `review dispatches merchant actions and persisted remember toggles`() = runTest {
        snapshot.value = snapshot.value!!.copy(lines = listOf(line.copy(suggestedMerchantId = "tambo")))
        coEvery { prepare.chooseMerchant(TEST_OWNER, "line", any(), "import") } returns true
        val vm = reviewVm(); advanceUntilIdle()
        vm.acceptMerchantSuggestion("line"); advanceUntilIdle()
        coVerify { prepare.chooseMerchant(TEST_OWNER, "line", "tambo", "import") }
        vm.chooseMerchant("line", "rappi"); advanceUntilIdle()
        coVerify { prepare.chooseMerchant(TEST_OWNER, "line", "rappi", "import") }
        vm.rejectMerchantSuggestion("line"); advanceUntilIdle()
        coVerify { store.chooseMerchant(TEST_OWNER, "line", null, null) }
        vm.removeMerchant("line"); advanceUntilIdle()
        coVerify { prepare.chooseMerchant(TEST_OWNER, "line", null, "import") }
        vm.setRememberMerchantAlias("line", false); advanceUntilIdle()
        vm.setRememberMerchantCategory("line", false); advanceUntilIdle()
        coVerify { store.setRememberMerchantAlias(TEST_OWNER, "line", false) }
        coVerify { store.setRememberMerchantCategory(TEST_OWNER, "line", false) }
    }

    @Test fun `opening import feature purges expired drafts`() = runTest {
        flowVm(); advanceUntilIdle()
        coVerify(exactly = 1) { store.purgeExpired(TEST_OWNER, any()) }
    }

    @Test fun `consent is required before document picker`() = runTest {
        val vm = flowVm(); advanceUntilIdle()
        vm.requestImport(); advanceUntilIdle()
        assertTrue(vm.state.value.showConsent)
        assertFalse(vm.state.value.pickDocument)
        vm.acceptConsent()
        assertTrue(vm.state.value.pickDocument)
        vm.documentPicked(null)
        assertFalse(vm.state.value.pickDocument)
    }

    @Test fun `Free user sees plans without consent or picker`() = runTest {
        coEvery { premium.canImport(TEST_OWNER) } returns false
        val vm = flowVm(); advanceUntilIdle()
        vm.requestImport(); advanceUntilIdle()
        assertTrue(vm.state.value.showPremium)
        assertFalse(vm.state.value.showConsent)
        assertFalse(vm.state.value.pickDocument)
    }

    @Test fun `password retries clear the field and caller buffer`() = runTest {
        val secrets = mutableListOf<CharArray?>()
        coEvery { importer(TEST_OWNER, any(), true, any()) } answers {
            secrets += arg<CharArray?>(3)
            if (secrets.size == 1) StatementImportResult.PasswordRequired else StatementImportResult.WrongPassword
        }
        val vm = flowVm(); advanceUntilIdle()
        vm.requestImport(); advanceUntilIdle(); vm.acceptConsent(); vm.documentPicked(uri); advanceUntilIdle()
        assertTrue(vm.state.value.showPassword)
        vm.passwordChanged("clave"); vm.submitPassword()
        assertEquals("", vm.state.value.password)
        advanceUntilIdle()
        assertTrue(vm.state.value.wrongPassword)
        assertTrue(secrets.last()!!.all { it == '\u0000' })
        vm.passwordChanged("otra"); vm.cancelPassword()
        assertEquals("", vm.state.value.password)
        assertFalse(vm.state.value.showPassword)
        vm.submitPassword(); advanceUntilIdle()
        coVerify(exactly = 2) { importer(any(), any(), any(), any()) }
    }

    @Test fun `wrong passwords count attempts and lock the file after three`() = runTest {
        val results = ArrayDeque(listOf(StatementImportResult.PasswordRequired, StatementImportResult.WrongPassword,
            StatementImportResult.WrongPassword, StatementImportResult.WrongPassword))
        coEvery { importer(TEST_OWNER, any(), true, any()) } answers { results.removeFirst() }
        val vm = flowVm(); advanceUntilIdle()
        vm.requestImport(); advanceUntilIdle(); vm.acceptConsent(); vm.documentPicked(uri, "estado.pdf", 2048); advanceUntilIdle()
        assertEquals("estado.pdf", vm.state.value.fileName)
        assertEquals(3, vm.state.value.attemptsLeft)
        vm.passwordChanged("a"); vm.submitPassword(); advanceUntilIdle()
        assertEquals(2, vm.state.value.attemptsLeft); assertTrue(vm.state.value.wrongPassword)
        vm.passwordChanged("b"); vm.submitPassword(); advanceUntilIdle()
        assertEquals(1, vm.state.value.attemptsLeft); assertTrue(vm.state.value.showPassword)
        vm.passwordChanged("c"); vm.submitPassword(); advanceUntilIdle()
        assertEquals(0, vm.state.value.attemptsLeft)
        assertTrue(vm.state.value.lockedOut); assertFalse(vm.state.value.showPassword)
        vm.passwordChanged("d"); vm.submitPassword(); advanceUntilIdle()
        coVerify(exactly = 4) { importer(any(), any(), any(), any()) }
    }

    @Test fun `unusable files map to their own notice`() = runTest {
        val expected = mapOf(StatementImportResult.NoExtractableText to StatementImportNotice.UNREADABLE,
            StatementImportResult.Unsupported to StatementImportNotice.UNSUPPORTED_BANK,
            StatementImportResult.Invalid to StatementImportNotice.NOT_STATEMENT,
            StatementImportResult.AlreadyImported("old", true) to StatementImportNotice.ALREADY_IMPORTED)
        for ((result, notice) in expected) {
            coEvery { importer(TEST_OWNER, any(), true, any()) } returns result
            val vm = flowVm(); advanceUntilIdle(); vm.requestImport(); advanceUntilIdle(); vm.acceptConsent()
            vm.documentPicked(uri); advanceUntilIdle()
            assertEquals(notice, vm.state.value.notice)
            vm.dismissNotice(); assertEquals(null, vm.state.value.notice)
        }
    }

    @Test fun `a fresh import exposes the scan summary for the animation`() = runTest {
        coEvery { importer(TEST_OWNER, any(), true, any()) } returns StatementImportResult.Imported("import")
        val vm = flowVm(); advanceUntilIdle(); vm.requestImport(); advanceUntilIdle(); vm.acceptConsent()
        vm.documentPicked(uri); advanceUntilIdle()
        val scan = requireNotNull(vm.state.value.scan)
        assertEquals("import", scan.importId); assertEquals(1, scan.count); assertEquals("S/ 10.00", scan.penTotal)
        assertEquals("import", vm.state.value.openImportId)
        vm.clearScan(); assertEquals(null, vm.state.value.scan)
    }

    @Test fun `a savings import shows the account and cargos and abonos apart in the scan`() = runTest {
        snapshot.value = StatementImportSnapshot(storedStatement().copy(ownerId = TEST_OWNER, source = StatementSource.DEPOSIT_ACCOUNT,
            cardLastFour = "", accountReference = "4321"), listOf(line.copy(kind = StatementLineKind.ACCOUNT_DEBIT),
            line.copy(id = "abono", kind = StatementLineKind.ACCOUNT_CREDIT, amountMinor = 250000)))
        coEvery { importer(TEST_OWNER, any(), true, any()) } returns StatementImportResult.Imported("import")
        val vm = flowVm(); advanceUntilIdle(); vm.requestImport(); advanceUntilIdle(); vm.acceptConsent()
        vm.documentPicked(uri); advanceUntilIdle()
        val scan = requireNotNull(vm.state.value.scan)
        assertEquals("BCP · Cuenta •••• 4321", scan.label); assertEquals(null, scan.penTotal)
        assertEquals(listOf("Cargos −S/ 10.00", "Abonos +S/ 2,500.00"), scan.flows)
    }

    @Test fun `import results map to review duplicate notice and readable errors`() = runTest {
        val results = listOf(StatementImportResult.NoExtractableText, StatementImportResult.Unsupported,
            StatementImportResult.Invalid, StatementImportResult.AlreadyImported("old", true),
            StatementImportResult.AlreadyImported("pending", false), StatementImportResult.Imported("new"),
            StatementImportResult.PremiumRequired)
        for (result in results) {
            coEvery { importer(TEST_OWNER, any(), true, any()) } returns result
            val vm = flowVm(); advanceUntilIdle(); vm.requestImport(); advanceUntilIdle(); vm.acceptConsent()
            vm.documentPicked(uri); advanceUntilIdle()
            when (result) {
                is StatementImportResult.Imported -> assertEquals("new", vm.state.value.openImportId)
                is StatementImportResult.AlreadyImported -> if (result.completed)
                    assertEquals("Ya importaste este estado de cuenta", vm.state.value.message)
                    else assertEquals("pending", vm.state.value.openImportId)
                StatementImportResult.PremiumRequired -> assertTrue(vm.state.value.showPremium)
                else -> assertFalse(vm.state.value.message.isNullOrBlank())
            }
            assertFalse(vm.state.value.busy)
        }
    }

    @Test fun `confirmation highlights missing categories and never calls ledger`() = runTest {
        coEvery { prepare.missingCategoryLineIds(TEST_OWNER, "import") } returns listOf("line")
        val vm = reviewVm(); advanceUntilIdle(); vm.confirm(); advanceUntilIdle()
        assertEquals(setOf("line"), vm.state.value.missingCategoryIds)
        coVerify(exactly = 0) { confirm(any(), any()) }
    }

    @Test fun `confirmation requires an active assigned card`() = runTest {
        snapshot.value = snapshot.value!!.copy(statement = storedStatement())
        val vm = reviewVm(); advanceUntilIdle(); vm.confirm(); advanceUntilIdle()
        assertFalse(vm.state.value.canConfirm)
        assertEquals(StatementLineFailureReason.CardRequired.message(), vm.state.value.message)
        coVerify(exactly = 0) { confirm(any(), any()) }
    }

    @Test fun `partial failures remain reviewable and retry can succeed`() = runTest {
        coEvery { confirm(TEST_OWNER, "import") } returnsMany listOf(
            ConfirmStatementResult(0, listOf(StatementLineFailure("line", StatementLineFailureReason.RefundPurchaseRequired)), false),
            ConfirmStatementResult(1, emptyList(), true))
        val vm = reviewVm(); advanceUntilIdle(); vm.confirm(); advanceUntilIdle()
        assertNull(vm.state.value.successCount)
        assertEquals(StatementLineFailureReason.RefundPurchaseRequired, vm.state.value.failures["line"])
        vm.confirm(); advanceUntilIdle()
        assertEquals(1, vm.state.value.successCount)
        assertTrue(vm.state.value.failures.isEmpty())
    }

    @Test fun `global Premium denial is a readable banner`() = runTest {
        coEvery { confirm(TEST_OWNER, "import") } returns ConfirmStatementResult(0, emptyList(), false, StatementLineFailureReason.PremiumRequired)
        val vm = reviewVm(); advanceUntilIdle(); vm.confirm(); advanceUntilIdle()
        assertTrue(vm.state.value.showPremium)
        assertEquals(StatementLineFailureReason.PremiumRequired.message(), vm.state.value.message)
    }

    @Test fun `points and foreign currency cannot be selected`() = runTest {
        val points = line.copy(id = "points", kind = StatementLineKind.POINTS_REDEMPTION, selected = false)
        val dollars = line.copy(id = "usd", currency = Currency.USD, selected = false)
        snapshot.value = snapshot.value!!.copy(lines = listOf(points, dollars))
        val vm = reviewVm(); advanceUntilIdle()
        vm.selectLine(points, true); vm.selectLine(dollars, true); advanceUntilIdle()
        coVerify(exactly = 0) { store.setLineSelected(any(), any(), true) }
    }

    @Test fun `lock clears source password and review data`() = runTest {
        coEvery { importer(TEST_OWNER, any(), true, any()) } returns StatementImportResult.PasswordRequired
        val vm = flowVm(); val review = reviewVm(); advanceUntilIdle()
        vm.requestImport(); advanceUntilIdle(); vm.acceptConsent(); vm.documentPicked(uri); advanceUntilIdle()
        vm.passwordChanged("secreto")
        access.value = LocalAccess.Protected(TEST_OWNER, "lock"); advanceUntilIdle()
        assertEquals("", vm.state.value.password)
        assertFalse(vm.state.value.showPassword)
        assertNull(review.state.value.snapshot)
        vm.submitPassword(); advanceUntilIdle()
        coVerify(exactly = 1) { importer(any(), any(), any(), any()) }
    }

    @Test fun `every failure reason has Spanish copy`() {
        StatementLineFailureReason.entries.forEach { assertTrue(it.message().length > 12) }
    }
}

