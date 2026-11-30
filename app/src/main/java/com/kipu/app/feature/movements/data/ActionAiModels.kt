package com.kipu.app.feature.movements.data

import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.categories.domain.MerchantAliasRules
import com.kipu.app.feature.debts.domain.LoanFrequency
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.debts.domain.usecase.SetDebtSchedule
import com.kipu.app.feature.goals.presentation.GoalIdea
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.DraftAccount
import com.kipu.app.feature.movements.domain.DraftAccountMatcher
import com.kipu.app.feature.movements.domain.DraftMerchantSuggestion
import com.kipu.app.feature.movements.domain.LocalActionExtractor
import com.kipu.app.feature.movements.domain.LocalIntentClassifier
import com.kipu.app.feature.movements.domain.LocalPurchaseAndSubscription
import com.kipu.app.feature.movements.domain.MAX_ACTION_AMOUNT_MINOR
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.SubscriptionCadence
import com.kipu.app.feature.movements.domain.SubscriptionFrequency
import com.kipu.app.feature.movements.domain.UnsupportedActionReason
import com.kipu.app.feature.movements.domain.model.MovementType
import java.time.LocalDate
import kotlin.math.roundToLong
import kotlinx.serialization.Serializable

@Serializable
internal data class ActionAiAccount(val nombre: String, val tipo: String)

internal fun DraftAccount.toActionAiAccount(): ActionAiAccount {
    val type = if (isCredit) "tarjeta_credito" else when (accountType) {
        AccountType.CASH -> "efectivo"
        AccountType.BANK, AccountType.SAVINGS -> "banco"
        AccountType.DIGITAL_WALLET -> "billetera"
        AccountType.CREDIT_LIABILITY -> "tarjeta_credito"
        AccountType.TRANSPORT_CARD, null -> "otro"
    }
    return ActionAiAccount(name.trim(), type)
}

@Serializable
internal data class ActionAiResponse(
    val accion: String? = null,
    val motivo: String? = null,
    val movimientos: List<MovementAiSuggestion>? = null,
    val transferencia: ActionAiTransfer? = null,
    val meta: ActionAiGoal? = null,
    val presupuesto: ActionAiBudget? = null,
    val deuda: ActionAiDebt? = null,
    val suscripcion: ActionAiSubscription? = null,
    val compra_en_cuotas: ActionAiCreditInstallmentPurchase? = null,
    val quota: MovementAiQuota? = null,
    val code: String? = null,
)

@Serializable
internal data class ActionAiTransfer(
    val monto: Double? = null, val cuenta_origen: String? = null, val cuenta_destino: String? = null,
    val fecha: String? = null, val nota: String? = null, val confianza: Double? = null,
)

@Serializable
internal data class ActionAiGoal(
    val nombre: String? = null, val monto_objetivo: Double? = null, val fecha_limite: String? = null,
    val idea: String? = null, val cuenta: String? = null, val confianza: Double? = null,
)

@Serializable
internal data class ActionAiBudget(
    val nombre: String? = null, val categorias: List<String>? = null, val limite: Double? = null,
    val periodo: String? = null, val fecha_inicio: String? = null, val confianza: Double? = null,
)

@Serializable
internal data class ActionAiDebt(
    val direccion: String? = null, val contraparte: String? = null, val monto: Double? = null,
    val fecha_vencimiento: String? = null, val cuenta: String? = null, val cuotas: ActionAiInstallments? = null,
    val confianza: Double? = null,
)

@Serializable
internal data class ActionAiInstallments(
    val numero: Int? = null, val monto_cuota: Double? = null, val interes_anual: Double? = null,
    val frecuencia: String? = null, val cuotas_pagadas: Int? = null,
)

@Serializable
internal data class ActionAiSubscription(
    val comercio: String? = null,
    val comercio_dicho: String? = null,
    val comercio_sugerido: String? = null,
    val dominio_sugerido: String? = null,
    val monto: Double? = null,
    val aproximado: Boolean = false,
    val cuenta: String? = null,
    val categoria: String? = null,
    val frecuencia: String? = null,
    val intervalo: Int? = null,
    val dia_mes: Int? = null,
    val proxima_fecha: String? = null,
    val ingreso: Boolean = false,
    val confianza: Double? = null,
)

@Serializable
internal data class ActionAiCreditInstallmentPurchase(
    val monto: Double? = null,
    val cuotas: Int? = null,
    val sin_intereses: Boolean = false,
    val tea: Double? = null,
    val cuenta: String? = null,
    val categoria: String? = null,
    val comercio: String? = null,
    val comercio_dicho: String? = null,
    val comercio_sugerido: String? = null,
    val dominio_sugerido: String? = null,
    val producto: String? = null,
    val fecha: String? = null,
    val nota: String? = null,
    val confianza: Double? = null,
)

internal fun ActionAiResponse.toProposal(
    local: ActionProposal,
    context: MovementDraftContext,
    accounts: List<DraftAccount>,
    currency: Currency,
    phrase: String,
): ActionProposal? {
    val ambiguous = local is ActionProposal.Unsupported || local is ActionProposal.Movements
    fun accountId(name: String?, creditOnly: Boolean = false) =
        accounts.singleOrNull {
            it.name.trim() == name && (!creditOnly || it.isCredit || it.accountType == AccountType.CREDIT_LIABILITY)
        }?.id
    return when (accion) {
        "ninguna" -> when (motivo) {
            "mixta" -> ActionProposal.Unsupported(UnsupportedActionReason.MIXED)
            "otra_moneda" -> ActionProposal.Unsupported(UnsupportedActionReason.OTHER_CURRENCY)
            "sin_accion" -> local.takeIf { it is ActionProposal.Transfer || it is ActionProposal.Debt || it is ActionProposal.Subscription }
                ?: ActionProposal.Unsupported(UnsupportedActionReason.NO_ACTION).takeUnless { ambiguous }
            else -> null
        }
        "transferencia" -> transferencia?.let {
            val fromMovement = local !is ActionProposal.Transfer
            val draft = local as? ActionProposal.Transfer ?: ActionProposal.Transfer(currency).takeIf { ambiguous } ?: return@let null
            val parts = LocalActionExtractor.transferParts(phrase)
            val origin = draft.originId ?: accounts.singleOrNull { account ->
                !account.isCredit && account.accountType != AccountType.CREDIT_LIABILITY &&
                    account.name.trim() == it.cuenta_origen
            }?.id?.takeIf { fromMovement || parts.origin.isNotBlank() }
            val destination = draft.destinationId ?: accountId(it.cuenta_destino, creditOnly = parts.cardPayment)
                ?.takeIf {
                    fromMovement || (parts.destination.isNotBlank() && (!parts.cardPayment || DraftAccountMatcher.find(
                        parts.destination, context.accounts.filter { it.isCredit }, MovementType.EXPENSE, null,
                    ).options.size <= 1))
                }
            val destinationId = destination.takeUnless { id -> id == origin }
            draft.copy(
                amountMinor = draft.amountMinor ?: it.monto.toMinor(), originId = origin,
                destinationId = destinationId,
                destinationIsCard = context.accounts.any { account -> account.id == destinationId && account.isCredit },
                date = draft.date ?: it.fecha.toDate(), note = draft.note ?: it.nota,
                confidence = it.confianza,
            )
        }
        "meta" -> meta?.let {
            val draft = local as? ActionProposal.Goal ?: ActionProposal.Goal(currency).takeIf { ambiguous } ?: return@let null
            draft.copy(
                amountMinor = draft.amountMinor ?: it.monto_objetivo.toMinor(), name = draft.name ?: it.nombre,
                deadline = draft.deadline ?: it.fecha_limite.toDate()?.takeIf { day -> day.isAfter(context.today) },
                ideaKey = draft.ideaKey ?: GoalIdea.fromKey(it.idea)?.key, accountId = draft.accountId ?: accountId(it.cuenta),
                confidence = it.confianza,
            )
        }
        "presupuesto" -> presupuesto?.let {
            val draft = local as? ActionProposal.Budget ?: ActionProposal.Budget(currency).takeIf { ambiguous } ?: return@let null
            val categories = it.categorias.orEmpty().mapNotNull { name ->
                context.categories.singleOrNull { category ->
                    category.name.trim() == name && (category.type == null || category.type == MovementType.EXPENSE)
                }?.id
            }
            val startDate = draft.start ?: it.fecha_inicio.toDate()
            draft.copy(
                amountMinor = draft.amountMinor ?: it.limite.toMinor(), name = draft.name ?: it.nombre,
                categoryIds = draft.categoryIds.ifEmpty { categories.distinct() }, period = draft.period ?: when (it.periodo) {
                    "diario" -> BudgetPeriodType.DAILY
                    "semanal" -> BudgetPeriodType.WEEKLY
                    "quincenal" -> BudgetPeriodType.BIWEEKLY
                    "mensual" -> BudgetPeriodType.MONTHLY
                    "personalizado" -> BudgetPeriodType.CUSTOM_RANGE
                    else -> if (startDate == null) BudgetPeriodType.MONTHLY else BudgetPeriodType.CUSTOM_RANGE
                },
                start = startDate, confidence = it.confianza,
            )
        }
        "deuda" -> deuda?.let {
            val draft = local as? ActionProposal.Debt ?: ActionProposal.Debt(currency).takeIf { ambiguous } ?: return@let null
            val amount = draft.amountMinor ?: it.monto.toMinor()
            val party = draft.counterparty ?: it.contraparte
            val partyKey = party?.let(MerchantAliasRules::normalize)
            val account = accounts.singleOrNull { candidate ->
                !candidate.isCredit && candidate.accountType != AccountType.CREDIT_LIABILITY &&
                    candidate.name.trim() == it.cuenta && MerchantAliasRules.normalize(candidate.name) != partyKey
            }
            draft.copy(
                amountMinor = amount,
                direction = draft.direction ?: when (it.direccion) {
                    "debo" -> DebtObligationType.PAYABLE
                    "me_deben" -> DebtObligationType.RECEIVABLE
                    else -> null
                },
                counterparty = party, dueDate = draft.dueDate ?: it.fecha_vencimiento.toDate(),
                accountId = draft.accountId ?: account?.id,
                installments = it.cuotas?.merge(draft.installments, amount) ?: draft.installments,
                confidence = it.confianza,
            )
        }
        "suscripcion" -> suscripcion?.let { ai ->
            val draft = local as? ActionProposal.Subscription ?: ActionProposal.Subscription(currency, income = ai.ingreso)
                .takeIf { ambiguous } ?: return@let null
            val type = if (draft.income) MovementType.INCOME else MovementType.EXPENSE
            val (merchant, phonetic) = LocalPurchaseAndSubscription.merchant(ai.comercio, context, type)
            val sameLiteral = draft.merchant?.name?.let(MerchantAliasRules::normalize) ==
                ai.comercio_dicho?.let(MerchantAliasRules::normalize)
            val resolved = if (draft.merchant == null || draft.merchant.id == null && sameLiteral) {
                merchant ?: draft.merchant
            } else draft.merchant
            val suggestion = if (resolved?.id == null && !draft.income) {
                val spoken = ai.comercio_dicho
                val canonical = ai.comercio_sugerido
                draft.merchantSuggestion ?: phonetic ?: if (spoken != null && canonical != null)
                    DraftMerchantSuggestion(spoken, canonical) else null
            } else null
            val account = accounts.singleOrNull {
                it.name.trim() == ai.cuenta && it.accepts(type) &&
                    (!draft.income || it.accountType != AccountType.CREDIT_LIABILITY)
            }
            val category = context.categories.singleOrNull {
                it.name.trim() == ai.categoria && (it.type == null || it.type == type)
            }
            val cadence = draft.cadence ?: ai.toCadence()
            draft.copy(
                amountMinor = draft.amountMinor ?: ai.monto.toMinor(), merchant = resolved, merchantSuggestion = suggestion,
                approximate = draft.approximate || ai.aproximado,
                accountId = draft.accountId ?: account?.id,
                accountIsCredit = if (draft.accountId == null) account?.isCredit == true else draft.accountIsCredit,
                categoryId = if (draft.income) null else category?.id ?: draft.categoryId ?: resolved?.categoryId,
                concept = ai.comercio_dicho ?: draft.concept,
                cadence = cadence,
                nextDueDate = draft.nextDueDate ?: cadence?.dayOfMonth?.let { LocalPurchaseAndSubscription.nextMonthlyDate(context.today, it) }
                    ?: ai.proxima_fecha.toDate()?.takeIf { it >= context.today },
                confidence = ai.confianza,
            )
        }
        "compra_en_cuotas" -> compra_en_cuotas?.let { ai ->
            val draft = local as? ActionProposal.CreditInstallmentPurchase
                ?: ActionProposal.CreditInstallmentPurchase(currency).takeIf { ambiguous } ?: return@let null
            val (merchant, phonetic) = LocalPurchaseAndSubscription.merchant(ai.comercio, context, MovementType.EXPENSE)
            val sameLiteral = draft.merchant?.name?.let(MerchantAliasRules::normalize) ==
                ai.comercio_dicho?.let(MerchantAliasRules::normalize)
            val resolved = if (draft.merchant == null || draft.merchant.id == null && sameLiteral) {
                merchant ?: draft.merchant
            } else draft.merchant
            val suggestion = if (resolved?.id == null) {
                val spoken = ai.comercio_dicho
                val canonical = ai.comercio_sugerido
                draft.merchantSuggestion ?: phonetic ?: if (spoken != null && canonical != null)
                    DraftMerchantSuggestion(spoken, canonical) else null
            } else null
            val card = accountId(ai.cuenta, creditOnly = true)
            val category = context.categories.singleOrNull {
                it.name.trim() == ai.categoria && (it.type == null || it.type == MovementType.EXPENSE)
            }
            val interestFree = draft.interestFree || ai.sin_intereses || ai.tea == 0.0
            val teaText = draft.teaPercentText ?: ai.tea?.takeIf { !interestFree && it.isFinite() && it > 0.0 }
                ?.let { java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString() }
            draft.copy(
                amountMinor = draft.amountMinor ?: ai.monto.toMinor(),
                installments = draft.installments ?: ai.cuotas?.takeIf { it in 2..SetDebtSchedule.MAX_INSTALLMENTS },
                interestFree = interestFree,
                teaPercentText = teaText,
                cardId = draft.cardId ?: card,
                merchant = resolved,
                merchantSuggestion = suggestion,
                merchantSuggestedDomain = draft.merchantSuggestedDomain ?: ai.dominio_sugerido.takeIf { resolved?.id == null },
                categoryId = category?.id ?: draft.categoryId ?: resolved?.categoryId,
                date = draft.date ?: ai.fecha.toDate()?.takeIf { !it.isAfter(context.today) },
                note = LocalIntentClassifier.actionNote.find(phrase)?.groupValues?.get(1)?.trim()?.take(300)
                    ?: ai.nota ?: draft.note ?: ai.producto?.replaceFirstChar(Char::uppercaseChar),
                confidence = ai.confianza,
            )
        }
        else -> null
    }
}

private fun ActionAiSubscription.toCadence(): SubscriptionCadence? {
    val frequency = when (frecuencia) {
        "semanal" -> SubscriptionFrequency.WEEKLY
        "mensual" -> SubscriptionFrequency.MONTHLY
        "anual" -> SubscriptionFrequency.ANNUALLY
        "dias" -> SubscriptionFrequency.DAYS
        "semanas" -> SubscriptionFrequency.WEEKS
        "meses" -> SubscriptionFrequency.MONTHS
        else -> return null
    }
    val count = intervalo?.takeIf { it in 1..365 } ?: 1.takeUnless { frequency.formValue == "CUSTOM" } ?: return null
    return SubscriptionCadence(frequency, count, dia_mes?.takeIf { it in 1..31 && frequency == SubscriptionFrequency.MONTHLY })
}

private fun ActionAiInstallments.merge(local: ActionProposal.Installments?, principal: Long?): ActionProposal.Installments {
    val count = local?.count ?: numero?.takeIf { it in 1..SetDebtSchedule.MAX_INSTALLMENTS }
    val payment = monto_cuota.toMinor()?.takeUnless { principal != null && count != null && it * count < principal }
    return ActionProposal.Installments(
        count = count,
        paymentMinor = local?.paymentMinor ?: payment,
        annualInterestPercent = local?.annualInterestPercent ?: interes_anual,
        frequency = local?.frequency ?: when (frecuencia) {
            "mensual" -> LoanFrequency.MONTHLY
            "quincenal" -> LoanFrequency.EVERY_TWO_WEEKS
            "semanal" -> LoanFrequency.WEEKLY
            else -> null
        },
        previouslyPaid = (local?.previouslyPaid ?: cuotas_pagadas)?.takeIf {
            it in 0 until (count ?: SetDebtSchedule.MAX_INSTALLMENTS)
        },
    )
}

private fun Double?.toMinor(): Long? = this?.takeIf { it.isFinite() && it > 0 && it <= MAX_ACTION_AMOUNT_MINOR / 100.0 }
    ?.let { (it * 100).roundToLong() }?.takeIf { it > 0 }

private fun String?.toDate(): LocalDate? = this?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
