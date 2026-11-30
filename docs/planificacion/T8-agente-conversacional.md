# T8 — Kipu IA, agente conversacional (plan de implementación)

Estado: **aprobado por el dueño** (2026-11-30). Implementación con workers de Orca secuenciales en
`main`, sin Spec Kit (mismo proceso que T7).

## Objetivo

Un chat a pantalla completa, **Kipu IA**, donde la persona conversa solo sobre sus finanzas en Kipu:

1. **Consultar sus datos**: «¿Cuánto gasté este mes?», «¿Cuánto tengo disponible?», «¿Qué pagos tengo
   pendientes?», «¿Cuánto gasté en Starbucks en octubre?». La respuesta trae texto corto y tarjetas
   visuales (barras por categoría con sus colores, totales, próximos pagos, avance de metas) con un
   enlace a la pantalla completa («Ver análisis completo»).
2. **Hacer cosas**: todo lo que T7 ya crea (gastos, ingresos, transferencias, pagos de tarjeta, metas,
   presupuestos, deudas, suscripciones, compras en cuotas) y, además, las operaciones que ya tienen un
   caso de uso en la app: anular un movimiento, recategorizarlo, aportar a una meta, pagar una tarjeta,
   marcar un pago esperado como resuelto, archivar una meta, pausar o cerrar un presupuesto.
3. **Explicar la app**: «¿Cómo agrego una tarjeta de débito?» responde con pasos y un botón que abre esa
   pantalla.

Cualquier tema ajeno a finanzas o a Kipu se rechaza con amabilidad y se reconduce.

## Decisiones del dueño (2026-11-30)

| Tema | Decisión |
| --- | --- |
| Ubicación | Botón de destellos en la barra superior de Mi dinero, Movimientos, Planificación y Análisis, más una tarjeta de acceso en Mi dinero. El chat oculta la barra inferior. |
| Sugerencias | Cambian según la pantalla desde la que se abre el chat. |
| Cuota | Cada mensaje enviado consume la cuota de IA compartida (`movement_ai_quota`). El plan Free también puede usar el chat con su cuota. |
| Historial | Desde la primera versión: lista de conversaciones, nueva conversación y reanudar. |
| Alcance de acciones | Todo lo que tenga un caso de uso existente en la app. |

## Principios

1. **Nada cambia sin confirmar.** Toda escritura aparece como tarjeta de propuesta con **Editar** y
   **Confirmar**. *Confirmar* ejecuta el mismo caso de uso que la pantalla correspondiente (validación,
   límites del plan, idempotencia). *Editar* abre el formulario existente prellenado vía
   `ActionDraftHandoff`. Las acciones destructivas (anular, archivar, cerrar) usan un botón con color de
   error y texto explícito.
2. **El modelo no calcula cifras.** Gemini decide qué consultar; la app resuelve la consulta en Room con
   los mismos repositorios y casos de uso que Análisis, Mi dinero y Planificación, y dibuja la tarjeta
   con esos números. El texto del modelo solo puede citar cifras que recibió de la herramienta.
3. **No hay rutas de escritura nuevas.** Si una acción no tiene caso de uso en la app, no se ofrece.
4. **Datos mínimos al servidor.** El servidor no lee las tablas financieras. Recibe la conversación,
   la pantalla de origen, los catálogos que ya envía `interpret-action` y los resultados agregados de
   las herramientas que pidió. El historial vive solo en el teléfono.
5. **El servidor valida todo lo que devuelve el modelo** (nombres de herramientas, argumentos, ids de
   catálogo, montos, fechas, tipos de bloque), como en `interpret-action`.

## Arquitectura

### Bucle del agente con herramientas ejecutadas en el teléfono

```
App ──POST kipu-agent {conversación, pantalla, catálogos}──▶ Edge Function ──▶ Gemini (function calling)
App ◀── {tipo: "herramientas", llamadas:[...], ronda} ────────  (Gemini pidió datos)
App ejecuta las consultas en Room y reenvía {resultados} ──────▶ Edge Function ──▶ Gemini
App ◀── {tipo: "respuesta", bloques:[...]} ─────────────────────
```

- Máximo 3 rondas de herramientas por mensaje. La cuota se descuenta **una vez por mensaje de la
  persona** (primera llamada); las rondas siguientes llevan un `turn_token` firmado por el servidor que
  no vuelve a cobrar y caduca a los 2 minutos.
- La función reutiliza de `_shared/movement-ai.ts`: autenticación, consentimiento, cuota, límites
  diarios, cliente de Gemini y validadores. Para proponer acciones de creación reutiliza la misma
  extracción y validación de `interpret-action` (sin duplicar lógica).
- Contexto: se envían los últimos 12 mensajes de la conversación (texto y resumen de bloques, nunca
  tarjetas completas) y la fecha local.

### Herramientas de consulta (las ejecuta la app)

| Herramienta | Argumentos | Devuelve |
| --- | --- | --- |
| `resumen_gastos` | periodo, moneda, agrupar_por (categoría/comercio/cuenta), filtro opcional | total, filas con id, nombre, color, monto |
| `buscar_movimientos` | texto, comercio, categoría, cuenta, periodo, tipo, límite | lista corta de movimientos con id |
| `saldos` | moneda opcional | cuentas y tarjetas con saldo / disponible / deuda, patrimonio |
| `proximos_pagos` | días | pagos esperados, cuotas, vencimientos de tarjeta y deudas |
| `metas` | estado | metas con avance |
| `presupuestos` | periodo | presupuestos con consumido / límite |
| `deudas` | dirección | deudas con saldo pendiente y próxima cuota |
| `flujo` | periodo | ingresos, gastos, ahorro neto |
| `ayuda_app` | tema | artículo de la guía de ayuda (lo resuelve el servidor, no la app) |

### Bloques de respuesta (los dibuja la app con componentes de Kipu)

`texto`, `resumen_gastos` (barras por categoría), `saldos`, `lista_movimientos`, `proximos_pagos`,
`metas`, `presupuestos`, `flujo`, `propuesta_accion` (tarjeta Editar/Confirmar), `pasos_ayuda`
(pasos numerados + botón de destino), `sugerencias` (chips de seguimiento), `enlace` (abre una pantalla
de la app). Los bloques de datos referencian el resultado de una herramienta por id; la app usa sus
propios números, no los del modelo.

### Acciones

| Acción | Confirmar ejecuta | Editar abre |
| --- | --- | --- |
| Crear gasto / ingreso / transferencia / pago de tarjeta / compra en cuotas | flujo de guardado de T7 | `movements/new?draft=` |
| Crear meta, presupuesto, deuda, suscripción | — (siempre abre formulario, como T7) | rutas de T7 |
| Anular movimiento | `VoidTransaction` | detalle del movimiento |
| Recategorizar movimiento | `UpdateMovementClassification` | editor del movimiento |
| Aportar a meta | caso de uso de aporte existente | `GoalContributionSheet` |
| Pagar tarjeta | `PayCreditCard` | formulario de pago |
| Resolver pago esperado | `ResolveExpectedPayment` | próximos vencimientos |
| Archivar meta / eliminar meta vacía | `ArchiveGoal` / `DeleteEmptyGoal` | detalle de la meta |
| Pausar / cerrar presupuesto | `BudgetLifecycleUseCases` | detalle del presupuesto |

El worker de datos confirma la lista contra el código real; lo que no exista se elimina de la tabla.

### Ayuda de la app

`supabase/functions/kipu-agent/help/*.md`: un artículo corto por tarea (agregar cuenta, tarjeta de
débito, tarjeta de crédito, registrar por voz, importar estado de cuenta, metas, presupuestos, deudas,
suscripciones, notificaciones, planes, exportar datos, etc.) con pasos verificados en las pantallas
reales y una ruta de destino válida de la app. El modelo solo responde pasos que estén en la guía.

### Android

- `feature/assistant/`: `data` (API `kipu-agent`, Room: `assistant_conversation`, `assistant_message`
  con bloques serializados en JSON y migración), `domain` (ejecutor de herramientas sobre repositorios
  existentes, puente de acciones), `presentation` (pantalla de chat, historial, ViewModel).
- Entrada: botón de destellos en `KipuMainTopBar` de las cuatro pantallas y tarjeta en Mi dinero; la ruta
  recibe la pantalla de origen para las sugerencias.
- Micrófono: reutiliza el dictado de la entrada por voz actual.
- Sin conexión, sin consentimiento o sin cuota: el chat muestra el estado y no envía (el historial sí se
  puede leer).
- Al cerrar sesión se borra el historial del usuario.

## Fuera de alcance

Recurrencias de ingresos, editar campos arbitrarios de movimientos, operaciones en otras monedas
distintas de las ya soportadas, historial sincronizado entre dispositivos, respuestas en streaming.

## Plan de ejecución

| # | Trabajo | Quién |
| --- | --- | --- |
| 1 | Edge Function `kipu-agent` + tests Deno | GPT 6.2 Sol high (Codex) |
| 2 | Guía de ayuda (`help/*.md`) | Gemini 4 Hydrogen medium (Antigravity) |
| 3 | Android datos y dominio: API, Room, herramientas, puente de acciones | GPT 6.2 Sol medium (Codex) |
| 4 | Android UI: chat, bloques, historial, entradas, sugerencias | Opus 5.5 medium |
| 5 | Revisión completa | Opus 5.5 medium (orquestador) |
| 6 | Tests JVM/Deno, despliegue y pruebas en A16/S24 con batería de frases | GPT 6.2 Sol medium (Codex) |

Los workers 1–4 solo compilan; cada uno deja la lista de lo que hay que probar al final.
