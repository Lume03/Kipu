package com.kipu.app.feature.assistant

import com.kipu.app.feature.assistant.data.*
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.*
import org.junit.Test

class AgentContractTest {
    @Test fun decodesTextHelpSuggestionsAndLinksAndDropsUnknownBlocks() {
        assertEquals(AssistantBlock.Text("Hola"), block("""{"tipo":"texto","texto":"Hola"}"""))
        assertEquals(AssistantBlock.Help("debito", listOf("Abre Mi dinero"), "accounts/dashboard"),
            block("""{"tipo":"pasos_ayuda","articulo_id":"debito","pasos":["Abre Mi dinero"],"ruta_destino":"accounts/dashboard"}"""))
        assertEquals(AssistantBlock.Suggestions(listOf("Este mes")),
            block("""{"tipo":"sugerencias","opciones":["Este mes"]}"""))
        assertEquals(AssistantBlock.Link("analysis", "Ver análisis"),
            block("""{"tipo":"enlace","ruta":"analysis","etiqueta":"Ver análisis"}"""))
        assertNull(block("""{"tipo":"nuevo"}"""))
        assertNull(block("""{"tipo":"texto"}"""))
    }

    @Test fun restoresEveryCardFromItsMatchingSnapshot() {
        val fixtures = mapOf(
            CardKind.EXPENSES to AssistantToolData.Expenses(
                listOf(ExpenseTotal("PEN", AssistantMoney(1234)), ExpenseTotal("USD", AssistantMoney(507))),
                listOf(Expense("food", "Comida", null, "PEN", AssistantMoney(1234), "food"))
            ),
            CardKind.BALANCES to AssistantToolData.Balances(emptyList(),
                listOf(CardBalance("visa", "Visa", "USD", null, AssistantMoney(100))),
                emptyList(), listOf(CurrencyAmount("PEN", AssistantMoney(64521)), CurrencyAmount("USD", AssistantMoney(-507)))),
            CardKind.MOVEMENTS to AssistantToolData.Movements(emptyList()),
            CardKind.PAYMENTS to AssistantToolData.Payments(emptyList()),
            CardKind.GOALS to AssistantToolData.Goals(emptyList()),
            CardKind.BUDGETS to AssistantToolData.Budgets(emptyList()),
            CardKind.DEBTS to AssistantToolData.Debts(emptyList()),
            CardKind.CASH_FLOW to AssistantToolData.CashFlow(emptyList()),
        )
        for ((kind, data) in fixtures) {
            val snapshot = ToolSnapshot("call", kind.tool, data)
            val restored = agentJson.decodeFromString<ToolSnapshot>(agentJson.encodeToString(snapshot))
            val raw = """{"tipo":"${kind.wireName}","id_llamada":"call","titulo":"Detalle","enlace":"analysis"}"""
            assertEquals(AssistantBlock.Card(kind, "Detalle", "analysis", data), block(raw, mapOf("call" to restored)))
            assertNull(block(raw, mapOf("call" to snapshot.copy(tool = "unknown"))))
            assertNull(block(raw, mapOf("call" to snapshot.copy(data = AssistantToolData.Unavailable()))))
            assertNull(block(raw))
        }
        val wire = ToolSnapshot("call", "resumen_gastos", fixtures.getValue(CardKind.EXPENSES)).wireResult().datos
        assertEquals(json("""{"totales":[{"moneda":"PEN","total":12.34},{"moneda":"USD","total":5.07}],
            "filas":[{"id":"food","nombre":"Comida","color":null,"moneda":"PEN","monto":12.34}],"total_periodo":[]}"""), wire)
    }

    @Test fun serializesAvailableMoneyAndRestoresOldBalances() {
        val snapshot = agentJson.decodeFromString<ToolSnapshot>(
            """{"id":"call","tool":"saldos","data":{"type":"com.kipu.app.feature.assistant.data.AssistantToolData.Balances","cuentas":[],"tarjetas":[],"patrimonio":[]}}"""
        )
        val oldBalances = snapshot.data as AssistantToolData.Balances
        assertTrue(oldBalances.disponible.isEmpty())
        val balance = oldBalances.copy(disponible = listOf(CurrencyAmount("USD", AssistantMoney(-507))))
        val wire = snapshot.copy(data = balance).wireResult().datos
        assertEquals(json("""{"cuentas":[],"tarjetas":[],"patrimonio":[],"disponible":[{"moneda":"USD","monto":-5.07}],
            "total_cuentas":null,"total_tarjetas":null}"""), wire)
    }

    @Test fun decodesExistingAndCreationProposalsAndDropsUnknownActions() {
        val actions = mapOf(
            "anular_movimiento" to (""""movimiento_id":"movement"""" to AssistantAction.VoidMovement("movement")),
            "recategorizar_movimiento" to (""""movimiento_id":"movement","categoria_id":"food"""" to AssistantAction.Recategorize("movement", "food")),
            "aportar_meta" to (""""meta_id":"goal","monto":10.05""" to AssistantAction.Contribute("goal", AssistantMoney(1005))),
            "pagar_tarjeta" to (""""tarjeta_id":"visa","monto":null""" to AssistantAction.PayCard("visa")),
            "resolver_pago_esperado" to (""""pago_id":"payment"""" to AssistantAction.ResolvePayment("payment")),
            "archivar_meta" to (""""meta_id":"goal"""" to AssistantAction.ArchiveGoal("goal")),
            "eliminar_meta_vacia" to (""""meta_id":"goal"""" to AssistantAction.DeleteGoal("goal")),
            "cerrar_presupuesto" to (""""presupuesto_id":"budget"""" to AssistantAction.CloseBudget("budget")),
        )
        for ((type, fixture) in actions) {
            val (fields, expected) = fixture
            assertEquals(AssistantBlock.Proposal(expected, "Confirmar"), proposal(type, fields))
        }
        for (kind in CreationKind.entries) {
            val creation = proposal(kind.wireName, """"motivo":"fixture"""")?.action as AssistantAction.Creation
            assertEquals(kind, creation.kind)
            assertEquals("fixture", creation.payload.motivo)
        }
        assertNull(proposal("unknown", """"meta_id":"goal""""))
        assertNull(proposal("pausar_presupuesto", """"presupuesto_id":"budget""""))
        assertNull(proposal("aportar_meta", """"meta_id":"goal","monto":10.055"""))
    }

    private fun proposal(action: String, fields: String) =
        block("""{"tipo":"propuesta_accion","accion":"$action","resumen":"Confirmar",$fields}""") as? AssistantBlock.Proposal

    private fun block(raw: String, snapshots: Map<String, ToolSnapshot> = emptyMap()) = json(raw).toBlock(snapshots)
    private fun json(raw: String) = agentJson.decodeFromString<JsonObject>(raw)
}
