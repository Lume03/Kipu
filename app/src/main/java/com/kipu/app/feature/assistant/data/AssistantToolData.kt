package com.kipu.app.feature.assistant.data

import java.math.BigDecimal
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.encodeToJsonElement

/** Room and UI use minor units. The Edge Function receives numbers in currency units. */
@JvmInline
@Serializable(with = AssistantMoneySerializer::class)
value class AssistantMoney(val minorUnits: Long)

object AssistantMoneySerializer : KSerializer<AssistantMoney> {
    override val descriptor = PrimitiveSerialDescriptor("AssistantMoney", PrimitiveKind.DOUBLE)

    override fun serialize(encoder: Encoder, value: AssistantMoney) {
        require(value.minorUnits in -99_999_999_999L..99_999_999_999L)
        encoder.encodeDouble(BigDecimal.valueOf(value.minorUnits, 2).toDouble())
    }

    override fun deserialize(decoder: Decoder): AssistantMoney =
        AssistantMoney(BigDecimal.valueOf(decoder.decodeDouble()).movePointRight(2).longValueExact())
}

@Serializable
sealed interface AssistantToolData {
    @Serializable
    data class Products(val totales: List<ExpenseTotal>, val productos: List<ProductRow>, val comercios: List<ProductRow>) : AssistantToolData

    @Serializable
    data class Expenses(
        val totales: List<ExpenseTotal>,
        val filas: List<Expense>,
        val agrupacion: String? = null,
        val sin_comercio: List<ExpenseTotal> = emptyList(),
        val rankingLimit: Int? = null,
        val total_periodo: List<ExpenseTotal> = emptyList(),
        val otros: List<ExpenseTotal> = emptyList(),
        val categorias_comercio: List<String> = emptyList(),
        val instrumento: String? = null,
    ) : AssistantToolData

    @Serializable
    data class Movements(
        val movimientos: List<Movement>,
        val orden: String? = null,
        val total_movimientos: Int? = null,
        val totales_por_tipo: List<MovementTotal> = emptyList(),
        val instrumento_nombre: String? = null,
        val historyRoute: String? = null,
    ) : AssistantToolData

    @Serializable
    data class Balances(
        val cuentas: List<AccountBalance>,
        val tarjetas: List<CardBalance>,
        val patrimonio: List<CurrencyAmount>,
        val disponible: List<CurrencyAmount> = emptyList(),
        val total_cuentas: Int? = null,
        val total_tarjetas: Int? = null,
    ) : AssistantToolData

    @Serializable
    data class Payments(val pagos: List<Payment>, val solo_cuotas: Boolean = false) : AssistantToolData

    @Serializable
    data class Subscriptions(val recurrencias: List<Subscription>, val totales: List<CurrencyAmount>) : AssistantToolData

    @Serializable
    data class Goals(val metas: List<Goal>) : AssistantToolData

    @Serializable
    data class Budgets(val presupuestos: List<Budget>) : AssistantToolData

    @Serializable
    data class Debts(val deudas: List<Debt>) : AssistantToolData

    @Serializable
    data class CashFlow(val totales: List<FlowTotal>) : AssistantToolData

    @Serializable
    data class Unavailable(val error: String = "no_disponible") : AssistantToolData
}

/** Local display metadata from the same catalog and movement projection used by Movimientos. */
@Serializable
data class AssistantAvatar(
    val merchantId: String? = null,
    val merchantName: String? = null,
    val logoKey: String? = null,
    val logoUrl: String? = null,
    val logoDarkUrl: String? = null,
    val brandColor: String? = null,
    val categoryId: String? = null,
    val categoryIcon: String? = null,
    val paymentChannel: String? = null,
)

@Serializable
data class ProductRow(val nombre: String, val moneda: String, val total: AssistantMoney, val cantidad: Double,
    val promedio: AssistantMoney, val minimo: AssistantMoney, val avatar: AssistantAvatar? = null)

@Serializable
data class ExpenseTotal(
    val moneda: String,
    val total: AssistantMoney,
)

@Serializable
data class Expense(
    val id: String,
    val nombre: String,
    val color: String?,
    val moneda: String,
    val monto: AssistantMoney,
    val icon: String? = null,
    val avatar: AssistantAvatar? = null,
    val subcategorias: List<Expense> = emptyList(),
)

@Serializable
data class Movement(
    val id: String,
    val nombre: String,
    val fecha: String,
    val tipo: String,
    val moneda: String,
    val monto: AssistantMoney,
    val avatar: AssistantAvatar? = null,
    val subtitle: String? = null,
)

@Serializable
data class MovementTotal(val tipo: String, val moneda: String, val cantidad: Int, val total: AssistantMoney)

@Serializable
data class AccountBalance(
    val id: String,
    val nombre: String,
    val moneda: String,
    val saldo: AssistantMoney,
    val tipo: String? = null,
    val banco: String? = null,
    val preset: String? = null,
    val afiliadas: List<String> = emptyList(),
)

@Serializable
data class CardBalance(
    val id: String,
    val nombre: String,
    val moneda: String,
    val disponible: AssistantMoney?,
    val deuda: AssistantMoney,
    val tipo: String? = null,
    val banco: String? = null,
    val preset: String? = null,
)

@Serializable
data class CurrencyAmount(
    val moneda: String,
    val monto: AssistantMoney,
)

@Serializable
data class Payment(
    val id: String,
    val nombre: String,
    val moneda: String,
    val tipo: String,
    val fecha: String,
    val monto: AssistantMoney?,
    val avatar: AssistantAvatar? = null,
    val numero_cuota: Int? = null,
    val total_cuotas: Int? = null,
)

@Serializable
data class Subscription(
    val id: String,
    val nombre: String,
    val moneda: String,
    val tipo: String?,
    val frecuencia: String,
    val fecha: String,
    val monto: AssistantMoney?,
    val cuenta: String?,
    val aproximado: Boolean,
    val avatar: AssistantAvatar,
)

@Serializable
data class Goal(
    val id: String,
    val nombre: String,
    val moneda: String,
    val estado: String,
    val ahorrado: AssistantMoney,
    val objetivo: AssistantMoney,
    val faltante: AssistantMoney? = null,
)

@Serializable
data class Budget(
    val id: String,
    val nombre: String,
    val moneda: String,
    val consumido: AssistantMoney,
    val limite: AssistantMoney,
    val desde: String,
    val hasta: String,
)

@Serializable
data class Debt(
    val id: String,
    val nombre: String,
    val moneda: String,
    val direccion: String,
    val saldo_pendiente: AssistantMoney,
    val proxima_fecha: String?,
    val proxima_cuota: AssistantMoney?,
)

@Serializable
data class FlowTotal(
    val moneda: String,
    val ingresos: AssistantMoney,
    val gastos: AssistantMoney,
    val ahorro_neto: AssistantMoney,
)

@Serializable
internal data class ToolSnapshot(val id: String, val tool: String, val data: AssistantToolData) {
    fun wireResult(): AgentToolResult {
        if (data is GoalProjections) return AgentToolResult(id, tool, JsonObject(emptyMap()))
        val encoded = wireJson.encodeToJsonElement<AssistantToolData>(data) as JsonObject
        val fields = encoded - "type"
        val wire = when (data) {
            is AssistantToolData.Products -> fields +
                ("productos" to encoded.rowsWithoutDisplayFields("productos", "avatar")) +
                ("comercios" to encoded.rowsWithoutDisplayFields("comercios", "avatar"))
            is AssistantToolData.Expenses -> fields - "agrupacion" - "sin_comercio" - "rankingLimit" - "otros" -
                (if (data.instrumento == null) setOf("instrumento") else emptySet()) -
                (if (data.categorias_comercio.isEmpty()) setOf("categorias_comercio") else emptySet()) +
                ("filas" to JsonArray((encoded.getValue("filas") as JsonArray).map { row ->
                    val parent = row as JsonObject
                    val children = parent.rowsWithoutDisplayFields("subcategorias", "icon", "avatar", "subcategorias")
                    JsonObject((parent - "icon" - "avatar" - "subcategorias") +
                        if (children.isEmpty()) emptyMap() else mapOf("subcategorias" to children))
                }))
            is AssistantToolData.Balances -> fields +
                ("cuentas" to encoded.rowsWithoutDisplayFields("cuentas", "tipo", "banco", "preset")) +
                ("tarjetas" to encoded.rowsWithoutDisplayFields("tarjetas", "tipo", "banco", "preset"))
            is AssistantToolData.Movements -> fields - "historyRoute" -
                (if (data.orden == null) setOf("orden") else emptySet()) -
                (if (data.instrumento_nombre == null) setOf("instrumento_nombre") else emptySet()) -
                (if (data.total_movimientos == null) setOf("total_movimientos", "totales_por_tipo") else emptySet()) +
                ("movimientos" to JsonArray(encoded.rowsWithoutDisplayFields("movimientos", "avatar", "subtitle").mapIndexed { index, row ->
                    val title = safeAgentLabel(data.movimientos[index].nombre, "Movimiento")
                    JsonObject((row as JsonObject) + ("nombre" to kotlinx.serialization.json.JsonPrimitive(title)))
                }))
            is AssistantToolData.Payments -> (if (data.solo_cuotas) fields else fields - "solo_cuotas") +
                ("pagos" to encoded.rowsWithoutDisplayFields("pagos", "avatar", "numero_cuota", "total_cuotas"))
            is AssistantToolData.Subscriptions -> fields +
                ("recurrencias" to JsonArray(encoded.rowsWithoutDisplayFields("recurrencias", "avatar").take(20))) +
                ("total_recurrencias" to kotlinx.serialization.json.JsonPrimitive(data.recurrencias.size))
            is AssistantToolData.Goals -> if (data.metas.all { it.faltante == null }) {
                fields + ("metas" to encoded.rowsWithoutDisplayFields("metas", "faltante"))
            } else fields
            is AssistantInsightData -> fields - "visuales" - "logos"
            else -> fields
        }
        return AgentToolResult(id, tool, JsonObject(wire))
    }
}

private fun JsonObject.rowsWithoutDisplayFields(key: String, vararg fields: String): JsonArray {
    val names = fields.toSet()
    return JsonArray((getValue(key) as JsonArray).map {
        JsonObject((it as JsonObject) - names)
    })
}

private val wireJson = Json { encodeDefaults = true }
