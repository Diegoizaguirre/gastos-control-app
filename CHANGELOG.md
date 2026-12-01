# Changelog — Control de Gastos Argon

## [1.5.0-fase2] — 2026-12-01 (Rama `mejoras-chatgpt-fase1`)
Implementación completa de **Fase 2: Cuentas, Transferencias, Tarjetas, Categorías/Subcategorías y Reglas Locales de Comercios** (Sección 4 de la especificación técnica):

### 4.1 Cuentas y Migración SQLite (`DATABASE_VERSION = 4`)
- Nuevas tablas `accounts`, `categories`, `transfers` y `merchant_rules` con índices en `account_id`, `category_id`, `transfer_id` y `merchant_pattern`.
- Soporte de tipos de cuenta: `CASH` (Efectivo), `BANK` (Bancaria), `SAVINGS` (Ahorro), `CREDIT_CARD` (Tarjeta de Crédito / Pasivo) y `OTHER` (Otra), con saldo/deuda inicial, divisa propia, icono, color y estado activo/archivado (`is_archived`).
- Migración incremental sin `DROP TABLE`: asocia todos los movimientos y recurrencias existentes a `Cuenta Principal` (`initial_balance_minor = 0`), conservando exactamente el balance histórico previo.
- Archivado seguro: archivar cuentas con historial oculta la cuenta de selectores activos conservando el 100% de sus movimientos históricos.

### 4.2 Categorías Personalizadas y Subcategorías
- Asociación de movimientos y recurrencias tanto a `account_id` como a `category_id`.
- Creación de categorías personalizadas para gastos, ingresos o ambos, y soporte para subcategorías opcionales mediante `parent_id` (`Alimentación / Cafetería`).
- Archivado de categorías usadas (`is_archived = 1`) en lugar de eliminar referencias históricas.

### 4.3 Transferencias Propias Enlazadas y Atómicas
- Nueva operación atómica `saveOrUpdateTransferAtomic` y `deleteTransferAtomic`: genera simultáneamente `TRANSFER_OUT` en cuenta origen y `TRANSFER_IN` en cuenta destino, excluyéndolas de los totales globales de ingresos/gastos del mes y del presupuesto.
- Soporte para transferencias entre cuentas de distinta moneda (almacenando importe de salida, importe acreditado y tasa de cambio exacta) y comisión bancaria opcional registrada como gasto explícito (`Comisiones`).
- Edición (`✎`) y anulación sincronizada: editar o eliminar cualquiera de los lados actualiza o elimina ambos lados (+ comisión) en una única transacción SQLite.

### 4.4 Tarjetas de Crédito (Pasivos, Crédito Disponible y Alertas)
- Motor contable `AccountLedgerUtils`: modela la deuda de tarjeta como pasivo (`deuda = deudaInicial + comprasTarjeta - abonosTarjeta - reembolsos`), separa estrictamente el **crédito disponible** (`límite - deuda`) del efectivo líquido y calcula el **Patrimonio Neto** (`Activos − Pasivos`).
- Comprar con tarjeta reduce el patrimonio neto y cuenta como gasto **una sola vez**; pagar la tarjeta (`💳 Pagar Tarjeta`) registra una transferencia desde banco/efectivo que reduce efectivo y reduce pasivo sin volver a contar gasto.
- Parámetros de límite de crédito, día de corte y día de pago (con ajuste a meses cortos/febrero), alertas de uso al **80%** y **100%** del límite y recordatorio automático cuando faltan `0..3` días para la fecha de pago con saldo pendiente. No inventa intereses sin parámetros explícitos.

### 4.5 Reglas Locales de Comercios (`merchant_rules`) y Respaldos `schema_version: 4`
- Tabla local `merchant_rules` (`merchant_pattern → target_category + target_account_id`) 100% offline, editable desde **Ajustes**, consultada automáticamente por `WalletNotificationService` y al escribir conceptos, con aprendizaje local confirmado por el usuario (`Recordar categoría y cuenta para este comercio`).
- `BackupManager` actualizado a `CURRENT_SCHEMA_VERSION = 4`: exporta, valida con vista previa y restaura atómicamente cuentas, categorías jerárquicas (dos pasadas padre/hijo), transferencias enlazadas y reglas de comercios, manteniendo retrocompatibilidad con respaldos `v1`–`v3`.

---

## [1.4.0-fase1] — 2026-12-01 (Rama `mejoras-chatgpt-fase1`)
Implementación completa de **Fase 1: Estabilidad y Seguridad de Datos** (puntos 1.1 a 1.5 de la especificación técnica):

### 1.1 Respaldos Atómicos, Validación Previa y Cifrado AES-256-GCM
- Nuevo esquema de respaldo versionado (`schema_version: 3`) con lectura retrocompatible de respaldos `v1` y `v2`.
- Validación estructural completa en memoria (`BackupManager.validateAndPreparePlan`) antes de modificar SQLite o cancelar alarmas.
- Diálogo de **Vista Previa** separando claramente **Combinar** (deduplicación por `UUID` estable y detección opcional de coincidencias en respaldos antiguos sin descartar silenciosamente pagos legítimos) y **Reemplazar** (con confirmación explícita adicional si el respaldo está vacío).
- Restauración e importación ejecutadas en una **única transacción SQLite atómica** (`beginTransaction` / `setTransactionSuccessful`), reprogramando alarmas exclusivamente después del `commit`.
- Respaldo automático previo (`pre_restore_snapshot.json`) en el almacenamiento privado de la app con botón **⏪ Revertir última importación/restauración**.
- Eliminada la copia automática del respaldo al portapapeles.
- Añadido **cifrado autenticado opcional con contraseña** (`BackupCrypto`: `PBKDF2-HMAC-SHA256` con 100,000 iteraciones + `AES-256-GCM` con sal de 16 bytes e IV/nonce aleatorio de 12 bytes, sin almacenar nunca la contraseña).

### 1.2 Precisión Monetaria Exacta (`long` unidades menores + `BigDecimal`)
- Migración de `DatabaseHelper` a `DATABASE_VERSION = 3` (incremental, transaccional y sin `DROP TABLE`), preservando todos los registros previos.
- Nuevo motor monetario `MoneyUtils` basado en enteros `long` en unidades menores según la escala de cada divisa (`0..4` decimales) y `BigDecimal` con `RoundingMode.HALF_UP`.
- Cada transacción conserva: `original_amount_minor`, `currency_code`, `currency_scale`, `base_amount_minor`, `base_currency_code`, `base_currency_scale` y `exchange_rate_decimal`.
- Editar tasas de cambio manuales afecta solo a operaciones futuras y nunca recalcula movimientos históricos.
- Política explícita al cambiar la moneda base principal: el usuario elige entre convertir atómicamente la base histórica con tasa confirmada o conservar los saldos históricos separados sin mezclar bases distintas.

### 1.3 Google Wallet, Idempotencia Persistente y Bandeja de Revisión
- Sustituida la deduplicación volátil de 5 segundos en memoria por tabla persistente `notification_events` con huella SHA-256 (`NotificationIdempotencyUtils`).
- Dos compras legítimas del mismo importe en momentos distintos no se descartan; si ocurren muy seguidas (< 3 min) o si el importe/moneda es ambiguo, se envían a la **Bandeja de Revisión (`pending_notifications`)**.
- **Bandeja de Revisión** en Inicio: permite **Aceptar**, **Editar**, **Descartar** sugerencias/ambiguos y **Deshacer (`↶`)** capturas automáticas recientes.
- Separación estricta entre `source` (`GOOGLE_WALLET`, `TRANSPORT_NOTIF`, `DELIVERY_NOTIF`, `SHOPPING_NOTIF`, `MANUAL`) y `category` financiera (`Supermercado`, `Alimentación`, `Transporte`, `Suscripciones`, `Compras`, etc.).

### 1.4 Recurrencias Atómicas y Reconciliación de Alarmas
- Nueva tabla `recurring_occurrences` con restricción `UNIQUE(recurring_id, period_key)` insertada en la misma transacción SQLite que el movimiento generado.
- `RecurrenceCalendarUtils`: ajuste exacto de días `29`, `30` y `31` en febrero (bisiesto y no bisiesto) y meses de 30 días, sin deriva en cierres de año ni generación de períodos previos a `start_date`.
- Vista previa de confirmación cuando existen múltiples períodos vencidos acumulados.
- Añadidos controles para **Adelantar** (sin duplicar al llegar el vencimiento), **Pausar/Reanudar** y **Editar** tanto movimientos fijos como recordatorios.
- Reconciliación automática de alarmas ante `BOOT_COMPLETED`, `TIMEZONE_CHANGED` y `TIME_SET`.

### 1.5 Monedas y Configuración Inicial
- En instalaciones nuevas se sugiere inicialmente **GTQ (Quetzal Guatemalteco, `Q`)** mediante selector de bienvenida, incluyendo `GTQ`, `USD`, `EUR`, `MXN`, `BRL`, `CLP` y divisas personalizadas con escala configurable (`0..4`).
- En actualizaciones de usuarios existentes **se conserva intacta su moneda base configurada** sin cambios silenciosos.
- Visualización de vigencia y dirección directa e inversa de conversión en tasas manuales.

---

## [1.3.0] — 2026-12-01 (Rama `main` / Tag `v1.3.0-estable`)
- Detección de notificaciones de delivery y compras (PedidosYa, Rappi, Uber Eats, Mercado Libre, Amazon, SHEIN, Temu, etc.) con filtro anti-promociones.
- Endurecimiento de privacidad: lista cerrada de paquetes antes de leer notificaciones y permisos mínimos offline.

## [1.2.0] — 2026-12-01
- Detección de apps de transporte (Uber, DiDi, Cabify, inDrive, Lyft).
- Soporte multimoneda inicial y pregunta diaria programable de ingresos/egresos.

## [1.1.0] — 2026-11-30
- Botón para adelantar gastos e ingresos fijos mensuales.
- Respaldo JSON, agrupación por categorías y captura Google Wallet.
