plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

/**
 * Catálogo offline (ADR 009): fusiona el índice de descubrimiento con las
 * coordenadas OSM en `assets/catalog.json` en cada build. El generado no se
 * commitea ni se edita; la fuente es `packages/contracts/data/` (regenerar
 * con `node tools/catalog/build-catalog.mjs`).
 */
@CacheableTask
abstract class MergeCatalogTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val catalogFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val coordinatesFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun merge() {
        @Suppress("UNCHECKED_CAST")
        fun read(f: RegularFileProperty) =
            groovy.json.JsonSlurper().parse(f.get().asFile, "UTF-8") as Map<String, Any?>

        val catalog = read(catalogFile)
        val coords = read(coordinatesFile)
        @Suppress("UNCHECKED_CAST")
        val points = (coords["stops"] as List<Map<String, Any?>>).associateBy { it["cod"] as String }
        @Suppress("UNCHECKED_CAST")
        val stops = (catalog["stops"] as List<Map<String, Any?>>).map { stop ->
            // Coordenadas solo para paradas del catálogo; nunca se inventan paradas nuevas.
            val point = points[stop["cod"]] ?: return@map stop
            stop + mapOf("lat" to point["lat"], "lon" to point["lon"])
        }
        val merged = linkedMapOf(
            "schemaVersion" to 1,
            "generatedAt" to catalog["generatedAt"],
            "source" to catalog["source"],
            "attribution" to catalog["attribution"],
            "coordinates" to mapOf(
                "generatedAt" to coords["generatedAt"],
                "source" to coords["source"],
                "attribution" to coords["attribution"],
            ),
            "lines" to catalog["lines"],
            "itineraries" to catalog["itineraries"],
            "stops" to stops,
        )
        val out = outputDir.get().asFile.resolve("catalog.json")
        out.parentFile.mkdirs()
        out.writeText(groovy.json.JsonOutput.toJson(merged), Charsets.UTF_8)
    }
}

@CacheableTask
abstract class GenerateDesignTokensTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val tokensFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        @Suppress("UNCHECKED_CAST")
        val root = groovy.json.JsonSlurper().parse(tokensFile.get().asFile, "UTF-8") as Map<String, Any?>

        @Suppress("UNCHECKED_CAST")
        fun section(parent: Map<String, Any?>, key: String): Map<String, Any?> =
            parent[key] as Map<String, Any?>

        fun intVal(map: Map<String, Any?>, key: String): Int =
            (map[key] as Number).toInt()

        fun floatLiteral(map: Map<String, Any?>, key: String): String =
            "${(map[key] as Number).toDouble()}f"

        val motion = section(root, "motion")
        val nav = section(motion, "navigation")
        val trans = section(motion, "transitions")
        val micro = section(motion, "microInteractions")
        val pulse = section(motion, "livePulse")
        val stagger = section(motion, "stagger")
        val celebration = section(motion, "celebration")
        val seasonal = section(motion, "seasonal")
        val scrim = section(motion, "statusBarScrim")

        val style = section(root, "style")
        val opacity = section(style, "opacity")
        val layout = section(style, "layout")
        val spacing = section(style, "spacingDp")
        val radius = section(style, "cornerRadiusDp")
        val comps = section(style, "componentsDp")
        val typography = section(style, "typographySp")
        val alpha = section(style, "alpha")

        // Validación defensiva: el build falla con el nombre exacto de la clave, no con un NPE opaco.
        fun fail(message: String): Nothing = throw GradleException("design-tokens.json: $message")

        fun requireKeys(section: Map<String, Any?>, path: String, vararg keys: String) {
            keys.forEach { key ->
                if (!section.containsKey(key)) fail("falta la clave '$path.$key'")
            }
        }

        requireKeys(motion, "motion", "maxBlockingDurationMs")
        requireKeys(
            nav, "motion.navigation",
            "bottomTabFadeInMs", "bottomTabFadeOutMs", "detailSlideInMs", "detailFadeInMs",
            "detailSlideOutMs", "detailFadeOutMs", "detailSlideFraction", "detailPushFraction",
            "detailParallaxFraction", "detailExitScale",
        )
        requireKeys(
            trans, "motion.transitions",
            "arrivalsStateFadeInMs", "arrivalsStateFadeOutMs", "arrivalsStateSlideFraction",
            "minutesSlideInMs", "minutesSlideOutMs", "searchClearButtonMs", "infoBannerMs",
            "lineDirectionCrossfadeMs", "wizardStepSlideMs", "dockVisibilityMs",
        )
        requireKeys(
            micro, "motion.microInteractions",
            "pressScaleFactor", "favoriteStarMinScale", "favoriteStarPeakScale", "favoriteStarRotationDeg",
            "springNoBounceDamping", "springMediumBounceDamping", "springMediumStiffness",
            "searchClearScaleFactor", "chipIndicatorStartScale",
            "accordionSpringStiffness", "accordionChevronDamping", "accordionChevronRotationDeg",
        )
        requireKeys(
            pulse, "motion.livePulse",
            "durationMs", "shimmerDurationMs", "minAlpha", "maxAlpha",
            "radarMinScale", "radarMaxScale", "radarMaxAlpha",
        )
        requireKeys(stagger, "motion.stagger", "itemDelayMs", "maxAnimatedIndex")
        requireKeys(celebration, "motion.celebration", "particlesDurationMs")
        requireKeys(
            seasonal, "motion.seasonal",
            "burstDurationMs", "verticalTravelFraction", "driftPrimaryFraction", "driftSecondaryFraction",
            "horizontalInsetFraction", "startYMinFraction", "startYSpreadFraction", "particleMaxAlpha",
            "particleMinRadiusScale", "particleMaxRadiusScale", "envelopeMidpointFraction",
        )
        requireKeys(
            scrim, "motion.statusBarScrim",
            "statusBarScrimHeightMultiplier", "statusBarScrimTopAlpha", "statusBarScrimMidAlpha",
        )
        requireKeys(opacity, "style.opacity", "chromeHeaderTrailingAlpha", "stickyHeaderAlpha", "modalScrimAlpha", "lineBadgeBorderAlpha")
        requireKeys(layout, "style.layout", "stopPickerHeightFraction")
        requireKeys(spacing, "style.spacingDp", "xxs", "xs", "sm", "md", "lg", "xl", "xxl")
        requireKeys(radius, "style.cornerRadiusDp", "chip", "banner", "card", "hero", "dock", "pill")
        requireKeys(
            comps, "style.componentsDp",
            "timelineTerminalNode", "timelineIntermediateNode", "liveSignalDot", "arrivalLiveDot", "lineBadgeMinWidth",
            "lineBadgeSize", "lineBadgeLarge", "chipVisualHeight", "touchTargetMin", "headerMinHeight",
            "stopDiagnosticHeight", "skeletonRowHeight", "heroSkeletonHeight", "alertSkeletonHeight",
            "iconSmall", "iconMedium", "iconDefault", "iconLarge", "lineBadgeChipSize",
            "progressIndicatorSize", "progressIndicatorStroke",
            "arrivalRowMinHeight", "arrivalDividerInset", "stateMessageVerticalPadding",
            "floatingDockHeight", "bottomDockClearance", "accentRailWidth", "illustrationSize",
            "timelineColumnWidth", "timelineStroke",
        )
        requireKeys(
            typography, "style.typographySp",
            "lineBadgeLarge", "lineBadgeRegular", "lineBadgeCompact",
        )
        requireKeys(alpha, "style.alpha", "headerWashAlpha")

        val maxBlockingMs = intVal(motion, "maxBlockingDurationMs")

        fun validate(prefix: String, value: Any?) {
            when (value) {
                is Map<*, *> -> value.forEach { (key, nested) -> validate("$prefix.$key", nested) }
                is Number -> {
                    val path = prefix
                    val number = value.toFloat()
                    // Duraciones bloqueantes: se excluyen pulso vivo, partículas y estacional (no bloquean).
                    if (path.endsWith("Ms") && path != "motion.maxBlockingDurationMs" &&
                        !path.startsWith("motion.livePulse.") && !path.startsWith("motion.celebration.") &&
                        !path.startsWith("motion.seasonal.")
                    ) {
                        if (value.toInt() > maxBlockingMs) {
                            fail("'$path' = ${value.toInt()} ms supera maxBlockingDurationMs ($maxBlockingMs)")
                        }
                    }
                    if ((path.endsWith("Alpha") || path.endsWith("Fraction") || path.startsWith("style.layout.")) && (number < 0f || number > 1f)) {
                        fail("'$path' debe estar en [0,1]")
                    }
                    if ((path.endsWith("Scale") || path.endsWith("ScaleFactor") || path.endsWith("Multiplier") || path.startsWith("style.typographySp.")) && number <= 0f) {
                        fail("'$path' debe ser > 0")
                    }
                }
                else -> {}
            }
        }
        validate("motion", motion)
        validate("style", style)

        val maxAnimatedIndex = intVal(stagger, "maxAnimatedIndex")
        val itemDelayMs = intVal(stagger, "itemDelayMs")
        if (maxAnimatedIndex < 0) fail("'motion.stagger.maxAnimatedIndex' no puede ser negativo")
        if (itemDelayMs * maxAnimatedIndex > maxBlockingMs) {
            fail(
                "'motion.stagger.itemDelayMs * maxAnimatedIndex' = ${itemDelayMs * maxAnimatedIndex} ms " +
                    "supera maxBlockingDurationMs ($maxBlockingMs)",
            )
        }

        val pkgDir = outputDir.get().asFile.resolve("eus/busdonostia/app/ui/theme")
        pkgDir.mkdirs()

        val motionKt = """
            package eus.busdonostia.app.ui.theme

            object MotionTokens {
                const val MAX_BLOCKING_DURATION_MS = ${intVal(motion, "maxBlockingDurationMs")}

                object Navigation {
                    const val BOTTOM_TAB_FADE_IN_MS = ${intVal(nav, "bottomTabFadeInMs")}
                    const val BOTTOM_TAB_FADE_OUT_MS = ${intVal(nav, "bottomTabFadeOutMs")}
                    const val DETAIL_SLIDE_IN_MS = ${intVal(nav, "detailSlideInMs")}
                    const val DETAIL_FADE_IN_MS = ${intVal(nav, "detailFadeInMs")}
                    const val DETAIL_SLIDE_OUT_MS = ${intVal(nav, "detailSlideOutMs")}
                    const val DETAIL_FADE_OUT_MS = ${intVal(nav, "detailFadeOutMs")}
                    const val DETAIL_SLIDE_FRACTION = ${floatLiteral(nav, "detailSlideFraction")}
                    const val DETAIL_PUSH_FRACTION = ${floatLiteral(nav, "detailPushFraction")}
                    const val DETAIL_PARALLAX_FRACTION = ${floatLiteral(nav, "detailParallaxFraction")}
                    const val DETAIL_EXIT_SCALE = ${floatLiteral(nav, "detailExitScale")}
                }

                object Transitions {
                    const val ARRIVALS_STATE_FADE_IN_MS = ${intVal(trans, "arrivalsStateFadeInMs")}
                    const val ARRIVALS_STATE_FADE_OUT_MS = ${intVal(trans, "arrivalsStateFadeOutMs")}
                    const val ARRIVALS_STATE_SLIDE_FRACTION = ${floatLiteral(trans, "arrivalsStateSlideFraction")}
                    const val MINUTES_SLIDE_IN_MS = ${intVal(trans, "minutesSlideInMs")}
                    const val MINUTES_SLIDE_OUT_MS = ${intVal(trans, "minutesSlideOutMs")}
                    const val SEARCH_CLEAR_BUTTON_MS = ${intVal(trans, "searchClearButtonMs")}
                    const val INFO_BANNER_MS = ${intVal(trans, "infoBannerMs")}
                    const val LINE_DIRECTION_CROSSFADE_MS = ${intVal(trans, "lineDirectionCrossfadeMs")}
                    const val WIZARD_STEP_SLIDE_MS = ${intVal(trans, "wizardStepSlideMs")}
                    const val DOCK_VISIBILITY_MS = ${intVal(trans, "dockVisibilityMs")}
                }

                object MicroInteractions {
                    const val PRESS_SCALE_FACTOR = ${floatLiteral(micro, "pressScaleFactor")}
                    const val FAVORITE_STAR_MIN_SCALE = ${floatLiteral(micro, "favoriteStarMinScale")}
                    const val FAVORITE_STAR_PEAK_SCALE = ${floatLiteral(micro, "favoriteStarPeakScale")}
                    const val FAVORITE_STAR_ROTATION_DEG = ${floatLiteral(micro, "favoriteStarRotationDeg")}
                    const val SPRING_NO_BOUNCE_DAMPING = ${floatLiteral(micro, "springNoBounceDamping")}
                    const val SPRING_MEDIUM_BOUNCE_DAMPING = ${floatLiteral(micro, "springMediumBounceDamping")}
                    const val SPRING_MEDIUM_STIFFNESS = ${floatLiteral(micro, "springMediumStiffness")}
                    const val ACCORDION_SPRING_STIFFNESS = ${floatLiteral(micro, "accordionSpringStiffness")}
                    const val ACCORDION_CHEVRON_DAMPING = ${floatLiteral(micro, "accordionChevronDamping")}
                    const val ACCORDION_CHEVRON_ROTATION_DEG = ${floatLiteral(micro, "accordionChevronRotationDeg")}
                    const val SEARCH_CLEAR_SCALE_FACTOR = ${floatLiteral(micro, "searchClearScaleFactor")}
                    const val CHIP_INDICATOR_START_SCALE = ${floatLiteral(micro, "chipIndicatorStartScale")}
                }

                object LivePulse {
                    const val DURATION_MS = ${intVal(pulse, "durationMs")}
                    const val SHIMMER_DURATION_MS = ${intVal(pulse, "shimmerDurationMs")}
                    const val MIN_ALPHA = ${floatLiteral(pulse, "minAlpha")}
                    const val MAX_ALPHA = ${floatLiteral(pulse, "maxAlpha")}
                    const val RADAR_MIN_SCALE = ${floatLiteral(pulse, "radarMinScale")}
                    const val RADAR_MAX_SCALE = ${floatLiteral(pulse, "radarMaxScale")}
                    const val RADAR_MAX_ALPHA = ${floatLiteral(pulse, "radarMaxAlpha")}
                }

                object Stagger {
                    const val ITEM_DELAY_MS = ${intVal(stagger, "itemDelayMs")}
                    const val MAX_ANIMATED_INDEX = ${intVal(stagger, "maxAnimatedIndex")}
                }

                object Celebration {
                    const val PARTICLES_DURATION_MS = ${intVal(celebration, "particlesDurationMs")}
                }

                object Seasonal {
                    const val BURST_DURATION_MS = ${intVal(seasonal, "burstDurationMs")}
                    const val VERTICAL_TRAVEL_FRACTION = ${floatLiteral(seasonal, "verticalTravelFraction")}
                    const val DRIFT_PRIMARY_FRACTION = ${floatLiteral(seasonal, "driftPrimaryFraction")}
                    const val DRIFT_SECONDARY_FRACTION = ${floatLiteral(seasonal, "driftSecondaryFraction")}
                    const val HORIZONTAL_INSET_FRACTION = ${floatLiteral(seasonal, "horizontalInsetFraction")}
                    const val START_Y_MIN_FRACTION = ${floatLiteral(seasonal, "startYMinFraction")}
                    const val START_Y_SPREAD_FRACTION = ${floatLiteral(seasonal, "startYSpreadFraction")}
                    const val PARTICLE_MAX_ALPHA = ${floatLiteral(seasonal, "particleMaxAlpha")}
                    const val PARTICLE_MIN_RADIUS_SCALE = ${floatLiteral(seasonal, "particleMinRadiusScale")}
                    const val PARTICLE_MAX_RADIUS_SCALE = ${floatLiteral(seasonal, "particleMaxRadiusScale")}
                    const val ENVELOPE_MIDPOINT_FRACTION = ${floatLiteral(seasonal, "envelopeMidpointFraction")}
                }

                object StatusBarScrim {
                    const val HEIGHT_MULTIPLIER = ${floatLiteral(scrim, "statusBarScrimHeightMultiplier")}
                    const val TOP_ALPHA = ${floatLiteral(scrim, "statusBarScrimTopAlpha")}
                    const val MID_ALPHA = ${floatLiteral(scrim, "statusBarScrimMidAlpha")}
                }

                data class ResolvedMotionTokens(
                    val bottomTabFadeInMs: Int,
                    val bottomTabFadeOutMs: Int,
                    val detailSlideInMs: Int,
                    val detailFadeInMs: Int,
                    val detailSlideOutMs: Int,
                    val detailFadeOutMs: Int,
                    val detailSlideFraction: Float,
                    val detailPushFraction: Float,
                    val detailParallaxFraction: Float,
                    val detailExitScale: Float,
                    val arrivalsStateFadeInMs: Int,
                    val arrivalsStateFadeOutMs: Int,
                    val arrivalsStateSlideFraction: Float,
                    val minutesSlideInMs: Int,
                    val minutesSlideOutMs: Int,
                    val searchClearButtonMs: Int,
                    val infoBannerMs: Int,
                    val lineDirectionCrossfadeMs: Int,
                    val wizardStepSlideMs: Int,
                    val dockVisibilityMs: Int,
                    val pressScaleFactor: Float,
                    val favoriteStarMinScale: Float,
                    val favoriteStarPeakScale: Float,
                    val favoriteStarRotationDeg: Float,
                    val springNoBounceDamping: Float,
                    val springMediumBounceDamping: Float,
                    val springMediumStiffness: Float,
                    val accordionSpringStiffness: Float,
                    val accordionChevronDamping: Float,
                    val accordionChevronRotationDeg: Float,
                    val searchClearScaleFactor: Float,
                    val chipIndicatorStartScale: Float,
                    val livePulseDurationMs: Int,
                    val livePulseShimmerDurationMs: Int,
                    val livePulseMinAlpha: Float,
                    val livePulseMaxAlpha: Float,
                    val livePulseRadarMinScale: Float,
                    val livePulseRadarMaxScale: Float,
                    val livePulseRadarMaxAlpha: Float,
                    val staggerItemDelayMs: Int,
                    val staggerMaxAnimatedIndex: Int,
                    val particlesDurationMs: Int,
                    val seasonalBurstDurationMs: Int,
                    val seasonalVerticalTravelFraction: Float,
                    val seasonalDriftPrimaryFraction: Float,
                    val seasonalDriftSecondaryFraction: Float,
                    val seasonalHorizontalInsetFraction: Float,
                    val seasonalStartYMinFraction: Float,
                    val seasonalStartYSpreadFraction: Float,
                    val seasonalParticleMaxAlpha: Float,
                    val seasonalParticleMinRadiusScale: Float,
                    val seasonalParticleMaxRadiusScale: Float,
                    val seasonalEnvelopeMidpointFraction: Float,
                ) {
                    companion object {
                        val FULL = ResolvedMotionTokens(
                            bottomTabFadeInMs = Navigation.BOTTOM_TAB_FADE_IN_MS,
                            bottomTabFadeOutMs = Navigation.BOTTOM_TAB_FADE_OUT_MS,
                            detailSlideInMs = Navigation.DETAIL_SLIDE_IN_MS,
                            detailFadeInMs = Navigation.DETAIL_FADE_IN_MS,
                            detailSlideOutMs = Navigation.DETAIL_SLIDE_OUT_MS,
                            detailFadeOutMs = Navigation.DETAIL_FADE_OUT_MS,
                            detailSlideFraction = Navigation.DETAIL_SLIDE_FRACTION,
                            detailPushFraction = Navigation.DETAIL_PUSH_FRACTION,
                            detailParallaxFraction = Navigation.DETAIL_PARALLAX_FRACTION,
                            detailExitScale = Navigation.DETAIL_EXIT_SCALE,
                            arrivalsStateFadeInMs = Transitions.ARRIVALS_STATE_FADE_IN_MS,
                            arrivalsStateFadeOutMs = Transitions.ARRIVALS_STATE_FADE_OUT_MS,
                            arrivalsStateSlideFraction = Transitions.ARRIVALS_STATE_SLIDE_FRACTION,
                            minutesSlideInMs = Transitions.MINUTES_SLIDE_IN_MS,
                            minutesSlideOutMs = Transitions.MINUTES_SLIDE_OUT_MS,
                            searchClearButtonMs = Transitions.SEARCH_CLEAR_BUTTON_MS,
                            infoBannerMs = Transitions.INFO_BANNER_MS,
                            lineDirectionCrossfadeMs = Transitions.LINE_DIRECTION_CROSSFADE_MS,
                            wizardStepSlideMs = Transitions.WIZARD_STEP_SLIDE_MS,
                            dockVisibilityMs = Transitions.DOCK_VISIBILITY_MS,
                            pressScaleFactor = MicroInteractions.PRESS_SCALE_FACTOR,
                            favoriteStarMinScale = MicroInteractions.FAVORITE_STAR_MIN_SCALE,
                            favoriteStarPeakScale = MicroInteractions.FAVORITE_STAR_PEAK_SCALE,
                            favoriteStarRotationDeg = MicroInteractions.FAVORITE_STAR_ROTATION_DEG,
                            springNoBounceDamping = MicroInteractions.SPRING_NO_BOUNCE_DAMPING,
                            springMediumBounceDamping = MicroInteractions.SPRING_MEDIUM_BOUNCE_DAMPING,
                            springMediumStiffness = MicroInteractions.SPRING_MEDIUM_STIFFNESS,
                            accordionSpringStiffness = MicroInteractions.ACCORDION_SPRING_STIFFNESS,
                            accordionChevronDamping = MicroInteractions.ACCORDION_CHEVRON_DAMPING,
                            accordionChevronRotationDeg = MicroInteractions.ACCORDION_CHEVRON_ROTATION_DEG,
                            searchClearScaleFactor = MicroInteractions.SEARCH_CLEAR_SCALE_FACTOR,
                            chipIndicatorStartScale = MicroInteractions.CHIP_INDICATOR_START_SCALE,
                            livePulseDurationMs = LivePulse.DURATION_MS,
                            livePulseShimmerDurationMs = LivePulse.SHIMMER_DURATION_MS,
                            livePulseMinAlpha = LivePulse.MIN_ALPHA,
                            livePulseMaxAlpha = LivePulse.MAX_ALPHA,
                            livePulseRadarMinScale = LivePulse.RADAR_MIN_SCALE,
                            livePulseRadarMaxScale = LivePulse.RADAR_MAX_SCALE,
                            livePulseRadarMaxAlpha = LivePulse.RADAR_MAX_ALPHA,
                            staggerItemDelayMs = Stagger.ITEM_DELAY_MS,
                            staggerMaxAnimatedIndex = Stagger.MAX_ANIMATED_INDEX,
                            particlesDurationMs = Celebration.PARTICLES_DURATION_MS,
                            seasonalBurstDurationMs = Seasonal.BURST_DURATION_MS,
                            seasonalVerticalTravelFraction = Seasonal.VERTICAL_TRAVEL_FRACTION,
                            seasonalDriftPrimaryFraction = Seasonal.DRIFT_PRIMARY_FRACTION,
                            seasonalDriftSecondaryFraction = Seasonal.DRIFT_SECONDARY_FRACTION,
                            seasonalHorizontalInsetFraction = Seasonal.HORIZONTAL_INSET_FRACTION,
                            seasonalStartYMinFraction = Seasonal.START_Y_MIN_FRACTION,
                            seasonalStartYSpreadFraction = Seasonal.START_Y_SPREAD_FRACTION,
                            seasonalParticleMaxAlpha = Seasonal.PARTICLE_MAX_ALPHA,
                            seasonalParticleMinRadiusScale = Seasonal.PARTICLE_MIN_RADIUS_SCALE,
                            seasonalParticleMaxRadiusScale = Seasonal.PARTICLE_MAX_RADIUS_SCALE,
                            seasonalEnvelopeMidpointFraction = Seasonal.ENVELOPE_MIDPOINT_FRACTION,
                        )

                        val ZERO = ResolvedMotionTokens(
                            bottomTabFadeInMs = 0,
                            bottomTabFadeOutMs = 0,
                            detailSlideInMs = 0,
                            detailFadeInMs = 0,
                            detailSlideOutMs = 0,
                            detailFadeOutMs = 0,
                            detailSlideFraction = 0f,
                            detailPushFraction = 0f,
                            detailParallaxFraction = 0f,
                            detailExitScale = 1f,
                            arrivalsStateFadeInMs = 0,
                            arrivalsStateFadeOutMs = 0,
                            arrivalsStateSlideFraction = 0f,
                            minutesSlideInMs = 0,
                            minutesSlideOutMs = 0,
                            searchClearButtonMs = 0,
                            infoBannerMs = 0,
                            lineDirectionCrossfadeMs = 0,
                            wizardStepSlideMs = 0,
                            dockVisibilityMs = 0,
                            pressScaleFactor = 1f,
                            favoriteStarMinScale = 1f,
                            favoriteStarPeakScale = 1f,
                            favoriteStarRotationDeg = 0f,
                            springNoBounceDamping = 1f,
                            springMediumBounceDamping = 1f,
                            springMediumStiffness = 10_000f, // = Spring.StiffnessHigh: colapso instantáneo
                            accordionSpringStiffness = 10_000f,
                            accordionChevronDamping = 1f,
                            accordionChevronRotationDeg = 0f,
                            searchClearScaleFactor = 1f,
                            chipIndicatorStartScale = 1f,
                            livePulseDurationMs = 0,
                            livePulseShimmerDurationMs = 0,
                            livePulseMinAlpha = 1f,
                            livePulseMaxAlpha = 1f,
                            livePulseRadarMinScale = 1f,
                            livePulseRadarMaxScale = 1f,
                            livePulseRadarMaxAlpha = 1f,
                            staggerItemDelayMs = 0,
                            staggerMaxAnimatedIndex = 0,
                            particlesDurationMs = 0,
                            seasonalBurstDurationMs = 0,
                            seasonalVerticalTravelFraction = 0f,
                            seasonalDriftPrimaryFraction = 0f,
                            seasonalDriftSecondaryFraction = 0f,
                            seasonalHorizontalInsetFraction = 0f,
                            seasonalStartYMinFraction = 0f,
                            seasonalStartYSpreadFraction = 0f,
                            seasonalParticleMaxAlpha = 0f,
                            seasonalParticleMinRadiusScale = 1f,
                            seasonalParticleMaxRadiusScale = 1f,
                            seasonalEnvelopeMidpointFraction = Seasonal.ENVELOPE_MIDPOINT_FRACTION,
                        )
                    }
                }

                fun resolve(reducedMotion: Boolean): ResolvedMotionTokens =
                    if (reducedMotion) ResolvedMotionTokens.ZERO else ResolvedMotionTokens.FULL
            }
        """.trimIndent() + "\n"

        val designKt = """
            package eus.busdonostia.app.ui.theme

            import androidx.compose.ui.unit.Dp
            import androidx.compose.ui.unit.TextUnit
            import androidx.compose.ui.unit.dp
            import androidx.compose.ui.unit.sp

            object DesignTokens {
                const val chromeHeaderTrailingAlpha = ${floatLiteral(opacity, "chromeHeaderTrailingAlpha")}
                const val stickyHeaderAlpha = ${floatLiteral(opacity, "stickyHeaderAlpha")}
                const val modalScrimAlpha = ${floatLiteral(opacity, "modalScrimAlpha")}
                const val lineBadgeBorderAlpha = ${floatLiteral(opacity, "lineBadgeBorderAlpha")}
                const val stopPickerHeightFraction = ${floatLiteral(layout, "stopPickerHeightFraction")}

                object Spacing {
                    val XXS = ${intVal(spacing, "xxs")}.dp
                    val XS = ${intVal(spacing, "xs")}.dp
                    val SM = ${intVal(spacing, "sm")}.dp
                    val MD = ${intVal(spacing, "md")}.dp
                    val LG = ${intVal(spacing, "lg")}.dp
                    val XL = ${intVal(spacing, "xl")}.dp
                    val XXL = ${intVal(spacing, "xxl")}.dp
                }

                object CornerRadius {
                    val CHIP = ${intVal(radius, "chip")}.dp
                    val BANNER = ${intVal(radius, "banner")}.dp
                    val CARD = ${intVal(radius, "card")}.dp
                    val HERO = ${intVal(radius, "hero")}.dp
                    val DOCK = ${intVal(radius, "dock")}.dp
                    val PILL = ${intVal(radius, "pill")}.dp
                }

                object Components {
                    val TIMELINE_TERMINAL_NODE = ${intVal(comps, "timelineTerminalNode")}.dp
                    val TIMELINE_INTERMEDIATE_NODE = ${intVal(comps, "timelineIntermediateNode")}.dp
                    val LIVE_SIGNAL_DOT_SIZE = ${intVal(comps, "liveSignalDot")}.dp
                    val ARRIVAL_LIVE_DOT = ${intVal(comps, "arrivalLiveDot")}.dp
                    val LINE_BADGE_MIN_WIDTH = ${intVal(comps, "lineBadgeMinWidth")}.dp
                    val CHIP_VISUAL_HEIGHT = ${intVal(comps, "chipVisualHeight")}.dp
                    val LINE_BADGE_SIZE = ${intVal(comps, "lineBadgeSize")}.dp
                    val LINE_BADGE_LARGE = ${intVal(comps, "lineBadgeLarge")}.dp
                    val TOUCH_TARGET_MIN = ${intVal(comps, "touchTargetMin")}.dp
                    val HEADER_MIN_HEIGHT = ${intVal(comps, "headerMinHeight")}.dp
                    val STOP_DIAGNOSTIC_HEIGHT = ${intVal(comps, "stopDiagnosticHeight")}.dp
                    val SKELETON_ROW_HEIGHT = ${intVal(comps, "skeletonRowHeight")}.dp
                    val HERO_SKELETON_HEIGHT = ${intVal(comps, "heroSkeletonHeight")}.dp
                    val ALERT_SKELETON_HEIGHT = ${intVal(comps, "alertSkeletonHeight")}.dp
                    val ICON_SMALL = ${intVal(comps, "iconSmall")}.dp
                    val ICON_MEDIUM = ${intVal(comps, "iconMedium")}.dp
                    val ICON_DEFAULT = ${intVal(comps, "iconDefault")}.dp
                    val ICON_LARGE = ${intVal(comps, "iconLarge")}.dp
                    val LINE_BADGE_CHIP_SIZE = ${intVal(comps, "lineBadgeChipSize")}.dp
                    val PROGRESS_INDICATOR_SIZE = ${intVal(comps, "progressIndicatorSize")}.dp
                    val PROGRESS_INDICATOR_STROKE = ${intVal(comps, "progressIndicatorStroke")}.dp
                    val ARRIVAL_ROW_MIN_HEIGHT = ${intVal(comps, "arrivalRowMinHeight")}.dp
                    val ARRIVAL_DIVIDER_INSET = ${intVal(comps, "arrivalDividerInset")}.dp
                    val STATE_MESSAGE_VERTICAL_PADDING = ${intVal(comps, "stateMessageVerticalPadding")}.dp
                    val FLOATING_DOCK_HEIGHT = ${intVal(comps, "floatingDockHeight")}.dp
                    val BOTTOM_DOCK_CLEARANCE = ${intVal(comps, "bottomDockClearance")}.dp
                    val ACCENT_RAIL_WIDTH = ${intVal(comps, "accentRailWidth")}.dp
                    val ILLUSTRATION_SIZE = ${intVal(comps, "illustrationSize")}.dp
                    val TIMELINE_COLUMN_WIDTH = ${intVal(comps, "timelineColumnWidth")}.dp
                    val TIMELINE_STROKE = ${intVal(comps, "timelineStroke")}.dp
                }

                object Typography {
                    val LINE_BADGE_LARGE = ${intVal(typography, "lineBadgeLarge")}.sp
                    val LINE_BADGE_REGULAR = ${intVal(typography, "lineBadgeRegular")}.sp
                    val LINE_BADGE_COMPACT = ${intVal(typography, "lineBadgeCompact")}.sp
                }

                object Alpha {
                    const val HEADER_WASH_ALPHA = ${floatLiteral(alpha, "headerWashAlpha")}
                }

                val spacingXxs: Dp = Spacing.XXS
                val spacingXs: Dp = Spacing.XS
                val spacingSm: Dp = Spacing.SM
                val spacingMd: Dp = Spacing.MD
                val spacingLg: Dp = Spacing.LG
                val spacingXl: Dp = Spacing.XL
                val spacingXxl: Dp = Spacing.XXL

                val cornerRadiusChip: Dp = CornerRadius.CHIP
                val cornerRadiusBanner: Dp = CornerRadius.BANNER
                val cornerRadiusCard: Dp = CornerRadius.CARD
                val cornerRadiusHero: Dp = CornerRadius.HERO
                val cornerRadiusDock: Dp = CornerRadius.DOCK
                val cornerRadiusPill: Dp = CornerRadius.PILL

                val timelineTerminalNode: Dp = Components.TIMELINE_TERMINAL_NODE
                val timelineIntermediateNode: Dp = Components.TIMELINE_INTERMEDIATE_NODE
                val liveSignalDotSize: Dp = Components.LIVE_SIGNAL_DOT_SIZE
                val lineBadgeMinWidth: Dp = Components.LINE_BADGE_MIN_WIDTH
                val chipVisualHeight: Dp = Components.CHIP_VISUAL_HEIGHT
                val lineBadgeSize: Dp = Components.LINE_BADGE_SIZE
                val lineBadgeLarge: Dp = Components.LINE_BADGE_LARGE
                val touchTargetMin: Dp = Components.TOUCH_TARGET_MIN
                val headerMinHeight: Dp = Components.HEADER_MIN_HEIGHT
                val stopDiagnosticHeight: Dp = Components.STOP_DIAGNOSTIC_HEIGHT
                val skeletonRowHeight: Dp = Components.SKELETON_ROW_HEIGHT
                val heroSkeletonHeight: Dp = Components.HERO_SKELETON_HEIGHT
                val alertSkeletonHeight: Dp = Components.ALERT_SKELETON_HEIGHT
                val iconSmall: Dp = Components.ICON_SMALL
                val iconMedium: Dp = Components.ICON_MEDIUM
                val iconDefault: Dp = Components.ICON_DEFAULT
                val iconLarge: Dp = Components.ICON_LARGE
                val lineBadgeChipSize: Dp = Components.LINE_BADGE_CHIP_SIZE
                val progressIndicatorSize: Dp = Components.PROGRESS_INDICATOR_SIZE
                val progressIndicatorStroke: Dp = Components.PROGRESS_INDICATOR_STROKE
                val arrivalRowMinHeight: Dp = Components.ARRIVAL_ROW_MIN_HEIGHT
                val arrivalDividerInset: Dp = Components.ARRIVAL_DIVIDER_INSET
                val stateMessageVerticalPadding: Dp = Components.STATE_MESSAGE_VERTICAL_PADDING
                val floatingDockHeight: Dp = Components.FLOATING_DOCK_HEIGHT
                val bottomDockClearance: Dp = Components.BOTTOM_DOCK_CLEARANCE
                val accentRailWidth: Dp = Components.ACCENT_RAIL_WIDTH
                val illustrationSize: Dp = Components.ILLUSTRATION_SIZE
                val timelineColumnWidth: Dp = Components.TIMELINE_COLUMN_WIDTH
                val timelineStroke: Dp = Components.TIMELINE_STROKE

                val lineBadgeLargeFontSize: TextUnit = Typography.LINE_BADGE_LARGE
                val lineBadgeRegularFontSize: TextUnit = Typography.LINE_BADGE_REGULAR
                val lineBadgeCompactFontSize: TextUnit = Typography.LINE_BADGE_COMPACT

                const val headerWashAlpha: Float = Alpha.HEADER_WASH_ALPHA
            }
        """.trimIndent() + "\n"

        pkgDir.resolve("MotionTokens.kt").writeText(motionKt, Charsets.UTF_8)
        pkgDir.resolve("DesignTokens.kt").writeText(designKt, Charsets.UTF_8)
    }
}

/**
 * Firma de release (H8). Con Play App Signing esta es la clave de subida: la crea y la
 * custodia Iker, nunca va al repo (`*.jks` y `*.keystore` están ignorados). Se lee de
 * `~/.gradle/gradle.properties` (`dbus.release.storeFile`, `…storePassword`,
 * `…keyAlias`, `…keyPassword`) o de variables de entorno (`DBUS_RELEASE_STORE_FILE`,
 * `…_STORE_PASSWORD`, `…_KEY_ALIAS`, `…_KEY_PASSWORD`). Si falta alguna, empaquetar
 * release falla con un mensaje claro; `-Pdbus.release.unsigned=true` genera un APK sin
 * firmar (solo para medir tamaño). Debug, `check` y los tests no la necesitan.
 */
val releaseSigning: Map<String, String?> = listOf("storeFile", "storePassword", "keyAlias", "keyPassword").associateWith { key ->
    val env = "DBUS_RELEASE_" + key.replace(Regex("([A-Z])"), "_$1").uppercase()
    providers.gradleProperty("dbus.release.$key").orElse(providers.environmentVariable(env)).orNull?.takeIf { it.isNotBlank() }
}
val missingReleaseSigning = releaseSigning.filterValues { it == null }.keys
val unsignedRelease = providers.gradleProperty("dbus.release.unsigned").orNull == "true"

val catalogData = layout.projectDirectory.dir("../../../packages/contracts/data")
val contractFixtures = layout.projectDirectory.dir("../../../packages/contracts/fixtures")
val designTokensJson = layout.projectDirectory.file("../../../packages/contracts/design-tokens.json")

android {
    namespace = "eus.busdonostia.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "eus.busdonostia.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "1.4.0"
        // URL HTTPS del config.json remoto (ADR 009). Vacía hasta configurar el hosting estático: solo la empaquetada.
        buildConfigField("String", "REMOTE_CONFIG_URL", "\"\"")
    }

    signingConfigs {
        if (!unsignedRelease && missingReleaseSigning.isEmpty()) {
            create("release") {
                storeFile = file(releaseSigning.getValue("storeFile")!!)
                storePassword = releaseSigning.getValue("storePassword")
                keyAlias = releaseSigning.getValue("keyAlias")
                keyPassword = releaseSigning.getValue("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (unsignedRelease) null else signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        localeFilters += listOf("es", "eu", "en")
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        error += listOf("MissingTranslation", "ExtraTranslation", "HardcodedText")
        checkDependencies = false
    }
}

kotlin {
    jvmToolchain(17)
    
    // Permitir APIs experimentales de animación de Compose
    compilerOptions {
        freeCompilerArgs.add("-opt-in=androidx.compose.animation.ExperimentalAnimationApi")
        freeCompilerArgs.add("-opt-in=androidx.compose.animation.ExperimentalSharedTransitionApi")
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

androidComponents {
    onVariants { variant ->
        val capName = variant.name.replaceFirstChar(Char::uppercase)
        val task = tasks.register<MergeCatalogTask>("merge${capName}Catalog") {
            catalogFile.set(catalogData.file("dbus-catalog.json"))
            coordinatesFile.set(catalogData.file("dbus-stop-coordinates.json"))
        }
        variant.sources.assets?.addGeneratedSourceDirectory(task, MergeCatalogTask::outputDir)

        val tokensTask = tasks.register<GenerateDesignTokensTask>("generate${capName}DesignTokens") {
            tokensFile.set(designTokensJson)
        }
        variant.sources.java?.addGeneratedSourceDirectory(tokensTask, GenerateDesignTokensTask::outputDir)
    }
}

// Sin firma, empaquetar release (APK o AAB) falla aquí y no al subirlo a Play.
if (missingReleaseSigning.isNotEmpty() && !unsignedRelease) {
    val message = "Falta la firma de release: ${missingReleaseSigning.joinToString { "dbus.release.$it" }}. " +
        "Ponlas en ~/.gradle/gradle.properties o en variables DBUS_RELEASE_* (ver apps/android/README.md), " +
        "o usa -Pdbus.release.unsigned=true para un APK sin firmar."
    tasks.matching { it.name == "packageRelease" || it.name == "packageReleaseBundle" }.configureEach {
        doFirst { throw GradleException(message) }
    }
}

// Los tests JVM leen el catálogo generado y los fixtures reales compartidos con @dbus/core.
tasks.withType<Test>().configureEach {
    val merge = tasks.named<MergeCatalogTask>("mergeDebugCatalog")
    dependsOn(merge)
    val catalogDir = merge.flatMap { it.outputDir }
    val fixturesDir = contractFixtures.asFile
    val tokensPath = designTokensJson.asFile.absolutePath
    inputs.dir(fixturesDir).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(designTokensJson).withPathSensitivity(PathSensitivity.NONE)
    jvmArgumentProviders.add(
        CommandLineArgumentProvider {
            listOf(
                "-Dcatalog.dir=${catalogDir.get().asFile.absolutePath}",
                "-Dfixtures.dir=${fixturesDir.absolutePath}",
                "-Ddesign.tokens=$tokensPath",
            )
        },
    )
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.material.color.utilities)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}
