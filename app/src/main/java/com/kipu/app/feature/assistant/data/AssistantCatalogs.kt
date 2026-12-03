package com.kipu.app.feature.assistant.data

import com.kipu.app.feature.categories.domain.CategoryRules
import com.kipu.app.feature.movements.domain.model.MovementType
import com.kipu.app.feature.movements.data.TextMovementStore
import com.kipu.app.feature.movements.data.toActionAiAccount
import javax.inject.Inject

class AssistantCatalogs @Inject constructor(private val store: TextMovementStore) {
    internal suspend fun load(owner: String, currency: String, latest: String): AgentCatalogs {
        val context = store.loadContext(owner)
        val accounts = context.accounts.mapNotNull { account ->
            val type = account.toActionAiAccount().tipo
            val channel = account.aliases.firstOrNull()?.takeIf { type == "billetera" && validAgentText(it, 120) }
            entry(account.id, account.name, type)?.copy(alias_canal = channel)
        }
        val categories = context.categories.mapNotNull { entry(it.id, it.name) }
        val phrase = " ${CategoryRules.normalizeText(latest)} "
        val merchants = context.merchantCatalog.filter { it.isActive }.map { merchant ->
            val name = CategoryRules.normalizeText(merchant.name)
            merchant to (name.length > 2 && " $name " in phrase)
        }.sortedByDescending { (_, mentioned) -> mentioned }
            .mapNotNull { (merchant, mentioned) ->
                val resolved = if (mentioned) context.resolveMerchant("en ${merchant.name}", MovementType.EXPENSE)
                    ?.takeIf { it.id == merchant.id.value } else null
                val category = if (resolved != null) resolved.categoryId else merchant.defaultCategoryId?.value
                entry(merchant.id.value, merchant.name)?.copy(categoria_id = category?.takeIf(::validAgentId))
            }
        return AgentCatalogs(
            accounts.distinctBy { it.id }.take(100),
            categories.distinctBy { it.id }.take(100),
            merchants.distinctBy { it.id }.take(100),
            listOf("PEN", "USD"),
            currency,
        )
    }

    private fun entry(id: String, name: String, type: String? = null): AgentCatalogEntry? {
        val label = name.trim()
        return if (validAgentId(id) && validAgentText(label, 120)) AgentCatalogEntry(id, label, type) else null
    }
}

private val agentId = Regex("[a-zA-Z0-9][a-zA-Z0-9_.:-]{0,99}")
private val privateIdentifier = Regex(
    """[\w.+-]+@[\w.-]+\.\w{2,}|\b[\da-f]{8}(?:-[\da-f]{4}){3}-[\da-f]{12}\b|\b(?:\d[ -]?){12,}\b""",
    RegexOption.IGNORE_CASE,
)
private val agentControl = Regex("""[\p{Cc}\p{Cf}]""")
private val agentWords = Regex("""[\p{L}\p{N}]""")

internal fun validAgentId(value: String) = agentId.matches(value)

internal fun validAgentText(value: String, max: Int): Boolean =
    value == value.trim() && value.codePointCount(0, value.length) <= max &&
        agentWords.containsMatchIn(value) &&
        !agentControl.containsMatchIn(value) && !privateIdentifier.containsMatchIn(value)

internal fun safeAgentLabel(value: String?, fallback: String): String =
    value?.trim()?.takeIf { validAgentText(it, 120) } ?: fallback
