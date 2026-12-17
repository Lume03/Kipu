# QA de sincronización de pagos de deuda — Galaxy A16

**Resultado: bloqueado antes de abrir Kipu.** Android mostró **«Kipu continúa fallando»**. La corrección de sincronización no queda validada ni refutada por esta ejecución.

16 de diciembre de 2026 (Lima) · Galaxy A16 `RFGL70J9E2T` · APK debug de `ba59ca68`, que incluye `235bc296` y `5d54a3eb`.

| Paso | Esperado | Observado y veredicto |
| --- | --- | --- |
| Preparación | Compilar, instalar sobre la versión previa y abrir conservando la sesión QA. | **Fallo al arrancar.** `gradlew.bat :app:assembleDebug --max-workers=4` terminó en `BUILD SUCCESSFUL`. `adb -s RFGL70J9E2T install -r app/build/outputs/apk/debug/app-debug.apk` devolvió `Success`. Dos lanzamientos terminaron en una excepción antes de mostrar la interfaz; no se pudo verificar la sesión. [Captura del bloqueo](01-bloqueo-arranque.png). |
| 1. Recuperación de `QA_YAPECREDITO` | Recuperar la versión del servidor si hacía falta; confirmar saldos, anulaciones y ausencia de movimientos pendientes. | **No ejecutado.** No se pudo abrir el detalle ni observar el estado actual de la deuda anterior. |
| 2a. Pago general de `QA_YAPECREDITO2` | Crear la deuda QA y confirmar un pago general sincronizado. | **No ejecutado.** No se creó la deuda ni se registró el pago. |
| 2b. Anular y pagar ambas cuotas | Anular desde Movimientos e inmediatamente registrar la cuota 1 desde el detalle y la 2 desde el formulario de movimiento. | **No ejecutado.** No se emitieron movimientos. |
| 2c. Convergencia en línea | Ambas cuotas pagadas, deuda y movimientos sincronizados; reducción de capital igual al capital de las dos cuotas y débito neto en QA_Yape de S/ 536.88. | **No ejecutado.** Sin cambios de saldo ni evidencia de sincronización. |
| 3. Variante sin conexión | Anular y volver a pagar una cuota sin conexión; sincronizar al reconectar sin alterar el saldo neto. | **No ejecutado.** No se activó el modo avión. |
| 4. Contraste tras reiniciar (opcional) | Confirmar los mismos importes en otra pantalla tras reiniciar. | **No ejecutado.** El relanzamiento reprodujo el fallo de inicio. |
| 5. Limpieza | Anular los pagos nuevos si procede; dejar la fuente en 1.0 y el modo avión desactivado. | **Aprobado.** No hubo pagos nuevos que anular. Se comprobaron `font_scale=1.0` y `airplane_mode_on=0`. |

## Evidencia del fallo de inicio

El búfer de fallos de Android registró dos excepciones fatales (19:21:56 y 19:22:04):

```text
FATAL EXCEPTION: main
java.lang.RuntimeException: Unable to create application com.kipu.app.KipuApplication
Caused by: kotlin.UninitializedPropertyAccessException: lateinit property workerFactory has not been initialized
    at com.kipu.app.KipuApplication.getWorkerFactory(KipuApplication.kt:24)
    at com.kipu.app.KipuApplication.getWorkManagerConfiguration(KipuApplication.kt:49)
    ...
    at com.kipu.app.feature.plans.di.PlansModule$Companion.workManager(PlansModule.kt:48)
    ...
    at com.kipu.app.Hilt_KipuApplication.hiltInternalInject(Hilt_KipuApplication.java:52)
```

La traza muestra que la inyección de Hilt solicita la configuración de WorkManager antes de que `workerFactory` esté inicializado. No identifica por sí sola el commit que introdujo el fallo. No se volvió a observar el mensaje anterior «No sincronizado — Hay cambios locales que requieren revisión»: el diálogo de arranque impidió llegar al detalle.

Solo se usó el A16. No se ejecutaron pruebas instrumentadas, no se desinstaló la app, no se borraron datos y no se modificó código. Queda pendiente repetir los pasos 1–4 con un APK que arranque e incluya ambas correcciones.

## Segunda ejecución — APK con la corrección de inicio (`f59d033e`)

**Resultado:** inicio, flujo en línea y variante sin conexión aprobados en la UI para la deuda nueva. La recuperación de la deuda anterior fue parcial: desapareció el aviso de la deuda, pero quedaron cuatro movimientos históricos con «No se pudo sincronizar».

Se usó el APK que ya estaba instalado en el mismo A16, sin recompilar ni reinstalar. **Inicio aprobado:** la aplicación abrió con la sesión QA existente. [Inicio](02-inicio-restaurado.png).

| Paso | Esperado | Observado y veredicto |
| --- | --- | --- |
| 1. Recuperación | Restaurar la versión del servidor, conservar las anulaciones y no dejar movimientos pendientes. | **Parcial.** Antes: «No sincronizado» y «Hay cambios locales que requieren revisión.». Al tocar «Usar la versión del servidor», desapareció el aviso y quedaron S/ 1,500.00 de capital pendiente, 0 de 6 cuotas pagadas y cuota 1 vencida por S/ 268.44. El pago general siguió «Anulado», pero las cuatro filas de capital e interés de cuotas previas dejaron de figurar «Anulado» y quedaron «No se pudo sincronizar». No aparecen pendientes indefinidamente en esas filas, pero tampoco se recuperó todo el historial. La versión se solicitó desde la app; no se consultó el servidor por separado. [Antes](03-recuperacion-antes.png) · [Después](04-recuperacion-despues.png) · [Historial](05-recuperacion-historial.png). |
| Preparación de la deuda nueva | Seis cuotas fijas de S/ 268.44 con primera cuota vencida ayer y QA_Yape con fondos. | **Aprobado.** Se ajustó únicamente QA_Yape de S/ 0.00 a S/ 800.00. Para liberar un cupo Free se condonó el saldo de S/ 1,500.00 de la deuda QA anterior después de capturar su recuperación. Se creó `QA_YAPECREDITO2` por S/ 1,500.00 sin duplicar el desembolso, con primer vencimiento el 15 dic. [QA_Yape](06-yape-base.png) · [Cupo](07-cupo-qa.png) · [Configuración](08-nueva-configuracion.png) · [Deuda nueva](09-nueva-base.png). |
| 2a. Pago general | Registrar S/ 268.44 como «Pago general (sin cuota)» y esperar la sincronización visible. | **Aprobado en UI.** La fila apareció sin etiqueta de pendiente ni error (la UI no muestra una etiqueta positiva de sincronización). [Formulario](10-general-formulario.png) · [Historial](11-general-sin-etiqueta.png). |
| 2b. Anular y pagar las cuotas | Anular el pago general desde Movimientos y, sin esperar su confirmación remota, registrar la cuota 1 desde Detalle y la cuota 2 desde el formulario de movimiento. | **Aprobado en UI.** La anulación devolvió S/ 268.44 (el formulario siguiente mostró otra vez S/ 800.00). Se registraron cuotas 1 y 2 de S/ 268.44 cada una; el historial inmediatamente posterior mostró «Anulado» para el pago general y «Sincronizando» para las cuatro filas de las cuotas. [Anulación](12-confirmar-anulacion-general.png) · [Cuota 1](13-cuota1-formulario.png) · [Cuota 2](14-cuota2-formulario.png) · [Historial inmediato](15-historial-inmediato.png). |
| 2c. Convergencia en línea | Deuda y movimientos sincronizados; cuotas 1 y 2 pagadas; capital pendiente S/ 1,020.36 y saldo QA_Yape S/ 263.12. | **Aprobado en UI.** Tras volver a abrir las pantallas, a las 19:32:58 (aprox. 88 s tras guardar cuota 2) las cuatro filas nuevas ya no mostraban etiquetas de sincronización ni error; el pago general seguía «Anulado». El detalle no mostró «No sincronizado»; el cronograma marcó ambas cuotas «Pagada». Capital: S/ 1,500.00 − S/ 237.36 − S/ 242.28 = S/ 1,020.36. QA_Yape: S/ 800.00 − 2 × S/ 268.44 = S/ 263.12. [QA_Yape](16-yape-dos-cuotas.png) · [Detalle](17-deuda-dos-cuotas.png) · [Cronograma](18-cronograma-dos-cuotas.png) · [Historial convergente](19-historial-convergente.png). |
| 3. Variante sin conexión | Anular y volver a pagar la cuota 2 en modo avión; sincronizar al reconectar sin cambiar los saldos netos. | **Aprobado en UI.** Se comprobó que no había red predeterminada. Al anular, QA_Yape volvió a S/ 531.56 y el capital pendiente a S/ 1,262.64. Tras volver a pagar, Movimientos mostró «Sin conexión. 4 movimientos pendientes de sincronizar; tus saldos ya están actualizados.». Se desactivó el modo avión a las 19:33:52 y a las 19:34:26 ya no había etiquetas de pendiente ni error en las filas nuevas; las dos filas originales de cuota 2 siguieron «Anulado». Quedaron 2 de 6 cuotas pagadas, capital S/ 1,020.36 y QA_Yape S/ 263.12. [Anulación](21-offline-confirmar-anulacion.png) · [Historial tras anular](22-offline-anulado.png) · [Repago](23-offline-repago.png) · [Pendientes](24-offline-pendientes.png) · [QA_Yape](25-offline-yape-reconectado.png) · [Detalle](26-offline-deuda-reconectada.png) · [Historial convergente](27-offline-historial-convergente.png). |
| 4. Contraste tras reiniciar | Ver el mismo saldo desde otra pantalla después de cerrar el proceso y volver a abrir. | **Aprobado como contraste en el dispositivo.** Antes de la variante sin conexión, tras `am force-stop` y reapertura, la lista de Deudas mostró S/ 1,020.36 para `QA_YAPECREDITO2`, sin aviso. Esto verifica persistencia visible, no constituye una consulta independiente al servidor. [Lista tras reiniciar](20-lista-tras-reinicio.png). |
| 5. Limpieza | Anular solo los pagos de prueba, restaurar la billetera QA y dejar fuente 1.0 con modo avión desactivado. | **Aprobado.** Se anularon los dos pagos vigentes de `QA_YAPECREDITO2`; las filas de esa deuda quedaron «Anulado» sin etiquetas de pendiente ni error. Capital S/ 1,500.00, interés restante S/ 110.64 y 0 de 6 pagadas. QA_Yape volvió a S/ 800.00 mediante los reembolsos y después se ajustó a su saldo inicial de S/ 0.00. Fuente 1.0 y modo avión desactivado comprobados. La deuda QA nueva y los registros de auditoría se conservaron. [Cuota 2](28-limpieza-cuota2.png) · [Cuota 1](29-limpieza-cuota1.png) · [Detalle](31-limpieza-deuda.png) · [Cronograma](32-limpieza-cronograma.png) · [Reembolso](33-limpieza-yape-reembolsado.png) · [Saldo restaurado](34-limpieza-yape-base.png) · [Historial final](35-limpieza-historial-final.png) · [Continuación](36-limpieza-historial-final-cont.png). |

**Pendiente:** investigar por separado por qué los movimientos de cuota creados antes de la corrección quedan con «No se pudo sincronizar» tras restaurar la deuda. El fallo no se reprodujo en los movimientos de la deuda nueva.
