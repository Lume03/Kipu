# T13 W3 · Importación histórica de estados de cuenta

Galaxy A16, release R8 de `main` en `03c2119b`, sesión QA de T12 y TalkBack desactivado. Se probaron siete ciclos BCP Visa entre el 27 de abril y el 25 de noviembre de 2026. La importación confirmada en el teléfono es local mientras el servidor mantiene el contrato anterior.

## Despliegue y actualización

| Verificación | Resultado |
| --- | --- |
| Supabase local | Docker Desktop 29.8.0. `npx supabase start` y `npx supabase db reset --local` aplicaron `20261201214500_historical_credit_statements.sql`. Pasaron las 33 comprobaciones focalizadas de T13. La suite completa de 91 archivos y 1.765 comprobaciones terminó con dos fallos de regresión en `category_type_test.sql`. |
| Control de RPC remoto | Antes del despliegue se comparó el MD5 de `prosrc` sin espacios con las migraciones anteriores. Coincidieron `private.credit_installment_balances` (`64f1673a0d312bd30e570dcf517e71ec`) e `internal.credit_transaction_sync_projection_v1` (`97027f3192822a550cbd8f96f0fdfb59`) con `20261112130000`, y `public.register_transaction_v1(jsonb)` (`e3f6bc144ca916c286b8006d2e8d71d5`) con `20261002234503`. |
| Supabase remoto | Despliegue retenido por T13-01. La Management API de solo lectura confirmó cero filas para la versión `20261201214500`, ausencia de `statement_historical` y cero triggers `guard_statement_history_%`. El proyecto conserva el esquema previo. |
| Advisors | El CLI local con nivel `warn` no devolvió avisos. En remoto se revisó la línea base de seguridad y rendimiento. Seguridad reportó el aviso existente para el RPC `public.register_transaction_v1(jsonb)` ejecutable por `authenticated` como `SECURITY DEFINER`. [Remediación de Supabase](https://supabase.com/docs/guides/database/database-linter?lint=0029_authenticated_security_definer_function_executable) |
| Release y Room 48 → 49 | `assembleRelease` con R8 y firma Android Debug mediante `androidComponents.finalizeDsl`. `apksigner` confirmó el mismo certificado que T12, SHA-256 `cb755d522a2dd5ce4fae360b33534f3594788fd01c10967917788b7a738395b8`. APK SHA-256 `b9a0e99985b053d0ad9a0a51e6cb0bdba727401af36b25f5ef4860070a26a38a`. `adb install -r` y `speed-profile` devolvieron `Success`. Se conservó la sesión y el disponible de S/ 1.102,32 y US$ 23,01. La tarjeta QA IA Visa seguía mostrando S/ 437,65. [Antes](capturas/instalacion-antes.png) · [Tarjetas antes](capturas/tarjetas-antes.png) · [Tarjetas después](capturas/tarjetas-despues.png) |

## Datos QA

Se abrió QA T13 Visa BCP •••• 0771 el 1 de diciembre de 2026 (Lima), con línea de S/ 3.859,00, cierre el 25 y pago el 22. El saldo inicial mostrado fue S/ 0,00. El formulario solo ofreció la línea de crédito y el alta no permitió trasladar el saldo bancario de S/ 1.223,83 y US$ 47,20. Se registraron en esa tarjeta dos gastos manuales de DLC`*`PEDIDOSYA FOOD (3 nov., S/ 24,60 y 5 nov., S/ 17,60) y un control del 5 nov. por S/ 17,60 en QA T13 Comercio Control. Estos tres registros sumaron S/ 59,80 de deuda antes de importar. Se usó Alimentación para la categorización masiva en la cuenta QA. [Alta](capturas/alta-configurada.png) · [Deuda inicial](capturas/tarjeta-antes-importar.png) · [Base antes de importar](capturas/deuda-base-control.png)

## Defectos

| ID y severidad | Reproducción, esperado y obtenido |
| --- | --- |
| T13-01 · Alta, bloquea despliegue | Con el reset local de `main`, ejecutar `npx supabase test db supabase/tests/database/category_type_test.sql`. Los casos 13 y 14 esperan SQLSTATE `23514` al clasificar un gasto con categoría de ingreso o una transferencia con categoría. El RPC T13 captura `integrity_constraint_violation` también al delegar al contrato anterior y devuelve `REJECTED/INVALID_STATEMENT_COMMAND`, por lo que pgTAP observa «caught: no exception». Ambos casos volvieron a verde al exponer el RPC anterior en una transacción diagnóstica local con `ROLLBACK`. El contraste conserva el resto del esquema de T13. |
| T13-02 · Alta | Importar agosto y septiembre con las primeras y segundas cuotas de IZI*ESCUELA DE MA y JURADO NACIONAL D. Después importar octubre y noviembre con las últimas cuotas de VIVE YA TRAVEL de S/ 218,40 y S/ 228,80. Se espera que las cuotas posteriores queden facturadas por el importe del banco. La confirmación dejó cuatro líneas pendientes con «Revisa el monto de la cuota y los pagos aplicados a la compra» y exigió omitirlas para continuar. Los importes facturados en el PDF son S/ 307,73, S/ 123,30, S/ 84,89 y S/ 68,37, respectivamente. Los principales acumulados del PDF superan el precio original impreso en los cuatro casos. [Septiembre](capturas/cuotas-banco-rechazadas.png) · [Octubre](capturas/cuota-banco-rechazada-oct.png) · [Noviembre](capturas/cuota-banco-rechazada-nov.png) |
| T13-03 · Alta | En agosto el PDF contiene dos compras MP*TOTALLIVE del 6 ago. por S/ 39,00 en seis cuotas. Para conservar ambas, en la segunda línea se eligió «Importar igual». En septiembre aparecen dos filas 02/06 que deberían poder asignarse una a cada compra. Ambas muestran «Varias coincidencias» y «Enlazar» carece de selección del destino. Se omitieron ambas filas de septiembre y octubre para seguir con el resto de la importación. [Dos coincidencias](capturas/cuotas-identicas-varias-coincidencias.png) |
| T13-04 · Alta para la conciliación de migración | Crear una Visa BCP para traer ciclos previos. Se necesita registrar la deuda inicial por moneda para que coincida con el banco al importar en modo histórico. El formulario solo permite seleccionar una moneda, la línea de crédito y las condiciones. La tarjeta abrió con S/ 0,00 y la comparación en USD quedó sin dato. [Alta](capturas/alta-sin-deuda-inicial.png) · [Resultado del alta](capturas/tarjeta-antes-importar.png) |
| T13-05 · Alta | En Mi dinero → Calendario financiero, abrir el 22 de enero de 2027 después de confirmar los siete ciclos. Se espera que aparezca la cuota 06/06 de MDOPAGO*MERCADO P que el cronograma agendó para ese día (S/ 28,35). El calendario presenta solo el vencimiento genérico de la tarjeta. El 22 de diciembre ocurre lo mismo. Esto coincide con que el calendario proyecta movimientos, cierres y vencimientos de tarjeta, cuotas de préstamos y recurrencias, sin proyectar las cuotas de tarjeta como eventos. [Cronograma](capturas/cronograma-enero-y-cuota-estimada.png) · [Enero](capturas/calendario-enero-dia22.png) · [Diciembre](capturas/calendario-diciembre-dia22.png) |
| T13-06 · Media | En el detalle de la tarjeta recién importada, abrir Cuotas. Se espera que los históricos se distingan de las obligaciones por pagar. La vista muestra S/ 59,80 de saldo pendiente y S/ 6.162,61 de «Vencidas», con TAMBO PACASMAYO histórico de mayo como primera cuota vencida. La deuda principal de Mi dinero sigue en S/ 59,80. [Cuotas](capturas/cuotas-vencidas-historicas.png) |
| T13-07 · Media | Confirmar el último ciclo y abrir «Ver resumen total». Se esperan los conteos y la comparación contra el último Saldo Total del banco por moneda. El total presenta los conteos y el archivo inválido. La comparación solo aparece en el resumen de cada ciclo. [Último ciclo](capturas/resumen-7.png) · [Resumen total](capturas/resumen-total.png) |

En agosto también se omitió una devolución de DLC*RAPPI PERU LIMA por S/ 4,41 porque la revisión no encontró la compra original. Se conservó el aviso y no se registró un ingreso manual para sortearlo. [Devolución pendiente](capturas/estado-4-reembolso-y-coincidencia.png)

## Casos del A16

| Caso | Resultado | Evidencia |
| --- | --- | --- |
| Selección múltiple, orden y archivo inválido | Pasó. Se eligió noviembre primero, luego el inválido y los demás ciclos en orden mezclado. El inválido quedó como aviso de lectura y la revisión avanzó de «Estado 1 de 7 · May 2026» a «Estado 7 de 7 · Nov 2026». Los siete ciclos se confirmaron. | [Selección](capturas/selector-ocho-archivos.png) · [Aviso y cola](capturas/cola-invalido-aislado.png) · [Inicio](capturas/estado-1-historico.png) · [Último ciclo](capturas/resumen-7.png) |
| Repetición | Pasó. Se volvió a escoger el PDF de noviembre. «Este estado ya lo importaste» impidió abrir otra revisión. | [Aviso](capturas/repetido-aviso.png) |
| Histórico y saldos | Pasó localmente. La revisión mostró el chip y la nota de importación sin efecto. Mi dinero conservó la deuda de la Visa en S/ 59,80 y los saldos disponibles que figuran abajo. | [Nota](capturas/estado-1-historico.png) · [Cuentas antes](capturas/cuentas-antes-importar.png) · [Cuentas después](capturas/cuentas-despues-importar.png) · [Deuda antes](capturas/deuda-base-control.png) · [Deuda después](capturas/tarjeta-despues-importar.png) |
| Una compra, seis cuotas | Pasó para MDOPAGO*MERCADO P del 29 jun., S/ 170,00. El PDF trae cuotas 01/06 a 05/06 entre julio y noviembre. Noviembre mostró la 05/06 enlazada al movimiento original. Movimientos contiene una sola compra por S/ 170,00 y el cronograma muestra la última cuota para enero. Las filas idénticas MP*TOTALLIVE requieren atención por T13-03. | [Enlace 05/06](capturas/nov-detalle-10.png) · [Compra única](capturas/compra-seis-cuotas-una-vez.png) · [06/06 agendada](capturas/cronograma-enero-y-cuota-estimada.png) |
| Compra en curso | Parcial. La revisión de una 03/12 mostró «Cuotas 1–3 facturadas · 9 pendientes» al probar la opción «Importar igual». Se restauró «Enlazar» antes de confirmar porque esa compra ya estaba en QA. Los siete ciclos reales, revisados en orden, ya contenían la primera cuota para ese plan. Quedó pendiente en el A16 confirmar un lote que comience tras la primera cuota. El caso sintético focalizado de pgTAP sí lo cubrió. | [Previsualización](capturas/cuotas-en-curso-previsualizacion.png) |
| TEA e importes facturados | Parcial. La revisión mostró «TEA 91.89 % · con interés» y la cuota 02/04 de VIVE YA TRAVEL fue registrada. Cuatro últimas cuotas de otros planes quedaron pendientes por T13-02. En particular, tras omitir la 04/04 de VIVE YA TRAVEL, el cronograma conservó S/ 57,57 e interés S/ 3,46 estimados frente a los S/ 68,37 e interés S/ 2,04 del banco. | [TEA](capturas/cuota-tea-interes.png) · [Rechazo 04/04](capturas/cuota-banco-rechazada-nov.png) · [Estimación persistida](capturas/cronograma-enero-y-cuota-estimada.png) |
| Calendario | Falló en el calendario financiero. Hay cuotas pendientes en el cronograma de la tarjeta y la deuda de Mi dinero se mantiene. El calendario no lista las cuotas de T13-05. | [Pendientes](capturas/cronograma-pendientes.png) · [Enero](capturas/calendario-enero-dia22.png) |
| Coincidencias manuales | Pasó. Los dos PedidosYa muestran el comercio, fecha, monto y Enlazar / Importar igual / Omitir. Se eligió Enlazar en ambos. Para S/ 17,60, el candidato fue PedidosYa y el gasto de otro comercio con la misma fecha e importe no intervino. | [Coincidencia del 3 nov.](capturas/nov-detalle-06.png) · [Coincidencia del 5 nov.](capturas/coincidencias-manuales-control.png) · [Sin duplicados](capturas/movimientos-pedidosya-1.png) |
| Pagos históricos | Parcial. PAGO BANCA MOVIL apareció como pago histórico y quedó desmarcado. Las cuentas permanecieron iguales. La Visa recién dada de alta carecía de pagos previos, así que «Cuenta origen» mostró «Elige una cuenta». Quedó pendiente comprobar la sugerencia con pagos anteriores asociados a la misma tarjeta. | [Pago](capturas/nov-detalle-07.png) · [Cuentas](capturas/cuentas-despues-importar.png) |
| Resumen por estado y total | Parcial. Los conteos de los siete cierres sumaron los valores del total. Cada resumen de estado mostró conciliación. Falta en el total según T13-07. | [Primer ciclo](capturas/resumen-1.png) · [Último ciclo](capturas/resumen-7.png) · [Total](capturas/resumen-total.png) |
| Análisis y Movimientos | Pasó localmente. En noviembre Análisis muestra Seguros por S/ 10,12 y atribuye el gasto al Seguro de Desgravamen importado. Movimientos contiene 11 compras de DLC*PEDIDOSYA FOOD en la Visa QA, las mismas 11 de los PDFs por fecha de consumo (3 en septiembre, 6 en octubre, 2 en noviembre). Son nueve históricas y dos manuales enlazadas. | [Categorías](capturas/analisis-noviembre-categorias.png) · [Comercio](capturas/analisis-noviembre-comercio.png) · [Movimientos 1](capturas/movimientos-pedidosya-1.png) · [Movimientos 2](capturas/movimientos-pedidosya-2.png) |
| Marca histórica, asientos y cuotas en remoto | Bloqueado por T13-01. SQL de solo lectura, acotado al alias y sufijo de la tarjeta QA y unido por propietario, confirmó una tarjeta, tres movimientos manuales, tres asientos y tres cuotas ordinarias. El servidor carece de la columna histórica y no recibió movimientos históricos. En Docker pgTAP comprobó la marca, cero asientos y enlace a un solo cronograma. | [Estado local en la release](capturas/movimiento-historico-categoria.png) |

## Conciliación final

| Ciclo | Nuevos | Históricos | Enlazados | Cuotas marcadas | Cuotas agendadas | Omitidos | Saldo Total BCP PEN | Saldo Total BCP USD |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| [Mayo](capturas/resumen-1.png) | 0 | 3 | 0 | 0 | 0 | 0 | 403,78 | 20,53 |
| Junio | 0 | 21 | 0 | 0 | 0 | 2 | 374,72 | 24,35 |
| Julio | 0 | 29 | 0 | 1 | 5 | 2 | 819,81 | 24,16 |
| [Agosto](capturas/resumen-4.png) | 0 | 52 | 1 | 9 | 24 | 4 | 2.072,86 | 24,49 |
| [Septiembre](capturas/resumen-5.png) | 0 | 23 | 5 | 8 | 24 | 6 | 744,62 | 0,00 |
| [Octubre](capturas/resumen-6.png) | 0 | 24 | 7 | 7 | 0 | 4 | 789,46 | 0,00 |
| [Noviembre](capturas/resumen-7.png) | 0 | 26 | 7 | 7 | 3 | 6 | 1.223,83 | 47,20 |
| [Total de la cola](capturas/resumen-total.png) | 0 | **178** | **20** | **32** | **56** | **24** | — | — |

Los conteos de cuotas registran acciones durante cada ciclo. Una cuota agendada puede quedar marcada en un ciclo posterior. El PDF inválido quedó fuera de los conteos de movimientos.

| Mi dinero | Antes | Después | Variación |
| --- | ---: | ---: | ---: |
| Visa QA T13, deuda PEN | S/ 59,80 | S/ 59,80 | S/ 0,00 |
| Visa QA T13, línea disponible PEN | S/ 3.799,20 | S/ 3.799,20 | S/ 0,00 |
| Disponible PEN total | S/ 1.102,32 | S/ 1.102,32 | S/ 0,00 |
| Bancos PEN | S/ 1.747,57 | S/ 1.747,57 | S/ 0,00 |
| Efectivo PEN | -S/ 645,25 | -S/ 645,25 | S/ 0,00 |
| Disponible USD total | US$ 23,01 | US$ 23,01 | US$ 0,00 |
| Bancos USD | US$ 23,01 | US$ 23,01 | US$ 0,00 |
| Efectivo USD | US$ 0,00 | US$ 0,00 | US$ 0,00 |

Al cierre de noviembre, Kipu mostró S/ 59,80 frente a S/ 1.223,83 del banco, diferencia de S/ 1.164,03. Para US$ 47,20 del banco, Kipu mostró «Sin comparación» porque la tarjeta QA tiene moneda PEN. La diferencia PEN existía antes de confirmar el histórico por las condiciones de alta descritas arriba. [Conciliación de noviembre](capturas/resumen-7.png)

## Cierre

Se borraron las ocho copias de prueba del A16 y se verificó que la carpeta temporal de Descargas desapareció. Los siete originales permanecen en su ubicación privada. El A16 quedó en Mi dinero, tema claro y las tres escalas de animación en 1.0. Se ejecutó `npx supabase stop` y no quedaron contenedores del stack local de Kipu. Los registros históricos del A16 permanecen en la sesión QA y su confirmación remota queda pendiente. [Estado final del A16](capturas/cierre-mi-dinero.png)
