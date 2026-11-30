package com.kipu.app.feature.assistant.presentation

import androidx.compose.runtime.Composable
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.formatMoneyTextDisplay

private const val number = """[+\-−]?\s*\d+(?:(?:[.,]|[\u00A0\u202F ](?=\d{3}(?:\D|$)))\d+)*"""
private const val currency = """(?:S/\.?|(?:US)?\$|USD|PEN|sol(?:es)?|d[oó]lar(?:es)?)"""
private val amountPattern = Regex(
    """(?<![\p{L}\d])(?:[+\-−]?\s*($currency)\s*$number(?!\d)|$number\s*($currency)(?![\p{L}\d]))""",
    RegexOption.IGNORE_CASE,
)

internal fun maskAssistantAmounts(text: String, masked: Boolean): String {
    if (!masked) return text
    return amountPattern.replace(text) { match ->
        val marker = match.groupValues[1].ifEmpty { match.groupValues[2] }
        val symbol = if (marker.startsWith("S", true) || marker.equals("PEN", true)) "S/" else "$"
        val leadingWhitespace = match.value.takeWhile(Char::isWhitespace)
        leadingWhitespace + formatMoneyTextDisplay("", symbol, isMasked = true)
    }
}

@Composable
internal fun assistantDisplayText(text: String): String = maskAssistantAmounts(text, LocalBalanceMasked.current)
