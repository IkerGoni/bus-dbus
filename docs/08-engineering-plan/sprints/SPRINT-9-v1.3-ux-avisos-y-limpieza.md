# Sprint 9 · `v1.3` — Experiencia de aviso única y limpieza visual

Actualizado: 2026-11-30 · Base: `main` en `d415d13` (UI de la APK de testing interna
integrada con la robustez de `main`). Origen: auditoría UI/UX de la APK de testing del
2026-11-30 (capturas claro/oscuro, ES/EU/EN) y segundo informe forense de la misma
grabación. Tras este sprint: auditoría y depuración previas a publicar en Google Play.

## Decisiones tomadas (Iker, 2026-11-30)

| Tema | Decisión |
|---|---|
| Formato horario | 24 h en toda la app (también Ajustes); fecha en formato medio («22 nov 2026») |
| Atribución OpenStreetMap | Solo en Ajustes › Acerca de › Datos |
| Antelación del aviso | Slider 1–60 min + presets 5 · 10 · 15 |
| Datos caducados | Política de `main`: pasan a `Error` y nunca se muestran como llegadas (sin horas «congeladas») |
| Colores de línea | Campo `color` del catálogo, obtenido de la API de Dbus |

**Pendiente de decidir (Iker):** nombre visible de la app (onboarding «Bus Donostia», diálogo
del sistema «Bus Donostia (unofficial)», proyecto «Badator!»). Mientras tanto no se cambia ninguno
y se mantiene visible que la app es no oficial.

## Principios transversales

1. **Un solo foco saturado por vista:** solo el CTA primario usa relleno primario. Selecciones,
   presets, filtros y segmented pasan a estilo tonal.
2. **Dato accionable:** cada texto responde a qué bus, hacia dónde, cuánto falta o cuándo avisa.
   Fuera cabeceras redundantes, prefijos repetidos («Hacia»), datos de sistema y atribuciones
   fuera de Ajustes.
3. **Un patrón por intención:** una hoja de aviso, una anatomía de tarjeta de llegada/aviso, un
   segmented a ancho completo para filtros de 3 opciones.
4. **Resiliencia:** ancho intrínseco en columnas de hora, nada partido a 1.3x, nombres del
   catálogo normalizados al mostrarlos (nunca editando el catálogo).

## P0 — Calidad percibida

**Paquete A (P0-1 y P0-2) integrado** en `android/sprint-9-ux` con el merge
`f3b6cd6d54e6d49e16d4ac3a26b0393de0c02043`. En ese SHA, `./gradlew check assembleDebug`
pasó con 316/316 tests debug, 258/258 release, lint (0 errores, 40 advertencias) y APK debug.
`pnpm run verify` pasó con 55/55 tests, y el guard de identidad pública dio 0 correos no
aprobados y 0 rutas locales. Queda pendiente el vídeo de las transiciones en móvil físico.

### P0-1 · Pantalla anterior visible durante las transiciones
- **Causa** (`ui/AppShell.kt`): la salida usa `ExitTransition.KeepUntilTransitionsFinished`
  (sigue dibujada al 100 %), la entrada es `slideIn + fadeIn` (semitransparente ~220 ms) y ningún
  destino tiene fondo propio. Un `Surface` opaco por sí solo no basta mientras exista `fadeIn`.
- **Solución:** fondo opaco por destino aplicado centralmente en `AppShell`. Push: la pantalla
  nueva desliza opaca, sin alpha, sobre la anterior, que hace parallax. Pop: simétrico.
  `None` con «Quitar animaciones». Tokens nuevos aditivos (`detailPushFraction`,
  `detailParallaxFraction`) en `packages/contracts/design-tokens.json`.

### P0-2 · Barra inferior que aparece antes de tiempo (antes P2-2)
- **Causa:** la visibilidad ya se deriva de la ruta, pero la ruta cambia al empezar la navegación
  y el contenido tarda 220–260 ms; además el slot `bottomBar` del `Scaffold` cambia el padding a
  media animación.
- **Solución:** mostrar la barra solo cuando todas las `navController.visibleEntries` son
  pestañas raíz (verificar la API en Navigation 2.9.8), con su propia animación y sin tocar el
  padding del contenido.

## P1 — Rediseño core

### P1-1 · Hoja de aviso única (sustituye a las tres superficies actuales)
Hoy conviven `AlertEditorSheet` (campana de una llegada, solo presets), `AlertEditScreen` a
pantalla completa (FAB y «Crear aviso en esta parada», con slider) y el acordeón de
`AlertsScreen` (edición inline, solo presets). Se sustituyen por `AlertEditorSheet(request)`
con `request = New(stopId?, lineId?, destination?, target?) | Edit(alertId)`. Desaparecen la ruta
`alert/new`, `AlertEditScreen` y el acordeón (lo que también elimina el artefacto de ripple, P1-7).

Jerarquía, de arriba abajo (16 dp de margen lateral, 12 dp entre bloques):
1. Asa. **Sin título.**
2. **Contexto:** badge + destino (`titleMedium`) / parada (`bodyMedium`, `onSurfaceVariant`); a
   la derecha la ETA viva si existe. Chips de línea si falta la línea; destino solo si la línea
   tiene más de uno en esa parada. Sin parada (FAB): buscador a pantalla completa dentro de la
   misma hoja.
3. **Valor:** «5 min antes» (`headlineMedium`, cifras tabulares, `onSurface`, nunca `primary`).
   Debajo: «Sonará hacia las 10:15» (con ETA, hora del móvil) · «Sonará al guardar» (antelación ≥
   ETA) · «Antes del próximo 41» (sin ETA).
4. **Slider 1–60 por tramos:** 1–15 de 1 en 1 y 15–60 de 5 en 5 (24 posiciones), vibración en
   cada paso. Con ETA, el tramo ≥ ETA se pinta inactivo (el rango no cambia mientras se arrastra).
   La conversión posición ↔ minutos es una función pura con test.
5. **Presets 5 · 10 · 15** tonales; los ≥ ETA se deshabilitan.
6. **Modo** `Notificación | Alarma` en segmented tonal; con Alarma, una línea: «Suena hasta que la
   apagues (máx. 60 s)».
7. **CTA** único saturado: «Guardar aviso» / «Guardar alarma» / «Guardar cambios». Debajo,
   `labelSmall`: «Avisa una vez».
8. En edición: «Eliminar aviso» (texto, color error) con deshacer.

Se eliminan: «Nuevo aviso», «Parada», «Antelación», la vista previa de notificación, el párrafo de
caducidad (pasa a Ajustes), la ayuda del modo notificación y la hora repetida en el CTA.

Puntos de entrada: campana de llegada → `New(…, target)`; campana con aviso activo → `Edit`;
sin servicio → `New(stop)`; vacío filtrado → `New(stop, línea)`; FAB → `New()`; tarjeta de Mis
avisos → `Edit`.

Config: `alerts.maxMinutesAhead` 30 → 60 en `assets/config.json` (la validación admite hasta 120);
`QUICK_MINUTES` sale de `domain/AlertDraft.kt` hacia el config.

### P1-2 · Peso visual de las selecciones
- **Causa:** `SelectionTokens.selected` usa HCT tono 28 / croma 44 (`ui/theme/SelectionTokens.kt`),
  el mismo peso que el botón primario, en chips, presets, segmented y filtros.
- **Solución:** variante tonal (tono ~90 en claro, ~30 en oscuro); revalidar `ApcaContrastTest`.

### P1-3 · Badge de línea nocturna
- **Causa:** `LineBadge` es un cuadrado fijo con la luna de 8 dp encima del texto
  (`ui/components/Components.kt`) y tamaños de letra escritos a mano (`15.sp/12.sp/10.sp`).
- **Solución:** sin luna en badges compactos (las 9 nocturnas empiezan por **B** y tienen paleta
  propia); `[☾ B4]` con la luna a la izquierda solo en tamaño grande; alto y ancho mínimos en vez
  de tamaño fijo; tamaños desde tokens; accesibilidad «Línea nocturna B4».

**Paquete B (P1-2 y P1-3) integrado** en `android/sprint-9-ux` con el merge
`8eca67b6d341bf9bd8fe3369880a4f1524635d57`. En ese SHA, `./gradlew check assembleDebug` pasó
con 333/333 tests debug, 263/263 release, lint (0 errores, 40 advertencias) y APK debug. Las
pruebas cubren el contraste APCA en claro/oscuro y con/sin selección, así como la semántica
accesible de la tarjeta de B4 en Robolectric. `pnpm run verify` pasó con 55/55 tests y el guard
de identidad pública dio 0 correos no aprobados y 0 rutas locales. Queda pendiente comprobar
la locución de TalkBack en móvil físico.

### P1-4 · Paradas: estrella, chevron, distancia y filtros
- **Causa de la estrella:** `Text(weight(1f, fill = false))` + `Spacer(weight(1f))`: el espacio se
  reparte al 50 % y la estrella cae en «texto + mitad del resto», distinta según el nombre
  (medido: 76 % en Ubarburu 54, 67,7 % en Ibaialde).
- **Solución:** `Text(weight(1f))` sin Spacer; estrella 48 dp arriba a la derecha; sin chevron;
  fila 2 = badges + distancia a la derecha; fila 3 = corredor.
- **Distancia:** mostrarla siempre que haya ubicación y se pueda calcular. `geo.maxWalkMeters`
  (2 km) solo suprime los minutos a pie al superar ese límite. Mostrar «Estás a X km de la red
  Dbus» solo si la parada más cercana supera 5 km, con un umbral de configuración independiente.
  D comprueba el comportamiento en ambos límites exactos y justo por encima.
- **Filtros:** segmented a ancho completo `Cercanas | Favoritas | Recientes` reutilizando
  `TransitSegmentedControl` (tras P1-2), sin iconos. Fuera «Cerca de ti · Por distancia» y el
  botón de GPS de la barra superior mientras no haya permiso.
- **Nota de distancias:** se reduce a «Distancias en línea recta» (sin la explicación de m/min).

### P1-5 · Detalle de parada
- **«Schedul/ed»:** el destino y `ArrivalEtaCell` tienen `weight(1f)` a la vez; la columna de hora
  pasa a ancho intrínseco y solo el destino lleva peso.
- **Lista homogénea:** sin tarjeta «Próximo autobús» ni cabeceras «Próximas llegadas» / «Siguientes
  salidas»; queda «Actualizado HH:mm ↻». Énfasis de color solo para llegadas en ≤ 5 min.
- **Tiempo real accesible:** icono de ondas (en vivo) o reloj (horario) con descripción, sin la
  palabra en las filas.
- **Filtros:** ocultos con una sola línea (hoy solo con cero); badges seleccionables sin doble
  caja, seleccionado con anillo de 2 dp (sin atenuar los no seleccionados).
- **Aviso activo:** el estado incluye los avisos activos de la parada por línea; campana rellena
  (y píldora «5 min» en la primera llegada) que abre `Edit`.
- **Vacío filtrado:** «Avisarme cuando venga» (tonal) + «Ver todas» (texto).
- **OSM:** fuera de esta pantalla (solo Ajustes).

### P1-6 · Detalle de línea
- **Cabecera:** `[23] Errondo-Puio ☆` (nombre = `destinations.first()`, como en la lista); fuera
  «Línea 23» y el badge duplicado.
- **Selector:** un patrón para las 39 líneas (16 con 2 itinerarios, 23 con 3 o más, hasta 10):
  tarjeta `Origen → Destino · N paradas`, ⇄ si existe el inverso y ▾ que abre una lista de radio
  agrupada por destino normalizado, con «desde X · N paradas» solo cuando hace falta distinguir.
- **Timeline:** fuera números `01…11` y chevrons; origen y destino en negrita.
- **Nombres:** `displayDestination()` pura en `domain/` (espacios en «SanRoque», guiones,
  mayúsculas como «BIdebieta»), aplicada en **todas** las pantallas que muestran destinos o
  nombres del catálogo (Paradas, Detalle de parada, Líneas, avisos, notificaciones); el catálogo
  no se edita y el emparejamiento con la API sigue usando el texto original.
- **Lista de líneas:** fuera el subtítulo «39 líneas»; filtros `Todas | ★ Favoritas | ☾ Nocturnas`
  con el mismo segmented a ancho completo de Paradas (icono siempre a la izquierda); tarjeta con
  badge + nombre de línea, sin la lista del resto de destinos ni franja lateral.

### P1-7 · Mis avisos e Inicio
- Tarjeta de aviso con la misma anatomía en Inicio y Mis avisos (izquierda: badge + destino/parada
  + «5 min antes»; derecha: ETA + Switch); fuera la franja lateral de color en Inicio, Mis avisos y
  Líneas.
- Tocar la tarjeta abre la hoja en `Edit` (sin acordeón).
- Banner de batería compacto y descartable, con punto en Ajustes. Se reactiva si el aviso dispara
  con al menos 1 minuto menos de antelación que el margen elegido. El umbral es un parámetro
  tipado y validado en configuración. Se excluye el disparo inmediato previsto que la hoja
  anuncia como «Sonará al guardar». C prueba el límite, el caso inmediato previsto, el descarte
  y la reactivación.
- Cabecera «Activos N» solo si también hay avisos en pausa.
- Inicio: «Tu próximo aviso» prioriza el aviso («Te aviso en 21 min · 09:49») y deja el bus como
  dato secundario; tocar la tarjeta abre la hoja de aviso en `Edit` y el nombre de la parada abre
  su detalle; con ubicación y sin favoritas, 1–2 paradas más cercanas; un solo CTA principal en
  el estado vacío (el secundario como texto).

## P2 — Robustez y pulido

### P2-1 · Hora del móvil frente a la de Dbus
- **Causa del «Guardar aviso · Ahora»:** la hoja compara una hora anclada al reloj publicado por
  Dbus (`ArrivalDisplayFormatter.arrivalAtMs`) con `System.currentTimeMillis()`. El motor no usa
  AlarmManager y ya es relativo (`remainingMinutes`), así que no está afectado.
- **Solución:** toda hora mostrada se calcula con el reloj del móvil (`fetchedAt + minutos`); la
  hora de Dbus solo se enseña si cuadra (`validatedClockTime` de `ui/components/TimeFormat.kt`, hoy
  sin uso tras la fusión). Si el desfase supera `clockDriftMaxMinutes`, diagnóstico en Ajustes.
- 24 h en Ajustes (`SettingsScreen` usa `ofLocalizedDateTime(SHORT)` → «3:28 PM»).

### P2-2 · Ajustes
Filas `ListItem` de Material 3 para notificaciones y batería; «Acerca de» con catálogo, OSM,
licencias y privacidad.

### P2-3 · Textos
- Barrido ES/EU/EN de lo anterior; «Babestu abisua» → «Gorde abisua» (`alert_save` en euskera).
- Onboarding: copy en inglés más natural; «Empezar sin notificaciones» como botón de texto.
- Mantener visible el aviso de app **no oficial** (política de suplantación de Google Play).

### P2-4 · Deuda de la fusión
- Reescribir contra la UI integrada los 9 tests de geometría de insets retirados en `d415d13`
  (márgenes con teclado, barras del sistema, tarjeta compacta de Paradas).
- Comprobar que la UI integrada conserva lo que `main` había resuelto: IME en Paradas e Inicio,
  franja de 100 dp y lectura a fuente grande.
- Eliminar los campos reservados `frozenAtMs` / `nextAlertFrozenAtMs` (siempre null) y su
  presentación.
- Nivel 1 y regla Boy Scout de `AGENTS.md`: C extrae todas las constantes operativas de
  `ui/components/ArrivalDisplayFormatter.kt` en su primera edición del archivo, las lleva a
  `assets/config.json` y añade validación en `ConfigRepository` y tests. Los presets iniciales
  pasan a configuración con P1-1. D consume los parámetros y conserva el comportamiento de
  distancias definido en P1-4. H cubre las demás regresiones de P2-4 y la retirada del estado
  congelado.

## Integración del paquete C

La hoja única de avisos (P1-1), las tarjetas y el banner de batería (P1-7), el reloj del móvil
(P2-1) y la extracción de configuración operativa de P2-4 quedaron integrados en
`android/sprint-9-ux` con el merge `2e9c1294b946d2cd349d7ee30df83e92735939ac`.

| Auditoría ciega | Candidato | Resultado |
|---|---|---|
| R1 | `1658567` | `CHANGES_REQUESTED`. Se pidió preservar el comportamiento de las distancias en Paradas y corregir las carreras del disparo inmediato, entre otros hallazgos. |
| R2 | `52e2622` | `CHANGES_REQUESTED`. Persistían cortes de palabras y texto demasiado pequeño en titulares con destinos reales. |
| R3 | `2b9117a` | `CHANGES_REQUESTED`. Con «Reanudar» visible, el guion de un destino podía pasar al inicio de la línea siguiente. Iker autorizó expresamente la tercera corrección para este caso. |
| R4 | `3d842f3` | `PASS`. La tarjeta conserva el separador junto a la palabra y supera la matriz de destinos. Cero hallazgos BLOCKER, MAJOR o MEDIUM. |

En el merge, `check assembleDebug --no-parallel` pasó en la primera ejecución con 366/366 tests
debug y 278/278 release, sin fallos, errores ni omisiones. Se generó el APK debug. Lint registró
0 errores y 50 advertencias. En el candidato y en el merge pasaron `pnpm run verify` (55/55)
y el guard de identidad pública (0 correos no aprobados y 0 rutas locales).

**Pendientes tras C**

- P2-3 recogerá las claves que lint señala como `UnusedResources`.
- Corregir los tres avisos de lint `ModifierParameter`.
- Añadir al repositorio una prueba que compruebe que se restaura la marca de disparo inmediato
  si falla el guardado del aviso.
- P1-7 requiere una decisión de producto sobre la colocación de la ETA bajo el título de la tarjeta.
- Paquete IME. Se reprodujo en emulador que, al cerrar el teclado con Atrás y cambiar de pestaña,
  el buscador de destino recibe el foco y vuelve a abrir el teclado sin intervención del usuario.
  **Resuelto en Robolectric** con la integración del paquete IME; pendiente de confirmar en
  emulador o dispositivo.

## Integración del paquete IME

La corrección del foco del buscador al cambiar de pestaña quedó integrada en
`android/sprint-9-ux` con el merge `0ce3754e537b3136808103d43e42736d901718aa`. La auditoría
ciega R1, hecha por una familia de modelos distinta de la del autor, dio `PASS` sobre el
candidato `680b2c764644d7b58e713416b17424103aeaffcb`, sin hallazgos BLOCKER, MAJOR ni MEDIUM.

En el merge, `check assembleDebug --no-parallel` pasó en la primera ejecución con 376/376 tests
debug y 278/278 release, sin fallos, errores ni omisiones. Se generó el APK debug. Lint registró
0 errores y 50 advertencias. Sobre el merge pasaron `pnpm run verify` (55/55) y el guard de
identidad pública, que también pasó en el candidato (0 correos no aprobados y 0 rutas locales).

**Pendientes tras IME (LOW, solo confirmables en dispositivo)**

- En modo D-pad, posible parpadeo del teclado.
- En modo D-pad, el foco vuelve a la pestaña y no al elemento de la lista.

## Integración del paquete E0

La función pura `displayDestination` y sus tests quedaron integrados en `android/sprint-9-ux`
con el merge `a6d814d72f0cb4cfd1c801a4ca99e3e3a7f7fad7`. El merge solo añade
`domain/DisplayNames.kt` y `DisplayNamesTest.kt`; en este punto la UI y las notificaciones
todavía no llaman a la función.

| Auditoría ciega | Candidato | Resultado |
|---|---|---|
| R1 (Codex) | `f877b10f145b7ff953602ff7c05e5963e5ed07bf` | `CHANGES_REQUESTED`. |
| R2 (Claude Sonnet, familia distinta de la del autor, Gemini) | `f724f9bb6b83d6921ceac63d7d02bbd3500837e6` | `PASS`. Da por corregidos los cambios de R1. 0 BLOCKER, 0 MAJOR, 0 MEDIUM y 3 LOW. |

En el merge, `check assembleDebug --no-parallel` pasó en la primera ejecución con 386/386 tests
debug y 288/288 release, sin fallos, errores ni omisiones. Se generó el APK debug. Lint registró
0 errores y 50 advertencias. Sobre el merge pasaron `pnpm run verify` (55/55) y el guard de
identidad pública, que también pasó en el candidato (0 correos no aprobados y 0 rutas locales).

**Contrato de `displayDestination`**

Solo sirve para mostrar nombres en UI y notificaciones. No modifica el catálogo ni se usa para
cotejar destinos: `destinationsMatch` y `findMatchingArrival` siguen operando sobre el texto
crudo. Es Kotlin puro (apto para KMP) e idempotente.

1. Recorta los extremos y colapsa en un solo espacio las secuencias interiores de espacios
   ASCII y tabulaciones. Conserva el espacio inseparable (NBSP) y los saltos de línea interiores.
2. Convierte a `A - B` el espaciado asimétrico de guiones (`-`) y rayas (`–`). Respeta `A-B` y
   `A - B`, y no actúa en los extremos, junto a otro guion o raya ni junto a `\n` o `\r`.
3. Inserta un espacio cuando una letra minúscula, con o sin marcas combinantes, precede a una
   mayúscula (`SanRoque` → `San Roque`). Conserva los caracteres originales y no altera
   abreviaturas como `J.M.` ni siglas como `UPV`, `EHU` o `IES`.
4. En palabras con dos mayúsculas iniciales y el resto en minúsculas (tres letras o más), pasa
   la segunda a minúscula (`BIdebieta` → `Bidebieta`). No altera palabras en mayúsculas.
5. No aplica ningún otro cambio de mayúsculas (no hay *title case* general).

**Nombres que cambian en el catálogo actual** (10 de 640 nombres únicos, según la tabla que
imprime `DisplayNamesTest` sobre el merge; el test no fija esa cantidad). En las filas marcadas
con «doble espacio», el nombre original lleva dos espacios seguidos.

| Original | Mostrado | Origen |
|---|---|---|
| `Askatasuna  21` (doble espacio) | `Askatasuna 21` | parada |
| `BIdebieta` | `Bidebieta` | destino de parada, itinerario y línea |
| `BentaBerri-Berio-Añorga-Belartza` | `Benta Berri-Berio-Añorga-Belartza` | destino de parada, itinerario y línea |
| `Errondo -J.M. Salaberria` | `Errondo - J.M. Salaberria` | parada |
| `Estaciones- Renfe- Bus- Geltokiak` | `Estaciones - Renfe - Bus - Geltokiak` | parada |
| `Gurutzealde- Heriz 153` | `Gurutzealde - Heriz 153` | parada |
| `Jaialai  8` (doble espacio) | `Jaialai 8` | parada |
| `Lugaritz -  Euskotren` (doble espacio) | `Lugaritz - Euskotren` | parada |
| `Melodi- Lugaritz` | `Melodi - Lugaritz` | parada |
| `Txingurri  29` (doble espacio) | `Txingurri 29` | parada |

**Pendientes tras E0 (LOW)**

- La guarda que excluye `\n` y `\r` junto a un guion no tiene test.
- Un NBSP junto a un guion produce un doble espacio visual.
- Si un refresco del catálogo trajera un nombre como `A\n- B` (con un salto de línea real), la
  comprobación `assertNoAsymmetricDashes` del test fallaría.

**Nota informativa (INFO):** la regla 4 también convierte siglas mixtas, como `CDs` → `Cds`.

### Integración G0 — Ajustes y onboarding

La auditoría ciega AUDIT-R1b (Hermes/omniroute `codex/gpt-6.2-astra`) dio **PASS** al candidato
`0fede133fe8ba6d8dca35237a6f59ecf73ea8f55`. Se integró en `android/sprint-9-ux` mediante
el merge `e7226e92a33aea44bb08c075d64ba13a36f81276`.

En la primera ejecución de `check assembleDebug` falló en release el caso `onTimeout` de
`AlertEngineResilienceTest` (1 de 288), intermitente conocido sin evidencia de regresión en G0.
Se repitió la verificación completa bajo el mismo lock y sin cambios de código, con `--rerun-tasks`:
lint y APK debug en verde; los XML registraron 414/414 tests debug y 288/288 release, sin fallos,
errores ni omisiones. `AppContainerPollStopsLifecycleTest` no registró fallos.

## Convenciones del sprint

- Textos nuevos en ficheros por funcionalidad (`values*/strings_<area>.xml`) con paridad ES/EU/EN,
  para no chocar en `strings.xml`; el borrado de claves sin uso se hace al final (P2-3).
- Tokens nuevos solo de forma aditiva en `packages/contracts/design-tokens.json`.

## Orden de ejecución

1. **P0** (`AppShell`): P0-1 y P0-2 juntos.
2. **Base visual:** P1-2, P1-3, columnas de P1-5, P1-4.
3. **Avisos:** P1-1, aviso activo de P1-5, P1-7, P2-1.
4. **Pantallas:** P1-6 y el resto de P1-5.
5. **Pulido:** P2-2, P2-3, P2-4.

## Integración del paquete G0

Ajustes y onboarding quedaron integrados en `android/sprint-9-ux` con el merge
`e7226e92a33aea44bb08c075d64ba13a36f81276`. La auditoría ciega R1b (Hermes/omniroute,
`codex/gpt-6.2-astra`) dio **PASS** al candidato `0fede133fe8ba6d8dca35237a6f59ecf73ea8f55`,
sin hallazgos bloqueantes, mayores ni medios.

La primera ejecución de `check assembleDebug` reprodujo en release el fallo intermitente conocido
`AlertEngineResilienceTest` (`onTimeout`): 1 fallo de 288 tests. En el único reintento, bajo el
mismo lock y sobre el mismo merge, `--rerun-tasks` ejecutó las 99 tareas y pasaron lint,
`check` y `assembleDebug`. Los XML registraron 414/414 tests debug y 288/288 release, sin fallos,
errores ni omisiones. No se observó el fallo de `AppContainerPollStopsLifecycleTest`.

## Integración del paquete D

Paradas y distancias quedaron integrados en `android/sprint-9-ux` con el merge
`b7163bba39f1eda933ce4721436247fe5cad2646`. La auditoría ciega R1c (Hermes/omniroute,
`codex/gpt-6.2-astra`) dio **PASS** al candidato `10ed2d7dce2cf3a73a7c61d81b54d8a6d0f9f088`,
con ejecución real forzada (`--rerun-tasks`) y sin hallazgos bloqueantes, mayores ni medios.

La verificación tras el merge, bajo el mismo lock y con `--rerun-tasks testDebugUnitTest testReleaseUnitTest`,
pasó en la primera ejecución: lint en verde, `check` y `assembleDebug` en verde. Los XML registraron
425/425 tests debug y 288/288 release, sin fallos, errores ni omisiones. No se observó el fallo de
`AlertEngineResilienceTest` («onTimeout`) ni de `AppContainerPollStopsLifecycleTest`.

## Integración del paquete E1

Líneas y nombres normalizados quedaron integrados en `android/sprint-9-ux` con el merge
`351802e911086d4b12dbf65067dbb120a66afb86`. La auditoría ciega R1b (Hermes/omniroute,
`codex/gpt-6.2-astra`) dio **PASS** al candidato `e1d7203e48579d70bd864ab22c49de3d7c91d738`,
con ejecución real forzada (`--rerun-tasks`) y sin hallazgos bloqueantes, mayores ni medios.

La verificación tras el merge, bajo el mismo lock y con `--rerun-tasks testDebugUnitTest testReleaseUnitTest`,
pasó en la primera ejecución: lint en verde, `check` y `assembleDebug` en verde. Los XML registraron
457/457 tests debug y 309/309 release, sin fallos, errores ni omisiones. No se observó el fallo de
`AlertEngineResilienceTest` («onTimeout») ni de `AppContainerPollStopsLifecycleTest`.

## Integración del paquete F — Detalle de parada

La auditoría ciega R3 (`claudeAgent/claude-opus-5-5`) dio **PASS** al candidato
`c6f18f1e283b7bc11aa416396bf5ddab821f3487`: 470/470 tests debug tras un único reintento
por `AlertEngineResilienceTest.onTimeout`, y 314/314 release. Se integró en
`android/sprint-9-ux` con el merge `b81e10873a81570f45ce70a9c056f509d88fa64d`.

Sobre el merge, `check assembleDebug --no-parallel` pasó a la primera bajo el lock de máquina,
incluidos lint y el APK debug. Ambas tareas de test se ejecutaron sin caché: los XML registraron
470/470 debug y 314/314 release, sin fallos, errores ni omisiones. No se reprodujeron `onTimeout`
ni el fallo de `AppContainerPollStopsLifecycleTest`; no hizo falta repetir la verificación.

## Integración del paquete H0 — Estabilidad de tests intermitentes

La auditoría ciega R1 (`claudeAgent/claude-opus-5-5`) dio **PASS** al candidato
`afe954b7d7955c0d743f2c2ac24c190cc37a52ed`: `MonitoringStoreTest` 3/3 y
`AppContainerPollStopsLifecycleTest` 2/2 en ambas variantes, `AlertEngineResilienceTest` 21/21
sin tocar, `packages/**` intacto. El commit sobre su base (`953e687d`) toca exactamente
`engine/MonitoringStore.kt`, `test/.../engine/MonitoringStoreTest.kt` y
`test/.../ui/AppContainerPollStopsLifecycleTest.kt`; identidad verde, `git diff --check` limpio.

Se integró en `android/sprint-9-ux` con el merge `193720524193496d2dce6996377d67deb088120a`.
Con H0 integrado, `onTimeout` y `AppContainerPollStopsLifecycleTest` ya **no se consideran
intermitentes exentos**: cualquier fallo de ellos a partir de este merge es FAIL real de la
integración, no una repetición aislada.

Verificación tras el merge bajo el lock de máquina con `--rerun-tasks` (ejecución real, sin
caché): lint verde, `check` y `assembleDebug` en verde, APK debug generado. Los XML registraron
471/471 tests debug y 315/315 release (+1 por variante: el nuevo `MonitoringStoreTest` de H0),
0 fallos, 0 errores, 0 omitidos. `onTimeout` y `AppContainerPollStopsLifecycleTest` no
reaparecieron.

**Deuda pendiente (posterior a este merge):** ConfigTest / NO_RESPONSE — propuesta aún no
acordada, no bloquea esta integración.

## Verificación (cada fase)

- `./gradlew check assembleDebug` en verde y `pnpm run verify` si se tocan `packages/**`.
- Tests puros nuevos: escala por tramos del slider, hora de disparo con el reloj desfasado ±6 h,
  `displayDestination`, itinerario inverso, ocultar filtro con una línea, visibilidad de la barra.
- Tests de UI: hoja sin título y con un solo botón relleno; sin desbordamiento de texto en la
  columna de hora con EN a 1.3x; estrellas en el mismo eje X; con el reloj de test parado a mitad
  de transición, la zona de la pantalla nueva solo tiene píxeles de su fondo.
- APCA de `[☾ B4]` seleccionado y sin seleccionar, en claro y oscuro.
- Matriz de capturas con Robolectric (`captureToImage`): Cercanas, parada en vivo / sin servicio /
  vacío filtrado, hoja con ETA / sin ETA / edición, Mis avisos, línea de 2 y de 4 itinerarios y
  Ajustes × ES/EU/EN × claro/oscuro × fuente 1.0/1.3.
- Transiciones en dispositivo real, con vídeo (los emuladores de API ≥ 34 no arrancan en RS).

## Después del sprint: puerta hacia Google Play

1. Auditoría y depuración.
2. `versionCode 4` / `versionName 1.3.0`.
3. Test de migración Room 3 → 4 con datos de la `v1.2.0`.
4. `node tools/repo/check-identity.mjs` y revisión de secretos antes del push.
5. Notas de versión y `node tools/play-store/10-release-gplay.mjs --dry-run`.
6. Subida solo con orden explícita de Iker para esa versión.
