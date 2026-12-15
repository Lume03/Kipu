package com.kipu.app.feature.accounts.presentation.dashboard

import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.CreditUtilizationNotification
import java.time.Instant

/** One credit-usage alert shown on "Mi dinero": the latest threshold of one active card. */
data class DashboardCreditAlert(val notification: CreditUtilizationNotification, val cardName: String) {
    val title: String get() = "${notification.title} · $cardName"
}

/**
 * Keeps at most one alert per ACTIVE credit card (the most recent threshold) and names the card.
 * Alerts of archived or unknown cards stay in the notification inbox only, so the dashboard shows
 * nothing when there are no active credit cards.
 */
fun dashboardCreditAlerts(
    notifications: List<CreditUtilizationNotification>,
    activeCards: List<CreditCard>,
): List<DashboardCreditAlert> {
    val cardsById = activeCards.filterNot { it.isArchived }.associateBy { it.id.value }
    return notifications
        .filter { it.cardId in cardsById }
        .groupBy { it.cardId }
        .mapNotNull { (cardId, alerts) ->
            val latest = alerts.maxWithOrNull(compareBy<CreditUtilizationNotification> { createdAtMillis(it.createdAt) }.thenBy { it.createdAt })
                ?: return@mapNotNull null
            val card = cardsById.getValue(cardId)
            DashboardCreditAlert(latest, card.alias?.takeIf(String::isNotBlank) ?: "${card.issuer} •${card.lastFourDigits}")
        }
        .sortedByDescending { createdAtMillis(it.notification.createdAt) }
}

private fun createdAtMillis(raw: String): Long = runCatching { Instant.parse(raw).toEpochMilli() }.getOrDefault(Long.MIN_VALUE)
