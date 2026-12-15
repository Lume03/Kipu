# Revisión de cambios — ronda de correcciones 2026-12-11 a 2026-12-15

Rama `main`, commits `caff2263` a `1bb005ad` (13 commits, **sin push**). 231 archivos, +7082 / −1313 líneas.
Suite JVM: 2800 tests, 0 fallos tras la corrección final (ver "Verificación").
Prueba en teléfono: Samsung A16 (SM-A165M), cuenta QA, build debug `17e5b8bc`. Las capturas están en [`capturas/`](capturas/).

Cómo leer este documento: cada sección dice **qué cambió**, **por qué es mejor** y, cuando aplica, **qué componente se reutilizó**. Las capturas están enlazadas al lado del punto que prueban.

---

## 1. Decisiones tomadas (delegadas por el dueño el 2026-12-15)

| Tema | Decisión | Motivo |
|---|---|---|
| Símbolo del dólar | **"$"** en toda la app (antes convivían "$", "US$" y "USD") | Es lo que ya usaba el componente compartido `MoneyText` y la mayoría de pantallas; cambiar 6 sitios cuesta menos que cambiar 15 y deja una sola fuente. |
| Uso al 100% | 80–100% = **"Uso alto"**; más de 100% = **"Excedido"** | Gastar exactamente el presupuesto no es excederlo. Antes `UsageLevel` decía excedido con ≥100 y presupuestos con ≥10000 bps: dos reglas distintas. |
| Septiembre abreviado | **"set."** (formato de Java para es-PE) | Es la abreviatura estándar en Perú; antes había "set.", "Set" y "sep" según la pantalla. |
| Montos como "50.000" | **Se rechazan** por ambiguos | "1,000" o "50.000" pueden ser mil o cincuenta mil. Rechazar es más seguro que guardar un monto equivocado. "50." sí se acepta como 50.00. |
| Migración SQL | **Escrita y probada en local, no aplicada al remoto** | Es un cambio en producción difícil de revertir; queda para que lo decidas tú. |

---

## 2. Errores confirmados de la revisión inicial — `caff2263` (+ tests `33b97337`)

| # | Qué fallaba | Qué se cambió | Por qué es mejor |
|---|---|---|---|
| 1 | Los conflictos de sincronización de movimientos nunca se mostraban (`MovementEditorViewModel` filtraba `"PENDING"` y el worker escribe `"UNRESOLVED"`). | Filtra por `"UNRESOLVED"`. | El usuario ve el conflicto y puede resolverlo. |
| 2 | Captura: el emparejamiento manual de transferencias podía unir cuentas o montos distintos a los elegidos. | La condición exige la cuenta, el monto y la moneda elegidos. | No se empareja algo que el usuario no eligió. |
| 3 | Un reembolso histórico de estado de cuenta sin compra enlazada daba 409 y bloqueaba la sincronización de la tarjeta. | El 409 solo aplica a reembolsos no históricos. | La tarjeta sigue sincronizando. |
| 4 | Biometría en Android < 11 sin huella: `DEVICE_CREDENTIAL` solo hacía fallar el diálogo. | Usa `BIOMETRIC_WEAK or DEVICE_CREDENTIAL`. | No falla en teléfonos antiguos. |
| 5 | La primera cuota de una deuda quedaba un día antes (zona horaria). | Conversión con `ZoneOffset.UTC`. | La fecha elegida es la guardada ([33](capturas/33-debt-schedule-picker.png) → [34](capturas/34-debt-schedule-result.png)). |
| 6 | Los errores de sincronización de presupuestos nunca aparecían (se buscaba el estado `'FAILED'`, que nadie escribe). | Busca `FAILED_PERMANENT`, `CONFLICT` y `WAITING_FOR_AUTH`. | Se muestran. |
| 7 | Al reintentar un conflicto de metas, los comandos dependientes quedaban `BLOCKED` para siempre. | `retryConflicts` reinicia también los `BLOCKED`; `GoalConflictResolver` comparte `relatedCommands` entre reintentar y descartar. | No quedan metas trabadas; una sola función en vez de dos copias. |
| 8 | Las recurrencias personalizadas por **día** se rechazaban, aunque era la opción por defecto. | El hash del cliente usa el mismo valor que el servidor. | Se pueden crear ([45](capturas/45-recurrence-custom-days.png), [47](capturas/47-recurrence-saved.png)). |
| 9 | Al borrar una deuda sus recordatorios seguían sonando. | El reconciliador cancela los recordatorios de deudas que ya no existen. | No hay avisos fantasma. |

## 3. Seguridad y sesión — `09ee7473`, `7651b691`

- **PIN:** el bloqueo tras intentos fallidos usaba la hora del reloj, que el usuario puede cambiar. Ahora usa `elapsedRealtime` + contador de arranques. **Mejor:** cambiar la hora ya no salta la espera.
- **Sesión cifrada:** antes se borraba ante cualquier error de lectura (incluido uno pasajero). Ahora solo si los datos están corruptos (`AEADBadTagException` o formato inválido). **Mejor:** un fallo temporal ya no cierra la sesión.
- **Inicio de sesión:** si fallaba a medias, se perdía la sesión anterior. Ahora se restaura el estado previo. La revisión de Astra encontró dos huecos (fallo antes de importar la sesión y error de disco escapando como crash), corregidos en `7651b691`.
- **Prueba en el teléfono:** la sesión se mantiene tras dos arranques en frío, tras reinstalar encima y en modo avión ([02](capturas/02-retention-cold.png), [03](capturas/03-retention-update.png), [04](capturas/04-retention-offline.png)). El PIN bloquea y desbloquea ([57](capturas/57-kipu-pin-prompt.png), [58](capturas/58-pin-unlocked.png)).

## 4. Planes y recurrencias — `11c58214`, `17e5b8bc`

- Elección del plan Free sin conexión, compra con `offerToken` nulo, reintento de verificación y reanudación tras reautenticación.
- Conexión a Google Play protegida y, desde `17e5b8bc`, con **tiempo límite** en las consultas de productos y compras. **Mejor:** la pantalla de planes no se queda cargando para siempre ([19](capturas/19-plans.png), [20](capturas/20-plan-offers.png)).
- Pausar o cancelar una recurrencia descarta sus pagos esperados y su cadena de recordatorios.

## 5. Deudas — `86f4ba1c`, `878e4008`, `17e5b8bc`

- Descartar un cambio local ahora compensa todos los comandos que dependían de él y restaura lo último que llegó del servidor.
- Una corrección de principal trabada ya no bloquea el feed de **todos** los movimientos: se salta esa transacción y el checkpoint se rebobina al resolverla.
- Desde `17e5b8bc`, al descartar se conservan también las **cuotas** que otro dispositivo recalculó. Antes la deuda podía mostrar el total nuevo con el cronograma viejo.
- Recalcular un préstamo con una cuota pagada a medias se bloquea en la app (y en el servidor con la migración SQL), porque el servidor cancelaba esas cuotas y perdía el pago.

## 6. Textos, CSV y portabilidad — `87133e39`, `17e5b8bc`, `1bb005ad`

- Calendario: separador "·" y el día de hoy resaltado ([21](capturas/21-calendar-today.png)).
- Presupuestos: "Queda 1 día" con concordancia. La prueba en el teléfono encontró otro "quedan 1 día" en el detalle, corregido en `1bb005ad`.
- **CSV:** una nota que empieza con `=`, `+`, `-` o `@` se exporta con un apóstrofo delante, para que Excel no la ejecute como fórmula. Desde `17e5b8bc` el apóstrofo va **dentro** de las comillas, así que una nota con comas o saltos de línea ya no rompe las columnas. En el teléfono, la nota `=SUM(1,2) "x"` salió en una sola fila, con 11 columnas y el apóstrofo delante (es intencional).
- Restaurar datos: no permite dos operaciones a la vez y conserva el progreso para reintentar.

## 7. Errores medios — `6f01ecd2` (30 arreglos)

Movimientos, cuentas, captura, estados de cuenta, recibos, asistente, categorías, metas y widgets. Lo más visible:

- Los errores de categorías se muestran **en español** (`CategoryErrorMessages.kt`).
- Un 401 en metas pasa a "esperando sesión", en vez de un error permanente.
- Estados de cuenta de ahorro: la clave de deduplicación es estable, y además reconoce las líneas importadas con la clave antigua, así que reimportar no duplica.
- Widgets: se reintenta la carga y se comparte una sola carga entre todos los widgets.

## 8. Reutilización de componentes — `173e7e5e` (lote 6)

Resultado: **−170 líneas netas** (413 añadidas, 583 eliminadas en 56 archivos). Menos copias significa que un arreglo futuro se hace una sola vez.

| Qué se unificó | Componente reutilizado | Copias eliminadas | Por qué es mejor | Evidencia |
|---|---|---|---|---|
| Símbolo de moneda | `Currency.symbol()` y el nuevo `currencySymbol(code)` en `ui/component/MoneyText.kt` | ~15 funciones o `if` locales (Goal, Movement*, Debt*, Capture, Statement, Setup, tarjetas…) | El dólar se ve igual en toda la app; cambiarlo de nuevo es tocar 1 línea | [39](capturas/39-quick-usd.png), [40](capturas/40-usd-history.png), [41](capturas/41-usd-detail.png), [36](capturas/36-usd-account.png), [62](capturas/62-usd-card.png), [18](capturas/18-settings-currency.png) |
| Formato de montos y montos ocultos | `formatMoney` y `formatMinorUnits` en `MoneyText.kt` | `formatMoney` (Setup), `formatSoles` (Onboarding), `formatMoneyInline` (QuickMovement), y helpers de Assistant, Debts, Budgets y LineItems | Antes había montos ocultos con "••••" y otros con "••••••"; ahora siempre "S/ ••••••" / "$ ••••••". Los recibos ya muestran separador de miles ("S/ 1,000.00") | [42](capturas/42-dashboard-pen-usd-masked.png), [43](capturas/43-account-usd-masked.png), [44](capturas/44-budget-masked.png), [08](capturas/08-quick-pen-mask.png) |
| Lectura de montos escritos | `MoneyInputParser` (`core/finance/domain`) | parsers propios de presupuesto, meta, aporte a meta, captura y reembolso (**deudas todavía usa `DebtAmountParser`**, pendiente) | Las mismas reglas en todos los formularios; "50." se acepta y "50.000" se rechaza por ambiguo | [25](capturas/25-ambiguous-amount.png), [51](capturas/51-goal-trailing-dot.png), [26](capturas/26-goal-persisted.png) |
| Selector de fecha | **Nuevo** `KipuDatePickerDialog` (`ui/component`), que siempre convierte en UTC | 9 `DatePickerDialog` escritos a mano, con helpers duplicados (`utcMidnightOf`, `toUtcDateMillis`…) | El error "un día menos" no puede volver a aparecer en una pantalla nueva | Movimiento rápido [10](capturas/10-quick-date-picker.png)→[11](capturas/11-quick-date-result.png), editor [16](capturas/16-editor-date-picker.png)→[17](capturas/17-editor-date-result.png), pago de deuda [31](capturas/31-debt-payment-picker.png)→[32](capturas/32-debt-payment-date.png) |
| Abreviaturas de mes | **Nuevo** `KipuDateFormat` (`ui/component`) | Tablas de meses en Debts y Statements | Septiembre se escribe igual en todas partes | — |
| Bottom sheets | `KipuBottomSheet` (ya existía) | 16 `ModalBottomSheet` que copiaban a mano las propiedades, las barras del sistema y los márgenes | Ningún sheet queda tapado por la barra de estado o de navegación; desde `17e5b8bc` admite media altura (`skipPartiallyExpanded = false`), que usa el sheet de iconos de metas | [12](capturas/12-category-sheet-scroll.png), [13](capturas/13-movement-filters.png), [15](capturas/15-movement-detail.png), [46](capturas/46-instrument-picker.png), [55](capturas/55-instrument-archive-confirmation.png), [65](capturas/65-refund-sheet.png), [22](capturas/22-goal-icon-half.png) |
| Niveles de uso | `UsageLevel.forPercent` (`ui/component/KipuStates.kt`), que antes no usaba nadie | Umbrales 50/80/100 copiados en el dashboard, el detalle de cuenta, analítica, el asistente y presupuestos | Una sola regla; 100% = "Uso alto" y más de 100% = "Excedido" | [64](capturas/64-dashboard-card-85.png) (85% → "Uso alto"), [28](capturas/28-budget-exceeded.png) (125% → "Excedido") |

Quedan fuera a propósito (para otra ronda): `TopAppBar`, `AlertDialog`, `FilterChip` y estados vacíos compartidos, y la migración de los 159 colores literales a tokens.

## 9. Base de datos — `e3ea299c` (no aplicada al remoto)

Migración `supabase/migrations/20261215120000_review_2026_12_fixes.sql`, probada en un Postgres desechable en Docker con las 141 migraciones. Cada test falla con el código anterior y pasa con el arreglo.

| Arreglo | Antes | Después | Test |
|---|---|---|---|
| Eliminar cuenta | Fallaba si el usuario había usado la IA (`Unpurged user data in internal.movement_ai_monthly_usage`) | Borra también `movement_ai_monthly_usage` y `agent_consumed_turns` | `account_deletion.test.sql` |
| Recalcular préstamo con cuota parcial | Cancelaba la cuota y perdía el pago registrado | Rechaza con `PARTIAL_INSTALLMENT_RECALCULATION_UNSUPPORTED` sin tocar nada | `debt_fixed_installment_loan_test.sql` |
| Archivar tarjeta o cuenta inexistente | "Funcionaba" en silencio | `CARD_NOT_FOUND` / `ACCOUNT_NOT_FOUND` | `card_archive_operation.test.sql` |
| Actualización parcial de recurrencia | — | Falso positivo: los campos no enviados se conservan; queda un test que lo fija | `recurrence_create_update_test.sql` |

---

## 10. Verificación

- **Revisión independiente** (GPT 6.3 Astra medium) de todos los commits: 4 hallazgos importantes y 4 menores. Se corrigieron todos menos el de septiembre (decisión 1). Uno de los menores pedía aceptar "50.000"; se arregló solo la parte de "50.", porque aceptar "50.000" sería ambiguo.
- **Suite JVM:** 2800 tests. Hubo 1 fallo en un test de sesión (la restauración relanzaba el error de disco), corregido y verificado con los tests de auth y sesión. Después solo cambió un texto (`1bb005ad`), y compila.
- **Teléfono (A16)** — resultado de la prueba:

| Área | Resultado |
|---|---|
| Sesión: arranque en frío, reinstalación encima, modo avión | ✅ |
| "$" en todas las pantallas probadas | ✅ |
| Montos ocultos "S/ ••••••" / "$ ••••••" | ✅ |
| Selector de fecha sin desfase (4 pantallas) | ✅ |
| Sheets: abren, no quedan tapados, se cierran con Atrás | ✅ |
| "Uso alto" / "Excedido" | ✅ |
| "50." aceptado, "50.000" rechazado | ✅ |
| CSV con fórmula, comas y comillas | ✅ (con apóstrofo intencional) |
| Pantalla de planes carga | ✅ |
| Recurrencia diaria, recordatorio de deuda, PIN | ✅ |
| 4 pestañas principales y ningún crash | ✅ |
| Estado de cuenta en "$" | No alcanzable: requiere Premium y la cuenta QA quedó en Free |
| Conflictos de sincronización en el editor y reintento de metas | No alcanzable sin un segundo dispositivo |

## 11. Pendientes y observaciones (no son regresiones de esta ronda)

1. **Deslizar hacia abajo no cierra algunos sheets** (filtros, reembolso, archivar) ([66](capturas/66-filter-after-downward-swipe.png)). El sheet de filtros no se tocó en esta ronda y falla igual, así que parece previo o un límite de los gestos por `adb`. Atrás sí los cierra. Conviene probarlo con el dedo.
2. **El sheet de iconos de metas** abre a media altura, pero el deslizamiento por `adb` no lo expandió ([22](capturas/22-goal-icon-half.png), [52](capturas/52-goal-icon-grid-swipe.png)). Misma duda que el punto 1.
3. **"-50" en metas y aportes** se convierte en "50", porque el campo elimina el signo al escribir ([50](capturas/50-goal-negative-input.png), [53](capturas/53-contribution-negative.png)). El campo ya funcionaba así; no se puede guardar un negativo.
4. **Deuda nueva con monto inválido:** no guarda, pero tampoco muestra un mensaje en el campo ([61](capturas/61-debt-invalid-input.png)). Es previo: este formulario no cambió su validación en esta ronda.
5. **Texto distinto para el mismo nivel:** el detalle del presupuesto dice "Casi al límite" al 83% y el dashboard dice "Uso alto" ([27](capturas/27-budget-83-percent.png)). Los presupuestos usan sus propios umbrales configurados, que se respetaron a propósito. Hay que decidir si se unifica el texto.
6. **Fechas:** "Se renueva 01 Ene. 2027" usa mayúscula y punto, mientras el resto usa "dic" en minúscula ([28](capturas/28-budget-exceeded.png)). Falta pasar esa pantalla a `KipuDateFormat`.
7. **El A16 quedó con el bloqueo local activado**, porque desactivarlo pide tu huella o tu credencial de Android. Desactívalo en Ajustes → Seguridad si no lo quieres.
8. **Falta aplicar la migración SQL** al proyecto remoto, y hacer el push de los 13 commits.
