package com.kipu.app.feature.capture.domain

import java.text.Normalizer
import java.util.Locale

internal fun matchesCaptureOwner(displayName: String?, counterparty: String?): Boolean {
    val owner = nameTokens(displayName)
    val party = nameTokens(counterparty)
    if (owner.isEmpty() || party.isEmpty()) return false
    val (shorter, longer) = if (owner.size < party.size) owner to party else party to owner
    val unmatched = longer.toMutableList()
    return shorter.sortedBy { it.endsWith('*') }.all { token ->
        val index = unmatched.indexOfFirst { other ->
            token == other ||
                (token.endsWith('*') && other.startsWith(token.dropLast(1))) ||
                (other.endsWith('*') && token.startsWith(other.dropLast(1)))
        }
        if (index < 0) false else {
            unmatched.removeAt(index)
            true
        }
    }
}

private fun nameTokens(value: String?): List<String> =
    Regex("[\\p{L}]+\\*?").findAll(
        Normalizer.normalize(value.orEmpty(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT),
    ).map { it.value }.toList()
