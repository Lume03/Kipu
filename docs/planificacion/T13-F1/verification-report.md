# T13 F1 · Verificación local

**Veredicto local · APPROVED**

| Defecto | Causa | Corrección y cobertura |
| --- | --- | --- |
| T13-01 | El manejador de excepciones de importación interceptaba errores de integridad del contrato de movimientos delegado. | El RPC conserva el SQLSTATE original, tanto en el camino ordinario como al registrar una compra activa con datos del estado. pgTAP verifica `23514` y ejecuta `category_type_test.sql`. |
| T13-02 | La reconciliación exigía que el principal de las cuotas coincidiera con el precio impreso. La sincronización aplicaba la misma igualdad. | Room y PostgreSQL conservan cada importe verificado y recalculan el principal estimado sin reducirlo por debajo de cero. Las pruebas cubren capitalización, tasa distinta en una cuota posterior y contradicción del importe ya verificado. |
| T13-03 | Cada fila evaluaba la coincidencia por separado y ninguna podía reservar la compra para esa cuota. | La revisión asigna filas por posición a compras ordenadas por identificador cuando coinciden los conteos. Si hay ambigüedad, muestra los destinos disponibles y valida la elección antes de confirmar. Room y Compose comprueban ambos caminos. |
| T13-04 | El pasivo de tarjeta siempre abría en cero y el resumen solo comparaba la moneda de la tarjeta seleccionada. | El alta registra un pasivo de apertura fechado. Una Visa BCP puede usar un pasivo PEN y otro USD asociados a la misma tarjeta física. La línea registrada se mantiene en su moneda. El último resumen con diferencias permite aplicar una corrección auditable por moneda. Las pruebas cubren aperturas, pagos, asientos, sincronización de los hechos de apertura y la acción explícita. |

## Archivos principales

- RPC, cronograma, pasivo y pruebas SQL en [la migración T13](../../../supabase/migrations/20261201214500_historical_credit_statements.sql) y [su suite pgTAP](../../../supabase/tests/database/historical_credit_statements.test.sql).
- Cuotas y sincronización en [StatementCreditSchedule.kt](../../../app/src/main/java/com/kipu/app/feature/accounts/data/StatementCreditSchedule.kt) y [MovementHydration.kt](../../../app/src/main/java/com/kipu/app/feature/movements/data/sync/MovementHydration.kt).
- Asignación y conciliación en [StatementInstallmentMatches.kt](../../../app/src/main/java/com/kipu/app/feature/statements/data/local/StatementInstallmentMatches.kt), [ConfirmStatementImport.kt](../../../app/src/main/java/com/kipu/app/feature/statements/domain/ConfirmStatementImport.kt) y [StatementReviewScreen.kt](../../../app/src/main/java/com/kipu/app/feature/statements/presentation/StatementReviewScreen.kt).
- Alta y pasivo en [UnifiedInstrumentFormScreen.kt](../../../app/src/main/java/com/kipu/app/feature/accounts/presentation/instruments/UnifiedInstrumentFormScreen.kt) y [OfflineFirstFinancialInstrumentsRepository.kt](../../../app/src/main/java/com/kipu/app/feature/accounts/data/OfflineFirstFinancialInstrumentsRepository.kt).
- Pruebas Android locales en [HistoricalStatementImportTest.kt](../../../app/src/test/java/com/kipu/app/feature/statements/HistoricalStatementImportTest.kt) y [StatementReviewScreenTest.kt](../../../app/src/test/java/com/kipu/app/feature/statements/presentation/StatementReviewScreenTest.kt).

## Resultados

- Docker local con `npx supabase start`, `npx supabase db reset --local` y `npx supabase test db`. Pasaron los 91 archivos y 1.784 casos, con 52 casos en la suite T13.
- `npx supabase db advisors --local --level warn` terminó sin avisos.
- Pasaron 191 pruebas JVM focalizadas de importación, crédito, pagos, apertura, sincronización e hidratación.
- La comprobación final de la pantalla de revisión pasó sus 16 pruebas e incluyó la selección de USD al elegir una Visa BCP asociada.
- El lector procesó los siete PDF privados desde su ubicación original. Todos conciliaron en PEN y USD. Las pruebas de regresión usan datos sintéticos.

La Visa BCP asociada se registra con un instrumento por moneda. La línea introducida se conserva en PEN y el pasivo asociado registra el saldo USD en su propia moneda. La verificación se limitó a Docker, JVM y el lector local. Los cambios quedan en el árbol de trabajo de `main`.
