# QA — Batería grande de acciones por voz y texto (T7)

Fecha: **28 de noviembre de 2026** (Lima).
Dispositivo: **Samsung Galaxy A16** (`RFGL70J9E2T`, Android 16), APK release con R8 firmada con clave debug instalada vía `adb install -r` conservando la sesión QA (`S/ 645.21` antes y después; **0 registros guardados**). Escalas de animación verificadas en `1.0`.

Referencias: [Plan T7](../../planificacion/T7-acciones-por-voz-y-texto.md) · [Contrato movimientos](../../arquitectura/interpretacion-movimientos-ia.md) · [Contrato acciones](../../arquitectura/interpretacion-acciones-ia.md) · [Batería detallada](bateria.md).

## Separación de trabajo (continuación)

- **Worker anterior (Codex):** creó el archivo inicial [`VoiceTextBatteryTest.kt`](../../../app/src/test/java/com/kipu/app/feature/movements/domain/VoiceTextBatteryTest.kt) con 335 casos locales (sin modificar producción ni crear reportes) y comenzó a escribir la primera frase en el A16 antes de detenerse por créditos.
- **Este worker (Antigravity):** ejecutó y depuró los 69 fallos de la Parte 1, implementó las correcciones de dominio en Android, ejecutó la batería completa de **94 frases con IA real** en el Galaxy A16 (ronda 1), diagnosticó y corrigió los hallazgos en Android y en las Edge Functions (`parse-movement` y `interpret-action`), desplegó las funciones a Supabase, reinstaló la APK release en el A16, re-verificó las **33 frases afectadas** (ronda 2), ejecutó las suites completas de Gradle y Deno y generó este informe.

## Totales antes y después

| Batería | Antes | Después |
| --- | --- | --- |
| **Parte 1 — JVM sin IA** (`VoiceTextBatteryTest`) | 266 OK · 69 fallos · 0 conocidas (335 casos) | **342 OK · 0 fallos · 5 conocidas (347 casos)** |
| **Parte 2 — Galaxy A16 con IA real** (texto) | 57 OK · 31 fallos · 6 conocidas (94 frases) | **88 OK (57 + 31 corregidos) · 0 fallos · 6 conocidas (94 frases)** |

## Hallazgos y arreglos

### Parte 1 (camino local Android)

1. **Coma en frase de un solo movimiento dividía en 2 borradores rotos (`LocalRuleParser.kt`):** «Para el mercado, pagué 35» generaba un borrador sin monto y otro sin categoría. *Arreglo:* exigir `amount != null` en todas las cláusulas para dividir en múltiples movimientos.
2. **Montos hablados y miles (`LocalRuleParser.kt`):** «2 mil» se interpretaba como `S/ 2.00` (200), y «mil quinientos», «un sol» y «medio sol» quedaban en `null`. *Arreglo:* normalizar miles hablados (`2 mil`, `mil quinientos`, etc.) en `joinSpokenNumbers` y admitir `un sol` y `medio sol` en `amount()`.
3. **«el sábado pasado» devolvía hoy si hoy era sábado (`LocalRuleParser.kt`):** `pastWeekday` capturaba la rama `el <día>` con `previousOrSame`. *Arreglo:* priorizar `(?:el )?<día> pasado` con `TemporalAdjusters.previous`.
4. **Fechas pasadas con número y fechas futuras en gastos (`LocalRuleParser.kt`):** «el 5», «el 5 de noviembre», «hace 3 días» y fechas ISO no se resolvían y sus dígitos colisionaban con el monto; fechas futuras («mañana», «el próximo lunes», «el 30 de noviembre», ISO futuras) no se rechazaban. *Arreglo:* resolución y limpieza de fechas específicas en `movementDateIn` (sin alterar `explicitDate` usado por acciones futuras) y rechazo de gastos con fecha futura.
5. **Números dentro de comercios (`LocalRuleParser.kt`):** «7-Eleven» hacía colisionar el `7` con el monto. *Arreglo:* excluir dígitos seguidos de `-<letra>` en `number` y limpiar el nombre del comercio resuelto antes de leer el monto.
6. **Verbos de transferencia y pago total de tarjeta (`LocalIntentClassifier.kt`):** faltaban «moví», «mandé», «aboné a mi Visa» y «pagué todo mi saldo de la Visa». *Arreglo:* ampliados `transfer` y `cardPayment`.
7. **«en efectivo» no detectado como instrumento no crediticio en cuotas (`LocalPurchaseAndSubscription.kt`):** `accountCue` omitía `en efectivo/cash/sencillo`. *Arreglo:* agregado a `accountCue`.
8. **Preguntas y otras monedas en movimientos (`LocalRuleParser.kt`, `MovementInterpretation.kt`):** «¿CUÁNTO GASTÉ EN TAXI?» creaba borrador parcial y «Gasté 300 euros en taxi» registraba `S/ 300.00`. *Arreglo:* rechazo local de preguntas e intercepción inmediata de `OTHER_CURRENCY` antes de llamar a IA.

### Parte 2 (batería real A16 + Edge Functions)

9. **Frases de acciones sin palabra clave rígida caían en `parse-movement` en vez de `interpret-action` (`MovementInterpretation.kt`, `ActionAiModels.kt`, `LocalIntentClassifier.kt`):** «quiero guardar plata para comprarme una moto» ([G01 antes](capturas/G01.png) → [después](capturas/G01_r2.png)), «le fié 120 a Carlos» ([I01 antes](capturas/I01.png) → [después](capturas/I01_r2.png)), «saqué 100 del cajero» ([D04](capturas/D04_r2.png)), «deposité 200 en efectivo» ([D05](capturas/D05_r2.png)), «no pasarme de 1500 este mes» ([H03](capturas/H03_r2.png)) y «voy a juntar 1200...» ([G03](capturas/G03_r2.png)) nunca llegaban a `interpret-action`. *Arreglo:* ampliación de señales naturales en `LocalIntentClassifier` + enrutamiento a `interpret-action` cuando el parser local no identifica un movimiento válido, habilitando `ActionAiModels.toProposal` para aceptar la acción devuelta.
10. **Presupuestos con periodicidad clasificados como suscripciones (`LocalIntentClassifier.kt`):** «tope de 200 a la semana en delivery» ([H02 antes](capturas/H02.png) → [después](capturas/H02_r2.png)) y «quiero controlar mi gasto en cafe a 120 por mes» ([H06 antes](capturas/H06.png) → [después](capturas/H06_r2.png)). *Arreglo:* incorporados `tope de`, `limitar mis gastos`, `controlar mi gasto` y `no pasarme de` a `budget` (con prioridad sobre `subscription`) y refuerzo en el prompt de `interpret-action`.
11. **Marcas mal escritas junto a producto conocido no consultaban IA y capturaban «por» (`DraftProductPhrase.kt`, `DraftMerchantPhrase.kt`, `MovementInterpretation.kt`):** «compre un celular xiomi por 850» dejaba «Xiomi por» ([A02 antes](capturas/A02.png) → [después](capturas/A02_r2.png)), «audifonos soni» quedaba local como «Soni» ([A01 antes](capturas/A01.png) → [después](capturas/A01_r2.png)) y «hamburguesa en bemboss» tomaba el primer `en` ([A09 antes](capturas/A09.png) → [después](capturas/A09_r2.png)). *Arreglo:* `por` y `de <monto>` como fin de marca en `DraftProductPhrase`, último `en` válido en `DraftMerchantPhrase.location` y consulta a IA cuando hay comercio provisional sin sugerencia en una frase de producto.
12. **Comercios falsos desde platos/artículos genéricos y comida de mascotas (`DraftMerchantPhrase.kt`, `DraftProductPhrase.kt`, `LocalRuleParser.kt`, `_shared/movement-ai.ts`):** «unas chelas», «al teatro» y «comida para mi perro» (en Alimentación) aparecían como comercios ([B05 antes](capturas/B05.png) → [después](capturas/B05_r2.png), [B13 antes](capturas/B13.png) → [después](capturas/B13_r2.png)). *Arreglo:* exclusión de sintagmas con artículo indefinido en `DraftMerchantPhrase`, `al teatro` en `DraftProductPhrase`, exclusión de alimentación humana ante palabras de mascota y regla explícita en `movementRules`.
13. **Deudas con contraparte «Pagar» / «Ayer» y vencimiento pasado (`LocalActionExtractor.kt`, `interpret-action/index.ts`):** «Interbank me dio un préstamo... a pagar» tomaba «Pagar» ([I03 antes](capturas/I03.png) → [después](capturas/I03_r2.png)) y «me deben 75 por la cena de ayer» tomaba contraparte «Ayer» y vencimiento `27 Nov. 2026` ([I05 antes](capturas/I05.png) → [después](capturas/I05_r2.png)). *Arreglo:* `me dio un préstamo` en `lenderBefore`, exclusión de verbos/fechas en `counterpartyAfter`, y descarte de `fecha_vencimiento < fecha_hoy` tanto en Android como en `validateDebt`.
14. **Suscripciones: «todos los meses/viernes» y nombre sucio «Hbo   y se repite» (`LocalPurchaseAndSubscription.kt`):** [E03 antes](capturas/E03.png) → [después](capturas/E03_r2.png), [E06](capturas/E06_r2.png), [E11 antes](capturas/E11.png) → [después](capturas/E11_r2.png) + [form](capturas/E11_r2_form.png). *Arreglo:* patrones `todos los meses`, `todas las semanas`, `todos los <día>`, prefijo `renuevo` y limpieza de `y se repite` y espacios múltiples.
15. **Compra «a 10 meses sin intereses» (`LocalPurchaseAndSubscription.kt`):** [F04 antes](capturas/F04.png) → [después](capturas/F04_r2.png). *Arreglo:* `installments` admite `(?:en|a) N meses(?=\s+sin\s+intereses?)`.
16. **Gasto futuro aceptado por IA (`_shared/movement-ai.ts`, `interpret-action/index.ts`, `MovementInterpretation.kt`):** «gaste 50 en taxi manana» regresaba con fecha `29 Nov. 2026` ([J06 antes](capturas/J06.png) → [después](capturas/J06_r2.png)). *Arreglo:* bloqueo local en `MovementInterpretation` + filtro en `validateMovements` que descarta movimientos con `fecha > fecha_hoy`.
17. **Cuenta «Efectivo» inventada por IA y categoría general faltante (`_shared/movement-ai.ts`):** Gemini suponía `Efectivo` en «chelas» y «emoliente» ([B03 antes](capturas/B03.png) → [después](capturas/B03_r2.png), [B12 antes](capturas/B12.png) → [después](capturas/B12_r2.png)) y devolvía `null` en «lavandería» ([B11 antes](capturas/B11.png) → [después](capturas/B11_r2.png)). *Arreglo:* reglas explícitas en `movementRules` para no inventar `Efectivo` y usar la categoría general (`Hogar`) cuando no exista una específica.
18. **Ingresos en 3.ª persona singular y propagación de modificadores en múltiples movimientos (`LocalRuleParser.kt`, `DraftAccountMatcher.kt`):** «mi hermano me yapeo 60...» se clasificaba como Gasto ([C07 antes](capturas/C07.png) → [después](capturas/C07_r2.png)) y «taxi 15, cafe 12 y farmacia 28 ayer con efectivo» no propagaba fecha ni cuenta a los dos primeros ([J01 antes](capturas/J01.png) → [después](capturas/J01_r2.png)). *Arreglo:* verbos singulares (`me yapeó`, `me pagó`, `me depositó`, `me plineó`, etc.) + `yapeo`/`plineo`, y propagación del modificador final único de fecha/cuenta en frases múltiples.
19. **Fechas festivas en metas y presupuestos explícitos sin banner de error (`LocalActionExtractor.kt`, `interpret-action/index.ts`):** «para navidad» ([G04 antes](capturas/G04.png) → [después](capturas/G04_r2.png), `25 Dic. 2026`), «fiestas patrias» ([G03](capturas/G03_r2.png), `28 Jul. 2027`) y «presupuesto para vacaciones» ([H07 antes](capturas/H07.png) → [después](capturas/H07_r2.png)).

## Limitaciones conocidas

- **Parte 1 (5 casos):** `1.500` (3 casos: separador único con 3 dígitos es ambiguo en `MoneyInputParser` y pasa a IA/confirmación, verificado en `B15` con IA → `S/ 1,500.00`), `la semana pasada` (no identifica un día exacto; la fecha queda editable), `cada 2 años` (intervalos >1 año quedan por completar en el formulario).
- **Parte 2 (6 casos):**
  - `A08` («estanbuks»): la clave fonética exige igual letra inicial (`e` vs `s`), por lo que no sugiere `Starbucks`.
  - `A12` («el yi» → LG): deletreo con fonética inglesa fuera de la tabla de letras en español (`ele ge`).
  - `B02` («pollo a la brasa»): `DraftMerchantPhrase.payment` capta `a la brasa` como comercio `Brasa` (y ofrece `Bata` como chip opcional).
  - `E02` («me cobran como 50 soles por el internet de casa»): sin frecuencia explícita queda como gasto puntual para evitar falsos positivos de suscripción.
  - `E10` («20 dolares de OpenAI... con mi tarjeta»): la tarjeta de prueba en QA (`Bfree Visa`) está en PEN, por lo que una suscripción en USD deja la cuenta por elegir.
  - `G06` («necesito un colchon de 4000 soles en Cuenta BCP»): polisemia real entre mueble y fondo de emergencia sin verbo de ahorro.

## Evidencia por tipo de acción (capturas)

- **Gasto / marca aproximada:** [A01 Sony](capturas/A01_r2.png), [A02 Xiaomi](capturas/A02_r2.png), [A03 Philips](capturas/A03.png), [A10 Logitech](capturas/A10.png), [B07 Cursor USD](capturas/B07.png), [J01 múltiple](capturas/J01_r2.png).
- **Ingreso:** [C03 bono](capturas/C03.png), [C07 me yapeó](capturas/C07_r2.png).
- **Transferencia / pago de tarjeta:** [D01](capturas/D01.png) + [form](capturas/D01_form.png), [D04 cajero](capturas/D04_r2.png), [D06 abono Visa](capturas/D06.png) + [form](capturas/D06_form.png).
- **Suscripción / ingreso y gasto recurrente:** [E01 Disney+](capturas/E01.png) + [form](capturas/E01_form.png), [E05 Spotify](capturas/E05.png), [E09 ingreso](capturas/E09.png) + [form](capturas/E09_form.png), [E11 gasto recurrente](capturas/E11_r2.png) + [form](capturas/E11_r2_form.png).
- **Compra en cuotas:** [F01](capturas/F01.png) + [form](capturas/F01_form.png), [F04 10 meses](capturas/F04_r2.png), [F06 efectivo](capturas/F06.png).
- **Meta:** [G01](capturas/G01_r2.png) + [form](capturas/G01_r2_form.png), [G04 Navidad](capturas/G04_r2.png) + [form](capturas/G04_r2_form.png).
- **Presupuesto:** [H01](capturas/H01_r2.png) + [form](capturas/H01_r2_form.png), [H02](capturas/H02_r2.png), [H07](capturas/H07_r2.png) + [form](capturas/H07_r2_form.png).
- **Deuda / préstamo:** [I01](capturas/I01_r2.png) + [form](capturas/I01_r2_form.png), [I03 Interbank](capturas/I03_r2.png) + [form](capturas/I03_r2_form.png), [I05](capturas/I05_r2.png).
- **Negativos y bordes:** [J02 mixta](capturas/J02.png), [J03 euros](capturas/J03.png), [J06 futuro](capturas/J06_r2.png), [J08 inyección](capturas/J08.png).

## Despliegue y pruebas finales

- **Supabase Edge Functions desplegadas (`--use-api`, `verify_jwt: false`):** `parse-movement` **v17** e `interpret-action` **v3** (activas en `tnvapmertsncbslafoug`).
- **APK release reinstalada en Galaxy A16:** `:app:assembleRelease` con firma debug, `adb install -r` y `cmd package compile -m speed-profile -f com.kipu.app`.
- **Deno (`deno test` + `deno lint`):** **55/55 OK** (23 `parse-movement` + 32 `interpret-action`, 0 fallos).
- **Gradle (`./gradlew.bat :app:testDebugUnitTest`):** **2 422 casos** (2 421 aprobados, 1 omisión preexistente de `PdfBoxStatementDocumentReaderTest`, **0 fallos**).

## Lo que no se pudo probar

- **Dictado de voz real** por micrófono en el teléfono (el reconocimiento de voz comparte el mismo pipeline de texto una vez transcrito).
- **Guardado real en ledger / Supabase** (se descartaron todas las propuestas según la especificación para no ensuciar la cuenta QA).
- **Categorías ausentes en la cuenta QA** (reembolsos/devoluciones de ingreso, dividendos y peluquería no existen como categorías propias en la cuenta QA, por lo que la IA dejó categoría vacía o eligió la más cercana disponible).
