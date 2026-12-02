# Auditoría visual y UX externa — `v1.3` (2026-12)

Rama base: `0e2d1c5` (`docs/s9-auditoria-visual-externa`, baseline limpio del Sprint 9) ·
Documento: `docs/auditoria/2026-12-auditoria-visual-ux.md` (nuevo) · Índice: `docs/README.md`.

Fuente: informe de auditoría visual/UX externa adjunto a la sesión de dirección
(`visual_ux_audit_report.md`, se usa solo como dato). Interpretación contra el
código fuente de la baseline `0e2d1c5`, **no** contra la etiqueta de versión de la
grabación de pantalla.

## Método y salvedades

- **Clasificación por fuente, no por grabación.** Cada hallazgo se contrasta con el
  código de `apps/android/**` en `0e2d1c5`. Cuando la fuente ya resuelve el punto, se
  marca `covered` aunque la grabación lo mostrara; cuando la fuente aún lo reproduce, se
  marca `release` o `defer` según riesgo.
- **No se asume el commit exacto de la grabación** ni evidencia de feed en vivo: no se
  declara ningún comportamiento «verificado en producción» a partir del vídeo.
- **Estados:** `release` = bloqueante para publicar `v1.3`; `covered` = ya resuelto en
  baseline (solo verificación de no regresión en QA final); `defer` = fuera de `v1.3`,
  con disparador explícito para retomarlo.
- **Impacto condicional.** La clasificación `release`/`defer` puede cambiar si las
  interacciones críticas fallan en la QA final (ver §4).
- **Alcance del documento.** Solo documenta y prioriza; no modifica código. Android no se
  ve afectado por este cambio (solo docs).

## Resumen de clasificación

| ID | Sev | Hallazgo / propuesta | Estado |
|---|---|---|---|
| AV-01 | P0 | Destino nombrado «zombi» por catálogo (sentido opuesto) | release |
| AV-01b | P0 | CTA de navegación a parada opuesta («Abre Ubarburu 44») | defer |
| AV-02 | P0 | Campana activa en filas que no casan por destino | release |
| AV-03 | P0 | Chips de destino duplicados catálogo vs. headsign en vivo | release |
| AV-04 | P0 | Aviso de deriva horaria `361 min` (zona horaria + minutos crudos) | release |
| AV-05 | P0 | Nombre de app en diálogo OS vs. guía de batería | release |
| AV-06 | P1 | Retardo del indicador activo del segmented control | release |
| AV-07 | P1 | Salto de alto de la hoja de aviso al cambiar de modo | release |
| AV-08 | P1 | Recorte del borde superior del título de tarjeta al tocar | release |
| AV-09 | P1 | Apagón negro al cambiar idioma y flash de inset al volver | release |
| AV-10 | P1 | Cortes a mitad de palabra y placeholder de búsqueda truncado | release |
| AV-11 | P2 | Mezcla `JetBrains Mono` / `Plus Jakarta Sans` | defer |
| AV-12 | P2 | Timeline: línea sobre el origen y falta marcador de terminal | covered |
| AV-13 | P2 | Píldora nocturna ensancha y desalinea el título | defer |
| AV-14 | P2 | Recorte de cabecera en modo claro y punto de aviso de bajo contraste | defer |
| AV-15 | P2 | Puntuación y diacríticos inconsistentes en catálogo | defer |
| AV-16 | P2 | Falta capa `<monochrome>` y sync de splash | covered / defer |
| S-01 | Alta | Filtrar y deduplicar destinos de aviso por parada | release |
| S-02 | Alta | Estabilizar hoja de aviso y controles finos de minutos | release / defer |
| S-03 | Alta | De-duplicar cabeceras de detalle de línea y separar ⇄ | covered |
| S-04 | Alta | Mejorar tarjetas de aviso activo en Inicio y Mis avisos | owned (G-resto) / defer |
| S-05 | Media | Tipografía tabular (`tnum`) en vez de mezclar fuentes | defer |
| S-06 | Media | Color no alarmante para el badge de avisos | defer |
| S-07 | Media | Unificar ancho de slot de badges día/noche | defer |
| S-08 | Media | Contexto bajo pantallas de parada con una sola llegada | defer |
| S-09 | Polish | Separación por scroll fijado en TopAppBars | defer |
| S-10 | Polish | Reagrupar tarjetas de Ajustes y targets táctiles | defer |
| S-11 | Polish | Normalizar strings de catálogo en build | defer |
| S-12 | Polish | Suavizar recreación y pulido de launcher | defer |

## 1. Bloque 1 — Defectos y estados visuales

### AV-01 · P0 · Destino nombrado «zombi» por catálogo (sentido opuesto) — `release`
- **Evidencia (informe):** Ubarburu 54 solo sirve L26 hacia `Boulevard`; el sentido
  opuesto se sirve en Ubarburu 44. La hoja de aviso de Ubarburu 54 aún ofrece
  `Amara - Riberas - Polígono 27` (destino nombrado del catálogo/itinerario); al
  elegirlo cae la ETA y el aviso queda permanentemente en «Waiting for a bus» porque
  ese destino nunca visita Ubarburu 54.
- **Estado y motivo:** `release` para la **guardia de creación del aviso**; `defer`
  únicamente para el **CTA de navegación a parada opuesta** («¿Buscas Polígono 27?
  Abre Ubarburu 44»). El defecto que sí bloquea `v1.3` es que el usuario pueda
  seleccionar un destino nombrado que no sirve la parada y crear un aviso zombi. Eso
  debe impedirse ahora; el CTA alternativo de navegación es un añadido posterior.
- **Guardrails adoptados (creación de aviso en Ubarburu 54 / cualquier parada):**
  - Las opciones de destino nuevas solo se aceptan si son **headsigns reales observados
    en vivo (stop + línea pública)**, nunca nombres de itinerario/catálogo ni alias.
  - **Sin fallback al catálogo para opciones con nombre sin datos en vivo:** sin
    datos en vivo no se crean opciones de destino con nombre (no se rellena desde el
    catálogo empaquetado). La opción **«Any» (cualquier destino) sí está disponible
    incluso sin datos en vivo**.
  - **Regla almacenada preservada en Edit:** la elección guardada se conserva hasta
    edición/borrado explícito del usuario; en **Edit** se muestra la elección almacenada
    (semántica legacy «Any» preservada para reglas preexistentes sin destino fijo).
  - Cuando una elección apunta a un destino distinto, al abrir la campana se ofrece
    **Crear con confirmación de reemplazo** (no se sobrescribe en silencio).
  - **Sin cambios al matcher, al motor ni a la base de datos:** solo restricción de la
    interfaz de selección y confirmación de reemplazo.
- **Criterio de aceptación (release):** en la hoja de aviso de una parada, no se puede
  crear ni guardar un aviso cuyo destino nombrado no sirva esa parada para esa línea;
  las opciones de destino se limitan a headsigns observados en vivo
  (stop + código público). El aviso zombi no se crea.
- **Disparador (defer — solo el CTA de navegación, futuro):** cuando exista
  emparejamiento fiable de paradas opuestas por fuente (coordenadas/catálogo), se
  **añadirá** un CTA «Abrir Ubarburu 44» que lleve a la parada correcta. Es un añadido
  posterior y **no** condiciona la guardia de release: el aviso zombi ya queda bloqueado
  por AV-01, no se «permite hasta que llegue el CTA».

### AV-02 · P0 · Campana/Edit activa por `(parada, línea)` sin destino — `release`
- **Evidencia (informe):** tras guardar `26 → Amara - Riberas - Polígono 27`, la fila
  `26 Boulevard` se ilumina con campana azul.
- **Fuente baseline (defecto real):** la **píldora** de antelación sí es de coincidencia
  exacta por destino (`activeAlertPillRowKeys`/`alertMatchesRowDestination`,
  `StopDetailViewModel.kt:113–138`). Pero la **campana activa y el Edit** se resuelven por
  `(parada, línea)` sin destino:
  - `HomeScreen.kt:622` → `activeAlertsByStopAndLine[card.row.stopId to normalizeLine(direction.first)]`,
    y `:687–692` usan ese `activeAlert` para `bellEnabled` y `AlertEditorRequest.Edit`.
  - `StopDetailScreen.kt:417` → `activeAlertForLine(...)` (`StopDetailViewModel.kt:103–107`),
    que indexa solo por línea.
  Resultado: una fila de la misma línea con **destino distinto** hereda campana/Edit del
  aviso de otro destino.
- **Criterio de aceptación:** campana y Edit se pintan/promueven solo si el destino de la
  fila casa con el filtro del aviso (misma lógica exacta que la píldora), o si el aviso no
  filtra destino; dedup de avisos intacto (regla 5 de `AGENTS.md`).
- **Disparador:** gate de release; corregir la resolución `(parada, línea)` → `(parada, línea, destino)`.

### AV-03 · P0 · Chips de destino duplicados catálogo vs. headsign — `release`
- **Evidencia (informe):** en Zorroagagaña, la fila viva lee `37 Rodil` pero la hoja
  muestra `[Avd Libertad - Rodil]`, `[Santa Catalina - Rodil]` y `[Rodil]`.
- **Fuente baseline:** `lineDestinationsAtStop` (`AlertDraft.kt`) mezcla itinerarios de
  catálogo + headsigns en vivo y deduplica por minúsculas; `destinationChoices` añade el
  elegido. Aún conviven nombres de itinerario y headsign crudo.
- **Criterio de aceptación:** los chips se limitan a destinos que sirven la parada y se
  **deduplican entre headsigns observados exactos normalizados** (mismo texto tras
  normalizar), **sin** canonicalizar contra itinerarios del catálogo ni sustituirlos por
  etiquetas de itinerario; sin comodines/alias inseguros (no colapsar `32`↔`28` ni
  destinos distintos).
- **Disparador:** gate de release (procedencia de headsign en vivo por parada+línea pública).

### AV-04 · P0 · Deriva horaria `361 min` — `release`
- **Evidencia (informe):** «La hora del móvil difiere 361 min» = offset UTC-5↔Europe/Madrid,
  y muestra minutos crudos en vez de horas+minutos.
- **Fuente baseline:** `clockDriftMinutes` (`ClockDrift.kt`) ya normaliza zona con
  `offsetAtMs` (config `clockTimeZoneId = "Europe/Madrid"`); el banner
  (`settings_clock_drift_banner`) imprime `%1$d min` crudos.
- **Criterio de aceptación:** sin regresión de zona horaria (misma deriva con reloj en
  otra zona) y presentación en horas+minutos **solo si es seguro** (no ocultar deriva real
  ni cambiar el umbral `clockDriftMaxMinutes`).
- **Disparador:** gate de release; la parte de horas/minutos es condicional a seguridad.

### AV-05 · P0 · Nombre de app en guía de batería — `release`
- **Evidencia (informe):** cabecera/diálogos OS usan «Bus Donostia (no oficial)», pero la
  guía de batería dice «busca Badator! en la lista de apps».
- **Fuente baseline:** `battery_guide_step_*` (`strings_diagnostics.xml`) contienen
  literalmente «Badator!»; el `android:label` del manifest es
  `@string/app_launcher_name` = «Bus Donostia (no oficial)».
- **Criterio de aceptación:** la guía referencia el recurso del `android:label`
  (`app_launcher_name`), **no** el `app_name` de cabecera, y no hardcodeado; el
  `android:label` se resuelve en el **locale del sistema** (aunque el locale de la app
  difiera), mientras el cuerpo de la guía permanece en el **locale de la app**; paridad en
  `values/`, `values-eu/` y `values-en/`; **sin** renombrar la app.
- **Disparador:** gate de release.

### AV-06 · P1 · Retardo del indicador del segmented control — `release`
- **Evidencia (informe):** el borde azul activo queda congelado ~500–1000 ms en Aviso
  (`Notification`|`Alarm`) y Ajustes (`Sistema`|`Claro`|`Oscuro`).
- **Criterio de aceptación:** el indicador activo sigue el estado en el mismo frame;
  verificación en QA final con animación reducida y normal.
- **Disparador:** chequeo final de release (sin dependencia ciega de la grabación).

### AV-07 · P1 · Salto de alto de la hoja de aviso — `release`
- **Evidencia (informe):** al pasar a `Alarm` se inserta «Rings until dismissed» y la hoja
  crece; al volver a `Notification` colapsa en vez de mostrar `alert_mode_notification_hint`.
- **Fuente baseline:** `ModeBlock` (`AlertEditorSheet.kt`) solo pinta el hint de alarma
  cuando `mode == ALARM`; no hay slot constante.
- **Criterio de aceptación:** slot de ayuda fijo de una línea en ambos modos
  (`alert_mode_notification_hint` / `alert_sheet_alarm_hint`) sin desplazar el segmented.
- **Disparador:** gate de release.

### AV-08 · P1 · Recorte del título de tarjeta al tocar — `release`
- **Evidencia (informe):** al tocar la tarjeta Ubarburu 54 se recorta ~40% del texto en el
  frame previo a navegar.
- **Criterio de aceptación:** sin recorte del título en la transición a Detalle de Parada;
  verificación en QA final.
- **Disparador:** chequeo final de release (clipping).

### AV-09 · P1 · Apagón al cambiar idioma y flash de inset — `release`
- **Evidencia (informe):** cambio de idioma → negro ~1 s; volver de Ajustes a Mis avisos →
  flash con barra gris en el inset de status bar.
- **Criterio de aceptación:** recreación sin blackout y sin inset huérfano al volver;
  verificación en QA final.
- **Disparador:** chequeo final de release (locale/inset).

### AV-10 · P1 · Cortes a mitad de palabra y placeholder truncado — `release`
- **Evidencia (informe):** L38 `Larratxo–Altza–…–Molinao` parte `Mol`/`inao`; el
  placeholder de búsqueda se trunca («…28, Os…»).
- **Fuente baseline:** `lines_search_hint` ya es corto; el corte depende de guiones sin
  espacios en nombres de ruta.
- **Criterio de aceptación:** se conserva la **breakability** del nombre de ruta y un
  **hint de búsqueda corto** donde sea reproducible; sin normalización en build (ver S-11).
- **Disparador:** gate de release, limitado a lo reproducible.

### AV-11 · P2 · Mezcla de fuentes — `defer`
- **Criterio de aceptación:** `tnum` en Plus Jakarta Sans para cifras/horas/fechas;
  `JetBrains Mono` reservado a bloque técnico. Ver S-05.
- **Disparador:** fuera de `v1.3` (tipografía).

### AV-12 · P2 · Timeline: overhang y marcador de terminal — `covered`
- **Fuente baseline:** `TimelineRow` (`LinesScreen.kt`) usa `terminal = first || last`,
  no dibuja línea sobre el origen (`if (!first)`) y aplica `timelineTerminalNode` al
  último. El defecto del informe no se reproduce en la fuente.
- **Criterio de aceptación:** verificación de no regresión en QA final.
- **Disparador:** solo verificación (covered).

### AV-13 · P2 · Píldora nocturna desalinea el título — `defer`
- **Criterio de aceptación:** slot de badge de ancho fijo día/noche (ver S-07).
- **Disparador:** fuera de `v1.3` (alineación de badges).

### AV-14 · P2 · Recorte de cabecera en claro y punto de bajo contraste — `defer`
- **Criterio de aceptación:** `pinnedScrollBehavior`/hairline al hacer scroll y chip de
  estado de batería de alto contraste (ver S-09/S-10).
- **Disparador:** fuera de `v1.3` (reagrupado de Ajustes/cabecera/batería).

### AV-15 · P2 · Puntuación y diacríticos del catálogo — `defer`
- **Criterio de aceptación:** corrección **respaldada por la fuente** del catálogo
  (regenerar, no editar a mano, no reescribir en build). Ver S-11.
- **Disparador:** fuera de `v1.3` (ortografía de catálogo).

### AV-16 · P2 · Capa `<monochrome>` y sync de splash — `covered` / `defer`
- **Fuente baseline:** `ic_launcher.xml` y `ic_launcher_round.xml` **ya incluyen**
  `<monochrome android:drawable="@drawable/ic_launcher_foreground" />` → `covered`.
- **Parte defer:** splash/recreación y limpieza de assets raster (ver S-12).
- **Disparador:** monochrome = verificación; splash/iconos = fuera de `v1.3`.

## 2. Bloque 2 — Propuestas de UX/UI

### S-01 · Alta · Filtrar y deduplicar destinos por parada — `release`
- **Criterio de aceptación:** chips restringidos a rutas que sirven la parada;
  **deduplicación entre headsigns observados exactos normalizados**, sin canonicalizar
  contra itinerarios del catálogo ni sustituir por etiquetas de itinerario (coincide con AV-03).
- **Disparador:** gate de release.

### S-02 · Alta · Estabilizar hoja + controles finos de minutos — `release` / `defer`
- **Parte release:** slot de ayuda constante (AV-07).
- **Parte defer:** stepper `-1`/`+1` o háptica de 1 min en el slider (controles de minutos).
- **Disparador:** slot = release; stepper = fuera de `v1.3`.

### S-03 · Alta · De-duplicar cabeceras de detalle y separar ⇄ — `covered`
- **Fuente baseline:** el ⇄ ya es un `IconButton` separado
  (`LINE_ITINERARY_REVERSE_TAG`, `Icons.Filled.SwapHoriz`) y el ▾ abre la lista agrupada.
- **Criterio de aceptación:** verificación de no regresión; subtítulos `From <Origen> · N stops`
  del selector de ruta quedan como residual `defer`.
- **Disparador:** covered; residual = follow-up.

### S-04 · Alta · Mejorar tarjetas de aviso activo — `owned (G-resto)` / `defer`
- **Nota:** el rediseño de tarjeta de aviso ya está **en propiedad** del workstream
  «G-resto»; no se duplica aquí.
- **Residuales `defer`:** alinear badge+switch con la fila de título, píldora semántica de
  estado y affordance de editar/borrar.
- **Disparador:** follow-up del rediseño G-resto.

### S-05 · Media · Tipografía tabular (`tnum`) — `defer`
- **Fuente baseline:** `AlertBadge` ya usa `fontFeatureSettings = "tnum"`.
- **Criterio de aceptación:** `tnum` global + `FontVariation.Settings` para pesos reales.
- **Disparador:** fuera de `v1.3` (tipografía).

### S-06 · Media · Badge de avisos no alarmante — `defer`
- **Fuente baseline:** `AlertBadge` usa `Badge` por defecto (contenedor de error).
- **Criterio de aceptación:** badge `primary`/`secondaryContainer`; rojo/ámbar reservado a
  estados degradados.
- **Disparador:** fuera de `v1.3`.

### S-07 · Media · Unificar ancho de slot de badges — `defer`
- **Criterio de aceptación:** slot fijo 40–44 dp con badge nocturno compacto + indicador.
- **Disparador:** fuera de `v1.3` (alineación nocturna, AV-13).

### S-08 · Media · Contexto bajo parada con una sola llegada — `defer`
- **Fuente baseline:** el timestamp «Actualizado» ya se oculta en skeleton
  (`lastUpdatedMsOrNull` es `null` en `Loading`) → parte `covered`.
- **Parte defer:** rellenar viewport inferior con «Líneas que sirven esta parada…».
- **Disparador:** fuera de `v1.3`.

### S-09 · Polish · Separación por scroll fijado — `defer`
- **Criterio de aceptación:** `pinnedScrollBehavior`/hairline en Ajustes, Líneas y Detalle.
- **Disparador:** fuera de `v1.3` (cabecera).

### S-10 · Polish · Reagrupar Ajustes y targets táctiles — `defer`
- **Criterio de aceptación:** `HorizontalDivider`, filas clicables `minHeight 56.dp`,
  chevron, chip de estado de batería, `Datos` en su tarjeta.
- **Disparador:** fuera de `v1.3` (Ajustes/batería).

### S-11 · Polish · Normalizar strings de catálogo — `defer`
- **Salvedad de diseño:** **no** se acepta sanitizador en build (rompe la regla de
  «catálogo regenerado, no reescrito»). Se retoma como corrección **respaldada por la
  fuente** al regenerar el catálogo.
- **Disparador:** fuera de `v1.3` (ortografía de catálogo, AV-15).

### S-12 · Polish · Suavizar recreación y pulido de launcher — `defer`
- **Parte covered:** capa `<monochrome>` (AV-16).
- **Parte defer:** `core-splashscreen`, handoff de idioma y limpieza de `ic_launcher_*.png`.
- **Disparador:** fuera de `v1.3`.

## 3. Cobertura confirmada en baseline (`covered`)

Solo se marcan `covered` los puntos que la fuente de `0e2d1c5` confirma:

- **Timeline/itinerario (AV-12, S-03):** `TimelineRow` con `terminal = first || last`,
  sin línea sobre el origen y `terminalRadiusToken` en el último; ⇄ ya es `IconButton`
  separado y el ▾ abre lista agrupada.
- **Monochrome (AV-16):** `<monochrome>` presente en ambos `ic_launcher*.xml`.
- **Skeleton frío (S-08):** `lastUpdatedMsOrNull` es `null` en `Loading`, así que el
  «Actualizado» no se pinta durante el skeleton.
- **Tarjeta de aviso (S-04):** **no confirmada en baseline.** El rediseño de tarjeta de aviso activo está **owned por «G-resto»** (workstream externo a este doc); solo sus residuals quedan como `defer` follow-up. No se cuenta como cobertura confirmada en `0e2d1c5`.

## 4. Impacto en release y salvedades

- **Bloqueantes de `v1.3` (`release`):** AV-01 (guardia de creación de aviso con destino
  nombrado), AV-02, AV-03, AV-04, AV-05, AV-06, AV-07, AV-08, AV-09, AV-10, S-01, S-02 (slot).
- **Condicional:** AV-04 (horas/minutos) solo si es seguro; AV-10 limitado a lo reproducible.
- **Cambio de impacto:** si en la **QA final** fallan interacciones críticas (p. ej. la
  guardia de destino de AV-01, el emparejamiento de destino de AV-02/AV-03, el slot de
  AV-07 o el blackout de AV-09), un ítem `defer` puede escalar a `release`, y un
  `covered` puede reabrirse.
- **No cubierto por este documento:** no se ejecuta build Android ni QA; solo se documenta.
  No se declara E2E (extremo a extremo) hecho: la verificación E2E de los cambios de
  guardia/creación/matcher queda pendiente para la fase de implementación y QA.

## 5. Verificación mecánica (este cambio)

- `git diff --check` → sin errores de espaciado.
- Enlaces del índice y del doc resuelven (incluye el doc nuevo sin stagear).
- `node tools/repo/check-identity.mjs` en verde (si está disponible).
- Android no se ve afectado: cambio solo de documentación.

## 6. Guardrails adoptados (cómo se corrige el release)

Estos guardrails aplican a la corrección de AV-01/AV-02/AV-03/S-01 y se adoptan sin
tocar el matcher, el motor ni la base de datos:

1. **Opciones de destino = solo headsigns reales observados (stop + línea pública).**
   Las nuevas opciones con nombre se limitan a headsigns usables observados en vivo para
   esa parada y ese código público; nunca nombres de itinerario/catálogo ni alias.
2. **Sin fallback al catálogo para opciones con nombre sin datos en vivo.** Si no hay
   datos en vivo, no se generan opciones de destino con nombre (no se rellena desde el
   catálogo empaquetado). La opción **«Any» (cualquier destino) sí está disponible
   incluso sin datos en vivo**.
3. **Regla almacenada preservada en Edit.** La elección guardada se conserva hasta
   edición/borrado explícito; en **Edit** se muestra la elección almacenada. Se preserva
   la semántica legacy «Any» de reglas preexistentes sin destino fijo; el usuario decide
   cuándo editar o borrar.
4. **Campana en destino distinto → Crear con confirmación de reemplazo.** Al abrir la
   campana sobre una fila de otro destino, se ofrece crear un aviso nuevo con
   confirmación de reemplazo, no se sobrescribe en silencio.
5. **Sin cambios al matcher, motor ni base de datos.** Solo se restringe la interfaz de
   selección y se añade la confirmación de reemplazo; el emparejamiento en vivo
   (`findMatchingArrival`/`destinationsMatch`) y el dedup de avisos (regla 5) no se tocan.

> No se declara E2E hecho: estos guardrails describen el diseño adoptado, no una
> verificación extremo a extremo ya ejecutada.

## 7. Riesgo de follow-up (no verificado)

- **R-01 · Parada de línea presente solo en catálogo puede seguir ofreciendo «Any».** Una
  parada cuya línea solo conste en el catálogo (p. ej. una terminal sin llegadas en vivo
  en la ventana observada) podría seguir mostrando la opción «Any» al crear el aviso.
  **No está verificado ni corregido por este documento.** Antes de cambiar el
  descubrimiento (qué paradas/líneas se ofrecen) se exige **corroboración en vivo y de
  contrato** (`packages/contracts`); no se da por resuelto.
