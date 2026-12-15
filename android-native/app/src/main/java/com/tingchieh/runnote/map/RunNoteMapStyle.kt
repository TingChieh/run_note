package com.tingchieh.runnote.map

import com.tingchieh.runnote.ui.theme.generated.RunNoteColorScheme
import com.tingchieh.runnote.ui.theme.generated.RunNoteFixedColors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Builds local-first MapLibre v8 style JSON from RunNote semantic design tokens
 * and safely merges optional OpenFreeMap vector basemap layers underneath local data.
 *
 * Track and footprint GeoJSON always remain local on the device and are never included
 * in any third-party request.
 */
object RunNoteMapStyle {
    const val OPENFREEMAP_BASE_URL = "https://tiles.openfreemap.org/styles/"
    const val BASEMAP_TIMEOUT_MS = 8_000L

    const val SOURCE_ROUTE = "runnote-route"
    const val SOURCE_ENDPOINTS = "runnote-endpoints"
    const val SOURCE_FOOTPRINT_TRACKS = "runnote-footprint-tracks"
    const val SOURCE_FOOTPRINT_HEATMAP = "runnote-footprint-heatmap"

    const val ICON_START = "runnote-marker-start"
    const val ICON_END = "runnote-marker-end"

    private val ALLOWED_EXTERNAL_SOURCE_TYPES = setOf("vector", "raster", "raster-dem")
    private val json = Json { ignoreUnknownKeys = true }

    fun basemapStyleName(darkTheme: Boolean): String = if (darkTheme) "dark" else "positron"

    fun basemapStyleUrl(darkTheme: Boolean): String = OPENFREEMAP_BASE_URL + basemapStyleName(darkTheme)

    fun basemapStyleUrl(style: BasemapStyle): String = OPENFREEMAP_BASE_URL + style.styleName

    fun footprintPaletteHex(colors: RunNoteFixedColors): List<String> = listOf(
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute1),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute2),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute3),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute4),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute5),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute6),
    )

    fun footprintPaletteHex(colors: RunNoteColorScheme): List<String> = listOf(
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute1),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute2),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute3),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute4),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute5),
        TrackGeometry.colorToCssHex(colors.mapFootprintRoute6),
    )

    fun buildLocalStyleJson(
        colors: RunNoteFixedColors,
        darkTheme: Boolean,
        routeGeoJson: JsonObject? = null,
        endpointsGeoJson: JsonObject? = null,
        footprintTracksGeoJson: JsonObject? = null,
        footprintHeatmapGeoJson: JsonObject? = null,
    ): String = buildLocalStyleJsonInternal(
        bgHex = TrackGeometry.colorToCssHex(colors.mapLocalBackground),
        routeHex = TrackGeometry.colorToCssHex(colors.mapRoute),
        casingHex = TrackGeometry.colorToCssHex(colors.mapRouteCasing),
        heatHex = listOf(
            TrackGeometry.colorToCssHex(colors.mapHeat1),
            TrackGeometry.colorToCssHex(colors.mapHeat2),
            TrackGeometry.colorToCssHex(colors.mapHeat4),
            TrackGeometry.colorToCssHex(colors.mapHeat8),
            TrackGeometry.colorToCssHex(colors.mapHeat16),
        ),
        darkTheme = darkTheme,
        routeGeoJson = routeGeoJson,
        endpointsGeoJson = endpointsGeoJson,
        footprintTracksGeoJson = footprintTracksGeoJson,
        footprintHeatmapGeoJson = footprintHeatmapGeoJson,
    )

    fun buildLocalStyleJson(
        colors: RunNoteColorScheme,
        darkTheme: Boolean,
        routeGeoJson: JsonObject? = null,
        endpointsGeoJson: JsonObject? = null,
        footprintTracksGeoJson: JsonObject? = null,
        footprintHeatmapGeoJson: JsonObject? = null,
    ): String = buildLocalStyleJsonInternal(
        bgHex = TrackGeometry.colorToCssHex(colors.mapLocalBackground),
        routeHex = TrackGeometry.colorToCssHex(colors.mapRoute),
        casingHex = TrackGeometry.colorToCssHex(
            if (darkTheme) colors.mapLocalBackground else colors.surfaceDefault,
        ),
        heatHex = listOf(
            TrackGeometry.colorToCssHex(colors.mapHeat1),
            TrackGeometry.colorToCssHex(colors.mapHeat2),
            TrackGeometry.colorToCssHex(colors.mapHeat4),
            TrackGeometry.colorToCssHex(colors.mapHeat8),
            TrackGeometry.colorToCssHex(colors.mapHeat16),
        ),
        darkTheme = darkTheme,
        routeGeoJson = routeGeoJson,
        endpointsGeoJson = endpointsGeoJson,
        footprintTracksGeoJson = footprintTracksGeoJson,
        footprintHeatmapGeoJson = footprintHeatmapGeoJson,
    )

    private fun buildLocalStyleJsonInternal(
        bgHex: String,
        routeHex: String,
        casingHex: String,
        heatHex: List<String>,
        darkTheme: Boolean,
        routeGeoJson: JsonObject?,
        endpointsGeoJson: JsonObject?,
        footprintTracksGeoJson: JsonObject?,
        footprintHeatmapGeoJson: JsonObject?,
    ): String {
        val localSources = buildLocalSources(
            routeGeoJson = routeGeoJson,
            endpointsGeoJson = endpointsGeoJson,
            footprintTracksGeoJson = footprintTracksGeoJson,
            footprintHeatmapGeoJson = footprintHeatmapGeoJson,
        )
        val localLayers = buildLocalLayers(
            routeHex = routeHex,
            casingHex = casingHex,
            heatHex = heatHex,
            hasRoute = routeGeoJson != null,
            hasEndpoints = endpointsGeoJson != null,
            hasFootprintTracks = footprintTracksGeoJson != null,
            hasFootprintHeatmap = footprintHeatmapGeoJson != null,
        )

        val styleObj = buildJsonObject {
            put("version", 8)
            put("name", if (darkTheme) "RunNote local (dark)" else "RunNote local (light)")
            put("sources", localSources)
            put(
                "layers",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("id", "runnote-background")
                            put("type", "background")
                            put(
                                "paint",
                                buildJsonObject {
                                    put("background-color", bgHex)
                                },
                            )
                        },
                    )
                    for (layer in localLayers) add(layer)
                },
            )
        }
        return styleObj.toString()
    }

    /**
     * Validates an external MapLibre v8 style JSON (OpenFreeMap) and appends RunNote
     * local sources and layers on top of the basemap layers. Returns null if invalid.
     */
    fun mergeExternalBasemapStyle(
        externalStyleJson: String,
        colors: RunNoteFixedColors,
        darkTheme: Boolean,
        routeGeoJson: JsonObject? = null,
        endpointsGeoJson: JsonObject? = null,
        footprintTracksGeoJson: JsonObject? = null,
        footprintHeatmapGeoJson: JsonObject? = null,
    ): String? = mergeExternalBasemapStyleInternal(
        externalStyleJson = externalStyleJson,
        routeHex = TrackGeometry.colorToCssHex(colors.mapRoute),
        casingHex = TrackGeometry.colorToCssHex(colors.mapRouteCasing),
        heatHex = listOf(
            TrackGeometry.colorToCssHex(colors.mapHeat1),
            TrackGeometry.colorToCssHex(colors.mapHeat2),
            TrackGeometry.colorToCssHex(colors.mapHeat4),
            TrackGeometry.colorToCssHex(colors.mapHeat8),
            TrackGeometry.colorToCssHex(colors.mapHeat16),
        ),
        routeGeoJson = routeGeoJson,
        endpointsGeoJson = endpointsGeoJson,
        footprintTracksGeoJson = footprintTracksGeoJson,
        footprintHeatmapGeoJson = footprintHeatmapGeoJson,
    )

    fun mergeExternalBasemapStyle(
        externalStyleJson: String,
        colors: RunNoteColorScheme,
        darkTheme: Boolean,
        routeGeoJson: JsonObject? = null,
        endpointsGeoJson: JsonObject? = null,
        footprintTracksGeoJson: JsonObject? = null,
        footprintHeatmapGeoJson: JsonObject? = null,
    ): String? = mergeExternalBasemapStyleInternal(
        externalStyleJson = externalStyleJson,
        routeHex = TrackGeometry.colorToCssHex(colors.mapRoute),
        casingHex = TrackGeometry.colorToCssHex(
            if (darkTheme) colors.mapLocalBackground else colors.surfaceDefault,
        ),
        heatHex = listOf(
            TrackGeometry.colorToCssHex(colors.mapHeat1),
            TrackGeometry.colorToCssHex(colors.mapHeat2),
            TrackGeometry.colorToCssHex(colors.mapHeat4),
            TrackGeometry.colorToCssHex(colors.mapHeat8),
            TrackGeometry.colorToCssHex(colors.mapHeat16),
        ),
        routeGeoJson = routeGeoJson,
        endpointsGeoJson = endpointsGeoJson,
        footprintTracksGeoJson = footprintTracksGeoJson,
        footprintHeatmapGeoJson = footprintHeatmapGeoJson,
    )

    private fun mergeExternalBasemapStyleInternal(
        externalStyleJson: String,
        routeHex: String,
        casingHex: String,
        heatHex: List<String>,
        routeGeoJson: JsonObject?,
        endpointsGeoJson: JsonObject?,
        footprintTracksGeoJson: JsonObject?,
        footprintHeatmapGeoJson: JsonObject?,
    ): String? {
        val parsed = runCatching { json.parseToJsonElement(externalStyleJson) as? JsonObject }.getOrNull()
            ?: return null
        val version = (parsed["version"] as? JsonPrimitive)?.intOrNull
        if (version != 8) return null
        val extSources = parsed["sources"] as? JsonObject ?: return null
        val extLayers = parsed["layers"] as? JsonArray ?: return null

        // Only accept provider tile sources from external styles.
        for ((_, srcElem) in extSources) {
            val srcObj = srcElem as? JsonObject ?: return null
            val srcType = (srcObj["type"] as? JsonPrimitive)?.content ?: return null
            if (srcType !in ALLOWED_EXTERNAL_SOURCE_TYPES) return null
        }

        val seenLayerIds = HashSet<String>()
        for (layerElem in extLayers) {
            val layerObj = layerElem as? JsonObject ?: return null
            val id = (layerObj["id"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: return null
            val type = (layerObj["type"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: return null
            if (type.isBlank() || !seenLayerIds.add(id)) return null
            val layerSource = (layerObj["source"] as? JsonPrimitive)?.content
            if (layerSource != null && layerSource !in extSources) return null
        }

        val localSources = buildLocalSources(
            routeGeoJson = routeGeoJson,
            endpointsGeoJson = endpointsGeoJson,
            footprintTracksGeoJson = footprintTracksGeoJson,
            footprintHeatmapGeoJson = footprintHeatmapGeoJson,
        )
        val localLayers = buildLocalLayers(
            routeHex = routeHex,
            casingHex = casingHex,
            heatHex = heatHex,
            hasRoute = routeGeoJson != null,
            hasEndpoints = endpointsGeoJson != null,
            hasFootprintTracks = footprintTracksGeoJson != null,
            hasFootprintHeatmap = footprintHeatmapGeoJson != null,
        )

        val mergedSources = buildJsonObject {
            for ((k, v) in extSources) put(k, v)
            for ((k, v) in localSources) put(k, v)
        }
        val mergedLayers = buildJsonArray {
            for (layer in extLayers) add(layer)
            for (layer in localLayers) add(layer)
        }

        val merged = buildJsonObject {
            for ((k, v) in parsed) {
                when (k) {
                    "sources" -> put("sources", mergedSources)
                    "layers" -> put("layers", mergedLayers)
                    else -> put(k, v)
                }
            }
            if ("sources" !in parsed) put("sources", mergedSources)
            if ("layers" !in parsed) put("layers", mergedLayers)
        }
        return merged.toString()
    }

    private fun buildLocalSources(
        routeGeoJson: JsonObject?,
        endpointsGeoJson: JsonObject?,
        footprintTracksGeoJson: JsonObject?,
        footprintHeatmapGeoJson: JsonObject?,
    ): JsonObject = buildJsonObject {
        if (footprintHeatmapGeoJson != null) {
            put(SOURCE_FOOTPRINT_HEATMAP, geoJsonSource(footprintHeatmapGeoJson))
        }
        if (footprintTracksGeoJson != null) {
            put(SOURCE_FOOTPRINT_TRACKS, geoJsonSource(footprintTracksGeoJson))
        }
        if (routeGeoJson != null) {
            put(SOURCE_ROUTE, geoJsonSource(routeGeoJson))
        }
        if (endpointsGeoJson != null) {
            put(SOURCE_ENDPOINTS, geoJsonSource(endpointsGeoJson))
        }
    }

    private fun geoJsonSource(data: JsonObject): JsonObject = buildJsonObject {
        put("type", "geojson")
        put("data", data)
    }

    private fun buildLocalLayers(
        routeHex: String,
        casingHex: String,
        heatHex: List<String>,
        hasRoute: Boolean,
        hasEndpoints: Boolean,
        hasFootprintTracks: Boolean,
        hasFootprintHeatmap: Boolean,
    ): List<JsonObject> {
        val layers = mutableListOf<JsonObject>()

        if (hasFootprintHeatmap) {
            val h1 = heatHex[0]
            val h2 = heatHex[1]
            val h4 = heatHex[2]
            val h8 = heatHex[3]
            val h16 = heatHex[4]
            layers.add(
                buildJsonObject {
                    put("id", "runnote-footprint-heatmap-fill")
                    put("type", "fill")
                    put("source", SOURCE_FOOTPRINT_HEATMAP)
                    put(
                        "paint",
                        buildJsonObject {
                            put(
                                "fill-color",
                                buildJsonArray {
                                    add(JsonPrimitive("step"))
                                    add(
                                        buildJsonArray {
                                            add(JsonPrimitive("get"))
                                            add(JsonPrimitive("count"))
                                        },
                                    )
                                    add(JsonPrimitive(h1))
                                    add(JsonPrimitive(2))
                                    add(JsonPrimitive(h2))
                                    add(JsonPrimitive(4))
                                    add(JsonPrimitive(h4))
                                    add(JsonPrimitive(8))
                                    add(JsonPrimitive(h8))
                                    add(JsonPrimitive(16))
                                    add(JsonPrimitive(h16))
                                },
                            )
                            put("fill-opacity", 0.78)
                        },
                    )
                },
            )
        }

        if (hasFootprintTracks) {
            layers.add(
                buildJsonObject {
                    put("id", "runnote-footprint-casing")
                    put("type", "line")
                    put("source", SOURCE_FOOTPRINT_TRACKS)
                    put("filter", geometryFilter("LineString"))
                    put(
                        "paint",
                        buildJsonObject {
                            put("line-color", casingHex)
                            put("line-width", 5)
                            put("line-opacity", 0.65)
                        },
                    )
                    put("layout", roundLineLayout())
                },
            )
            layers.add(
                buildJsonObject {
                    put("id", "runnote-footprint-lines")
                    put("type", "line")
                    put("source", SOURCE_FOOTPRINT_TRACKS)
                    put("filter", geometryFilter("LineString"))
                    put(
                        "paint",
                        buildJsonObject {
                            put(
                                "line-color",
                                buildJsonArray {
                                    add(JsonPrimitive("get"))
                                    add(JsonPrimitive("color"))
                                },
                            )
                            put("line-width", 3)
                            put("line-opacity", 0.8)
                        },
                    )
                    put("layout", roundLineLayout())
                },
            )
            layers.add(
                buildJsonObject {
                    put("id", "runnote-footprint-points")
                    put("type", "circle")
                    put("source", SOURCE_FOOTPRINT_TRACKS)
                    put("filter", geometryFilter("Point"))
                    put(
                        "paint",
                        buildJsonObject {
                            put("circle-radius", 4)
                            put(
                                "circle-color",
                                buildJsonArray {
                                    add(JsonPrimitive("get"))
                                    add(JsonPrimitive("color"))
                                },
                            )
                            put("circle-opacity", 0.85)
                        },
                    )
                },
            )
        }

        if (hasRoute) {
            layers.add(
                buildJsonObject {
                    put("id", "runnote-route-casing")
                    put("type", "line")
                    put("source", SOURCE_ROUTE)
                    put("filter", geometryFilter("LineString"))
                    put(
                        "paint",
                        buildJsonObject {
                            put("line-color", casingHex)
                            put("line-width", 6)
                            put("line-opacity", 0.7)
                        },
                    )
                    put("layout", roundLineLayout())
                },
            )
            layers.add(
                buildJsonObject {
                    put("id", "runnote-route-lines")
                    put("type", "line")
                    put("source", SOURCE_ROUTE)
                    put("filter", geometryFilter("LineString"))
                    put(
                        "paint",
                        buildJsonObject {
                            put("line-color", routeHex)
                            put("line-width", 4)
                        },
                    )
                    put("layout", roundLineLayout())
                },
            )
            layers.add(
                buildJsonObject {
                    put("id", "runnote-route-points")
                    put("type", "circle")
                    put("source", SOURCE_ROUTE)
                    put("filter", geometryFilter("Point"))
                    put(
                        "paint",
                        buildJsonObject {
                            put("circle-radius", 5)
                            put("circle-color", routeHex)
                        },
                    )
                },
            )
        }

        if (hasEndpoints) {
            layers.add(
                buildJsonObject {
                    put("id", "runnote-endpoints-symbol")
                    put("type", "symbol")
                    put("source", SOURCE_ENDPOINTS)
                    put(
                        "layout",
                        buildJsonObject {
                            put(
                                "icon-image",
                                buildJsonArray {
                                    add(JsonPrimitive("match"))
                                    add(
                                        buildJsonArray {
                                            add(JsonPrimitive("get"))
                                            add(JsonPrimitive("kind"))
                                        },
                                    )
                                    add(JsonPrimitive("start"))
                                    add(JsonPrimitive(ICON_START))
                                    add(JsonPrimitive(ICON_END))
                                },
                            )
                            put("icon-allow-overlap", true)
                            put("icon-ignore-placement", true)
                        },
                    )
                },
            )
        }

        return layers
    }

    private fun geometryFilter(geometryType: String): JsonArray = buildJsonArray {
        add(JsonPrimitive("=="))
        add(JsonPrimitive("\$type"))
        add(JsonPrimitive(geometryType))
    }

    private fun roundLineLayout(): JsonObject = buildJsonObject {
        put("line-join", "round")
        put("line-cap", "round")
    }
}

/** The public OpenFreeMap styles, the same set the web client offers. */
enum class BasemapStyle(val styleName: String) {
    POSITRON("positron"),
    DARK("dark"),
    LIBERTY("liberty"),
    ;

    companion object {
        fun forTheme(darkTheme: Boolean): BasemapStyle = if (darkTheme) DARK else POSITRON
    }
}

/** The user's basemap choice; [AUTO] follows the app appearance. */
enum class BasemapChoice(val label: String, private val fixedStyle: BasemapStyle?) {
    AUTO("自动（跟随外观）", null),
    POSITRON("浅色 · Positron", BasemapStyle.POSITRON),
    DARK("深色 · Dark", BasemapStyle.DARK),
    LIBERTY("彩色 · Liberty", BasemapStyle.LIBERTY),
    ;

    fun resolve(darkTheme: Boolean): BasemapStyle = fixedStyle ?: BasemapStyle.forTheme(darkTheme)
}

interface BasemapStyleFetcher {
    suspend fun fetchStyleJson(style: BasemapStyle): String?
}

class OpenFreeMapStyleFetcher(
    private val httpClient: OkHttpClient = defaultBasemapHttpClient(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : BasemapStyleFetcher {

    private val styleCache = java.util.concurrent.ConcurrentHashMap<BasemapStyle, String>()

    override suspend fun fetchStyleJson(style: BasemapStyle): String? {
        styleCache[style]?.let { return it }
        return withContext(ioDispatcher) {
            styleCache[style]?.let { return@withContext it }
            val request = Request.Builder()
                .url(RunNoteMapStyle.basemapStyleUrl(style))
                .header("Accept", "application/json")
                .get()
                .build()
            try {
                httpClient.newCall(request).execute().use { res ->
                    if (!res.isSuccessful) return@withContext null
                    res.body?.string()?.takeIf { it.isNotBlank() }?.also { body ->
                        styleCache[style] = body
                    }
                }
            } catch (_: IOException) {
                null
            }
        }
    }

    companion object {
        fun defaultBasemapHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(RunNoteMapStyle.BASEMAP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(RunNoteMapStyle.BASEMAP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(RunNoteMapStyle.BASEMAP_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(true)
            .build()
    }
}
