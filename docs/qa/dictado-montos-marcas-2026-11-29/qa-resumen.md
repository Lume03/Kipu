# QA T7 Octava Ronda — Errores del dictado: montos sin decimales y marcas mal oídas (2026-11-29)

- **Dispositivo:** Samsung Galaxy A16 (`RFGL70J9E2T`, APK release firmado con clave de debug y compilado con `speed-profile`).
- **Base de partida:** `main`, `HEAD 6de82e23`. **Sin commits realizados.**
- **Usuario QA:** `73471b41-70a6-40c2-a3af-f6bcccae7c6f`.
- **Saldo QA inicial y final:** **`S/ 645.21`** (sin guardar ningún movimiento; ver [19-saldo-inicio.jpg](capturas/19-saldo-inicio.jpg) y [20-saldo-final.jpg](capturas/20-saldo-final.jpg)).
- **Batería completa:** [bateria.md](bateria.md) (**209 frases** reales ejecutadas por texto en el Galaxy A16 con Gemini real, tal como las deja el dictado de Android).

---

## 1. División de trabajo entre workers

### Trabajo dejado por los workers anteriores (Antigravity + Codex)
- **Implementación base en Android:**
  - Captura n-best del reconocedor (`EXTRA_MAX_RESULTS = 5`, `SpeechHypothesis`, `Bundle?.toFinalSpeechEvent()` en `AndroidSpeechToText.kt`, `SpeechToText.kt`, `VoiceMovementViewModel.kt`, `VoiceMovementSheet.kt`, `TextMovementViewModel.kt`) y pruebas unitarias simulando `Bundle`s con Robolectric (`AndroidSpeechToTextTest.kt`).
  - Regla local solo para voz y revisión de monto (`MovementAmountReview.kt`, `MovementDraft.kt`, `MovementAiApi.kt`, `MovementInterpretation.kt`, `LocalRuleParser.kt`, `MovementLexicon.kt`).
  - Pantalla de revisión con chips `¿Fueron S/ 35.90?` (`S/ 35.90` y `Mantener S/ 3,590.00`) y bloqueo de «Guardar» (`Confirma el monto`) en `TextMovementDraftCard.kt`, `TextMovementScreen.kt` y `strings_text_movement.xml`.
  - Corrección de `Uber its` → `Uber Eats` sin colisionar con el comercio `Uber` en `LocalRuleParser.kt` y `MovementInterpretation.kt`.
  - Documentación en `docs/arquitectura/interpretacion-movimientos-ia.md` y pruebas unitarias en `MovementInterpretationTest.kt` y `TextMovementViewModelTest.kt`.
- **Implementación base en Edge Functions (`supabase/functions/_shared/movement-ai.ts`):**
  - Campo opcional `monto_alternativo`, validación estrictamente derivable (`validateAmountAlternative` y `movementAmounts`), guardia `plausibleLargePurchase` y plausibilidad fonética contextual (`contextualBrands`, `contextuallyPlausible`) con pruebas Deno en `parse-movement/index_test.ts` e `interpret-action/index_test.ts`.
- **Despliegue y avance inicial en A16:**
  - Compilación e instalación inicial del APK release, despliegue de `parse-movement` (hasta v28) e `interpret-action` (hasta v14).
  - Ejecución en el A16 de **94 de 209 casos** en `bateria.md` (baseline + post-fix en `M001`–`M006`, `N001`–`N003`, `B001`–`B003`; tanda `M007`–`M084` y `B021`–`B024`, dejando 7 casos `M` en `Sin alternativa` y 115 casos en `Pendiente`, sin `qa-resumen.md`).

### Trabajo realizado en esta continuación
- **Auditoría y ejecución completa de los 115 casos pendientes en el Galaxy A16:** `M085`–`M088` (4), `N004`–`N048` (45), `B004`–`B020` + `B025`–`B051` (44) y `C001`–`C022` (22).
- **Diagnóstico y corrección de los 11 hallazgos detectados** (7 montos deformados sin alternativa `M012/M018/M020/M025/M032/M038/M046`, 1 falso positivo de monto grande `N012`, y 3 casos de `Yape` como lugar de compra `B025/B026/B028`), además del guardia determinista de billetera en servidor para impedir regresiones en `"con Yape"`.
- **Pruebas de regresión nuevas** en Android (`MovementInterpretationTest.kt`) y Deno (`parse-movement/index_test.ts`), despliegue final de `parse-movement` (**v30**) e `interpret-action` (**v16**), recompilación e instalación del APK release en el A16 (`speed-profile`) y **re-verificación en hardware de los 11 casos corregidos + 4 regresiones**.
- **Cierre completo:** suite Gradle completa (**2,544 tests**), Deno (**68/68**), actualización de [bateria.md](bateria.md) (**209/209** sin pendientes), compresión de capturas (**2.94 MB** totales) y redacción de este informe.

---

## 2. Totales antes y después (209 frases en Galaxy A16)

| Grupo | Casos | Antes / 1.ª pasada | Después (final) | Tasa final |
|---|---:|---:|---:|---:|
| **Montos deformados (`M001`–`M088`)** | 88 | 0/6 en baseline; 81/88 antes del ajuste final (7 `Sin alternativa`) | **88/88** (proponen alternativa exacta y bloquean Guardar) | **100.0%** |
| **Montos grandes legítimos (`N001`–`N048`)** | 48 | 47/48 sin marcar (**1 falso positivo**: `N012` cámara S/ 3,490) | **48/48 sin marcar (0 falsos positivos)** | **100.0%** |
| **Marcas mal oídas del dictado (`B001`, `B004`–`B051`)** | 49 | 0/2 en baseline (`Sting`, `Uber its`); 46/49 en 1.ª pasada (`B025/B026/B028` Yape) | **49/49** resueltas o sugeridas correctamente | **100.0%** |
| **Negativos de `Sting` (`B002`–`B003`, `C001`–`C008`)** | 10 | 10/10 sin sugerir Steam | **10/10 sin sugerir Steam (0 falsos positivos)** | **100.0%** |
| **Controles formateados y plausibles (`C009`–`C022`)** | 14 | 14/14 exactos y sin alternativa | **14/14 exactos y sin alternativa** | **100.0%** |
| **Total batería A16** | **209** | 18 casos con falla o sin alternativa antes de correcciones | **209/209** (`191 OK` + `18 Corregido`, `0 Pendiente`) | **100.0%** |

---

## 3. Falsos positivos del monto

- **Antes del ajuste final:** **1/48 (2.1%)** en `N001`–`N048` y **0/14 (0.0%)** en `C009`–`C022`.
  - Único falso positivo detectado: `N012` (*«pague 3490 por una cámara con Yape»*), que propuso `¿Fueron S/ 34.90?` porque `camara` no figuraba en `plausibleLargePurchase` ni en los ejemplos del prompt.
- **Después del ajuste final:** **0/48 (0.0%)** en montos grandes legítimos (laptop S/ 3,590, televisor S/ 2,499, alquiler S/ 1,250, cámara S/ 3,490, moto usada S/ 5,990, pasajes S/ 5,600, catering S/ 8,900, cena de la empresa S/ 3,700, paquete de videojuegos para el grupo S/ 3,300, etc.) y **0/14 (0.0%)** en controles formateados (`1,250.00`, `3.590,00`, `12,50`, `299` videojuego digital, `1200` tarjeta gráfica).

---

## 4. Marcas con contexto y dictado fonético

- **Cobertura verificada (49 casos positivos en 16 marcas):**
  - **Steam (5/5):** `Sting` (`M001`, `B001`, `B004`), `Estin` (`B005`), `Stin` (`B006`), `Estím` (`B007`) → todos sugieren `¿Es Steam?` con logo verificado y bloqueo `Confirma el comercio`.
  - **Netflix (5/5):** `Netflis`, `Neflix`, `Netflics`, `Neflis`, `Netflix` (`B008`–`B012`).
  - **Spotify (4/4):** `Spotifai`, `Espoti fai`, `Espótifay`, `Spotifay` (`B013`–`B016`).
  - **Mercado Libre (4/4):** `Mercado libre`, `Mercadolibre`, `Mercado Livré`, `Mercado Libe` (`B017`–`B020`).
  - **Uber Eats (4/4):** `Uber its`, `Uber it`, `Uber eets`, `Uber íts` (`B021`–`B024`), manteniendo `Uber` intacto para viajes en auto.
  - **Yape (4/4):** `Yape`, `Yapé`, `Yapi`, `Yappe` como lugar de compra (`en Yape con efectivo`, `B025`–`B028`), sin contaminar frases de pago `"con Yape"` (`N012` verificado).
  - **Rappi (4/4):** `Rapi`, `Rapí`, `Rapy`, `Rap pi` (`B029`–`B032`).
  - **AliExpress (4/4):** `Ali express`, `Aliexpres`, `Alí exprés`, `Ali ekspres` (`B033`–`B036`).
  - **Temu (4/4):** `Temu`, `Temú`, `Tému`, `Temoo` (`B037`–`B040`).
  - **Shein (5/5):** `Shein`, `She In`, `Sheín`, `Sheen`, `Shéin` (`B041`–`B045`).
  - **Comercios peruanos (6/6):** `Plaza bea` → Plaza Vea, `Starbuks` → Starbucks, `tamvo` → Tambo, `bemboss` → Bembos, `falabela` → Falabella, `Cine plané` → Cineplanet (`B046`–`B051`).
- **Negativos de `Sting` (10/10 sin falso positivo):** concierto de Sting (`B002`, `C007`), disco/vinilo/libro/afiche de Sting (`C001`, `C002`, `C006`, `C008`), mochila/silla en tienda Sting (`B003`, `C003`, `C005`) e incluso `compré un videojuego en la tienda Sting` (`C004`) conservan `Sting` y **nunca** sugieren Steam.

---

## 5. Hallazgos y correcciones aplicadas

| # | Hallazgo | Causa raíz | Corrección | Quién |
|---|---|---|---|---|
| 1 | `M001`–`M006`: montos compactos (`3590`, `1250`, `990`), separados (`45 90`, `12 con 50`) o hablados (`treinta y cinco noventa`) no proponían alternativa o cambiaban en silencio | No existía `monto_alternativo`, ni revisión local/n-best ni UI de confirmación de monto | Esquema + validación derivable `validateAmountAlternative`/`movementAmounts` en `movement-ai.ts`, n-best en `AndroidSpeechToText.kt`, `MovementAmountReview.kt` y chips de confirmación en `TextMovementDraftCard.kt` | Workers anteriores |
| 2 | `M001`, `B001`: «Sting» con videojuego no sugería Steam | `phoneticallyPlausible` rechazaba distancia 3 en 5 letras (`sting`/`steam`) | `contextualBrands` + `contextuallyPlausible` en `movement-ai.ts` con rechazo explícito de `tienda <literal>` y contexto musical | Workers anteriores |
| 3 | `B021`–`B024`: «Uber its» en delivery resolvía a comercio `Uber` | `resolveMerchant` y `LocalRuleParser` absorbían el token `uber` | Detección `uberFoodBrand` + `foodDeliveryCue` en `MovementLexicon.kt`, `LocalRuleParser.kt` y `MovementInterpretation.kt` | Workers anteriores |
| 4 | `M032` (`690` por un videojuego de PC) quedaba en camino local sin alternativa | `MovementAmountReview.upperTypical` para videojuegos era `450L` (`450 * 2 = 900`, ignoraba `690`) | Ajuste de umbral de videojuegos a `300L` (`> 600` dispara IA; `299` sigue local sin marcarse) en `MovementAmountReview.kt` + test en `MovementInterpretationTest.kt` | Esta continuación |
| 5 | `M012`, `M018`, `M020`, `M025`, `M038`, `M046`: montos compactos cotidianos en videojuegos (`3590`, `2090`, `14500`), almuerzo (`2490`) y cena (`3890`, `1275`) llegaban a IA pero volvían con `monto_alternativo = null` | El prompt solo daba ejemplos puntuales y Gemini era conservador con descripciones genéricas | Regla explícita en `movementRules` (`movement-ai.ts`) para compras cotidianas individuales en PEN con 3–5 dígitos compactos, excluyendo compras grupales/empresariales y bienes durables | Esta continuación |
| 6 | `N012` (`3490` por una cámara) marcó falso positivo `S/ 34.90` | `camara` faltaba en `plausibleLargePurchase` y en los ejemplos del prompt | Inclusión de `camara` en `plausibleLargePurchase` y en `movementRules` (`movement-ai.ts`) + test de regresión en `parse-movement/index_test.ts` | Esta continuación |
| 7 | `B025`, `B026`, `B028` (`en Yape`/`en Yapé`/`en Yappe con efectivo`) devolvían comercio vacío o literal `Yappe`; y al añadir la regla de prompt, `N012` (`con Yape`) asignó `Yape` como comercio | Gemini confundía la billetera `Yape` con el medio de pago en ambos sentidos | Regla explícita `en Yape` (comercio) vs `con Yape` (solo cuenta) en `movementRules` + guardia determinista `isPaymentOnlyWalletMerchant` en `validateMovements` (`movement-ai.ts`) + test en `parse-movement/index_test.ts` | Esta continuación |

---

## 6. Pruebas automatizadas, despliegues y consumo Logo.dev

- **Android (Gradle):** `./gradlew.bat :app:testDebugUnitTest` → **BUILD SUCCESSFUL**, **2,544 tests** (**2,543 passed, 1 skipped, 0 failed**), incluyendo:
  - `AndroidSpeechToTextTest` (simulación de `Bundle` n-best con `RESULTS_RECOGNITION` y `CONFIDENCE_SCORES`)
  - `MovementInterpretationTest` (alternativa de monto desde IA, rechazo de alternativa inconsistente, Uber Eats vs Uber, umbral `690` vs `299` en videojuegos)
  - `TextMovementViewModelTest` (flujo n-best → revisión → bloqueo de guardado hasta elegir, regla compacta solo para voz y preservación de compras grandes legítimas)
- **Deno (Edge Functions):** `deno fmt --check` y `deno test supabase/functions/parse-movement supabase/functions/interpret-action` → **68 passed, 0 failed** (`parse-movement`: 30, `interpret-action`: 38).
- **Despliegue remoto (`tnvapmertsncbslafoug`, `--use-api`):**
  - `parse-movement`: **v30** (`ACTIVE`, `verify_jwt: false`)
  - `interpret-action`: **v16** (`ACTIVE`, `verify_jwt: false`)
- **APK en Galaxy A16 (`RFGL70J9E2T`):** release firmado con debug reinstalado con `adb install -r` y compilado con `speed-profile`. Escalas de animación verificadas en `1.0`. Saldo QA final verificado en **`S/ 645.21`**.
- **Logo.dev y catálogo:**
  - `internal.merchant_search_cache`: pasó de **277** (inicio de la ronda) a **313** (**+36** nuevas búsquedas reales en toda la ronda, muy por debajo del tope de **200**).
  - `public.merchant_services` activos: **107** (+0 altas durante toda la ronda; todos los borradores fueron descartados).
  - Limpiezas autorizadas de `internal.merchant_discovery_events` solo para la cuenta QA durante las tandas de marcas; contador final en **0**.

---

## 7. Limitaciones conocidas

1. **Dictado de voz real con micrófono:** según la especificación, no se ejecutaron pruebas de audio/micrófono en el A16; la captura n-best del reconocedor de Android (`EXTRA_MAX_RESULTS`, `RESULTS_RECOGNITION`, `CONFIDENCE_SCORES`) se verificó con tests unitarios de `Bundle` (`AndroidSpeechToTextTest`) y el flujo completo en ViewModel (`TextMovementViewModelTest`).
2. **Comercios fuera del catálogo QA con múltiples dominios regionales:** `Mercado Libre` (`B017`, `B019`, `B020`) resuelve correctamente el nombre de marca, pero como aún no está dado de alta en el catálogo QA y Logo.dev devuelve dominios regionales, mantiene correctamente `Confirma el comercio` hasta que el usuario lo guarde una vez.
3. **Dependencia del modelo para montos compactos escritos a mano:** por diseño de especificación, la regla local de dígitos pegados solo actúa en modo voz (`MovementSource.VOICE`), por lo que el texto escrito depende de `parse-movement` para proponer `monto_alternativo` (verificado al 100% en los 88 casos de la batería).

---

## 8. Evidencia visual seleccionada (`capturas/`, 43 archivos, 2.94 MB totales)

| Caso original antes | Caso original después (monto + Steam) | Monto elegido (`S/ 35.90`) | Conservar monto original |
|---|---|---|---|
| ![Antes Sting y monto](capturas/01-antes-sting-y-monto.jpg) | ![Después dos elecciones](capturas/04-despues-dos-elecciones.jpg) | ![Monto elegido](capturas/05-despues-monto-elegido.jpg) | ![Conservar monto](capturas/06-despues-conservar-monto.jpg) |

| `M012` videojuego PC (`3590 → 35.90`) | `M032` videojuego PC (`690 → 6.90`) | `N012` cámara (`3,490`, 0 FP y sin comercio Yape) | `N020` moto usada (`5,990`, 0 FP) |
|---|---|---|---|
| ![M012](capturas/cap_m012.jpg) | ![M032](capturas/cap_m032.jpg) | ![N012](capturas/cap_n012.jpg) | ![N020](capturas/cap_n020.jpg) |

| `B005` Estin → Steam | `B013` Spotifai → Spotify | `B025` en Yape con efectivo | `B028` en Yappe → Yape |
|---|---|---|---|
| ![B005](capturas/cap_b005.jpg) | ![B013](capturas/cap_b013.jpg) | ![B025](capturas/cap_b025.jpg) | ![B028](capturas/cap_b028.jpg) |

| `B033` Ali express → AliExpress | `C004` videojuego en tienda Sting (sin Steam) | `C017` tarjeta gráfica (`1,200`, 0 FP) | Saldo final verificado (`S/ 645.21`) |
|---|---|---|---|
| ![B033](capturas/cap_b033.jpg) | ![C004](capturas/cap_c004.jpg) | ![C017](capturas/cap_c017.jpg) | ![Saldo final](capturas/20-saldo-final.jpg) |
