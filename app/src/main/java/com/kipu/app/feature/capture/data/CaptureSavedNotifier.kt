package com.kipu.app.feature.capture.data

import android.content.Context
import com.kipu.app.feature.accounts.data.local.AccountDao
import com.kipu.app.feature.capture.domain.CaptureAccessGate
import com.kipu.app.feature.capture.domain.CaptureCandidateRecord
import com.kipu.app.feature.capture.domain.CaptureCandidateResolvedListener
import com.kipu.app.feature.capture.domain.CaptureCandidateStatus
import com.kipu.app.feature.capture.domain.CaptureFollowup
import com.kipu.app.feature.capture.domain.CaptureRegistrationReceipts
import com.kipu.app.feature.capture.presentation.displayName
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.settings.data.local.ProfilePreferencesDao
import com.kipu.app.ui.component.formatMoney
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.UUID
import javax.inject.Inject

fun interface CaptureSavedSystemNotifier {
    fun publish(ownerId: String, transactionId: String, body: String)
}

class CaptureSavedNotifier @Inject constructor(
    private val receipts: CaptureRegistrationReceipts,
    private val accounts: AccountDao,
    private val profiles: ProfilePreferencesDao,
    private val system: CaptureSavedSystemNotifier,
) : CaptureCandidateResolvedListener {
    override val followupFlag = CaptureFollowup.SAVED_NOTICE

    override suspend fun onResolved(candidate: CaptureCandidateRecord, transactionId: String) {
        if (candidate.status != CaptureCandidateStatus.AUTO_REGISTERED) return
        // Only the registering leg has a ledger receipt.
        val transaction = candidate.resolutionKey?.let { receipts.find(candidate.ownerId, it) }
            ?.takeIf { it.id == transactionId } ?: return
        // Unknown preference defaults to masked, like the Camayoc notices.
        val masked = runCatching { UUID.fromString(candidate.ownerId) }.getOrNull()
            ?.let { profiles.findProfile(it)?.hideBalances } ?: true
        val amount = formatMoney(transaction.amountMinor, transaction.currency, isMasked = masked)
        val body = when (transaction.type) {
            MovementType.TRANSFER -> {
                val source = transaction.sourceAccountId?.let { accounts.getById(candidate.ownerId, it)?.alias }
                val destination = transaction.destinationAccountId?.let { accounts.getById(candidate.ownerId, it)?.alias }
                "$amount · ${source ?: "Origen"} → ${destination ?: "Destino"}"
            }
            else -> {
                val signed = if (transaction.type == MovementType.INCOME) "+$amount" else "−$amount"
                listOfNotNull(signed, candidate.merchantSourceText, candidate.provider.displayName()).joinToString(" · ")
            }
        }
        system.publish(candidate.ownerId, transactionId, body)
    }
}

class AndroidCaptureSavedSystemNotifier @Inject constructor(
    @ApplicationContext private val context: Context,
    private val gate: CaptureAccessGate,
) : CaptureSavedSystemNotifier {
    override fun publish(ownerId: String, transactionId: String, body: String) {
        if (gate.currentOwnerId() != ownerId) return
        publishCaptureNotification(context, "capture-saved", "Movimientos guardados", "CAPTURE_SAVED:$ownerId:$transactionId",
            "Guardado en Kipu", body, "kipu://widget/movements", "Guardaste un movimiento")
    }
}
