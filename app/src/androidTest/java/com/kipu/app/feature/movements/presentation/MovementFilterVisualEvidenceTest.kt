package com.kipu.app.feature.movements.presentation

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.kipu.app.feature.movements.domain.model.*
import com.kipu.app.core.finance.domain.model.AccountId
import com.kipu.app.core.finance.domain.model.CardId
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.finance.domain.model.Money
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.feature.accounts.domain.model.Account
import com.kipu.app.feature.accounts.domain.model.AccountPreset
import com.kipu.app.feature.accounts.domain.model.AccountType
import com.kipu.app.feature.accounts.domain.model.CardNetwork
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantId
import java.time.Instant
import com.kipu.app.ui.theme.KipuTheme
import java.io.File
import org.junit.Rule
import org.junit.Test

/** Synthetic presentation fixtures only; this does not verify Premium entitlement. */
class MovementFilterVisualEvidenceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun captureFiltersWithSyntheticReferences() {
        val arguments = InstrumentationRegistry.getArguments()
        val prefix = arguments.getString("evidencePrefix") ?: "after"
        val dark = arguments.getString("evidenceDark") == "true"
        val rows = (0..999).map { index ->
            TransactionItem(Transaction(id = "fixture-$index", userId = "fixture-owner",
                type = MovementType.EXPENSE, amountMinor = 100, currency = "PEN",
                sourceAccountId = "account-$index", categoryId = "fixture-category", occurredAt = 1_758_000_000_000,
                status = TransactionStatus.ACTIVE), sourceAccountAlias = "Cuenta %04d".format(index))
        }
        compose.setContent { KipuTheme(darkTheme = dark) {
            MovementFiltersSheet(MovementHistoryUiState(ownerId = "fixture-owner",
                accessStatus = MovementHistoryAccessDecision.Allowed, allTransactions = rows,
                appliedFilters = AdvancedFiltersState(accountIds = setOf("account-0", "account-999"),
                    minAmountMinor = 10000, maxAmountMinor = 5000, currency = "PEN")),
                onDismiss = {}, onApply = { it.validate() })
        } }
        compose.onNodeWithTag("btn_apply_filters").performClick()
        compose.onNodeWithTag("input_filter_max_amount").performScrollTo()
        save("$prefix-amount-${if (dark) "dark" else "light"}.png", hasTestTag("panel_advanced_filters"))
        compose.onNodeWithTag("btn_reference_Cuentas").performScrollTo().performClick()
        save("$prefix-selector-${if (dark) "dark" else "light"}.png", hasTestTag("account_selector_sheet"))
        compose.onNodeWithText("Listo").performClick()
        compose.onNodeWithTag("btn_toggle_filter_period").performScrollTo().performClick()
        compose.onNodeWithTag("btn_filter_dates").performScrollTo().performClick()
        compose.onNodeWithTag("filter_date_from").performScrollTo().performClick()
        save("$prefix-calendar-${if (dark) "dark" else "light"}.png", (androidx.compose.ui.test.isDialog() and androidx.compose.ui.test.hasAnyDescendant(hasTestTag("filter_date_from-confirm"))))
        compose.onNodeWithText("Cancelar").performClick()
    }

    @Test fun captureDisclosuresAndVerifyAffiliatedWalletAndCardSelection() {
        val dark = InstrumentationRegistry.getArguments().getString("evidenceDark") == "true"
        val prefix = InstrumentationRegistry.getArguments().getString("evidencePrefix") ?: "filters"
        val user = UserId("11111111-1111-4111-8111-111111111111")
        val account = Account(AccountId("22222222-2222-4222-8222-222222222222"), user, "BCP QA",
            AccountType.BANK, Currency.PEN, preset = AccountPreset.BCP,
            initialBalance = Money(0, Currency.PEN), openedAt = Instant.EPOCH)
        val wallet = account.copy(id = AccountId("33333333-3333-4333-8333-333333333333"),
            alias = "Billetera Yape", type = AccountType.DIGITAL_WALLET, preset = AccountPreset.YAPE,
            linkedAccountId = account.id)
        val cash = account.copy(id = AccountId("44444444-4444-4444-8444-444444444444"),
            alias = "Efectivo", type = AccountType.CASH, preset = AccountPreset.CASH)
        val card = CreditCard(CardId("55555555-5555-4555-8555-555555555555"), user,
            alias = "Visa QA", issuer = "Interbank", network = CardNetwork.VISA, lastFourDigits = "0001",
            currency = Currency.PEN, creditLimitMinorUnits = 10_000, billingDay = 20, dueDay = 5)
        val filters = MovementFiltersCatalog(
            accounts = listOf(account, wallet, cash), cards = listOf(card),
            categories = listOf(CategoryOption("food", "Alimentación", "restaurant")),
            merchants = listOf(MerchantCatalogEntry(
                MerchantId("66666666-6666-4666-8666-666666666666"), "Bembos", "bembos",
            )),
        )
        val rows = (1..3).map { index ->
            TransactionItem(Transaction(id = "tx-$index", userId = user.value,
                type = MovementType.EXPENSE, amountMinor = 550, currency = "PEN",
                sourceAccountId = account.id.value.takeIf { index != 2 }, cardId = card.id.value.takeIf { index == 2 },
                categoryId = "food", paymentChannel = "YAPE".takeIf { index == 1 },
                operationKind = "CARD_PURCHASE".takeIf { index == 2 }, installmentCount = 1.takeIf { index == 2 },
                occurredAt = System.currentTimeMillis(),
                status = TransactionStatus.ACTIVE))
        }
        compose.setContent {
            KipuTheme(darkTheme = dark) {
                MovementFiltersSheet(
                    MovementHistoryUiState(ownerId = user.value, allTransactions = rows,
                        appliedFilters = AdvancedFiltersState(paymentChannels = setOf(WalletPaymentChannel.YAPE))),
                    onDismiss = {}, onApply = { it.validate() }, catalog = filters,
                )
            }
        }

        compose.onNodeWithText("Ver 1 movimiento").assertIsDisplayed()
        save("$prefix-01-colapsada.png", hasTestTag("panel_advanced_filters"))
        compose.onNodeWithTag("btn_reference_Cuentas").performScrollTo().performClick()
        compose.onNodeWithTag("btn_confirm_selection").assertIsDisplayed()
        saveWindow("$prefix-02-cuenta-o-tarjeta.png")
        compose.onNodeWithTag("chip_filter_cards").performClick()
        compose.onNodeWithTag("card_item_${card.id.value}").performClick()
        compose.onNodeWithTag("btn_confirm_selection").performClick()
        compose.onNodeWithText("Ver 2 movimientos").assertIsDisplayed()

        listOf("amount", "state", "source", "sync").forEachIndexed { index, field ->
            val row = compose.onNodeWithTag("btn_filter_$field")
            row.performScrollTo().performClick()
            if (field == "amount") compose.onNodeWithTag("input_filter_max_amount").performScrollTo()
            else compose.onNode(hasTestTag(when (field) {
                "state" -> "chip_filter_legacy_failed"
                "source" -> "chip_filter_source_ocr"
                else -> "chip_filter_sync_failed_permanent"
            })).performScrollTo()
            saveWindow("$prefix-0${index + 3}-$field.png")
            row.performScrollTo().performClick()
        }

        compose.onNodeWithTag("btn_toggle_filter_period").performScrollTo().performClick()
        compose.onNodeWithTag("filter_period_last_7").performScrollTo().performClick()
        compose.onNodeWithText("Ver 2 movimientos").assertIsDisplayed()
        saveWindow("$prefix-07-atajos.png")
        compose.onNodeWithTag("btn_filter_dates").performScrollTo().performClick()
        compose.onNodeWithTag("filter_date_to").performScrollTo()
        saveWindow("$prefix-08-personalizado.png")
        compose.onNodeWithTag("filter_date_from").performScrollTo().performClick()
        save("$prefix-09-calendario.png", (androidx.compose.ui.test.isDialog() and androidx.compose.ui.test.hasAnyDescendant(hasTestTag("filter_date_from-confirm"))))
        compose.onNodeWithTag("filter_date_from-cancel").performClick()
        compose.onNodeWithTag("btn_toggle_filter_period").performScrollTo().performClick()

        compose.onNodeWithTag("btn_reference_Categorías").performScrollTo().performClick()
        saveWindow("$prefix-10-categoria.png")
        compose.onNodeWithTag("category_picker_close_button").performClick()
        compose.onNodeWithTag("btn_reference_Comercios").performScrollTo().performClick()
        compose.onNodeWithText("Bembos").assertIsDisplayed()
        saveWindow("$prefix-11-comercio.png")
    }

    private fun saveWindow(name: String) {
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val folder = InstrumentationRegistry.getArguments().getString("evidenceDirectory") ?: "issue-19"
        val directory = File(instrumentation.targetContext.getExternalFilesDir(null), folder).apply { mkdirs() }
        val bitmap = checkNotNull(instrumentation.uiAutomation.takeScreenshot())
        File(directory, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun save(name: String, matcher: SemanticsMatcher) {
        compose.waitForIdle()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = InstrumentationRegistry.getArguments().getString("evidenceDirectory") ?: "issue-19"
        val directory = File(context.getExternalFilesDir(null), folder).apply { mkdirs() }
        val bitmap = compose.onNode(matcher).captureToImage().asAndroidBitmap()
        File(directory, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
