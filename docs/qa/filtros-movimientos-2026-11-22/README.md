# Filtros de movimientos

La hoja abre con Fecha e Importe / Rango plegados. Cuenta o tarjeta, Categoría y Comercio abren sus selectores. Estado del movimiento, Fuente y Sincronización quedan bajo Más filtros y muestran a la derecha el criterio elegido. Los controles de filtros avanzados conservan el acceso Pro. «Limpiar» borra el borrador completo, incluso los criterios guardados de un plan que requiere revalidación.

## Criterios de filtrado

- **Cuenta o tarjeta.** El selector compartido conserva los logos y permite marcar varias cuentas, billeteras y tarjetas. Agrupa las opciones por tipo y omite datos de saldo que no hacen falta para filtrar. Una selección combinada devuelve los movimientos de cualquiera de los instrumentos marcados. Categoría, importe y el resto se siguen aplicando a ese conjunto.
- **Yape y Plin.** Se retiró la fila Canal de pago. Una billetera afiliada filtra por su canal registrado porque la cuenta de cargo puede ser la cuenta bancaria vinculada. Una billetera con saldo propio filtra por su identificador. Los canales de movimientos históricos que no tienen una billetera en el catálogo siguen disponibles dentro del selector. El chip «Billetera Yape» representa el canal y se puede quitar.
- **Importe.** Los campos Mínimo y Máximo muestran el símbolo y usan el teclado decimal. Se toma la moneda disponible si solo hay una. El selector Soles/Dólares aparece cuando hay movimientos o instrumentos en ambas, o cuando se conserva un filtro en otra moneda. El rango se aplica en una moneda a la vez.
- **Fechas.** Los atajos incluyen Hoy, Este mes, Mes pasado, Últimos 7 días y Últimos 30 días. Los últimos días incluyen hoy. Desde y Hasta admiten límites abiertos y reutilizan el calendario de `KipuOptionalDateField`, usado en formularios de la app. Analítica conserva su propio `DateRangePicker`. El detalle de cuenta no lo usa.
- **Estado, fuente y sincronización.** «No registrado» sustituye a «Fallo histórico» y permite seguir encontrando registros fallidos antiguos. «Foto de comprobante» sustituye a «OCR». «Solo en este dispositivo» explica «Histórico local». «Por enviar» y «Enviando» distinguen espera de una operación en curso. «Cambios en conflicto» identifica una discrepancia y «No se pudo sincronizar» un fallo definitivo. Cada etiqueta sigue correspondiendo al mismo estado guardado, así que las selecciones existentes conservan su significado.
- **Conteo.** «N activos» cuenta familias de criterios. «Ver N movimientos» usa la consulta local completa y el mismo control de acceso que el historial. Incluye páginas aún no cargadas y aplica los mismos límites de fecha y moneda que el resultado.

## Verificación

- Gradle ejecutó `compileDebugKotlin`, `testDebugUnitTest` focalizado, `compileDebugAndroidTestKotlin` y el ensamblado de ambos APK. Las 40 pruebas JVM pasaron. La prueba Room comprueba resultados y conteos con Yape, cuenta y tarjeta por separado y combinados, sin contar dos veces un pago de tarjeta. También verifica que el alcance Yape se mantiene en el plan gratuito y que el rango en soles no incluye dólares.
- Un script de Python decodificó en modo UTF-8 estricto los 16 archivos Kotlin modificados y comprobó que ninguno contiene U+FFFD. Este cambio no modifica XML ni añade migraciones.
- El Samsung A16 `RFGL70J9E2T` apareció como `offline` en ADB del SDK. Windows reconoció la interfaz USB, la reconexión ADB no recuperó el transporte y el servicio inalámbrico anunciado rechazó la conexión. Quedan pendientes la instalación en ese dispositivo, las capturas de su cuenta QA y la comparación antes/después de sus conteos.
- Las capturas adjuntas provienen de una prueba instrumentada con datos sintéticos en un Pixel 10 emulado. Verificó que una transacción por Yape y un cargo directo a su misma cuenta bancaria se distinguen. La hoja mostró 1 movimiento para Yape y 2 al añadir la tarjeta. Se repitió con tema oscuro y escala 1.3. También pasaron los 18 casos instrumentados focalizados de selector, acceso Pro, validación, limpieza, cierre y restauración del borrador.

| Control | Capturas en emulador |
| --- | --- |
| Hoja colapsada | [Claro](claro-01-colapsada.png), [oscuro con fuente 1.3](oscuro-1.3-01-colapsada.png) |
| Selector unificado | [Cuenta, tarjeta y billetera](claro-02-cuenta-o-tarjeta.png), [oscuro con fuente 1.3](oscuro-1.3-02-cuenta-o-tarjeta.png) |
| Importe y filtros secundarios | [Importe](claro-03-amount.png), [estado](claro-04-state.png), [fuente](claro-05-source.png), [sincronización](claro-06-sync.png) |
| Fecha | [Atajos](claro-07-atajos.png), [personalizado](claro-08-personalizado.png), [calendario](claro-09-calendario.png), [personalizado con fuente 1.3](oscuro-1.3-08-personalizado.png), [calendario con fuente 1.3](oscuro-1.3-09-calendario.png) |
| Otros selectores | [Categoría](claro-10-categoria.png), [comercio](claro-11-comercio.png) |
