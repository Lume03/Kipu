# Contrato de Kipu IA

T8 incorpora un asistente de finanzas personales y ayuda de Kipu. Android
conserva el historial, consulta Room y muestra las tarjetas. La Edge Function
`kipu-agent` autentica, reserva cuota, orquesta Gemini y valida las propuestas.
El servidor consulta Supabase Auth y las RPC de cuota y consumo de tokens. Las
propuestas se ejecutan en Android mediante los casos de uso existentes, previa
confirmación.

## HTTP y consentimiento

Usa `/functions/v1/kipu-agent` con `Authorization: Bearer <JWT de usuario>`.
Envía `X-Kipu-AI-Consent: true` al consultar disponibilidad y durante todo el
turno. Android solo envía el encabezado si `MovementAiConsent` está habilitado
para la cuenta activa en el dispositivo. La Edge Function exige el encabezado.
El valor representa una declaración del cliente, ya que el consentimiento se
guarda localmente. Las respuestas incluyen `Cache-Control: no-store`. `OPTIONS`
devuelve 204. `GET` devuelve
`{"quota":{"code":null,"used":1,"limit":20,"reset_on":"2026-12-01"}}` cuando hay
disponibilidad.

Para un `POST` con `Content-Type: application/json`, envía lo siguiente.

```json
{
  "conversacion": [
    {
      "rol": "asistente",
      "texto": "¿Qué quieres revisar?",
      "bloques_resumen": ["Opciones de seguimiento"]
    },
    { "rol": "usuario", "texto": "¿Cuánto gasté en Starbucks este mes?" }
  ],
  "pantalla": "dinero",
  "fecha_local": "2026-11-30",
  "zona_horaria": "America/Lima",
  "catalogos": {
    "cuentas": [{ "id": "cuenta-bcp", "nombre": "BCP", "tipo": "banco" }],
    "categorias": [{ "id": "cat-comida", "nombre": "Alimentación" }],
    "comercios": [{ "id": "comercio-starbucks", "nombre": "Starbucks" }],
    "monedas": ["PEN", "USD"],
    "moneda": "PEN"
  }
}
```

- Envía entre 1 y 12 mensajes, del más antiguo al más reciente, con la pregunta
  actual al final. Los roles son `usuario` y `asistente`. Cada `texto` admite 1
  a 1200 caracteres. El campo opcional `bloques_resumen` de un mensaje de
  asistente admite hasta 8 cadenas de 1 a 180 caracteres. Usa resúmenes breves
  de las tarjetas y excluye los resultados completos. El cuerpo tiene un máximo
  de 512 KiB.
- `pantalla` admite `dinero`, `movimientos`, `planificacion`, `analisis` y
  `otro`. `fecha_local` usa una fecha ISO válida `AAAA-MM-DD` entre 1900 y 9998.
  `zona_horaria` es el identificador IANA del dispositivo.
- Cada catálogo de entidades admite hasta 100 entradas. `id` es opaco, tiene de
  1 a 100 caracteres y cumple `[a-zA-Z0-9][a-zA-Z0-9_.:-]{0,99}`. Mantén cada
  identificador estable durante el turno y único en su catálogo. `nombre` tiene
  de 1 a 120 caracteres. Se admiten los tipos de cuenta de interpret-action
  `efectivo`, `banco`, `billetera`, `tarjeta_credito` y `otro`. Solo incluye
  cuentas y tarjetas visibles para la cuenta activa. Usa los nombres del
  catálogo local también para completar los borradores de creación.
- `monedas` contiene una o ambas de `PEN` y `USD`, sin duplicados. `moneda` es
  opcional y debe pertenecer a la lista. Se usa para interpretar creaciones y
  como contexto del modelo. Por defecto se toma PEN si está disponible y, en su
  ausencia, USD. Mantén las etiquetas libres de espacio exterior, caracteres de
  control, correos y números largos identificables.

## Continuaciones

Cuando Gemini necesita datos del teléfono, la respuesta 200 toma esta forma.

```json
{
  "tipo": "herramientas",
  "turn_token": "<token opaco>",
  "llamadas": [{
    "id_llamada": "<id>",
    "herramienta": "resumen_gastos",
    "argumentos": {
      "periodo": { "desde": "2026-11-01", "hasta": "2026-11-30" },
      "agrupar_por": "comercio",
      "comercio_id": "comercio-starbucks"
    }
  }]
}
```

Ejecuta cada consulta en el ámbito de la cuenta local activa y conserva el
resultado por `id_llamada` mientras se completa el turno. En el siguiente
`POST`, reenvía los mismos cinco campos y valores del primer cuerpo y añade
`ronda`. Devuelve exactamente un resultado por llamada solicitada, en cualquier
orden, con el mismo identificador y nombre de herramienta.

```json
{
  "ronda": {
    "turn_token": "<token de la última respuesta>",
    "resultados": [{
      "id_llamada": "<id>",
      "herramienta": "resumen_gastos",
      "datos": {
        "totales": [{ "moneda": "PEN", "total": 50.50 }],
        "filas": [
          {
            "id": "comercio-starbucks",
            "nombre": "Starbucks",
            "color": null,
            "moneda": "PEN",
            "monto": 50.50
          }
        ]
      }
    }]
  }
}
```

Cada ronda admite hasta cuatro llamadas. Las llamadas válidas de ayuda se
resuelven en la Edge Function y las demás se devuelven al teléfono. El turno
admite hasta tres rondas, incluidas las que solo usan ayuda. Después de procesar
la tercera, el modelo recibe la instrucción de finalizar y se deshabilitan las
herramientas. Cada token se firma con HMAC-SHA-256 y caduca a los 120 s. Vincula
la cuenta autenticada, la ronda, las llamadas y el hash de los cinco campos
normalizados. Transporta el contexto de Gemini y los resultados previos del
mismo turno de forma firmada. Es temporal y legible como datos codificados.
Trátalo como sensible y mantenlo solo en memoria. Cada token admite una
continuación válida. Tras verificar la firma y los resultados, el rol de
servicio llama a `consume_agent_turn`. La RPC guarda el SHA-256 del token
codificado en Base64 URL sin relleno, la cuenta autenticada y el vencimiento.
La clave primaria impide dos consumos concurrentes y la RPC elimina registros
vencidos al procesar nuevas continuaciones. Repetir una continuación válida
ya consumida devuelve `TURN_ALREADY_USED` antes de reservar cuota o llamar a
Gemini. Android aplica únicamente la respuesta de su turno activo.

## Herramientas y resultados de Android

El servidor valida los argumentos e ignora llamadas con herramientas o campos
desconocidos. Los filtros por ID deben aparecer en el catálogo solicitado. Los
periodos son inclusivos. El modelo puede pedir `{desde,hasta}` con fechas ISO
ordenadas o una palabra clave. El servidor resuelve las claves antes de
enviarlas a Android. `este_mes`, `mes_pasado` y `este_anio` cubren los periodos
calendario completos. `esta_semana` va de lunes a domingo. `ultimos_30_dias`
incluye `fecha_local` y los 29 días previos.

Incluye todas las listas requeridas en `datos`. Usa listas vacías si la consulta
se completó y faltan coincidencias. Si la fuente está indisponible, usa
`"datos":{"error":"no_disponible"}`. Los resultados requieren los campos
indicados por fila. Los campos adicionales se descartan antes de llamar a
Gemini. Las fechas son ISO. Los montos son números JSON en unidades de la moneda
indicada, hasta dos decimales, entre −999 999 999,99 y 999 999 999,99. Solo
`saldo`, `disponible`, `patrimonio[].monto` y `ahorro_neto` admiten negativos.
`objetivo` y `limite` de presupuesto son positivos. Los demás montos admiten
cero. Las listas presentan un máximo de 20 filas, salvo `buscar_movimientos` (su
`limite` solicitado) y `totales`, `patrimonio` y `disponible` de primer nivel
(máximo 2, una por moneda). Al
truncar filas de gasto, conserva los totales del universo consultado. Mantén
resultados separados por moneda. Envía las etiquetas reducidas al nombre
mostrado, sin números de cuenta, notas, correos u otros identificadores
personales. Usa los IDs opacos únicamente en campos de ID.

En esta tabla, `?` marca los argumentos opcionales. En las filas de resultados
se indica explícitamente cuándo se admite `null`.

| Herramienta          | Argumentos                                                                                                                                        | Forma exacta de `datos`                                                                                                                                                                                                                                    |
| -------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `resumen_gastos`     | `periodo`, `moneda?`, `agrupar_por` (`categoria\|comercio\|cuenta`), `categoria_id?`, `comercio_id?`, `cuenta_id?`                                | `{totales: [{moneda,total}], filas: [{id,nombre,color,moneda,monto}]}`. `color` en hexadecimal con `#` y 6 u 8 dígitos, o `null`. Usa el ID de la agrupación o un ID opaco para grupos sin asignar.                                                        |
| `buscar_movimientos` | `texto?` (máx. 100), `comercio_id?`, `categoria_id?`, `cuenta_id?`, `periodo?`, `tipo?` (`gasto\|ingreso\|transferencia`), `limite` (entero 1–20) | `{movimientos: [{id,nombre,fecha,tipo,moneda,monto}]}`. `id` es el del movimiento que usarían los casos de uso de anulación y clasificación.                                                                                                               |
| `saldos`             | `moneda?`                                                                                                                                         | `{cuentas: [{id,nombre,moneda,saldo}], tarjetas: [{id,nombre,moneda,disponible,deuda}], patrimonio: [{moneda,monto}], disponible?: [{moneda,monto}]}`. `tarjetas[].disponible` representa crédito y admite `null`. La lista opcional `disponible` contiene el dinero disponible de Mi dinero por moneda y respeta el filtro solicitado. |
| `proximos_pagos`     | `dias` (entero 1–90 desde `fecha_local`)                                                                                                          | `{pagos: [{id,nombre,tipo,fecha,moneda,monto}]}`. `tipo` es `pago_esperado\|cuota\|tarjeta\|deuda`. `monto` admite `null`. Para `pago_esperado`, usa el ID del caso de uso `ResolveExpectedPayment`.                                                       |
| `metas`              | `estado?` (`activa\|completada\|archivada\|bloqueada`, equivalentes a `ACTIVE\|COMPLETED\|ARCHIVED\|LOCKED_BY_PLAN`)                              | `{metas: [{id,nombre,moneda,estado,ahorrado,objetivo}]}`.                                                                                                                                                                                                  |
| `presupuestos`       | `periodo?`                                                                                                                                        | `{presupuestos: [{id,nombre,moneda,consumido,limite,desde,hasta}]}`. Usa el ID del presupuesto y el intervalo de cálculo que representan los valores.                                                                                                      |
| `deudas`             | `direccion?` (`debo\|me_deben`, equivalentes a `PAYABLE\|RECEIVABLE`)                                                                             | `{deudas: [{id,nombre,moneda,direccion,saldo_pendiente,proxima_fecha,proxima_cuota}]}`. `proxima_fecha` y `proxima_cuota` admiten `null`.                                                                                                                  |
| `flujo`              | `periodo`                                                                                                                                         | `{totales: [{moneda,ingresos,gastos,ahorro_neto}]}`.                                                                                                                                                                                                       |
| `ayuda_app`          | `tema` (máx. 120 caracteres)                                                                                                                      | Solo servidor. Devuelve a Gemini `{articulos: [{id,titulo,ruta_destino,palabras_clave,pasos}]}`. Puede devolver una lista vacía. Los artículos se leen al arrancar.                                                                                        |

`saldos` acepta `cuenta_id` del catálogo para una cuenta o tarjeta concreta y
`solo_tarjetas` para consultar solo tarjetas. En ambas consultas Android omite
los totales generales y conserva la deuda actual de Mi dinero.
`presupuestos`, `metas` y `deudas` aceptan `texto` (máx. 100) para comparar el
nombre completo. Los presupuestos finalizados se excluyen por defecto, excepto
para periodos pasados o cuando se pide `finalizados: true`.
`proximos_pagos` acepta `tipo: "cuota"` para consultar solo cuotas pendientes de
obligaciones con más de una cuota. Android filtra antes de limitar las filas y
devuelve `solo_cuotas: true` para confirmar el filtro. La consulta «¿Cómo van mis
cuotas?» usa ese filtro y un horizonte de 30 días.

`proximos_pagos` acepta `texto` para buscar pagos esperados por nombre y `periodo`
para consultar un rango de fechas en lugar del horizonte de `dias`. «Marca como
pagado mi Internet de este mes» consulta las ocurrencias pendientes del mes y
propone resolverla si el nombre identifica un solo pago.

Los rankings explícitos de comercio y categoría consultan `resumen_gastos` en
la moneda solicitada o predeterminada y aceptan `limite` de 1 a 20. Android
ordena por gasto neto y excluye los gastos sin comercio identificado del
ranking comercial. Esos importes siguen en el total y se muestran al pie.
`buscar_movimientos` acepta `orden: "monto_desc"` con `tipo: "gasto"` y
`moneda`. Ordena los gastos operativos por el importe registrado en el
movimiento antes de aplicar `limite`. Android devuelve `datos.orden` al aplicar
ese orden. El servidor requiere esa confirmación para identificar el mayor gasto.
Si la pregunta omite el periodo, estas consultas usan el mes actual.

Los snapshots locales guardan opcionalmente la agrupación y los datos de
presentación de comercio, categoría y cuotas. Android utiliza los mismos
avatares que Movimientos y excluye esos datos de la continuación enviada al
servidor. Los snapshots anteriores conservan sus campos y los iconos de respaldo.

## Respuestas y bloques

```json
{
  "tipo": "respuesta",
  "bloques": [
    { "tipo": "texto", "texto": "El gasto total fue de S/ 50.50." },
    {
      "tipo": "resumen_gastos",
      "id_llamada": "<id>",
      "titulo": "Starbucks",
      "enlace": "analysis"
    },
    { "tipo": "sugerencias", "opciones": ["¿Y el mes pasado?", "¿Y por categoría?"] }
  ],
  "cuota": { "code": null, "used": 1, "limit": 20, "reset_on": "2026-12-01" }
}
```

El discriminador de bloque es `tipo`. La función descarta los bloques inválidos,
conserva o agrega al menos un `texto` y limita la prosa a tres oraciones.
Android obtiene las cifras para tarjetas del `id_llamada` y conserva los
resultados necesarios para representar el mensaje en su historial local. Un
resultado puede venir de cualquier ronda del mensaje actual.

Cuando la respuesta incluye una tarjeta de datos, el servidor construye una
oración a partir del total o de un campo de la fila correspondiente del
resultado referenciado. Formatea los montos como `S/ 50.50` y `$ 50.50`.
En los rankings explícitos la oración identifica el primer comercio, categoría
o movimiento y su importe.
Los títulos, etiquetas y sugerencias del modelo que acompañan a la tarjeta se
admiten sin cifras. La respuesta cierra con dos o tres sugerencias. Las
consultas de dinero disponible usan los totales explícitos de
`saldos.datos.disponible` por moneda. Si el cliente omite el campo, se indica que
el total no está disponible. Una pregunta de seguimiento conserva el tipo de
consulta anterior y cambia los parámetros que pide el usuario.
La deuda de una tarjeta nombrada se resume desde `tarjetas[].deuda`.
Para un presupuesto nombrado, el texto y la tarjeta muestran el restante del
presupuesto consultado, calculado como límite menos consumo.

Las preguntas sobre cómo usar la app se resuelven con `ayuda_app`. Por
ejemplo, preguntar dónde ver el calendario financiero devuelve los pasos del
artículo. Los pasos conservan su destino oficial y pueden ir seguidos de un
solo enlace adicional a otra pantalla.

| `tipo`                                                                                                        | Campos adicionales                                                                                                                                                                                                                                                                                                                                                                                                  |
| ------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `texto`                                                                                                       | `texto`, cadena de hasta 500 caracteres tras quitar marcas de énfasis, encabezados y prefijos de lista de Markdown. En texto libre, las cifras tienen que coincidir con valores numéricos de los resultados validados o dígitos en el último mensaje del usuario. Se descarta el bloque completo si contiene cifras sin respaldo. Los resultados de ayuda, ID, nombres e historial anterior quedan fuera de la comprobación. |
| `resumen_gastos`, `saldos`, `lista_movimientos`, `proximos_pagos`, `metas`, `presupuestos`, `deudas`, `flujo` | `id_llamada`, `titulo?` (hasta 80 caracteres), `enlace?` (una ruta autorizada). Cada bloque referencia la herramienta del mismo nombre. `lista_movimientos` referencia `buscar_movimientos`. Los resultados indisponibles quedan fuera.                                                                                                                                                                             |
| `propuesta_accion`                                                                                            | `accion`, `resumen` generado por el servidor y los campos de la acción. Máximo una tarjeta por respuesta.                                                                                                                                                                                                                                                                                                           |
| `pasos_ayuda`                                                                                                 | `articulo_id`, `pasos` (lista ordenada), `ruta_destino`. El servidor copia los pasos y el destino del artículo recuperado.                                                                                                                                                                                                                                                                                          |
| `sugerencias`                                                                                                 | `opciones`, de 1 a 4 cadenas distintas de hasta 70 caracteres.                                                                                                                                                                                                                                                                                                                                                      |
| `enlace`                                                                                                      | `ruta` autorizada y `etiqueta` de hasta 80 caracteres.                                                                                                                                                                                                                                                                                                                                                              |

Para una petición que Gemini clasifica fuera del ámbito de finanzas personales o
de la app, el servidor devuelve una respuesta breve fija con sugerencias sobre
Kipu.

### Propuestas de creación

Usa
`{tipo:"propuesta_accion",resumen,accion,motivo,movimientos,transferencia,meta,presupuesto,deuda,suscripcion,compra_en_cuotas}`.
Los campos `accion` y los borradores siguen los contratos de
[interpret-action](interpretacion-acciones-ia.md#respuesta) y
[parse-movement](interpretacion-movimientos-ia.md). `motivo` es `null` y solo el
campo de la acción elegida contiene un borrador. Gemini interpreta la última
frase, con los nombres de los catálogos para que `ActionDraftHandoff` pueda
resolver los formularios de T7. Un pago de tarjeta que se declara ya realizado
es una `transferencia` hacia una cuenta `tarjeta_credito`. La acción
`pagar_tarjeta` propone hacer un pago nuevo.

| `accion`           | Campos del borrador seleccionado                                                                                                                                           |
| ------------------ | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `movimientos`      | Lista de 1 a 5 filas con `tipo,monto,monto_alternativo,categoria,cuenta,fecha,nota,comercio,comercio_dicho,comercio_sugerido,dominio_sugerido,producto,confianza`.         |
| `transferencia`    | `monto,cuenta_origen,cuenta_destino,fecha,nota,confianza`.                                                                                                                 |
| `meta`             | `nombre,monto_objetivo,fecha_limite,idea,cuenta,confianza`.                                                                                                                |
| `presupuesto`      | `nombre,categorias,limite,periodo,fecha_inicio,confianza`.                                                                                                                 |
| `deuda`            | `direccion,contraparte,monto,fecha_vencimiento,cuenta,cuotas,confianza`. `cuotas` admite `null` o `{numero,monto_cuota,interes_anual,frecuencia,cuotas_pagadas}`.          |
| `suscripcion`      | `comercio,comercio_dicho,comercio_sugerido,dominio_sugerido,monto,aproximado,cuenta,categoria,frecuencia,intervalo,dia_mes,proxima_fecha,ingreso,confianza`.               |
| `compra_en_cuotas` | `monto,cuotas,sin_intereses,tea,cuenta,categoria,comercio,comercio_dicho,comercio_sugerido,dominio_sugerido,producto,fecha,nota,confianza`. `cuotas` es entero de 2 a 120. |

### Propuestas sobre datos existentes

Estas propuestas llevan `tipo:"propuesta_accion"`, `accion`, `resumen` y los
campos a continuación en el mismo nivel del JSON. Los opcionales se omiten si
faltan. `monto` es positivo con la precisión monetaria indicada arriba. Android
resuelve el ID en la cuenta activa y aplica las condiciones vigentes del caso de
uso al confirmar, incluso si cambian los datos desde la consulta.

| `accion`                   | Campos                                | Origen permitido de los IDs                                                                                                  |
| -------------------------- | ------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------- |
| `anular_movimiento`        | `movimiento_id`                       | `buscar_movimientos.movimientos`.                                                                                            |
| `recategorizar_movimiento` | `movimiento_id,categoria_id`          | `buscar_movimientos.movimientos` y `catalogos.categorias`.                                                                   |
| `aportar_meta`             | `meta_id,monto,cuenta_id?`            | `metas.metas` y una cuenta de `catalogos.cuentas` o `saldos.cuentas`.                                                        |
| `pagar_tarjeta`            | `tarjeta_id,monto?,cuenta_origen_id?` | Tarjeta de `saldos.tarjetas` o de tipo `tarjeta_credito` en el catálogo. Cuenta de origen en `saldos.cuentas` o el catálogo. |
| `resolver_pago_esperado`   | `pago_id`                             | `proximos_pagos.pagos` con `tipo:"pago_esperado"`.                                                                           |
| `archivar_meta`            | `meta_id`                             | `metas.metas`.                                                                                                               |
| `eliminar_meta_vacia`      | `meta_id`                             | `metas.metas` con `ahorrado:0`. El caso de uso confirma que siga vacía.                                                      |
| `cerrar_presupuesto`       | `presupuesto_id`                      | `presupuestos.presupuestos`.                                                                                                 |

## Destinos autorizados

La lista se mantiene en
[routes.ts](../../supabase/functions/kipu-agent/routes.ts). Los valores son
exactos. Android debe resolver cada valor con los callbacks de navegación de
Kipu. Las rutas con argumentos de borrador las construye `ActionDraftHandoff`.

| Destinos                                                                                                                                                                                                              | Navegación                                                                                                                                  |
| --------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------- |
| `accounts/dashboard`, `analysis`                                                                                                                                                                                      | `selectRootTab(RootTab.MONEY)` y `selectRootTab(RootTab.ANALYSIS)`.                                                                         |
| `movements/history`, `analytics`                                                                                                                                                                                      | Historial de movimientos y entrada directa a estadísticas.                                                                                  |
| `planning`, `goals`, `budgets`, `debts`                                                                                                                                                                               | `navigateToPlanning` (pestaña predeterminada, `GOALS`, `BUDGETS`, `DEBTS`, respectivamente). Los tres últimos valores identifican pestañas. |
| `accounts/create`, `cards/register`, `movements/new`, `goals/new`, `budgets/new`                                                                                                                   | Formularios de creación de los gráficos existentes, con valores de argumentos por defecto.                                                  |
| `recurrences`, `debts/upcoming-dues`, `calendar`, `import`, `notifications/center`                                                                                                                                    | Recurrencias, próximos vencimientos, calendario, centro de importación y centro de notificaciones.                                          |
| `settings/profile`, `settings/permissions`, `settings/categories`, `settings/merchant-alias-rules`, `settings/merchant-category-preferences`, `settings/data-privacy`, `settings/plan-preference`, `billing/purchase` | Ajustes, privacidad y planes.                                                                                                               |

## Errores, cuota y operación

Cada error devuelve `{code,retryable,quota?}`. `retryable` indica un código HTTP
5xx. En una respuesta de chat final la clave de cuota se llama `cuota`. En `GET`
y en los errores se llama `quota` por compatibilidad con la consulta de estado
que ya usa Android.

| HTTP | `code`                                                    | Significado                                                                              |
| ---- | --------------------------------------------------------- | ---------------------------------------------------------------------------------------- |
| 400  | `INVALID_REQUEST`                                         | Solicitud fuera del contrato.                                                            |
| 400  | `INVALID_TURN_TOKEN`                                      | Token vencido, con firma inválida o contexto distinto al inicial.                        |
| 400  | `INVALID_TOOL_RESULTS`                                    | Falta un resultado o su referencia o forma es inválida.                                  |
| 401  | `UNAUTHENTICATED`                                         | JWT ausente o inválido, o sesión anónima.                                                |
| 403  | `CONSENT_REQUIRED`                                        | Falta la declaración de consentimiento del dispositivo.                                  |
| 403  | `AI_DISABLED`                                             | Acceso a Gemini deshabilitado para esta cuenta.                                          |
| 405  | `METHOD_NOT_ALLOWED`                                      | Método distinto de `OPTIONS`, `GET` o `POST`.                                            |
| 409  | `TURN_ALREADY_USED`                                       | Continuación válida ya consumida. La repetición evita reservar cuota o llamar a Gemini.   |
| 429  | `QUOTA_EXHAUSTED`, `DAILY_LIMIT`                          | Cuota mensual de la cuenta o cupo diario global agotado.                                 |
| 502  | `INVALID_MODEL_OUTPUT`                                    | Respuesta de Gemini ilegible o contexto demasiado grande para emitir un token.           |
| 503  | `AUTH_UNAVAILABLE`, `QUOTA_UNAVAILABLE`, `AI_UNAVAILABLE` | Servicio indisponible, fallo al consumir el token, tiempo de espera, fallo del proveedor o configuración incompleta. |

La RPC `movement_ai_quota` comparte las cuentas Free y Pro con `parse-movement`
y `interpret-action`. Un POST inicial válido reserva una unidad mensual y un
cupo diario incluso si Gemini devuelve una negativa o falla. Las continuaciones
válidas y las llamadas internas tras resolver ayuda reservan únicamente cupo
diario mediante `retry`. Un `GET` usa `status`. El límite mensual reinicia según
America/Lima. Android usa `reset_on` y `limit` devueltos por la RPC. Antes de un
POST nuevo tras un error, el cliente puede reintentar una continuación vigente.
Si el servidor ya consumió el token, el reintento devuelve
`TURN_ALREADY_USED`. Android ofrece «Nuevo intento (usa 1 consulta)» para
iniciar otro turno con cuota mensual.

La función usa `GEMINI_API_KEY`, `GEMINI_MODEL`, `GEMINI_PRODUCTION_ENABLED` y
`GEMINI_QA_USER_ID` desde la misma configuración que los otros endpoints.
Requiere un secreto dedicado `KIPU_AGENT_TURN_SECRET` de al menos 32 bytes.
Desplegar con los archivos estáticos de `help/*.md` incluidos. Gemini recibe el
contexto de conversación, catálogos, resultados de campos permitidos y artículos
consultados. La instrucción de sistema incluye las reglas base en todas las
peticiones. Los esquemas y ejemplos de propuestas se añaden si la petición
sugiere una creación o modificación, o si da continuidad a una propuesta.
El servidor valida la sesión y las referencias dentro del turno.
Los resultados representan datos locales declarados por el dispositivo. La
validación de propiedad, el guardado y las reglas financieras finales
corresponden a los casos de uso de Android. Los eventos operativos incluyen
resultados de llamadas y recuentos, sin persistir la conversación. En QA usa
conversaciones, catálogos y resultados sintéticos. Antes de habilitar
producción, aplica las
[condiciones de tratamiento de datos de Gemini](interpretacion-movimientos-ia.md#privacidad).

## Verificación posterior en Android con Gemini

- Abrir el chat desde las cuatro pantallas. Enviar peticiones fuera de alcance y
  casos de seguimiento. Verificar texto breve, historial al reanudar y
  aislamiento tras cambiar de cuenta.
- Comparar gastos (incluido Starbucks en un mes concreto), búsqueda, saldos,
  vencimientos, metas, presupuestos, deudas y flujo con las pantallas que usan
  los mismos datos en Room. Probar PEN y USD, consultas sin coincidencias y
  resultados de rondas anteriores.
- Verificar llamadas paralelas, continuaciones con firmas de Gemini,
  finalización después de la tercera ronda y recuperación tras expirar el token.
  Probar que los nombres o notas con instrucciones se traten como datos.
- Confirmar un único consumo mensual por turno en Free y Pro. Probar límites,
  revocación del consentimiento durante una ronda y pérdida de conexión.
- Probar cada propuesta con datos sintéticos. Revisar el destino y el borrador
  de Editar. Cancelar sin cambios y confirmar una sola vez usando el caso de uso
  real.
- Probar la ayuda con los artículos empaquetados y abrir los destinos desde las
  tarjetas, incluidas las pestañas de Planificación y la importación.
