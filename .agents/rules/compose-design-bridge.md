# Puente de Diseño hacia Jetpack Compose y Material 3

Directivas obligatorias al aplicar las skills de diseño, color, layout y motion (`ui-ux-pro-max`, `better-motion`, `better-colors`, `better-layout`) en la app Android:

1. **Traducción estricta a Jetpack Compose y Material 3:** Cualquier recomendación expresada en CSS, HTML, Tailwind o tokens web debe traducirse exclusivamente a APIs idiomáticas de Jetpack Compose y Material 3 (`MaterialTheme.colorScheme`, `MaterialTheme.typography`, `Modifier`, `Surface`, etc.). Nunca generar código CSS, HTML ni Tailwind.
2. **Jerarquía tonal sobre bordes:** Priorizar la jerarquía de superficies tonales (`surface`, `surfaceContainerLow`, `surfaceContainer`, `surfaceContainerHigh`, `surfaceContainerHighest`) frente a tarjetas con bordes `1.dp`.
3. **Motion idiomático y fase de dibujo:**
   - Usar físicas basadas en `spring()` (consumiendo constantes desde `MotionTokens` / `DesignTokens`, sin valores mágicos inline).
   - Usar `AnimatedContent` y `animateContentSize` para transiciones de estado y cambios de tamaño.
   - Aplicar transformaciones (`scaleX`, `scaleY`, `alpha`, `translation*`, `rotationZ`) dentro de `Modifier.graphicsLayer { ... }` para animar en fase de dibujo sin disparar recomposición.
4. **Feedback táctil y tipografía tabular:**
   - Usar `LocalHapticFeedback.current` ante interacciones explícitas del usuario que requieran confirmación háptica.
   - Aplicar `fontFeatureSettings = "tnum"` en todo contador numérico, minutos restantes, horas `HH:mm` y badges numéricos para evitar saltos horizontales.
5. **Estabilidad en listas dinámicas:** Declarar siempre claves estables (`key`) y `contentType` en `LazyColumn` / `LazyRow` (por ejemplo `stopId`, `lineId` o claves compuestas) para evitar solapamientos visuales o pérdida de estado durante actualizaciones en tiempo real.
