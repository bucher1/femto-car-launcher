package io.github.seijikohara.femto.ui.settings.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.seijikohara.femto.BuildConfig
import io.github.seijikohara.femto.R
import io.github.seijikohara.femto.data.display.MAX_MAP_ZOOM
import io.github.seijikohara.femto.data.display.MIN_MAP_ZOOM
import io.github.seijikohara.femto.data.location.LocationGraph
import io.github.seijikohara.femto.data.map.cache.MapCacheTarget
import io.github.seijikohara.femto.data.map.cache.OfflineMapCacheManager
import io.github.seijikohara.femto.data.map.cache.OfflineMapCacheState
import io.github.seijikohara.femto.ui.common.fileSize
import io.github.seijikohara.femto.ui.locale.asReading
import io.github.seijikohara.femto.ui.locale.asciiStringResource
import io.github.seijikohara.femto.ui.settings.SettingsAction
import io.github.seijikohara.femto.ui.settings.SettingsUiState
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MAX_MAP_TILT
import io.github.seijikohara.femto.ui.settings.components.SettingRanges.MIN_MAP_TILT
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

private const val MAP_CACHE_BAHRAIN_ROW_KEY = "map-cache-bahrain"
private const val MAP_CACHE_AREA_ROW_KEY = "map-cache-area"
private const val MAP_CACHE_CLEAR_ROW_KEY = "map-cache-clear"
private val CachePositionTimeout = 2.seconds

// Streamlined Map category rows: offline map cache (Bahrain / current area / clear) and camera basics.
@Composable
internal fun MapSection(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cacheManager = remember(context) { OfflineMapCacheManager.get(context) }
    val cacheState by cacheManager.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var areaNoFix by remember { mutableStateOf(false) }
    LaunchedEffect(cacheManager) { cacheManager.refreshStats() }
    Column(modifier = modifier) {
        SettingsGroup(header = stringResource(R.string.settings_map_cache_header)) {
            item(key = MAP_CACHE_BAHRAIN_ROW_KEY) { shapes ->
                val activeHost = uiState.display.mapTileHost.ifBlank { BuildConfig.MAP_TILE_HOST }
                val cachingBahrain = cacheState.cachingTarget == MapCacheTarget.BAHRAIN
                ActionRow(
                    title = stringResource(R.string.settings_map_cache_bahrain),
                    summary =
                        mapCacheRowSummary(
                            cacheState = cacheState,
                            target = MapCacheTarget.BAHRAIN,
                            idleSummary =
                                if (cacheState.bahrainCached) {
                                    stringResource(R.string.settings_map_cache_auto_updated)
                                } else {
                                    stringResource(R.string.settings_map_cache_bahrain_summary)
                                },
                            targetLabel = stringResource(R.string.settings_map_cache_bahrain_label),
                        ),
                    onClick = {
                        areaNoFix = false
                        if (cachingBahrain) {
                            cacheManager.cancel()
                        } else {
                            cacheManager.cacheBahrain(activeHost)
                        }
                    },
                    shapes = shapes,
                )
            }
            item(key = MAP_CACHE_AREA_ROW_KEY) { shapes ->
                val activeHost = uiState.display.mapTileHost.ifBlank { BuildConfig.MAP_TILE_HOST }
                val cachingArea = cacheState.cachingTarget == MapCacheTarget.CURRENT_AREA
                ActionRow(
                    title = stringResource(R.string.settings_map_cache_area),
                    summary =
                        if (areaNoFix && !cacheState.isCaching) {
                            stringResource(R.string.settings_map_cache_area_no_fix)
                        } else {
                            mapCacheRowSummary(
                                cacheState = cacheState,
                                target = MapCacheTarget.CURRENT_AREA,
                                idleSummary = stringResource(R.string.settings_map_cache_area_summary),
                                targetLabel = stringResource(R.string.settings_map_cache_area_label),
                            )
                        },
                    onClick = {
                        if (cachingArea) {
                            cacheManager.cancel()
                        } else {
                            scope.launch {
                                val fix =
                                    withTimeoutOrNull(CachePositionTimeout) {
                                        LocationGraph.get(context).locationFlow().firstOrNull()
                                    }
                                if (fix == null) {
                                    areaNoFix = true
                                } else {
                                    areaNoFix = false
                                    cacheManager.cacheAround(activeHost, fix.latitude, fix.longitude)
                                }
                            }
                        }
                    },
                    shapes = shapes,
                )
            }
            if (cacheState.stats.totalBytes > 0L) {
                item(key = MAP_CACHE_CLEAR_ROW_KEY) { shapes ->
                    ActionRow(
                        title = stringResource(R.string.settings_map_cache_clear),
                        summary =
                            pluralStringResource(
                                R.plurals.settings_map_cache_clear_summary,
                                cacheState.stats.fileCount,
                                fileSize(cacheState.stats.totalBytes),
                                cacheState.stats.fileCount,
                            ),
                        onClick = {
                            areaNoFix = false
                            cacheManager.clear()
                        },
                        shapes = shapes,
                    )
                }
            }
        }
        SettingsGroup(header = stringResource(R.string.settings_map_camera_advanced)) {
            item { shapes ->
                SliderRow(
                    title = stringResource(R.string.settings_group_map_zoom),
                    valueLabel = asciiStringResource(R.string.settings_map_zoom_value, uiState.display.mapZoom),
                    value = uiState.display.mapZoom,
                    range = MIN_MAP_ZOOM..MAX_MAP_ZOOM,
                    onValueChange = { onAction(SettingsAction.SetMapZoom(it)) },
                    shapes = shapes,
                )
            }
            item { shapes ->
                SliderRow(
                    title = stringResource(R.string.settings_group_map_tilt),
                    valueLabel = uiState.display.mapTiltDeg.asReading("°"),
                    value = uiState.display.mapTiltDeg,
                    range = MIN_MAP_TILT..MAX_MAP_TILT,
                    onValueChange = { onAction(SettingsAction.SetMapTilt(it)) },
                    shapes = shapes,
                )
            }
            item { shapes ->
                SwitchRow(
                    title = stringResource(R.string.settings_group_map_north_up),
                    checked = uiState.display.mapNorthUp,
                    onCheckedChange = { onAction(SettingsAction.SetMapNorthUp(it)) },
                    shapes = shapes,
                    summary = stringResource(R.string.settings_map_north_up_desc),
                )
            }
        }
    }
}

@Composable
private fun mapCacheRowSummary(
    cacheState: OfflineMapCacheState,
    target: MapCacheTarget,
    idleSummary: String,
    targetLabel: String,
): String =
    when {
        cacheState.cachingTarget == target -> {
            stringResource(R.string.settings_map_cache_progress, targetLabel, cacheState.completed, cacheState.total)
        }

        cacheState.autoUpdating -> {
            stringResource(R.string.settings_map_cache_auto_updating)
        }

        cacheState.lastError != null -> {
            stringResource(R.string.settings_map_cache_failed, cacheState.lastError)
        }

        else -> {
            idleSummary
        }
    }
