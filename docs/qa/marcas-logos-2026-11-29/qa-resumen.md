# QA Marcas no registradas y logos — Diagnóstico, mejoras y validación en Galaxy A16 (2026-11-29)

- **Dispositivo:** Samsung Galaxy A16 (`RFGL70J9E2T`, APK release firmado y optimizado con `speed-profile`).
- **Base de partida:** `HEAD 38013abb` (`main`). Sin commits realizados en esta ronda.
- **Usuario QA:** `73471b41-70a6-40c2-a3af-f6bcccae7c6f`.
- **Saldo QA inicial y final:** **`S/ 645.21`** (verificado en Inicio tras anular/deshacer los 16 guardados de prueba).
- **Batería detallada:** [bateria.md](bateria.md) (48 marcas baseline + 179 frases post-fix = **227 ejecuciones en hardware real**, incluyendo **115 marcas distintas fuera del catálogo QA**).

---

## 1. Resumen ejecutivo (Antes vs. Después)

| Métrica | Antes (Baseline, 48 marcas nuevas) | Después — Mismas 48 marcas (Parte A) | Después — 115 marcas fuera de catálogo (A + B) | Después — 20 repeticiones ya guardadas (Parte F) |
|---|---:|---:|---:|---:|
| **Auto-selección de logo (sin pedir elección manual)** | **2.1%** (1/48) | **70.8%** (34/48) | **57.4%** (66/115) | **100.0%** (20/20) |
| **Tasa de elección manual (`Confirma el comercio`)** | **95.8%** (46/48) | **29.2%** (14/48) | **42.6%** (49/115) | **0.0%** (0/20) |
| **Logos visualmente correctos (sobre auto-seleccionados)** | 100% (1/1), pero **27.7%** (13/47) tenía empresa equivocada en #1 de Logo.dev | **100.0%** (34/34) | **98.5%** (65/66; 1 caso `Punto Azul` → `.com.co`) | **100.0%** (20/20) |
| **UI: «Interpretar» → nombre visible (p50 / p90)** | 5,478 ms / 5,562 ms | 5,432 ms / 8,008 ms | 5,451 ms / 7,977 ms | 5,315 ms / 5,442 ms |
| **UI: Nombre → logo listo `+logo` (p50 / p90)** | **2,714 ms / 2,750 ms** (1/40 en 0 ms) | **0 ms / 2,681 ms** (27/48 en 0 ms) | **0 ms / 2,698 ms** (72/115 en 0 ms) | **0 ms / 0 ms** (20/20 en 0 ms) |
| **Servidor `merchant-search POST` (p50 / p90)** | **1,624 ms / 2,532 ms** | **899 ms / 2,019 ms** (**−44.6%** p50) | **899 ms / 2,019 ms** | **0 llamadas** (catálogo local) |
| **Servidor IA `parse-movement` GET + POST (p50)** | 574 + 1,577 = 2,151 ms | 518 + 1,525 = 2,043 ms | 518 + 1,525 = 2,043 ms | — |
| **Descarga directa `img.logo.dev` (n=20, p50 / p90)** | 216 ms / 267 ms | 216 ms / 267 ms (con prefetch en Coil) | 216 ms / 267 ms (con prefetch en Coil) | Caché local / Storage |
| **Altas antes de guardar (descartes verificados en BD)** | **0** (en 48 descartes) | **0** (en 48 descartes) | **0** (en 163 revisiones + 16 descartes explícitos) | **0** |

> **Nota sobre tiempos de UI en A16:** las mediciones de pantalla en `uiautomator dump` tienen un paso de muestreo de ~2.5 s por volcado XML en el A16. Por eso se reportan tanto los tiempos percibidos en UI como los tiempos exactos al milisegundo medidos en `function_edge_logs` de Supabase (`parse-movement`, `merchant-search`) y la descarga directa de `img.logo.dev`. Gracias al arranque paralelo de `merchant-search` junto con la IA, en **62.6% (72/115)** de las marcas nuevas el logo ya estaba listo en **`0 ms`** al abrirse la pantalla «Revisa antes de guardar».

---

## 2. Hallazgos del diagnóstico baseline (antes de cambios)

1. **Elección manual en 95.8% de las marcas (46/48):** `TextMovementViewModel.lookupMerchant()` exigía `candidates.singleOrNull()`. Como Logo.dev (`limit=5`) devuelve entre 2 y 5 candidatos casi siempre (subdominios, sitios regionales o variantes como `figma.com` + `figma.cool` + `figma-gov.com`), incluso marcas inequívocas como `Figma`, `GitHub`, `Slack`, `Renzo Costa`, `Platanitos`, `Crisol`, `Caja Arequipa` y `Samsung` bloqueaban «Guardar» y exigían selección manual.
2. **27.7% (13/47) de posiciones #1 en Logo.dev correspondían a otra empresa:**
   - **Dominios extranjeros antes que `.pe`/`.com.pe`:** `Aruma` devolvía primero `aruma.com.au` (Australia) y segundo `aruma.pe`; `Footloose` devolvía `footlooseandfancy.com` antes que `footloose.pe` (#3); `Casaideas` devolvía `casaideas-mexico.mx` antes que `casaideas.com.pe` (#4).
   - **Homónimos peruanos ausentes del top-5 de Logo.dev:** `Maestro` devolvía 5 empresas tech extranjeras (`go-maestro.com`, `maestro.dev`, `maestro.io`) sin `maestro.com.pe`; `Cruz del Sur` devolvía `cruzdelsur.com` (Argentina) sin `cruzdelsur.com.pe`; `Ibero` devolvía `iberopuebla.mx` (México); `San Antonio` devolvía 5 organizaciones de Texas; `Tanta` devolvía `tanta.com` / `tanta.edu.eg`; `La Lucha` devolvía `laluchatx.com`; `Don Belisario` devolvía `belisario.it`; `Panchita` devolvía `lpg.com.py`.
3. **Latencia secuencial innecesaria (~3.99 s en servidor + RTT móvil):**
   - El cliente esperaba los ~2.15 s de `parse-movement` (GET + POST) antes de disparar `merchant-search` (+1.62 s secuenciales), aunque `LocalRuleParser` ya conocía el nombre provisional del comercio en <10 ms.
   - En `merchant-search/index.ts`, las llamadas `d.catalog(query)` → `merchant_search_cache_v1` → Logo.dev → `merchant_search_cache_v1` → `d.catalog("")` se ejecutaban de forma estrictamente secuencial (2 consultas PostgREST al catálogo por cada búsqueda).
   - No había caché en memoria en Android ni prefetch de la imagen preview en Coil.
4. **Resiliencia faltante al guardar:** `TextMovementViewModel.save()` envolvía `createPrivate()` en `try/catch`, pero **no** `discovery.add(choice.candidate)`: si fallaba el alta global por caída de red o 503 al pulsar «Guardar», abortaba todo el guardado del movimiento (`SAVE_FAILED`).
5. **UX de elección manual poco clara:** `MerchantDiscoveryPicker` mostraba solo el dominio (`iberopuebla.mx`, `aruma.com.au`), sin indicar país.

---

## 3. Cambios implementados (criterios generales, sin listas fijas de marcas)

### Precisión de logos y menos elecciones manuales
- **Ranking general (`MerchantCandidateRanker.kt`):**
  - Pondera coincidencia exacta de nombre normalizado (+50), sufijo peruano `Perú`/`PE` (+50 en `PEN`), sufijo corporativo (`SA`, `Electronics`, `Café`, +38), dominio exacto de marca (`sld == query`, +40), prioridad `.pe`/`.com.pe` en `PEN` (+36), penalización a ccTLDs lejanos (−12) y dominios satélite/novedad (`jobs`, `status`, `blog`, `.cool`, `.biz`, −15/−18), coherencia con categoría/rubro y desempate por orden de Logo.dev.
  - Auto-selecciona **solo** si el #1 tiene logo, coincidencia fuerte de nombre y dominio, puntaje ≥ 75 y margen claro ≥ 18 sobre el #2 (o clúster multi-región exacto de la misma multinacional). Si hay conflicto con el dominio sugerido por la IA o ambigüedad real, mantiene elección manual ordenada por relevancia.
- **Dominio sugerido opcional de la IA, validado siempre contra Logo.dev:**
  - `supabase/functions/_shared/movement-ai.ts` (`parse-movement` e `interpret-action`) agrega el campo opcional `dominio_sugerido` (host en minúsculas, validado por `cleanDomain`, omitido si no hay comercio).
  - `supabase/functions/merchant-search/index.ts` acepta `suggestedDomain` (verificando coincidencia de token con la consulta vía `cleanSuggestedDomain`), y si no figura en el top-5 inicial, lo verifica contra Logo.dev (`/v2/search?q=<dominio>`). **Nunca se usa ni fabrica un dominio sin verificación de Logo.dev.** Esto resolvió automáticamente homónimos críticos como `Maestro Perú` (`maestro.com.pe`), `Smart Fit Perú` (`smartfit.com.pe`) y `Cruz del Sur` (`cruzdelsur.com.pe`).
- **Dominio y país visibles en elecciones manuales (`MerchantDiscoveryPicker.kt` y `MerchantDiscoveryViewModel.kt`):** cada candidato muestra `dominio · País` (ej. `tanta.edu.eg · Egipto`, `tanta-security-service.de · Alemania`, `crisol.com.pe · Perú`, `figma.com · Global`) y el selector manual también aplica `MerchantCandidateRanker`.

### Velocidad
- **Búsqueda en paralelo con la IA (`TextMovementViewModel.kt`):** dentro de `onRequestingAi`, cuando `LocalRuleParser` ya identifica un comercio provisional, lanza `discovery.searchInternet(query)` en paralelo con `parse-movement`. Al responder la IA, si los candidatos prefetched ya completaron y no falta verificar otro `dominio_sugerido`, resuelve el logo en **`0 ms`** sin mostrar «Buscando logo».
- **Paralelismo en servidor (`supabase/functions/merchant-search/index.ts`):** ejecuta `d.catalog("", token)` en paralelo con la caché/Logo.dev en búsquedas de internet y filtra el catálogo en memoria, eliminando dos saltos secuenciales a PostgREST (**p50 bajó de 1,624 ms a 899 ms, −44.6%**).
- **Caché local reciente en Android (`MerchantDiscoveryRepositoryImpl.kt`):** caché LRU en memoria (máx. 100 entradas, TTL 15 min) aislada por `ownerId`, invalidada al cambiar de usuario o al ejecutar `add`/`createPrivate`.
- **Prefetch de imagen preview (`MerchantLogoPrefetcher.kt`):** encola en Coil el `logoUrl` del candidato ganador apenas termina el ranking.

### Alta solo al guardar y resiliencia ante fallos
- Revisión 100% en memoria (`DraftMerchantDiscovery.Selected`); descartar, cerrar o cambiar de cuenta nunca llama a `add` ni `createPrivate`.
- `TextMovementViewModel.save()` ahora envuelve `discovery.add(choice.candidate)` en `try/catch`: si falla el alta global al guardar, **el movimiento igual se guarda inmediatamente con texto provisional** y encola `MerchantPublishRetryWorker` (WorkManager con `NetworkType.CONNECTED` y backoff exponencial, sin cambios de esquema BD) para publicar el comercio y actualizar la clasificación vía `UpdateMovementClassification` al recuperar conexión.
- **Sin cambios de esquema de BD.**

---

## 4. Evidencia «Alta solo al guardar» (consultas Supabase)

| Momento de la prueba | `merchant_services` activos | `internal.merchant_catalog_audit` | `storage.objects` (`merchant-logos`) | `internal.merchant_search_cache` | Veredicto |
|---|---:|---:|---:|---:|---|
| Inicio (antes del baseline) | 91 | 18 | 128 | 132 | Punto base |
| Tras 48 interpretaciones + descartes baseline | **91 (+0)** | **18 (+0)** | **128 (+0)** | 179 (+47) | 0 altas antes de guardar |
| Tras 115 revisiones + descartes post-fix (Partes A + B) | **91 (+0)** | **18 (+0)** | **128 (+0)** | 273 (+94) | 0 altas antes de guardar |
| Tras 16 ciclos completos Guardar + Deshacer (Parte D) | **107 (+16)** | **34 (+16)** | **160 (+32 WebP)** | 277 (+4) | **16/16** comercios `USER_ADDED` (`logo_status=READY`, 2 archivos light+dark c/u) |
| Tras 16 descartes explícitos (Parte E) | **107 (+0)** | **34 (+0)** | **160 (+0)** | 277 (+0) | 0 altas al descartar |
| Tras 20 repeticiones de marcas ya guardadas (Parte F) | **107 (+0)** | **34 (+0)** | **160 (+0)** | 277 (+0) | **0 eventos `SEARCH`** en `merchant_discovery_events` |

Comercios globales creados únicamente al pulsar «Guardar» en Parte D (todos verificados con `is_system = true`, `catalog_origin = 'USER_ADDED'`, `logo_status = 'READY'` y 2 WebP en `merchant-logos`):
`Renzo Costa` (`renzocosta.com`), `Platanitos` (`platanitos.com`), `Crisol` (`crisol.com.pe`), `Caja Arequipa` (`cajaarequipa.pe`), `Caja Piura` (`cajapiura.pe`), `Mibanco` (`mibanco.com.pe`), `El Hornero` (`elhornero.com.pe`), `Villa Chicken` (`villachicken.com.pe`), `Aruma` (`aruma.pe`), `Footloose Perú` (`footloose.pe`), `Figma` (`figma.com`), `GitHub` (`github.com`), `Slack` (`slack.com`), `Duolingo` (`duolingo.com`), `Zara` (`zara.com`) y `Nintendo` (`nintendo.com`).

---

## 5. Presupuesto de créditos Logo.dev y registro de limpiezas QA

- **Búsquedas reales (sin caché) consumidas en toda la ronda:**
  - Nuevas entradas creadas en `internal.merchant_search_cache`: `277 − 132 =` **145 consultas primarias**.
  - Sondeos adicionales de `suggestedDomain` que no devolvieron coincidencia en Logo.dev (estimado a partir de eventos `SEARCH` no cacheados): ~**15–20 llamadas**.
  - **Total estimado de llamadas reales a Logo.dev:** **~160–165** (muy por debajo del tope de ~300). No se agotó cuota del proveedor en ningún momento.
- **Limpiezas autorizadas de `internal.merchant_discovery_events` (solo usuario QA `73471b41-70a6-40c2-a3af-f6bcccae7c6f`, sin tocar esquema ni otros usuarios):**

| # | Momento | `SEARCH` antes de borrar | `ADD` antes de borrar |
|---:|---|---:|---:|
| 1 | Antes de Baseline tanda 1 (cuota previa de rondas anteriores) | 123 (100 en 24h) | 7 (0 en 24h) |
| 2 | Tras Baseline B01–B08 (ajuste de strings de runner) | 8 | 0 |
| 3 | Tras Baseline B08–B23 | 15 | 0 |
| 4 | Tras Baseline B24–B38 | 15 | 0 |
| 5 | Tras Baseline B39–B48 | 10 | 0 |
| 6 | Tras Post-fix Parte A (A01–A16) | 20 | 0 |
| 7 | Tras Post-fix Parte A (A13–A24) | 18 | 0 |
| 8 | Tras Post-fix Parte A (A25–A36) | 15 | 0 |
| 9 | Tras Post-fix Parte A (A37–A48) | 19 | 0 |
| 10 | Tras Post-fix Parte B (N01–N11) | 18 | 0 |
| 11 | Tras Post-fix Parte B (N12–N22) | 14 | 0 |
| 12 | Tras Post-fix Parte B (N23–N34) | 17 | 0 |
| 13 | Tras Post-fix Parte B (N35–N46) | 12 | 0 |
| 14 | Tras Post-fix Parte B (N47–N57) | 15 | 0 |
| 15 | Tras Post-fix Parte B (N58–N67) | 20 | 0 |
| 16 | Tras Post-fix Parte C (H01–H12) | 14 | 0 |
| 17 | Tras Post-fix Parte D (S01–S08) | 11 | 7 |
| 18 | Tras Post-fix Parte D (S03, S09–S16) | 9 | 9 |
| 19 | Tras Post-fix Parte E (D01–D16, antes de Parte F) | 20 | 0 |
| — | **Después de Parte F (20 repeticiones de marcas guardadas)** | **0** | **0** |

---

## 6. Pruebas automatizadas y despliegues

- **Android (Gradle):** `./gradlew.bat :app:testDebugUnitTest :app:assembleDebug` → **BUILD SUCCESSFUL**, **2,536 tests** (**2,535 passed, 1 skipped, 0 failed**), incluyendo los nuevos suites `MerchantCandidateRankerTest`, pruebas de caché local por usuario en `MerchantDiscoveryRepositoryTest`, etiquetas de país en `MerchantPickerDiscoveryTest`, y prefetch paralelo + resiliencia ante fallo de `discovery.add` en `TextMovementViewModelTest`.
- **Deno (Edge Functions):** `deno fmt --check`, `deno check`, `deno lint` (0 errores en producción) y `deno test` → **81/81 passed** (`parse-movement`: 25, `interpret-action`: 37, `merchant-search`: 19).
- **Despliegue remoto (`tnvapmertsncbslafoug`, `--use-api`):** desplegadas las 3 Edge Functions modificadas (`parse-movement`, `interpret-action` con `--no-verify-jwt`, `merchant-search` con `verify_jwt = true`).
- **Dispositivo restaurado:** modo avión `0`, auto-rotación `1`, escalas de animación `1.0`, saldo final **`S/ 645.21`**.

---

## 7. Evidencia visual (Antes vs. Después y auditoría completa de 66 logos)

### Comparativa Antes vs. Después (elección manual y homónimos resueltos)
| Antes (Baseline) | Después (Post-fix) |
|---|---|
| ![Renzo Costa antes](capturas/antes_B10_renzo_costa_manual.jpg) | ![Renzo Costa después](capturas/despues_A10_renzo_costa_auto.jpg) |
| ![Maestro antes](capturas/antes_B16_maestro_homonimo.jpg) | ![Maestro Perú después](capturas/despues_A16_maestro_peru_auto.jpg) |
| ![Figma antes](capturas/antes_B27_figma_manual.jpg) | ![Figma después](capturas/despues_A27_figma_auto.jpg) |
| ![Crisol antes](capturas/antes_B13_crisol_manual.jpg) | ![Aruma Perú después](capturas/despues_A15_aruma_peru_auto.jpg) |

### Marcas peruanas, país en elección manual, typos, guardado y saldo final
| Elección manual con país (`Tanta`) | Tienda peruana (`Phantom Perú`) | Cajas / Bancos / Uni (`PUCP`) | Typo corregido (`Platanitoz`) |
|---|---|---|---|
| ![Tanta país](capturas/despues_A05_tanta_pais_choices.jpg) | ![Phantom Perú](capturas/despues_N19_phantom_peru_auto.jpg) | ![PUCP](capturas/despues_N32_pucp_auto.jpg) | ![Platanitoz](capturas/despues_H09_platanitoz_typo_auto.jpg) |

| `Casaideas Perú` | `Smart Fit Perú` | `Cruz del Sur` | `Caja Huancayo` |
|---|---|---|---|
| ![Casaideas](capturas/despues_A17_casaideas_peru_auto.jpg) | ![Smart Fit](capturas/despues_A18_smart_fit_peru_auto.jpg) | ![Cruz del Sur](capturas/despues_A25_cruz_del_sur_auto.jpg) | ![Caja Huancayo](capturas/despues_N26_caja_huancayo_auto.jpg) |

| `Footloose Perú` | `Ripley Perú` | Guardado + Deshacer (`S01`) | Saldo final verificado (`S/ 645.21`) |
|---|---|---|---|
| ![Footloose](capturas/despues_A12_footloose_peru_auto.jpg) | ![Ripley](capturas/despues_H06_ripley_peru_auto.jpg) | ![Guardado](capturas/despues_S01_guardado_deshacer.jpg) | ![Home final](capturas/home_saldo_final_645_21.jpg) |

### Auditoría visual de los 66 logos auto-seleccionados (Partes A + B)
- **Hoja 1 (33/33 correctos — 100%):** ![Auditoría hoja 1](capturas/auditoria_logos_sheet_1.jpg)
- **Hoja 2 (32/33 correctos — 97.0%; 1 homónimo regional `Punto Azul`):** ![Auditoría hoja 2](capturas/auditoria_logos_sheet_2.jpg)

---

## 8. Limitaciones observadas

1. **Cobertura de Logo.dev para pymes locales peruanas:** comercios pequeños sin dominio indexado en Logo.dev (p. ej. `Don Belisario`, `La Lucha`, `Pastelería San Antonio`, `La Bistecca`, `Panchita`, `Las Canastas`, `Hikari`, `Corralito`, `Canta Rana`, `Boticas Perú`) requieren confirmación manual o creación como comercio privado («Solo para mí»). El ranking protege correctamente contra auto-seleccionar homónimos extranjeros en esos casos.
2. **Un homónimo regional LATAM (`N05 Punto Azul` — 1/66 = 1.5%):** al no estar indexado `puntoazulrestaurante.com` en Logo.dev y ser `.com.co` un dominio LATAM neutro frente a un segundo candidato corporativo (`PUNTO AZUL LTDA`), el ranker auto-seleccionó `puntoazul.com.co`. Podría endurecerse en una iteración futura pidiendo confirmación cuando la moneda es `PEN` y el único match exacto es un ccTLD de otro país LATAM sin respaldo de `dominio_sugerido`.
3. **Logos monocromáticos blancos en vista clara (`Discord`):** Logo.dev entrega una marca blanca sobre fondo transparente para `discord.com` en su URL de vista previa por defecto, por lo que sobre fondo circular blanco luce casi invisible antes de sincronizarse (en modo oscuro sí contrasta).
4. **Doble consumo de cuota `SEARCH` en casos con `dominio_sugerido` no presente en prefetch:** cuando el prefetch paralelo consulta `q=<marca>` y luego la IA devuelve un `dominio_sugerido` ausente de esos 5 resultados, se emite una segunda llamada `merchant-search` con `suggestedDomain` (lo que consume 2 eventos en `internal.merchant_discovery_quota`, aunque solo 1 búsqueda adicional en Logo.dev y queda fusionado en `merchant_search_cache` para llamadas futuras).
