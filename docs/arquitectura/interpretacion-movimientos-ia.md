# Interpretación de movimientos con IA

Kipu construye primero un borrador en Android. Si queda un campo necesario por completar, la app
comprueba que el dispositivo tenga internet, que la cuenta haya activado el consentimiento en
**Ajustes → Datos y privacidad** y que quede cuota antes de enviar la frase. Esto aplica al texto
escrito y a la transcripción de voz. El usuario revisa y confirma el borrador antes de guardarlo
en el ledger. Si la IA no está disponible, puede completar el borrador local.

## Contrato de `parse-movement`

Usar `/functions/v1/parse-movement` con `Authorization: Bearer <JWT de usuario>`. La Edge Function
valida el token con Supabase Auth y deriva de ahí la identidad para la cuota. Las respuestas llevan
`Cache-Control: no-store`. `OPTIONS` atiende la solicitud CORS sin token.

`GET` devuelve el campo `quota` y permite comprobar disponibilidad sin enviar la frase ni consumir
una unidad. `POST` acepta JSON con estos cinco campos.

```json
{
  "texto": "Pagué treinta por un cebiche desde Efectivo ayer",
  "fecha_hoy": "2026-11-21",
  "categorias": ["Alimentación", "Transporte"],
  "cuentas": ["Efectivo", "Ahorros BCP"],
  "moneda": "PEN"
}
```

La frase admite de 1 a 300 caracteres, la moneda `PEN` o `USD`, y cada catálogo hasta 100 nombres
de 120 caracteres. La fecha usa ISO `AAAA-MM-DD`. Una interpretación aceptada devuelve esta forma.

```json
{
  "movimientos": [
    {
      "tipo": "gasto",
      "monto": 30,
      "monto_alternativo": null,
      "categoria": "Alimentación",
      "cuenta": "Efectivo",
      "fecha": "2026-11-20",
      "nota": null,
      "comercio": null,
      "comercio_dicho": null,
      "producto": "Cebiche",
      "confianza": 0.9,
      "comercio_sugerido": null
    }
  ],
  "quota": { "code": null, "used": 1, "limit": 20, "reset_on": "2026-12-01" }
}
```

Se aceptan hasta cinco sugerencias. El tipo puede ser `gasto` o `ingreso`. El monto está expresado
en unidades de la moneda indicada y admite hasta dos decimales. La confianza va de 0 a 1.
Monto, categoría, cuenta, fecha, nota, comercio, comercio dicho, comercio sugerido y producto
pueden ser `null`. El servidor descarta categorías y cuentas ajenas a los catálogos enviados.
El campo opcional `monto_alternativo` usa las mismas unidades que `monto`. El servidor lo
conserva si el número de la frase permite derivarlo insertando el separador decimal, reuniendo
dos partes dictadas o quitando un cero duplicado. Android muestra ambos importes y requiere una
elección antes de guardar. En dictado, Android también consulta las hipótesis alternativas del
reconocedor y revisa números pegados muy altos para el rubro. La transcripción principal se
mantiene visible.
Comprueba que el producto (hasta 120 caracteres) y `comercio_dicho` (hasta 60) aparezcan como
palabras completas de la frase, ignorando mayúsculas y acentos. Gemini envía en `comercio` el
nombre canónico, de hasta 60 caracteres, y en `comercio_dicho` el fragmento que lo originó.
Si se nombran una tienda y la marca del producto, la tienda identifica el comercio.
La categoría se elige por el artículo y puede apoyarse en el rubro de la marca. Cuando el nombre
parece mal transcrito, Gemini propone una marca real cercana que tenga relación con el artículo.

La validación del comercio tiene tres niveles.

- **Directo.** El nombre canónico coincide o corrige una errata por palabra de tres o más
  letras (una letra cambiada, añadida, quitada o dos letras contiguas intercambiadas, p. ej.
  «tlc» → TCL). Se devuelve en `comercio`. Si falta un fragmento literal válido, el servidor
  puede validar el nombre directamente contra la frase con el mismo criterio.
- **Sugerido.** Si requiere más cambios, el nombre canónico solo se devuelve en
  `comercio_sugerido` cuando suena parecido al fragmento literal validado. Por ejemplo, en
  «tele JSB» se devuelve `comercio` y `comercio_dicho` con «JSB», y
  `comercio_sugerido` con «JVC». Con un producto compatible, el servidor puede admitir una
  distancia fonética mayor cuando las claves empiezan igual. Así «Left 4 Dead en Sting»
  puede sugerir «Steam». Android verifica la propuesta en el catálogo o en Logo.dev y pide
  confirmarla. Los clientes anteriores reciben el comercio literal.
- **Rechazado.** Si el nombre no cumple los criterios anteriores, `comercio` conserva el
  fragmento literal validado o toma el valor `null` si no lo hay. Solo el nivel sugerido
  rellena `comercio_sugerido`.

La clave fonética se calcula igual en Android y en la función. Elimina acentos y separadores,
convierte secuencias de nombres de letras en siglas («jota ese be» → JSB), aplica equivalencias
del español como b/v, c/s/z, ll/y y qu/k, y colapsa letras repetidas. La primera letra debe
coincidir en la clave o en el texto normalizado. En la clave también se admite y/j. Si la clave
más corta tiene hasta dos caracteres, la distancia OSA debe ser cero. Para claves de tres
caracteres se admiten dos ediciones cuando ambas tienen esa longitud y una en los demás casos.
Si la clave mayor tiene cuatro caracteres y ambas superan tres, se admite una edición. Para
claves más largas se admite el mayor valor entre dos y un tercio de la longitud de la clave
mayor redondeado hacia arriba. La diferencia de longitudes no puede superar ese mismo límite.
También se prueban variantes sin prefijos y sufijos societarios. Al comparar una palabra
distintiva con parte de una marca compuesta se exige una clave de al menos cinco caracteres y
se admite una edición.

Android comprueba primero el nombre sugerido contra el catálogo visible, que incluye comercios
globales y privados. Si no aparece, usa `merchant-search` con sus límites y su caché habituales.
Se prioriza la coincidencia exacta del nombre normalizado. También se admiten equivalencias de
nombre verificables como «Tai Loy» y «Tai Loy SA». Si no hay coincidencia, la revisión conserva
el comercio literal. En local, cuando el reconocimiento habitual no resuelve el comercio, una
única coincidencia fonética del catálogo visible puede generar la misma sugerencia.
El usuario elige la marca o mantiene el nombre dicho antes de guardar. Si acepta la marca,
solo se guarda un alias al marcar «Recordar» y confirmar el movimiento, según las reglas de
alias vigentes. La casilla empieza desmarcada. La nota de revisión muestra el producto cuando
está identificado. Las respuestas anteriores que omiten los campos nuevos se siguen leyendo
con valores `null`.

| HTTP | Código | Significado |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | Formato, longitud o datos de entrada inválidos |
| 401 | `UNAUTHENTICATED` | JWT ausente o no válido para una cuenta |
| 403 | `AI_DISABLED` | Acceso al proveedor deshabilitado para la cuenta |
| 405 | `METHOD_NOT_ALLOWED` | Método distinto de GET, POST u OPTIONS |
| 429 | `QUOTA_EXHAUSTED`, `DAILY_LIMIT` | Límite mensual del usuario o diario global |
| 502 | `INVALID_MODEL_OUTPUT` | Salida fuera de esquema sin reintento disponible o tras repetir |
| 503 | `AUTH_UNAVAILABLE`, `QUOTA_UNAVAILABLE`, `AI_UNAVAILABLE` | Servicio temporalmente indisponible |

Los errores tienen `code` y `retryable`, y añaden `quota` cuando hay información de consumo.
El cliente vuelve al borrador local. La función puede repetir una vez una respuesta que no
cumpla el esquema. Las dos llamadas comparten una ventana de ocho segundos a partir de la
primera llamada al proveedor.

## Privacidad

El consentimiento es específico de la cuenta y del dispositivo, y empieza desactivado. Gemini
recibe la frase, la fecha de referencia, la moneda y los nombres de las opciones de categoría y
cuenta. Los saldos, el historial, los identificadores y el perfil de usuario quedan fuera del cuerpo
enviado. La función rechaza direcciones de correo, UUID y números largos reconocibles en la
entrada. Las frases y sus etiquetas pueden contener otros datos personales que la validación
no detecta. El usuario puede desactivar el envío desde el mismo ajuste. La función no
registra frases, sugerencias ni audio. Los eventos `parse-movement gemini` registran el intento,
su resultado y el número de sugerencias y de montos presentes. Android recibe las hipótesis
de texto del reconocedor y sus puntuaciones cuando están disponibles. La función recibe
la transcripción principal.

La capa gratuita queda reservada para QA con frases **y catálogos inventados**. Google puede
usar las entradas y respuestas de los servicios gratuitos para mejorar sus productos. Antes de
habilitar producción, usar la modalidad estándar de pago con condiciones que excluyan el uso
para mejora de productos o una configuración aprobada sin retención. Revisar el tratamiento y
la retención aplicables al proyecto de Google concreto. La modalidad de pago puede conservar
datos durante un plazo limitado por motivos de seguridad y cumplimiento. [Términos de Gemini](https://aistudio.google.com/docs/terms)

## Operación

- Para QA, configurar `GEMINI_QA_USER_ID` con los UUID verificados de las cuentas de pruebas,
  separados por comas. El
  acceso general sigue desactivado hasta establecer `GEMINI_PRODUCTION_ENABLED=true`. Cambiarlo
  tras validar las condiciones de producción. Activado el 25 de noviembre de 2026 tras pasar
  `GEMINI_API_KEY` a una clave de la modalidad de pago.
- `GEMINI_MODEL` permite cambiar el modelo desde los secretos de Supabase. El valor de respaldo
  es `gemini-3.5-flash-lite`, un modelo estable con salida estructurada y capa gratuita según
  la documentación consultada el 21 de noviembre de 2026. Probar cada cambio con datos
  inventados. [Modelo](https://aistudio.google.com/docs/models/gemini-3.5-flash-lite) · [Precios](https://aistudio.google.com/docs/pricing#gemini-3.5-flash-lite)
- La función llama a `POST https://generativelanguage.googleapis.com/v1beta/models/{modelo}:generateContent`
  con el encabezado `x-goog-api-key`, `responseMimeType: application/json` y `responseSchema`.
  El esquema REST sigue aceptando `responseSchema`, que está marcado como obsoleto en favor de
  `responseJsonSchema`. [Método generateContent](https://aistudio.google.com/api-reference/generate-content) · [Esquema REST v1beta](https://generativelanguage.googleapis.com/$discovery/rest?version=v1beta)
- Para rotar la clave, crear una nueva restringida a Gemini en el proyecto de Google autorizado.
  Cargar el valor en memoria de un proceso seguro y ejecutar en PowerShell
  `supabase secrets set "GEMINI_API_KEY=$env:GEMINI_API_KEY" --project-ref <proyecto>`.
  Evitar pegar el valor en la línea de comandos o registrarlo en archivos o logs. Eliminar la
  variable de proceso, verificar con una frase inventada y revocar la clave anterior tras comprobar
  la nueva. [Administración de claves de Gemini](https://aistudio.google.com/docs/api-key)
- Las cuotas iniciales son 20 interpretaciones al mes para Free, 100 para Pro/Premium y 500
  llamadas al proveedor por día para toda la app. El día y mes empiezan a medianoche de Lima.
  La reserva mensual se cobra al admitir el intento, aunque Gemini falle. Cada llamada, incluido
  un reintento, consume una unidad global. Ajustar los límites como administrador en
  `internal.movement_ai_limits` (`free_monthly`, `pro_monthly`, `global_daily`). Usar
  `global_daily = 0` para pausar los envíos conservando los contadores. El RPC comprueba el plan
  efectivo del usuario y serializa ambas reservas. Las tablas internas tienen RLS forzada.

Verificación local con `supabase db reset --local`, `supabase test db --local`,
`python supabase/tests/database/movement_ai_quota_concurrency.py` y
`deno test supabase/functions/parse-movement`. Ejecutar el arnés de concurrencia en la base
local recién reiniciada que usa el contenedor `supabase_db_kipu`.
