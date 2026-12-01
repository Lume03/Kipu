package com.kipu.app.feature.assistant.notices

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kipu.app.MainActivity
import com.kipu.app.R
import com.kipu.app.feature.notifications.data.KIPU_NOTIFICATION_COLOR
import java.time.LocalDate

internal data class CamayocNoticeTap(val owner: String, val question: String) {
    fun intent(context: Context) = Intent(context, MainActivity::class.java)
        .setAction(ACTION)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(OWNER, owner)
        .putExtra(QUESTION, question)

    fun save(state: Bundle) {
        state.putString(OWNER, owner)
        state.putString(QUESTION, question)
    }

    companion object {
        private const val ACTION = "com.kipu.app.action.OPEN_CAMAYOC_NOTICE"
        private const val OWNER = "camayoc_notice_owner"
        private const val QUESTION = "camayoc_notice_question"

        fun consume(intent: Intent?): CamayocNoticeTap? {
            if (intent?.action != ACTION) return null
            val owner = intent.getStringExtra(OWNER)
            val question = intent.getStringExtra(QUESTION)
            intent.removeExtra(OWNER)
            intent.removeExtra(QUESTION)
            return parse(owner, question)
        }

        fun restore(state: Bundle?): CamayocNoticeTap? =
            parse(state?.getString(OWNER), state?.getString(QUESTION))

        private fun parse(owner: String?, question: String?): CamayocNoticeTap? =
            if (owner.isNullOrBlank() || question.isNullOrBlank() || question.length > 1200) null
            else CamayocNoticeTap(owner, question)
    }
}

internal class CamayocNoticeDelivery(private val context: Context) {
    private val preferences = context.getSharedPreferences("camayoc_notices", Context.MODE_PRIVATE)
    private val manager = context.getSystemService(NotificationManager::class.java)
    val enabled: Boolean get() = preferences.getBoolean("enabled", true)

    fun setEnabled(enabled: Boolean) = synchronized(deliveryLock) {
        preferences.edit().putBoolean("enabled", enabled).apply()
        if (!enabled) cancel()
    }

    fun cancel() = manager.cancel(NOTIFICATION_ID)

    fun canPost(): Boolean = enabled &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED) &&
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 26 || manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE)

    fun history(owner: String): NoticeHistory {
        val day = preferences.getLong("$owner/day", Long.MIN_VALUE)
        return NoticeHistory(
            day.takeUnless { it == Long.MIN_VALUE }?.let(LocalDate::ofEpochDay),
            preferences.getStringSet("$owner/keys", emptySet()).orEmpty(),
        )
    }

    fun post(owner: String, today: LocalDate, notice: CamayocNotice, masked: Boolean) = synchronized(deliveryLock) {
        val history = history(owner)
        if (!history.eligible(today, notice.key) || !canPost()) return@synchronized
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.camayoc_notices_title), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val tap = PendingIntent.getActivity(
            context, NOTIFICATION_ID, CamayocNoticeTap(owner, notice.question).intent(context),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_CANCEL_CURRENT,
        )
        val body = notice.body(masked)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_camayoc_mono)
            .setColor(KIPU_NOTIFICATION_COLOR)
            .setContentTitle(notice.title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(tap)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(24 * 60 * 60 * 1_000L)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
        val updated = history.after(today, notice.key)
        check(preferences.edit().putLong("$owner/day", today.toEpochDay())
            .putStringSet("$owner/keys", updated.keys).commit())
    }

    private companion object {
        const val CHANNEL = "camayoc_notices"
        const val NOTIFICATION_ID = 12004
        val deliveryLock = Any()
    }
}
