package com.kipu.app.feature.movements.data.sync

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonNames

/**
 * The feed carries two ACCOUNT shapes: the command snapshot (`alias`, `type`, `currency`) and
 * the table-row snapshot (`name`, `account_type`, `currency_code`). Both describe the same account.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
internal data class SyncAccountPayload(
    val id: String,
    @SerialName("creation_operation_id") val creationOperationId: String? = null,
    @JsonNames("name") val alias: String,
    @JsonNames("account_type") val type: String,
    @JsonNames("currency_code") val currency: String,
    @SerialName("preset_id") val presetId: String? = null,
    @SerialName("initial_balance_minor_units") val initialBalanceMinorUnits: Long,
    @SerialName("opened_at") val openedAt: String,
    @SerialName("is_archived") val isArchived: Boolean = false,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("linked_account_id") val linkedAccountId: String? = null,
    @SerialName("card_last_four") val cardLastFour: String? = null,
    val color: String? = null,
    val icon: String? = null,
    @SerialName("effective_opening_balance_minor_units") val effectiveOpeningBalanceMinorUnits: Long? = null,
    @SerialName("opening_movements") val openingMovements: List<SyncOpeningMovement>? = null,
)

@Serializable
internal data class SyncCardPayload(
    val id: String,
    @SerialName("creation_operation_id") val creationOperationId: String? = null,
    @SerialName("account_id") val accountId: String? = null,
    val alias: String? = null,
    val type: String,
    val currency: String,
    val network: String,
    val issuer: String,
    @SerialName("last_four_digits") val lastFourDigits: String,
    @SerialName("credit_limit_minor_units") val creditLimitMinorUnits: Long? = null,
    @SerialName("billing_day") val billingDay: Int? = null,
    @SerialName("due_day") val dueDay: Int? = null,
    @SerialName("preset_id") val presetId: String? = null,
    @SerialName("style_preset_id") val stylePresetId: String? = null,
    val color: String? = null,
    val icon: String? = null,
    @SerialName("is_archived") val isArchived: Boolean = false,
    @SerialName("deleted_at") val deletedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("personal_tea_bps") val personalTeaBps: Int? = null,
    @SerialName("closing_day_inclusive") val closingDayInclusive: Boolean? = null,
    @SerialName("cycle_date_basis") val cycleDateBasis: String? = null,
)

@Serializable
internal data class SyncTransactionPayload(
    val id: String,
    val type: String,
    @SerialName("amount_minor") val amountMinor: Long,
    @SerialName("currency_code") val currencyCode: String,
    @SerialName("source_account_id") val sourceAccountId: String? = null,
    @SerialName("destination_account_id") val destinationAccountId: String? = null,
    @SerialName("category_id") val categoryId: String? = null,
    @SerialName("merchant_id") val merchantId: String? = null,
    @SerialName("merchant_provisional_text") val merchantProvisionalText: String? = null,
    @SerialName("card_id") val cardId: String? = null,
    @SerialName("operation_kind") val operationKind: String? = null,
    @SerialName("installment_count") val installmentCount: Int? = null,
    @SerialName("occurred_at") val occurredAt: String,
    val note: String? = null,
    @SerialName("payment_channel") val paymentChannel: String? = null,
    val status: String,
    @SerialName("ledger_entries") val ledgerEntries: List<SyncLedgerEntryPayload> = emptyList(),
    val installments: List<SyncInstallmentPayload> = emptyList(),
    val allocations: List<SyncAllocationPayload> = emptyList(),
    @SerialName("refund_purchase_id") val refundPurchaseId: String? = null,
    @SerialName("statement_historical") val statementHistorical: Boolean = false,
)

internal typealias SyncInstallmentPayload = com.kipu.app.feature.accounts.data.remote.CreditInstallmentResponseDto

@Serializable
internal data class SyncAllocationPayload(
    @SerialName("installment_id") val installmentId: String,
    @SerialName("amount_minor") val amountMinor: Long,
)

@Serializable
internal data class SyncLedgerEntryPayload(
    val id: String? = null,
    @SerialName("account_id") val accountId: String,
    val role: String,
    @SerialName("signed_amount_minor") val signedAmountMinor: Long,
    @SerialName("currency_code") val currencyCode: String,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
internal data class SyncOpeningMovement(
    val id: String,
    @SerialName("operation_id") val operationId: String,
    @SerialName("operation_sequence") val operationSequence: Int,
    val kind: String,
    @SerialName("amount_minor_units") val amountMinorUnits: Long,
    val currency: String,
    @SerialName("account_id") val accountId: String,
    @SerialName("opening_account_id") val openingAccountId: String? = null,
    @SerialName("effective_at") val effectiveAt: String,
    val status: String,
    @SerialName("reverses_movement_id") val reversesMovementId: String? = null,
    @SerialName("adjusts_movement_id") val adjustsMovementId: String? = null,
    @SerialName("created_at") val createdAt: String,
)
