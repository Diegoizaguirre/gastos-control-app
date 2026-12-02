# Avisos de Terceros y Recursos Visuales — Control de Gastos Argon

Este proyecto se mantiene **100 % offline**, sin bibliotecas externas en tiempo de ejecución, sin descargas de fuentes ni activos propietarios de terceros.

## Tipografía
- Se utiliza la familia local del sistema Android (`sans-serif` / `sans-serif-medium`, conforme a la alternativa local autorizada en `DESIGN_v2.md` §3.3), evitando descargas en tiempo de ejecución y dependencias externas.
- Si en el futuro se empaqueta la fuente **Nunito** (SIL Open Font License 1.1) en `assets/fonts/`, deberá incluirse el archivo `OFL.txt` correspondiente y actualizar `build_apk.sh` con `-A assets`.

## Ilustraciones y Gráficos
- Las ilustraciones de mascotas (**Milo**, **Luna**, **Nube**) en `FinancialPet.java` y los gráficos en `AnalyticsChartView.java` son código vectorial 100 % original renderizado localmente con `android.graphics.Canvas`.
- Los componentes de botones con relieve táctil y tarjetas redondeadas (`res/drawable/bg_*.xml`) están definidos en XML nativo de Android sin activos de marcas externas.
