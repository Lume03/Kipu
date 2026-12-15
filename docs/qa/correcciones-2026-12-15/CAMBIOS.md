# Correcciones de la auditoría 2026-12-15

Rama `main`, desde `9860aefd` (informe de auditoría) hasta `68953621`: 15 commits, **sin push**. 226 archivos, +7282 / −1252 líneas.
Base de la auditoría: [`../auditoria-2026-12-15/INFORME.md`](../auditoria-2026-12-15/INFORME.md). Los identificadores (A-03, C-01…) son los de ese informe.

**Verificación**
- Suite JVM: **2894 tests, 0 fallos**.
- Deno: 347 tests. pgTAP: 10 suites, 264 aserciones, con las 143 migraciones aplicadas en orden en un Postgres desechable.
- Un verificador independiente revisó las correcciones; después hubo una ronda de corrección y una revisión acotada a esos hallazgos. Resultado: **15/15 resueltos**.
- Prueba en el emulador Pixel_10 (cuenta Free): 14 puntos. El único que falló (V10, fechas) quedó corregido en `68953621`.

**Producción**
- Se aplicaron al Supabase remoto 3 migraciones: `20261215120000`, `20261215150111` y `20261215170000`. Antes se comprobó que las 9 funciones que reemplazan seguían siendo idénticas a las del repo, para no pisar cambios hechos a mano.
- Se desplegaron 10 edge functions, cada una con su misma configuración de JWT.

Capturas "después": [`capturas/`](capturas/). Capturas "antes": [`../auditoria-2026-12-15/capturas/`](../auditoria-2026-12-15/capturas/).

---

## 1. Decisiones tomadas

| Tema | Decisión | Motivo |
|---|---|---|
| Botón **+** en Free | Siempre es **+**. El límite del plan se explica dentro del menú | El botón principal no debe verse "bloqueado" cuando casi todo sigue disponible (decisión tuya) |
| Compras de estados de cuenta históricos | Se muestran en la tarjeta con la etiqueta **"Histórico"** | Decisión tuya |
| `update_movement_classification_v1` | **Se mantiene**, pero valida que la categoría y el comercio sean del usuario | Pediste revocarla, pero la app todavía la usa (`CategoriesApi.kt:49`). Revocarla habría roto la clasificación de movimientos. La validación cierra el mismo hueco de seguridad |
| Montos como "50.000" | Se siguen rechazando por ser ambiguos; "50." sí se acepta | Ya aplicado en todas las pantallas, incluidas deudas e ítems de recibos |

## 2. Sincronización y datos (bugs de severidad alta)

| Commit | Qué fallaba | Qué cambió | Por qué es mejor |
|---|---|---|---|
| `b3102730` | Si el servidor rechazaba una operación, sus movimientos de dinero seguían como registrados ("fantasmas") | `LocalRejectionCompensator` anula también el movimiento asociado. Es un solo arreglo para sus **8 llamadores** (deudas, metas, tarjetas, recuperación) | Los saldos ya no muestran dinero que no existe |
| `b3102730` + `d3e22e54` | Los conflictos, los reembolsos rechazados y los ítems de recibos podían quedar trabados en "Recuperar sincronización" | Descartar un conflicto vuelve a pedir el dato del servidor y no se salta cambios. Al rehacer se retira la versión anterior. Los ítems se concilian en todos los rechazos. Un reembolso en conflicto se puede descartar | Nada queda colgado sin salida |
| `b3102730` + `d3e22e54` | El aviso de "cambios sin sincronizar" al cerrar sesión no contaba casi ninguna cola | Ahora hay una fuente por módulo, que incluye notificaciones e ítems de recibos | Ya no puedes perder cambios al cerrar sesión sin que la app te avise |
| `47207e2f` | Un gasto offline en una cuenta **también creada offline** se rechazaba y se perdía | El gasto espera a que la cuenta esté sincronizada | No se pierden movimientos sin conexión |
| `47207e2f` | Una diferencia en el reparto FIFO de un pago de tarjeta bloqueaba **toda** la sincronización de movimientos | Se toma el reparto del servidor y se aplica | El feed no se traba |
| `47207e2f` | La TEA que escribes al crear una tarjeta se borraba al sincronizar | Se envía junto con el registro, y el feed no la pisa mientras está pendiente | Se conserva el dato del usuario |
| `47207e2f` + `d3e22e54` | Tarjeta en dólares: bucle de reintentos y, al descartarla, un pago real quedaba registrado | Se compensan la tarjeta principal y la de dólares en la misma transacción antes de borrar | Sin bucles y sin dinero huérfano |
| `47207e2f` | "Pagar pasaje" no hacía nada la segunda vez | Ya no espera categorías que ya estaban cargadas | Funciona siempre |

## 3. Sesión y planes — `240a1c70`, `de9f1fe5`, `897452b9`, `e91ea3b6`

- **Error 5xx del servidor de autenticación:** ya no borra la sesión, tampoco después de refrescar un token vencido. Además se guarda el token nuevo. Antes, una caída de Supabase Auth cerraba la sesión de todos los que abrían la app en ese momento.
- **Perfil:** solo se envían los campos que cambiaste, y lo que estás editando no se pisa con datos que llegan del servidor. Un cambio que falló ya no bloquea los siguientes.
- **Plan elegido:** se reenvía cuando vuelve la sesión, tanto al desbloquear la app sin conexión como cuando la sesión remota vuelve a ser válida.
- **Contraseña restablecida:** se envía tal como la escribes, igual que al iniciar sesión.
- **Robustez:** un fallo al guardar las preferencias ya no cierra la app, ni al registrarse ni al confirmar el plan. Un saldo inicial negativo que pegas se rechaza en vez de volverse positivo.
- **Prueba en el emulador:** se mantiene la sesión al arrancar en frío y en modo avión. Al volver la conexión se sincroniza sin errores ([47](capturas/47-online-cold.png), [48](capturas/48-airplane-cold.png), [53](capturas/53-post-airplane-dashboard.png)).

## 4. Montos y privacidad — `bf1292d6`, `897452b9`

- **Deudas:**
  - las cuotas parciales y canceladas se muestran bien;
  - un préstamo cerrado ya no tiene saldo por pagar;
  - los **pagos generales se reparten por FIFO con una sola regla** en el detalle, el cronograma, el calendario, los próximos vencimientos y la liquidación;
  - el calendario incluye los intereses.

  En la prueba, una deuda de S/ 100 con un pago de S/ 50 mostró **S/ 50.00 en las cuatro vistas** ([29](capturas/29-debt-detail.png), [30](capturas/30-debt-schedule.png), [33](capturas/33-calendar-debt.png), [31](capturas/31-upcoming-dues.png)).
- **"Ocultar saldos"** ahora oculta también:
  - el diálogo de pagar la tarjeta;
  - los próximos vencimientos, incluido lo que lee el lector de pantalla;
  - el aviso de captura;
  - la evidencia de captura, aunque el monto venga como "1 250,50";
  - los productos de Camayoc;
  - los recibos.

  Ver [35](capturas/35-masked-dashboard.png), [38](capturas/38-masked-pay-card.png) y [39](capturas/39-masked-dues.png).
- **Cuentas:**
  - el total del inicio ahora cuadra con su desglose (incluye la tarjeta de transporte);
  - "Ciclo actual" respeta el día de cierre de la tarjeta;
  - la etiqueta de cuotas muestra el número real;
  - editar una cuenta con un alias corto ya no cierra la app;
  - cambiar la red de la tarjeta de débito ya no dice "guardado" sin guardar.

## 5. Mejoras visuales — `07b01471`, `6b7e6c40`, `68953621`

| Antes | Después | Qué cambió y por qué es mejor | Componente |
|---|---|---|---|
| [a16-17](../auditoria-2026-12-15/capturas/a16-17-category-picker.png): selector de categoría como un sheet encima de otro sheet, tarjetas con borde y "6 Subc" | [07](capturas/07-category-picker.png) | Ocupa la pantalla completa, con búsqueda, lista plana y "6 subcategorías". Un solo nivel de profundidad, más filas visibles y Atrás vuelve al formulario con los datos intactos | **Nuevo:** `KipuFullScreenPage` |
| [emu-65](../auditoria-2026-12-15/capturas/emu-65-recurrence-form.png): "Nueva suscripción" en un sheet, Guardar debajo del pliegue, íconos de colores y candado en "Monto fijo" | [04](capturas/04-recurrence-form.png), [08](capturas/08-recurrence-bottom.png) | Ocupa la pantalla completa, con Cancelar y Guardar fijos abajo, íconos grises y un ícono "123" en "Monto fijo". Se puede guardar siempre y baja la carga visual | `KipuFullScreenPage`, `KipuIconTile`, `KipuFieldRow` |
| [a16-12](../auditoria-2026-12-15/capturas/a16-12-movement-detail.png): detalle del movimiento en un sheet, con tarjetas dentro de tarjetas y un botón grande "pago recurrente" | [20](capturas/20-movement-detail.png), [21](capturas/21-movement-menu.png) | Ocupa la pantalla completa y las acciones secundarias pasan al menú ⋮. Cancelar una anulación te deja en el detalle ([22](capturas/22-void-confirm.png)) | `KipuFullScreenPage`, `KipuAnchoredMenu` |
| [emu-10](../auditoria-2026-12-15/capturas/emu-10-budgets.png): el botón **+** central era un candado amarillo en Free | [23](capturas/23-planning.png), [43](capturas/43-free-limit.png) | El **+** siempre se ve, y el límite se explica dentro del menú con un enlace a "Ver planes". Un ícono tiene un solo significado | — |
| [a16-01](../auditoria-2026-12-15/capturas/a16-01-dinero.png): dos alertas amarillas de crédito sin tarjetas activas, y la cabecera tapaba el ojo de privacidad | [01](capturas/01-dashboard.png), [02](capturas/02-dashboard-scroll.png) | Como máximo una alerta por tarjeta activa, con su nombre. El saldo y el ojo siempre se ven | — |
| [emu-27](../auditoria-2026-12-15/capturas/emu-27-camayoc.png): Camayoc parecía listo, pero el aviso de abajo decía que no se podía enviar | [18](capturas/18-camayoc.png) | Primero una tarjeta de consentimiento, con las sugerencias y la caja de texto atenuadas. El ajuste se llama "Asistente Camayoc" en todas partes ([13](capturas/13-data-privacy.png)) | — |
| [emu-31](../auditoria-2026-12-15/capturas/emu-31-export-csv.png): exportar CSV o JSON mostraba el aviso de **restaurar** | [14](capturas/14-export-csv.png), [15](capturas/15-export-json.png), [16](capturas/16-restore.png) | Cada acción tiene su propio texto y su botón dice lo que hace. Ya no hay dudas sobre si los datos salen o entran | — |
| [a16-05](../auditoria-2026-12-15/capturas/a16-05-filters.png): 5 filtros con candado dominaban el sheet de Free | [19](capturas/19-free-filters.png) | Primero Fecha y Tipo, y los filtros Premium en una sola fila plegada | — |
| [emu-63](../auditoria-2026-12-15/capturas/emu-63-plan-free.png): "Activar plan" aparecía también en el plan actual, y "Lifetime" estaba en inglés | [03](capturas/03-plans.png), [17](capturas/17-plans-premium.png) | Ahora dice "Plan actual", no ofrece activar el plan que ya tienes y usa "De por vida". Se evita un cambio de plan accidental | — |
| [emu-43](../auditoria-2026-12-15/capturas/emu-43-capture-inbox.png): "Todo al día" con la captura apagada | [12](capturas/12-capture-inbox.png) | "Captura automática desactivada". Ya no da una falsa tranquilidad | — |
| [emu-83](../auditoria-2026-12-15/capturas/emu-83-analysis-large.png): con letra grande, "S/" y el monto se partían en dos líneas | [41](capturas/41-analysis-large.png), [42](capturas/42-budgets-large.png) | El total queda entero y las pestañas mantienen su etiqueta al 130% | — |
| [emu-75](../auditoria-2026-12-15/capturas/emu-75-calendar-day.png): "Compra con tarjeta **?** Cuota 1/3" | [40](capturas/40-calendar-installment.png) | "Compra con tarjeta · Cuota 1/3" | — |
| Tres formatos de fecha: "15 Dic. 2026", "15/12/2026" y "15 de Enero de 2027" | [09](capturas/09-recurrence-date.png) (antes del último arreglo) | Un solo formato, "15 dic 2026", en más de 25 pantallas. Las recurrencias y el cronograma de deudas se terminaron de corregir en `68953621` | **Nuevo:** `kipuDateFormatter`, `formatShortSpanishDate` |

## 6. Servidor (Supabase) — `570a1281`, `a4da24c4`, `015d771f`

- **Clasificación de movimientos:** solo acepta categorías y comercios del usuario o globales.
- **Google Play:** si falla el *acknowledge*, la compra queda pendiente y se reintenta, y ya no puede pisar la confirmación de otro proceso. Las claves de firma (JWKS) vencidas se rechazan. Se aceptan las notificaciones de tipo 20.
- **`plans`:** ya no reintenta para siempre los errores permanentes, y la cuota 409 mantiene su código.
- **Eliminación de cuenta:** funciona aunque el usuario haya usado la IA, y las tablas nuevas están protegidas durante el borrado.
- **Deudas:** recalcular con cuotas parciales se rechaza en vez de perder los pagos.
- **Limpieza:**
  - la cuota de IA se bloquea por usuario, ya no de forma global;
  - helpers comunes en `_shared` (antes estaban copiados en 8 funciones);
  - menos trabajo inútil en `merchant-logo-sync`.

## 7. Limpieza de código — `6b7e6c40`

- **Un solo parser de montos** (`MoneyInputParser`), ahora también en deudas y en los ítems de recibos.
- **Zona horaria de Lima** definida en una sola constante.
- **Reutilización** de `VerifiedPlanAccess`, `CategoryItem.toCategoryOption` y `KipuBottomSheet` (en `KipuConfirmSheet`).
- **Búsqueda de comercios** con *debounce*: ya no hace una consulta a Room por cada tecla.
- **Código muerto eliminado:** `observeCardDebt`, `clearCategory/MerchantClassification`, consultas sin uso de `ReceiptCandidateDao`, y `financialApi`/`MAX_PAGES_PER_RUN` en deudas.

---

## 8. Pendientes y observaciones

1. **Push:** los 15 commits siguen en local. El servidor ya está actualizado y es compatible con la app publicada, porque las firmas de las RPC no cambiaron.
2. **Modo avión:** al arrancar en frío sin conexión, el inicio tardó unos **30 segundos** en cargar en el emulador. Al final funciona, pero conviene revisar qué espera ese arranque (probablemente un tiempo de espera de red).
3. **Selector de categoría:** con la etiqueta "Actual", el nombre "Suscripciones" se corta a mitad de palabra ([07](capturas/07-category-picker.png)). Es un ajuste visual pequeño.
4. **Selector de fecha de Material:** muestra "16 dic. 2026" en su cabecera, porque viene del propio componente de Android. La hora del registro rápido sigue con "AM/PM".
5. **No se pudo probar con la cuenta Free:**
   - la etiqueta "Histórico", que necesita estados de cuenta Premium;
   - los montos en avisos de captura, porque la captura está apagada;
   - títulos de presupuesto en 2 líneas, porque se alcanzó el cupo;
   - más de una alerta de crédito.

   La prueba en el A16 sigue pendiente, para cuando vuelvas.
6. **Datos de prueba:** en el emulador quedó una deuda "QA FIX Debt" de S/ 100. Su pago fue anulado, pero la app no deja borrarla porque tiene historial protegido. También quedó la recurrencia "QA FIX Recurrence", cancelada, en el historial.
7. **Google Play:** `billing_products` está vacía en el remoto. Cuando se carguen los productos reales, hay que revisar que ninguno tenga más de un plan base activo.
