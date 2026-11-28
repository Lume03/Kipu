# T7 — Acciones por voz y texto (plan de implementación)

Estado: **borrador para aprobación del dueño** (2026-11-28). No hay código todavía.

## Objetivo

Hoy la entrada por texto o voz solo crea gastos e ingresos (`parse-movement` v8, `LocalRuleParser`).
Las transferencias y los pagos de tarjeta se detectan como «operación no estándar» y no se registran.
El objetivo es que una sola frase pueda proponer:

| Acción | Ejemplo | Destino al confirmar |
| --- | --- | --- |
| Gasto / ingreso (ya existe) | «Gasté 50 soles en una tele JSB» | Revisión actual |
| Transferencia / pago de tarjeta | «Pasé 200 de BCP a Yape», «Pagué 800 de mi Visa» | Revisión de movimiento tipo `TRANSFER` |
| Meta | «Quiero ahorrar 3000 para un viaje a Cusco en julio» | `GoalFormScreen` prellenado |
| Presupuesto | «No quiero gastar más de 600 al mes en comida» | `BudgetFormScreen` prellenado |
| Deuda / préstamo | «Le debo 500 a Juan, le pago el 15», «El banco me prestó 5000 en 12 cuotas de 480» | `DebtOpeningFormScreen` prellenado |

Además, la interpretación debe corregir marcas mal dichas o mal transcritas con ayuda del contexto,
por ejemplo «tele JSB» → **JVC**, porque es una marca de televisores que suena parecido.

## Principios (no cambian)

1. **Nada se crea sin confirmar.** La IA solo propone borradores. Metas, presupuestos y deudas se abren en
   su formulario actual ya rellenado. Así se reutilizan la validación, los límites del plan Free, la
   idempotencia y el diseño aprobado. No hay pantallas nuevas de creación.
2. **Primero se resuelve en local y la IA queda como respaldo.** Se mantienen el consentimiento, la cuota y el flujo sin conexión de
   [interpretacion-movimientos-ia.md](../arquitectura/interpretacion-movimientos-ia.md).
3. **Las correcciones se muestran y no se aprenden solas.** Una marca corregida aparece como sugerencia
   («Dijiste «JSB». ¿Es JVC?»). Solo se aprende con la casilla «Recordar», como en las decisiones de
   comercios del 2026-11-02.
4. **El servidor valida todo lo que devuelve el modelo.** Comprueba catálogos, que el texto esté presente en la frase, los rangos de montos
   y fechas y los tipos de acción.

## F1 — Marcas aproximadas («JSB» → JVC)

**Problema.** `groundedLabel` solo admite una edición (`editDistance ≤ 1`). «jsb» → «jvc» son dos
ediciones, así que el servidor descarta la corrección aunque Gemini la proponga. La voz también deforma
nombres («Cineplanet anoche» → «cineplaneta noche», Crepier → «Cretiere»).

**Diseño.**
- El esquema de Gemini añade `comercio_dicho` (el fragmento literal de la frase) junto a `comercio`
  (el nombre canónico). El servidor exige que `comercio_dicho` aparezca en la frase.
- Hay tres niveles de aceptación de `comercio`:
  1. **Directo:** igual o con una edición, como hoy.
  2. **Sugerido** (requiere confirmación): pasa una prueba de plausibilidad y además existe como marca.
     - *Plausibilidad:* misma longitud ±2, distancia ≤ ⌈len/2⌉ o clave fonética en español coincidente
       (b/v, c/s/z, ll/y, h muda, qu/k, letras deletreadas «jota ese be» → JSB).
     - *Existencia:* coincide con el catálogo global `merchant_services`, o la búsqueda de marca de
       `merchant-search` (Logo.dev) devuelve un dominio. La segunda opción, con caché, ya está protegida por límites.
  3. **Rechazado:** se mantiene `comercio_dicho` como comercio provisional, igual que hoy.
- Se usa el contexto del producto: el prompt indica que la corrección debe ser coherente con el
  artículo («tele» → marcas de electrónica). La respuesta incluye `comercio_corregido: true`.
- **Android:** la tarjeta de revisión muestra los chips `[JVC]` `[Mantener «JSB»]`. Si se marca
  «Recordar», se guarda el alias JSB → JVC con el mecanismo de alias existente, y la próxima vez se resuelve en local.
- **Sin conexión:** `DraftMerchantPhrase` incorpora la misma clave fonética contra el catálogo visible,
  así que también resuelve en local casos como «Cineplaneta» → Cineplanet.

**Archivos:** `supabase/functions/parse-movement/index.ts` (+ tests), `DraftMerchantPhrase.kt`,
`MovementInterpretation.kt`, `MovementDraft.kt` (`DraftMerchant.suggestedFrom`),
`TextMovementDraftCard.kt`, contrato en `interpretacion-movimientos-ia.md`.

## F2 — Detección de intención y contrato `interpret-action`

- **Local:** `LocalIntentClassifier` decide la acción por reglas antes que la IA:
  - meta: «ahorrar para», «quiero juntar», «meta»
  - presupuesto: «presupuesto», «no gastar más de», «límite… al mes»
  - deuda: «me prestó», «le presté», «debo», «préstamo», «cuotas de»
  - transferencia: «pasé/transferí de X a Y», «pagué mi tarjeta»
  - si nada coincide, queda como movimiento.
- **Servidor:** nueva Edge Function `interpret-action`. `parse-movement` sigue viva para las versiones
  anteriores de la app. La nueva función comparte la autenticación, el consentimiento, el RPC
  `movement_ai_quota` y los límites diarios. Recibe los mismos catálogos más los tipos de cuenta
  (necesarios para la tarjeta y la transferencia). Devuelve
  `{ accion: "movimientos" | "transferencia" | "meta" | "presupuesto" | "deuda" | "ninguna", ... }`,
  con un objeto anulable por tipo y validación propia de cada uno.
- **Una acción por frase**, salvo los movimientos (hasta 5, como hoy). Si una frase mezcla tipos, la app
  pide separarla.
- **Privacidad:** las deudas implican nombres de personas. Ya viajan en la frase, pero hay que documentarlo
  en el aviso de consentimiento y en el contrato.

## F3 — Transferencias y pagos de tarjeta

- El borrador `TRANSFER` tiene cuenta de origen y de destino, que pueden ser de tarjeta de crédito. Se
  registra con `RegisterTransaction` y el tipo `TRANSFER` existente.
- `DraftAccountMatcher` resuelve las dos cuentas. Si falta una, queda «por elegir».
- Hay que quitar el bloqueo de `nonStandardOperation` en `LocalRuleParser`.

## F4 — Metas

- Borrador: nombre, monto objetivo, moneda, fecha límite opcional, cuenta de respaldo opcional e idea
  sugerida (`GoalIdea`: viaje, emergencia…).
- Las fechas tienen que ser futuras. «En julio» se resuelve al próximo julio.

## F5 — Presupuestos

- Borrador: nombre, categorías (del catálogo enviado), límite, moneda y periodicidad (semanal, mensual o
  personalizada) con su inicio.

## F6 — Deudas y préstamos

- Borrador: tipo (`PAYABLE` o `RECEIVABLE`), contraparte (que debe aparecer en la frase), principal,
  moneda, vencimiento, modo de apertura con cuenta y préstamo de cuotas fijas opcional (n.º de cuotas,
  cuota, interés).

### Traspaso de borradores a los formularios (F4–F6)

`ActionDraftHandoff` es un almacén `@Singleton` en memoria. La ruta lleva solo un id
(`goals/new?draft={id}`, `budgets/new?draft={id}`, `debts/open/{type}?draft={id}`), y los datos
personales no viajan en la URL. Cada `ViewModel` de formulario lee el borrador una vez y deja
los campos editables. Los límites del plan Free se muestran con las hojas existentes
(`GoalPlanLimitSheet`, `DebtPlanLimitSheet`).

## F7 — Entrada unificada (visual)

- El título y la ayuda de la pantalla de texto y voz pasan de «registrar movimiento» a «¿Qué quieres hacer?».
  Se añaden ejemplos por tipo y una tarjeta de resultado por acción, con icono, resumen y «Revisar y crear».
- Se debe ajustar al `DESIGN.md` vigente, sin rediseñar la pantalla, porque el dueño rechazó el rediseño
  del 2026-11-06.

## F8 — QA y documentación

- Baterías con datos inventados en `docs/qa/acciones-voz-texto-<fecha>/`:
  - marcas aproximadas: JSB → JVC, «samsun», «xiomi», «filips», marcas deletreadas por voz
  - unas 15 frases por tipo de acción, por texto y por voz, en el A16 y el S24
  - casos negativos: marcas inexistentes sin una cercana, frases ambiguas y frases mixtas
- Pruebas: Deno de `interpret-action` y `parse-movement`, unitarias del clasificador, de la clave fonética
  y del traspaso de borradores, y la suite completa de Gradle al final.
- Documentación: contrato nuevo en `docs/arquitectura/`, nota en la spec 011 (captura) y en
  `docs/producto/backlog.md`.

## F9 — Suscripciones y compras en cuotas

Este incremento incorpora la fase posterior de recurrencias y cubre la compra financiada detectada
en QA. Voz y texto usan los mismos borradores.
**Revisar y crear** abre el formulario existente. El guardado aplica las validaciones y los límites
vigentes de cada plan. Si hace falta IA, la interpretación usa la cuota compartida.
[Resumen de QA](../qa/acciones-voz-texto-2026-11-28/qa-resumen.md)

- «Tengo Claude y pago 80 soles aproximadamente, sería cada 28» abre **Nueva suscripción / pago
  recurrente**. Se propone monto aproximado y frecuencia mensual en el día 28. La próxima fecha
  incluye hoy si coincide. «Cada 28 días» y «quincenal» se traducen a intervalos personalizados de
  28 y 15 días. «Cada 2 meses» usa un intervalo de dos meses. Semanal, mensual y anual usan las
  frecuencias existentes. La tarjeta muestra el periodo antes de navegar. Sin día expreso, el
  formulario propone hoy como primera fecha y conserva el aviso de dos días.
- Los ingresos periódicos como «Me pagan 3000 de sueldo cada 30» usan la misma hoja con el concepto
  del ingreso y una cuenta líquida. Los gastos aislados siguen en el flujo de movimientos.
  «Pagué 80 de Claude hoy y es mensual» abre el gasto manual con **Repetir este gasto** activado
  para una cuenta líquida. El registro del gasto con tarjeta conserva las condiciones vigentes del
  formulario, que limita la repetición en línea a cuentas líquidas.
- «Compré una tele en 12 cuotas de 100 con mi Visa» abre el gasto de tarjeta con principal
  propuesto de 1200 y 12 cuotas. Un total explícito tiene prioridad. Si la frase solo da la cuota
  y declara intereses, el formulario pide el principal para evitar financiar intereses dos veces.
  La TEA dictada se propone como tasa ingresada por la persona y «sin intereses» como financiación
  sin interés. Si falta tarjeta elegible, se deja por elegir. Si se identifica un instrumento
  no crediticio, la tarjeta de revisión señala ese caso.
- El traspaso consume un borrador por propietario. Los identificadores de cuenta y los datos de
  la frase quedan en el estado del formulario. Guardar una suscripción crea su regla y primer pago
  esperado. Guardar la compra usa el flujo existente de tarjeta y su simulador.

## Orden, delegación y forma de trabajo

### Roles

| Rol | Agente | Modelo y effort | Qué hace |
| --- | --- | --- | --- |
| Orquestador y revisor | Claude (esta sesión) | Opus 5.5 medium | Redacta la especificación de cada lote, lanza al worker, revisa el diff, decide si el lote pasa o se corrige. No escribe la implementación principal. |
| Implementación (lotes 1–6 y 8) | Worker de Orca, Codex | **GPT 6.2 Sol high** (elegido por el dueño para T7) | Implementa el lote completo, compila y entrega la lista de pruebas pendientes. |
| Subagentes del worker (si los necesita) | Dentro del worker de Codex | GPT 6.2 Sol high | Investigación acotada dentro del lote, como leer un módulo grande o el contrato de un formulario. Nunca editan archivos fuera del lote. |
| Visual (lote 7) | Subagente de Claude | Opus 5.5 medium | Ajusta la pantalla de entrada y las tarjetas de resultado dentro del `DESIGN.md` vigente. |
| Revisión completa y QA en los teléfonos (final) | Claude, o un subagente de Opus si sale más barato en tokens | Opus 5.5 medium | Revisa toda la implementación, prueba en el A16 y el S24 y redacta el informe de QA. |
| Respaldo si se agotan los créditos de Codex | Worker de Orca, Antigravity | Gemini 4 Neon high | Retoma el lote pendiente con la misma especificación. No se usa para pruebas con teléfono. |

Comando de cada lote:
`orca orchestration worker-start --agent codex --model gpt-6.2-sol --effort high --worktree current`

### Reglas de trabajo

- **Secuencial y en `main`**, en el checkout actual, sin ramas, worktrees ni Spec Kit. Un solo worker a la
  vez, para que nadie pise los archivos de otro. El siguiente lote empieza cuando el anterior está revisado.
- **Por lote, el worker solo compila** (`:app:compileDebugKotlin`; para las Edge Functions, `deno check`
  y `deno lint`). No escribe ni ejecuta pruebas por lote, ni toca el teléfono. Al terminar entrega:
  archivos cambiados, decisiones tomadas, riesgos y la lista de casos a probar al final.
- **Revisión del orquestador** después de cada lote: diff contra la especificación y los principios de este
  plan. Si hay defectos, se devuelve el lote al mismo worker con una lista concreta.
- **Commits**: uno por lote aprobado, con un mensaje convencional en español (`feat(ia): …`), sin trailers
  de coautoría de Claude.
- **Supabase**: las Edge Functions se despliegan solo en el lote 8, después de pasar los tests de Deno.
  Si hace falta una migración (catálogo o RPC), primero se prueba en local y luego se aplica en remoto
  conservando su versión.
- **Final (lote 8)**: suite completa de Gradle y Deno, instalación release con `adb install -r` (conserva
  el login) en el A16 y el S24, baterías de QA y documentación. No se usa `connectedAndroidTest`.

### Lotes

| Lote | Contenido | Agente | Tamaño |
| --- | --- | --- | --- |
| 1 | F1 completo (servidor, local fonético, chips de sugerencia) | Codex · GPT 6.2 Sol high | M |
| 2 | F2 clasificador local + `interpret-action` (solo `movimientos`/`transferencia`) | Codex · GPT 6.2 Sol high | M |
| 3 | `ActionDraftHandoff` compartido para los lotes 3–6 + F3 transferencias y pagos de tarjeta | Codex · GPT 6.2 Sol high | M |
| 4 | F4 metas | Codex · GPT 6.2 Sol high | M |
| 5 | F5 presupuestos | Codex · GPT 6.2 Sol high | S |
| 6 | F6 deudas y préstamos | Codex · GPT 6.2 Sol high | M |
| 7 | F7 visual | Claude · Opus 5.5 medium | S |
| 8 | Pruebas completas, despliegue de funciones, QA en el A16 y el S24, documentación | Codex · GPT 6.2 Sol high (pruebas y despliegue) + Opus 5.5 medium (revisión y QA en teléfonos) | M |

F1 da valor por sí solo y puede publicarse antes que el resto.

## Decisiones del dueño (2026-11-28)

1. **«Plan»** se trata como meta. Las recurrencias («pago Netflix cada mes») quedan para una fase posterior.
2. **Confirmación:** siempre se abre el formulario prellenado.
3. **Cuota de IA:** todas las acciones consumen la misma cuota mensual, una unidad por interpretación.
4. **Planes:** la función está disponible para todos. No se añade ningún bloqueo Pro. Los formularios
   mantienen sus límites actuales sin cambios.
5. **Pruebas:** al final, después de toda la implementación, en el **A16** (conectado por USB).
