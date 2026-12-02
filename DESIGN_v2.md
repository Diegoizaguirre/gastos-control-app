# Argon Pets — Sistema de diseño e instrucciones de implementación

**Proyecto:** Control de gastos (Android nativo)  
**Versión de la guía:** 2.0 · rediseño visual compatible con la mascota financiera existente  
**Destinatario:** agente de programación de Antigravity IDE  
**Objetivo:** transformar la interfaz actual en una aplicación financiera amigable, moderna y gamificada, sin sacrificar precisión, privacidad ni funcionalidades existentes.

> Concepto creativo: **Tus finanzas crecen contigo.**
>
> Argon Pets es el nombre provisional del sistema visual, no una orden de cambiar el nombre público, el identificador de paquete ni la firma del APK.

## 0. Contrato de integración y prioridad de fuentes

Esta versión sustituye íntegramente a DESIGN.md v1.0. El rediseño gráfico no es una segunda implementación de la mascota financiera. Colocar esta guía (renombrada `DESIGN.md`) y `mascota_financiera.patch` en la raíz del proyecto, si el parche aún no está aplicado.

**Prioridad obligatoria:** (1) conservar los datos y las funcionalidades financieras del repositorio real y los cambios autorizados por el usuario; (2) para mascotas, respetar el código de `FinancialPet.java` y la integración existente o, si todavía no se aplicó, el parche original `mascota_financiera.patch`; (3) para apariencia, utilizar los tokens, componentes y navegación de esta guía. Las reglas de puntos y XP de DESIGN v1 quedan anuladas. No implementar dos motores de mascotas ni dos almacenes de progreso.

La versión 2 se ha redactado a partir del DESIGN v1, del código base disponible y del resumen recuperado del chat «Implementar mascota financiera». El archivo completo del parche no estuvo disponible para inspección directa al redactar esta guía: las firmas de métodos, los umbrales de crecimiento, las claves de persistencia y la semántica exacta de restauración deben comprobarse en el parche o en el repositorio real. Las reglas resumidas en la sección 7 sirven para contrastar la implementación, no para sustituir el código original. Ante una discrepancia de comportamiento, conservar la implementación autorizada y documentarla; no cambiar constantes o datos por inferencia.

### 0.1 Procedimiento antes del rediseño

1. Inspeccionar el estado del repositorio (`git status --short`, si usa Git), el código y las instrucciones de fases previamente autorizadas por el usuario. No avanzar más allá de la fase autorizada ni revertir cambios ajenos.
2. Buscar `src/com/controlgastos/argon/FinancialPet.java`, las referencias en `MainActivity.java`, el respaldo en `BackupManager.java` y la documentación de mascota en `README.md`. Comparar con el parche original cuando esté disponible. La presencia de la clase por sí sola no demuestra que toda la integración esté completa.
3. Si la implementación está completa, no reaplicar el parche. Si está ausente y el parche existe, revisar sus rutas y cambios; ejecutar `git apply --check mascota_financiera.patch` desde la raíz adecuada y, solo si es aplicable sin conflictos, `git apply mascota_financiera.patch`. No usar comandos destructivos ni `--reject` para forzar una aplicación. Si falla por cambios de contexto, reconciliar manualmente los cambios identificados, conservando modificaciones locales. Una comprobación inversa (`git apply --reverse --check mascota_financiera.patch`) puede ayudar a detectar una aplicación previa, pero no reemplaza la inspección.
4. Si la implementación es parcial, integrar únicamente los fragmentos faltantes del original, no crear un motor paralelo. Si no existe ni el módulo ni el parche, avanzar únicamente con las tareas visuales independientes autorizadas y reportar que la integración de mascota está bloqueada. No reconstruir el comportamiento a partir de la v1 ni inventar métodos o claves.
5. Compilar y probar el módulo antes de cambiar navegación o estilo. Registrar una línea base: especie/nombre, raciones, XP, etapa, racha, fechas/eventos de recompensa y respaldo, según existan. Usar una instalación de prueba y datos ficticios, nunca alterar datos reales para verificar el diseño.

## 1. Instrucciones principales para el agente

Implementa esta guía sobre el repositorio existente, no sobre una aplicación nueva. Primero inspecciona el árbol de archivos y los cambios locales; adapta los nombres de recursos y clases a la versión real del repositorio. Conserva los cambios del usuario y evita sobrescribir trabajo no relacionado.

- Mantén Java nativo, layouts XML, SQLite y el proceso de compilación existente (`build_apk.sh`). No migres a Kotlin, Flutter, React Native, Compose, Gradle ni AndroidX como parte de este rediseño.
- Mantén `com.controlgastos.argon`, la compatibilidad Android API 21+ y la firma existente. El código proporcionado usa Java 8, AAPT, DX y un `android.jar` de API 23, aunque el manifiesto declara `targetSdkVersion=33`. No uses APIs posteriores a las disponibles durante la compilación sin una adaptación explícita y compatible.
- La app debe seguir siendo **100 % offline**, sin permiso `INTERNET`, SDK de publicidad, telemetría ni recursos remotos durante la ejecución.
- Preserva toda la lógica financiera y las vías de acceso a las funciones existentes: ingresos, gastos, balance acumulado, filtros, categorías, presupuesto, fijos, alertas, revisión diaria, monedas, detección de notificaciones y respaldos JSON.
- No reinicies, borres ni recrees destructivamente la base de datos. No alteres los valores monetarios por razones de diseño. No cambies la moneda principal automáticamente.
- No cambies la lista de aplicaciones autorizadas para detección de notificaciones ni amplíes los permisos. Conserva el comportamiento de recordatorios y notificaciones existentes.
- Usa datos reales del motor financiero. Los ejemplos de esta guía son ficticios y no deben insertarse en la base de datos de producción.
- Implementa por fases, compila y comprueba cada fase. Integra o verifica primero el módulo de mascota original (sección 0); después rediseña la interfaz sin sustituir su lógica. Respeta las autorizaciones de fase que existan en el proyecto.
- No copies personajes, logos, fuentes propietarias ni recursos de Duolingo o Finch. Desarrolla una identidad original.

## 2. Referencias y dirección artística

| Referencia | Principios que se adoptan | Qué evitar |
|---|---|---|
| Duolingo | Botones con relieve, formas redondeadas, recompensas, rachas, animaciones breves | Búho, marca, tipografías propietarias, reproducción literal de pantallas |
| Finch | Compañero virtual, cuidado, crecimiento, hábitos, mensajes positivos | Copiar personajes o gráficos de la app |
| Dime / fintech minimalista | Jerarquía del balance, claridad de movimientos, espacio en blanco, estadísticas legibles | Pantallas recargadas, decoración que dificulte leer cantidades |

La app debe sentirse cercana pero no infantil. Las operaciones financieras son prioritarias; la mascota complementa la experiencia y nunca obstruye el registro de movimientos.

## 3. Tokens de diseño

### 3.1 Paleta clara

| Token | HEX | Uso |
|---|---|---|
| `primary` | `#7357E8` | Violeta de marca, acciones y selección |
| `primary_dark` | `#5540B8` | Relieve, enlaces y texto violeta |
| `primary_soft` | `#EDE9FF` | Fondos seleccionados y tarjeta de mascota |
| `income` | `#35C98B` | Verde menta para ingresos y progreso positivo |
| `income_dark` | `#18764D` | Texto de ingresos sobre superficies claras |
| `income_shadow` | `#219465` | Relieve de botones verdes |
| `income_soft` | `#E4F6EC` | Fondo de ingresos |
| `expense` | `#F57078` | Coral para gastos |
| `expense_dark` | `#B83C52` | Texto de gastos sobre superficies claras |
| `expense_shadow` | `#C94B59` | Relieve de botones coral |
| `expense_soft` | `#FDE9EB` | Fondo de gastos |
| `reward` | `#FFC857` | Raciones, XP, recompensas virtuales |
| `reward_dark` | `#80570E` | Texto dorado oscuro |
| `reward_shadow` | `#D39A25` | Relieve de botones de recompensa |
| `reward_soft` | `#FFF1DF` | Fondo de logros |
| `info` | `#56B9EF` | Información y ayuda |
| `info_dark` | `#175A84` | Texto informativo |
| `info_soft` | `#E6F5FE` | Fondo informativo |
| `warning` | `#F4A340` | Presupuesto próximo al límite |
| `warning_dark` | `#8A4B0B` | Texto de advertencias |
| `background` | `#F8F7FC` | Fondo general |
| `surface` | `#FFFFFF` | Tarjetas, diálogos, navegación |
| `text_primary` | `#24253D` | Texto principal |
| `text_secondary` | `#53556B` | Texto secundario |
| `text_muted` | `#62647A` | Etiquetas auxiliares |
| `border` | `#E6E2EF` | Bordes y separadores |
| `progress_track` | `#E9E8EF` | Pista de barras de progreso |

Usar `primary_dark` para botones de texto blanco si el contraste del violeta principal no resulta suficiente. Usar texto oscuro `#163C2E` sobre botones menta, `#501D29` sobre coral y `#61420B` sobre dorado. Los tonos brillantes no deben usarse como texto pequeño sobre blanco. Validar contraste (WCAG AA: 4.5:1 para texto normal, 3:1 para texto grande y componentes relevantes). No comunicar ningún estado únicamente por color: combinar color, texto, signo o icono.

### 3.2 Integración con los nombres actuales

Conservar los nombres `argon_*` ya referenciados, como alias o recursos equivalentes, para facilitar la migración. Ejemplo de correspondencias:

| Recurso existente | Nuevo valor o alias |
|---|---|
| `argon_primary` | `primary` |
| `argon_primary_dark` | `primary_dark` |
| `argon_primary_light` | `primary_soft` |
| `argon_accent`, `argon_info` | `info` |
| `argon_success` | `income_dark` (texto) |
| `argon_success_light` | `income_soft` |
| `argon_danger` | `expense_dark` (texto) |
| `argon_danger_light` | `expense_soft` |
| `argon_warning` | `warning_dark` |
| `argon_warning_light` | `reward_soft` |
| `argon_background`, `argon_card` | `background`, `surface` |
| `argon_text_title`, `argon_text_body`, `argon_text_muted` | `text_primary`, `text_secondary`, `text_muted` |
| `argon_border` | `border` |

Crear recursos separados para fondos de botones, texto y estados. Revisar también `argon_dark`, `argon_dark_header`, `argon_wallet_badge` y cualquier otro recurso presente. Buscar colores antiguos literales en todos los XML y en Java (por ejemplo `Color.parseColor`, `setTextColor`, `setBackgroundColor`), especialmente en `MainActivity.java`. Reemplazarlos por recursos semánticos, sin modificar colores de forma indiscriminada.

### 3.3 Tipografía

Preferencia: **Nunito**, fuente redondeada de licencia SIL OFL. Usar archivos TTF estáticos (Regular 400, Bold 700 y ExtraBold 800). Mantener números claros y alineados; usar cifras tabulares si la fuente y el dispositivo lo permiten.

| Estilo | Tamaño | Peso |
|---|---|---|
| Balance | 32–36 sp | 800 |
| Título de pantalla | 24–28 sp | 800 |
| Título de tarjeta | 16–18 sp | 700 |
| Botón | 14–16 sp | 700 |
| Cuerpo | 14–16 sp | 400 |
| Etiqueta / descripción | 12–13 sp | 400 o 700 |
| Cantidad en movimiento | 15–16 sp | 700 |

Para el toolchain actual, usar `assets/fonts/` y `Typeface.createFromAsset()` con caché; no depender de `res/font`, fuentes descargables ni atributos que requieran SDK posteriores. Aplicar también a diálogos y vistas generadas dinámicamente. Empaquetar los assets con `aapt package -A assets` cuando corresponda en el script de compilación; conservar la licencia de la fuente. Si no es viable descargarla o incluirla, usar `sans-serif`/`sans-serif-medium` como alternativa local. No usar una descarga en tiempo de ejecución.

### 3.4 Geometría, espaciado y movimiento

| Propiedad | Valor |
|---|---|
| Unidad de espaciado | 4 dp |
| Margen horizontal general | 16 dp |
| Separación de tarjetas | 12–16 dp |
| Padding de tarjeta | 16 dp (20 dp en destacadas) |
| Radio de tarjeta | 20 dp |
| Radio de botón | 16 dp |
| Relieve inferior de botón | 4 dp |
| Alto táctil mínimo | 48 dp |
| Icono habitual | 24 dp |
| Barra de progreso | 10–12 dp |
| Animación UI | 150–300 ms |

Usar `dp` para geometría y `sp` para texto. No fijar alturas que recorten textos cuando el usuario amplíe el tamaño de letra. Priorizar bordes suaves sobre sombras pesadas. Evitar exceso de mayúsculas, degradados y emojis de sistema. Mantener iconos redondeados de una única familia.

## 4. Componentes reutilizables

### Botones

- Primario: violeta con relieve violeta oscuro, texto blanco con contraste validado.
- Gasto: coral con relieve coral oscuro, icono de salida y texto oscuro.
- Ingreso: menta con relieve verde, icono de entrada y texto oscuro.
- Recompensa: dorado con relieve dorado oscuro, icono de alimento/estrella y texto oscuro.
- Secundario: superficie blanca o lavanda, borde de 1 dp, texto violeta oscuro.
- Estados: normal, presionado, enfocado, desactivado. La pulsación reduce visualmente el relieve y se restablece al soltar. No cambiar el área táctil ni duplicar eventos.

Implementar con XML `selector`, `layer-list`, `shape` y, cuando convenga, ripple compatible con API 21. Revisar los paddings y el tinte por defecto del tema. Desactivar la transformación automática a mayúsculas en botones donde corresponda.

### Tarjetas, filtros y campos

- Tarjeta general: fondo blanco, borde suave, radio 20 dp; información estructurada y legible.
- Tarjeta financiera destacada: violeta, texto de alto contraste; si hay balance negativo, usar una señal textual clara y un color contrastante (no coral tenue sobre violeta).
- Tarjeta de mascota: fondo lavanda, ilustración compacta, nombre, nivel, progreso y una acción principal.
- Filtros: chips redondeados; selección violeta o fondo semántico, sin esconder el texto.
- Campos: etiqueta persistente, borde visible, mensajes de validación junto al campo y teclado apropiado. No usar el placeholder como única etiqueta.
- Listas de movimientos: icono de categoría, concepto, categoría, fecha y monto alineado; mostrar moneda original y conversión cuando aplique.
- Estados vacíos: texto útil y acción real, sin datos de ejemplo. Los errores financieros y de respaldo deben permanecer visibles.

## 5. Arquitectura de navegación

Sustituir gradualmente la barra horizontal superior por una barra inferior estable con cinco destinos: **Inicio | Historial | Análisis | Mascota | Más**.

| Destino | Contenido |
|---|---|
| Inicio | Balance total, ingresos/gastos del mes, registro rápido, presupuesto, tarjeta de mascota, movimientos recientes |
| Historial | Selector mensual, filtros, movimientos y detalles existentes |
| Análisis | Categorías por mes o historial, distribución y estadísticas de gastos/ingresos |
| Mascota | Adopción, etapa, experiencia, raciones y hábitos disponibles en FinancialPet; logros y accesorios solo si ya existen, o como mejoras futuras autorizadas |
| Más | Acceso a fijos y alertas, ajustes de Wallet/detección, monedas, revisión diaria, respaldo/restauración |

El código actual usa `MainActivity.switchTab(int)` y seis contenedores (`viewTabDashboard`, `viewTabHistory`, `viewTabCategories`, `viewTabRecurring`, `viewTabBackup`, `viewTabSettings`). Conservar los índices antiguos o migrarlos de forma explícita junto con todos los listeners, accesos desde notificaciones y llamadas internas. Añadir contenedores para Mascota y Más solo si no existen. Reutilizar la vista o diálogo de FinancialPet como destino Mascota, sin reinicializar el estado; conservar también el acceso original si es necesario. Las subpantallas de Más deben mantener seleccionado dicho destino y permitir volver. Evitar referencias nulas a IDs eliminados; revisar `bindViews` o el método equivalente de inicialización en el repositorio.

Usar `LinearLayout`/`FrameLayout`/`ScrollView` nativos. Mantener la barra inferior fuera del contenedor que hace scroll. Las acciones de guardar, volver, editar y eliminar deben seguir funcionando. No ocultar la navegación con el teclado o elementos del sistema de forma que impida registrar datos.

## 6. Pantallas propuestas

### 6.1 Inicio

Orden de arriba hacia abajo:

```text
┌──────────────────────────────────┐
│ argon.          Racha 7   3 rac.│
│                                  │
│ BALANCE DISPONIBLE               │
│ Q 4,850.00                       │
│ Ingresos mes       Gastos mes    │
│ + Q 8,000.00       − Q 3,150.00  │
│                                  │
│ [ − Gasto ]       [ + Ingreso ]  │
│                                  │
│ Presupuesto mensual        63 %  │
│ [████████████░░░░░░░░░░]         │
│ Q 3,150.00 de Q 5,000.00         │
│                                  │
│ Tu compañero              (Milo)│
│ Etapa juvenil · XP             │
│ [██████████████░░░░░░] XP real │
│ [ Alimentar ]                         │
│                                  │
│ Últimos movimientos    Ver todos │
│ Supermercado         − Q 125.00  │
│ Salario            + Q 4,000.00  │
├──────────────────────────────────┤
│ Inicio Historial Análisis Mascota Más│
└──────────────────────────────────┘
```

Maqueta ilustrativa, no datos reales. Las etapas, raciones, racha y progreso se leen del módulo original; no deducir umbrales ni costes del dibujo. El balance disponible es acumulado, mientras que ingresos/gastos son del mes: no asumir que su diferencia siempre coincide con el balance total. Usar `DatabaseHelper` y los formatos de moneda vigentes. No fijar `Q` ni `GTQ` en la UI; respetar la configuración del usuario y sus divisas.

Mover la tarjeta extensa de configuración de Wallet a Más/Ajustes. Mantener un indicador compacto y acceso directo desde Inicio si la detección está inactiva. No eliminar ninguna función de simulación existente.

**Presupuesto:** conservar las alertas originales al 90 % y 100 %. Mostrar progreso menta por debajo del 90 %, ámbar entre 90 % y menos de 100 %, y coral al alcanzar/superar el 100 %. La barra se limita visualmente a 100 %, pero la etiqueta debe mostrar el porcentaje real (ej. 125 %) y el monto excedido. Si no existe límite, ofrecer configurarlo sin dividir por cero.

### 6.2 Historial y Análisis

Historial: selector de mes visible, resumen de ingresos/gastos/neto y chips de filtro existentes. Usar signos `+` y `−`, iconos consistentes y montos completos con moneda. Mantener el detalle de origen automático y la eliminación con confirmación cuando corresponda.

Análisis: conservar agregación por categoría, alternancia gasto/ingreso y periodos. Ordenar barras por importe, mostrar porcentaje y monto. Si se agrega una gráfica, dibujar una distribución simple con `Canvas` local y acompañarla con lista textual accesible; no hacer que la gráfica sea la única forma de entender los datos. Manejar totales cero y categorías sin movimientos.

### 6.3 Registro de movimiento

Diálogo o pantalla con título claro, selector de gasto/ingreso, moneda, monto destacado, concepto, categoría, recurrencia y botón Guardar. Preservar todas las opciones actuales y la conversión. Al guardar, mostrar confirmación breve y no duplicar la transacción. Un gasto necesario no debe generar mensajes culpabilizantes.

### 6.4 Más

Agrupar en secciones: organización financiera (fijos y recordatorios), automatización (detección y revisión diaria), preferencias (monedas, presupuesto, animaciones), datos y privacidad (respaldo y restauración). Las funciones existentes de configuración no deben quedar enterradas ni inaccesibles.

## 7. Mascota financiera: adaptación gráfica del módulo existente

La fuente de verdad funcional es `FinancialPet.java` y su integración original, entregada en `mascota_financiera.patch`. El resumen del trabajo anterior identifica una implementación nativa Canvas con cuatro etapas de crecimiento, integración en `MainActivity.java` y `BackupManager.java`, documentación en `README.md`, sin migración SQLite ni dependencias nuevas. Verificar estos detalles contra el código antes de editar. No introducir `PetView.java` o `PetManager.java` como sustitutos ni trasladar la persistencia a una nueva tabla por motivos estéticos.

### 7.1 Identidad y lenguaje de ilustración

| Mascota | Identidad visual propuesta | Colores y formas |
|---|---|---|
| Milo (perro) | Constancia | Cuerpo `#E9BA80`, orejas `#A66A40`, hocico `#F7DFC0`, collar violeta, medalla dorada |
| Luna (gato) | Planificación | Cuerpo `#AFA3DA`, cola `#8D83B8`, pecho `#E9E2FA`, orejas `#F2ADC9`, lazo coral |
| Nube (conejo) | Ahorro | Cuerpo `#FBF5E9`, sombras `#E6DCD0`, orejas `#F1B1BA`, pañuelo menta |

Conservar Milo, Luna y Nube como nombres predeterminados de la implementación anterior; no renombrar mascotas ya adoptadas ni cambiar identificadores internos. «Coco» de la v1 queda descartado. Las personalidades son referencias visuales y no atribuyen ventajas o reglas diferentes a cada especie.

Lenguaje de ilustración: cartoon 2D, cabezas grandes, cuerpos simples, ojos expresivos oscuros (`#302A38`), siluetas reconocibles, geometría redondeada, colores planos y sin texturas complejas. Adaptar las ilustraciones Canvas del módulo original con sus mecanismos existentes de dibujo y animación; conservar la geometría y las transiciones que ya funcionan. No copiar personajes de otras marcas. Usar contrastes suficientes para que Nube sea visible sobre superficies claras.

Las cuatro etapas existentes deben seguir diferenciándose visualmente. Los nombres exactos, rangos, fórmulas de nivel, tamaño y condiciones de evolución se leen del módulo, no se fijan en este documento. La UI puede representar cada etapa con cambios de proporción o detalles sin modificar el estado guardado ni la lógica de evolución.

Animaciones: conservar las del módulo original; si están disponibles, usar respiración leve, parpadeo, alimentación y celebración. Dormir, accesorios u otras expresiones nuevas son opcionales y no deben bloquear la entrega. Respetar movimiento reducido y detener animación cuando la vista no es visible o la actividad pasa a segundo plano. No iniciar una alimentación real desde un efecto decorativo o una actualización de pantalla.

### 7.2 Reglas originales de recompensa (referencia de compatibilidad)

Según la entrega anterior, las reglas son las siguientes; comprobar exactamente disparadores, límites y constantes en `FinancialPet.java`/parche:

| Acción | Recompensa informada | Condición |
|---|---|---|
| Completar la revisión diaria | +1 ración | Una vez por fecha; incluye días sin movimientos |
| Completar 7 días | +3 raciones | Según la racha y periodicidad definidas en el módulo |
| Cerrar mes dentro del presupuesto | +5 raciones | Según la elegibilidad y cierre del módulo original |
| Alimentar mascota | +10 XP | Consume alimento conforme a la implementación original; comprobar coste y límites en código |

No introducir los 10/20/15/50 puntos, las compras con puntos, el premio por configurar presupuesto, los +5 XP al alimentar ni el umbral fijo de 100 XP por nivel de la v1. Tampoco establecer una alimentación diaria máxima, una nueva fórmula de rachas o un premio por revisar la semana sin comprobar que exista en el módulo. No otorgar XP por renderizar la vista, abrir una pestaña, registrar transacciones ficticias o incrementar el número de gastos. Mostrar únicamente el estado que devuelve FinancialPet.

Separar dinero real, raciones y experiencia: raciones con icono de cuenco/hueso y etiqueta «raciones»; XP con estrella y etiqueta «XP»; dinero con el símbolo/divisa configurados. No convertir raciones en moneda, no restar dinero ni crear movimientos al alimentar. No castigar gastos necesarios o días omitidos quitando progreso, enfermando a la mascota o haciéndola morir. Los mensajes deben invitar a retomar el hábito.

### 7.3 Composición de pantallas y estados

**Inicio:** tarjeta compacta tras el presupuesto, fondo lavanda `#EDE9FF`, nombre, etapa y progreso real, ilustración Canvas y acceso a Mascota. Mostrar raciones disponibles y, si existe, acción Alimentar. Si hay poco espacio, priorizar el balance y el registro rápido sobre la ilustración. No duplicar el estado entre Inicio y la pantalla Mascota.

**Mascota:** reutilizar el flujo de adopción original de las tres especies. Una vez adoptada, mostrar la mascota actual, nombre, etapa, XP, raciones y racha si están disponibles. La acción Alimentar llama una sola vez al método ya existente; se deshabilita según su estado real y vuelve a pintar las vistas después de una operación confirmada. El botón puede tener fondo dorado y relieve de 4 dp. Etiquetar el coste solo si coincide con el código. El progreso debe usar los límites reales de la etapa o nivel, y si no están expuestos, mostrar XP acumulada sin inventar porcentajes.

**Hábitos y logros:** presentar como guía visual únicamente las condiciones originales de revisión diaria, racha de siete días y cierre mensual; la interfaz debe distinguir requisitos pendientes y premios ya obtenidos según el módulo. No agregar un motor de misiones ni otorgar nuevas recompensas. Accesorios, colecciones y más misiones quedan fuera de alcance salvo autorización expresa.

**Estados:** sin mascota (adopción original), mascota activa, sin raciones (explicar cómo conseguirlas), alimentación confirmada, premio de hábito confirmado y evolución si corresponde. Usar mensajes positivos y evitar atribuir estados inexistentes. Los mensajes de celebración son visuales, no nuevos eventos de recompensa.

### 7.4 Integración y persistencia

- Reutilizar las clases, callbacks, claves, constantes, almacenamiento y formato de respaldo del parche original. No asumir nombres de métodos ni mecanismos de almacenamiento a partir de esta guía. Si el módulo no ofrece una consulta de estado necesaria para la UI, añadir un accesor de solo lectura mínimo sin duplicar ni mutar el estado.
- En `MainActivity.java`, mantener los hooks originales de revisión diaria, racha y cierre mensual. Conectar cualquier botón nuevo al mismo flujo que el existente; no otorgar la recompensa tanto en el diálogo como en el botón ni dispararla desde `onResume`, un refresco o una navegación si no forma parte del flujo original.
- No crear nuevos perfiles, tablas SQLite ni migraciones de esquema por el rediseño. Conservar la base financiera y el almacenamiento de mascotas existente. Preservar los identificadores de especie, el nombre personalizado, las raciones, XP, etapa, racha y el historial de recompensas al actualizar.
- En `BackupManager.java`, conservar la integración de mascota ya implementada. Verificar que un respaldo antiguo sin mascota no falle y que un respaldo nuevo restaure el estado de acuerdo con el contrato original. Probar reemplazo y combinación sin asumir que son equivalentes. No sumar raciones/XP de dos respaldos ni conceder premios por restaurar movimientos históricos como parte del rediseño; si el módulo original no define una fusión segura, documentar esa limitación y evitar introducir una política nueva sin autorización.
- Probar una sola concesión por evento, incluida la reapertura de pantallas y restauración, conforme al contrato original. Si se detecta un defecto previo (duplicación de premios, pérdida de estado, etc.), reportarlo por separado y aplicar solo correcciones autorizadas, no reescribir la gamificación silenciosamente.
- Si falta el parche o la implementación, no crear datos ficticios, botones sin acción, persistencia alternativa ni una segunda implementación. Mantener las funciones financieras accesibles y dejar el destino Mascota fuera de la navegación publicada o con un aviso explícito de no disponibilidad; reportar el bloqueo.

## 8. Recursos abiertos y política de integración

Usar los siguientes recursos como referencias o herramientas de desarrollo. No se requiere una API para renderizar una interfaz nativa. No hay una API pública oficial de Duolingo identificada que entregue su sistema visual completo como componentes reutilizables.

| Recurso | Enlace | Uso / licencia |
|---|---|---|
| Duolingo Design | https://blog.duolingo.com/hub/design/ | Referencia visual; no asumir permiso para reutilizar activos de marca |
| Duolingo Shape Language | https://blog.duolingo.com/shape-language-duolingos-art-style/ | Inspiración de geometría e ilustración original |
| Duolingo UX Reference (no oficial) | https://github.com/virgiliojr94/duolingo-ux-reference | Referencia para agentes; verificar licencia y disponibilidad; no concede derechos sobre activos de Duolingo |
| Nunito | https://fonts.google.com/specimen/Nunito | SIL OFL; archivos estáticos y licencia local |
| Material Symbols | https://fonts.google.com/icons | Apache 2.0; familia Rounded preferida |
| Lucide | https://lucide.dev/ | Alternativa de iconos de línea; licencia ISC y avisos aplicables |
| Iconify API | https://iconify.design/docs/api/queries.html | Descarga de SVG durante desarrollo; licencia según colección |
| The Color API | https://www.thecolorapi.com/docs | Exploración de paletas durante desarrollo |
| Colormind | https://colormind.io/api-access/ | Exploración de paletas; verificar términos antes de automatizar |
| Android VectorDrawable | https://developer.android.com/develop/ui/views/graphics/vector-drawable-resources | Recursos vectoriales nativos |

Elegir **Material Symbols Rounded** como familia principal; Lucide solo como alternativa integral si los vectores son más fáciles de incorporar. No mezclarlas arbitrariamente. Descargar SVG durante desarrollo y convertir a `VectorDrawable` XML compatible (SVG y VectorDrawable no son formatos intercambiables); revisar trazos, `viewBox`, transforms y atributos no soportados. Rasterizar localmente solo si la conversión no es viable. Añadir licencias/atribuciones en `THIRD_PARTY_NOTICES.md` y/o archivos de licencia distribuidos con la app, según exija cada recurso. Si un enlace no funciona, usar alternativas locales y comunicarlo.

Ejemplos de consulta para el agente (no incorporar estas URLs a la app):

```text
https://api.iconify.design/material-symbols/home-rounded.svg
https://www.thecolorapi.com/scheme?hex=7357E8&mode=analogic&count=5
```

Mapeo de iconos: inicio/casa, historial/recibo, análisis/gráfica, mascota/huella, más/menú, gasto/flecha saliente, ingreso/flecha entrante, compras/cesta, transporte/auto, alimentación/cubiertos, ocio/mando, alertas/campana, racha/llama, recompensas/estrella, alimento/hueso o cuenco. Las recompensas deben etiquetarse como raciones o XP para no confundirlas con moneda real; usar cuenco/hueso y estrella en lugar de monedas para el progreso virtual.

## 9. Archivos y plan de ejecución

Ruta base Java: `src/com/controlgastos/argon/`.

| Archivo o carpeta | Cambio esperado |
|---|---|
| `res/values/colors.xml` | Tokens, alias y colores semánticos |
| `res/values/styles.xml` | Tema y estilos reutilizables compatibles |
| `res/values/dimens.xml` (nuevo, si no existe) | Radios, espacios y tamaños comunes |
| `res/values/strings.xml` | Etiquetas, navegación, accesibilidad y mensajes en español |
| `res/drawable/` | Tarjetas, selectores, relieve, progreso, iconos originales/locales |
| `res/layout/activity_main.xml` | Cabecera compacta, Inicio, navegación inferior y acceso a Más |
| `res/layout/dialog_*.xml` y `item_*.xml` | Rediseño coherente de diálogos y filas existentes |
| `assets/fonts/` | Nunito local si se incorpora |
| `MainActivity.java` | Navegación, colores dinámicos, tipografía, accesibilidad, integración de vistas |
| `FinancialPet.java` (existente o procedente del parche) | Adaptación de colores, dibujo y presentación; conservar lógica y persistencia |
| `BackupManager.java` | Conservar y verificar integración original de respaldo de mascota |
| `DatabaseHelper.java` | Sin cambios de esquema por motivos visuales; preservar datos y API financiera |
| `build_apk.sh` | Empaquetado de assets si hace falta; mantener herramientas y firma actuales |
| `THIRD_PARTY_NOTICES.md` | Licencias y atribuciones pertinentes |
| `README.md` | Documentar cambios, compilación y limitaciones reales |

**Fase 0 — Auditoría e integración original:** ejecutar sección 0. Identificar IDs, eventos, almacenamiento y respaldo de mascota, referencias a colores y cambios locales. Verificar toolchain, recursos disponibles y compilación base; aplicar el parche solo si falta y es seguro. Registrar fallos preexistentes. No exponer contraseñas, claves ni secretos de firma en logs o documentación.

**Fase 1 — Identidad visual:** paleta, tipografía, dimensiones, iconos, botones y tarjetas. Revisar todos los layouts y colores de Java. Compilar y verificar contraste.

**Fase 2 — Navegación y pantallas:** reorganizar Inicio, barra inferior, Más, Historial y Análisis. Mantener IDs existentes cuando sea posible y actualizar todos los listeners al cambiar un ID. Compilar y probar accesos internos y notificaciones.

**Fase 3 — Adaptación visual de mascotas:** reutilizar FinancialPet y sus flujos de adopción, alimentación, recompensas y respaldo. Aplicar la paleta y la composición de la sección 7, mantener estados sincronizados, probar animaciones y comparar el comportamiento con la línea base. No crear motor ni migración nuevos. Si el módulo falta, reportar esta fase como bloqueada.

**Fase 4 — Validación y entrega:** ejecutar `./build_apk.sh` en el entorno del usuario si las herramientas y la firma están disponibles. Probar actualización desde una instalación previa con datos ficticios, además de instalación limpia. Si falta SDK, dispositivo, fuente o firma, informar el bloqueo; no declarar que se compiló ni se probó sin evidencia. No generar una firma nueva como reemplazo automático. Si se prepara una versión distribuible, actualizar versionCode/versionName conforme a la política existente sin reducir compatibilidad.

## 10. Criterios de aceptación / pruebas

- [ ] Inicio muestra balance acumulado y resumen mensual reales, con moneda correcta, incluyendo números negativos y montos largos.
- [ ] Registrar, editar si ya existe la opción, eliminar, filtrar y consultar movimientos conserva los resultados y comportamientos previos.
- [ ] Categorías, selector mensual, conversión de monedas, fijos, alertas y revisión diaria permanecen accesibles y funcionales.
- [ ] Presupuesto cubre sin límite, 89 %, 90 %, 100 % y valores superiores; texto real y barra acotada.
- [ ] Wallet y otras fuentes de detección conservan permisos, filtrado, simulación y registro sin duplicados introducidos por la UI.
- [ ] Se puede llegar a todas las funciones antiguas desde la nueva barra o Más; volver y navegación desde notificaciones funcionan.
- [ ] Diálogos, chips, listas y estados vacíos tienen estilo coherente; no quedan colores antiguos sin justificación.
- [ ] No hay texto recortado en pantallas pequeñas (probar aproximadamente 320/360/411 dp de ancho), orientación horizontal ni con fuente del sistema ampliada; botones con área táctil suficiente.
- [ ] Iconos decorativos no saturan TalkBack; iconos interactivos tienen `contentDescription` apropiado; orden de foco lógico y contraste validado.
- [ ] Mascota: adopción de Milo/Luna/Nube en instalaciones de prueba separadas; alimentar según coste original, raciones insuficientes, +10 XP según código, cambio de etapa, revisión sin gastos (+1 ración), siete días (+3), cierre mensual elegible (+5), duplicación de evento, reinicio y animaciones en segundo plano. Comparar los importes con las constantes originales; documentar discrepancias sin sobreescribirlas.
- [ ] La mascota conserva su progreso al cerrar/reabrir y no pierde XP por gastos o inactividad.
- [ ] Actualizar el APK preserva los registros financieros y el progreso previo sin migración nueva por diseño. Probar respaldo antiguo y nuevo, reemplazo y combinación según el módulo; comprobar que combinar dos veces no introduce premios duplicados y reportar limitaciones originales.
- [ ] Funciona en modo avión y sin permiso `INTERNET`. No se agregaron servicios de rastreo ni recursos remotos.
- [ ] APK compilado con las herramientas previstas; si hay dispositivo/emulador disponible, prueba de arranque y navegación en Android compatible. Registrar qué se probó de verdad y qué queda pendiente.

## 11. Entrega esperada del agente de Antigravity

Al finalizar, entregar cambios directamente en el repositorio existente, una lista breve de archivos modificados, resumen por fases, recursos de terceros y sus licencias, resultados de compilación/pruebas, limitaciones y ubicación del APK **si efectivamente se generó**. No limitarse a describir el diseño ni sustituir la aplicación funcional por una maqueta.

Mantener este `DESIGN.md` v2 como fuente de referencia visual para futuras funcionalidades. Los tokens de diseño, la distribución y el nombre provisional Argon Pets son propuestas ajustables; los nombres originales de mascotas y las reglas funcionales no se cambian por esta guía. El modo oscuro, accesorios y funcionalidades nuevas son mejoras posteriores, no bloqueos para el rediseño inicial. La guía no acredita que se haya aplicado el parche, modificado el código ni compilado la app.

### Prompt breve para iniciar en Antigravity

> Lee DESIGN.md v2 completo y revisa mascota_financiera.patch o la implementación existente de FinancialPet.java. Sigue la prioridad y el procedimiento de la sección 0: no dupliques el módulo de mascotas, conserva sus raciones, XP, cuatro etapas, nombres y persistencia. Implementa la identidad visual y navegación de la guía por fases autorizadas, manteniendo Java/XML, funcionamiento offline, datos y firma. Compila y prueba las fases ejecutadas con build_apk.sh si el entorno lo permite. Informa conflictos, pruebas reales, recursos y funcionalidades pendientes. Si falta el parche y FinancialPet no existe, no inventes la implementación; continúa solo con tareas visuales independientes autorizadas.

---

## 12. Actualización Fase 7 — Identidad Argon Consolidada, Icono Argon Atomic y Accesibilidad (`v2.2.0`)

### 12.1 Paleta Consolidada y Auditoría WCAG 2.1 (`ContrastUtils.java`)
Todos los pares de color en `res/values/colors.xml` y `res/values-night/colors.xml` fueron validados programáticamente en `tests/Phase7TestSuite.java`:

| Rol | Claro | Oscuro | Contraste verificado |
|---|---|---|---|
| Primario | `#7357E8` | `#A995FF` | Blanco/`#7357E8` = `4.93:1` (AA); `#A995FF`/`#1C2030` = `6.49:1` (AA) |
| Primario profundo | `#5540B8` | `#A995FF` | Blanco/`#5540B8` = `7.47:1` (AAA); `#5540B8`/`#EDE9FE` = `6.29:1` (AA) |
| Fondo | `#F7F7FC` | `#10121C` | — |
| Superficie | `#FFFFFF` | `#1C2030` | — |
| Superficie secundaria | `#EDE9FE` | `#282D40` | — |
| Texto principal | `#20243A` | `#F1F2FA` | `15.27:1` (claro) / `14.49:1` (oscuro) |
| Texto secundario | `#62697D` | `#AAB0C4` | `5.47:1` en `#FFFFFF`, `4.61:1` en `#EDE9FE` / `7.48:1` oscuro |
| Ingreso | `#16835D` | `#51D9A2` | `4.73:1` (claro sobre blanco y texto blanco) / `9.08:1` (oscuro) |
| Gasto | `#C53D52` | `#FF8294` | `5.04:1` (claro sobre blanco y texto blanco) / `6.83:1` (oscuro) |
| Recompensa | `#F4B740` | `#F4B740` | Texto oscuro `#20243A` sobre ámbar = `8.51:1` (AAA; nunca texto blanco) |
| Información | `#3975D5` (gráficos) / `#2B5DB0` (texto) | `#91B8FF` | `#3975D5` = `4.49:1` (gráficos ≥ 3.0); `#2B5DB0` = `6.49:1` (texto AA); `#91B8FF` = `8.09:1` |

### 12.2 Icono de Launcher — Argon Atomic
- **Capas vectoriales API 21+ (`108×108 dp`, zona segura `66×66 dp`):** `res/drawable/ic_launcher_argon_background.xml`, `ic_launcher_argon_foreground.xml`, `ic_launcher_argon_monochrome.xml` e `ic_launcher_argon.xml`.
- **Densidades PNG (4× supersampling, sin esquinas blancas):** `res/mipmap-mdpi/ic_launcher_argon.png` (48), `hdpi` (72), `xhdpi` (96), `xxhdpi` (144), `xxxhdpi` (192) y `assets/store/ic_launcher_argon_512.png` (512×512).
- **Adaptativo v26/v33:** Plantillas listas en `assets/adaptive_icon_v26/` y `assets/adaptive_icon_v33/` para mover a `res/mipmap-anydpi-v26/` y `v33/` cuando el entorno actualice `compileSdk` desde `android-23` a `>= 26/33`.

### 12.3 Mapa de Navegación de 5 Destinos (Fase 7)
1. **Inicio:** Patrimonio neto, liquidez vs deuda de tarjetas, ingresos/gastos/ahorro del mes, presupuesto diario disponible, acciones rápidas (Gasto/Ingreso/Transferencia), mascota compacta, próximos pagos, bandeja de revisión y últimos movimientos (con edición y borrado).
2. **Movim.:** Búsqueda con debounce, filtros por tipo/cuenta/moneda/orden, agrupación por fecha con totales diarios, paginación incremental (`Cargar más`), edición de movimientos/transferencias y borrado con Deshacer.
3. **Análisis:** Gráfica nativa accesible `AnalyticsChartView`, comparativa mensual normalizada, estadísticas diarias (días 0, σ/s, MA7/MA30), detección Tukey IQR + sugerencias locales y desglose por categorías.
4. **Plan:** Proyecciones 30/60/90d + escenarios temporales, metas de ahorro sin doble conteo, calendario financiero, presupuestos por categoría, fijos recurrentes y recordatorios.
5. **Perfil:** Hub unificado con acceso directo a **Mascota Financiera**, **Cuentas y Tarjetas** y **Respaldo/Restauración/CSV**, además de Tema Oscuro, Formato numérico de formularios (Punto/Coma), alertas/privacidad, detector Wallet/Transporte/Compras, monedas y reglas de comercios.

### 12.4 Hoja de Ruta Futura (No Implementada en v2.2.0)
- **Fase 8 (`v2.3.0`):** Idempotencia avanzada de eventos de mascota, animaciones locales adicionales y opción de ocultar/desactivar mascota.
- **Fase 9 (`v2.4.0`):** Exportación/importación en proveedores nube vía SAF (`.argonbackup` cifrado, aún sin `INTERNET`) y opción futura Google Drive/OAuth con consentimiento explícito.
- **Fase 10 (`v3.0.0`):** Predicciones explicables locales, detección de suscripciones/recurrencias, gastos hormiga, widgets, importación CSV con vista previa y bloqueo biométrico opcional.
