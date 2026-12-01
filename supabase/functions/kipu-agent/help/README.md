# Artículos de ayuda de Camayoc AI

Guarda un archivo UTF-8 por tarea. El servidor carga los archivos `.md` al
iniciar según el listado en [help.ts](../help.ts). Añade el nombre de cada
archivo nuevo a ese listado. Usa un `id` único y estable, un `titulo`, una
`ruta_destino` de [la lista de destinos](../routes.ts) y entre 1 y 20
`palabras_clave` en una lista entre corchetes o en líneas indentadas con guion.
Usa como máximo 10 pasos consecutivos de una línea y hasta 250 caracteres cada
uno. Verifica los nombres de las pantallas y los controles en Android.

```markdown
---
id: crear-cuenta
titulo: Agregar una cuenta
ruta_destino: accounts/create
palabras_clave: [cuenta bancaria, agregar cuenta, efectivo]
---

1. En Mi dinero, abre el formulario de cuentas.
2. Elige el tipo y completa el formulario.
```

Los dos artículos iniciales son ejemplos para las pruebas. El worker de ayuda
puede sustituirlos conservando sus identificadores o actualizar las pruebas si
el contenido cambia.
