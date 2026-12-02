# Control de gastos Argon (Android APK)

Aplicación Android nativa (100% offline, sin permiso de `INTERNET`) para gestión de finanzas personales, precisión monetaria exacta en unidades menores (`long` + `BigDecimal`), multimoneda con tasas manuales e historial inmutable, captura inteligente de **Google Wallet**, sugerencias de **Transporte/Delivery/Compras** con **Bandeja de Revisión**, recurrencias mensuales exactas, recordatorios y respaldos atómicos con cifrado opcional **AES-256-GCM**.

---

## 📦 Versiones Disponibles y Rollback Seguro

Para proteger tu versión estable previa mientras pruebas las mejoras de la especificación técnica:

| Versión | Rama / Tag en Git | Archivo APK en Descargas |
| :--- | :--- | :--- |
| **v1.3.0 (Estable previa)** | Rama `main` / `respaldo-v1.3.0` (Tag `v1.3.0-estable`) | `/home/izaguirre/Descargas/ControlDeGastos_v1.3.0_estable.apk` |
| **v1.4.0 (Fase 1 Mejoras)** | Rama `mejoras-chatgpt-fase1` (Commit `767b12f`) | `/home/izaguirre/Descargas/ControlDeGastos_v1.4.0_fase1.apk` |
| **v1.5.0 (Fase 2 Mejoras)** | Rama `mejoras-chatgpt-fase1` (Commit `eff4860`) | `/home/izaguirre/Descargas/ControlDeGastos_v1.5.0_fase2.apk` |
| **v1.6.0-fase3 (Fase 3 Mejoras)** | Rama `mejoras-chatgpt-fase1` | `/home/izaguirre/Descargas/ControlDeGastos_v1.6.0_fase3.apk` |
| **v1.7.0-fase4 (Mascota + DESIGN v2 + Fase 4)** | Rama `mejoras-chatgpt-fase1` (Commit `6135a55`) | `/home/izaguirre/Descargas/ControlDeGastos_v1.7.0_fase4.apk` |
| **v2.0.0 (Fase 5 — Analítica Local Completa)** | Rama `mejoras-chatgpt-fase1` | `/home/izaguirre/Descargas/ControlDeGastos_v2.0.0_fase5.apk` *(también `ControlDeGastos.apk`)* |

### Cómo volver a la versión v1.3.0 si decides revertir:
```bash
cd /home/izaguirre/.gemini/antigravity-ide/scratch/gastos_control_app
git checkout main
./build_apk.sh
```
*(Nota: Si instalaste v1.4.0–v2.0.0 en tu teléfono, exporta primero un respaldo `.json` antes de desinstalar e instalar una versión con `versionCode` menor, ya que Android no permite hacer downgrade directo de base SQLite v6 → v2 sin reinstalar).*

---

## 🧠 Novedades de Fase 5 (`v2.0.0` — Analítica Financiera Local 100% Offline)

1. **Estadísticas Diarias y Medias Móviles (`LocalAnalyticsEngine.java`):**
   - Media, mediana y desviación estándar de gasto diario (explicitando **población $\sigma$** con denominador $N$ y **muestra $s$** con denominador $N-1$), incluyendo explícitamente todos los **días con gasto `$0`** dentro del intervalo.
   - **Medias móviles de 7 y 30 días** (solo se calculan cuando existe la ventana completa, evitando falsa precisión).
   - **Comparativa mensual normalizada** cuando el mes actual está incompleto (comparando la misma ventana de días `1..hoy` contra el mes anterior y ritmo diario actual vs. mes anterior completo, controlando siempre divisiones por cero).
2. **Detección Robusta de Gastos Inusuales por Categoría (Tukey IQR):**
   - Aplica umbral superior $Q_3 + 1.5 \times \text{IQR}$ por categoría exigiendo **muestra mínima de 10 registros comparables**; cuando hay menos registros muestra **evidencia insuficiente**.
   - Todos los hallazgos se presentan explícitamente como **sugerencias estadísticas locales, no fraude confirmado**, con opción de **corregir categoría** o **ignorar**.
3. **Resumen Ejecutivo Local y Sugerencias Explicables:**
   - Top categorías con participación `%` y variación comparable, comercios frecuentes (últimos 30 días), proporción de gastos fijos vs. variables y tendencia de ritmo (`MA7 vs MA30`).
   - Sugerencias explicables para reclasificar gastos en categorías genéricas (`General`/`Compras`) con aprendizaje local en `merchant_rules` y botón para **ignorar** o **restaurar sugerencias ignoradas**, 100% offline y sin recomendar endeudamiento ni inversiones.

---

## 🐾 Novedades de Mascota Financiera + Argon Pets (`DESIGN_v2.md`) + Fase 4 (`v1.7.0-fase4`)

1. **Mascota Financiera (`FinancialPet.java` + `FinancialPetCore.java`):**
   - Adopta a **Milo** (Perro), **Luna** (Gato) o **Nube** (Conejo) en Canvas vectorial 100 % offline con 4 etapas (`Bebé` 0, `Joven` 60, `Adulto` 180, `Experto` 360 XP), animaciones con respeto a movimiento reducido, tarjeta en **Inicio**, insignia en cabecera y pestaña propia **Mascota**.
   - Recompensas exactas del parche original: `+1` ración por revisión diaria confirmada (incluso sin movimientos), `+3` extra cada 7 días consecutivos, `+5` al cerrar mes con ≥ 7 revisiones dentro del límite sin cambios de límite/moneda; alimentar consume 1 ración y suma `+10 XP` sin usar dinero real ni penalizar gastos.
   - Persistido en `settings.financial_pet_v1`; al **Combinar** respaldos se conserva la mascota local si existe y al **Reemplazar** se adopta la del respaldo (o se conserva la local si el respaldo es antiguo).
2. **Rediseño Visual Argon Pets (`DESIGN_v2.md`):**
   - Paleta semántica moderna (`#7357E8`, `#35C98B`, `#F57078`, `#FFC857`), tarjetas redondeadas `20dp`, botones con relieve táctil de `4dp`, navegación inferior de 5 destinos (**Inicio | Movim. | Análisis | Mascota | Plan**) y avisos en [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
3. **Fase 4 — Metas de Ahorro, Calendario Financiero y Proyecciones 30/60/90d (`DATABASE_VERSION = 6`):**
   - **Metas de ahorro** (`savings_goals`, `goal_contributions`): aportes y retiros atómicos sin alterar gastos globales, protección contra doble asignación de liquidez y cálculo de aporte mensual/diario requerido.
   - **Calendario financiero:** pagos fijos, recordatorios y vencimientos de tarjeta con estados **PAGADO / PENDIENTE / VENCIDO**.
   - **Proyección 30 / 60 / 90 días + Escenarios What-If:** excluye recurrencias ya pagadas, detecta fecha de primer déficit, muestra supuestos explícitos y ofrece alertas configurables con privacidad de montos en pantalla bloqueada por defecto.
   - Respaldos actualizados a `schema_version: 6` (retrocompatibles con `v1`–`v5`).

---

## 📊 Novedades de Fase 3 (`v1.6.0-fase3` — Dashboard, Presupuestos, Análisis y Exportación CSV)

1. **Navegación Inferior (5 destinos) y Tema Oscuro:**
   - Barra inferior fija con **Inicio**, **Movimientos**, **Cuentas**, **Análisis** y **Planificación**, y accesos rápidos a **Respaldo/CSV** y **Ajustes** en el encabezado.
   - Interruptor de **Tema oscuro** en Ajustes con contraste adaptado.
2. **Dashboard y Presupuestos por Categoría (`CategoryBudgetItem`, `BudgetAnalyticsUtils`):**
   - Ahorro neto, tasa de ahorro (`No disponible` cuando ingresos = 0), **gasto diario disponible** (`restante / días incl. hoy`), advertencia explícita de sobregasto y tarjeta de próximos pagos.
   - Migración SQLite `v4 → v5` (`budgets`) + alertas configurables al **80% y 100%** sin duplicados por mes (general y por categoría), respaldadas en JSON `schema_version: 5`.
3. **Movimientos con Búsqueda, Filtros y Deshacer (`TransactionFilterUtils`):**
   - Búsqueda instantánea, filtros por período/tipo/cuenta/origen/moneda, ordenamiento configurable y barra **↶ Deshacer** al eliminar movimientos.
4. **Análisis Visual Offline (`AnalyticsChartView`) y Exportación CSV Segura (`CsvExportUtils`):**
   - Gráfico nativo (3M / 6M / 12M) de **Ingresos vs Gastos** y **Evolución de Saldo** con resumen textual y comparativa vs mes anterior.
   - Exportación **CSV UTF-8** (con BOM para Excel, fechas ISO, escape RFC 4180 y mitigación de inyección de fórmulas `=`, `+`, `-`, `@`).

---

## 🏦 Novedades de Fase 2 (`v1.5.0` — Cuentas, Transferencias, Tarjetas y Reglas Locales)

1. **Cuentas de Activo y Tarjetas de Crédito (`AccountItem`, `AccountLedgerUtils`):**
   - Soporte para cuentas **Efectivo (`CASH`)**, **Bancaria (`BANK`)**, **Ahorro (`SAVINGS`)**, **Tarjeta de Crédito (`CREDIT_CARD`)** y **Otras (`OTHER`)**, con saldo/deuda inicial, moneda, alias, icono/color y archivado sin pérdida de historial.
   - Migración automática no destructiva (`DATABASE_VERSION = 4`) que asigna movimientos históricos a `Cuenta Principal` (`initial_balance_minor = 0`) preservando el balance histórico exacto.
   - Cálculo de **Patrimonio Neto** (`Activos líquidos − Deuda en tarjetas`) visible en Inicio y en la pestaña **Cuentas**.
2. **Tarjetas de Crédito como Pasivo (Sin Doble Conteo):**
   - Comprar con tarjeta registra el gasto **una sola vez** y aumenta la deuda (pasivo) de la tarjeta.
   - Pagar la tarjeta (`💳 Pagar Tarjeta`) genera una transferencia vinculada (`Banco/Efectivo → Tarjeta`) que disminuye tu efectivo y reduce la deuda pendiente sin volver a contabilizar gasto.
   - Control de límite de crédito, **crédito disponible** (explícitamente diferenciado de efectivo líquido), fechas de corte y pago, alertas de uso al **80% / 100%** y aviso de fecha de pago próxima (`≤ 3` días).
3. **Transferencias Atómicas entre Cuentas Propias (`TransferItem`):**
   - Operación atómica SQLite con patas enlazadas (`TRANSFER_OUT` / `TRANSFER_IN`) excluidas del ingreso/gasto global del mes.
   - Soporte multimoneda (almacenando ambos importes y tipo de cambio efectivo) y comisión bancaria opcional registrada explícitamente como gasto (`Comisiones`).
   - Edición (`✎`) y anulación sincronizada de ambos lados (+ comisión) juntos.
4. **Categorías Personalizadas, Subcategorías y Reglas Locales (`CategoryItem`, `MerchantRuleItem`):**
   - Creación de categorías de ingreso/gasto y subcategorías jerárquicas (`Padre / Subcategoría`), archivando categorías usadas en lugar de borrar referencias históricas.
   - Tabla `merchant_rules` 100% offline (`comercio → categoría + cuenta preferida`), editable desde **Ajustes** y capaz de aprender localmente cuando el usuario confirma/edita sugerencias.

## ⚡ Novedades de Fase 1 (`v1.4.0` — Estabilidad y Seguridad de Datos)

1. **Precisión Monetaria Exacta (`MoneyUtils`):**
   - Todos los cálculos, saldos, presupuestos y sumas SQL operan en **enteros `long` de unidades menores** según la escala de cada moneda (`2` decimales para `GTQ`, `MXN`, `USD`, `EUR`, `BRL`; `0` decimales para `CLP`) y `BigDecimal` (`0.10 + 0.20 = 0.30` exacto).
   - Cada operación guarda su importe y moneda original junto con su base histórica y tasa aplicada; editar tasas futuras nunca altera registros pasados.
2. **Respaldos Atómicos, Vista Previa y Cifrado AES-256-GCM (`BackupManager`, `BackupCrypto`):**
   - Validación completa antes de tocar SQLite, vista previa detallada separando **Combinar** (deduplicación por `UUID`) y **Reemplazar**, transacción SQLite única con rollback total ante errores y copia previa recuperable (**⏪ Revertir última restauración**).
   - Cifrado autenticado opcional con contraseña (`PBKDF2-HMAC-SHA256` 100k iteraciones + `AES-256-GCM`) y eliminación de copia automática al portapapeles.
3. **Idempotencia Persistente de Notificaciones y Bandeja de Revisión (`WalletNotificationService`):**
   - Registro persistente `notification_events` con huella SHA-256 resistente a reinicios y reemisiones.
   - Separación entre origen (`source = GOOGLE_WALLET`) y categoría financiera inferida (`Supermercado`, `Alimentación`, `Transporte`, `Compras`, etc.).
   - **Bandeja de Revisión** en Inicio para aceptar, editar o descartar notificaciones ambiguas/repetidas cercanas y **deshacer** capturas automáticas recientes.
4. **Recurrencias Exactas y Alarmas Reconciliadas (`RecurrenceCalendarUtils`, `FixedTransactionsManager`):**
   - Tabla `recurring_occurrences` con restricción `UNIQUE(recurring_id, period_key)`, manejo exacto de días `29/30/31` en febrero y meses cortos, edición y pausa de fijos, vista previa de múltiples cuotas vencidas y reconciliación de alarmas ante cambios de hora o zona horaria.
5. **Monedas y Configuración Inicial:**
   - Sugerencia inicial de **GTQ (`Q`)** en instalaciones nuevas sin alterar la moneda configurada de usuarios existentes; soporte para `GTQ`, `USD`, `EUR`, `MXN`, `BRL`, `CLP` y divisas personalizadas.

---

## 🛠️ Compilación y Pruebas Automatizadas

### Ejecutar pruebas unitarias (JDK 17):
```bash
cd /home/izaguirre/.gemini/antigravity-ide/scratch/gastos_control_app
chmod +x run_tests.sh
./run_tests.sh
```

### Compilar y firmar el APK:
```bash
cd /home/izaguirre/.gemini/antigravity-ide/scratch/gastos_control_app
./build_apk.sh
```
