# Prueba del bloqueo con PIN de Kipu — Galaxy A16

- **Fecha:** 2026-11-21
- **Dispositivo:** Samsung Galaxy A16 (SM-A165M, serial `RFGL70J9E2T`, USB). Sin huella ni bloqueo de pantalla configurados.
- **Build:** `./gradlew :app:installDebug` desde `main` en el commit `623a5dfe`, más los cambios sin commit de la versión con «nudos»: `KipuPinPad.kt`, `LockScreenOverlay.kt`, `BiometricSettingsScreen.kt`, `BiometricSettingsViewModel.kt`, `KipuConfirmSheet.kt` y `KipuPinHero.kt`. No se modificó código ni se hizo commit.
- **Cuenta:** QA Premium `luquealonso151+vozqa@gmail.com` («Plan Desarrollador»).
- **Estado inicial:** la cuenta ya tenía en el teléfono un PIN de Kipu (250105) y el bloqueo activo. Durante la prueba se cambió el PIN a 739182 y al final se restauró a **250105**. Se comprobó que ese PIN desbloquea.
- **Restauración:** tamaño de fuente 0.9, modo noche del sistema en «no», tema de la app en «Claro» y `animator_duration_scale` en 1.0, que son los valores originales. Para capturar animaciones se usó una escala de 3× o 5× durante la prueba.

## 1. Pruebas unitarias

`./gradlew :app:testDebugUnitTest --tests "*BiometricSettings*" --tests "*KipuPin*"` → **BUILD SUCCESSFUL**.

| Suite | Pruebas | Fallos |
| --- | --- | --- |
| `BiometricSettingsViewModelTest` | 6 | 0 |
| `KipuPinTest` | 6 | 0 |

## 2. Prueba manual

| # | Punto | Resultado | Captura | Notas |
| --- | --- | --- | --- | --- |
| 2.1 | Crear PIN: cada dígito ata un nudo | OK | [02](02-crear-nudos-3-digitos.png) | Con 3 dígitos se ven 3 nudos blancos y 3 punteados. El texto accesible anuncia «3 de 6 dígitos ingresados». |
| 2.2 | PIN fácil 111111 rechazado, nudos rojos | OK, con un defecto | [03a](03a-pin-facil-111111.png) | Nudos rojos y mensaje «Elige un PIN menos obvio: evita números repetidos o seguidos.». **Defecto:** la píldora del mensaje ocupa dos líneas y la segunda («seguidos.») queda cortada por la curva de la cabecera. |
| 2.3 | PIN fácil 123456 rechazado | OK, con el mismo defecto | [03b](03b-pin-facil-123456.png) | Mismo mensaje y mismo corte que en 2.2. |
| 2.4 | Vibración al rechazar | **FALLA** | — | No hay vibración de error. El código solo vibra al pulsar un dígito (`HapticFeedbackType.TextHandleMove`, en `KipuPinPad.kt`), no al rechazar. Además, `dumpsys vibrator_manager` muestra que el A16 descarta ese tipo de vibración («ignored_unsupported»), así que en este teléfono tampoco se siente al pulsar. |
| 2.5 | Confirmación que no coincide | OK | [04a](04a-confirmar-paso2.png), [04b](04b-no-coincide.png) | «Repite tu PIN · Paso 2 de 2» y luego «Los PIN no coinciden. Vuelve a crearlo.», de vuelta al paso 1. |
| 2.6 | Crear un PIN válido | OK | [04c](04c-pin-creado.png) | 739182 se aceptó y el bloqueo quedó activado. Se creó desde «Cambiar PIN», porque la cuenta ya tenía un PIN. |
| 2.7 | Cambiar PIN: pide el actual, «Paso N de 2» y «Cancelar» | OK | [05](05-cambiar-pin-actual.png), [06](06-cambiar-pin-paso1.png) | Primero «Ingresa tu PIN actual · Primero confirma que eres tú.» con «Cancelar». Después «Crea tu PIN · Paso 1 de 2». El paso de verificación no muestra número de paso. |
| 2.8 | Quitar PIN: pide el actual y «Cancelar» | OK | [05b](05b-quitar-pin-actual.png) | «Ingresa tu PIN actual · Confirma para quitar el PIN de este teléfono.» con «Cancelar». Al ser de un solo paso no muestra «Paso N de 2», lo cual es coherente. Se canceló para conservar el PIN. |
| 2.9 | Bloqueo al reabrir: cabecera curva y teal oscuro | OK | [07](07-pantalla-bloqueo.png) | Cabecera teal oscura con borde inferior curvo, logo, candado, seis cuerdas y la píldora «Desbloquea Kipu». |
| 2.10 | PIN incorrecto: nudos rojos y mensaje | OK | [08a](08a-pin-incorrecto-rojo.png), [08b](08b-pin-incorrecto-despues.png) | Nudos rojos y «PIN incorrecto. Te quedan 4 intentos.». Luego se desatan y el mensaje se mantiene. La vibración falla igual que en 2.4. La duración de ~1 s no se midió, porque la animación estaba a 3×. |
| 2.11 | 5 fallos: bloqueo temporal en ámbar | OK | [09a](09a-bloqueo-temporal.png), [09b](09b-bloqueo-temporal-cuenta.png) | «Demasiados intentos» y una píldora ámbar «Espera 0:23 para volver a intentar» con cuenta atrás. El teclado se ve atenuado. Los mensajes intermedios fueron «Te quedan 3 / 2 intentos» y «Te queda 1 intento antes de esperar». |
| 2.12 | Teclado bloqueado durante la espera | OK | [09c](09c-tras-terminar-espera.png) | Tras 5 fallos más, la espera fue de 60 s, el doble de la anterior. Al pulsar dígitos durante esa espera, el contador siguió en «0 de 6». [09c](09c-tras-terminar-espera.png) solo muestra el estado al terminar la primera espera. **Observación:** el árbol de accesibilidad marca los dígitos como `enabled=true` durante la espera; TalkBack no anunciaría que están deshabilitados. |
| 2.13 | PIN correcto: las cuerdas se juntan, visto bueno y entra | OK | [10-1](10-pin-correcto-1.png), [10-2](10-pin-correcto-2.png), [10-3](10-pin-correcto-3.png) | Nudos verdes que convergen al centro, «¡Hola de nuevo! · Tus finanzas están listas» y «Abriendo Kipu». Después abre Mi dinero. Capturado con la animación a 5×. |
| 2.14 | «¿Olvidaste tu PIN?»: hoja con confirmación; Cancelar no cierra sesión | OK | [12a](12a-olvidaste-pin-hoja.png), [12c](12c-tras-cancelar.png) | Hoja inferior con el texto explicativo, «Cerrar sesión y restablecer» en rojo y «Cancelar». Al cancelar sigue la pantalla de bloqueo. No se confirmó el cierre. |
| 2.15 | «Cerrar sesión»: hoja con confirmación; Cancelar no cierra sesión | OK | [12b](12b-cerrar-sesion-hoja.png) | «¿Cerrar sesión? · Saldrás de tu cuenta en este teléfono…» con «Cerrar sesión» y «Cancelar». Al cancelar sigue bloqueada. No se confirmó el cierre. |
| 2.16 | Huella a la izquierda del 0 | NO PROBADO | — | El A16 no tiene huella registrada; ese espacio queda vacío en todas las capturas. |
| 2.17 | Fuente al máximo y modo oscuro: nada se corta | **FALLA** | [13a](13a-bloqueo-fuente-max-claro.png), [13b](13b-error-fuente-max-claro.png), [13c](13c-bloqueo-oscuro-fuente-max.png), [13d](13d-error-oscuro-fuente-max.png), [13e](13e-hoja-oscuro-fuente-max.png), [13f](13f-hoja-desplazada.png) | Con la fuente a 2.0: (a) la píldora bajo el título queda cortada a media altura por la curva, tanto «Desbloquea Kipu» como «PIN incorrecto. Te quedan…»; (b) la hoja «¿Olvidaste tu PIN?» no cabe: el botón rojo se monta sobre la barra de navegación y «Cancelar» queda fuera de pantalla hasta deslizar la hoja hacia arriba, y después sí funciona; (c) «Cerrar sesión» pasa a dos líneas, aceptable. Los nudos y el teclado se ven bien en claro y en oscuro. Nota: activar el modo noche del sistema no cambia la app, porque su tema estaba en «Claro»; el modo oscuro se probó cambiando el tema de la app a «Oscuro» y después se devolvió a «Claro». |

## Defectos encontrados

1. **El mensaje de la cabecera se corta.** La píldora bajo el título no tiene espacio para una segunda línea y la tapa la curva. Pasa con el mensaje de PIN obvio a tamaño normal y con cualquier mensaje con la fuente al máximo. Capturas [03a](03a-pin-facil-111111.png) y [13a](13a-bloqueo-fuente-max-claro.png).
2. **No vibra al rechazar.** No hay vibración ante un PIN incorrecto, un PIN obvio o una confirmación que no coincide. Además, la vibración al pulsar un dígito (`TextHandleMove`) no se reproduce en el A16 («ignored_unsupported»).
3. **La hoja inferior no cabe con la fuente al máximo.** El botón principal se solapa con la barra de navegación y «Cancelar» solo aparece al desplazar la hoja. Captura [13e](13e-hoja-oscuro-fuente-max.png).
4. **Accesibilidad durante la espera.** Los dígitos siguen marcados como `enabled=true` aunque se ven atenuados y no aceptan pulsaciones.

## Observaciones fuera del alcance

- Al abrir Mi dinero apareció durante unos segundos «No se pudo preparar tu dinero» o «No se pudieron cargar los avisos de crédito», con «Reintentar». Captura [00](00-sesion-qa-mi-dinero.png).
- Justo después de desbloquear, Mi dinero mostró por un momento «S/ 0.00» y «Aún no tienes cuentas» antes de cargar los datos reales (S/ 664.00 y dos cuentas). Puede confundir. Captura [10-3](10-pin-correcto-3.png); [11](11-mi-dinero-tras-desbloqueo.png) muestra el estado ya cargado.
