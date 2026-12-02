# Changelog — Control de Gastos Argon

## [3.0.2] — 2026-12-02 (Rama `fases-8-9-10-argon-v3.0`, `versionCode=17`)
- **Corrección integral de Modo Claro y Modo Oscuro (contraste y ventanas):**
  - `MainActivity.attachBaseContext` + `applyOverrideConfiguration` ahora fija explícitamente `UI_MODE_NIGHT_NO` (cuando el Modo Oscuro de la app está desactivado) o `UI_MODE_NIGHT_YES` (cuando está activado), sincronizado con SQLite y `SharedPreferences`, evitando que el tema oscuro del sistema Android oscurezca tarjetas o ventanas cuando el interruptor interno está apagado.
  - Nuevos temas nativos separados `AppTheme.Light` (`ArgonAlertDialogLight`) y `AppTheme.Dark` (`ArgonAlertDialogDark`) aplicados antes de `super.onCreate` con `recreate()` automático al alternar **Modo Oscuro** en **Perfil**, corrigiendo contraste en diálogos, entradas (`EditText`), `Spinner`, `CheckBox`, `RadioButton` y `Switch`.
  - Corregido contraste de `values-night/colors.xml` (`argon_primary_dark` → `#A995FF`, `argon_text_body` → `#D5D9EA`, `primary` → `#6246D8` con `primary_shadow` `#4630A8`, bordes semánticos oscuros para tarjetas) y eliminados colores oscuros fijos en `MainActivity`, `FinancialPet`, `activity_main.xml` y `dialog_simulate_wallet.xml`.

---

## [3.0.1] — 2026-12-02 (Rama `fases-8-9-10-argon-v3.0`, `versionCode=16`)
- **Corrección Fase 9 (`CloudSafBackupPolicy.verifyEncryptedEnvelopeBytes`):** alineados los nombres de campos verificados en la lectura post-escritura SAF (`salt_b64`, `iv_b64`, `ciphertext_b64`) con el sobre cifrado real generado por `BackupManager.createBackupJson`, evitando un falso fallo de verificación al exportar respaldos `.argonbackup` cifrados.

---

## [3.0.0] — 2026-12-02 (Rama `fases-8-9-10-argon-v3.0`, `versionCode=15`)
Implementación completa de **Fase 10: Inteligencia Local Avanzada 100% Offline** (Sección 7 de `ARGON_IMPLEMENTACION_IDE.md`):

### 10.1 Predicciones Explicables de Flujo de Caja con Incertidumbre (`LocalIntelligenceEngine`)
- Combina la proyección confirmada (fijos, recordatorios y tarjetas) con el gasto variable histórico de 30 días (excluyendo `isFixed=1` para evitar doble conteo) para proyectar saldo **esperado**, **conservador** y **optimista** con banda de incertidumbre explícita ($\pm \sigma \sqrt{N}$).
- Muestra nivel de incertidumbre (alto cuando la muestra variable es limitada o dispersa), supuestos transparentes y aclaración explícita de que nunca representa puntaje crediticio ni asesoría financiera.

### 10.2 Detección de Recurrencias/Suscripciones y Resumen de Gastos Pequeños
- Detección local de cargos repetidos periódicos (**Semanal**, **Quincenal**, **Mensual**, **Anual**) con estimación de costo mensual/anual, próxima fecha estimada, nivel de confianza (`Alta`/`Media`), detección de si ya existe en Fijos y botón de 1 toque **`+ Registrar como Fijo Mensual`**.
- Resumen neutral de **gastos pequeños del mes** (cantidad, acumulado, porcentaje del gasto mensual, ticket promedio y top 3 conceptos).
- Control maestro opt-out en **Perfil** (`swLocalIntelligenceEnabled`) para activar o desactivar las sugerencias de inteligencia local.

### 10.3 Importación CSV con Vista Previa y Deduplicación (`CsvImportUtils`)
- Parser RFC 4180 UTF-8 (compatible con el CSV exportado por Argon incluyendo BOM y desescape de prefijo anti-fórmulas OWASP `'`, y con CSVs genéricos `fecha,tipo,categoria,concepto,monto`), con vista previa previa a SQLite separando filas válidas, duplicados exactos por UUID, posibles duplicados (checkbox desmarcado por defecto) y filas con errores, importando atómicamente (`DatabaseHelper.importTransactionsAtomic`).

### 10.4 Widget de Pantalla de Inicio y Bloqueo Local Opcional
- Nuevo widget offline [`ArgonSummaryWidgetProvider`](src/com/controlgastos/argon/ArgonSummaryWidgetProvider.java) (`res/layout/widget_argon_summary.xml`, `res/xml/argon_summary_widget_info.xml`) con Patrimonio Neto, flujo mensual y acceso rápido `+ Gasto`, ocultando automáticamente los montos (`••••••`) cuando el bloqueo local está activo.
- Bloqueo local opcional [`AppLockManager`](src/com/controlgastos/argon/AppLockManager.java) mediante `KeyguardManager.createConfirmDeviceCredentialIntent` (API 21+: huella, rostro, PIN o patrón del sistema, sin dependencias externas ni internet), configurable desde **Perfil** (`swAppLockEnabled`).
- Nueva suite `tests/Phase10TestSuite.java`: **35 pruebas exitosas, 0 fallidas** (total acumulado: **428 pruebas unitarias JVM**).

---

## [2.4.0] — 2026-12-02 (Rama `fases-8-9-10-argon-v3.0`, `versionCode=14`)
Implementación completa de **Fase 9 (Iteración 1): Respaldos en Nube Optativos vía Storage Access Framework (SAF)** (Sección 6 de `ARGON_IMPLEMENTACION_IDE.md`):

- Nueva tarjeta dedicada en **Respaldo y CSV** (`CloudSafBackupPolicy`, `BackupCoordinator`) usando exclusivamente `ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT` y streams `ContentResolver` (compatible con Google Drive, OneDrive, Dropbox, Nextcloud o carpeta local manteniendo **cero permiso `INTERNET`** en Argon).
- **Solo respaldos cifrados obligatorios** con extensión sugerida `.argonbackup` (`AES-256-GCM` + `PBKDF2-SHA256 v2`, mínimo 12 caracteres, contraseña nunca guardada; aclaración explícita de que la recuperación depende del usuario).
- **Verificación post-escritura obligatoria (read-back):** reabre el `Uri` recién escrito, comprueba coincidencia byte-a-byte, presencia del sobre cifrado, ausencia de datos en claro y descifrado íntegro antes de confirmar éxito.
- Clasificación clara de cancelación del usuario, permisos revocados (`SecurityException`), proveedor sin conexión y falta de espacio; historial local acotado a **7 copias confirmadas** sin borrar archivos ajenos.
- Nueva suite `tests/Phase9TestSuite.java`: **19 pruebas exitosas, 0 fallidas**.
- *Nota sobre Iteración 2 (Google Drive API/OAuth directa):* permanece opcional para el futuro porque requiere permiso `INTERNET`, configuración OAuth propia y dependencias Play Services/Gradle fuera del alcance offline actual.

---

## [2.3.0] — 2026-12-02 (Rama `fases-8-9-10-argon-v3.0`, `versionCode=13`)
Implementación completa de **Fase 8: Evolución de Mascota Financiera Idempotente** (Sección 5 de `ARGON_IMPLEMENTACION_IDE.md`):

- Conserva íntegramente `FinancialPetCore`, especies **Milo / Luna / Nube**, etapas `0 / 60 / 180 / 360 XP`, revisión diaria (`+1`), racha 7 días (`+3`), cierre mensual (`+5`) y alimentación (`+10 XP`) sin reiniciar progreso ni penalizar pausas o gastos esenciales.
- Nueva tabla aditiva no destructiva `pet_reward_events` (`DATABASE_VERSION = 7`, `schema_version = 7` en respaldos retrocompatible con `v1`–`v6`) con clave única por `(tipo, período, entidad)` y **transacción SQLite conjunta atómica** (`commitPetRewardEventAtomic`) para registrar evento y asignar alimento sin duplicación por reintentos, restauración o saltos de reloj/zona horaria.
- Lista blanca ética de hábitos (revisión diaria, conciliación en bandeja de revisión y aportes/cumplimiento de metas de ahorro; nunca premia gastar dinero ni ocultar gastos).
- Animaciones locales ligeras diferenciadas en Canvas vectorial (`idle`, `feed`, `level_up` con aura/chispas doradas) respetando `ANIMATOR_DURATION_SCALE`, y opción **Mostrar mascota financiera** (`swPetEnabled` en **Perfil**) para ocultar la mascota conservando 100% de XP, raciones y especie.
- Nueva suite `tests/Phase8TestSuite.java`: **35 pruebas exitosas, 0 fallidas**.

---

## [2.2.0] — 2026-12-02 (Rama `fases-6-7-argon-v2.2`, `versionCode=12`)
Implementación completa de **Fase 7: Identidad Visual Argon, Icono Argon Atomic y Experiencia/Accesibilidad** (Sección 4 de `ARGON_IMPLEMENTACION_IDE.md`):

### 7.1 Sistema Visual Argon Consolidado y Validación WCAG 2.1 (`ContrastUtils`, `colors.xml`, `values-night/colors.xml`)
- Nuevo motor puro `ContrastUtils.java` para auditar automáticamente contraste WCAG 2.1 (`>= 4.5:1` texto normal, `>= 3.0:1` texto grande y gráficos).
- Paleta clara consolidada en `res/values/colors.xml` (`#7357E8`, `#5540B8`, `#F7F7FC`, `#FFFFFF`, `#EDE9FE`, `#20243A`, `#62697D`, `#16835D`, `#C53D52`, `#F4B740` con texto oscuro `#20243A` a `8.51:1`, y `#3975D5` para gráficos + `#2B5DB0` para texto informativo normal a `6.49:1` tras detectar que `#3975D5` sobre `#FFFFFF` marcaba `4.49:1`).
- Nueva variante nocturna `res/values-night/colors.xml` (`#10121C`, `#1C2030`, `#282D40`, `#F1F2FA`, `#AAB0C4`, `#A995FF`, `#51D9A2`, `#FF8294`, `#91B8FF`) conservando todos los alias `argon_*`.
- Espaciado `4/8/12/16/24dp` (`dimens.xml`), radios `20dp`/`16dp`, objetivo táctil mínimo `48dp` (`styles.xml`, barra de navegación, acciones de fila en `item_transaction.xml` y formularios) y actualización de `AnalyticsChartView` con leyenda no dependiente solo del color y resumen TalkBack dinámico.

### 7.2 Nuevo Icono de Launcher: Argon Atomic
- Recreación vectorial original (sin esquinas blancas ni texto, centrado dentro de la zona segura de `66×66 dp` sobre lienzo `108×108 dp`):
  - `res/drawable/ic_launcher_argon_background.xml` (fondo opaco violeta/índigo completo)
  - `res/drawable/ic_launcher_argon_foreground.xml` ("A" geométrica blanca, órbita lavanda, punto electrón y 3 barras ascendentes verde menta `#51D9A2`)
  - `res/drawable/ic_launcher_argon_monochrome.xml` (capa monocromática para Android 13+)
  - Plantillas listas para activar cuando se actualice `compileSdk >= 26/33`: `assets/adaptive_icon_v26/ic_launcher_argon.xml` y `assets/adaptive_icon_v33/ic_launcher_argon.xml`.
- Generación antialiasing (4× supersampling) de todas las densidades mipmap (`mdpi` 48px, `hdpi` 72px, `xhdpi` 96px, `xxhdpi` 144px, `xxxhdpi` 192px) y versión de publicación `assets/store/ic_launcher_argon_512.png` (512×512 px).
- `AndroidManifest.xml` actualizado a `android:icon="@mipmap/ic_launcher_argon"`, `versionCode="12"`, `versionName="2.2.0"`, manteniendo `minSdkVersion=21`, `targetSdkVersion=33`, `allowBackup=false`, sin permiso `INTERNET` y misma firma de actualización.
- *Nota transparente:* El archivo raster opcional `a_clean_high_resolution_app_icon_on_a_white_canva.png` no estuvo presente en el entorno local, por lo que las capas vectoriales y PNGs se diseñaron fielmente a partir de la especificación técnica de la Sección 4.

### 7.3 Navegación de 5 Destinos, Edición de Movimientos y Accesibilidad
- Barra de navegación inferior consolidada en los 5 destinos de Fase 7: **Inicio | Movim. | Análisis | Plan | Perfil**, preservando acceso directo a todas las funciones previas (**Perfil** integra tarjeta de acceso rápido a **Mascota Financiera**, **Cuentas y Tarjetas** y **Respaldo/CSV**, además de preferencias, convención decimal, tema oscuro, Wallet, monedas y reglas de comercios).
- **Edición de movimientos regulares** (`showEditTransactionDialog` + `DatabaseHelper.updateTransaction`) habilitada en **Inicio** y **Movimientos** junto a la edición de transferencias vinculadas, respetando la convención decimal configurada y conservando UUID/fecha histórica.
- Navegación **Atrás coherente** (`onBackPressed`) y preservación de pestaña activa, calendarios, búsqueda, filtros, paginación y horizonte de proyección ante rotación/recreación (`onSaveInstanceState`).
- Botones flexibles (`wrap_content` + `minHeight="48dp"`) para fuentes grandes hasta 200%, descripciones TalkBack (`contentDescription`) en botones iconográficos y verificación de reducción de animaciones (`ANIMATOR_DURATION_SCALE`).
- Nueva suite `tests/Phase7TestSuite.java`: **67 pruebas exitosas, 0 fallidas** (total acumulado: **339 pruebas unitarias JVM**).

---

## [2.1.0] — 2026-12-02 (Rama `fases-6-7-argon-v2.2`, `versionCode=11`)
Implementación completa de **Fase 6: Estabilidad, Seguridad, Arquitectura Modular y Rendimiento** (Sección 3 de `ARGON_IMPLEMENTACION_IDE.md`):

### P0: Integridad Monetaria, Restauración Atómica y Criptografía v2
- **Convención decimal explícita (`MoneyUtils`):** nuevo `DecimalConvention` (`DOT_DECIMAL` / `COMMA_DECIMAL`), parser estricto `parseDecimalStrict(raw, conv)` / `parseForm*` con ejemplos de formato en formularios y selector configurable en **Perfil → Formato numérico en formularios**. Rechaza entradas ambiguas (`0,500` bajo punto decimal o `0.500` bajo coma decimal), separadores mixtos, espacios internos, precisión excesiva sobre la escala de moneda, valores positivos que se conviertan en cero y desbordamientos; sin alterar datos históricos almacenados ni CSV antiguos.
- **Snapshots pre-restauración atómicos (`AtomicSnapshotStore` + `BackupManager`):** `savePreRestoreSnapshot` ya nunca silencia errores; escribe a archivo temporal con `flush()` + `fd.sync()`, verifica byte-a-byte y estructuralmente antes de reemplazar atómicamente, mantiene retención acotada de **máximo 3 copias privadas locales (sin cifrar)** con opción de borrado manual en UI, y aborta la restauración antes de abrir la transacción SQLite si el snapshot falla.
- **Cifrado de respaldos v2 (`BackupCrypto`):** exige mínimo **12 caracteres** y **150,000 iteraciones PBKDF2-HMAC-SHA256** (`crypto_version=2`) para nuevos respaldos cifrados AES-256-GCM, con límites estrictos anti-DoS sobre iteraciones (`10,000..600,000`) y tamaño (`20 MB`) al importar archivos no confiables; conserva 100% compatibilidad de lectura con respaldos v1 existentes.
- **Compilación reproducible sin secretos (`build_apk.sh`, `run_tests.sh`, `.gitignore`):** eliminadas rutas personales absolutas y contraseñas literales del repositorio; resolución parametrizable mediante variables de entorno, `local.properties` y `signing.properties` (ignorados por Git, con plantillas `*.example`) y fallback seguro a APK `DEBUG` etiquetado si falta la firma release.

### P1: Extracción Modular por Dominios, Concurrencia y Paginación
- Nuevos paquetes modulares manteniendo clases puente existentes sin migración destructiva:
  - `data/`: `FinanceRepository`, `SqliteFinanceRepository`
  - `domain/`: `DashboardSnapshot`, `TransactionsPageSnapshot`
  - `presentation/`: `DomainInvalidationBus` (invalidación selectiva por dominio y coalescing reemplazando cascadas globales de `refreshAllData()`), `AsyncTaskDispatcher` (pool de lectura + cola serializada de escritura anti doble-toque + cancelación por generación en cambio de pestaña y `onDestroy()`), `DashboardController`, `TransactionsController`
  - `backup/`: `BackupCoordinator` (cifrado, descifrado/validación, restauración atómica, reversión y exportación CSV fuera del hilo principal)
- **Movimientos paginados y agrupados por fecha:** carga incremental (`DEFAULT_PAGE_SIZE = 50` + botón `"Cargar más"`), encabezados diarios con totales del día y búsqueda con debounce (180 ms).
- **Analítica unificada en segundo plano:** una sola lectura SQLite compartida para tendencia y métricas Fase 5 fuera del hilo UI.
- Nueva suite `tests/Phase6TestSuite.java` con pruebas unitarias + benchmark sintético (`100`, `1,000`, `10,000` movimientos): **66 pruebas exitosas, 0 fallidas**.

---

## [2.0.1] — 2026-12-02 (Rama `mejoras-chatgpt-fase1`, Tag `v2.0.1-fase5`, `versionCode=10`)
- Corrección de cierre inesperado al abrir en dispositivo real tras actualizar desde versiones anteriores: `DatabaseHelper.onUpgrade()` ya no ejecuta `createIndexes(db)` antes de crear las tablas `budgets` y `savings_goals`, y `AndroidManifest.xml` corrige la referencia de icono de aplicación.

---

## [2.0.0] — 2026-12-02 (Rama `mejoras-chatgpt-fase1`)
Implementación completa de **Fase 5: Analítica Financiera Local 100% Offline** (Sección 7 de la especificación técnica):

### 7.1 Estadísticas Diarias, Medias Móviles y Comparativa Normalizada (`LocalAnalyticsEngine.java`)
- Cálculo exacto de **media**, **mediana** y **desviación estándar de gasto diario** explicitando tanto **población ($\sigma$, denominador $N$)** como **muestra ($s$, denominador $N-1$)**, incluyendo explícitamente todos los **días sin gasto (`0`)** dentro del intervalo de 30 días y excluyendo ingresos/transferencias.
- **Medias móviles de 7 y 30 días** (con reporte `N/D` cuando la ventana no está completa para evitar falsa precisión).
- **Comparativa mensual normalizada** cuando el mes actual está incompleto: compara la misma ventana `días 1..hoy` frente al mes anterior y el ritmo diario actual frente al mes anterior completo, controlando estrictamente divisiones por cero (`N/D` si denominador es `0`).

### 7.2 Detección Robusta de Gastos Inusuales por Categoría (Tukey IQR)
- Implementación exacta de cuartiles interpolados ($Q_1$, $Q_3$, $\text{IQR} = Q_3 - Q_1$) y umbral superior $Q_3 + 1.5 \times \text{IQR}$ por categoría.
- Exige **muestra mínima de 10 registros comparables** por categoría (`DEFAULT_MIN_IQR_SAMPLE = 10`); las categorías con menos registros se reportan explícitamente como **evidencia insuficiente**.
- Los resultados se muestran como **sugerencias estadísticas locales (no fraude confirmado)**, con acciones para **corregir categoría** o **ignorar**.

### 7.3 Resumen Ejecutivo Local y Sugerencias Explicables
- Nuevo panel en la pestaña **Análisis** (`MainActivity.java` + `activity_main.xml`) con:
  - Top categorías del mes con participación `%` y variación frente al período comparable.
  - Comercios frecuentes en los últimos 30 días (`≥ 2` visitas) con conteo, total y ticket promedio.
  - Desglose de gastos fijos/recurrentes vs. variables y tendencia de ritmo (`MA7 vs MA30`: `Acelerando` / `Estable` / `Bajando`).
  - Sugerencias explicables de reclasificación para gastos en `General`/`Compras` (basadas en `merchant_rules`, historial local y heurística determinística offline), con botones **Aplicar y aprender**, **Ignorar** (persistido en `settings.ignored_analytics_suggestions`) y **Restaurar ignoradas**, sin IA en la nube ni recomendaciones de endeudamiento o inversión.
- Corregidos helpers de compatibilidad en `MoneyUtils.java` (`minorToLegacyDouble`, `parseStrictPositiveMinor`, `parsePositiveRateOrOne`) y `ScrollView` en `MainActivity.java` para compilación completa con `build_apk.sh`.

---

## [1.7.0-fase4] — 2026-12-02 (Rama `mejoras-chatgpt-fase1`)
Integración completa de **Mascota Financiera (`mascota_financiera.patch`)**, **Rediseño Gráfico Argon Pets (`DESIGN_v2.md`)** y **Fase 4: Planificación, Metas de Ahorro, Calendario Financiero y Proyecciones 30/60/90 días** (Sección 6 de la especificación técnica):

### Mascota Financiera (`FinancialPet.java` + `FinancialPetCore.java`)
- Integración manual limpia sobre Fase 1–3 conservando el 100 % de las reglas originales del parche (`mascota_financiera.patch` fallaba al aplicar automáticamente con `git apply --check` sobre `BackupManager.java` y `MainActivity.java` por evolución previa de Fases 1–3).
- Tres especies adoptables en Canvas vectorial 100 % offline: **Milo** (Perro), **Luna** (Gato) y **Nube** (Conejo), con 4 etapas (`Bebé` 0 XP, `Joven` 60 XP, `Adulto` 180 XP, `Experto` 360 XP), animaciones suaves (respiración, parpadeo, cola, corazones al interactuar) y respeto a movimiento reducido (`ANIMATOR_DURATION_SCALE`).
- Recompensas originales exactas: `+1` ración por revisión diaria confirmada (incluso sin movimientos), `+3` raciones extra cada 7 días consecutivos, `+5` raciones al cerrar mes con ≥ 7 revisiones y gastos dentro del límite original sin cambios de límite/moneda; alimentar consume 1 ración y otorga `+10 XP` sin dinero real ni penalizaciones.
- Persistencia única en `settings.financial_pet_v1` (sin tabla nueva). `BackupManager` conserva la mascota local existente al **Combinar** y adopta la del respaldo al **Reemplazar** (conservando la local si un respaldo antiguo no incluye la clave).
- Hooks exactos conectados en el flujo de revisión diaria (`MainActivity.java`) y nueva pestaña dedicada **Mascota** + tarjeta compacta en **Inicio** + indicador de racha/raciones en cabecera.

### Rediseño Gráfico Argon Pets (`DESIGN_v2.md` v2.0)
- Paleta semántica `DESIGN_v2.md` en `res/values/colors.xml` (`primary #7357E8`, `income #35C98B`, `expense #F57078`, `reward #FFC857`, `background #F8F7FC`) preservando todos los alias `argon_*` y el modo oscuro.
- Nuevas dimensiones (`res/values/dimens.xml`), tarjetas redondeadas `20dp`, tarjeta lavanda para mascota (`bg_card_pet.xml`), botones con relieve táctil de `4dp` y estado presionado (`bg_button_primary`, `bg_button_income`, `bg_button_expense`, `bg_button_reward`, `bg_button_secondary`) y tipografía `sans-serif-medium` sin mayúsculas forzadas.
- Navegación inferior de 5 destinos: **Inicio | Movim. | Análisis | Mascota | Plan**, con accesos rápidos en cabecera a **Cuentas y Tarjetas**, **Respaldo y CSV**, **Mascota** y **Ajustes**.
- Documentación de recursos/licencias en `THIRD_PARTY_NOTICES.md`.

### Fase 4 — Planificación, Metas, Calendario y Proyecciones (`DATABASE_VERSION = 6`)
- Migración SQLite incremental y transaccional `v5 → v6` sin `DROP TABLE`: nuevas tablas `savings_goals` y `goal_contributions` con índices por `uuid` y `goal_id`.
- **Metas de ahorro (`SavingsGoalItem`, `GoalContributionItem`, `FinancialPlanningUtils`):** creación, aportes (`CONTRIBUTE`) y retiros/desasignaciones (`WITHDRAW`) atómicos que **nunca** cuentan como gasto global; control explícito de liquidez libre no asignada para evitar contar el mismo dinero dos veces entre metas distintas; cálculo de avance `%` y aporte diario/mensual requerido hasta fecha objetivo.
- **Calendario financiero:** consolidación cronológica de gastos/ingresos fijos, vencimientos de tarjetas de crédito con deuda y recordatorios, diferenciando estados **PAGADO**, **PENDIENTE** y **VENCIDO**.
- **Proyección de flujo 30 / 60 / 90 días:** `liquidez actual + ingresos previstos − gastos previstos`, excluyendo recurrencias ya aplicadas (`recurring_occurrences`) y recordatorios pagados para evitar doble conteo; reporta saldo final, saldo mínimo proyectado, fecha de primer déficit, supuestos explícitos y simulador de **escenarios What-If temporales en memoria** sin alterar la base real.
- **Alertas de riesgo y privacidad (`BudgetManager`):** alertas diarias de riesgo de déficit proyectado (`risk_alerts_enabled`) con protección de pantalla bloqueada activada por defecto (`hide_amounts_lockscreen`, usando `Notification.VISIBILITY_PRIVATE` + versión pública sin montos).
- `BackupManager` actualizado a `CURRENT_SCHEMA_VERSION = 6` para respaldar y restaurar atómicamente `savings_goals` y `goal_contributions`, manteniendo retrocompatibilidad con `v1`–`v5`.

---

## [1.6.0-fase3] — 2026-12-02 (Rama `mejoras-chatgpt-fase1`)
Implementación completa de **Fase 3: Dashboard, Presupuestos, Análisis, Exportación CSV y Tema Oscuro** (Sección 5 de la especificación técnica):

### 5.1 Navegación Inferior de 5 Destinos y Tema Oscuro
- Encabezado compacto con accesos rápidos a **Respaldo/CSV (`💾 CSV/JSON`)** y **Ajustes (`⚙ Ajustes`)**, y nueva barra de navegación inferior de 5 destinos: **Inicio**, **Movimientos**, **Cuentas**, **Análisis** y **Planificación**.
- Nuevo **Tema Oscuro** (`swDarkMode` en Ajustes, persistido en `settings.dark_mode_enabled`) con paleta Argon Dark de alto contraste, áreas táctiles accesibles y etiquetas `contentDescription`.

### 5.2 Dashboard Enriquecido
- Muestra **Ahorro neto del mes** y **Tasa de ahorro** (`(ingresos - gastos) / ingresos × 100`, o `"No disponible"` cuando `ingresos = 0`).
- Tarjeta de presupuesto con **gasto diario disponible** (`restante / días restantes incluyendo hoy`) y advertencia explícita de **sobregasto negativo** (sin ocultar valores negativos).
- Nueva tarjeta de **Próximos pagos y compromisos** (recordatorios pendientes y fechas de pago próximas de tarjetas de crédito).

### 5.3 Movimientos: Búsqueda, Filtros Multicriterio y Deshacer Eliminación
- Motor `TransactionFilterUtils`: búsqueda en tiempo real por concepto/categoría/moneda/origen, filtros combinables por período, tipo, cuenta, origen y moneda, y ordenamiento (`Más recientes`, `Más antiguos`, `Mayor monto`, `Menor monto`).
- Banner inmediato **Deshacer (`↶ Deshacer`)** al eliminar un movimiento, reinsertándolo atómicamente (`restoreDeletedTransactionAtomic`) con su `UUID`, cuenta, categoría y montos originales.

### 5.4 Presupuestos por Categoría y General (`DATABASE_VERSION = 5`)
- Migración incremental SQLite `v4 → v5` sin `DROP TABLE`: nueva tabla `budgets` (`CategoryBudgetItem`) con índices por `uuid` y `category_name`.
- Motor `BudgetAnalyticsUtils`: calcula monto planificado, consumido, restante, porcentaje, gasto diario disponible y sobregasto explícito; excluye ingresos y transferencias propias, evita doble conteo y separa gastos no presupuestados.
- `BudgetManager` actualizado con alertas configurables al **80%** y **100%** (tanto para presupuesto general como por categoría), deduplicadas por mes (`last_alert_80_month` / `last_alert_100_month`).
- `BackupManager` actualizado a `CURRENT_SCHEMA_VERSION = 5` para respaldar y restaurar atómicamente `budgets` manteniendo retrocompatibilidad con respaldos `v1`–`v4`.

### 5.5 Análisis y Gráficos Nativos Offline
- Nuevo componente `AnalyticsChartView` (sin dependencias externas, compatible API 21+ y tema oscuro) con modos **Ingresos vs Gastos** (barras agrupadas) y **Evolución de Saldo** (línea de flujo acumulado) para rangos **3M / 6M / 12M**.
- Alternativa textual accesible y **Comparativa vs Mes Anterior** con manejo seguro de denominador cero.

### 5.6 Exportación CSV UTF-8 Segura (`CsvExportUtils`)
- Exportación vía Storage Access Framework (`ACTION_CREATE_DOCUMENT`, `text/csv`) y opción de compartir.
- Columnas estables: `id,fecha,tipo,cuenta,categoria,concepto,monto_original,moneda,monto_base,moneda_base,tasa,origen`, BOM UTF-8 para Excel, fechas ISO (`yyyy-MM-dd`), escape RFC 4180 y mitigación de inyección de fórmulas (`=`, `+`, `-`, `@`, `\t`, `\r`).

---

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

---

## Nota sobre Opcional Futuro (Fase 9 — Iteración 2)

- **Google Drive API / OAuth directa + WorkManager:** requiere aprobar permiso `INTERNET`, configurar proyecto OAuth de Google Cloud y migrar el build a Gradle/Play Services. Mientras tanto, la **Iteración 1 (SAF `.argonbackup` cifrado)** implementada en `v2.4.0`–`v3.0.0` ya permite guardar y recuperar respaldos cifrados desde Google Drive, OneDrive, Dropbox o Nextcloud instalados manteniendo Argon 100% offline.
