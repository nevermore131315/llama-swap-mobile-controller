package io.github.nevermore131315.llamaswapcontroller.data.llamaswap

import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class LlamaSwapPerformanceSeriesTest {
    private fun resource(name: String): String =
        requireNotNull(javaClass.classLoader?.getResource("llamaswap/$name")).readText()

    private val hour = 60 * 60 * 1000L

    /** Real `GET /api/performance` from llama-swap v282, trimmed to 2 ticks: 4 GPUs, 20 cores. */
    private val real by lazy { parsePerformance(resource("performance-v282-snapshot.json")) }

    @Test
    fun `real v282 capture becomes gpu and system history`() {
        val h = mergePerformance(PerformanceHistory(), real, hour)

        assertEquals(
            listOf(
                "NVIDIA GeForce RTX 3090",
                "NVIDIA GeForce RTX 3080",
                "NVIDIA GeForce RTX 3070",
                "NVIDIA GeForce RTX 4070 Ti SUPER",
            ),
            h.gpus.map { it.name },
        )
        assertEquals(listOf(0, 1, 2, 3), h.gpus.map { it.id })
        h.gpus.forEach { assertEquals(2, it.samples.size) }
        val gpu = h.gpus[0].latest!!
        assertEquals(34.5, gpu.tempC, 0.0)
        assertEquals(39.0, gpu.vramTempC, 0.0)
        assertEquals(33.0, gpu.fanPct, 0.0)
        assertEquals(120.7, gpu.powerW, 0.0)
        assertEquals(420.0, gpu.powerLimitW, 0.0)
        assertEquals(24576.0, gpu.memTotalMb, 0.0)
        assertEquals(43.0, gpu.memUsedMb, 1e-9)

        assertEquals(2, h.sys.size)
        val sys = h.sys.last()
        assertEquals(20, sys.cores)
        assertEquals(96395.6875, sys.memTotalMb, 1e-6)
        assertEquals(1.78, sys.load1, 0.0)
        // v278+ takes ?after= as unix milliseconds.
        assertEquals("1797982774926", h.newestTimestamp)
    }

    @Test
    fun `v265 capture still parses through the same entry point`() {
        val p = parsePerformance(resource("performance-v265-snapshot.json"))
        assertEquals(6, p.gpuStats.size)
        assertEquals(2, p.sysStats.size)
        assertTrue(p.waitingForModel.isEmpty())
    }

    @Test
    fun `metrics from monitors on different clocks are matched by nearest time`() {
        val p =
            parsePerformance(
                """{"enabled":true,"devices":[{"id":"g","kind":"gpu","index":0,"name":"A"}],"series":[""" +
                    """{"device":"g","metric":"gpu.util","t":[5000,10000,15000],"v":[1,2,3]},""" +
                    """{"device":"g","metric":"gpu.mem.temp","t":[9000,14000],"v":[50,60]}],""" +
                    """"waitingForModel":["nvidia-smi"]}""",
            )
        assertEquals(listOf(1.0, 2.0, 3.0), p.gpuStats.map { it.gpuUtilPct })
        assertEquals(listOf(50.0, 50.0, 60.0), p.gpuStats.map { it.vramTempC })
        assertEquals(listOf(0.0, 0.0, 0.0), p.gpuStats.map { it.tempC })
        assertEquals(listOf("nvidia-smi"), p.waitingForModel)
    }

    @Test
    fun `cards sharing an index stay separate`() {
        val p =
            parsePerformance(
                """{"enabled":true,"devices":[{"id":"a","kind":"gpu","name":"A"},""" +
                    """{"id":"b","kind":"gpu","name":"B"}],""" +
                    """"series":[{"device":"a","metric":"gpu.util","t":[5000],"v":[1]},""" +
                    """{"device":"b","metric":"gpu.util","t":[5000],"v":[2]}]}""",
            )
        val h = mergePerformance(PerformanceHistory(), p, hour)
        assertEquals(listOf("a", "b"), h.gpus.map { it.key })
        assertEquals(listOf(1.0, 2.0), h.gpus.map { it.latest!!.utilPct })
    }

    @Test
    fun `system without cpu series has unknown cpu`() {
        val p =
            parsePerformance(
                """{"enabled":true,"devices":[{"id":"system","kind":"system"}],""" +
                    """"series":[{"device":"system","metric":"mem.used","t":[5000],"v":[1048576]}]}""",
            )
        val sys = mergePerformance(PerformanceHistory(), p, hour).sys.single()
        assertNull(sys.cpuPct)
        assertEquals(1.0, sys.memUsedMb, 0.0)
    }

    @Test
    fun `an enabled body in an unknown shape fails instead of looking empty`() {
        assertThrows(SerializationException::class.java) { parsePerformance("""{"enabled":true,"v3":[]}""") }
        assertThrows(SerializationException::class.java) { parsePerformance("[]") }
    }
}
