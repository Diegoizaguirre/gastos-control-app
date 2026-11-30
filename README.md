# Control de gastos (Android APK)

Aplicación Android nativa de alto rendimiento para gestión integral de finanzas personales, agrupación por categorías, copia de seguridad/restauración entre dispositivos, detección automática de compras desde **Google Wallet**, control de presupuesto mensual y alertas programadas.

---

## 📱 Archivo APK Listo para Instalar

El archivo APK (`v1.1.0`) ya está compilado, optimizado con `zipalign` y firmado con esquemas v1, v2 y v3:

- **Descargas:** `/home/izaguirre/Descargas/ControlDeGastos.apk`
- **Proyecto:** `/home/izaguirre/.gemini/antigravity-ide/scratch/gastos_control_app/ControlDeGastos.apk`

---

## ⚡ Características Principales

### 1. Control de Balance en Tiempo Real
- **Cálculo Neto Instantáneo:** `Balance = Total Ingresos — Total Gastos`.
- Registro de gastos (`—`) e ingresos (`+`) con descuento/suma inmediata.

### 2. Pestaña de Categorías (Agrupación y Totales)
- Agrupa automáticamente todos los movimientos que pertenezcan a una misma categoría (sin importar mayúsculas o espacios).
- Permite alternar entre **Gastos por Categoría** e **Ingresos por Categoría**.
- Filtro por **Mes específico** (`◀ Noviembre 2026 ▶`) o **Todo el Historial**.
- Muestra el monto total acumulado de cada categoría, la cantidad de movimientos que la componen, su porcentaje respecto al total general y una barra de progreso visual.
- Al tocar cualquier categoría se abre un desglose detallado con todos los movimientos individuales de esa categoría.

### 3. Pestaña de Respaldo y Restauración (Backup & Restore)
- **Guardar Archivo de Respaldo (`.json`):** Exporta en un único archivo todos los gastos, ingresos, movimientos fijos mensuales, recordatorios y configuraciones del usuario (como el límite mensual de gastos).
- **Compartir / Copiar Respaldo:** Permite enviar el respaldo directamente por WhatsApp, Google Drive, Telegram, correo o portapapeles hacia otro dispositivo.
- **Restablecer en Otro Dispositivo:** Selecciona el archivo `.json` (o pega el contenido) y elige entre **reemplazar** los datos o **combinarlos** con los existentes, reprogramando automáticamente las alarmas y recordatorios pendientes.

### 4. Detección Automática de Google Wallet (Google Pay)
- Servicio nativo en segundo plano (`WalletNotificationService`) que intercepta notificaciones de compras de Google Wallet y registra el gasto automáticamente.

### 5. Límite de Gastos, Fijos Mensuales y Recordatorios
- Alerta de presupuesto mensual al llegar al 90% y al 100% del límite configurado.
- Gastos e ingresos fijos que se aplican solos cada nuevo mes.
- Recordatorios de pagos con notificaciones programadas.

---

## 🛠️ Recompilación

```bash
cd /home/izaguirre/.gemini/antigravity-ide/scratch/gastos_control_app
./build_apk.sh
```
