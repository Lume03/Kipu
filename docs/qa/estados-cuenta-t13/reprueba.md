# T13 W3 · Reprueba de importación histórica

Reprueba de `main` en `99946e4e` con el Galaxy A16 `RFGL70J9E2T` y la sesión QA existente. Los siete estados corresponden a la misma Visa BCP y cubren del 27 de abril al 25 de noviembre de 2026. [Plan](../../planificacion/T13-importacion-historica-estados-de-cuenta.md) · [Informe anterior](informe.md)

## Migración

| Verificación | Resultado |
| --- | --- |
| Docker Desktop 29.8.0 | `npx supabase start` y `npx supabase db reset` completados. El reset aplicó `20261201214500_historical_credit_statements.sql`. |
| T13-01 · pgTAP | **Pasó.** `npx supabase test db` devolvió `PASS`, con 1.784 comprobaciones en 91 archivos. Pasaron `category_type_test.sql` y `historical_credit_statements.test.sql`. |
| Control previo remoto | La versión estaba ausente. Coincidieron los MD5 de `prosrc` sin espacios de `private.credit_installment_balances` (`64f1673a0d312bd30e570dcf517e71ec`), `internal.credit_transaction_sync_projection_v1` (`97027f3192822a550cbd8f96f0fdfb59`) y `public.register_transaction_v1` (`e3f6bc144ca916c286b8006d2e8d71d5`). |
| Aplicación remota | Aplicada en `tnvapmertsncbslafoug` mediante la Management API, tras el PASS local. La transacción volvió a comprobar los hashes, registró la versión original `20261201214500` y solicitó la recarga del esquema de PostgREST. El MD5 del SQL registrado es `a83d2137e5de817fecef812b9d4a4c41` y coincide con el archivo local. |
| Catálogo remoto | Tres cuerpos de función coinciden con el SQL nuevo. Están presentes `transactions.statement_historical`, `credit_installments.statement_billed_at` y `credit_installments.statement_amount_verified`, junto con los dos triggers de protección habilitados. Los tres RPC públicos del cambio permiten ejecución a `authenticated` y la deniegan a `anon`. El RPC anterior trasladado a `internal` deniega ejecución directa a ambos roles. |
| Advisors | Seguridad reportó 91 avisos en el proyecto, incluidos los tres RPC públicos del cambio como `SECURITY DEFINER` ejecutables por `authenticated`. Rendimiento reportó 42 avisos en el proyecto, sin coincidencias por nombre con los objetos de T13. |

No se desplegaron Edge Functions.

El cotejo previo cubrió las tres funciones declaradas o trasladadas explícitamente. El bloque dinámico de la migración también modifica seis funciones y valida dentro de la transacción que cada texto esperado aparezca exactamente una vez. Omití el MD5 de esas seis en el control previo. Después del despliegue apliqué las sustituciones al cuerpo de cada migración anterior y comparé el MD5 normalizado resultante con `pg_proc.prosrc` en remoto. Coincidieron las seis funciones, incluidas `record_opening_adjustment_v1` y `allocate_credit_payment_v1_pre_liability`.

## Release y sesión QA

R8 completó `:app:assembleRelease` con firma de desarrollo asignada en `androidComponents.finalizeDsl`. `apksigner` confirmó que el certificado Android Debug coincide con la APK que estaba instalada. SHA-256 de la release `1d903682fefa8ad7e9f4d48a157f4971599f2209e94eed5c0d3399d689ade56b`. En el A16 terminaron correctamente `adb install -r` y `cmd package compile -m speed-profile -f`.

La actualización abrió Mi dinero sin pedir inicio de sesión. Se conservaron las cuentas QA, la Visa de la prueba anterior y los disponibles de S/ 1.102,32 y US$ 23,01. La APK previa del A16 ya contenía el esquema Room 49 del primer intento. La reejecución de Room 48 → 49 se verificó en W1 con datos sintéticos. [Antes](reprueba/capturas/instalacion-antes.png) · [Después](reprueba/capturas/instalacion-despues.png) · [Verificación W1](../../planificacion/T13-W1/verification-report.md)

El alta nueva «QA T13 Reprueba» se hizo el 1 dic. de 2026 con Visa BCP, sufijo 0771, cierre 25, pago 22 y línea S/ 3.859,00. Se ingresaron S/ 1.223,83 y US$ 47,20 como deuda inicial, los valores de «Saldo Total» del ciclo cerrado el 25 nov. SQL de solo lectura confirmó en remoto ambas monedas con la fecha de alta esperada. [Alta](reprueba/capturas/alta-deuda-pen-usd.png)

Para preparar las coincidencias se registraron dos compras de PedidosYa, por S/ 24,60 el 3 nov. y S/ 17,60 el 5 nov., y un control de Tambo por S/ 17,60 el 5 nov. El pago manual de preparación por S/ 59,80 se hizo antes de la captura de referencia de cuentas. La comparación de saldos usa esa referencia.

## Casos en el A16

| Caso | Resultado | Evidencia |
| --- | --- | --- |
| Cola de PDFs | **Pasó.** La selección de siete estados y un PDF inválido abrió siete revisiones numeradas en orden de cierre, de mayo a noviembre. El inválido quedó con «No pudimos leer el estado de cuenta» y la cola llegó a noviembre. El total quedó en 7 de 8 confirmados. La captura del selector muestra los archivos seleccionados y los resúmenes muestran el orden procesado. | [Selector](reprueba/capturas/selector-ocho-archivos.png) · [Aviso](reprueba/capturas/cola-invalido-aislado.png) · [Primero](reprueba/capturas/resumen-1.png) · [Último](reprueba/capturas/resumen-7.png) |
| PDF repetido | **Pasó.** Al volver a elegir el de noviembre para la tarjeta de la reprueba apareció «Este estado de cuenta ya fue importado para esta tarjeta». | [Aviso](reprueba/capturas/repetido-aviso.png) |
| Modo histórico | **Pasó.** Chip «Histórico» y aviso de que se guarda para el historial sin cambiar saldo. La deuda y el dinero disponible coincidieron antes y después. | [Revisión](reprueba/capturas/estado-1-historico.png) · [Cuentas antes](reprueba/capturas/cuentas-antes-importar.png) · [Cuentas después](reprueba/capturas/cuentas-despues-importar.png) |
| Compra 01/06 y cuotas posteriores | **Pasó.** SQL mostró una compra MDOPAGO*MERCADO P de S/ 170,00. Las cuotas 01/06–05/06 se verificaron de julio a noviembre en el mismo plan. La 06/06 quedó pendiente por S/ 28,35. | [Enlace 05/06](reprueba/capturas/nov-cuota-enlazada.png) |
| Compra en curso | **Pasó en persistencia.** Al importar noviembre como primer ciclo en Visa Clásica, el mismo plan de S/ 170,00 se creó con cuatro cuotas previas facturadas por inferencia, la 05/06 verificada y la 06/06 pendiente. Quedó sin captura del texto «en curso» en la revisión. | [Resultado de noviembre en la tarjeta de ajuste](reprueba/capturas/ajuste-antes.png) |
| T13-02 · TEA e importes del banco | **Pasó.** Se verificaron en remoto las cuatro cuotas que antes se rechazaban. Todas tienen TEA 91,89 %, fecha de facturación y marca de importe verificado. Los importes se cotejaron con los PDF. | [Detalle en revisión](reprueba/capturas/nov-cuota-tea.png) · [Cotejo abajo](#cuotas-con-interés) |
| T13-03 · Compras gemelas | **Pasó la secuencia completa.** Se conservaron dos compras MP*TOTALLIVE de S/ 39,00 del 6 ago. Cada compra tiene su propia 01/06–04/06 facturada, S/ 6,50 por cuota, y su 05/06–06/06 pendiente. Cuando noviembre es el primer ciclo queda un caso adicional de ambigüedad, documentado abajo. | [Decisión en agosto](reprueba/capturas/agosto-gemela-decision.png) · [Ambigüedad al empezar en noviembre](reprueba/capturas/ajuste-gemela-pendiente.png) |
| T13-04 · Alta y conciliación | **Pasó.** La tarjeta nueva conservó la deuda de apertura en PEN y USD y el último ciclo mostró «Coincide» en ambas monedas. | [Alta](reprueba/capturas/alta-deuda-pen-usd.png) · [Último ciclo](reprueba/capturas/resumen-7.png) |
| T13-04 · Ajuste alternativo | **Pasó en PEN.** En otra Visa Clásica creada con deuda cero y solo PEN, noviembre pasó de S/ 0,00 a S/ 1.223,83 al tocar «Ajustar deuda inicial al saldo del banco». SQL devolvió 122.383 céntimos para la tarjeta ajustada. USD siguió «Sin comparación» porque el alta de esta tarjeta no tenía una cuenta en USD. El ajuste simultáneo de una tarjeta de apertura cero con ambas monedas quedó sin probar. | [Antes](reprueba/capturas/ajuste-antes.png) · [Después](reprueba/capturas/ajuste-despues.png) |
| T13-05 · Calendario | **Pasó.** El 22 ene. 2027 muestra «MDOPAGO*MERCADO P · Cuota 6/6» por S/ 28,35 como prevista. La vista agrega eventos de todas las tarjetas, incluida la del intento anterior, por lo que aparecen dos filas iguales. En la tarjeta de la reprueba existe una sola 06/06 y queda fuera de la deuda. | [Día 22](reprueba/capturas/calendario-22-enero.png) · [Cuotas previstas](reprueba/capturas/calendario-cuota-06.png) |
| T13-06 · Históricas fuera de Vencidas | **Falló.** Cuotas muestra S/ 4.385,82 vencidos, 137 en el listado, con TAMBO PACASMAYO de S/ 20,39 como primer vencimiento. El saldo pendiente de cuotas es S/ 0,00 y la deuda principal sigue con su valor de apertura. | [Resumen de Cuotas](reprueba/capturas/cuotas-resumen-vencidas.png) · [Listado](reprueba/capturas/cuotas-listado-vencidas.png) |
| T13-07 · Resumen total | **Pasó.** El total muestra 0 nuevos, 179 históricos, 30 enlazados, 42 cuotas marcadas, 56 agendadas y 13 omitidos. Incluye la comparación con el último saldo bancario en ambas monedas. Los siete estados tienen su resultado individual. | [Total](reprueba/capturas/resumen-total.png) |
| Coincidencias manuales | **Pasó.** Las dos compras de PedidosYa mostraron «Ya registrado» y las opciones Enlazar, Importar igual y Omitir. Se enlazaron las dos compras a sus registros manuales. El control de Tambo conservó su comercio y no absorbió el consumo del PDF. SQL confirmó dos compras de PedidosYa y el control de Tambo por los importes y fechas esperados. | [3 nov.](reprueba/capturas/nov-pedidosya-3.png) · [5 nov.](reprueba/capturas/nov-pedidosya-5.png) · [Decisiones](reprueba/capturas/nov-control-enlaces.png) |
| Pago histórico | **Pasó.** La revisión de noviembre propuso QA IA BBVA para PAGO BANCA MOVIL de S/ 10,00. Esa cuenta conservó S/ 1.074,52 y en remoto quedó únicamente el pago manual de preparación por S/ 59,80. | [Cuenta propuesta](reprueba/capturas/nov-pago-cuenta-propuesta.png) · [Cuenta después](reprueba/capturas/cuentas-despues-importar.png) |
| Devolución DLC*RAPPI | **Pasó.** El PDF de agosto contiene consumo de S/ 4,41 del 20 ago. y devolución de S/ 4,41 del 21 ago. SQL verificó una devolución histórica por S/ 4,41 con `refund_of_transaction_id` nulo y cero asientos. El consumo de la víspera permanece como movimiento independiente. | [Verificación remota abajo](#verificación-remota) |
| Movimientos por comercio | **Pasó.** Los siete PDF contienen 11 consumos con la descripción exacta DLC*PEDIDOSYA FOOD. En la tarjeta de reprueba hay 3 en septiembre, 6 en octubre y 2 de noviembre enlazados a los manuales, total 11. El filtro de Movimientos por las dos monedas de esa tarjeta muestra los históricos con su descripción y los dos enlazados con el nombre del catálogo. La búsqueda más amplia incluye otros descriptores de PedidosYa. | [Tarjeta filtrada](reprueba/capturas/movimientos-pedidosya-tarjeta.png) · [Octubre](reprueba/capturas/movimientos-octubre-pedidosya.png) · [Septiembre](reprueba/capturas/movimientos-septiembre-pedidosya.png) |
| Análisis por mes, categoría y comercio | **Parcial.** En septiembre, al filtrar la tarjeta, Análisis muestra S/ 1.821,04, igual a la suma remota de 24 compras históricas en PEN. Alimentación muestra S/ 1.813,50. Agregar PedidosYa del catálogo deja «Sin movimientos en este periodo» pese a tres compras históricas con esa descripción bancaria. | [Monto mensual](reprueba/capturas/analisis-septiembre-tarjeta.png) · [Categoría](reprueba/capturas/analisis-septiembre-categorias.png) · [Comercio](reprueba/capturas/analisis-septiembre-filtro-pedidosya.png) |

### Cuotas con interés

| Comercio y plan | Ciclo y cuota | Principal | Interés | Facturado por el banco y en Kipu |
| --- | --- | ---: | ---: | ---: |
| IZI*ESCUELA DE MA · S/ 546,00 | Sep. · 02/02 | S/ 294,81 | S/ 12,92 | S/ 307,73 |
| JURADO NACIONAL D · S/ 220,00 | Sep. · 02/02 | S/ 118,12 | S/ 5,18 | S/ 123,30 |
| VIVE YA TRAVEL · S/ 218,40 | Oct. · 03/03 | S/ 81,82 | S/ 3,07 | S/ 84,89 |
| VIVE YA TRAVEL · S/ 228,80 | Nov. · 04/04 | S/ 66,33 | S/ 2,04 | S/ 68,37 |

### Verificación remota

Consultas de solo lectura sobre las dos monedas de «QA T13 Reprueba» devolvieron 171 compras y 2 devoluciones históricas en PEN, 6 compras históricas en USD y **0 asientos** enlazados a esos 179 movimientos en `internal.ledger_entries`. Los movimientos se filtraron por tarjeta, propietario y ausencia de borrado. En `credit_installments` hay 236 filas activas de estas tarjetas, incluidas las compras manuales, y cero claves repetidas `(transaction_id, installment_number)`. Las dos compras gemelas tienen seis cuotas cada una y las cuatro cuotas facturadas están verificadas individualmente en ambos planes.

## Defectos priorizados

| Prioridad | Pasos y esperado | Obtenido |
| --- | --- | --- |
| Alta · Gemelas al empezar a mitad del plan | Crear otra Visa BCP con deuda cero e importar solo noviembre. Las dos MP*TOTALLIVE 04/06 del PDF deberían producir dos compras en curso independientes, cada una con sus cuotas. | Se registró la primera. La segunda quedó pendiente con «Varias coincidencias» y no se crearon los dos planes. Se omitió esa fila para terminar el caso independiente de ajuste. La secuencia completa desde agosto sí dejó dos planes. [Pendiente](reprueba/capturas/ajuste-gemela-pendiente.png) |
| Media · T13-06 persiste | En Mi dinero → QA T13 Reprueba → Cuotas → Ver todas las cuotas. Los históricos facturados deben quedar fuera de «Vencidas». | S/ 4.385,82 vencidos y 137 filas en el grupo. TAMBO PACASMAYO, histórico, aparece como vencido con fecha 22 jun. de 2026. [Resumen](reprueba/capturas/cuotas-resumen-vencidas.png) · [Listado](reprueba/capturas/cuotas-listado-vencidas.png) |
| Media · Históricos excluidos del filtro por comercio | En Análisis, seleccionar septiembre y ambas monedas de QA T13 Reprueba. Filtrar por PedidosYa. Se esperan los tres consumos históricos DLC*PEDIDOSYA FOOD de S/ 20,60, S/ 21,60 y S/ 20,70, en total S/ 62,90. | El filtro devuelve «Sin movimientos en este periodo». SQL confirma que las tres compras conservan el texto provisional y carecen de ID de comercio de catálogo. [Análisis](reprueba/capturas/analisis-septiembre-filtro-pedidosya.png) · [Movimientos](reprueba/capturas/movimientos-septiembre-pedidosya.png) |

## Conciliación final y cierre

| Saldo | Antes de importar | Después de importar | Último cierre BCP |
| --- | ---: | ---: | ---: |
| Deuda de QA T13 Reprueba, PEN | S/ 1.223,83 | S/ 1.223,83 | S/ 1.223,83 |
| Deuda de QA T13 Reprueba, USD | US$ 47,20 | US$ 47,20 | US$ 47,20 |
| Dinero real disponible, PEN | S/ 1.042,52 | S/ 1.042,52 | — |
| Dinero real disponible, USD | US$ 23,01 | US$ 23,01 | — |
| QA IA BBVA, cuenta propuesta | S/ 1.074,52 | S/ 1.074,52 | — |
| BCP QA Ajuste | S/ 266,56 | S/ 266,56 | — |

La diferencia final fue cero en ambas monedas y se confirmó con SQL y en el resumen total. La migración ya estaba aplicada al retomar el trabajo. La reprueba funcional queda **con defectos**. [Deuda antes](reprueba/capturas/deuda-antes-importar.png) · [Deuda después](reprueba/capturas/deuda-despues-importar.png) · [Resumen total](reprueba/capturas/resumen-total.png)

Se eliminaron los siete PDF y el archivo inválido del A16 y se comprobó que desapareció el directorio de prueba. Las tres escalas de animación quedaron en `1.0`, el tema claro activo y la app abierta en Mi dinero. `npx supabase stop` terminó con código 0. [Mi dinero al cierre](reprueba/capturas/cierre-mi-dinero.png)
