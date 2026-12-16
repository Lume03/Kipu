package com.kipu.app.feature.movements.presentation

import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.model.DebtSummary
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.domain.model.TransactionItem
import java.time.Instant

/** Where a movement created by another feature (debt, card, goal, account) is managed. */
sealed interface GeneratedMovementLink {
    /** [counterpartyName] comes from the generated note; [debtId] is resolved later from the debts. */
    data class Debt(val counterpartyName: String?, val debtId: String? = null) : GeneratedMovementLink
    data class Card(val cardId: String) : GeneratedMovementLink
    data object Goals : GeneratedMovementLink
    data class Account(val accountId: String) : GeneratedMovementLink
}

/** Explanation shown in the detail of a movement the user cannot edit or void from there. */
internal data class GeneratedMovementOrigin(
    val explanation: String,
    val actionLabel: String? = null,
    val link: GeneratedMovementLink? = null,
)

private const val DEBT_RECEIVED_NOTE = "Préstamo recibido:"
private const val DEBT_GIVEN_NOTE = "Préstamo entregado:"

/**
 * Explains why a system-generated movement has no edit/void actions and where it is managed.
 * Returns null for movements whose actions are available in the detail.
 */
internal fun generatedMovementOrigin(item: TransactionItem): GeneratedMovementOrigin? {
    val tx = item.transaction
    if (canVoidMovement(item) || item.voidBlockCode != null) return null
    val kind = (tx.operationKind?.takeUnless { it.equals("STANDARD", ignoreCase = true) } ?: tx.legacyKind)
        ?.uppercase()
    val account = tx.sourceAccountId ?: tx.destinationAccountId
    val card = tx.cardId?.let { GeneratedMovementLink.Card(it) }
    return when (kind) {
        "DEBT_DISBURSEMENT" -> {
            val name = disbursementCounterparty(tx.note)
            val subject = name?.let { "«$it»" }
            val explanation = if (tx.type == MovementType.INCOME) {
                "Este ingreso lo creó la deuda${subject?.let { " $it" }.orEmpty()}. Para cambiarlo, edita la deuda."
            } else {
                "Este gasto lo creó el préstamo que entregaste${subject?.let { " a $it" }.orEmpty()}. Para cambiarlo, edita la deuda."
            }
            GeneratedMovementOrigin(explanation, "Ver deuda", GeneratedMovementLink.Debt(name))
        }
        "CARD_PAYMENT", "CARD_PAYMENT_CASH" -> GeneratedMovementOrigin(
            "Este movimiento es el pago de una tarjeta. Para cambiarlo, gestiónalo desde la tarjeta.",
            card?.let { "Ver tarjeta" }, card,
        )
        "STATEMENT_INSTALLMENT" -> GeneratedMovementOrigin(
            "Esta cuota viene de un estado de cuenta importado. Para cambiarla, revisa la tarjeta.",
            card?.let { "Ver tarjeta" }, card,
        )
        "GOAL_FUNDING" -> GeneratedMovementOrigin(
            "Este movimiento lo creó un aporte a una meta. Para cambiarlo, gestiónalo desde Metas.",
            "Ver metas", GeneratedMovementLink.Goals,
        )
        "OPENING" -> GeneratedMovementOrigin(
            "Este es el saldo inicial de la cuenta. Para cambiarlo, edita la cuenta.",
            account?.let { "Ver cuenta" }, account?.let { GeneratedMovementLink.Account(it) },
        )
        "ADJUSTMENT" -> GeneratedMovementOrigin(
            "Este movimiento es un ajuste de saldo de la cuenta. Para cambiarlo, edita la cuenta.",
            account?.let { "Ver cuenta" }, account?.let { GeneratedMovementLink.Account(it) },
        )
        "REVERSAL" -> GeneratedMovementOrigin("Este movimiento revierte otro y no se puede cambiar.")
        else -> if (card != null) {
            GeneratedMovementOrigin(
                "Este movimiento pertenece a una tarjeta. Para cambiarlo, gestiónalo desde la tarjeta.",
                "Ver tarjeta", card,
            )
        } else {
            GeneratedMovementOrigin("Kipu creó este movimiento automáticamente; no se edita desde aquí.")
        }
    }
}

private fun disbursementCounterparty(note: String?): String? {
    val text = note?.trim() ?: return null
    val prefix = listOf(DEBT_RECEIVED_NOTE, DEBT_GIVEN_NOTE).firstOrNull { text.startsWith(it) } ?: return null
    return text.removePrefix(prefix).trim().takeIf(String::isNotEmpty)
}

/**
 * Finds the debt that created a disbursement movement. Movements carry no debt id, so the match uses
 * what the debt opening wrote: counterparty, direction, currency and, to break ties, principal and date.
 * Returns null unless exactly one debt matches.
 */
internal fun matchDisbursementDebt(item: TransactionItem, debts: List<DebtSummary>): String? {
    val tx = item.transaction
    val link = generatedMovementOrigin(item)?.link as? GeneratedMovementLink.Debt ?: return null
    val name = link.counterpartyName ?: return null
    val type = if (tx.type == MovementType.INCOME) DebtObligationType.PAYABLE else DebtObligationType.RECEIVABLE
    val candidates = debts.filter {
        it.obligationType == type && it.currencyCode == tx.currency && it.counterpartyName.trim().equals(name, ignoreCase = true)
    }
    if (candidates.size == 1) return candidates.single().debtId
    val openedOn = Instant.ofEpochMilli(tx.occurredAt).atZone(LIMA_BUSINESS_ZONE).toLocalDate()
    return candidates.filter { it.principalMinor == tx.amountMinor && it.openedOn == openedOn }
        .singleOrNull()?.debtId
}

/** Options of the "¿Cómo quieres registrar?" menu, in display order. */
internal enum class MovementEntryOption { VOICE, WRITE, FORM, RECURRENCE }

/** Voice and phrase first, then the form, then recurring payments (order before 2026-12-15). */
internal fun movementEntryOptions(recurrenceAvailable: Boolean): List<MovementEntryOption> =
    MovementEntryOption.entries.filter { it != MovementEntryOption.RECURRENCE || recurrenceAvailable }
