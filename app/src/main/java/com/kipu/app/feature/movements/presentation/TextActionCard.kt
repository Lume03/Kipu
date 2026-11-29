package com.kipu.app.feature.movements.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.feature.budgets.domain.BudgetPeriodType
import com.kipu.app.feature.categories.presentation.components.MerchantAvatar
import com.kipu.app.feature.categories.presentation.components.MerchantLogoDrawables
import com.kipu.app.feature.categories.presentation.components.getMerchantVisualProfile
import com.kipu.app.feature.debts.domain.model.DebtObligationType
import com.kipu.app.feature.movements.domain.ActionProposal
import com.kipu.app.feature.movements.domain.MovementDraftContext
import com.kipu.app.feature.movements.domain.SubscriptionCadence
import com.kipu.app.feature.movements.domain.SubscriptionFrequency
import com.kipu.app.feature.movements.domain.UnsupportedActionReason
import com.kipu.app.ui.component.KipuCard
import com.kipu.app.ui.component.KipuIconTile
import com.kipu.app.ui.component.KipuPrimaryButton
import com.kipu.app.ui.component.MoneyText
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun TextActionCard(
    proposal: ActionProposal,
    context: MovementDraftContext,
    onReview: (() -> Unit)? = null,
    onMerchantChoice: (Boolean) -> Unit = {},
) {
    val colors = rememberCalmEmeraldColors()
    if (proposal is ActionProposal.Unsupported) {
        val message = when (proposal.reason) {
            UnsupportedActionReason.MIXED -> R.string.text_action_mixed
            UnsupportedActionReason.NO_ACTION -> R.string.text_action_unknown
            UnsupportedActionReason.OTHER_CURRENCY -> R.string.text_action_other_currency
            UnsupportedActionReason.FUTURE_DATE -> R.string.text_action_future_date
        }
        KipuCard(Modifier.fillMaxWidth(), borderColor = colors.borderSubtle) {
            Text(stringResource(message), modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
        }
        return
    }
    if (proposal !is ActionProposal.Draft) return

    val (title, icon) = when (proposal) {
        is ActionProposal.Transfer -> R.string.text_action_transfer to Icons.Rounded.SwapHoriz
        is ActionProposal.Goal -> R.string.text_action_goal to Icons.Rounded.Savings
        is ActionProposal.Budget -> R.string.text_action_budget to Icons.Rounded.AccountBalanceWallet
        is ActionProposal.Debt -> R.string.text_action_debt to Icons.AutoMirrored.Rounded.ReceiptLong
        is ActionProposal.Subscription -> when {
            proposal.income -> R.string.text_action_recurring_income
            proposal.paidOn != null -> R.string.text_action_recurring_expense
            else -> R.string.text_action_subscription
        } to Icons.Rounded.Autorenew
        is ActionProposal.CreditInstallmentPurchase -> R.string.text_action_credit_installments to Icons.Rounded.CreditCard
    }
    fun account(id: String?) = context.accounts.firstOrNull { it.id == id }?.name
    fun category(id: String?) = context.categories.firstOrNull { it.id == id }?.name
    val summary = when (proposal) {
        is ActionProposal.Transfer -> listOfNotNull(
            stringResource(R.string.text_action_origin, account(proposal.originId) ?: stringResource(R.string.text_action_choose_account)),
            stringResource(R.string.text_action_destination, account(proposal.destinationId) ?: stringResource(R.string.text_action_choose_account)),
            proposal.date?.let { stringResource(R.string.text_action_date, it.display()) },
            proposal.note,
        )
        is ActionProposal.Goal -> listOfNotNull(
            proposal.name,
            proposal.deadline?.let { stringResource(R.string.text_action_goal_deadline, it.display()) },
            account(proposal.accountId)?.let { stringResource(R.string.text_action_account, it) },
        )
        is ActionProposal.Budget -> listOfNotNull(
            proposal.name?.takeUnless { name ->
                context.categories.filter { it.id in proposal.categoryIds }.joinToString { it.name } == name
            },
            when (proposal.period) {
                BudgetPeriodType.DAILY -> stringResource(R.string.text_action_daily)
                BudgetPeriodType.WEEKLY -> stringResource(R.string.text_action_weekly)
                BudgetPeriodType.BIWEEKLY -> stringResource(R.string.text_action_biweekly)
                BudgetPeriodType.MONTHLY -> stringResource(R.string.text_action_monthly)
                BudgetPeriodType.CUSTOM_RANGE -> stringResource(R.string.text_action_custom_period)
                else -> null
            },
            context.categories.filter { it.id in proposal.categoryIds }.joinToString { it.name }.takeIf { it.isNotBlank() }
                ?.let { stringResource(R.string.text_action_categories, it) },
            proposal.start?.takeIf { proposal.period == null || proposal.period == BudgetPeriodType.CUSTOM_RANGE }
                ?.let { stringResource(R.string.text_action_start, it.display()) },
        )
        is ActionProposal.Debt -> listOfNotNull(
            when (proposal.direction) {
                DebtObligationType.PAYABLE -> stringResource(R.string.text_action_payable)
                DebtObligationType.RECEIVABLE -> stringResource(R.string.text_action_receivable)
                null -> null
            },
            proposal.counterparty?.let { stringResource(R.string.text_action_counterparty, it) },
            proposal.dueDate?.let { stringResource(R.string.text_action_deadline, it.display()) },
            account(proposal.accountId)?.let { stringResource(R.string.text_action_account, it) },
            proposal.installments?.count?.let { stringResource(R.string.text_action_installments, it) },
        )
        is ActionProposal.Subscription -> listOfNotNull(
            proposal.merchant?.name,
            proposal.cadence?.display() ?: "Frecuencia por elegir",
            proposal.paidOn?.let { "Fecha del gasto: ${it.display()}" },
            proposal.nextDueDate?.takeIf { proposal.paidOn == null }?.let {
                if (proposal.income) "Próximo ingreso: ${it.display()}" else "Próximo cobro: ${it.display()}"
            },
            stringResource(R.string.text_action_account, account(proposal.accountId) ?: stringResource(R.string.text_action_choose_account)),
            category(proposal.categoryId),
            "El formulario permite repetir el gasto si lo pagaste desde una cuenta."
                .takeIf { proposal.paidOn != null && proposal.accountIsCredit },
        )
        is ActionProposal.CreditInstallmentPurchase -> listOfNotNull(
            proposal.merchant?.name,
            proposal.installments?.let { stringResource(R.string.text_action_installments, it) },
            when {
                proposal.interestFree -> "Sin intereses"
                proposal.teaPercentText != null -> "TEA: ${proposal.teaPercentText}%"
                else -> "Confirma las condiciones de las cuotas en el formulario."
            },
            account(proposal.cardId)?.let { "Tarjeta de crédito: $it" } ?: "Tarjeta de crédito por elegir",
            proposal.nonCreditAccount?.let { "«$it» no es una tarjeta de crédito." },
            category(proposal.categoryId),
            proposal.date?.let { stringResource(R.string.text_action_date, it.display()) },
            proposal.note?.takeUnless { it == proposal.merchant?.name },
        )
    }
    KipuCard(Modifier.fillMaxWidth(), borderColor = colors.borderSubtle) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val merchant = context.merchantCatalog.firstOrNull { it.id.value == proposal.merchant?.id }
                if (merchant == null) KipuIconTile(icon, colors.incomeBg, colors.primaryDeep, size = 36.dp)
                else MerchantAvatar(
                    drawableId = MerchantLogoDrawables.resolve(merchant.logoKey),
                    profile = getMerchantVisualProfile(merchant.name, merchant.brandColor),
                    size = 36.dp, remoteLogoUrl = merchant.logoUrl, remoteDarkLogoUrl = merchant.logoDarkUrl,
                )
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            }
            proposal.amountMinor?.let {
                val amountLabel = when (proposal) {
                    is ActionProposal.Goal -> R.string.text_action_goal_target
                    is ActionProposal.Budget -> R.string.text_action_budget_limit
                    is ActionProposal.Transfer, is ActionProposal.Debt -> R.string.text_action_amount
                    is ActionProposal.Subscription -> if (proposal.approximate) R.string.text_action_amount_approximate
                        else R.string.text_action_amount
                    is ActionProposal.CreditInstallmentPurchase -> R.string.text_action_amount_total
                }
                Text(stringResource(amountLabel), color = colors.secondaryMuted, style = MaterialTheme.typography.labelMedium)
                MoneyText(it, currency = proposal.currency)
            }
            summary.forEach { Text(it, color = colors.secondaryMuted, style = MaterialTheme.typography.bodyMedium) }
            if (proposal.merchantSuggestion?.verified == false) {
                Text(stringResource(R.string.text_movement_searching_logo), style = MaterialTheme.typography.bodyMedium)
            }
            proposal.merchantSuggestion?.takeIf { it.verified }?.let {
                Text("Dijiste «${it.spoken}». ¿Es ${it.name}?", style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { onMerchantChoice(true) }, enabled = onReview != null) { Text(it.name) }
                    TextButton(onClick = { onMerchantChoice(false) }, enabled = onReview != null) { Text("Mantener «${it.spoken}»") }
                }
            }
            val payment = (proposal as? ActionProposal.Debt)?.installments?.paymentMinor
            if (payment != null) {
                Text(stringResource(R.string.text_action_installment_payment), style = MaterialTheme.typography.bodyMedium)
                MoneyText(payment, currency = proposal.currency)
            }
            if (proposal.amountMinor == null && summary.isEmpty()) {
                Text(stringResource(R.string.text_action_missing_details), style = MaterialTheme.typography.bodyMedium)
            }
            KipuPrimaryButton(stringResource(R.string.text_action_review_create),
                onClick = { onReview?.invoke() }, enabled = onReview != null && proposal.merchantSuggestion == null)
        }
    }
}

private fun SubscriptionCadence.display(): String = when (frequency) {
    SubscriptionFrequency.WEEKLY -> "Semanal"
    SubscriptionFrequency.MONTHLY -> dayOfMonth?.let { "Mensual, el día $it" } ?: "Mensual"
    SubscriptionFrequency.ANNUALLY -> "Anual"
    SubscriptionFrequency.DAYS -> if (interval == 1) "Cada día" else "Cada $interval días"
    SubscriptionFrequency.WEEKS -> if (interval == 1) "Cada semana" else "Cada $interval semanas"
    SubscriptionFrequency.MONTHS -> if (interval == 1) "Cada mes" else "Cada $interval meses"
}

private val actionDateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.forLanguageTag("es-PE"))

private fun LocalDate.display(): String = format(actionDateFormat)
