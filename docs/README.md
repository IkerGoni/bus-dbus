# Índice de documentación — bus-dbus

Qué doc mirar para cada cosa. Si un doc contradice a
[`AGENTS.md`](../AGENTS.md), manda `AGENTS.md`. Revisado el 2026-11-30.

## Por pregunta

| Necesito… | Mira |
|---|---|
| Reglas del repo, verificación y despliegue | [`AGENTS.md`](../AGENTS.md) · [`apps/android/AGENTS.md`](../apps/android/AGENTS.md) |
| Convenciones Git | [`contributing/README.md`](contributing/README.md) |
| Importar y continuar el desarrollo en servidor RS (Linux) | [`contributing/04-migracion-servidor-rs.md`](contributing/04-migracion-servidor-rs.md) |
| Superficie congelada de `@dbus/core` y semántica de avisos | [`packages/core/API.md`](../packages/core/API.md) · [`packages/contracts/alert-semantics.md`](../packages/contracts/alert-semantics.md) |
| Catálogo único de paradas (regenerar, refresco semanal) | [`AGENTS.md`](../AGENTS.md) § «Catálogo y `tools/catalog/`» · [`tools/catalog/`](../tools/catalog/) |
| Qué se hizo, qué falta y decisiones tomadas | [`ESTADO.md`](../ESTADO.md) |
| Roadmap vigente (M1 producción, M2 `v1.3` «Fiable», M3 `v1.4` «Crecimiento y confianza») | [`08-engineering-plan/ROADMAP.md`](08-engineering-plan/ROADMAP.md) |
| Milestone `v1.4`: alcance, sprints, aceptación, dependencias y métricas | [M3 · Crecimiento y confianza](08-engineering-plan/M3-v1.4-crecimiento-y-confianza.md) |
| Sprint en curso: experiencia de aviso única y limpieza visual (`v1.3`) | [`08-engineering-plan/sprints/SPRINT-9-v1.3-ux-avisos-y-limpieza.md`](08-engineering-plan/sprints/SPRINT-9-v1.3-ux-avisos-y-limpieza.md) |
| Plan técnico post-MVP (tokens, motion, KMP/iOS en espera, Sprint 7 descartado) | [`08-engineering-plan/README.md`](08-engineering-plan/README.md) |
| Visión, arquitectura, descarga MVP Base y feedback (EN / ES) | [`README.md`](../README.md) · [`README.es.md`](../README.es.md) |
| Por qué Android nativo y sin backend | [ADR 009](03-architecture/adrs/009-android-nativo-mvp.md) |
| Por qué se archivó el bot de Telegram y cómo resucitarlo | [ADR 010](03-architecture/adrs/010-archivo-bot-telegram.md) |
| Por qué se archivó la PWA y cómo resucitarla | [ADR 011](03-architecture/adrs/011-archivo-pwa.md) |
| Plan y resultado de los sprints Android | [`07-android-mvp/SPRINTS.md`](07-android-mvp/SPRINTS.md) |
| Prompt del próximo sprint (5, publicación) | [`07-android-mvp/prompts/SPRINT-5.md`](07-android-mvp/prompts/SPRINT-5.md) |
| Prompt de auditoría adversarial del Sprint 5 / MVP | [`07-android-mvp/prompts/AUDIT-SPRINT-5.md`](07-android-mvp/prompts/AUDIT-SPRINT-5.md) |
| Resultado de esa auditoría (veredicto y hallazgos A5-NN) | [`auditoria/2026-11-sprint5-adversarial.md`](auditoria/2026-11-sprint5-adversarial.md) |
| Plan y estado de la remediación de A5-NN | [`auditoria/2026-11-sprint5-remediacion.md`](auditoria/2026-11-sprint5-remediacion.md) |
| Resumen final de esa remediación | [`auditoria/2026-11-sprint5-remediacion-final.md`](auditoria/2026-11-sprint5-remediacion-final.md) |
| Cierre de remediación de auditoría Android v1.3 (`M1`–`n2`) | [`auditoria/2026-11-v13-remediacion.md`](auditoria/2026-11-v13-remediacion.md) |
| Reauditoría de publicación (GitHub y Play, hallazgos y pasos pendientes) | [`auditoria/2026-11-reauditoria-publicacion.md`](auditoria/2026-11-reauditoria-publicacion.md) |
| Resultado de la auditoría visual y UX externa de `v1.3` (hallazgos y backlog indexado) | [`auditoria/2026-12-auditoria-visual-ux.md`](auditoria/2026-12-auditoria-visual-ux.md) |
| Prompt para la auditoría externa del plan de publicación | [`07-android-mvp/prompts/AUDIT-PUBLICACION-PLAN.md`](07-android-mvp/prompts/AUDIT-PUBLICACION-PLAN.md) |
| Prompt de ejecución controlada de publicación (paquete Play + GitHub + Pages) | [`07-android-mvp/prompts/EJECUCION-PUBLICACION.md`](07-android-mvp/prompts/EJECUCION-PUBLICACION.md) |
| Estado consolidado de publicación y traspaso entre sesiones/agentes | [`auditoria/2026-11-estado-publicacion.md`](auditoria/2026-11-estado-publicacion.md) |
| Automatizar compilación y subida de releases Android a Google Play (`gplay`) | [`play-console/gplay-release-automation.md`](play-console/gplay-release-automation.md) |
| Textos de ficha y notas de Badator! 1.3.1 (ES/EU/EN) | [`play-console/ficha-badator-1.3.1.json`](play-console/ficha-badator-1.3.1.json) |
| Por qué Data Safety declara «sin recogida» | [`play-console/data-safety-decision.md`](play-console/data-safety-decision.md) |
| Reglas duras para implementar Android | [`07-android-mvp/docs/00-agent-guardrails.md`](07-android-mvp/docs/00-agent-guardrails.md) |
| Modelos, estados de aviso y matching | [`07-android-mvp/docs/02-domain-contracts.md`](07-android-mvp/docs/02-domain-contracts.md) |
| Spec de pantallas A01–A08 | [`07-android-mvp/docs/03-android-screens.md`](07-android-mvp/docs/03-android-screens.md) |
| Motor de avisos, permisos y red | [`07-android-mvp/docs/04-android-platform.md`](07-android-mvp/docs/04-android-platform.md) |
| Colores, tipografía y componentes | [`07-android-mvp/design-system/DESIGN.md`](07-android-mvp/design-system/DESIGN.md) |
| Rediseño visual, UX y motion (`v1`–`v4`) y auditoría | [`design/DESIGN_MANIFESTO.md`](design/DESIGN_MANIFESTO.md) · [`design/AUDIT_REPORT.md`](design/AUDIT_REPORT.md) |
| Toolchain, versiones y datos de la app | [`apps/android/README.md`](../apps/android/README.md) |
| Probar la app en un dispositivo Android físico (alcance y firma `debug`/Play) | [`apps/android/README.md`](../apps/android/README.md) § «Pruebas en dispositivo físico» |
| Endpoints de Dbus y riesgo de corte | [`06-api-externa/01-endpoints-y-riesgo.md`](06-api-externa/01-endpoints-y-riesgo.md) |
| Fixtures reales de la API | [`packages/contracts/fixtures/README.md`](../packages/contracts/fixtures/README.md) |

## Vigentes

| Doc | Qué cuenta |
|---|---|
| [`06-api-externa/`](06-api-externa/README.md) | API de Dbus |
| [`07-android-mvp/README.md`](07-android-mvp/README.md) | Paquete de spec Android y orden de lectura |
| [`07-android-mvp/docs/01-inventario-pantallas-mvp.md`](07-android-mvp/docs/01-inventario-pantallas-mvp.md) | Mapa de pantallas y flujos Android |
| [`07-android-mvp/docs/05-migration-from-brechas.md`](07-android-mvp/docs/05-migration-from-brechas.md) | Brechas B1–B16 y en qué sprint se cerraron |
| [`08-engineering-plan/ROADMAP.md`](08-engineering-plan/ROADMAP.md) | Hoja de ruta vigente (M1–M3) |
| ADR 009, ADR 010, ADR 011 y los docs de la tabla anterior | — |

## Históricos (no se actualizan)

Llevan arriba una línea «Histórico: ver …» con el doc vigente, salvo los
prompts ejecutados, que se conservan tal cual.

| Doc | Sustituido por |
|---|---|
| ADR [001](03-architecture/adrs/001-frontend-stack.md)–[008](03-architecture/adrs/008-risk-mitigations.md) | ADR 009 y `06-api-externa/` |
| [`04-planning/`](04-planning/milestones.md) (hitos, alcance, métricas, stack de la PWA) | `07-android-mvp/SPRINTS.md` y ADR 009 |
| [`plan/repo-split.md`](plan/repo-split.md), [`plan/ui-audit.md`](plan/ui-audit.md) | `AGENTS.md`, `07-android-mvp/` |
| [`05-ui/`](05-ui/README.md) (índice, [`01-inventario-pantallas.md`](05-ui/01-inventario-pantallas.md), [`02-bot-telegram.md`](05-ui/02-bot-telegram.md), [`03-pwa.md`](05-ui/03-pwa.md), [`04-brechas.md`](05-ui/04-brechas.md), `wireframes/`) | Bot archivado (ADR 010, tag `archive/bot-2026-11-29`); PWA archivada (ADR 011, tag `archive/pwa-2026-11-29`); brechas → `07-android-mvp/docs/05-migration-from-brechas.md` |
| `07-android-mvp/prompts/SPRINT-1.md` … `SPRINT-4.md` | Prompts ejecutados; resultado en `SPRINTS.md` |
| [`07-android-mvp/prompts/WIREFRAMES.md`](07-android-mvp/prompts/WIREFRAMES.md) | Prompt ejecutado; resultado en `07-android-mvp/wireframes/` |
| [`07-android-mvp/prompts/PROMPT-IMPLEMENTACION.md`](07-android-mvp/prompts/PROMPT-IMPLEMENTACION.md), [`STITCH-REMAINING-SCREENS-PROMPTS.md`](07-android-mvp/prompts/STITCH-REMAINING-SCREENS-PROMPTS.md) | `SPRINTS.md`, `03-android-screens.md` |

`docs/auditoria/` es de la sesión de auditoría de arquitectura.
