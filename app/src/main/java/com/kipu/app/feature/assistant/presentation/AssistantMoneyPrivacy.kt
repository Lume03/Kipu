package com.kipu.app.feature.assistant.presentation

import androidx.compose.runtime.Composable
import com.kipu.app.ui.component.LocalBalanceMasked
import com.kipu.app.ui.component.formatMoneyTextDisplay

private const val number = """[+\-−]?\s*\d+(?:(?:[.,]|[\u00A0\u202F ](?=\d{3}(?:\D|$)))\d+)*"""
private const val currency = """(?:S/\.?|(?:US)?\$|USD|PEN|sol(?:e+s+)?|lucas?|d[oó]lar(?:e+s+)?)"""
private val amountPattern = Regex(
    """(?<![\p{L}\d])(?:[+\-−]?\s*($currency)\s*$number(?!\d)|$number\s*($currency)(?![\p{L}\d]))""",
    RegexOption.IGNORE_CASE,
)
private val implicitAmount = Regex(
    """\b((?:gast[eé]|pagu[eé]|recib[ií]|cobr[eé]|me cost[oó]|le prest[eé]|(?:monto|importe)\s+de)\s+)($number)(?![\p{L}\d]|[.,]\d|\s*(?:%|cuotas?|veces)\b)""",
    RegexOption.IGNORE_CASE,
)

internal fun maskAssistantAmounts(text: String, masked: Boolean): String {
    if (!masked) return text
    val explicit = amountPattern.replace(text) { match ->
        val marker = match.groupValues[1].ifEmpty { match.groupValues[2] }
        val symbol = if ('$' in marker || marker.startsWith("d", true) || marker.equals("USD", true)) "$" else "S/"
        val leadingWhitespace = match.value.takeWhile(Char::isWhitespace)
        leadingWhitespace + formatMoneyTextDisplay("", symbol, isMasked = true)
    }
    return implicitAmount.replace(explicit) { match ->
        match.groupValues[1] + formatMoneyTextDisplay("", "S/", isMasked = true)
    }
}

@Composable
internal fun assistantDisplayText(text: String): String = maskAssistantAmounts(text, LocalBalanceMasked.current)
