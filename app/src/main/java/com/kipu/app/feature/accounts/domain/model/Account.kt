package com.kipu.app.feature.accounts.domain.model

import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import java.time.Instant

enum class AccountType {
    CASH,
    SAVINGS,
    BANK,
    DIGITAL_WALLET,
    CREDIT_LIABILITY,
    TRANSPORT_CARD,
}

enum class AccountPreset(
    val defaultName: String,
    val defaultColorToken: String,
    val defaultIconToken: String,
) {
    BCP("BCP", "preset_bcp", "account_balance"),
    BBVA("BBVA", "preset_bbva", "account_balance"),
    INTERBANK("Interbank", "preset_interbank", "account_balance"),
    SCOTIABANK("Scotiabank", "preset_scotiabank", "account_balance"),
    BANCO_NACION("Banco de la Nación", "preset_bn", "account_balance"),
    YAPE("Yape", "preset_yape", "wallet"),
    PLIN("Plin", "preset_plin", "wallet"),
    ASTROPAY("AstroPay", "preset_astropay", "wallet"),
    ASTROPAY_GLOBAL("AstroPay Global", "preset_astropay_global", "wallet"),
    LEMON("Lemon Cash", "preset_lemon", "wallet"),
    LINEA_1("Línea 1", "preset_linea1", "directions_transit"),
    METROPOLITANO("Metropolitano", "preset_metropolitano", "directions_transit"),
    LIMA_PASS("Lima Pass", "preset_lima_pass", "directions_transit"),
    TIT("Tarjeta Interoperable", "preset_tit", "directions_transit"),
    CASH("Efectivo", "preset_cash", "payments"),
    GENERIC("Otro", "preset_generic", "account_balance");

    val requiresCardLastFour: Boolean
        get() = this == ASTROPAY || this == ASTROPAY_GLOBAL || this == LEMON

    companion object {
        fun fromId(id: String?): AccountPreset? = entries.firstOrNull { it.name.equals(id, ignoreCase = true) }

        fun selectableFor(accountType: AccountType): List<AccountPreset> = when (accountType) {
            AccountType.CASH -> emptyList()
            AccountType.SAVINGS,
            AccountType.BANK -> listOf(BCP, BBVA, INTERBANK, SCOTIABANK, BANCO_NACION, GENERIC)
            AccountType.DIGITAL_WALLET -> listOf(YAPE, PLIN, ASTROPAY, ASTROPAY_GLOBAL, LEMON)
            AccountType.TRANSPORT_CARD -> listOf(LINEA_1, METROPOLITANO, LIMA_PASS, TIT)
            AccountType.CREDIT_LIABILITY -> emptyList()
        }

        fun isCompatibleWith(accountType: AccountType, preset: AccountPreset?): Boolean = when (accountType) {
            AccountType.CASH -> preset == CASH
            AccountType.SAVINGS,
            AccountType.BANK,
            AccountType.DIGITAL_WALLET,
            AccountType.TRANSPORT_CARD -> preset in selectableFor(accountType)
            AccountType.CREDIT_LIABILITY -> preset == null
        }

        fun normalizedFor(accountType: AccountType, preset: AccountPreset?): AccountPreset? = when (accountType) {
            AccountType.CASH -> CASH
            AccountType.SAVINGS,
            AccountType.BANK -> preset.takeIf { isCompatibleWith(accountType, it) } ?: GENERIC
            AccountType.DIGITAL_WALLET,
            AccountType.TRANSPORT_CARD -> preset
            AccountType.CREDIT_LIABILITY -> null
        }
    }
}

data class Account(
    val id: AccountId,
    val userId: UserId,
    val alias: String,
    val type: AccountType,
    val currency: Currency,
    val preset: AccountPreset? = null,
    val colorToken: String? = null,
    val iconToken: String? = null,
    val initialBalance: Money,
    val openedAt: Instant,
    val isArchived: Boolean = false,
    val remoteRevision: Long = 0L,
    val createdAt: Instant = Instant.now(),
    val updatedAt: Instant = Instant.now(),
    val isPlanLocked: Boolean = false,
    /** Bank account whose funds are represented by this wallet, when affiliated. */
    val linkedAccountId: AccountId? = null,
    val cardLastFour: String? = null,
) {
    init {
        require(alias.isNotBlank() && alias.trim().length in 1..80) {
            "Account alias must be between 1 and 80 characters"
        }
        require(initialBalance.currency == currency) {
            "Initial balance currency (${initialBalance.currency}) must match account currency ($currency)"
        }
        require(initialBalance.minorUnits >= 0) {
            "Initial balance cannot be negative"
        }
        requireValidAccountMetadata(type, preset, currency, linkedAccountId != null, cardLastFour)
    }

    val isComputableForQuota: Boolean
        get() = type != AccountType.CASH && type != AccountType.CREDIT_LIABILITY &&
            type != AccountType.TRANSPORT_CARD && linkedAccountId == null
}

internal fun requireValidAccountMetadata(
    type: AccountType,
    preset: AccountPreset?,
    currency: Currency,
    isAffiliated: Boolean,
    cardLastFour: String?,
) {
    val requiresCardLastFour = preset?.requiresCardLastFour == true
    if (type == AccountType.TRANSPORT_CARD || requiresCardLastFour ||
        preset in AccountPreset.selectableFor(AccountType.TRANSPORT_CARD)
    ) {
        require(AccountPreset.isCompatibleWith(type, preset)) { "Account type does not support this preset" }
    }
    require(!isAffiliated || (type == AccountType.DIGITAL_WALLET &&
        (preset == AccountPreset.YAPE || preset == AccountPreset.PLIN))
    ) { "Only Yape and Plin can be affiliated with a bank account" }
    require(currency == Currency.PEN || (type != AccountType.TRANSPORT_CARD && preset != AccountPreset.LEMON)) {
        "Transport cards and Lemon Cash require PEN"
    }
    if (requiresCardLastFour) {
        require(cardLastFour != null && Card.isValidLastFourDigits(cardLastFour)) {
            "Enter exactly 4 card digits"
        }
    } else {
        require(cardLastFour == null) { "This account cannot store card digits" }
    }
}
