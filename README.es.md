# Bus Donostia · Badator!

Encuentra tu parada, consulta cuándo llega el bus y prepara un aviso para saber cuándo salir. Badator! es una app independiente de código abierto para Donostia / San Sebastián, sin vinculación oficial con Dbus. Funciona en Android 8.0 o posterior y está disponible en euskera, español e inglés.

[English](README.md) · [Cómo usar Badator!](#cómo-usar-badator) · [Compilar desde el código fuente](#compilar-desde-el-código-fuente) · [Contribuir](#contribuir)

**Google Play** es el canal de distribución previsto. El proyecto documenta la v1.2.0 en **prueba cerrada (alpha)** para las personas inscritas. La siguiente iteración de Android está pendiente de publicación.

**APK histórico.** La [versión v1.1.0 de GitHub Releases](https://github.com/IkerGoni/bus-dbus/releases/tag/v1.1.0) se conserva como referencia. Si instalaste ese APK, desinstálalo antes de pasarte a Google Play porque las firmas son distintas. Al desinstalarlo se borran los favoritos y avisos guardados en el móvil.

## Cómo usar Badator!

<p>
  <a href="docs/readme/nearby-stops.png"><img src="docs/readme/nearby-stops.png" width="192" alt="Pantalla de paradas con buscador, estrellas de favoritos y tiempos a pie a las paradas cercanas"></a>
  <a href="docs/readme/stop-detail.png"><img src="docs/readme/stop-detail.png" width="192" alt="Detalle de Boulevard 19 con la próxima llegada de la línea 16 hacia Igeldo y un botón para crear un aviso"></a>
</p>

**Encuentra tu parada y consulta las llegadas.** Busca paradas y líneas sin conexión en el catálogo de la app o usa tu ubicación para ver qué paradas tienes cerca. Guarda tus paradas y líneas habituales. La app consulta las llegadas de Dbus por internet y distingue las estimaciones GPS en directo de las horas programadas.

<p>
  <a href="docs/readme/new-alert.png"><img src="docs/readme/new-alert.png" width="192" alt="Formulario de nuevo aviso en Boulevard 19 con cinco minutos de antelación seleccionados"></a>
  <a href="docs/readme/my-alerts.png"><img src="docs/readme/my-alerts.png" width="192" alt="Pantalla de avisos con uno activo para la línea 16 y controles para editarlo, borrarlo o pausarlo"></a>
</p>

**Prepara un aviso de llegada.** Elige la parada, la línea y con cuántos minutos de antelación quieres que te avise. Cada aviso se dispara una sola vez y caduca a los siete días si sigue pendiente. Puedes elegir una notificación o el modo Alarma. Los permisos de notificación de Android, las restricciones de batería y la conexión pueden afectar a la entrega, así que las alarmas en segundo plano no están garantizadas.

Los favoritos y avisos se guardan en el móvil. Dar acceso a tu ubicación es opcional y la app solo la usa en el dispositivo. Políticas de privacidad en [Español](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-es.html), [Euskara](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-eu.html) e [English](https://ikergoni.github.io/bus-dbus/privacy/privacy-policy-en.html).

## Compilar desde el código fuente

Configura JDK 17 y el SDK de Android según la [guía de compilación](apps/android/README.md). Desde la raíz del repositorio, compila un APK de depuración con Gradle.

```bash
cd apps/android
./gradlew assembleDebug
```

Instala `app/build/outputs/apk/debug/app-debug.apk` en un móvil Android o un emulador.

## Contribuir

Si algo falla, [abre un informe de error](https://github.com/IkerGoni/bus-dbus/issues/new?template=bug_report.yml). También puedes [compartir sugerencias](https://github.com/IkerGoni/bus-dbus/issues/new?template=feedback.yml). Para cambios de código, consulta la [guía de contribución](docs/contributing/README.md) y las [reglas del repositorio](AGENTS.md). El trabajo con IA se organiza en worktrees aislados de Git y el responsable del proyecto decide sobre la arquitectura, la integración y las publicaciones.

Badator! está hecha con Kotlin y Jetpack Compose. El seguimiento de las llegadas se hace en el móvil, sin servidor propio. Las pruebas de Kotlin y TypeScript usan los mismos [datos capturados de la API de Dbus](packages/contracts/fixtures/README.md) para comprobar las [reglas de los avisos](packages/contracts/alert-semantics.md).

- La [CI de Android](.github/workflows/android.yml) usa Gradle para ejecutar Android Lint y las pruebas JVM y Robolectric, y para compilar un APK de depuración.
- La [CI de los paquetes compartidos](.github/workflows/ci.yml) usa Node.js y pnpm para el lint, la comprobación de tipos e identidad pública, las pruebas y la compilación. Ejecuta `pnpm run verify:offline` desde la raíz tras instalar las dependencias con Node.js 22+ y pnpm.

[Decisión de arquitectura](docs/03-architecture/adrs/009-android-nativo-mvp.md) · [Documentación del proyecto](docs/README.md) · [Hoja de ruta](docs/08-engineering-plan/ROADMAP.md)

Código fuente de Iker Goñi Cuesta, con [licencia MIT](LICENSE). Coordenadas de las paradas © colaboradores de OpenStreetMap (ODbL).
