package io.github.nevermore131315.llamaswapcontroller.data.llamaswap

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlin.math.abs

/**
 * GET /api/performance from llama-swap v278 on (`apiPerformance` in internal/server/perf.go): one
 * series per device and metric instead of one row per tick, and `?after=` in unix milliseconds.
 */
@Serializable
internal data class LlamaSwapPerformanceSeries(
    val enabled: Boolean = false,
    val devices: List<LlamaSwapPerfDevice> = emptyList(),
    val series: List<LlamaSwapPerfLine> = emptyList(),
    val waitingForModel: List<String> = emptyList(),
)

@Serializable
internal data class LlamaSwapPerfDevice(
    val id: String = "",
    /** `system`, `cpu` (one per core), `net` or `gpu`. */
    val kind: String = "",
    val index: Int = 0,
    val name: String = "",
)

/** [t] is unix milliseconds, oldest first; [v] holds the value at the same position. */
@Serializable
internal data class LlamaSwapPerfLine(
    val device: String = "",
    val metric: String = "",
    val t: List<Long> = emptyList(),
    val v: List<Double> = emptyList(),
)

/**
 * Decodes either generation of the /api/performance body. A body that claims to be enabled but has
 * neither shape throws: every field has a default, so it would otherwise decode to "no samples"
 * and hide that the API changed.
 */
internal fun parsePerformance(body: String): LlamaSwapPerformance {
    val root =
        LlamaSwapJson.parseToJsonElement(body) as? JsonObject
            ?: throw SerializationException("performance response is not a JSON object")
    if ("series" in root) {
        return LlamaSwapJson
            .decodeFromJsonElement(LlamaSwapPerformanceSeries.serializer(), root)
            .toPerformance()
    }
    val rows = LlamaSwapJson.decodeFromJsonElement(LlamaSwapPerformance.serializer(), root)
    if (rows.enabled && "gpu_stats" !in root && "sys_stats" !in root) {
        throw SerializationException("unknown performance format: ${root.keys.joinToString()}")
    }
    return rows
}

private const val BYTES_PER_MB = 1024.0 * 1024.0

/** Pivots the per-metric series back into one row per device and tick. */
internal fun LlamaSwapPerformanceSeries.toPerformance(): LlamaSwapPerformance {
    val byDevice = series.groupBy { it.device }

    fun metricsOf(id: String) = byDevice[id].orEmpty().associateBy { it.metric }

    val gpuRows =
        devices.filter { it.kind == "gpu" }.flatMap { gpu ->
            val metrics = metricsOf(gpu.id)
            val times = timeline(metrics, "gpu.util", "gpu.mem.used")

            fun column(metric: String) = metrics[metric].alignedTo(times)
            val util = column("gpu.util")
            val memUsed = column("gpu.mem.used")
            val memTotal = column("gpu.mem.total")
            val temp = column("gpu.temp")
            val memTemp = column("gpu.mem.temp")
            val fan = column("gpu.fan")
            val power = column("gpu.power")
            val powerLimit = column("gpu.power.limit")
            times.mapIndexed { i, t ->
                LlamaSwapGpuStat(
                    timestamp = t.toString(),
                    id = gpu.index,
                    deviceId = gpu.id,
                    name = gpu.name,
                    tempC = temp[i],
                    vramTempC = memTemp[i],
                    gpuUtilPct = util[i],
                    memUsedMb = memUsed[i] / BYTES_PER_MB,
                    memTotalMb = memTotal[i] / BYTES_PER_MB,
                    fanSpeedPct = fan[i],
                    powerDrawW = power[i],
                    powerLimitW = powerLimit[i],
                )
            }
        }

    val system = devices.firstOrNull { it.kind == "system" }?.let { metricsOf(it.id) }.orEmpty()
    val times = timeline(system, "mem.used", "load.1m")
    val cores =
        devices
            .filter { it.kind == "cpu" }
            .sortedBy { it.index }
            .mapNotNull { metricsOf(it.id)["cpu.util"] }
            .filter { it.t.isNotEmpty() }
            .map { it.alignedTo(times) }

    fun column(metric: String) = system[metric].alignedTo(times)
    val memTotal = column("mem.total")
    val memUsed = column("mem.used")
    val memFree = column("mem.free")
    val swapTotal = column("swap.total")
    val swapUsed = column("swap.used")
    val load1 = column("load.1m")
    val load5 = column("load.5m")
    val load15 = column("load.15m")
    val sysRows =
        times.mapIndexed { i, t ->
            LlamaSwapSysStat(
                timestamp = t.toString(),
                cpuUtilPerCore = cores.map { it[i] },
                memTotalMb = memTotal[i] / BYTES_PER_MB,
                memUsedMb = memUsed[i] / BYTES_PER_MB,
                memFreeMb = memFree[i] / BYTES_PER_MB,
                swapTotalMb = swapTotal[i] / BYTES_PER_MB,
                swapUsedMb = swapUsed[i] / BYTES_PER_MB,
                loadAvg1 = load1[i],
                loadAvg5 = load5[i],
                loadAvg15 = load15[i],
            )
        }
    return LlamaSwapPerformance(
        enabled = enabled,
        gpuStats = gpuRows,
        sysStats = sysRows,
        waitingForModel = waitingForModel,
    )
}

/** Tick times of the first [preferred] metric with readings, else of the longest series. */
private fun timeline(
    metrics: Map<String, LlamaSwapPerfLine>,
    vararg preferred: String,
): List<Long> =
    preferred.firstNotNullOfOrNull { name -> metrics[name]?.t?.takeIf { it.isNotEmpty() } }
        ?: metrics.values
            .maxByOrNull { it.t.size }
            ?.t
            .orEmpty()

/**
 * This metric's value nearest in time to each of [times]; 0 (not reported) without readings.
 * One card's metrics can come from different monitors, whose timestamps differ slightly, so
 * neither equal lengths nor equal times can be assumed.
 */
private fun LlamaSwapPerfLine?.alignedTo(times: List<Long>): List<Double> {
    val size = if (this == null) 0 else minOf(t.size, v.size)
    if (this == null || size == 0) return List(times.size) { 0.0 }
    var j = 0
    return times.map { time ->
        while (j + 1 < size && abs(t[j + 1] - time) <= abs(t[j] - time)) j++
        v[j]
    }
}
