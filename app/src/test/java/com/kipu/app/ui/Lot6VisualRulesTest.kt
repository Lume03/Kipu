package com.kipu.app.ui

import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.CreditUtilizationNotification
import com.kipu.app.feature.accounts.presentation.dashboard.dashboardCreditAlerts
import com.kipu.app.feature.accounts.presentation.dashboard.heroSnapOffset
import com.kipu.app.feature.analytics.presentation.ringAmountAbove
import com.kipu.app.feature.assistant.domain.AssistantError
import com.kipu.app.feature.assistant.presentation.assistantNeedsConsent
import com.kipu.app.feature.budgets.presentation.budgetTimeCaption
import com.kipu.app.feature.capture.presentation.CaptureAutomationStatus
import com.kipu.app.feature.capture.presentation.captureInboxEmptyTitle
import com.kipu.app.feature.categories.presentation.categories.categoryIconDescription
import com.kipu.app.feature.categories.presentation.categories.categoryQuotaBadge
import com.kipu.app.feature.movements.presentation.subcategoryCountLabel
import com.kipu.app.feature.plans.domain.model.CommercialOption
import com.kipu.app.feature.plans.presentation.PlanSelectionUiState
import com.kipu.app.navigation.PlanningTab
import com.kipu.app.navigation.planPreferenceRoute
import com.kipu.app.navigation.planningLimitedTabs
import com.kipu.app.navigation.planningLimitedTabsMask
import com.kipu.app.ui.component.formatShortSpanishDateTime
import com.kipu.app.ui.component.kipuDateFormatter
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure rules behind the lot 6 visual changes (audit 2026-12-15, section 5). */
class Lot6VisualRulesTest {

    // 5.1 The (+) never becomes a lock: limited tabs travel to the creation menu instead.
    @Test fun limitedTabsRoundTripThroughTheSavedStateMask() {
        val tabs = setOf(PlanningTab.GOALS, PlanningTab.DEBTS)
        assertEquals(tabs, planningLimitedTabs(planningLimitedTabsMask(tabs)))
        assertEquals(emptySet<PlanningTab>(), planningLimitedTabs(planningLimitedTabsMask(emptyList())))
    }

    // 5.4 At most one alert per active card, the latest threshold, named after the card.
    @Test fun dashboardShowsOnlyTheLatestAlertOfEachActiveCard() {
        val visa = card("visa", alias = "BCP Visa")
        val alerts = dashboardCreditAlerts(
            listOf(
                notification("n50", visa, "Uso de crédito: 50%", "2026-12-01T10:00:00Z"),
                notification("n80", visa, "Uso de crédito: 80%", "2026-12-10T10:00:00Z"),
            ),
            listOf(visa),
        )
        assertEquals(listOf("n80"), alerts.map { it.notification.id })
        assertEquals("Uso de crédito: 80% · BCP Visa", alerts.single().title)
    }

    @Test fun dashboardShowsTheHighestThresholdWhenOnePurchaseCrossesSeveral() {
        val visa = card("visa", alias = "BCP Visa")
        val at = "2026-12-16T01:54:08.883976Z"
        val alerts = dashboardCreditAlerts(
            listOf(
                notification("n50", visa, "Uso de crédito: 50%", at, eventKey = "credit-utilization-v1:u:visa:tx:5000"),
                notification("n80", visa, "Uso de crédito: 80%", at, eventKey = "credit-utilization-v1:u:visa:tx:8000"),
            ),
            listOf(visa),
        )
        assertEquals("Uso de crédito: 80% · BCP Visa", alerts.single().title)
    }

    @Test fun dashboardShowsNoAlertWithoutActiveCreditCards() {
        val archived = card("old", alias = "Vieja").copy(isArchived = true)
        val notifications = listOf(notification("n1", archived, "Uso de crédito: 50%", "2026-12-01T10:00:00Z"))
        assertTrue(dashboardCreditAlerts(notifications, emptyList()).isEmpty())
        assertTrue(dashboardCreditAlerts(notifications, listOf(archived)).isEmpty())
    }

    @Test fun cardWithoutAliasIsNamedByIssuerAndLastDigits() {
        val card = card("c", alias = null)
        val alert = dashboardCreditAlerts(listOf(notification("n", card, "Uso de crédito: 50%", "2026-12-01T10:00:00Z")), listOf(card))
        assertEquals("Uso de crédito: 50% · BCP •1234", alert.single().title)
    }

    // 5.4 The balance hero never rests half hidden under the fixed header.
    @Test fun heroSnapsBackOrAwayWhenPartlyHidden() {
        assertNull(heroSnapOffset(heroOffset = 0, heroSize = 300))
        assertNull(heroSnapOffset(heroOffset = -300, heroSize = 300))
        assertEquals(-100, heroSnapOffset(heroOffset = -100, heroSize = 300))
        assertEquals(100, heroSnapOffset(heroOffset = -200, heroSize = 300))
    }

    // 5.5 Without consent the empty chat leads with the consent card.
    @Test fun onlyMissingConsentShowsTheConsentCard() {
        assertTrue(assistantNeedsConsent(AssistantError.CONSENT))
        assertFalse(assistantNeedsConsent(AssistantError.QUOTA))
        assertFalse(assistantNeedsConsent(null))
    }

    // 5.6 Period moves next to the remaining days; the ring amount goes above at large text.
    @Test fun budgetCaptionJoinsPeriodAndRemainingDays() {
        assertEquals("Mensual · Quedan 17 días", budgetTimeCaption("Mensual", 17))
        assertEquals("Mensual · Queda 1 día", budgetTimeCaption("Mensual", 1))
        assertEquals("Mensual", budgetTimeCaption("Mensual", null))
        assertEquals("Quedan 3 días", budgetTimeCaption(null, 3))
        assertNull(budgetTimeCaption(null, null))
    }

    @Test fun ringAmountMovesAboveTheChartAtLargeFontScale() {
        assertFalse(ringAmountAbove(1.0f))
        assertTrue(ringAmountAbove(1.3f))
    }

    // 5.2 Spelled-out subcategory count instead of "6 Subc".
    @Test fun subcategoryCountIsSpelledOut() {
        assertEquals("6 subcategorías", subcategoryCountLabel(6))
        assertEquals("1 subcategoría", subcategoryCountLabel(1))
    }

    // 5.7 Capture inbox, categories, plans and dates.
    @Test fun emptyCaptureInboxSaysWhenCaptureIsOff() {
        assertEquals("Todo al día", captureInboxEmptyTitle(CaptureAutomationStatus.ACTIVE))
        assertEquals("Captura automática desactivada", captureInboxEmptyTitle(CaptureAutomationStatus.SETUP_REQUIRED))
        assertEquals("Captura automática desactivada", captureInboxEmptyTitle(CaptureAutomationStatus.PREMIUM_REQUIRED))
    }

    @Test fun quotaNoteAppearsOnlyOnExceptions() {
        assertNull(categoryQuotaBadge(isCustom = false, isGeneral = false))
        assertEquals("Usa 1 cupo", categoryQuotaBadge(isCustom = true, isGeneral = false))
        assertEquals("Usa 1 cupo en gastos e ingresos", categoryQuotaBadge(isCustom = false, isGeneral = true))
    }

    @Test fun categoryIconsAreDescribedInSpanish() {
        assertEquals("Ícono Música", categoryIconDescription("music_note"))
        assertEquals("Ícono Auto", categoryIconDescription("directions_car"))
        assertEquals("Ícono de categoría", categoryIconDescription("unknown_icon"))
    }

    @Test fun currentPlanIsMarkedAndNotActivatedAgain() {
        val state = PlanSelectionUiState(selectedOption = CommercialOption.FREE, currentOption = CommercialOption.FREE)
        assertTrue(state.isCurrentSelected)
        assertFalse(state.copy(selectedOption = CommercialOption.ANNUAL).isCurrentSelected)
        assertFalse(PlanSelectionUiState(selectedOption = CommercialOption.FREE).isCurrentSelected)
        assertEquals("settings/plan-preference?current=FREE", planPreferenceRoute(CommercialOption.FREE))
        assertEquals("settings/plan-preference", planPreferenceRoute())
    }

    @Test fun visibleDatesUseTheKipuMonthForm() {
        val date = LocalDate.of(2026, 12, 15)
        assertEquals("15 dic 2026", date.format(kipuDateFormatter("d MMM yyyy")))
        assertEquals("15 dic", date.format(kipuDateFormatter("d MMM")))
        assertEquals("5 set 2026", LocalDate.of(2026, 9, 5).format(kipuDateFormatter("d MMM yyyy")))
        assertEquals("5 nov 2026, 16:39", formatShortSpanishDateTime(LocalDateTime.of(2026, 11, 5, 16, 39)))
    }

    private fun card(id: String, alias: String?) = CreditCard(
        id = CardId(java.util.UUID.nameUUIDFromBytes(id.toByteArray()).toString()), userId = UserId("00000000-0000-0000-0000-0000000000aa"), alias = alias, issuer = "BCP",
        network = CardNetwork.VISA, lastFourDigits = "1234", currency = Currency.PEN,
        creditLimitMinorUnits = 500_000L, billingDay = 15, dueDay = 5,
    )

    private fun notification(id: String, card: CreditCard, title: String, createdAt: String, eventKey: String? = null) =
        CreditUtilizationNotification(id, card.id.value, title, "La utilización de tu tarjeta alcanzó el umbral.", eventKey, createdAt)
}
