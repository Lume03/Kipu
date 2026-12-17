package com.kipu.app.feature.notifications.data

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.core.app.NotificationCompat
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.notifications.data.local.AppNotificationEntity
import com.kipu.app.feature.settings.data.local.ProfilePreferencesDao
import com.kipu.app.feature.settings.data.local.UserProfileCacheEntity
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [32])
class FinancialAlertSystemNotificationTest {
    private val context = RuntimeEnvironment.getApplication()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val owner = UUID.randomUUID().toString()
    private val access = MutableStateFlow<LocalAccess>(LocalAccess.Available(owner, RemoteSession.Absent))
    private val session = mockk<SessionCoordinator> {
        every { currentOwner } returns LocalOwner(owner)
        every { localAccess } returns access
    }
    private val notice = AppNotificationEntity(
        "alert", owner, "Alerta de tarjeta", "Uso actual: S/ 250.50", "CREDIT_THRESHOLD",
        "CARD", "card", createdAt = Instant.EPOCH,
    )
    private var hideBalances = false
    private val profiles = mockk<ProfilePreferencesDao> {
        coEvery { findProfile(UUID.fromString(owner)) } coAnswers {
            UserProfileCacheEntity(UUID.fromString(owner), "Test", hideBalances = hideBalances)
        }
    }
    private val notifier = AndroidFinancialAlertSystemNotifier(context, session, profiles)

    @Test fun lockScreenUsesOnlyGenericPublicContent() = runTest {
        notifier.publish(notice)
        val notification = manager.activeNotifications.single().notification

        assertEquals(notice.body, notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, notification.visibility)
        val publicVersion = notification.publicVersion
        assertNotNull(publicVersion)
        assertFalse(publicVersion!!.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("250.50"))
    }

    @Test fun hiddenBalancesAreRedactedInBothCompactAndExpandedContent() = runTest {
        hideBalances = true

        notifier.publish(notice)

        val extras = manager.activeNotifications.single().notification.extras
        for (key in listOf(Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT)) {
            val text = extras.getCharSequence(key).toString()
            assertFalse(text.contains("250.50"))
            org.junit.Assert.assertTrue(text.startsWith("Uso actual:"))
        }
    }

    @Test fun protectedOwnerDoesNotPostFinancialAlert() = runTest {
        access.value = LocalAccess.Protected(owner, "APP_LOCKED")

        notifier.publish(notice)

        assertEquals(0, manager.activeNotifications.size)
    }

    @Test fun missingProfileDefaultsToMaskingAmounts() = runTest {
        coEvery { profiles.findProfile(UUID.fromString(owner)) } returns null

        notifier.publish(notice)

        val extras = manager.activeNotifications.single().notification.extras
        assertFalse(extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("250.50"))
    }

    @Test fun lockingWhileReadingProfilePreventsPosting() = runTest {
        coEvery { profiles.findProfile(UUID.fromString(owner)) } coAnswers {
            access.value = LocalAccess.Protected(owner, "APP_LOCKED")
            UserProfileCacheEntity(UUID.fromString(owner), "Test", hideBalances = false)
        }

        notifier.publish(notice)

        assertEquals(0, manager.activeNotifications.size)
    }

    @Test fun notificationTitleAmountIsMaskedWhenHideBalancesIsEnabled() = runTest {
        hideBalances = true
        val titledNotice = notice.copy(title = "Cargo de S/ 250.50 en tarjeta")

        notifier.publish(titledNotice)

        val extras = manager.activeNotifications.single().notification.extras
        assertFalse(extras.getCharSequence(Notification.EXTRA_TITLE).toString().contains("250.50"))
    }
}
