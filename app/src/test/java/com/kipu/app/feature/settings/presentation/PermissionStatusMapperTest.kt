package com.kipu.app.feature.settings.presentation

import com.kipu.app.feature.settings.domain.model.CapabilityState
import com.kipu.app.feature.settings.domain.model.ConsentState
import com.kipu.app.feature.settings.domain.model.DeviceAuthorization
import com.kipu.app.feature.settings.domain.model.PermissionSource
import com.kipu.app.ui.component.KipuChipTone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionStatusMapperTest {

    @Test
    fun `own notifications inactive uses switch and offers settings`() {
        val status = resolvePermissionStatus(
            item = item(
                source = PermissionSource.OWN_NOTIFICATIONS,
                deviceAuth = DeviceAuthorization.GRANTED,
                consentState = ConsentState.NOT_EXPLAINED,
                isProcessingAuthorized = false,
            ),
            isPremiumUser = false,
        )
        assertEquals(PermissionStatusKind.INACTIVE, status.kind)
        assertEquals("Inactivo", status.label)
        assertEquals(PermissionTrailingControl.SWITCH, status.trailingControl)
        assertFalse(status.showEnableAction)
        assertTrue(status.showSettingsAction)
        assertFalse(status.showRevokeAction)
    }

    @Test
    fun `own notifications active uses positive status and switch`() {
        val status = resolvePermissionStatus(
            item = item(
                source = PermissionSource.OWN_NOTIFICATIONS,
                deviceAuth = DeviceAuthorization.GRANTED,
                consentState = ConsentState.GRANTED,
                capabilityState = CapabilityState.ALLOWED,
                isProcessingAuthorized = true,
            ),
            isPremiumUser = false,
        )
        assertEquals(PermissionStatusKind.ACTIVE, status.kind)
        assertEquals("Activo", status.label)
        assertEquals(KipuChipTone.POSITIVE, status.tone)
        assertEquals(PermissionTrailingControl.SWITCH, status.trailingControl)
        assertTrue(status.showSettingsAction)
    }

    @Test
    fun `own notifications with consent but denied Android permission shows missing permission chip`() {
        val status = resolvePermissionStatus(
            item = item(
                source = PermissionSource.OWN_NOTIFICATIONS,
                deviceAuth = DeviceAuthorization.DENIED,
                consentState = ConsentState.GRANTED,
                isProcessingAuthorized = false,
            ),
            isPremiumUser = false,
        )
        assertEquals(PermissionStatusKind.NEEDS_PERMISSION, status.kind)
        assertEquals("Falta permiso", status.label)
        assertEquals(KipuChipTone.WARNING, status.tone)
        assertEquals(PermissionTrailingControl.STATUS_CHIP, status.trailingControl)
        assertTrue(status.showSettingsAction)
        assertTrue(status.showRevokeAction)
    }

    @Test
    fun `bank notifications on Free shows Premium chip and hides Android settings shortcut`() {
        val status = resolvePermissionStatus(
            item = item(
                source = PermissionSource.OTHER_APP_NOTIFICATION_CONTENT,
                deviceAuth = DeviceAuthorization.DENIED,
                consentState = ConsentState.NOT_EXPLAINED,
                requiresPremium = true,
            ),
            isPremiumUser = false,
        )
        assertEquals(PermissionStatusKind.PREMIUM_REQUIRED, status.kind)
        assertEquals("Premium", status.label)
        assertEquals(PermissionTrailingControl.STATUS_CHIP, status.trailingControl)
        assertTrue(status.showEnableAction)
        assertFalse(status.showSettingsAction)
        assertFalse(status.showRevokeAction)
    }

    @Test
    fun `bank notifications on Free with prior consent still shows Premium and allows revoke`() {
        val status = resolvePermissionStatus(
            item = item(
                source = PermissionSource.OTHER_APP_NOTIFICATION_CONTENT,
                deviceAuth = DeviceAuthorization.DENIED,
                consentState = ConsentState.GRANTED,
                requiresPremium = true,
            ),
            isPremiumUser = false,
        )
        assertEquals(PermissionStatusKind.PREMIUM_REQUIRED, status.kind)
        assertEquals("Premium", status.label)
        assertTrue(status.showEnableAction)
        assertFalse(status.showSettingsAction)
        assertTrue(status.showRevokeAction)
    }

    @Test
    fun `bank notifications on Premium without Android access shows missing permission chip`() {
        val status = resolvePermissionStatus(
            item = item(
                source = PermissionSource.OTHER_APP_NOTIFICATION_CONTENT,
                deviceAuth = DeviceAuthorization.DENIED,
                consentState = ConsentState.GRANTED,
                requiresPremium = true,
                isProcessingAuthorized = false,
            ),
            isPremiumUser = true,
        )
        assertEquals(PermissionStatusKind.NEEDS_PERMISSION, status.kind)
        assertEquals("Falta permiso", status.label)
        assertEquals(KipuChipTone.WARNING, status.tone)
        assertEquals(PermissionTrailingControl.STATUS_CHIP, status.trailingControl)
        assertFalse(status.showEnableAction)
        assertTrue(status.showSettingsAction)
        assertTrue(status.showRevokeAction)
    }

    @Test
    fun `bank notifications on Premium inactive uses switch`() {
        val status = resolvePermissionStatus(
            item = item(
                source = PermissionSource.OTHER_APP_NOTIFICATION_CONTENT,
                deviceAuth = DeviceAuthorization.DENIED,
                consentState = ConsentState.NOT_EXPLAINED,
                requiresPremium = true,
            ),
            isPremiumUser = true,
        )
        assertEquals(PermissionStatusKind.INACTIVE, status.kind)
        assertEquals(PermissionTrailingControl.SWITCH, status.trailingControl)
        assertTrue(status.showSettingsAction)
    }

    @Test
    fun `bank notifications on Premium authorized shows active switch`() {
        val status = resolvePermissionStatus(
            item = item(
                source = PermissionSource.OTHER_APP_NOTIFICATION_CONTENT,
                deviceAuth = DeviceAuthorization.GRANTED,
                consentState = ConsentState.GRANTED,
                capabilityState = CapabilityState.ALLOWED,
                requiresPremium = true,
                isProcessingAuthorized = true,
            ),
            isPremiumUser = true,
        )
        assertEquals(PermissionStatusKind.ACTIVE, status.kind)
        assertEquals("Activo", status.label)
        assertEquals(PermissionTrailingControl.SWITCH, status.trailingControl)
        assertTrue(status.showSettingsAction)
    }

    @Test
    fun `local ocr never shows Android settings shortcut`() {
        val inactive = resolvePermissionStatus(
            item = item(
                source = PermissionSource.YAPE_RECEIPT_OCR,
                deviceAuth = DeviceAuthorization.NOT_APPLICABLE,
                consentState = ConsentState.NOT_EXPLAINED,
            ),
            isPremiumUser = false,
        )
        val active = resolvePermissionStatus(
            item = item(
                source = PermissionSource.YAPE_RECEIPT_OCR,
                deviceAuth = DeviceAuthorization.NOT_APPLICABLE,
                consentState = ConsentState.GRANTED,
                capabilityState = CapabilityState.ALLOWED,
                isProcessingAuthorized = true,
            ),
            isPremiumUser = false,
        )
        assertEquals(PermissionTrailingControl.SWITCH, inactive.trailingControl)
        assertFalse(inactive.showSettingsAction)
        assertEquals(PermissionStatusKind.ACTIVE, active.kind)
        assertEquals(PermissionTrailingControl.SWITCH, active.trailingControl)
        assertFalse(active.showSettingsAction)
    }

    @Test
    fun `diagnostic labels map device and consent states clearly`() {
        assertEquals("No requiere permiso de Android", deviceAuthorizationLabel(DeviceAuthorization.NOT_APPLICABLE))
        assertEquals("Concedido en sistema", deviceAuthorizationLabel(DeviceAuthorization.GRANTED))
        assertEquals("Desactivado en sistema", deviceAuthorizationLabel(DeviceAuthorization.DENIED))
        assertEquals("Consentimiento otorgado", consentStateLabel(ConsentState.GRANTED))
        assertEquals("Sin consentimiento de cuenta", consentStateLabel(ConsentState.REVOKED))
    }

    private fun item(
        source: PermissionSource,
        deviceAuth: DeviceAuthorization,
        consentState: ConsentState,
        capabilityState: CapabilityState = CapabilityState.UNKNOWN,
        isProcessingAuthorized: Boolean = false,
        requiresPremium: Boolean = false,
    ) = PermissionItemUiState(
        source = source,
        title = source.name,
        description = "desc",
        rationale = "rationale",
        deviceAuth = deviceAuth,
        consentState = consentState,
        capabilityState = capabilityState,
        isProcessingAuthorized = isProcessingAuthorized,
        requiresPremium = requiresPremium,
    )
}
