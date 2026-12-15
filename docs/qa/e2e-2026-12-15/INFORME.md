# Kipu Android E2E QA — December 15, 2026

**Result: 21 PASS · 2 FAIL · 2 NOT REACHABLE.** Pixel_10, `emulator-5554`, main at `2992fc66`. P0–E1 were reconstructed from screenshots 01–56 and the prior worker's transcript; the available transcript starts during D1 and omits some earlier actions. The continuation verified the three flagged cases in the app without repeating their writes, then ran cleanup. Screenshots are under `docs/qa/e2e-2026-12-15/capturas/`; ranges below use their numeric prefixes. All amounts are PEN unless noted.

| Flow | Steps | Expected | Observed | Verdict | Screenshots |
| --- | --- | --- | --- | --- | --- |
| P0 | Settings → plan selection → Premium (annual development mode). | Premium active; Premium features unlocked without a payment. | Settings showed Plan Premium through Dec 15, 2027; QA instruments and planning features were usable. No purchase reported. See cold-start observation below. | PASS | 01, 28, 34, 44 |
| A1 | Mi dinero → Agregar → Efectivo; create QA E2E Efectivo with 500. | Cash 500. | Cash 500. | PASS | 02 |
| A2 | Add a savings account QA E2E Banco with 2,000. | Bank 2,000 and cash 500. | Bank 2,000; cash 500. | PASS | 03 |
| A3 | Add QA E2E Visa, limit 3,000, closes on 20th, due on 5th. | Credit 3,000, debt 0; configured cycle shown. | Credit 3,000, debt 0; closes Dec 20, next due Jan 5. | PASS | 04, 11 |
| A4 | Mi dinero → Agregar a Mi dinero; look for a debit card linked to the bank. | Create a linked debit card if supported. | Account, wallet, cash, credit and transit options; no linked debit-card entry. No balances changed. | NOT REACHABLE | 05 |
| M1 | Manual expense of 50 from cash, full-screen picker; search Comida. | Comida available; cash 500 → 450. | 0 results for Comida, confirmed in live app. The food root is Alimentación; using it, cash reached 450 and bank stayed 2,000. | FAIL | 06, 07, 62 |
| M2 | Register income of 1,000 to QA E2E Banco. | Bank 2,000 → 3,000, cash 450. | Bank 3,000; cash 450. | PASS | 08 |
| M3 | Direct purchase of 200 on QA E2E Visa. | Credit 2,800; debt 200; no cash impact. | Credit 2,800; debt 200; bank 3,000. | PASS | 09–10 |
| M4 | Card purchase of 600 in 3 installments at 0% interest; inspect schedule, calendar and upcoming dues. | 200 each on Jan 5, Feb 5 and Mar 5; labels use “·”; credit 2,200/debt 800. | Preview had 3 × 200, total 600; calendar showed “Compra con tarjeta · Cuota 1/3” and Upcoming Dues showed “QA E2E Visa · Cuota 1/3”; credit 2,200/debt 800. | PASS | 11–16, 56 |
| M5 | Manual expense; select QA E2E Visa and tap the currency label. | Enter USD 20 if supported; check display and conversion. | PEN only; tapping PEN did not open a selector and typing 20 previewed S/ 20.00. Draft discarded, no USD posting or conversion checked. | NOT REACHABLE | 17, 61 |
| M6 | Transfer 300 from QA E2E Banco to QA E2E Efectivo. | Bank 2,700; cash 750. | Bank 2,700; cash 750. | PASS | 18 |
| M7 | Edit M1 to 60 and change Alimentación to Transporte; then void. | Cash 750 → 740 → 800; bank stays 2,700. | Cash 740 after edit, 800 after void; bank 2,700; edited movement marked Anulado. | PASS | 19–21 |
| M8 | Open M3 and register a partial refund of 50. | Credit 2,200 → 2,250; debt 800 → 750. | Refund +50 in Movimientos; credit 2,250 and debt 750. | PASS | 21, 25 |
| M9 | Open manual registration, then Fecha y hora → date picker. | “Hoy · HH:mm” in 24-hour format; “15 dic 2026”, no dot after dic. | “Hoy · 14:53”; “15 dic 2026”. | PASS | 22–23 |
| M10 | Edit M4, open category picker with Suscripciones selected. | Full root name on first line, Actual badge below. | “Suscripciones” untruncated; “Actual” on the second line. | PASS | 24 |
| C1 | Pay 100 from QA E2E Banco to QA E2E Visa. | Bank 2,600; debt 650; available credit 2,350. | Bank 2,600, debt 650, credit 2,350; payment row 100. | PASS | 26–27 |
| G1 | Create goal QA E2E Meta for 1,000, reserve 200 from bank, release 50. | Goal 200 (20%) then 150 (15%); bank ledger 2,600, available to reserve 2,400 then 2,450. | Goal 200 → 150; bank ledger 2,600 and available to reserve 2,450 at the end. Intermediate bank availability of 2,400 is derived, not directly captured. | PASS | 28–32 |
| B1 | Create monthly food budget 300; post a 40 cash expense in its category. | Spent 40, left 260; cash 760. | Used the displayed food root Alimentación (literal Comida unavailable, see M1). Budget spent 40, left 260; cash 760, bank 2,600. | PASS | 33–34 |
| R1 | Create monthly QA E2E Netflix for 45 on Visa, confirm the due payment, check both ledgers, cancel. | Occurrence advances; posted 45 expense visible and increases debt to 695; recurrence canceled. | Due advanced Dec 15 → Jan 15; canceled. Upcoming Dues showed the posted card charge due Jan 5. Visa debt 695/credit 2,305; card ledger and Movimientos search both showed −45. Screenshot 38 was only the top of the unfiltered list, not a missing movement. | PASS | 35–38, 56, 64, 69 |
| D1 | Create a funded 400 borrowing to the bank and pay 100 principal from bank. | Bank 2,600 → 3,000 → 2,900; balance 300 across detail, schedule, calendar and upcoming. | All four debt screens showed 300; bank 3,000 before payment and 2,900 afterwards. Cash 760. | PASS | 39–43, 56 |
| T1 | Escribir una frase for a taxi expense of 25; review and save draft with QA E2E T1 note. | Taxi category, QA E2E Efectivo, 25; cash 760 → 735. | Draft had Taxi y movilidad por aplicativo, QA E2E Efectivo and 25; Movimientos showed −25, cash 735, bank 2,900. External AI consent was not needed. | PASS | 44–46 |
| AN1 | Compare December figures by account and category before offline entry. | Income 1,000; expenses 860 (= 600 + 200 − 50 + 45 + 40 + 25); net 140. Subs 795, food 40, taxi 25; bank 2,900, cash 735. | Income, expenses, net and account balances matched. Category totals matched; the bank/card payment, internal transfer and debt principal did not inflate spending. | PASS | 47–48; category detail in worker1-log |
| S1 | Force-stop/cold start; airplane mode on; add QA E2E Offline expense 10 to bank; reconnect. | QA data persists; bank 2,900 → 2,890, cash 735; pending → synchronized. | Cold start retained bank/cash balances and later app checks found the saved QA records. Bank 2,890 offline, cash 735; one pending row then Sincronizado without pending/error. Airplane mode ended off. | PASS | 50–53 |
| E1 | Datos y privacidad → Movimientos en CSV → confirm export and save to Downloads. | A CSV exists; no restore. | “Exportación guardada”; `/sdcard/Download/kipu-movimientos.csv`, 2,866 bytes, confirmed on emulator. No restore. | PASS | 54–55 |
| X1 | Void QA movements/payment, delete or archive QA entities, select Free, collect crash logs. | Free and no removable active QA records; document protected history/residue. | Free verified and app reported all data synchronized. Goal and budget deleted; bank and cash archived. Visa and Prestamo remain active behind balance/history guards; no additional financial transactions were created just to clear those guards. | FAIL | 59–60, 65–68, 70–79 |

## Failures and reproduction

### M1 — Comida returns no matches
1. In Mi dinero, tap **+ → Registrar manualmente → Gasto**.
2. Enter 50. Tap Cuenta de cargo, select **QA E2E Efectivo**, and tap **Listo**.
3. Open **Categoría** and type **Comida** in the full-screen **Elegir categoría** search.
4. The screen shows **0 resultados** and **No encontramos “Comida”**. Clear the query to see **Alimentación** in the root list. Choosing that root and saving reproduces the correct 450 cash balance, not the requested category label.
   
Evidence: 06 (original), 62 (confirmed). Logcat excerpt: no relevant Kipu exception in the available buffer; this is a visible search/catalog mismatch, not a crash. B1 used the displayed category successfully.

### X1 — Full reset blocked by protected records
1. Under **Planificación → Deudas → QA E2E Prestamo**, in **Historial de pagos**, tap **Anular pago** and confirm. The original 400 balance and 0% resolved return; the 100 payment remains marked Anulado.
2. In that debt's detail, tap **Más opciones → Eliminar deuda**. **Historial protegido** says **Tiene movimientos. Para resolverla, usa Cerrar deuda.** Tapping Eliminar does not dismiss the dialog or remove the debt. The closure route proposes a new manual adjustment or debt forgiveness; neither is a void, deletion, or archive.
3. In **Movimientos**, open the QA Visa payment of 100; there is no void action, including in **Más acciones** (history only). Open the direct 200 QA Visa purchase; the detail says it already has payments applied and offers a refund, not a void. The 600 installment purchase, 50 refund and 45 Netflix purchase were voidable.
4. In **Mi dinero → QA E2E Visa**, the remaining debt is 100 and credit is 2,900. Tap **Archivar tarjeta → Archivar**: it refuses with **CARD_HAS_OUTSTANDING_DEBT: Debes liquidar la deuda de la tarjeta antes de archivarla.** Choose **Eliminar** in the same sheet: **Primero liquida la deuda de la tarjeta**, with only Cancelar available.

Evidence: 59–60, 65–67, 73, 76–77. Logcat excerpt: no relevant Kipu fatal exception in the retained buffers; the quoted card error is the on-screen message, not a logcat line. FAIL denotes incomplete cleanup, not a determination that the accounting guards are defects.

## Other in-app confirmations

- **M5:** Mi dinero → **+ → Registrar manualmente → Gasto → Cuenta de cargo → Tarjetas → QA E2E Visa → Listo**. Tap **PEN (S/)** in the amount header, enter **20** and inspect the preview: no picker opened; the 1-installment preview was **S/ 20.00** with no conversion. Closed without saving.
- **R1:** Schedule **QA E2E Netflix** at **S/ 45 monthly** on QA E2E Visa with first occurrence today. In **Ajustes → Mis recurrencias**, tap **Confirmar pago**, see the next recurrence move one month, then cancel. From the top of **Movimientos**, search **QA E2E Netflix**; the **−S/ 45.00** result is present with detail timestamp **15 dic 2026, 05:00**, synchronized and linked to the recurrence. Also visible in the Visa ledger. The earlier timestamp explains why looking only at the top of the feed was insufficient; no second payment was posted.
- **Plan state on continuation cold start (57–58):** the dashboard initially labeled some instruments **Bloqueado por el plan Free** while Settings still displayed **Plan Premium**. The locks disappeared during the session before the explicit downgrade. Not independently timed or reproduced a second time.

## Test data and final state

| Record | Final state |
| --- | --- |
| QA E2E Efectivo | Archived with 500; prior movement history retained. |
| QA E2E Banco | Archived with 2,300, reconciled as opening 2,000 + funded debt 400 − protected card payment 100. |
| QA E2E Visa | Active; debt 100, available credit 2,900. Archive and deletion blocked. The paid direct purchase (200) and card payment (100) remain. |
| QA E2E Prestamo | Active, 400 outstanding. The funding and history remain; its 100 payment was voided. |
| QA E2E Meta | Deleted; released the remaining 150 reserved from the bank, with previous contribution/withdrawal retained in history. |
| QA E2E Presupuesto | Deleted after voiding the 40 expense; before deletion it showed 0 spent / 300 left. |
| QA E2E Netflix | Recurrence canceled in R1; its 45 card movement voided in X1. Canceled recurrence and void history remain. |
| QA movements | M1 (edited 60) already voided in M7. In X1: voided M2 income 1,000, M4 installment purchase 600, M6 transfer 300, M8 refund 50, B1 expense 40, T1 taxi 25 and S1 offline expense 10. Voided rows remain as audit history. M3 and C1 remain as above. |
| CSV export | Device-local deliverable remains in Downloads; not restored. |

**Final plan:** Settings → Plan Premium → Elegir plan → Free → Activar plan; the app returned to **Plan Free**, development mode, no payment. Datos y privacidad showed **Todo sincronizado** (78–79). No theme, font or animation settings changed during the continuation; no physical-device commands were issued.

## Crash log

Collected `adb -P 15139 -s emulator-5554 logcat -d -b crash` in `crash-log.txt` and searched retained main/system/crash logs for `FATAL EXCEPTION` and `Process: com.kipu.app` (see `kipu-fatal-log.txt`). No Kipu fatal crash was found; the restarted AVD's buffers cannot prove absence during the earlier worker's entire run. The crash buffer is not empty: the emulator's UWB service repeatedly aborted, unrelated to the app:

```text
12-15 20:05:02.788 F DEBUG : >>> /vendor/bin/hw/android.hardware.uwb-service <<<
12-15 20:05:02.788 F DEBUG : Abort message: 'failed to open the serial device: ... No such device or address ...'
```


