# Kipu y Camayoc AI · QA exploratoria

**1 de diciembre de 2026 · Galaxy A16 SM-A165M (RFGL70J9E2T), USB.** Release R8 instalada, `main` en `4615d758`, con kipu-agent v24 en producción según el despacho. Sesión QA existente, sin TalkBack. El recorrido fue por la interfaz, con capturas del dispositivo. Las áreas indicadas como causa son hipótesis.

## Hallazgos priorizados

| ID | Severidad | Hallazgo |
| --- | --- | --- |
| EXP-01 | Alta | La advertencia de boleta duplicada desaparece al separar por categoría |
| EXP-02 | Media | El presupuesto guardado desde Camayoc sigue ofreciendo Confirmar |
| EXP-03 | Media | «Crear presupuesto para Tambo» prepara un presupuesto para toda la categoría |
| EXP-04 | Media | Análisis pierde la categoría al abrir Movimientos |
| EXP-05 | Media | Camayoc permite enviar con la conexión desactivada y avisa después |
| EXP-06 | Media | «Disponible» significa importes distintos en el widget y en Camayoc |
| EXP-07 | Media | El desglose de saldos presenta Yape y su cuenta afiliada como saldos independientes |
| EXP-10 | Media | La barra de Android tapa controles e importes en horizontal |
| EXP-08 | Baja | Camayoc responde solo a una parte de algunas preguntas |
| EXP-09 | Baja | Una boleta procesada por imagen figura con método «Texto» |
| EXP-11 | Baja | Análisis recorta el periodo a «Dic 2…» con fuente al 150 % |

### EXP-01 · La advertencia de duplicado se pierde en la revisión

1. En Camayoc, adjuntar desde Galería `T12-QA-02-contradice.png`, una boleta de Tambo ya registrada en la cuenta QA.
2. Enviar la imagen. Verificar «Posible duplicado» y tocar «Separar por categoría».

**Esperado** · La advertencia sigue visible junto a la decisión de guardar los dos movimientos.

**Obtenido** · «Revisa los 2 movimientos» muestra únicamente el aviso de ajuste de montos y deja disponible «Guardar 2». Se descartó la revisión para proteger los registros existentes. Queda sin verificar si el guardado acepta el duplicado.

**Área probable** · `AssistantActionExecutor.kt`. La vista previa detecta el duplicado, pero la revisión desde `AssistantMovementBatch` parece recibir solo los borradores y la información del ajuste. [Advertencia en la propuesta](capturas/qr-duplicado.png) · [Revisión sin advertencia](capturas/separacion-sin-teclado.png)

### EXP-02 · El presupuesto guardado se vuelve a poder confirmar

1. Preguntar «Cuanto gaste en Tambo este mes de diciembre?» y tocar «Crear presupuesto para Tambo».
2. Confirmar la propuesta. En el formulario, usar «QA IA Tambo Exploratoria», S/ 211 y guardar.
3. Tras «Presupuesto creado», volver al chat y tocar de nuevo «Confirmar» en esa misma tarjeta. También se comprobó después de reabrir la conversación desde Historial.

**Esperado** · El chat indica que el presupuesto ya fue creado y evita volver a ejecutar esa propuesta.

**Obtenido** · «Editar» y «Confirmar» siguen activos. El segundo toque abre un nuevo formulario con los valores de la propuesta original. El presupuesto de S/ 211 ya existía en Planificación. Se cerró el segundo formulario sin guardar.

**Área probable** · Handoff a la creación de presupuestos en `AssistantActionExecutor.kt` y devolución del resultado a `AssistantViewModel.kt`. [Presupuesto creado en Planificación](capturas/presupuesto-tambo-planificacion.png) · [Propuesta activa](capturas/presupuesto-propuesta-sigue-activa.png) · [Segundo formulario](capturas/presupuesto-reapertura.png)

### EXP-03 · El seguimiento de Tambo cambia el alcance a una categoría

1. Preguntar cuánto se gastó en Tambo en diciembre. La tarjeta muestra S/ 120.40 para ese comercio.
2. Pulsar «Crear presupuesto para Tambo» y abrir el formulario. Revisar «Qué gastos cuentan».

**Esperado** · El seguimiento describe desde el inicio el alcance que puede aplicar el presupuesto. Si la intención es limitar solo Tambo, el formulario debe reflejar ese comercio o Camayoc debe explicar que el tope se aplicará a la categoría.

**Obtenido** · El botón y el nombre propuesto dicen Tambo. El formulario aplica «Alimentación › Tiendas de conveniencia» y el presupuesto guardado consume S/ 95.40. Esa cifra coincide con la categoría en Análisis, mientras que la consulta de comercio agrega S/ 120.40. Los S/ 25 de diferencia corresponden a los dos gastos de Tambo repartidos en Hogar y Alimentación.

**Área probable** · Generación del chip de seguimiento en kipu-agent y traducción de la propuesta a `BudgetScope` en Android. [Consulta por comercio](capturas/tambo-camayoc.png) · [Alcance del formulario](capturas/presupuesto-tambo-alcance.png) · [Presupuesto](capturas/presupuesto-tambo-planificacion.png)

### EXP-04 · «Ver movimientos» pierde la categoría de origen

1. Ir a Análisis con diciembre de 2026 y soles. Bajar a «En qué gastas».
2. Abrir Tiendas de conveniencia. Verificar que «Dónde gastaste» muestra Tambo por S/ 95.40. Tocar «Ver movimientos».

**Esperado** · Movimientos conserva categoría, periodo y moneda del desglose que se acaba de consultar.

**Obtenido** · Abre la lista general, con el buscador vacío. Incluye Plaza Vea, Starbucks y un gasto de Tambo de S/ 17 cuya categoría es Hogar.

**Área probable** · `AnalysisNavigation.kt` cambia a la pestaña Movimientos sin pasar el contexto de la tarjeta. [Desglose en Análisis](capturas/analisis-tambo-categoria.png) · [Lista de destino](capturas/analisis-ver-movimientos-sin-filtro.png)

### EXP-05 · El compositor sigue disponible sin conexión

1. Dejar una conversación larga abierta. Desactivar Wi-Fi y datos móviles y esperar dos segundos. Enviar «Cuanto falta para mi meta Viaje Cusco?».
2. Volver a activar la red. Desplazarse al final del chat y tocar «Nuevo intento (usa 1 consulta)».
3. Como comprobación adicional, desactivar ambas conexiones durante seis segundos con el chat abierto y observar el compositor.

**Esperado** · El historial sigue accesible y el compositor señala la desconexión antes del envío, como prevé T8.

**Obtenido** · El compositor seguía visible con ambas conexiones apagadas. En la primera prueba, el mensaje se insertó y el aviso «Sin conexión» apareció tras el intento. El reintento con la red restablecida sí obtuvo respuesta. No se midió el débito de cuota del primer intento.

**Área probable** · Estado de red en `KipuNetworkStatus.kt` y bloqueo del compositor en `AssistantScreen.kt`. [Compositor con ambas conexiones apagadas](capturas/chat-sin-red-estable.png) · [Mensaje enviado](capturas/chat-sin-red.png) · [Error y reintento](capturas/chat-red-restaurada.png) · [Respuesta tras reconectar](capturas/meta-reintento.png)

### EXP-06 · El widget usa «Disponible» para una base distinta

1. Con importes visibles, abrir Mi dinero después del gasto QA de S/ 13 y anotar «Dinero real disponible».
2. Volver al launcher y mirar el widget Camayoc 4×1.

**Esperado** · Si el widget muestra el mismo concepto de disponible, coincide con Mi dinero. Si descuenta reservas y pagos próximos, lo identifica como dinero libre para gastar.

**Obtenido** · Mi dinero mostraba S/ 1,130.32 y el widget «Disponible» S/ 933.31. El código del widget toma `DestinationKind.FREE`, que se calcula con el total, las reservas y los próximos pagos. Por ello la diferencia observada no demuestra que el widget esté desactualizado.

**Área probable** · Rótulo en `CamayocWidget.kt` y selección del dato en `CamayocWidgetBalance.kt` / `WidgetDataProvider.kt`. [Mi dinero después del gasto](capturas/mi-dinero-despues-gasto.png) · [Widget 4×1](capturas/widget-disponible.png)

### EXP-07 · La cuenta afiliada a Yape aparenta sumar dos veces

1. En Mi dinero, comprobar que Yape figura como afiliado a BCP QA Ajuste.
2. En Camayoc preguntar «Cuanto dinero real disponible tengo hoy en soles y dolares?» y revisar el desglose «Cuentas».

**Esperado** · El desglose distingue un alias de una cuenta con saldo propio. Las filas que se presentan como componentes del total concilian con el disponible.

**Obtenido** · «Yape QA Ajuste» y «BCP QA Ajuste» aparecen como filas equivalentes, cada una por S/ 266.56. Sumando todas las filas PEN se obtienen S/ 1,409.88. Si el saldo afiliado se cuenta una sola vez, el desglose concilia con S/ 1,143.32. El total de Camayoc sí coincide con Mi dinero.

**Área probable** · Construcción y presentación del bloque `SALDOS` de Camayoc. [Desglose de Camayoc](capturas/saldo-camayoc.png) · [Afiliación y saldo en Mi dinero](capturas/saldo-mi-dinero.png)

### EXP-10 · La barra de navegación de Android se superpone en horizontal

1. En el Galaxy A16 con navegación de tres botones, seleccionar Oscuro en Kipu y ajustar la fuente del sistema a 150 %.
2. Girar a horizontal con la barra del sistema a la derecha. Abrir Planificación › Presupuestos y después Análisis.

**Esperado** · Los controles y montos permanecen dentro del área que deja libre Android.

**Obtenido** · La franja de Android se superpone sobre el engranaje de Planificación y sobre el último dígito del importe S/ 145.00. En Análisis, la misma franja cubre parte del botón para ocultar importes.

**Área probable** · Aplicación de insets horizontales en las barras superiores y en el contenido de las pestañas principales. [Planificación](capturas/planificacion-oscuro-horizontal.png) · [Análisis](capturas/analisis-oscuro-horizontal.png)

### EXP-08 · Algunas consultas reciben una respuesta parcial

1. En la conversación larga preguntar «En que comercios gaste mas este mes y como puedo ahorrar?».
2. Como variante, preguntar «Cuanto falta para mi meta Viaje Cusco?».

**Esperado** · La primera respuesta presenta los comercios y los consejos. La segunda da el faltante de la meta solicitada, S/ 2,893 a partir de S/ 107 de S/ 3,000.

**Obtenido** · La primera devolvió oportunidades de ahorro y omitió el ranking de comercios. La segunda respondió con el importe ahorrado de «la primera meta» y mostró todas las metas, dejando el faltante por calcular.

**Área probable** · Selección y combinación de herramientas y composición de la respuesta en kipu-agent. [Consulta mixta](capturas/consejo-comercios.png) · [Consulta de la meta](capturas/meta-reintento.png)

### EXP-09 · El detalle de una boleta con QR identifica el método como texto

1. En Movimientos, abrir Tambo de S/ 27 del 1 de diciembre, generado desde la boleta QR `T12-QA-01-valida.png` de la QA anterior.
2. Revisar método de registro y desplegar los tres productos.

**Esperado** · El detalle identifica el origen como boleta o imagen.

**Obtenido** · El movimiento muestra «Método de registro: Texto». Los productos sí están presentes y se pueden abrir en el editor.

**Área probable** · Origen asignado por el flujo de alta desde la propuesta de boleta. [Detalle](capturas/boleta-detalle-origen-texto.png) · [Editor de productos](capturas/movimiento-edicion-productos.png)

### EXP-11 · El selector de Análisis corta el año

1. Ajustar la fuente del sistema a 150 %, girar a horizontal y abrir Análisis con diciembre de 2026 seleccionado.
2. Mirar el selector de periodo en la cabecera.

**Esperado** · El mes y el año seleccionados se pueden leer de un vistazo.

**Obtenido** · El selector muestra «Dic 2…» a pesar del espacio libre en la cabecera. El texto queda recortado dentro del propio selector, antes de llegar a la barra de Android.

**Área probable** · Ancho máximo del selector de periodo en la barra superior de Análisis. [Periodo truncado](capturas/analisis-oscuro-horizontal.png)

## Cobertura y cierre

- **Chat** · Una conversación reunió saldos, consejos, comercio, productos, meta, gasto, presupuesto y ambas boletas. Historial conservó la conversación y permitió reanudarla. «Tamvo» pidió más detalles y la consulta corregida para Tambo devolvió S/ 120.40. La consulta de productos devolvió S/ 11.50 en gaseosas y leche desde S/ 4 en Tambo. El micrófono abrió la pantalla de escucha. La transcripción de una frase hablada quedó pendiente por falta de audio en el dispositivo. [Tipeo](capturas/consulta-tamvo.png) · [Productos](capturas/productos-respuesta.png) · [Historial](capturas/historial-fuente150.png)
- **Boletas** · El QR mandó S/ 25 sobre S/ 24 impresos y mostró el descuadre. Sin QR, el OCR leyó Plaza Vea, S/ 16 y dos productos. Se abrió Editar y se cerró sin guardar, ya que la cuenta tenía esa boleta de la QA previa. **Regresión del teclado aprobada**. Al abrir «Separar por categoría» en vertical, aparecieron dos movimientos para revisar y ADB confirmó `mInputShown=false`. También se revisó la pantalla en horizontal con fuente al 150 %. [OCR sin QR](capturas/boleta-sin-qr.png) · [Regresión](capturas/separacion-sin-teclado.png) · [Revisión horizontal](capturas/separacion-horizontal-fuente150.png)
- **Cifras y persistencia** · Antes del gasto QA, Camayoc y Mi dinero coincidieron en S/ 1,143.32 y US$ 24.01. Análisis también mostró S/ 1,143.32 de dinero propio. Tras confirmar el gasto QA de S/ 13, Mi dinero bajó a S/ 1,130.32 y el efectivo a −S/ 617.25. Planificación y Análisis coincidieron en S/ 95.40 para Tiendas de conveniencia. Se conservaron «QA IA Cine Norte» por S/ 13 y «QA IA Tambo Exploratoria» con límite de S/ 211. [Confirmación](capturas/gasto-texto-confirmado.png) · [Saldo actualizado](capturas/mi-dinero-despues-gasto.png) · [Categoría en Análisis](capturas/analisis-categoria.png)
- **Calendario, avisos y widget** · En Previstos, el 9 de diciembre filtró la agenda a la cuota QA IA Banco de S/ 100. Se verificó la presencia de «Avisos de Camayoc» en Ajustes y se observaron alertas de presupuesto existentes en el centro de notificaciones. Quedó sin verificar la entrega de un aviso proactivo nuevo. Chat abrió Camayoc desde el widget 4×1. Gasto y Boleta abrieron el formulario y Galería desde el 2×1, respectivamente. [Calendario](capturas/calendario-previstos.png) · [Avisos y plan](capturas/ajustes-avisos-plan.png)
- **Cuota** · Ajustes mostró Plan Desarrollador y las consultas enviadas con conexión respondieron. Se observó el coste anunciado del reintento. El contador, el agotamiento de cuota y la experiencia de una cuenta Free quedaron sin verificar.
- **Presentación** · Se recorrieron Camayoc, revisión por categorías, Mi dinero, Movimientos, Planificación y Análisis con fuente 150 % y se hicieron comprobaciones en horizontal y en tema oscuro. [Chat](capturas/chat-horizontal-fuente150.png) · [Mi dinero vertical](capturas/mi-dinero-fuente150.png) · [Mi dinero horizontal](capturas/mi-dinero-oscuro-horizontal.png) · [Movimientos](capturas/movimientos-oscuro-horizontal.png) · [Planificación](capturas/planificacion-oscuro-horizontal.png) · [Análisis](capturas/analisis-oscuro-horizontal.png)

Se restauraron tema claro, orientación vertical, escala de fuente previa (0.9), Wi-Fi y datos móviles activos, y las tres escalas de animación a 1.0. Kipu quedó abierto en Mi dinero. [Estado final](capturas/estado-final-mi-dinero.png)
