# Comercios nuevos con logo en el A16

La prueba usó una APK release con R8 firmada con la clave debug. Se guardó un gasto de prueba por fila en Efectivo y se volvió a interpretar la misma frase antes y después de reiniciar la app.

| Comercio | Catálogo | Selección | Monto | Categoría | Revisión, Movimientos y detalle | Repetición | Tras reinicio |
| --- | --- | --- | ---: | --- | --- | --- | --- |
| Crepier | Global (crepier.com) | Automática | S/ 31.11 | Compras | Logo en las tres vistas | Sin IA | Sin IA |
| Yopo | Global (yopo.pe) | Automática | S/ 31.12 | Fast food | Logo en las tres vistas | Sin IA | Sin IA |
| LEGO® | Global (lego.com) | Confirmación por dominio | S/ 31.13 | Compras | Logo en las tres vistas | Sin IA | Sin IA |
| IKEA | Global (ikea.com) | Confirmación por dominio | S/ 31.14 | Hogar | Logo en las tres vistas | Sin IA | Sin IA |
| Patagonia | Global (patagonia.com) | Confirmación por dominio | S/ 31.15 | Compras | Logo en las tres vistas | Sin IA | Sin IA |
| Samsonite | Global (samsonite.com) | Confirmación por dominio | S/ 31.16 | Compras | Logo en las tres vistas | Sin IA | Sin IA |
| Tai Loy SA | Global (tailoy.com.pe) | Confirmación por dominio | S/ 31.17 | Educación | Logo en las tres vistas | Sin IA | Sin IA |
| Amazunia Bruma | Privado de QA | Privado | S/ 31.18 | Hogar | Iniciales en las tres vistas | Sin IA | Sin IA |
| Taller Nimbo Sauce | Privado de QA | Privado | S/ 31.19 | Compras | Iniciales en las tres vistas | Sin IA | Sin IA |

Yopo ya existía como comercio global. Esta fase recuperó el logo y añadió el gasto de S/ 31,12. Las capturas de Movimientos y del detalle de Yopo se tomaron durante la sincronización. Los nueve gastos se verificaron luego como `CONFIRMED` en Supabase.

El dictado sintético de Yopo se resolvió en el teléfono tras reiniciar (7,3 s). Android transcribió Crepier como «Cretiere» en la otra prueba (10,6 s). La repetición escrita de Crepier conservó el comercio y Compras.

- [Nueve revisiones antes de guardar](capturas/logo-nueve-revisiones.png), [revisión de Crepier](capturas/logo-crepier-revision.png) y [revisión de un comercio privado](capturas/logo-privado-revision.png).
- [Nueve filas de Movimientos](capturas/logo-nueve-movimientos.png) y [nueve detalles](capturas/logo-nueve-detalles.png).
- [Nueve borradores tras reiniciar](capturas/logo-nueve-reinicios.png) y [dictado de Yopo](capturas/logo-yopo-dictado.png).
