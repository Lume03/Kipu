# T12 · Despliegue y QA de Camayoc AI en el Galaxy A16

Prueba sobre `main` en `b03e3858`, con el Galaxy A16 `RFGL70J9E2T` y la sesión QA de T10/T11. Matriz de [T12](../../planificacion/T12-camayoc-ai-ideas.md). La integración entregó 2.637 pruebas JVM y 72 pruebas Deno en verde. QA sin TalkBack.

## Despliegue

| Punto | Resultado |
| --- | --- |
| Supabase local | Docker Desktop 29.8.0. `npx supabase start` y `npx supabase db reset` completados. El reset aplicó `20261201202711_movement_receipt_keys.sql`. `npx supabase test db` pasó 1.732 comprobaciones de 90 archivos, incluido `movement_receipt_keys.test.sql`. |
| Migración remota | La tabla y la versión estaban ausentes. La Management API aplicó el DDL y registró `20261201202711` como `movement_receipt_keys` en la misma transacción. El SQL registrado coincide con el archivo local. Se notificó a PostgREST para recargar el esquema. |
| Catálogo remoto | RLS habilitado y forzado, política `movement_receipt_keys_select_owner`, PK y FK por propietario y movimiento, e índice de búsqueda por propietario y clave. `authenticated` tiene lectura y ejecución del RPC de cuatro argumentos. `anon` carece de esos permisos. |
| Advisors | Seguridad reportó el aviso de `SECURITY DEFINER` ejecutable por `authenticated` para las dos sobrecargas de `replace_movement_line_items`. Rendimiento señaló un índice sin uso en `movement_receipt_keys` inmediatamente después del despliegue. |
| Edge Function | `kipu-agent` **v24 activa** en `tnvapmertsncbslafoug`. Se desplegaron v23 y v24 con `--use-api`. Un POST sin sesión devolvió HTTP **401** y código `UNAUTHENTICATED` en ambas versiones. |
| Release R8 | Firma Android Debug vía `androidComponents.finalizeDsl`, comprobada con `apksigner` contra la APK de T11. Las dos instalaciones con `adb -s RFGL70J9E2T install -r` y la compilación `speed-profile` terminaron correctamente. SHA-256 de la APK final `ace89e765708256381acfe39e837b6377d2bbc013aa551a0b62b1aecacb6c682`. |
| Room 47 → 48 | La actualización abrió Mi dinero con la misma sesión, las cuentas QA y S/ 1.211,32 disponibles antes de registrar los datos T12. Las consultas recuperaron productos de T10/T11. [Antes](capturas/instalacion-antes.png) · [Después](capturas/instalacion-despues.png) |
| Supabase local al cierre | `npx supabase stop` detuvo el stack local de Kipu. |

## QA en el A16

| Punto | Resultado | Capturas |
| --- | --- | --- |
| 1 · Gaseosas | Respondió S/ 4,50 por una Inca Kola en Tambo con los datos previos de QA. | [Gaseosas](capturas/productos-gaseosas.png) |
| 1 · Leche | Las boletas QA agregaron leche entera a S/ 4 por unidad en Tambo y a S/ 6 en Plaza Vea. El reporte combinó los datos nuevos con dos líneas previas de leche evaporada. Mostró S/ 28,40 en total y situó Tambo primero por precio bajo. | [Comparación](capturas/productos-leche.png) |
| 1 · Tambo y sin datos | Tambo mostró ocho unidades y S/ 38,60, con Agua San Luis primera por cantidad. «Trufas marcianas» devolvió el estado vacío y pidió adjuntar una boleta. | [Tambo](capturas/productos-tambo.png) · [Sin datos](capturas/productos-sin-datos.png) |
| 2 · QR válido | Tambo por S/ 27 y tres productos. SQL confirmó la clave de prueba `20131312955/B001-71485123` y la fecha del 1 dic. Reenviar la misma imagen mostró «Posible duplicado». Se dejó la segunda propuesta sin confirmar. | [Propuesta](capturas/qr-valido.png) · [Registro](capturas/qr-valido-registrado.png) · [Duplicado](capturas/qr-duplicado.png) |
| 2 · Contradicción y fallback | Otra boleta imprimía S/ 24 y 30 nov. El QR fijó PEN, S/ 25 y 1 dic. Camayoc avisó del descuadre con los productos de S/ 24. La boleta de Plaza Vea sin QR leyó S/ 16, 1 dic. y dos productos por OCR y se registró. | [QR autoritativo](capturas/qr-contradice.png) · [Fallback](capturas/qr-sin-qr.png) · [Registro](capturas/qr-sin-qr-registrado.png) |
| 3 · Separar por categoría | La revisión mostró dos grupos y el ajuste para conservar el total del QR. Descartar volvió a la propuesta y SQL confirmó cero filas para esa clave. Al reabrir y pulsar «Guardar 2», Movimientos mostró S/ 17 y S/ 8 para Tambo, ambos en Efectivo. SQL de solo lectura confirmó dos gastos PEN del 1 dic. con el mismo comercio, la misma cuenta y la misma clave `20131312955/B001-71485124`. | [Propuesta](capturas/separacion-propuesta.png) · [Hogar](capturas/separacion-grupo-1.png) · [Alimentación](capturas/separacion-grupo-2-categoria.png) · [Cancelar](capturas/separacion-cancelada.png) · [Guardar](capturas/separacion-guardada.png) · [Movimientos](capturas/separacion-movimientos.png) |
| 4 · Avisos | El worker publicó un aviso de QA IA Comida control con S/ 381,20 de S/ 401,00 (95 %). En Ajustes se desactivó y reactivó «Avisos de Camayoc». Se forzaron el resumen y una alerta de QA IA Comida con privacidad activa. Ambos ocultaron importes. Al tocarlos, Camayoc cargó la pregunta correspondiente en el campo de texto y esperó el envío. | [Alerta con importes](capturas/avisos-alerta.png) · [Borrador](capturas/avisos-borrador.png) · [Desactivado](capturas/avisos-desactivados.png) · [Privacidad](capturas/avisos-activos-privacidad.png) · [Resumen](capturas/avisos-resumen-privado.png) · [Borrador semanal](capturas/avisos-resumen-borrador.png) · [Alerta privada](capturas/avisos-alerta-privada.png) · [Borrador de alerta privada](capturas/avisos-alerta-privada-borrador.png) |
| 5 · Metas | Con S/ 200 al mes, QA IA Viaje Cusco mostró 15 meses y marzo de 2028. Para junio de 2027 mostró seis meses y S/ 483,34 al mes. La meta inventada devolvió el estado vacío. Cancelar volvió a la proyección con S/ 100. Confirmar S/ 7 desde QA IA BBVA mostró «Aporte guardado». | [Mensual](capturas/meta-aporte-mensual.png) · [Junio](capturas/meta-junio.png) · [Inexistente](capturas/meta-inexistente.png) · [Borrador](capturas/meta-aporte-borrador.png) · [Cancelar](capturas/meta-aporte-cancelado.png) · [Confirmar](capturas/meta-aporte-confirmar.png) · [Saldo actualizado](capturas/meta-aporte-saldo.png) |
| 6 · Widget | Se colocaron dos instancias en el launcher, una 2×1 y otra 4×1. En ambos tamaños, Chat abrió Camayoc, Gasto abrió el formulario y Boleta abrió el selector de fotos. Cada acción se verificó con proceso activo y en frío usando `am kill` y `pidof`. En 4×1 se verificó el disponible con máscara y con importe. Ambos tamaños se probaron en claro y oscuro. | [Ambos tamaños](capturas/widget-ambos.png) · [2×1 claro](capturas/widget-2x1-claro.png) · [2×1 oscuro](capturas/widget-2x1-oscuro.png) · [4×1 claro](capturas/widget-4x1-visible.png) · [4×1 oscuro](capturas/widget-4x1-oscuro.png) · [4×1 con máscara](capturas/widget-4x1-privado.png) |
| Regresión T10/T11 | Top 3 mostró Plaza Vea (S/ 241,20), Tambo (S/ 120,40) y Chifa (S/ 33,00), con S/ 394,60 en conjunto. El ritmo mostró S/ 449,20 al 1 dic. frente a S/ 25,10 al 1 nov. «Gasté 30 en Tambo» preguntó el medio de pago y quedó como propuesta. | [Top 3](capturas/regresion-top3.png) · [Ritmo](capturas/regresion-ritmo.png) · [Pago](capturas/regresion-tambo-pago.png) |

| Grupo sincronizado | Gasto PEN | Línea remota | Cantidad | Importe de la línea PEN |
| --- | ---: | --- | ---: | ---: |
| Hogar | 17,00 | Jabón de tocador | 1 | 16,00 |
| Alimentación | 8,00 | Leche entera 1 L | 2 | 8,00 |

La consulta unió `movement_receipt_keys`, `transactions` y `movement_line_items` por propietario e identificador del movimiento, acotada a los correlativos sintéticos. [Detalle Hogar](capturas/separacion-detalle-primero.png) · [Detalle Alimentación](capturas/separacion-detalle-segundo.png)

| Widget | Proceso activo | Proceso ausente al tocar |
| --- | --- | --- |
| 2×1 | [Chat](capturas/widget-2x1-chat-caliente.png) · [Gasto](capturas/widget-2x1-gasto-caliente.png) · [Boleta](capturas/widget-2x1-boleta-caliente.png) | [Chat](capturas/widget-2x1-chat-frio.png) · [Gasto](capturas/widget-2x1-gasto-frio.png) · [Boleta](capturas/widget-2x1-boleta-frio.png) |
| 4×1 | [Chat](capturas/widget-4x1-chat-caliente.png) · [Gasto](capturas/widget-4x1-gasto-caliente.png) · [Boleta](capturas/widget-4x1-boleta-caliente.png) | [Chat](capturas/widget-4x1-chat-frio.png) · [Gasto](capturas/widget-4x1-gasto-frio.png) · [Boleta](capturas/widget-4x1-boleta-frio.png) |

### Forzado de avisos

El job se identificó como `#CamayocNoticeWorker#` en `dumpsys jobscheduler`. Se ejecutó con `cmd jobscheduler run -f -u 0 -n androidx.work.systemjobscheduler com.kipu.app <id>`. El ID cambia al reprogramar. Con Wi-Fi y hora automática desactivados temporalmente, se usó el lunes 7 dic. a las 09:15 de Lima para el resumen y el martes 8 a las 09:15 para la alerta. Entre ambas pruebas se reabrió Kipu tras `am force-stop` para recuperar el job de WorkManager. Después de cada prueba se restauraron la hora del 1 dic., la configuración de hora automática y el Wi-Fi. La cuenta QA conserva la marca de entrega del 8 dic., por lo que el worker omitirá avisos hasta superar ese día.

## Defectos corregidos

- En v23 el modelo asignó «Tiendas de conveniencia» a toda la compra mixta. La instrucción de v24 separa la categoría general de la clasificación individual por producto. La regresión de QR falló antes del cambio y pasó después. Pasaron 65 pruebas Deno y se verificó la separación en la misma boleta.
- Al abrir «Separar por categoría», la release inicial cerró la app porque el formulario recibió borradores antes del contexto de cuentas y categorías. El estado de revisión ahora publica ambos juntos después de cargar el contexto. Una sola ejecución de Gradle pasó 31 pruebas JVM focalizadas y compiló la segunda release R8. Tras reinstalar, se verificaron la cancelación, la confirmación y la sincronización de los dos gastos.

## Pendientes y cierre

- El teclado apareció al abrir la revisión de boleta en la APK final. Se ocultó con Atrás y la revisión continuó con los dos movimientos intactos. [Teclado en revisión](capturas/separacion-grupos.png)
- La prueba de duplicado usó la sesión existente y la misma imagen. Queda la variante con una instalación limpia que recupere la clave desde remoto.
- Se conservaron los cuatro gastos de boletas QA, la reserva de S/ 7 y los widgets 2×1 y 4×1.
- El A16 quedó en Mi dinero, en tema claro, con las tres escalas de animación en `1.0`, hora automática y Wi-Fi restaurados. [Cierre](capturas/cierre-mi-dinero.png)
