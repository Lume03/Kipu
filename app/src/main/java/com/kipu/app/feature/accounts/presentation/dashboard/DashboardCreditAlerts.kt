package com.kipu.app.feature.accounts.presentation.dashboard

import com.kipu.app.feature.accounts.domain.model.CreditUtilizationNotification
import com.kipu.app.feature.accounts.data.remote.parseFeedInstant

/**
 * The one credit-usage notice worth showing for a card: the most recent one and, when one purchase
 * crossed several thresholds at the same instant, the highest threshold. Older notices stay in the
 * notification inbox only.
 */
fun latestCreditAlert(notifications: List<CreditUtilizationNotification>): CreditUtilizationNotification? =
    notifications.maxWithOrNull(
        compareBy<CreditUtilizationNotification> { createdAtMillis(it.createdAt) }
            .thenBy { it.createdAt }
            .thenBy { thresholdBps(it.eventKey) },
    )

/** Threshold in basis points from the server event key ("credit-utilization-v1:…:8000"). */
private fun thresholdBps(eventKey: String?): Int = eventKey?.substringAfterLast(':')?.toIntOrNull() ?: 0

// Server timestamps carry an offset ("+00:00"), which Instant.parse rejects on Android.
private fun createdAtMillis(raw: String): Long = runCatching { parseFeedInstant(raw).toEpochMilli() }.getOrDefault(Long.MIN_VALUE)
