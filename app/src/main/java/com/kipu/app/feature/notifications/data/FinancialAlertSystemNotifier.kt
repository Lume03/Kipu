package com.kipu.app.feature.notifications.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kipu.app.MainActivity
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.assistant.presentation.maskAssistantAmounts
import com.kipu.app.feature.notifications.data.local.AppNotificationEntity
import com.kipu.app.feature.settings.data.local.ProfilePreferencesDao
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Presents a financial alert already stored in the center (budget threshold or card utilization) as an
 * Android notification. The center row stays the source of truth: without POST_NOTIFICATIONS the alert
 * is still listed in-app, and the Android notification is tagged by the row id so a repeat never duplicates.
 */
interface FinancialAlertSystemNotifier {
    suspend fun publish(notice: AppNotificationEntity)

    object None : FinancialAlertSystemNotifier {
        override suspend fun publish(notice: AppNotificationEntity) = Unit
    }

    companion object {
        const val CENTER_DEEP_LINK = "kipu://notifications/center"
        private val PUBLISHED_TYPES = setOf(
            "BUDGET_ALERT",
            "CREDIT_THRESHOLD",
            "CREDIT_UTILIZATION_THRESHOLD_CROSSED",
        )

        fun isPublishable(notice: AppNotificationEntity): Boolean =
            !notice.isRead && notice.deletedAt == null &&
                isFinancialAlert(notice.notificationType)

        internal fun isFinancialAlert(type: String): Boolean =
            type.trim().uppercase(Locale.ROOT) in PUBLISHED_TYPES
    }
}

@Singleton
class AndroidFinancialAlertSystemNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val sessionCoordinator: SessionCoordinator,
    private val profiles: ProfilePreferencesDao,
) : FinancialAlertSystemNotifier {
    override suspend fun publish(notice: AppNotificationEntity) {
        if (!FinancialAlertSystemNotifier.isPublishable(notice)) return
        if (!isAvailable(notice.userId) || !canPost()) return
        val masked = shouldMask(notice.userId)
        // The profile read suspends; the app can lock or change owner while it is in flight.
        if (!isAvailable(notice.userId)) return
        createChannel()
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse(FinancialAlertSystemNotifier.CENTER_DEEP_LINK)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            "${notice.userId}:${notice.id}".hashCode(),
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val publicVersion = alertBuilder(pendingIntent)
            .setContentTitle("Alerta financiera")
            .setContentText("Abre Kipu para ver el aviso.")
            .build()
        val body = maskAssistantAmounts(notice.body, masked)
        val notification = alertBuilder(pendingIntent)
            .setContentTitle(maskAssistantAmounts(notice.title, masked))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(publicVersion)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        try {
            NotificationManagerCompat.from(context).notify("financial-alert:${notice.userId}:${notice.id}", 0, notification)
        } catch (_: SecurityException) {
            // The permission can be revoked after the check; the alert remains in the center.
        }
    }

    private fun alertBuilder(pendingIntent: PendingIntent) = NotificationCompat.Builder(context, CHANNEL_ID)
        .setSmallIcon(com.kipu.app.R.drawable.ic_stat_kipu)
        .setColor(KIPU_NOTIFICATION_COLOR)
        .setContentIntent(pendingIntent)
        .setAutoCancel(true)

    private fun isAvailable(userId: String): Boolean =
        (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId == userId

    private suspend fun shouldMask(userId: String): Boolean = try {
        profiles.findProfile(UUID.fromString(userId))?.hideBalances ?: true
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        true // Missing or unavailable profile data must not expose an amount.
    }

    private fun canPost(): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Alertas financieras", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Avisos de presupuestos y uso de tarjetas de crédito."
            },
        )
    }

    private companion object {
        const val CHANNEL_ID = "financial-alerts"
    }
}
