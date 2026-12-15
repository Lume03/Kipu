# Auditoría Kipu — 2026-12-15

Commit auditado: `0e74fbd6` (`main`). Solo lectura: no se cambió código.
Capturas: [`capturas/`](capturas/) — `a16-*` (Samsung A16, cuenta QA) y `emu-*` (emulador Pixel_10, cuenta Free).

## Resumen en 30 segundos

- **~125 hallazgos brutos → 93 bugs confirmados + 27 mejoras de código**, después de contrastar cada uno contra el código. Se descartaron 9 falsos positivos y quedaron 15 dudosos (necesitan una prueba en ejecución).
- **Ningún bug crítico.** Hay **6 de severidad alta**: 4 en movimientos y cuentas, 1 en sesión y 1 en tarjetas de transporte. Todos son reales, pero ocurren en escenarios concretos (offline, dos dispositivos o servidor caído).
- **El patrón que más se repite:** cuando el servidor rechaza una operación, la app **no siempre deshace todo lo que hizo de forma optimista**. Quedan movimientos "fantasma", filas de conflicto colgadas o un feed bloqueado. Arreglar **un solo punto** (`LocalRejectionCompensator`) corrige 8 lugares a la vez.
- **Lo visual:** la app se ve limpia y consistente en colores y tipografía. Los problemas son de **jerarquía y navegación**: sheets apilados, avisos que compiten, el candado con tres significados distintos y formularios largos metidos en sheets.

### Cómo se hizo

| Fase | Quién | Qué |
|---|---|---|
| 1. Revisión por módulos | 12 revisores (Sol, Neon, Terra, Hydrogen xhigh/medium, Luna) + 2 completaron lo que otros dejaron a medias | 125 hallazgos |
| 1b. Pantallas | 2 testers (Sol) en el A16 y el emulador | 123 capturas, 25 propuestas visuales |
| 2. Contraste | 4 verificadores Sonnet (Astra se quedó sin créditos al empezar; se aplicó tu regla de pasar a Claude) | Cada hallazgo trazado en el código: confirmado, falso o dudoso; severidades recalibradas |
| 3. Revisión final | Yo (Opus) | Comprobé los hallazgos de severidad alta, miré las capturas y escribí este informe |

**Fiabilidad por revisor** (cuántos hallazgos se sostuvieron): `r04b` deudas 14/14 · `r01` movimientos 8/8 · `r10` core 6/6 · `r05` 5/5 · `r09b` 9/11 · `r06` asistente 15/20 (3 falsos) · `r12` Supabase 12/16. Los revisores Luna (`r07`, `r08`, `r11`) acertaron, pero encontraron poco. Casi todos **exageraron la severidad un nivel**; aquí ya está corregida.

---

## 1. Bugs confirmados — severidad ALTA

| ID | Qué pasa | Escenario | Dónde | Arreglo |
|---|---|---|---|---|
| **A-03** | Un movimiento registrado offline en una cuenta **también creada offline** se rechaza para siempre como `ACCOUNT_NOT_FOUND` y se revierte | Sin conexión: creas una cuenta, registras un gasto en ella y vuelves la conexión. Si el worker de movimientos corre antes que el de cuentas, el gasto se pierde. | `feature/movements/data/sync` + orden de los workers | Hacer que el worker de movimientos espere a que la cuenta de destino esté sincronizada (dependencia de outbox), en vez de mandar el gasto antes |
| **A-04** | Una diferencia válida en el reparto FIFO de un pago de tarjeta entre dos dispositivos **bloquea todo el feed de movimientos** | Dos teléfonos con datos desfasados pagan la misma tarjeta | `MovementHydration` (pago de tarjeta) | Aceptar el reparto del servidor como fuente de verdad, o saltar solo esa transacción (mismo patrón de `skipped_remote_sequence` ya usado en deudas) |
| **A-01** | La **TEA personal** que escribes al crear una tarjeta de crédito **se borra** en la primera sincronización | `register_card_v1` no envía la TEA y el feed la sobrescribe con `null`. Depende del orden de llegada (marcado como carrera; prueba en el dispositivo pendiente) | `accounts/data` + RPC `register_card_v1` | Enviar la TEA al registrar, o encolar `SET_PERSONAL_TEA` justo después del registro |
| **A-02** | "Pagar pasaje" de la tarjeta de transporte **no hace nada la segunda vez** | `resetForm()` deja `isLoadingCategories = true` y el siguiente prepare espera indefinidamente | `QuickMovementViewModel.kt` (~755, 1172) | Reiniciar el flag al terminar la carga, o no esperar categorías en ese flujo |
| **C-01** | Si Supabase Auth devuelve un **error 5xx** al arrancar o al revalidar, **se borra la sesión** del usuario | Una caída del servicio de autenticación cierra la sesión de todos los que abren la app en ese momento | `SupabaseAuthRepository.kt:314-317, 392-402` | Tratar también los 5xx (y `RestException` con estado ≥ 500) como fallo pasajero. Lo verifiqué: `isTransportFailure` solo acepta IO y timeouts |
| **A-08**¹ | Tarjeta BCP Visa en dólares (tarjeta "compañera"): si falla la principal, entra en un **bucle de reintentos**; si se descarta, queda una sincronización huérfana | Fallo de red al registrar una tarjeta en dos monedas | `accounts/data` (outbox de la tarjeta compañera) | Ligar la compañera al resultado de la principal |

¹ El verificador la bajó a severidad media; la incluyo aquí porque el bucle de reintentos consume batería y datos.

## 2. Bugs confirmados — severidad MEDIA (los más relevantes)

**Rechazos que no se deshacen bien** (raíz común, un solo lote de arreglo):
- **B-01 / NEW-2:** si se rechaza o descarta una operación de deuda, sus movimientos de dinero quedan como **registrados** ("fantasmas" en la cuenta). La raíz está en `LocalRejectionCompensator`, que tiene **8 llamadores** (deudas, metas y tarjetas).
- **A-05:** al descartar una propuesta de conflicto se queda el monto local equivocado.
- **A-09:** un reembolso rechazado no se puede descartar desde "Recuperar sincronización".
- **A-10:** las ediciones de los ítems de un recibo quedan sueltas cuando se rechaza la revisión del movimiento al que pertenecen.
- **A-11:** después de rehacer un conflicto con éxito, su fila sigue apareciendo en "Recuperar sincronización".
- **A-12:** un pago de tarjeta rechazado sigue impidiendo borrar la compra.
- **C-02:** "Reintentar" en una meta que espera sesión siempre falla.
- **C-03:** el aviso de "cambios sin sincronizar" al cerrar sesión ignora casi todas las colas, porque ningún módulo registra un `PendingChangesSource`. **Puedes cerrar sesión y perder cambios sin que la app te avise.**
- **C-04:** el plan elegido no se vuelve a enviar después de recuperar la sesión.

**Montos mostrados mal:**
- **B-02 / B-03:** el detalle y el cronograma de una deuda muestran el monto original en las cuotas pagadas en parte, y cuentan las cuotas canceladas como pendientes. Un préstamo cerrado puede mostrar saldo por pagar.
- **D-01:** el calendario muestra solo el capital de las cuotas, sin intereses.
- **A-16:** el total del inicio suma el saldo de la tarjeta de transporte, pero el desglose Banco/Efectivo no lo incluye, así que los números no cuadran.
- **A-18:** todos los movimientos de tarjeta muestran la etiqueta "1 cuota".
- **A-17:** el filtro "Ciclo actual" ignora cómo está configurado el día de cierre de la tarjeta.
- **A-13:** el detalle de una tarjeta archivada siempre dice "Sin datos del resumen".
- **B-06:** en "Próximos vencimientos", los cobros aparecen como "POR PAGAR".

**Privacidad ("ocultar saldos" no oculta todo):**
- **B-04:** en "Próximos vencimientos", el lector de pantalla dice los montos aunque estén ocultos.
- **A-14:** el diálogo de pagar la tarjeta muestra la deuda exacta en el campo de monto.
- **C-12:** se ven montos en el aviso de captura guardada, en los productos de Camayoc y en el sheet de evidencia.

**Formularios y captura:**
- **A-07:** la app **se cierra** al editar una cuenta cuyo alias tiene 3 o 4 dígitos y cambiar los dígitos de la tarjeta de débito.
- **A-15:** cambiar la red de la tarjeta de débito vinculada no se guarda, pero la app dice que sí.
- **B-05:** al pagar una cuota de un préstamo fijo, el monto queda limitado al valor de la cuota aunque lo edites.
- **C-05 / C-09:**
  - Al editar el perfil se reenvían todos los campos, así que puedes pisar el cambio que hizo otro dispositivo.
  - Si un cambio de perfil falla de forma permanente, bloquea todas las ediciones siguientes.
- **C-06:** el detector de montos en las notificaciones une dos números separados por un espacio ("S/ 10 50" se lee como 1050).
- **C-07:** el texto del consentimiento de captura contradice lo que hace la app con la recuperación de las últimas 24 horas y con el registro automático de ingresos.
- **C-10:** si tu nombre de perfil es una sola palabra, los pagos a terceros se marcan como transferencias propias.
- **C-11:** si el primer mensaje al asistente falla, el error no se muestra.
- **C-08:** en el onboarding, si una parte falló, los cambios a los pasos ya aplicados se ignoran sin avisar.

**Servidor (Supabase):**
- **D-02:** `update_movement_classification_v1`, una RPC antigua que sigue habilitada, no valida que la categoría o el comercio sean del usuario. Para aprovecharlo hay que conocer un UUID ajeno. **Arreglo:** revocarla o validar la propiedad.
- **D-03:** si falla el *acknowledge* de una compra de Google Play, igual se devuelve como completada y no se reintenta. **Riesgo:** Google reembolsa solo a los 3 días.
- **D-04:** la función `plans` trata cualquier error 4xx como temporal, y la app reintenta para siempre.

## 3. Bugs de severidad BAJA (resumen)

Son unos 46, y están en los informes de contraste (A-19 a A-26, B-07 a B-17, C-13 a C-29, D-05 a D-14). Por grupos:
- **Zona horaria** (A-21, A-22, B-07, B-08, C-29): mezcla de la hora del dispositivo con la de Lima; solo afecta si viajas o tienes otra zona configurada.
- **Montos y textos** (A-19, C-18, B-09, C-14): códigos "PEN" en vez de "S/", recibos sin separador de miles, deudas que no aceptan "50." y "sin interés" fijo en las cuotas.
- **Robustez** (C-16, C-23, C-24): un `commit()` de preferencias puede cerrar la app, la pantalla de arranque deja pasar toques y el PIN se calcula en el hilo principal.
- **Servidor** (D-06 a D-14): Play RTDN tipo 20, protección de escritura en las tablas nuevas durante la eliminación de cuenta, *hardening* de JWKS y `auth-access`.

## 4. Dudosos: se deciden con una prueba en ejecución

| ID | Qué hay que comprobar |
|---|---|
| D-C1 | Si algún producto de Play tiene **más de un plan base activo** en `billing_products`. En ese caso, ignorar `base_plan_id` pasa a ser un bug de **severidad alta**. Hay que consultarlo en la base remota (la conexión a Supabase estaba en mantenimiento durante la auditoría). |
| C-06 (A) | La pérdida de la TEA (A-01) depende del orden: crear una tarjeta con TEA en el dispositivo y ver si sobrevive a la sincronización. |
| B-25 | Recordatorio de deuda marcado como entregado antes de que exista la notificación. |
| A-24 / C-02 (A) | **Decisión de producto:** ¿las compras importadas de estados de cuenta históricos deben aparecer en la lista de la tarjeta? |
| Resto | Descritos en la sección C de cada informe de contraste. |

---

## 5. Mejoras visuales

Criterio: primero lo que confunde o hace perder tiempo, después el ruido visual y al final el pulido.

### 5.1 El candado significa tres cosas distintas — ALTA
![Planificación con candado](capturas/emu-10-budgets.png) ![Recurrencia](capturas/emu-65-recurrence-form.png) ![Análisis](capturas/emu-18-analysis-destination.png)

- **Problema:** el mismo ícono 🔒 significa "Premium" (en "Filtros 🔒" de Análisis), reemplaza al botón **+** central en Planificación con la cuenta Free (el botón principal de la app pasa a ser un candado amarillo) y marca "Monto fijo" en el formulario de recurrencias.
- **Propuesta:** reservar el candado **solo** para lo que exige Premium. En el botón central, mantener el **+** y mostrar el límite del plan dentro del menú, cuando se elige una opción bloqueada. Para "Monto fijo", usar un ícono de "monto exacto" (por ejemplo `Icons.Outlined.Pin` o `Payments`).
- **Por qué es mejor:** un ícono, un significado. Hoy un usuario Free ve el botón principal de la app como "bloqueado" aunque la mayoría de las acciones siguen disponibles.

### 5.2 Sheets apilados para elegir categoría y cuenta — ALTA
![Categoría sobre el formulario](capturas/a16-17-category-picker.png)

- **Problema:** se ven **dos asas de arrastre**: el selector de categoría (52 categorías, cada una con su tarjeta con borde, el texto "6 Subc" y una flecha) se abre como un sheet encima del sheet del formulario. Con Atrás no queda claro a cuál vuelves, y la lista larga tiene poco espacio.
- **Propuesta:** abrir el selector de categoría **a pantalla completa**, con la búsqueda fija arriba y una lista plana con divisores en vez de tarjetas con borde. Cambiar "6 Subc" por "6 subcategorías" o quitarlo, porque la flecha ya indica que se expande. Hacer lo mismo con el comercio en las recurrencias.
- **Por qué es mejor:** un solo nivel de profundidad, más filas visibles a la vez y menos bordes que leer.

### 5.3 Formularios largos dentro de un sheet (recurrencias, detalle del movimiento) — MEDIA
![Nueva suscripción](capturas/emu-65-recurrence-form.png) ![Detalle del movimiento](capturas/a16-12-movement-detail.png)

- **Problema:**
  - "Nueva suscripción" ocupa casi toda la altura, abre 6 selectores encima y deja **Guardar debajo del pliegue**, después del aviso de permisos.
  - El detalle del movimiento tiene **tarjetas dentro de tarjetas** (el cuadro "Comprobante" va dentro de la tarjeta principal), dos etiquetas de estado, y un botón grande "Registrar pago recurrente" que compite con Anular y Editar.
  - Cada fila del formulario de recurrencias usa un color de ícono distinto (verde, amarillo, azul, verde, amarillo): parece un arcoíris sin significado.
- **Propuesta:**
  - Recurrencias como **pantalla completa**, con Guardar fijo abajo y el aviso de notificaciones como una línea pequeña dentro de "Recordatorio".
  - Detalle del movimiento como pantalla completa, con las acciones secundarias ("pago recurrente", "historial") en un menú ⋮.
  - Íconos de fila en un **solo tono** (el gris del sistema); el color queda para el estado.
- **Por qué es mejor:** la acción principal siempre está a la vista, Atrás hace lo que esperas y baja la carga visual.

### 5.4 Avisos que compiten en "Mi dinero" — MEDIA
![Mi dinero](capturas/a16-01-dinero.png)

- **Problema:** dos avisos amarillos casi iguales ("Uso de crédito: 50%" y "80%") ocupan la mitad de la pantalla **aunque no hay tarjetas de crédito activas**, y la bandeja de notificaciones dice que no hay alertas. Además, en esa posición del scroll la cabecera fija tapa la etiqueta del saldo y el ojo de privacidad (bug visual).
- **Propuesta:** mostrar como máximo **una** alerta por tarjeta activa, la más reciente, con el nombre de la tarjeta, y mandar las antiguas a la bandeja. Ajustar el área de scroll para que empiece debajo de la cabecera fija.
- **Por qué es mejor:** el inicio debe responder "¿cuánto tengo?" en 2 segundos. Hoy lo primero que ves son dos alertas viejas.

### 5.5 Camayoc sin consentimiento parece listo para escribir — MEDIA
![Camayoc](capturas/emu-27-camayoc.png)

- **Problema:** hay 4 sugerencias y una caja de texto activa, pero un aviso amarillo abajo dice que no puedes enviar mensajes, y ese aviso tapa la cuarta sugerencia.
- **Propuesta:** si falta el consentimiento, mostrar **primero** una tarjeta que explique qué se autoriza y un botón "Activar Camayoc", y desactivar visualmente la caja de texto y las sugerencias. Usar el mismo nombre en Ajustes ("Asistente Camayoc", no "Interpretar frases con IA").
- **Por qué es mejor:** el usuario no escribe algo que luego no puede enviar.

### 5.6 Nombres cortados y letra grande — MEDIA
![Presupuestos](capturas/emu-10-budgets.png)

- **Problema:** "QA_UX_Integratio…" se corta incluso con el tamaño de letra normal, porque la etiqueta "Mensual" y el menú ⋮ le quitan espacio. Con letra al 130%, el total de Análisis se parte en "S/" y "1,000.00" y la barra inferior pierde sus etiquetas.
- **Propuesta:** permitir el título en 2 líneas y mover "Mensual" junto a "Quedan 17 días". En el donut, si el monto no entra, ponerlo como encabezado encima del gráfico.
- **Por qué es mejor:** se respeta la accesibilidad sin perder información.

### 5.7 Otros (detalle en `v13.md` y `v14.md`)

| Prioridad | Pantalla | Propuesta |
|---|---|---|
| MEDIA | Datos y privacidad | Exportar CSV/JSON muestra el aviso de **restaurar** ("La restauración recupera…"). Usar textos propios para "Exportar" y "Restaurar" ([emu-31](capturas/emu-31-export-csv.png)). |
| MEDIA | Filtros (Free) | Cinco filtros con candado y un aviso Premium dominan el sheet. Mostrar primero los 2 filtros disponibles y agrupar los Premium en una sola fila plegada ([a16-05](capturas/a16-05-filters.png)). |
| MEDIA | Botón + central | "Registrar manualmente" aparece debajo de dos descripciones largas del asistente. Ponerlo primero ([a16-15](capturas/a16-15-central-create.png)). |
| MEDIA | Recurrencias | Se crean desde Planificación, pero se gestionan en Ajustes. Agregar "Pagos recurrentes" en Planificación. |
| MEDIA | Captura | La bandeja vacía dice "Todo al día" aunque la captura está **desactivada** ([emu-43](capturas/emu-43-capture-inbox.png)). |
| MEDIA | Planes | Con la cuenta Free, "Elegir plan" abre en Premium anual y "Lifetime" está en inglés: usar "De por vida" y marcar "Plan actual" ([emu-60](capturas/emu-60-plan-picker.png)). |
| MEDIA | Categorías | Las etiquetas "Predeterminada" y "No consume cupo" se repiten en casi todas las filas; mostrarlas solo en las excepciones. TalkBack lee "music_note" ([emu-51](capturas/emu-51-categories.png)). |
| BAJA | Fechas | Tres formatos: "15 Dic. 2026", "15 dic" y "5 de nov. de 2026, 04:39 p. m.". Usar `KipuDateFormat` en todas partes. |
| BAJA | Calendario | Un evento dice "Compra con tarjeta **?** Cuota 1/3": un "·" que se rompió por la codificación ([emu-75](capturas/emu-75-calendar-day.png)). |
| BAJA | Widgets | El selector muestra el mismo logo para todos los widgets; mostrar una vista previa real. |

### Lo que ya está bien (no tocar)
- Números grandes y legibles, buen contraste y una paleta verde sobria y coherente.
- Los avisos "esto no mueve dinero" en metas y presupuestos.
- Las confirmaciones de anular y archivar muestran la consecuencia antes de confirmar.
- La configuración del PIN: pasos numerados, teclado grande y cancelar explícito.
- Los estados vacíos sin falsa urgencia, y la búsqueda en los selectores.

---

## 6. Mejoras de código (por valor y esfuerzo)

| # | Mejora | Valor |
|---|---|---|
| 1 | **Arreglar `LocalRejectionCompensator`** para que también neutralice los `financial_movements` y agregar tests. Corrige B-01 y similares en 8 llamadores. | Alto, esfuerzo medio |
| 2 | **Registrar un `PendingChangesSource` por módulo** (C-03). Sin esto, el aviso de cambios sin sincronizar no sirve. | Alto, esfuerzo medio |
| 3 | Tests que faltan: `DebtListViewModel`, `DebtEditViewModel`, `DebtSettlementViewModel`, `DebtDetailViewModel`, `DebtChangeFeedApplier`, el worker de presupuestos con 401, el listener de captura y `CaptureMergeViewModel`. | Alto |
| 4 | Reemplazar `DebtAmountParser` y el parser de ítems de movimiento (A-06) por `MoneyInputParser`. | Medio, esfuerzo bajo |
| 5 | Una sola constante `LIMA_BUSINESS_ZONE` en vez de 7 `ZoneId.of("America/Lima")`, y una sola fecha "hoy" de negocio. | Medio, esfuerzo bajo |
| 6 | Reutilizar `VerifiedPlanAccess` en vez de dos copias de `hasVerifiedPremium` (B-18), y `CategoryItem.toCategoryOption` en el editor (A-B01). | Bajo, esfuerzo bajo |
| 7 | `KipuConfirmSheet` → `KipuBottomSheet` y `debounce` en la búsqueda de comercios (hoy se hace una consulta a Room por tecla). | Bajo |
| 8 | Rendimiento: N+1 en el dashboard (un flow por cuenta), en los recordatorios de deuda, en la importación de estados de cuenta (recorre todo el historial por línea) y en los widgets (lectura en serie con 12 s de timeout). | Medio con muchos datos |
| 9 | Código muerto: `observeCardDebt`, `clearCategory/MerchantClassification`, `ReceiptCandidateDao.all/findReference`, `financialApi`/`MAX_PAGES_PER_RUN` en deudas y `nextVersion()` en `merchant-logo-sync`. | Bajo, limpieza |
| 10 | Dividir los archivos gigantes: `OfflineFirstFinancialInstrumentsRepository.kt` (2367 líneas), `AccountDetailScreen.kt` (2937) y `GoalFormScreen` (409 líneas en una función). | Bajo ahora, alto a futuro |
| 11 | Supabase: helpers comunes en `_shared` (`sha256Hex`, `isRecord` y `constantTimeEquals` copiados en 8 funciones), un lock por usuario en vez de global para la cuota de IA, y `purge_account_data` como helper. | Bajo |

---

## 7. Plan de arreglo propuesto (por lotes)

| Lote | Contenido | Riesgo | Notas |
|---|---|---|---|
| **1 · Rechazos y recuperación** | Mejora 1 + B-01, A-05, A-09 a A-12, C-02, C-03 (mejora 2), C-04 | Alto (sincronización) | Un writer con tests de Room y un verificador independiente |
| **2 · Movimientos y cuentas (alta)** | A-01, A-02, A-03, A-04, A-07, A-08, A-15 | Alto | Requiere prueba en el dispositivo para A-01 y A-03 |
| **3 · Sesión** | C-01 (5xx), C-05, C-09, C-16 | Alto (auth) | Commit propio, con verificador |
| **4 · Montos y privacidad** | B-02, B-03, D-01, A-16, A-18, B-04, A-14, C-12, B-06 | Medio | Se puede hacer en paralelo con el lote 3 |
| **5 · Servidor** | D-02 (revocar la RPC), D-03, D-04, D-09 (sumar a la migración pendiente), D-08 | Alto (producción) | Migración y funciones: probar en Docker, aplicarlas al remoto solo con tu visto bueno |
| **6 · UX visual** | 5.1 candado, 5.2 selector a pantalla completa, 5.3 recurrencias y detalle a pantalla completa, 5.4 avisos, 5.5 Camayoc, 5.6 textos largos y el resto de 5.7 | Medio | Implementación visual (Opus) con capturas de antes y después |
| **7 · Limpieza** | Mejoras 4 a 11 y los bugs de severidad baja | Bajo | Al final |

**Decisiones que necesito de ti antes de esos lotes:**
1. ¿Las compras de estados de cuenta históricos deben aparecer en la lista de la tarjeta (A-24)?
2. El botón **+** para usuarios Free: ¿mantener el **+** y avisar del límite dentro del menú? (Es lo que recomiendo.)
3. ¿Revocar del todo `update_movement_classification_v1`, o mantenerla y validar la propiedad? (Recomiendo revocarla si la app ya no la usa.)

## Anexos
Informes completos en `%TEMP%/kipu-audit/` (fuera del repo):
- **Revisión por módulos:** `r01`–`r12`, más `r04b` y `r09b`.
- **Pantallas:** `v13` (A16) y `v14` (emulador).
- **Contraste:** `contrast-A` a `contrast-D`, con la ruta y línea, el escenario y el test sugerido de cada hallazgo.

**Cobertura que faltó:**
- En el A16 no se revisaron deudas, notas de voz, modo oscuro ni letra grande: el teléfono pedía autorizar la depuración USB.
- La cuenta Free no deja revisar con datos los recibos, la captura, el historial de Análisis ni el chat con la IA activa.
