# T13 · Una contraseña para varios estados de cuenta

**Resultado en el Galaxy A16.** La clave común abrió tres PDF y el cuarto se abrió con su propia clave. Se revisaron los cinco estados y se descartaron los borradores. La prueba encontró tres defectos de interfaz.

Prueba del 1 de diciembre de 2026 en el Galaxy A16 `RFGL70J9E2T`, con `main` en `390498af`, igual a `origin/main`. `:app:assembleRelease` completó con R8 y firma Android Debug mediante `androidComponents.finalizeDsl`. `apksigner` verificó que el certificado coincidía con el de la APK instalada. Tanto `adb install -r` desde el SDK como `cmd package compile -m speed-profile -f com.kipu.app` devolvieron `Success`. Se conservó la sesión. SHA-256 de la APK `c236786b5a0cc99105a08095fc5ad5f5af224f53c22132ef999955404849f69d`.

Se usaron cinco copias temporales de estados reales BCP Visa. Cuatro se protegieron con pypdf, tres con la misma clave de prueba y una con otra. La quinta quedó sin clave. Las capturas de las pantallas con datos financieros se limitaron a sus encabezados.

| Caso | Resultado observado | Capturas |
| --- | --- | --- |
| Selección mixta | Se seleccionaron cinco PDF. El diálogo indicó «4 PDFs necesitan contraseña». La lista empezó contraída y al abrirla mostró los cuatro archivos protegidos. | [Selección](contrasena/capturas/01-cinco-seleccionados.png) · [Contraída](contrasena/capturas/02-lista-contraida.png) · [Expandida](contrasena/capturas/03-lista-expandida.png) |
| Clave incorrecta | «Desbloquear todos» dio «0 de 4 desbloqueados» y pasó al diálogo individual del primer PDF con dos intentos restantes. Una segunda clave incorrecta, ingresada con «Abrir», dejó un intento para ese PDF. | [Dos intentos](contrasena/capturas/04-clave-incorrecta.png) · [Un intento](contrasena/capturas/05-un-intento-restante.png) |
| Clave común y cuarto PDF | En una selección nueva, «Desbloquear todos» mostró «3 de 4 desbloqueados» y pidió la clave de `QA-04-clave-distinta.pdf` con dos intentos restantes. Su clave correcta abrió la revisión. La cola mostró cinco estados, de julio a noviembre de 2026. Se descartó cada revisión y el resumen mostró «0 de 5 estados confirmados». | [Tres desbloqueados](contrasena/capturas/06-tres-desbloqueados.png) · [Quinta revisión](contrasena/capturas/07-revision-quinto-pdf.png) · [Resumen](contrasena/capturas/08-cero-confirmados.png) |
| Un solo PDF protegido | Al elegir únicamente `QA-04-clave-distinta.pdf`, apareció el diálogo habitual «Este PDF tiene contraseña» con «Abrir». La clave correcta llevó a «Revisar estado de cuenta» y se descartó el borrador. | [Diálogo individual](contrasena/capturas/09-un-pdf.png) · [Revisión](contrasena/capturas/10-revision-individual.png) |

## Defectos observados

1. **Una clave común errónea elimina el reintento colectivo.** Con los cuatro PDF aún bloqueados y dos intentos disponibles, desaparecieron la lista y «Desbloquear todos». Para probar la clave correcta en bloque hubo que iniciar una selección nueva. [Evidencia](contrasena/capturas/04-clave-incorrecta.png)
2. **El aviso de desbloqueo parcial queda desactualizado.** Después de abrir el cuarto PDF con su clave y pasar por las cinco revisiones, el aviso inferior aún decía «3 de 4 desbloqueados». [Evidencia](contrasena/capturas/08-cero-confirmados.png)
3. **El mensaje de un intento usa el verbo en plural.** El texto mostrado es «Te quedan 1 intento». [Evidencia](contrasena/capturas/05-un-intento-restante.png)

Se eliminaron las cinco copias del A16 y del directorio temporal local. Las escalas de ventana, transición y animador quedaron en `1.0`, con tema claro y Kipu abierto en Mi dinero. [Cierre](contrasena/capturas/11-cierre-mi-dinero.png)
