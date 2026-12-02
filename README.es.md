<div align="center">

# Bus Donostia — Badator! (Android)

### Sabe cuándo viene tu autobús. Recibe un aviso en vez de volver a mirar.

<p align="center">
  <a href="README.md"><img src="https://img.shields.io/badge/English-2f363d?style=for-the-badge" alt="English" /></a>
  <a href="README.es.md"><img src="https://img.shields.io/badge/Espa%C3%B1ol-147e79?style=for-the-badge" alt="Español" /></a>
</p>

**Llegadas GPS en vivo · Descubrimiento offline de paradas · Avisos puntuales adaptativos (con modo Alarma)**  
App nativa de Android (**Badator!**, Kotlin + Jetpack Compose) para Donostia / San Sebastián — actualmente en **prueba cerrada de Google Play (`alpha`, `v1.2.0`)**. El anterior bot de Telegram ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)) y la PWA ([ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)) están archivados en tags de Git.

[![GitHub Release](https://img.shields.io/github/v/release/IkerGoni/bus-dbus?label=GitHub%20Release&color=147e79)](https://github.com/IkerGoni/bus-dbus/releases/latest)
[![Node CI](https://github.com/IkerGoni/bus-dbus/actions/workflows/ci.yml/badge.svg)](https://github.com/IkerGoni/bus-dbus/actions/workflows/ci.yml)
[![Android CI](https://github.com/IkerGoni/bus-dbus/actions/workflows/android.yml/badge.svg)](https://github.com/IkerGoni/bus-dbus/actions/workflows/android.yml)
![Kotlin](https://img.shields.io/badge/Kotlin-Android-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=android&logoColor=white)
![TypeScript](https://img.shields.io/badge/TypeScript-Node%2022%2B-3178C6?logo=typescript&logoColor=white)
![License: MIT](https://img.shields.io/badge/Licencia-MIT-147e79.svg)

<p align="center">
  <a href="https://github.com/IkerGoni/bus-dbus/releases/latest"><strong>Descargar APK (MVP Base v1.1.0)</strong></a> ·
  <a href="#por-qué-importa-este-proyecto-a-equipos-de-ingeniería">Resumen técnico</a> ·
  <a href="#arquitectura-de-un-vistazo">Arquitectura</a> ·
  <a href="#decisiones-técnicas-y-trade-offs">Decisiones y ADRs</a> ·
  <a href="#feedback-y-roadmap">Feedback y Roadmap</a>
</p>

<sub>Proyecto open-source independiente desarrollado por <strong>Iker Goñi Cuesta (Dev Igoni)</strong>. Sin afiliación con Dbus.</sub>

</div>

---

## Por qué importa este proyecto a equipos de ingeniería

**Bus Donostia** nació de una fricción cotidiana —abrir y refrescar una app de transporte una y otra vez solo para saber *cuándo salir de casa*— y se convirtió en un caso práctico de **entrega de un producto nativo Android real con disciplina de producción y velocidad asistida por IA**.

| Señal | Evidencia verificable en este repositorio |
|---|---|
| **Producto desplegable, no prototipo** | **Badator! `v1.2.0`** (`versionCode 3`, modo Alarma y rediseño visual v4) en prueba cerrada (`alpha`) de Google Play, más APK release firmado **`v1.1.0`** (`2,39 MB`, `minSdk 26`, `targetSdk 36`, R8) en [GitHub Releases](https://github.com/IkerGoni/bus-dbus/releases/latest) — consumiendo datos reales de transporte municipal (cero mocks). |
| **Velocidad con rigor de ingeniería** | Desde el commit raíz (`2eabe0f`) hasta el merge del motor de avisos Android del Sprint 4 (`0fbdd74`) en **12 h 42 min** de tiempo real verificable en Git mediante worktrees paralelos — seguido de auditorías adversariales, paridad ES/EU/EN, endurecimiento de release y consolidación deliberada de producto (archivo del bot y la PWA en ADR 010/011). |
| **Puertas de calidad automatizadas** | **304 tests automatizados** (`55` TypeScript en `packages/**` + `249` Android debug / `190` release JVM y Robolectric), paridad TS/Kotlin sobre fixtures reales de la API, Android Lint estricto (`HardcodedText` y `MissingTranslation = error`), `DesignTokens` generados en compilación, CI en GitHub Actions y guard de identidad pública (`tools/repo/check-identity.mjs`). |
| **Arquitectura pragmática** | Foco deliberado en Android nativo ([ADR 009](docs/03-architecture/adrs/009-android-nativo-mvp.md), [ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md), [ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)) con **cero backend propio**, cero rastreadores/anuncios, capa `domain/` en Kotlin puro lista para KMP (sin imports de Android ni `java.time.*`) y descubrimiento offline (`548` paradas, `39` líneas, `127` itinerarios). |

---

## Producto en acción y estado actual (`v1.2.0` en `alpha` de Play)

| Paradas cercanas (OSM offline) | Llegadas en vivo | Configurar aviso puntual | Mis avisos activos |
|:---:|:---:|:---:|:---:|
| ![Paradas cercanas](docs/readme/nearby-stops.png) | ![Detalle de parada](docs/readme/stop-detail.png) | ![Nuevo aviso](docs/readme/new-alert.png) | ![Mis avisos](docs/readme/my-alerts.png) |

### Prueba Badator! (Android)

- **Prueba cerrada en Google Play (`alpha`):** **`v1.2.0` (`versionCode 3`)** con modo Alarma en avisos y rediseño visual v4.
- **APK público en GitHub Releases (`v1.1.0 — MVP Base`):** [Descargar APK y checksums SHA-256](https://github.com/IkerGoni/bus-dbus/releases/latest) (`minSdk 26` / Android 8.0+).
- **Nota de actualización a Google Play:** el APK de GitHub está firmado con la clave de release del proyecto. Al pasar más adelante a Google Play (Play App Signing), conviene desinstalar antes el APK de GitHub.

### Producto activo y módulos compartidos

| | App nativa Android — **Badator!** (`apps/android`) | Dominio, contratos y herramientas (`packages/`, `tools/`) |
|---|---|---|
| **Rol** | Producto principal: llegadas en vivo, descubrimiento offline, favoritos, avisos puntuales adaptativos con modo Alarma, **ES / EU / EN** | Fuente única de verdad para fixtures reales de la API, catálogo de paradas (`548` paradas, `514` geolocalizadas, `39` líneas, `127` itinerarios), design tokens y paridad TS/Kotlin |
| **Stack** | Kotlin, Jetpack Compose, Material 3, Room, OkHttp, `kotlinx.serialization`, R8 | Node 22+, pnpm, TypeScript, Vitest, Biome, generadores de catálogo Dbus + Overpass |
| **Verificación** | `249` tests JVM/Robolectric debug / `190` release + Android Lint + AAB y APK release firmados | `55` tests unitarios/paridad + prueba de contrato viva (`vitest.live.config.ts`) + Biome + `tsc -b` + guard de identidad |
| **Estado** | **`v1.2.0` en Google Play `alpha`**; APK `v1.1.0` en [GitHub Releases](https://github.com/IkerGoni/bus-dbus/releases/latest) | Activo; refresco semanal del catálogo (`tools/catalog/`) y sonda diaria contra la API real |

Badator! consume tiempos en vivo directamente desde la API JSON de Dbus. El catálogo empaquetado (`548` paradas, `39` líneas, `127` itinerarios) acelera la búsqueda offline y el cálculo de cercanía — **nunca inventa ni extrapola horarios**. El anterior bot de Telegram (`archive/bot-2026-11-29`, [ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md)) y la PWA (`archive/pwa-2026-11-29`, [ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)) están archivados para concentrar todo el foco en Android.

---

## Construido rápido. Mejorado con criterio.

El historial de Git forma parte de la historia de ingeniería. En el árbol publicado, el repositorio pasó del commit raíz (`2eabe0f`) al merge del Sprint 4 de Android (`0fbdd74`) —incluyendo el motor de avisos en segundo plano— en **12 horas y 42 minutos de tiempo real transcurrido** (el arranque inicial del workspace empezó antes, el 21 de noviembre a las 18:32 UTC según notas de sesión; esa prehistoria no está en Git), seguido de auditorías adversariales, paridad ES/EU/EN, gobierno de tokens, migración a PostgreSQL y endurecimiento de publicación.

| Transcurrido desde raíz (`2eabe0f`) | Hito registrado |
|---|---|
| **0h 00m** | Commit raíz del repositorio (`2eabe0f`) · **22 nov 2026, 03:56 UTC** |
| **0h 52m** | Integración con API JSON real de Dbus en el bot (`b724cd1`) · **04:49 UTC** |
| **2h 19m** | Split a monorepo con `@dbus/core` y `@dbus/contracts` (`643540b`) · **06:16 UTC** |
| **7h 59m** | Primera base Android en Jetpack Compose (`20479eb`) · **11:56 UTC** |
| **9h 50m** | Pantallas de paradas, detalle de parada y líneas (`281e6c0`) · **13:46 UTC** |
| **10h 34m** | Inicio, avisos, ajustes y onboarding (`45e8fb0`) · **14:31 UTC** |
| **11h 34m** | Motor de avisos y notificaciones con Foreground Service (`172aee5`) · **15:31 UTC** |
| **12h 42m** | Integración de Sprint 4 en `main` (`0fbdd74`) · **16:39 UTC** |
| **Después** | Auditorías adversariales, sondeo adaptativo, paridad ES/EU/EN, `DesignTokens` compilados, PostgreSQL y pipeline de release |

<sub>Los tiempos transcurridos y horas UTC proceden directamente de las fechas de commit en Git (truncados al minuto).</sub>

> **Qué demuestra esto:** ritmo de entrega verificable con `git log`, sin recortar en tests ni en arquitectura. La velocidad viene de **orquestar varios agentes de IA en paralelo bajo guardrails estrictos definidos por un desarrollador**.

```mermaid
flowchart LR
    A["Commit raíz (2eabe0f)<br/>22 nov · 03:56 UTC"] --> B["Base Android<br/>22 nov · 11:56 UTC"]
    B --> C["Pantallas core<br/>22 nov · 14:31 UTC"]
    C --> D["Motor de avisos<br/>22 nov · 15:31 UTC"]
    D --> E["Merge Sprint 4 (0fbdd74)<br/>22 nov · 16:39 UTC"]
    E --> F["Auditorías, ES/EU/EN,<br/>Postgres y MVP Base"]
    classDef milestone fill:#e6f6f4,stroke:#147e79,color:#143b41;
    class A,B,C,D,E,F milestone;
```

---

## Ingeniería asistida por IA, arquitectura dirigida por un humano

Producir rápido solo suma si la base de código sigue siendo coherente, mantenible y publicable. Este repositorio refleja cómo coordino **múltiples agentes de IA en paralelo** manteniendo **arquitectura, alcance, integración y criterios de calidad bajo control humano**:

- **Lanes paralelos sin colisiones:** mientras un agente implementa una funcionalidad o refactor dentro de un **Git worktree aislado** en su *lane* (`apps/android/**` o cambios aditivos en `packages/**`), otro flujo avanza en paralelo en ADRs, especificaciones UX, paridad de contratos o auditorías de seguridad y publicación.
- **Guardrails explícitos en el repo:** todo trabajo sigue [`AGENTS.md`](AGENTS.md) (reglas de dominio no negociables, propiedad de lanes, modelo de configuración/tokens en 3 niveles, cero IDs internos opacos en UI) y [`docs/contributing/`](docs/contributing/README.md) (Conventional Commits, aislamiento en worktrees y aprobación humana antes de operaciones Git remotas o destructivas).
- **Verificación automática frente a confianza ciega:** las reglas compartidas se bloquean con fixtures reales de la API en `packages/contracts/` y tests de paridad TypeScript/Kotlin, respaldados por **304 tests automatizados**, Biome, Android Lint, GitHub Actions CI y scripts de verificación de publicación (`tools/play-store/`).

```mermaid
flowchart LR
    DEV["Ingeniero (Owner)<br/>Alcance, ADRs y puertas de release"]

    subgraph PARALLEL["Flujos paralelos asistidos por IA"]
        direction TB
        W1["Lane A · Git worktree aislado<br/>Implementación y tests unitarios"]
        W2["Lane B · Arquitectura y Diseño<br/>ADRs, diagramas, UX y guards de tokens"]
        W3["Lane C · Auditoría y Release<br/>Revisiones adversariales, privacidad y Play"]
    end

    DEV --> W1
    DEV --> W2
    DEV --> W3

    W1 --> REV["Revisión humana + Puertas automáticas<br/>AGENTS.md · Lint · 304 tests · paridad TS/Kotlin"]
    W2 --> REV
    W3 --> REV

    REV --> GATE{"¿Pasa todas las puertas?"}
    GATE -- "No" --> DEV
    GATE -- "Sí" --> INT["Commit limpio, docs al día y release"]
```

---

## Arquitectura de un vistazo

Un monorepo enfocado, un producto nativo en Android, **cero backend propio**.

```mermaid
flowchart TB
    EXT["API JSON de llegadas en vivo (Dbus)"]

    subgraph SHARED["Contratos y herramientas — Node.js / TypeScript"]
        CORE["@dbus/core<br/>dominio TS de referencia y test de contrato vivo"]
        CONTRACTS["@dbus/contracts<br/>Fixtures reales, design tokens y catálogo de paradas"]
        TOOLS["tools/catalog y tools/play-store<br/>Refresco de catálogo y guards de release"]
        TOOLS --> CONTRACTS
        CONTRACTS --> CORE
    end

    subgraph KT["Lane Android — Kotlin / Compose"]
        APP["Badator! UI<br/>Jetpack Compose + Material 3"]
        DOMAIN["Dominio Kotlin puro y<br/>motor FGS adaptativo"]
        ROOM["Room + SharedPreferences<br/>persistencia 100% local"]
        APP --> DOMAIN
        DOMAIN --> ROOM
    end

    EXT --> DOMAIN
    EXT -. "test de contrato" .-> CORE
    CONTRACTS -. "fusión en build y paridad" .-> DOMAIN
```

Android mantiene una capa de **dominio Kotlin puro preparada para KMP** (`domain/` sin dependencias de Android ni `java.time.*`) verificada contra los mismos fixtures reales de la API que `@dbus/core` y empaquetada desde el catálogo único en `packages/contracts/data/`.

### Mapa del repositorio

```text
apps/
  android/             Badator! — app nativa Kotlin + Jetpack Compose (Gradle)
packages/
  core/                @dbus/core — lógica de dominio compartida en TypeScript
  contracts/           @dbus/contracts — fixtures reales de API, esquemas, design tokens y catálogo de paradas (data/)
tools/
  catalog/             Generadores del catálogo de paradas (API Dbus + OSM) y refresco semanal
  play-store/          Scripts de verificación de privacidad, Data Safety, euskera y release
  repo/                Guard de identidad pública y rutas locales (activo en CI)
docs/
  03-architecture/     ADRs (incluido ADR 009: pivote a Android nativo)
  08-engineering-plan/ Plan técnico post-MVP (tokens, rendimiento, KMP/iOS)
  auditoria/           Auditorías adversariales y trazabilidad de publicación
  contributing/        Convenciones de commits, worktrees y seguridad Git
  privacy/             Políticas de privacidad publicadas en ES / EU / EN (GitHub Pages)
.github/
  ISSUE_TEMPLATE/      Formularios estructurados de bugs y feedback (ES / EU / EN)
  workflows/           ci.yml (Node), android.yml (Gradle), integration.yml
AGENTS.md              Guardrails de ingeniería y propiedad de lanes
```

---

## Decisiones técnicas y trade-offs

- **Android nativo frente a PWA y bot ([ADR 009](docs/03-architecture/adrs/009-android-nativo-mvp.md), [ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md), [ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md)):** se construyeron primero una PWA y un bot de Telegram y se archivaron conscientemente para no dividir foco; concentrarse en Kotlin + Compose permitió ciclo de vida fiable para avisos en segundo plano, persistencia offline y UX nativa sin operar un backend de pago ni Firebase.
- **Comportamiento real de la API frente a specs ideales:** los feeds públicos GTFS-RT `.pb` devolvían `403 AccessDenied`, por lo que Badator! y `@dbus/core` se integran de forma defensiva con el endpoint JSON vivo de Dbus — gestionando frescura de datos, origen (`tipo=1` GPS frente a horario) e identidad pública frente a IDs internos de línea (p. ej. línea pública `28` vs ID interno `32`).
- **Avisos puntuales adaptativos frente a sondeo agresivo:** eliges parada, línea y antelación → el Foreground Service adapta los intervalos (`30 s` / `60 s` / `120 s` y escalones ampliados desde `config.json`) → prioriza GPS sobre horario → avisa una vez (notificación o modo Alarma) y se limpia automáticamente (caducidad a 7 días). Los avisos recurrentes se descartaron explícitamente (2026-11-29).
- **Configuración en 3 niveles y design tokens en compilación:** los parámetros operativos viven en `assets/config.json` (preparado para override HTTPS opcional con lista blanca de hosts y cabeceras), mientras espaciados y animaciones se compilan desde `packages/contracts/design-tokens.json` a constantes Kotlin (`DesignTokens` / `MotionTokens`, blindados con `DesignTokensGuardTest`) — cero parseo JSON en runtime, `@Preview` intacto y respeto estricto a `ANIMATOR_DURATION_SCALE`.
- **Privacidad y operabilidad desde el diseño:** cero analítica, cero anuncios, cero trackers, `android:allowBackup="false"`, ubicación efímera en memoria solo bajo demanda y guard de identidad pública en CI.

---

## Verificación y puesta en marcha

### Requisitos

- **Node.js 22+** y **pnpm** (paquetes compartidos y herramientas del catálogo)
- **JDK 17** y **Android SDK** (app Android; ver [`apps/android/README.md`](apps/android/README.md))

### Verificar workspaces TypeScript (lint + typecheck + guard de identidad + 55 tests)

```bash
pnpm install --frozen-lockfile
pnpm run verify:offline
pnpm run build:ci
```

### Verificar y compilar Android (Android Lint + 249 tests JVM debug / 190 release + APK)

```bash
cd apps/android
./gradlew check assembleDebug
```

> El bot de Telegram está archivado (ADR 010). Su código vive en el tag `archive/bot-2026-11-29`; el ADR explica cómo recuperarlo.

---

## Feedback y Roadmap

Estamos en **prueba cerrada de Google Play (`alpha`, `v1.2.0`)** recogiendo feedback de uso real en el día a día de Donostia para guiar los siguientes hitos. Hoja de ruta completa en [`docs/08-engineering-plan/ROADMAP.md`](docs/08-engineering-plan/ROADMAP.md).

### Comparte tu feedback (ES / EU / EN bienvenidos)

- **¿Encontraste un fallo o un comportamiento extraño en llegadas/avisos?** [Abrir reporte de error](https://github.com/IkerGoni/bus-dbus/issues/new?template=bug_report.yml)
- **¿Tienes feedback de uso o una idea de mejora?** [Enviar feedback o sugerencia](https://github.com/IkerGoni/bus-dbus/issues/new?template=feedback.yml)
- **Contacto directo:** `dev.mail.igoni@gmail.com`

### Roadmap

- **M1 — `Badator!` en producción (Google Play)**
  - Completar la prueba cerrada (`alpha`: 12 testers × 14 días), revisión nativa de euskera de la ficha y verificación en dispositivo real de políticas de privacidad y modo Alarma.
- **M2 — `v1.3` «Fiable»**
  - Robustez y mantenibilidad Android (limpieza P7/P8 de `AppContainer`, recomposición y lógica en UI, partir composables de más de 500 líneas, Baseline Profile y medición de arranque en frío y tamaño del APK).
- **M3 — `v1.4` (guiada por uso)**
  - Widget de parada favorita en pantalla de inicio, app shortcuts y mejoras priorizadas a partir del uso real en Google Play.
- **Fuera de alcance / en espera**
  - Avisos recurrentes (`SPRINT-7`) descartados (solo avisos de un solo uso). KMP + iOS nativo (`SPRINT-8`) en espera de datos de uso real en producción de Google Play.

---

## Estado, limitaciones y dependencias externas

- **Fuente de datos externa:** Badator! depende del endpoint JSON público no oficial de Dbus (`app.dbus.eus`, HTTP cleartext acotado únicamente a ese host en `network_security_config.xml`). La disponibilidad y el esquema dependen del operador.
- **Notificaciones en Android:** la puntualidad de los avisos está sujeta a las optimizaciones de batería del fabricante, permisos de notificación y conectividad.
- **Productos archivados:** el bot de Telegram ([ADR 010](docs/03-architecture/adrs/010-archivo-bot-telegram.md), tag `archive/bot-2026-11-29`) y la PWA ([ADR 011](docs/03-architecture/adrs/011-archivo-pwa.md), tag `archive/pwa-2026-11-29`) se conservan archivados en el historial de Git.

---

## Privacidad, Google Play y Licencia

- **Autor / Soporte:** **Iker Goñi Cuesta (Dev Igoni)** · `dev.mail.igoni@gmail.com`
- **Políticas de privacidad (Badator!):**
  - [Español](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-es.html) · [Euskara](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-eu.html) · [English](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-en.html)
- **Licencia:** el código original del repositorio se distribuye bajo [Licencia MIT](LICENSE). La tipografía empaquetada en `apps/android/licenses/` mantiene su licencia SIL Open Font License 1.1. Las coordenadas de paradas usan datos de OpenStreetMap (`© OpenStreetMap contributors, ODbL`). Las marcas de Dbus y los datos de transporte en vivo pertenecen a sus respectivos titulares.
- **Más documentación:** [`AGENTS.md`](AGENTS.md) · [`docs/README.md`](docs/README.md) · [`docs/contributing/`](docs/contributing/README.md) · [`README.md` (English)](README.md)
