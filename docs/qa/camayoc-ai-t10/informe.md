# T10 · Integración y QA de Camayoc AI

Galaxy A16 `RFGL70J9E2T` por USB, 1 de diciembre de 2026, `main` sobre `c871292d` con las correcciones de este informe. Ajustes → Perfil no muestra el correo. Los dos alias de cuenta QA visibles en el A16 corresponden al mismo propietario remoto y `luquealonso25@gmail.com` no figura en el proyecto consultado. La sesión existente continuó activa durante la instalación y la prueba.

## Migración, despliegue e instalación

| Verificación | Resultado | Evidencia |
| --- | --- | --- |
| 1 · Supabase local | Docker Desktop respondió. El reset aplicó las 137 migraciones y pgTAP pasó 1.723 comprobaciones en 89 archivos, incluidas las 18 de `movement_line_items`. | `npx supabase start`, `npx supabase db reset`, `npx supabase test db` |
| 2 · Migración remota | La versión y la tabla estaban ausentes antes de aplicar. La Management API registró `20261201143000` como `movement_line_items` en la misma transacción que el DDL. El SQL registrado coincide con el archivo local. Se notificó a PostgREST. | Consulta al catálogo y al historial de migraciones |
| 2 · Contrato remoto | Confirmados RLS forzado, política `movement_line_items_select_owner`, clave única `(transaction_id, position)`, índices de propietario/transacción y moneda, y RPC `replace_movement_line_items(uuid,jsonb,uuid)`. Confirmado `EXECUTE` para `authenticated` y ausencia de ese permiso para `anon`. | Consulta al catálogo remoto |
| 2 · Advisors | Seguridad mostró el aviso por el RPC `SECURITY DEFINER` expuesto a `authenticated` y un aviso informativo por el registro interno sin políticas de acceso directo. El RPC valida `auth.uid()` y la propiedad antes de escribir. Rendimiento marcó como aún sin uso los tres índices añadidos para las claves foráneas. | Advisors de seguridad y rendimiento después de aplicar |
| 3 · Edge Function | `kipu-agent` **v21 activa** en `tnvapmertsncbslafoug`, desplegada con `--use-api`. El smoke sin sesión respondió HTTP 401 `UNAUTHENTICATED`. | Management API y POST sin credenciales |
| 4 · Instalación inicial | Release R8 firmada con debug, `adb install -r` y `speed-profile` correctos. Room pasó de 46 a 47 al abrir y se conservaron la sesión, las cuentas QA y las conversaciones existentes. | [Antes](capturas/instalacion-antes.png) · [Después](capturas/instalacion-despues.png) · [Historial](capturas/a-confirmado-historial.png) |
| 6 · Reinstalación | Con la corrección de sesión pasaron 44 pruebas JVM del asistente y se compiló de nuevo la release R8. Tras `adb install -r` y `speed-profile`, la consulta de ahorro respondió con la sesión existente. El cambio fue Android y la función desplegada quedó en v21. | [Consulta en la APK final](capturas/reinstalacion-consulta.png) |
| 7 · Cierre | Tema claro restablecido y escalas de ventana, transición y animador en 1.0. El A16 quedó en Mi dinero. `npx supabase stop` detuvo el stack local de Kipu. | [Mi dinero](capturas/cierre-mi-dinero.png) |

La integración partía de 66 pruebas Deno y 1.056 JVM aprobadas. SHA-256 de la APK final instalada `e9946845bf53aa4e6562ddcde99560213642b91d8c8e3f8e222fd892144327f6`.

## A16 · Propuestas y boletas

| Caso | Resultado | Capturas |
| --- | --- | --- |
| Propuesta completa y cancelación | Pasó. El gasto KFC de S/ 18.67 muestra Editar y Confirmar juntos. Cerrar el formulario conserva ambos botones. | [Propuesta](capturas/a-propuesta-completa.png) · [Hoja](capturas/a-editar-formulario.png) · [Cancelación](capturas/a-editar-cancelar.png) |
| Confirmación única e historial | Pasó. Confirmar cambia la tarjeta a «Registrado · Ver movimiento». El enlace abre el detalle y el estado registrado persiste al reabrir el historial. SQL devolvió una sola transacción para la nota de prueba. | [Registrado](capturas/a-confirmado.png) · [Historial](capturas/a-confirmado-historial.png) · [Detalle](capturas/a-confirmado-detalle.png) |
| Guardado desde Editar | Pasó. Guardar el gasto de S/ 14.23 cambia la propuesta a «Registrado». SQL devolvió una sola transacción para la nota de prueba. | [Guardado](capturas/a-editar-guardado.png) |
| Pago faltante en texto | Pasó. «Gasté 30 en Tambo» pregunta «¿Con qué pagaste?». El chip de QA IA BBVA completa la propuesta y Confirmar la registra. | [Chips](capturas/a-tambo-pregunta-pago.png) · [Resumen](capturas/a-tambo-resumen.png) · [Registrado](capturas/a-tambo-confirmado.png) |
| Comercio faltante en texto | Pasó. «¿Dónde fue?» acepta «QA IA T10 Bodega Nube». Ante la categoría pendiente, seleccioné Cafeterías en el formulario. | [Pregunta](capturas/a-comercio-pregunta.png) · [Respuesta](capturas/a-comercio-resuelto.png) · [Guardado](capturas/a-editar-guardado.png) |
| Boleta Tambo | Pasó. Tabla con cantidad e importe, cinco productos y S/ 26.10. El detalle muestra «5 productos» y permite desplegar la tabla. | [Propuesta](capturas/a-boleta-tambo.png) · [Registrado](capturas/a-boleta-tambo-registrado.png) · [Detalle expandido](capturas/a-boleta-tambo-detalle.png) |
| Boleta chifa sin logo | Pasó. Conservó «CHIFA QA IA LOTO», tres filas y S/ 33.00. | [Propuesta](capturas/a-boleta-chifa.png) · [Registrado](capturas/a-boleta-chifa-registrado.png) |
| Boleta larga con descuadre | Pasó. Plaza Vea mantuvo S/ 112.60 como total impreso frente a S/ 111.10 en 15 filas. El formulario permitió editar un producto y mostró el descuadre. Se guardó la nota «QA IA T10 nota libre» separada de la tabla. | [Propuesta](capturas/a-boleta-super.png) · [Fila editada](capturas/a-boleta-super-edicion.png) · [Aviso](capturas/a-boleta-super-aviso.png) · [Nota](capturas/a-boleta-super-nota.png) · [Registrado](capturas/a-boleta-super-registrado.png) |
| Boleta sin medio de pago | Pasó. Mostró dos productos y preguntó por el pago. Se eligió QA IA BBVA y se registró el gasto de S/ 12.30. | [Pregunta](capturas/a-boleta-sin-pago.png) · [Registrado](capturas/a-boleta-pago-registrado.png) |
| Boleta con comercio ilegible | Pasó. Mostró dos productos y preguntó «¿Dónde fue?». Al responder Starbucks, completó la propuesta y se confirmó S/ 21.70. | [Pregunta](capturas/a-boleta-sin-comercio.png) · [Resumen](capturas/a-boleta-comercio-resuelto.png) · [Registrado](capturas/a-boleta-comercio-registrado.png) |
| Sincronización de productos | Pasó. La consulta de solo lectura, acotada al propietario QA y unida por propietario y transacción, devolvió 27 filas de los cinco movimientos. En Plaza Vea comprobó tanto «ARROZ EXTRA 1 KG QA» en los ítems como la nota libre en el movimiento. | [Boletas sintéticas cargadas](capturas/a-boletas-galeria.png) · Resultados SQL en la tabla siguiente |

| Boleta | Movimiento (PEN) | Filas remotas | Suma remota (PEN) |
| --- | ---: | ---: | ---: |
| Tambo | 26.10 | 5 | 26.10 |
| Chifa | 33.00 | 3 | 33.00 |
| Plaza Vea | 112.60 | 15 | 111.10 |
| Sin medio de pago | 12.30 | 2 | 12.30 |
| Sin comercio legible | 21.70 | 2 | 21.70 |

## A16 · Consejos, gráficos y regresión T9

| Caso | Resultado | Capturas |
| --- | --- | --- |
| «¿En qué se va mi dinero?» | Pasó también con «dinreo». S/ 268.60 al 1 de diciembre y S/ 0.00 al 1 de noviembre. La respuesta citó S/ 112.60 en Supermercados y S/ 68.40 en Tiendas de conveniencia. Las cifras de diciembre coinciden con Análisis y el uso del presupuesto QA de Alimentación. | [Claro](capturas/b-distribucion-claro.png) · [Oscuro](capturas/b-distribucion-oscuro.png) · [Comercios y seguimiento](capturas/b-distribucion-comercios.png) · [Análisis](capturas/b-analisis-diciembre.png) · [Planificación](capturas/b-planificacion.png) |
| «¿Cómo puedo ahorrar más?» | Pasó con «ahorar». Mostró pagos recurrentes y gastos hormiga. El pago de S/ 99.00 estima S/ 24.75 de ahorro. Cuatro compras pequeñas de Transporte por S/ 35.09 estiman S/ 8.77 y cinco de Alimentación por S/ 33.04 estiman S/ 8.26. El texto sugirió revisar esas categorías y suscripciones, y separar una meta de ahorro. | [Oportunidades](capturas/b-ahorro.png) |
| «¿Qué presupuestos me recomiendas?» | «Presupuetos» abrió la tarjeta con el estado de historial insuficiente. Después de registrar un gasto QA de Cine por S/ 45.00 el 15 de septiembre, la tarjeta mostró el promedio de tres meses. Compras pasó de S/ 144.43 de promedio a S/ 145.00 de límite sugerido. Hogar mostró S/ 53.77 y S/ 55.00. El texto citó ambos límites correctamente. | [Sin historial](capturas/b-presupuestos.png) · [Dato QA de septiembre](capturas/b-historial-qa.png) · [Sugerencias](capturas/b-presupuestos-con-historial.png) |
| Creación de presupuesto | Pasó. «Proponer presupuesto» abrió la tarjeta de Compras. Editar y Confirmar precargaron Compras, PEN, S/ 145.00 y periodo mensual. Se creó desde el formulario. Un segundo Confirmar frenó la duplicación con «Los datos cambiaron». Renombré el presupuesto creado a «QA IA T10 Compras» en Planificación. | [Propuesta](capturas/b-presupuesto-propuesta.png) · [Editar](capturas/b-presupuesto-editar.png) · [Confirmar](capturas/b-presupuesto-confirmar.png) · [Creado](capturas/b-presupuesto-creado.png) · [Segundo intento](capturas/b-presupuesto-reuso.png) · [Planificación](capturas/b-planificacion.png) |
| «¿Cómo voy este mes?» | Pasó con «ete mes» y con la frase completa. Tendencia de seis meses en claro y oscuro. Diciembre al día S/ 268.60 y noviembre cerrado S/ 1,495.67, ambos contrastados con Análisis. Septiembre muestra S/ 45.00 tras agregar el dato QA. La proyección aparece como «Sin datos» el día 1, según el umbral del día 7. | [Claro](capturas/b-ritmo-claro.png) · [Oscuro](capturas/b-ritmo-oscuro.png) · [Análisis de noviembre](capturas/b-analisis-noviembre.png) |
| Sugerencias de seguimiento | Pasó. Los chips aparecen tras la distribución y la tendencia. Desde la tendencia, «¿En qué se va mi dinero?» abrió la distribución con el mismo total. | [Chips](capturas/b-seguimiento.png) · [Respuesta](capturas/b-seguimiento-respuesta.png) |
| T9 · Top 3 comercios | Pasó. Plaza Vea S/ 112.60, Tambo S/ 68.40 y Starbucks S/ 21.70 suman S/ 202.70. El periodo completo conserva S/ 268.60. | [Top 3](capturas/t9-top3.png) |
| T9 · Inventario | Pasó. «Qué cuentas tengo» devolvió seis cuentas con S/ 1,359.02 y US$ 24.01 disponibles. | [Cuentas](capturas/t9-cuentas.png) |
| T9 · Registro en efectivo | Pasó. El gasto KFC de S/ 18.67 figura en Efectivo con la nota QA del mensaje. | [Detalle](capturas/a-confirmado-detalle.png) |

## Defectos corregidos

- La prueba de productos se detenía al cambiar a `authenticated` porque el rol carecía de ejecución sobre el helper temporal. Se concedió el permiso en la propia prueba. La migración fuerza RLS en ambas tablas nuevas y añade el índice de su clave foránea de moneda.
- La suite general detectó diferencias previas a T10. La prueba de billeteras ahora comprueba el rechazo explícito del trigger y conserva la comprobación de la clave de propietario. La prueba de seguridad incluye el registro interno de recurrencias en su inventario de tablas sin acceso directo y documenta la clave foránea de recurrencias pendiente de índice.
- Al vencer la sesión, una consulta de Camayoc quedó como «No se envió» con la sesión local aún disponible. Reabrir la app recuperó el acceso. El cliente ahora utiliza la renovación existente antes de enviar si falta una sesión vigente y mantiene la comprobación del propietario. La regresión cubre renovación correcta y rechazo de otro propietario. [Fallo observado](capturas/b-ritmo-sesion.png) · [Consulta tras reabrir](capturas/b-ritmo-oscuro.png)

## Pendientes y preguntas de producto

- La expiración se reprodujo en el A16 antes del ajuste y se simuló con éxito en JVM después del ajuste. En el A16 se verificó el envío en la APK corregida con una sesión vigente. Queda por repetir el vencimiento natural con la APK final.
- En el teléfono se verificó el estado de proyección del día 1. Queda por observar allí el importe proyectado a partir del día 7.
- Camayoc y Análisis agrupan los comercios sin catálogo como «Sin comercio identificado». En esta prueba agruparon S/ 47.23, incluidos Chifa y Bodega Nube, cuyos nombres se conservan en el detalle. ¿Se deben separar por nombre en los rankings?
- Una propuesta de presupuesto ya creada mantiene los botones en el historial. La validación impide volver a crearla. ¿Debe pasar a «Registrado» con enlace al presupuesto igual que los movimientos?
- Queda como deuda previa a T10 el índice de `internal.recurring_payment_resolutions(recurrence_id)`.
