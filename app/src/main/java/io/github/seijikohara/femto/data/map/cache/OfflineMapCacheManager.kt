package io.github.seijikohara.femto.data.map.cache

import android.content.Context
import io.github.seijikohara.femto.data.common.ProcessSingleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Which preset area is currently being pre-cached. */
internal enum class MapCacheTarget { BAHRAIN, CURRENT_AREA }

/** UI state for the offline map tile cache rows in Settings. */
internal data class OfflineMapCacheState(
    val cachingTarget: MapCacheTarget? = null,
    val completed: Int = 0,
    val total: Int = 0,
    val stats: MapCacheStats = MapCacheStats(),
    val lastError: String? = null,
) {
    val isCaching: Boolean get() = cachingTarget != null
}

/**
 * Process-wide coordinator for [OfflineMapTileCache] so a Bahrain or local-area download continues even if the user
 * closes the Settings sheet mid-download.
 */
internal class OfflineMapCacheManager(
    val cache: OfflineMapTileCache,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val _state = MutableStateFlow(OfflineMapCacheState())
    val state: StateFlow<OfflineMapCacheState> = _state.asStateFlow()

    private var activeJob: Job? = null

    fun refreshStats() {
        scope.launch {
            val stats = withContext(Dispatchers.IO) { cache.stats() }
            _state.update { it.copy(stats = stats) }
        }
    }

    fun cacheBahrain(tileHost: String) =
        startPrefetch(
            target = MapCacheTarget.BAHRAIN,
            tileHost = tileHost,
            bounds = BahrainBounds,
        )

    fun cacheAround(
        tileHost: String,
        latitude: Double,
        longitude: Double,
    ) = startPrefetch(
        target = MapCacheTarget.CURRENT_AREA,
        tileHost = tileHost,
        bounds = boundsAround(latitude, longitude),
    )

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
        _state.update { it.copy(cachingTarget = null, completed = 0, total = 0) }
        refreshStats()
    }

    fun clear() {
        activeJob?.cancel()
        activeJob = null
        scope.launch {
            val stats = withContext(Dispatchers.IO) { cache.clear() }
            _state.value = OfflineMapCacheState(stats = stats)
        }
    }

    private fun startPrefetch(
        target: MapCacheTarget,
        tileHost: String,
        bounds: GeoBounds,
    ) {
        if (activeJob?.isActive == true) return
        _state.update { it.copy(cachingTarget = target, completed = 0, total = 0, lastError = null) }
        activeJob =
            scope.launch {
                try {
                    val stats =
                        cache.prefetchBounds(tileHost, bounds) { completed, total ->
                            _state.update { it.copy(completed = completed, total = total) }
                        }
                    _state.value = OfflineMapCacheState(stats = stats)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val stats = withContext(Dispatchers.IO) { cache.stats() }
                    _state.value =
                        OfflineMapCacheState(
                            stats = stats,
                            lastError = e.message ?: e.javaClass.simpleName,
                        )
                } finally {
                    activeJob = null
                }
            }
    }

    companion object {
        private val holder = ProcessSingleton { app -> OfflineMapCacheManager(OfflineMapTileCache.of(app)) }

        fun get(context: Context): OfflineMapCacheManager = holder.get(context)
    }
}
