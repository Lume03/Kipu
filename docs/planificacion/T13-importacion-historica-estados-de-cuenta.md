# T13 — Importación histórica de estados de cuenta (tarjeta BCP Visa)

Estado: aprobado por el dueño (2026-12-01). Flujo normal: workers de Orca secuenciales en `main`, modelo
según la tarea, revisión del orquestador, pruebas al final y QA en el A16.

Objetivo: que la persona pueda pasar **todos** los movimientos de su tarjeta de crédito a Kipu desde
estados de cuenta antiguos, **sin duplicados y sin alterar sus saldos actuales**.

Datos reales para validar: 7 estados de cuenta consecutivos de la misma Visa BCP (ciclos del
27/04/26 al 25/11/26) en `C:\Users\Alume\Documents\Estados de Cuenta\`. **Son datos personales:
nunca se copian al repositorio ni se usan como fixtures**; las pruebas usan fixtures sintéticos.

## Estado actual (revisado 2026-12-01)

- `BcpVisaStatementParser` importa del «DETALLE PLAN CUOTAS» solo las filas `01/xx` (compra nueva) y
  omite `02/xx`…; no lee TEA ni interés por cuota. «CUOTA DEL MES» no se registra (correcto).
- Selector de un solo PDF. Detecta un estado de cuenta ya importado por huella.
- Duplicado: misma tarjeta, monto y moneda entre −2 y +3 días; sin comercio. La línea queda «Posible
  duplicado» y desmarcada.
- Pagos a la tarjeta: `payCreditCard` con cuenta origen elegida; desmarcados por defecto.
- Los saldos se derivan del saldo inicial (`openedAt`) más todos los movimientos: importar meses
  pasados hoy **duplicaría efectos** en deuda y cuentas.

## Alcance

1. **Modo histórico.** Las líneas con fecha anterior a la creación de la tarjeta en Kipu (`openedAt`)
   se importan como históricas: cuentan para historial y Análisis (categorías, comercios, productos)
   pero **no** cambian saldo de cuentas ni deuda de la tarjeta. Pagos a la tarjeta históricos no
   tocan la cuenta origen (se omiten o quedan como registro sin efecto). Desde `openedAt` en adelante
   el comportamiento actual (con efecto) se mantiene. Implementación: la que respete el ledger y la
   sincronización (marca de movimiento histórico sin asientos, o asientos compensados); si hace falta
   migración, con prueba SQL y sin aplicarla en remoto (lo hace el orquestador).
2. **Cuotas sin duplicar.** Una compra en cuotas se crea una sola vez (en su `01/xx`). Las filas
   `02/xx`… de estados posteriores se **enlazan** a esa compra (comercio normalizado, fecha de compra,
   monto total, número de cuotas) y marcan la cuota como facturada, verificando el monto. Si la compra
   no existe (se empezó a importar a mitad), se crea como **compra en cuotas en curso** con las cuotas
   ya facturadas y las pendientes; si es histórica, sus cuotas pendientes se agendan para próximos
   pagos/calendario **sin sumar deuda** (ya está en el saldo de apertura de la tarjeta).
3. **Cuotas con interés.** Leer TEA e interés por cuota del detalle; marcar la compra con/sin interés
   y usar los montos reales del banco en el cronograma.
4. **Varios PDFs a la vez.** Selector múltiple; se leen, se ordenan por ciclo (antiguo → nuevo) y se
   procesan en cola con una revisión por estado de cuenta; los ya importados se saltan con aviso.
5. **Duplicados con lo registrado a mano.** Coincidencia por monto, moneda, ventana de fecha y
   similitud del comercio (texto normalizado y comercio de catálogo). Aviso compacto con el movimiento
   que coincide («Ya registrado: KFC · 12 nov · S/ 80») y opciones Enlazar / Importar igual / Omitir.
6. **Pagos a la tarjeta.** Cuenta origen propuesta (la más usada para pagar esa tarjeta); si el pago
   ya existe (registro manual o estado de cuenta de ahorros importado), se enlaza en vez de duplicar.
7. **Resumen por estado de cuenta.** Nuevos, históricos, enlazados, cuotas marcadas/agendadas y
   omitidos; y conciliación: deuda de la tarjeta en Kipu frente al «Saldo total» del banco del último
   estado de cuenta, confirmando que los saldos actuales no cambiaron por lo histórico.

## Workers

| Worker | Alcance | Modelo |
| --- | --- | --- |
| W1 | Puntos 1, 2, 3, 5 y 6: dominio, datos, parser, enlaces, migración si hace falta, pruebas con fixtures sintéticos | GPT 6.2 Sol high |
| W2 | Puntos 4 y 7 + UI de revisión (avisos de duplicado/enlace, histórico, cuotas en curso) | GPT 6.2 Sol medium |
| Revisión | Código y suite completa | Orquestador |
| W3 | Migración remota si existe, instalación y QA en el A16 importando los 7 PDFs reales en la cuenta QA | GPT 6.2 Sol medium |
