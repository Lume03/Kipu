# QA de registro por voz y texto

La [batería](bateria.md) del Galaxy A16 incluye 47 frases, 17 comercios del catálogo y dos formulaciones por comercio. También cubre ingresos, fechas relativas, montos, cuentas y frases con dos movimientos. Los movimientos de prueba usan datos ficticios.

## Texto

La comparación pasó de **40 OK y 7 fallos** a **47 OK y 0 fallos**. La versión final volvió a resolver en el A16 Wong, la errata «Starbuks» y el comercio aprendido Yopo sin recurrir a Gemini.

- Wong conserva la categoría de su ficha. Si coinciden dos entradas del mismo comercio, se prefiere la mejor clasificada cuando es única. Las erratas leves se corrigen si identifican un único comercio. La extracción del nombre para el catálogo conserva la coincidencia exacta de los alias ya guardados, incluidos artículos y puntuación.
- Las reglas unen «treinta y cinco» y «30 y 5», interpretan «el lunes» como la última ocurrencia hasta hoy y reconocen «me yapearon» y «me plinearon» como ingresos. La cuenta queda por elegir cuando la billetera mencionada no está registrada.

## Voz

Android reutiliza el reconocedor al pasar a otra variante local. La versión anterior podía cerrar la siguiente sesión de micrófono al liberar la consulta de idiomas. [Referencia de Android](https://developer.android.com/reference/android/speech/SpeechRecognizer#startListening(android.content.Intent))

La primera ronda posterior al ajuste dio **1 OK y 3 fallos**. Al repetir las cuatro frases con cierre automático de la escucha, **3 pasaron y 1 falló**. Android transcribió «30 y 5» y «30 y 6» completos en los casos de Bembos y Starbucks. Transcribió «Cineplanet anoche» como «cineplaneta noche» en ambas rondas. Por texto, «Gasté 24 en Cineplanet anoche con efectivo» resolvió en local Cineplanet y la fecha del día anterior. La revisión conserva la transcripción para que se pueda editar.

## Comercios nuevos

La revisión muestra el nombre detectado y deja la búsqueda en Logo.dev como acción explícita. Elegir un resultado confirma el alta por el flujo global. «Crear solo para mí» guarda el nombre en el catálogo privado. La casilla «Recordar» está desmarcada inicialmente. La preferencia se guarda con el movimiento cuando se marca. [Contrato de descubrimiento](../../ux-ui/references/merchant-logo-assets.md#descubrimiento-de-comercios-m3-2026-11-02)

- **Yopo.** Gemini sugirió Fast food y dejó la cuenta por elegir. Logo.dev devolvió `yopo.pe`, que se agregó al catálogo global. El proveedor dejó la descarga en `NOT_INDEXED`, por lo que la app mostró las iniciales. Tras guardar con «Recordar», la misma frase resolvió Yopo y Fast food en el teléfono. Supabase confirmó que `parse-movement` v6 estaba activa durante esa ronda y que el movimiento quedó `VOIDED`. [Sitio oficial de Yopo](https://yopo.pe/)
- **Ferretería Tornillo Nube y Botica Nimbo Celeste.** Gemini sugirió Mejoramiento del hogar y Farmacias y boticas, respectivamente. Se crearon como comercios privados con iniciales. Tras guardar con «Recordar», ambos se reconocieron con su categoría en el A16, también después de reiniciar la app.

El guardado local rechazaba los comercios privados porque buscaba sus IDs en el catálogo global. El registro y la edición consultan el catálogo con el propietario del movimiento. Una prueba con Room verifica el guardado con el comercio propio y el rechazo del comercio de otra cuenta.

Supabase confirmó **3 movimientos de prueba `VOIDED` y 0 activos**. Se conservó Yopo en el catálogo global y se conservaron los dos comercios ficticios en la cuenta QA para reproducir la prueba. La preferencia de Yopo se confirmó en Supabase. El RPC de preferencias continúa limitado a comercios globales, por lo que las preferencias de los dos privados solo se comprobaron en el A16.

## Evidencia

- Errata de Starbucks [antes](capturas/01-antes-errata.png) y [después](capturas/02-despues-errata.png). [Logos del catálogo](capturas/10-logotipos-del-catalogo.png).
- [Dictado de Netflix](capturas/03-voz-netflix.png), [dictado de Bembos](capturas/11-voz-bembos.png) y [error de transcripción de Cineplanet](capturas/12-voz-cineplanet-transcripcion.png).
- Yopo [propuesto](capturas/04-yopo-sugerido.png), [resultado de Logo.dev](capturas/05-yopo-logo-dev.png), [casilla «Recordar»](capturas/06-yopo-recordar.png) y [reconocimiento local posterior](capturas/07-yopo-ya-recordado.png).

- [Ferretería aprendida](capturas/08-ferreteria-recordada.png) y [botica aprendida](capturas/09-botica-recordada.png).

## Pruebas

- Gradle completó `:app:testDebugUnitTest`, `:app:assembleDebug` y `:app:assembleRelease`. De 1.931 casos, pasaron 1.930 y quedó una omisión preexistente de `PdfBoxStatementDocumentReaderTest` por falta de PDFs privados.
- Deno aprobó los 10 casos de `parse-movement`, además de formato y lint.
- Se instaló el APK release con R8, firmado con la clave debug, mediante `adb install -r`. La sesión QA se conservó durante la actualización.

## Producto y marca

Con v6, la frase «gasté 189 en una mochila crepier» dejó «Mochila crepier» como comercio provisional en el parser de Android. La solicitud a Gemini contenía la frase, la fecha de referencia, los nombres de categorías y cuentas disponibles y la moneda. El esquema solo exponía la categoría y una nota libre para estos datos. En el A16, las rondas de texto y voz reprodujeron «Tiendas por departamento» y la nota «mochila crepier». Al reproducir la frase por texto, a las 02:28:22 UTC Supabase registró una sugerencia con monto en el primer intento. Los diagnósticos contienen solo el estado y los recuentos.

La revisión ahora muestra **Crepier** como comercio, **Mochila** como nota y **Compras** como categoría. Compras era la opción más cercana en QA, según las categorías activas de la cuenta. «Buscar logo» abre el selector con Crepier. Una tienda explícita prevalece sobre la marca del artículo. La clasificación local da prioridad a la categoría del producto y conserva las preferencias que el usuario ya guardó, como la de Tambo en QA.

- Crepier en el A16 [dictado anterior](capturas/producto-01-crepier-antes.png), [texto final](capturas/producto-02-crepier-despues.png), [dictado final](capturas/producto-06-crepier-voz.png) y [búsqueda de logo](capturas/producto-03-crepier-buscar-logo.png).
- [Celular en Ripley](capturas/producto-04-celular-ripley.png) y [maleta Nimbus interpretada con IA](capturas/producto-05-maleta-nimbus-ia.png).
- Texto pasó de 3/31 a 31/31. Voz sintética pasó de 0/3 a 3/3. Las rondas se hicieron con la misma cuenta QA y APK release firmadas para actualización in situ. [Batería completa](bateria-producto-marca.md)
- `parse-movement` v8 activa. Gemini devuelve `comercio` y `producto` por separado. El servidor valida los nombres contra la frase y mantiene la validación de categorías y cuentas. Android reutiliza el catálogo para mostrar un comercio existente o proponer la búsqueda de logo. [Contrato actualizado](../../arquitectura/interpretacion-movimientos-ia.md)

La primera repetición detectó que la regla local omitía «celular» en singular. Se corrigió y se repitió la batería con v8. La prueba del teléfono en Ripley resolvió localmente Compras, Ripley y la nota «Celular». En el caso «maleta Nimbus», v8 devolvió Nimbus como comercio y «Maleta» como producto.

Gradle aprobó la suite completa y compiló debug y release. Pasaron 1.932 de 1.933 casos, con una omisión preexistente de PDFs privados y cero fallos. Deno aprobó 11 de 11 casos, formato y lint.

Se descartaron todos los borradores. Supabase confirmó cero altas de movimientos en la cuenta QA durante la fase.

## Comercios nuevos con logo

La consulta de metadatos de Logo.dev había dejado a Yopo en `NOT_INDEXED`, con las dos rutas de Storage vacías. Brand Search sí devolvía una imagen para `yopo.pe`, pero la sincronización terminaba antes de descargarla. La revisión mostraba las iniciales y el detalle usaba el ícono del tipo de movimiento.

`merchant-search` v4 y `merchant-logo-sync` v13 están activas. Si faltan los metadatos, la sincronización usa la imagen de Brand Search cuando coincide con el dominio confirmado. Pide ambas variantes con una respuesta 404 si falta el logo, guarda los archivos en Storage y recupera la entrada por ID con las rutas actualizadas. En Android la búsqueda comienza al revisar la interpretación. Un resultado claro muestra el logo en la fila y los casos ambiguos piden confirmar el comercio. Al guardar, el movimiento queda asociado a la entrada global o al comercio privado con iniciales.

En el A16 se guardaron nueve gastos en Efectivo. Crepier, LEGO®, IKEA, Patagonia, Samsonite y Tai Loy SA ingresaron al catálogo global. Se recuperó el logo de Yopo. Amazunia Bruma y Taller Nimbo Sauce quedaron como comercios privados. Los siete logos y las dos iniciales aparecieron en revisión, Movimientos y detalle. Se comprobaron los 14 archivos WebP de Storage y los nueve gastos quedaron activos como `CONFIRMED` en Supabase. [Batería con montos, categorías y capturas](bateria-comercios-logo.md)

Los nueve comercios y sus categorías se reconocieron por texto en el teléfono antes y después de reiniciar. El dictado sintético de Yopo también se resolvió en el teléfono. En la otra prueba de voz, Android transcribió Crepier como «Cretiere». La casilla «Recordar» sigue desmarcada por defecto. Se confirmó la preferencia de los siete comercios globales en Supabase. Las dos preferencias privadas persistieron en el A16 tras reiniciar, ya que el RPC de preferencias admite comercios globales.

Gradle completó `:app:testDebugUnitTest`, `:app:assembleDebug` y `:app:assembleRelease`. Pasaron 1.935 casos y quedó una omisión preexistente de PDFs privados. Deno aprobó 53 casos de `merchant-search`, `merchant-logo-sync` y `parse-movement`. Se actualizó la APK release con R8 y firma debug mediante `adb install -r`, con la sesión QA existente.
