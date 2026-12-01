# Control de gastos Argon (Android APK)

Aplicación Android nativa (100% offline, sin permiso de `INTERNET`) para gestión de finanzas personales, precisión monetaria exacta en unidades menores (`long` + `BigDecimal`), multimoneda con tasas manuales e historial inmutable, captura inteligente de **Google Wallet**, sugerencias de **Transporte/Delivery/Compras** con **Bandeja de Revisión**, recurrencias mensuales exactas, recordatorios y respaldos atómicos con cifrado opcional **AES-256-GCM**.

---

## 📦 Versiones Disponibles y Rollback Seguro

Para proteger tu versión estable previa mientras pruebas las mejoras de la especificación técnica:

| Versión | Rama / Tag en Git | Archivo APK en Descargas |
| :--- | :--- | :--- |
| **v1.3.0 (Estable previa)** | Rama `main` / `respaldo-v1.3.0` (Tag `v1.3.0-estable`) | `/home/izaguirre/Descargas/ControlDeGastos_v1.3.0_estable.apk` |
| **v1.4.0 (Fase 1 Mejoras)** | Rama `mejoras-chatgpt-fase1` | `/home/izaguirre/Descargas/ControlDeGastos_v1.4.0_fase1.apk` |

### Cómo volver a la versión v1.3.0 si decides revertir:
```bash
cd /home/izaguirre/.gemini/antigravity-ide/scratch/gastos_control_app
git checkout main
./build_apk.sh
```
*(Nota: Si instalaste v1.4.0 en tu teléfono, exporta primero un respaldo `.json` antes de desinstalar e instalar una versión con `versionCode` menor, ya que Android no permite hacer downgrade directo de base SQLite v3 → v2 sin reinstalar).*

---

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
