package com.kipu.app.feature.movements.presentation

import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.core.navigation.ActionDraftHandoff
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.domain.MerchantDiscoveryRepository
import com.kipu.app.feature.categories.domain.MerchantSearchCandidate
import com.kipu.app.feature.categories.domain.model.Category
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.CategoryOrigin
import com.kipu.app.feature.categories.domain.model.MerchantId
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.usecase.SaveMerchantAliasRule
import com.kipu.app.feature.categories.domain.usecase.SetMerchantCategoryPreference
import com.kipu.app.feature.movements.data.InterpretationStatus
import com.kipu.app.feature.movements.data.MovementAiQuota
import com.kipu.app.feature.movements.data.MovementInterpretation
import com.kipu.app.feature.movements.data.MovementInterpretationResult
import com.kipu.app.feature.movements.data.TextMovementStore
import com.kipu.app.feature.movements.data.TextMovementWriteException
import com.kipu.app.feature.movements.data.TextMovementWriteIssue
import com.kipu.app.feature.movements.domain.DraftField
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.AssistantMovementBatch
import com.kipu.app.feature.movements.domain.DraftMerchantDiscovery
import com.kipu.app.feature.movements.domain.DraftMerchantSuggestion
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.LocalRuleParser
import com.kipu.app.feature.movements.domain.SpeechHypothesis
import com.kipu.app.feature.movements.domain.textDraftTestContext
import com.kipu.app.feature.movements.domain.model.MovementSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TextMovementViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val ownerId = "00000000-0000-0000-0000-000000000001"
    private val access = MutableStateFlow<LocalAccess>(LocalAccess.Available(ownerId, RemoteSession.RefreshRequired(ownerId)))
    private val session = mockk<SessionCoordinator> { every { localAccess } returns access }
    private val store = mockk<TextMovementStore>()
    private val interpretation = mockk<MovementInterpretation>()
    private val categories = mockk<CategoriesRepository>()
    private val discovery = mockk<MerchantDiscoveryRepository>()
    private val handoff = mockk<ActionDraftHandoff>()
    private lateinit var viewModel: TextMovementViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        coEvery { discovery.searchInternet(any()) } returns emptyList()
        coEvery { store.loadContext(ownerId) } returns textDraftTestContext
        val parser = LocalRuleParser()
        coEvery { interpretation.interpret(ownerId, any(), textDraftTestContext, any(), any()) } answers {
            MovementInterpretationResult(parser.parse(secondArg(), thirdArg()))
        }
        viewModel = TextMovementViewModel(session, store, parser, interpretation,
            categories, SetMerchantCategoryPreference(categories), discovery, SaveMerchantAliasRule(categories), handoff)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun receiptSplitWaitsForContextBeforeShowingDrafts() = runTest {
        val contextReady = CompletableDeferred<Unit>()
        coEvery { store.loadContext(ownerId) } coAnswers {
            contextReady.await()
            textDraftTestContext
        }
        val draft = LocalRuleParser().parse("Pagué 25 en café con efectivo", textDraftTestContext).single()
        val batch = AssistantMovementBatch(listOf(draft, draft), "proposal", "Boleta adjunta", receiptSplit = true, hasReceipt = true, duplicateReceipt = true)
        every { handoff.take("receipt", ownerId) } returns batch

        viewModel.openAssistantBatch("receipt")
        runCurrent()
        assertTrue(viewModel.state.value.busy)
        assertTrue(viewModel.state.value.drafts.isEmpty())
        assertFalse(viewModel.state.value.canSave)

        contextReady.complete(Unit)
        runCurrent()
        val state = viewModel.state.value
        assertEquals(textDraftTestContext, state.context)
        assertEquals(batch.drafts, state.drafts)
        assertTrue(state.receiptSplit)
        assertTrue(state.duplicateReceipt)
        assertEquals(com.kipu.app.feature.movements.domain.model.MovementSource.OCR, state.captureSource)
        assertFalse(state.busy)
    }

    @Test
    fun accountSwitchBeforeObserverRunsCannotSavePreviousOwnersDraft() = runTest {
        interpret("Gasté 25 en Yopo con efectivo")
        runCurrent()
        viewModel.updateDraft(0) { it.copy(categoryId = "food") }
        assertTrue(viewModel.state.value.canSave)

        access.value = LocalAccess.Available("other-owner", RemoteSession.Absent)
        viewModel.save()

        assertFalse(viewModel.state.value.busy)
        runCurrent()
        coVerify(exactly = 0) { store.save(any(), any(), any(), any()) }
    }

    @Test
    fun recognizerAlternativeReachesReviewAndBlocksSaveUntilAChoice() = runTest {
        val primary = "Pagué 590 en café con efectivo"
        for ((hypothesis, accept, amount) in listOf(
            Triple("Pagué 5.90 en café con efectivo", true, 590L),
            Triple("Pagué 5 con 90 en café con efectivo", false, 59_000L),
        )) {
            viewModel.interpretVoice(primary, listOf(SpeechHypothesis(hypothesis, .8f)))
            runCurrent()
            assertEquals(primary, viewModel.state.value.phrase)
            assertEquals(59_000L, viewModel.state.value.drafts.single().amountMinor)
            assertEquals(590L, viewModel.state.value.drafts.single().amountAlternativeMinor)
            assertFalse(viewModel.state.value.canSave)
            viewModel.save()
            runCurrent()
            coVerify(exactly = 0) { store.save(any(), any(), any(), any()) }
            viewModel.chooseAmount(0, accept)
            assertEquals(amount, viewModel.state.value.drafts.single().amountMinor)
            assertTrue(viewModel.state.value.canSave)
        }
    }

    @Test
    fun compactAmountRuleIsVoiceOnlyAndLeavesOrdinaryLargePurchasesAlone() = runTest {
        val phrase = "Pagué 1250 en café con efectivo"
        viewModel.interpretVoice(phrase)
        runCurrent()
        assertEquals(1250L, viewModel.state.value.drafts.single().amountAlternativeMinor)
        viewModel.editPhrase()
        interpret(phrase)
        runCurrent()
        assertNull(viewModel.state.value.drafts.single().amountAlternativeMinor)

        for (legitimate in listOf("una laptop por 3590", "alquiler de 1250", "TV por 2499")) {
            viewModel.interpretVoice("Pagué $legitimate con efectivo")
            runCurrent()
            assertNull(viewModel.state.value.drafts.single().amountAlternativeMinor)
        }
    }

    @Test
    fun actionWaitsForMerchantChoiceAndCanUseVerifiedBrandWithoutCatalogId() = runTest {
        val phrase = "Pago 80 al mes de Jota Ese Be"
        val proposal = ActionProposal.Subscription(
            currency = Currency.PEN,
            merchantSuggestion = DraftMerchantSuggestion("Jota Ese Be", "JVC"),
        )
        coEvery { interpretation.interpret(ownerId, phrase, textDraftTestContext, any(), any()) } returns
            MovementInterpretationResult(proposal)
        val lookup = CompletableDeferred<List<MerchantSearchCandidate>>()
        coEvery { discovery.searchInternet("JVC") } coAnswers { lookup.await() }
        every { handoff.put(any(), ownerId) } returns "draft"

        interpret(phrase)
        runCurrent()
        assertNull(viewModel.handOffAction(proposal))
        lookup.complete(listOf(MerchantSearchCandidate("JVC", "jvc.com", query = "JVC")))
        runCurrent()

        val reviewed = viewModel.state.value.action as ActionProposal.Subscription
        assertTrue(reviewed.merchantSuggestion?.verified == true)
        assertNull(viewModel.handOffAction(reviewed))
        viewModel.resolveActionMerchant(reviewed, useSuggestion = true)
        val accepted = viewModel.state.value.action as ActionProposal.Subscription
        assertNull(accepted.merchantSuggestion)
        assertEquals("JVC", accepted.merchant?.name)
        assertNull(accepted.merchant?.id)
        assertEquals("draft", viewModel.handOffAction(accepted))
        verify(exactly = 1) { handoff.put(accepted, ownerId) }
    }

    @Test
    fun discoversLogoBeforeReviewAndPublishesOnlyOnSave() = runTest {
        val logo = MerchantSearchCandidate("Crepier", "crepier.pe", "https://img.logo.dev/crepier.pe", query = "crepier")
        coEvery { discovery.searchInternet("Crepier") } returns listOf(logo)
        coEvery { discovery.add(logo) } returns MerchantCatalogEntry(MerchantId("crepier-id"), "Crepier", "crepier")
        coEvery { store.save(ownerId, any(), false, MovementSource.TEXT) } returns listOf("movement")
        interpret("Gasté 189 en una mochila crepier con efectivo")
        runCurrent()
        assertEquals(DraftMerchantDiscovery.Selected(logo), viewModel.state.value.drafts.single().merchantDiscovery)
        coVerify(exactly = 0) { discovery.add(any()) }
        viewModel.updateDraft(0) { it.copy(categoryId = "food") }
        viewModel.save()
        runCurrent()
        coVerify(exactly = 1) { discovery.add(logo) }
        coVerify(exactly = 1) { store.save(ownerId, match { it.single().merchantId == "crepier-id" &&
            it.single().merchantProvisionalText == null }, false, MovementSource.TEXT) }
    }

    @Test
    fun ambiguousLogoRequiresAChoiceAndPrivateChoiceIsSavedWithItsId() = runTest {
        val options = listOf("first.test", "second.test").map { MerchantSearchCandidate("Yopo", it, query = "yopo") }
        coEvery { discovery.searchInternet("Yopo") } returns options
        coEvery { discovery.createPrivate("Yopo") } returns MerchantCatalogEntry(MerchantId("private-id"), "Yopo", "yopo")
        coEvery { store.save(ownerId, any(), false, MovementSource.TEXT) } returns listOf("movement")
        interpret("Gasté 25 en Yopo con efectivo")
        runCurrent()
        viewModel.updateDraft(0) { it.copy(categoryId = "food") }
        assertFalse(viewModel.state.value.canSave)
        viewModel.choosePrivateMerchant(0, "Yopo")
        viewModel.save()
        runCurrent()
        coVerify(exactly = 1) { store.save(ownerId, match { it.single().merchantId == "private-id" }, false, MovementSource.TEXT) }
        coVerify(exactly = 0) { discovery.add(any()) }
    }

    @Test
    fun verifiesCanonicalSuggestionWithLogoAndRequiresChoiceBeforeSaving() = runTest {
        val logo = MerchantSearchCandidate("JVC", "jvc.test", "https://img.test/jvc", query = "jvc")
        val unrelated = MerchantSearchCandidate("JVC Store", "other.test", query = "jvc")
        coEvery { discovery.searchInternet("JVC") } returns listOf(logo, unrelated)
        prepareSuggestedMerchant()
        runCurrent()
        assertEquals(logo, viewModel.state.value.drafts.single().merchantSuggestion?.candidate)
        assertFalse(viewModel.state.value.canSave)
        viewModel.save()
        runCurrent()
        coVerify(exactly = 0) { store.save(any(), any(), any(), any()) }
        viewModel.chooseMerchantSuggestion(0)
        val draft = viewModel.state.value.drafts.single()
        assertNull(draft.merchantSuggestion)
        assertEquals("JSB", draft.confirmedMerchantAlias)
        assertEquals(DraftMerchantDiscovery.Selected(logo), draft.merchantDiscovery)
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun verifiesCanonicalSuggestionWithoutLogoAndKeepsLiteralWhenChosen() = runTest {
        val match = MerchantSearchCandidate("JVC", "jvc.test", query = "jvc")
        coEvery { discovery.searchInternet("JVC") } returns listOf(match)
        coEvery { discovery.searchInternet("JSB") } returns listOf(match)
        prepareSuggestedMerchant()
        runCurrent()
        assertEquals(match, viewModel.state.value.drafts.single().merchantSuggestion?.candidate)
        viewModel.keepMerchantSuggestion(0)
        runCurrent()
        val draft = viewModel.state.value.drafts.single()
        assertNull(draft.merchantSuggestion)
        assertNull(draft.confirmedMerchantAlias)
        assertEquals("JSB", draft.merchantProvisionalText)
        assertEquals(DraftMerchantDiscovery.Private, draft.merchantDiscovery)
        assertTrue(viewModel.state.value.canSave)
        coVerify(exactly = 0) { discovery.searchInternet("JSB") }
    }

    @Test
    fun failedCanonicalSearchFallsBackToLiteral() = runTest {
        coEvery { discovery.searchInternet("JVC") } throws IllegalStateException("test provider offline")
        prepareSuggestedMerchant()
        runCurrent()
        val draft = viewModel.state.value.drafts.single()
        assertNull(draft.merchantSuggestion)
        assertEquals("JSB", draft.merchantProvisionalText)
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun repeatedCanonicalNamePrefersTheBrandDomain() = runTest {
        coEvery { discovery.searchInternet("JVC") } returns listOf(
            MerchantSearchCandidate("JVC", "jvcmanagement.com", query = "jvc"),
            MerchantSearchCandidate("jvc", "jvc.com", query = "jvc"),
        )
        prepareSuggestedMerchant()
        runCurrent()
        assertEquals("jvc.com", viewModel.state.value.drafts.single().merchantSuggestion?.candidate?.domain)
    }

    @Test
    fun repeatedCanonicalNameWithoutBrandDomainUsesTheFirstResult() = runTest {
        coEvery { discovery.searchInternet("JVC") } returns listOf(
            MerchantSearchCandidate("JVC", "first.test", query = "jvc"),
            MerchantSearchCandidate("jvc", "second.test", query = "jvc"),
        )
        prepareSuggestedMerchant()
        runCurrent()
        assertEquals("first.test", viewModel.state.value.drafts.single().merchantSuggestion?.candidate?.domain)
    }

    @Test
    fun canonicalNameMissingFromSearchFallsBackToLiteral() = runTest {
        coEvery { discovery.searchInternet("JVC") } returns listOf(
            MerchantSearchCandidate("JVC Partners", "jvcpartners.test", query = "jvc"),
        )
        prepareSuggestedMerchant()
        runCurrent()
        val draft = viewModel.state.value.drafts.single()
        assertNull(draft.merchantSuggestion)
        assertEquals("JSB", draft.merchantProvisionalText)
    }

    @Test
    fun rememberingSuggestionWritesAliasOnlyAfterSuccessfulSaveWithVerifiedPremium() = runTest {
        val user = UserId(ownerId)
        val merchant = MerchantCatalogEntry(MerchantId("jvc"), "JVC", "jvc")
        val match = MerchantSearchCandidate("JVC", "jvc.test", query = "jvc")
        val premium = MutableStateFlow(false)
        every { categories.observePremiumVerified(user) } returns premium
        every { categories.observeMerchantAliasRules(user) } returns flowOf(emptyList())
        coEvery { categories.getMerchantById(merchant.id) } returns merchant
        coEvery { categories.saveMerchantAliasRule(any(), null) } returns Result.success(Unit)
        coEvery { discovery.searchInternet("JVC") } returns listOf(match)
        coEvery { discovery.add(match) } returns merchant
        coEvery { store.save(ownerId, any(), false, MovementSource.TEXT) } returns listOf("movement")
        for ((remember, verified) in listOf(true to false, false to true, true to true)) {
            premium.value = verified
            prepareSuggestedMerchant()
            runCurrent()
            viewModel.chooseMerchantSuggestion(0)
            assertFalse(viewModel.state.value.drafts.single().rememberCategory)
            viewModel.updateDraft(0) { it.copy(rememberCategory = remember) }
            coVerify(exactly = 0) { categories.saveMerchantAliasRule(any(), any()) }
            if (remember && verified) {
                coEvery { store.save(ownerId, any(), false, MovementSource.TEXT) } throws IllegalStateException("write failed")
                viewModel.save()
                runCurrent()
                assertFalse(viewModel.state.value.submitted)
                coVerify(exactly = 0) { categories.saveMerchantAliasRule(any(), any()) }
                coEvery { store.save(ownerId, any(), false, MovementSource.TEXT) } returns listOf("movement")
            }
            viewModel.save()
            runCurrent()
            assertTrue(viewModel.state.value.submitted)
            coVerify(exactly = if (remember && verified) 1 else 0) {
                categories.saveMerchantAliasRule(any(), any())
            }
            viewModel.discard()
        }
        coVerify(exactly = 1) {
            categories.saveMerchantAliasRule(match {
                it.normalizedPattern == "jsb" && it.merchantId == merchant.id && it.ownerId == user
            }, null)
        }
    }

    private fun prepareSuggestedMerchant() {
        val phrase = "Gasté 25 en JSB con efectivo"
        val draft = LocalRuleParser().parse(phrase, textDraftTestContext).single().copy(
            categoryId = "food",
            merchantSuggestion = DraftMerchantSuggestion("JSB", "JVC"),
        )
        coEvery { interpretation.interpret(ownerId, phrase, textDraftTestContext, any(), any()) } returns
            MovementInterpretationResult(listOf(draft), InterpretationStatus.AI)
        interpret(phrase)
    }

    @Test
    fun missingAmountAndUnknownAccountBlockSave() = runTest {
        interpret("Pagué el taxi")
        runCurrent()
        assertEquals(DraftField.AMOUNT, viewModel.state.value.blockingField)
        assertFalse(viewModel.state.value.canSave)
        viewModel.save()
        runCurrent()
        coVerify(exactly = 0) { store.save(any(), any(), any(), any()) }

        assertTrue(viewModel.correct(0, "fueron 12"))
        assertEquals(DraftField.ACCOUNT, viewModel.state.value.blockingField)
        assertTrue(viewModel.correct(0, "con efectivo"))
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun partialCorrectionOnlyChangesAmount() = runTest {
        interpret("Gasté 35 en almuerzo con BCP ayer")
        runCurrent()
        val before = viewModel.state.value.drafts.single()
        assertTrue(viewModel.correct(0, "fueron 45"))
        assertEquals(before.copy(amountMinor = 4500), viewModel.state.value.drafts.single())
    }

    @Test
    fun selectingNewMerchantKeepsCategoryAndLearnsOnlyAfterOptedInSave() = runTest {
        val user = UserId(ownerId)
        every { categories.observePremiumVerified(user) } returns flowOf(true)
        every { categories.observeCategories(user) } returns flowOf(
            listOf(Category(CategoryId("food"), null, null, CategoryOrigin.SYSTEM, true)),
        )
        every { categories.observeMerchantCategoryPreferences(user) } returns flowOf(emptyList())
        coEvery { categories.saveMerchantCategoryPreference(any(), null) } returns Result.success(Unit)
        coEvery { store.save(user.value, any(), false, MovementSource.TEXT) } returns listOf("movement")
        fun prepare() {
            viewModel.updateDraft(0) { it.copy(categoryId = "food") }
            viewModel.selectMerchant(0, "yopo", "Yopo")
        }
        interpret("Gasté 25 en Yopo con efectivo")
        runCurrent()
        assertEquals("Yopo", viewModel.state.value.drafts.single().merchantProvisionalText)
        prepare()
        val draft = viewModel.state.value.drafts.single()
        assertNull(draft.merchantProvisionalText)
        assertEquals("food", draft.categoryId)
        assertTrue(viewModel.canRemember(draft, "Yopo", "Alimentación"))
        assertFalse(draft.rememberCategory)
        viewModel.save()
        runCurrent()
        coVerify(exactly = 0) { categories.saveMerchantCategoryPreference(any(), any()) }

        viewModel.discard()
        interpret("Gasté 25 en Yopo con efectivo")
        runCurrent()
        prepare()
        viewModel.updateDraft(0) { it.copy(rememberCategory = true) }
        viewModel.selectMerchant(0, "another", "Otro")
        assertFalse(viewModel.state.value.drafts.single().rememberCategory)
        viewModel.selectMerchant(0, "yopo", "Yopo")
        viewModel.updateDraft(0) { it.copy(rememberCategory = true) }
        coVerify(exactly = 0) { categories.saveMerchantCategoryPreference(any(), any()) }
        viewModel.save()
        runCurrent()
        coVerify(exactly = 1) {
            categories.saveMerchantCategoryPreference(match {
                it.merchantId == MerchantId("yopo") && it.categoryId == CategoryId("food")
            }, null)
        }
    }

    @Test
    fun voiceFallbackShowsQuotaAndStillRequiresConfirmation() = runTest {
        val text = "Pagué treinta por almuerzo con efectivo"
        val drafts = LocalRuleParser().parse("Gasté 30 en almuerzo con efectivo", textDraftTestContext)
        val quota = MovementAiQuota(1, 100)
        coEvery { interpretation.interpret(ownerId, text, textDraftTestContext, any(), any()) } returns
            MovementInterpretationResult(drafts, InterpretationStatus.AI, quota)
        viewModel.interpretVoice(text)
        runCurrent()
        val state = viewModel.state.value
        assertEquals(MovementSource.VOICE, state.captureSource)
        assertEquals(InterpretationStatus.AI, state.interpretationStatus)
        assertEquals(quota, state.aiQuota)
        assertTrue(state.canSave)
        coVerify(exactly = 0) { store.save(any(), any(), any(), any()) }
    }

    @Test
    fun waitingForAiShowsTheActiveStepAndHidesQuotaOnFailure() = runTest {
        val phrase = "Pagué treinta por almuerzo con efectivo"
        val response = CompletableDeferred<MovementInterpretationResult>()
        coEvery { interpretation.interpret(ownerId, phrase, textDraftTestContext, any(), any()) } coAnswers {
            arg<() -> Unit>(3).invoke()
            response.await()
        }
        interpret(phrase)
        runCurrent()
        assertTrue(viewModel.state.value.busy)
        assertTrue(viewModel.state.value.requestingAi)
        assertNull(viewModel.state.value.aiQuota)
        response.complete(MovementInterpretationResult(
            LocalRuleParser().parse(phrase, textDraftTestContext),
            InterpretationStatus.UNAVAILABLE,
            MovementAiQuota(5, 100),
        ))
        runCurrent()
        assertFalse(viewModel.state.value.busy)
        assertFalse(viewModel.state.value.requestingAi)
        assertEquals(InterpretationStatus.UNAVAILABLE, viewModel.state.value.interpretationStatus)
        assertNull(viewModel.state.value.aiQuota)
    }

    @Test
    fun pickingCategoryAlternativeResolvesReview() = runTest {
        interpret("50 en Tambo con efectivo")
        runCurrent()
        val draft = viewModel.state.value.drafts.single()
        assertEquals(listOf("food", "home"), draft.categoryAlternatives)
        assertFalse(viewModel.state.value.canSave)
        viewModel.updateDraft(0) { it.copy(categoryId = "home", categoryAlternatives = emptyList()) }
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun choosingAccountChipResolvesReviewWithoutChangingTheAmountOrCategory() = runTest {
        val phrase = "Taxi 12 con tarjeta de crédito"
        val second = DraftAccount("qore", "Qore", Currency.PEN, isCredit = true)
        val context = textDraftTestContext.copy(accounts = textDraftTestContext.accounts + second)
        coEvery { store.loadContext(ownerId) } returns context
        coEvery { interpretation.interpret(ownerId, phrase, context, any(), any()) } returns
            MovementInterpretationResult(LocalRuleParser().parse(phrase, context))
        interpret(phrase)
        runCurrent()
        val before = viewModel.state.value.drafts.single()
        assertEquals(listOf("visa", "qore"), before.accountAlternatives)
        assertFalse(viewModel.state.value.canSave)
        viewModel.selectAccount(0, "nonexistent")
        assertEquals(before, viewModel.state.value.drafts.single())
        viewModel.selectAccount(0, "qore")
        assertEquals(before.copy(accountId = "qore", currency = Currency.PEN, accountAlternatives = emptyList()),
            viewModel.state.value.drafts.single())
        assertTrue(viewModel.state.value.canSave)
    }

    @Test
    fun duplicateRequiresExplicitConfirmation() = runTest {
        interpret("Taxi 12 con efectivo")
        runCurrent()
        coEvery { store.save(ownerId, any(), false, MovementSource.TEXT) } throws TextMovementWriteException(TextMovementWriteIssue.DUPLICATE)
        coEvery { store.save(ownerId, any(), true, MovementSource.TEXT) } returns listOf("id")
        viewModel.save()
        runCurrent()
        assertTrue(viewModel.state.value.possibleDuplicate)
        assertFalse(viewModel.state.value.canSave)
        assertNull(viewModel.undo.value)
        viewModel.save(allowDuplicate = true)
        runCurrent()
        assertEquals(listOf("id"), viewModel.undo.value?.ids)
    }

    @Test
    fun undoReversesAllMovementsInTheBatchOnce() = runTest {
        interpret("Taxi 12 con efectivo y almuerzo 28 en BCP")
        runCurrent()
        val drafts = viewModel.state.value.drafts
        val ids = listOf("taxi", "almuerzo")
        coEvery { store.save(ownerId, drafts, false, MovementSource.TEXT) } returns ids
        coEvery { store.undo(ownerId, ids, "QA") } returns Unit
        viewModel.save()
        runCurrent()
        val notice = requireNotNull(viewModel.undo.value)
        viewModel.undoSave(notice, "QA")
        viewModel.undoSave(notice, "QA")
        runCurrent()
        coVerify(exactly = 1) { store.undo(ownerId, ids, "QA") }
        assertNull(viewModel.undo.value)
    }

    @Test
    fun undoExpiresAfterSixSeconds() = runTest {
        interpret("Taxi 12 con efectivo")
        runCurrent()
        coEvery { store.save(ownerId, any(), false, MovementSource.TEXT) } returns listOf("id")
        viewModel.save()
        runCurrent()
        advanceTimeBy(5999)
        runCurrent()
        assertNotNull(viewModel.undo.value)
        advanceTimeBy(1)
        runCurrent()
        assertNull(viewModel.undo.value)
        viewModel.undoSave(TextMovementUndo(ownerId, listOf("id")), "QA")
        coVerify(exactly = 0) { store.undo(any(), any(), any()) }
    }

    @Test
    fun voiceUsesTheSameDraftAndStoresItsOriginAfterConfirmation() = runTest {
        viewModel.interpretVoice("Taxi 12 con efectivo")
        runCurrent()
        val draft = viewModel.state.value.drafts.single()
        assertEquals(1200L, draft.amountMinor)
        assertEquals(MovementSource.VOICE, viewModel.state.value.captureSource)
        assertTrue(viewModel.correct(0, "fueron 45"))
        val corrected = viewModel.state.value.drafts
        coVerify(exactly = 0) { store.save(any(), any(), any(), any()) }

        coEvery { store.save(ownerId, corrected, false, MovementSource.VOICE) } returns listOf("voice")
        viewModel.save()
        runCurrent()
        assertEquals(MovementSource.VOICE, viewModel.undo.value?.captureSource)
    }

    @Test
    fun failedGlobalMerchantAddStillSavesMovementWithProvisionalTextAndSchedulesRetry() = runTest {
        val retryScheduler = mockk<com.kipu.app.feature.categories.data.sync.MerchantPublishRetryScheduler>(relaxed = true)
        val prefetcher = mockk<com.kipu.app.feature.categories.data.sync.MerchantLogoPrefetcher>(relaxed = true)
        val parser = LocalRuleParser()
        val vm = TextMovementViewModel(
            session, store, parser, interpretation, categories,
            SetMerchantCategoryPreference(categories), discovery, SaveMerchantAliasRule(categories), handoff,
            logoPrefetcher = prefetcher, publishRetryScheduler = retryScheduler,
        )
        val logo = MerchantSearchCandidate("Crepier", "crepier.pe", "https://img.logo.dev/crepier.pe", query = "crepier")
        coEvery { discovery.searchInternet("Crepier") } returns listOf(logo)
        coEvery { discovery.add(logo) } throws IllegalStateException("offline")
        coEvery { store.save(ownerId, any(), false, MovementSource.TEXT) } returns listOf("mov-1")

        vm.changePhrase("Gasté 189 en una mochila crepier con efectivo")
        vm.interpret()
        runCurrent()
        verify(atLeast = 1) { prefetcher.prefetch("https://img.logo.dev/crepier.pe") }
        vm.updateDraft(0) { it.copy(categoryId = "food") }
        vm.save()
        runCurrent()

        assertTrue(vm.state.value.submitted)
        coVerify(exactly = 1) {
            store.save(ownerId, match {
                it.single().merchantId == null && it.single().merchantProvisionalText == "Crepier"
            }, false, MovementSource.TEXT)
        }
        verify(exactly = 1) { retryScheduler.schedule(ownerId, "mov-1", "food", logo) }
    }

    @Test
    fun parallelPrefetchDuringAiResolvesLogoImmediatelyWhenReviewOpens() = runTest {
        val phrase = "Gasté 59 en Crisol con efectivo"
        val aiResponse = CompletableDeferred<MovementInterpretationResult>()
        val crisolPe = MerchantSearchCandidate("Crisol", "crisol.com.pe", "https://img.logo.dev/crisol.com.pe", query = "crisol")
        val elCrisol = MerchantSearchCandidate("El Crisol", "elcrisol.net", "https://img.logo.dev/elcrisol.net", query = "crisol")
        coEvery { discovery.searchInternet("Crisol") } returns listOf(elCrisol, crisolPe)
        coEvery { interpretation.interpret(ownerId, phrase, textDraftTestContext, any(), any()) } coAnswers {
            arg<() -> Unit>(3).invoke()
            aiResponse.await()
        }

        interpret(phrase)
        runCurrent()
        // Merchant search already ran in parallel while AI was still pending!
        coVerify(exactly = 1) { discovery.searchInternet("Crisol") }

        val parsed = LocalRuleParser().parse(phrase, textDraftTestContext).single().copy(
            categoryId = "food",
            merchantSuggestedDomain = "crisol.com.pe",
        )
        aiResponse.complete(MovementInterpretationResult(listOf(parsed), InterpretationStatus.AI))
        runCurrent()

        val draft = viewModel.state.value.drafts.single()
        assertEquals(DraftMerchantDiscovery.Selected(crisolPe), draft.merchantDiscovery)
        assertTrue(viewModel.state.value.canSave)
        // Reused prefetched results without issuing a second search!
        coVerify(exactly = 1) { discovery.searchInternet("Crisol") }
        coVerify(exactly = 0) { discovery.add(any()) }
    }

    @Test
    fun creditInstallmentPurchaseDiscoversMerchantAndHandsOffResolvedIdAndCatalogEntry() = runTest {
        val phrase = "compré un polo de la marca Adidas a 400 soles con mi tarjeta de crédito a 12 meses"
        val adidasCandidate = MerchantSearchCandidate(
            name = "Adidas",
            domain = "adidas.com",
            logoUrl = "https://img.logo.dev/adidas.com",
            query = "adidas",
        )
        val adidasEntry = MerchantCatalogEntry(
            id = MerchantId("m-adidas"),
            name = "Adidas",
            normalizedName = "adidas",
            domain = "adidas.com",
            logoUrl = "https://img.logo.dev/adidas.com",
        )
        val initialProposal = ActionProposal.CreditInstallmentPurchase(
            currency = com.kipu.app.core.finance.domain.model.Currency.PEN,
            amountMinor = 40_000L,
            installments = 12,
            cardId = "visa",
            merchant = com.kipu.app.feature.movements.domain.DraftMerchant(id = null, name = "Adidas", categoryId = null),
            note = "Polo",
        )
        coEvery { interpretation.interpret(ownerId, phrase, textDraftTestContext, any(), any()) } returns
            MovementInterpretationResult(initialProposal, InterpretationStatus.LOCAL)
        coEvery { discovery.searchInternet("Adidas") } returns listOf(adidasCandidate)
        coEvery { discovery.add(adidasCandidate) } returns adidasEntry

        interpret(phrase)
        runCurrent()

        val resolved = viewModel.state.value.action as ActionProposal.CreditInstallmentPurchase
        assertEquals("m-adidas", resolved.merchant?.id)
        assertEquals("Adidas", resolved.merchant?.name)
        assertTrue(viewModel.state.value.context?.merchantCatalog?.any { it.id == MerchantId("m-adidas") && it.logoUrl == "https://img.logo.dev/adidas.com" } == true)
        every { handoff.put(resolved, ownerId) } returns "draft-1"
        val draftId = viewModel.handOffAction(resolved)
        assertEquals("draft-1", draftId)
        verify(exactly = 1) { handoff.put(resolved, ownerId) }
    }

    private fun interpret(text: String) {
        viewModel.changePhrase(text)
        viewModel.interpret()
    }
}
