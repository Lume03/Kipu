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

- **Yopo.** Gemini sugirió Fast food y dejó la cuenta por elegir. Logo.dev devolvió `yopo.pe`, que se agregó al catálogo global. El proveedor dejó la descarga en `NOT_INDEXED`, por lo que la app mostró las iniciales. Tras guardar con «Recordar», la misma frase resolvió Yopo y Fast food en el teléfono. Supabase confirmó que `parse-movement` v6 está activa y que el movimiento quedó `VOIDED`. [Sitio oficial de Yopo](https://yopo.pe/)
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
