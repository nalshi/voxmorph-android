package com.voxmorph.ai.audio

import java.io.File

/**
 * Reads Snapdragon / Android thermal zones cleanly without requiring root privileges.
 * Motorola Edge 30 Pro exposes CPU/SoC thermals under `/sys/class/thermal/thermal_zone*`.
 */
object DeviceTelemetry {

    private val preferredTypes = setOf("cpuss", "cpu", "tsens", "soc", "ap", "skin")

    @Volatile
    private var cachedZoneFile: File? = null

    fun readCpuTempCelsius(): Float? {
        val zoneFile = cachedZoneFile ?: findBestThermalZone().also { cachedZoneFile = it }
        return zoneFile?.let { readTempFromFile(it) }
    }

    private fun findBestThermalZone(): File? {
        return try {
            val base = File("/sys/class/thermal")
            if (!base.exists() || !base.canRead()) return null
            val zones = base.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return null

            var fallback: File? = null
            for (zone in zones) {
                val typeFile = File(zone, "type")
                val tempFile = File(zone, "temp")
                if (!tempFile.canRead()) continue
                val reading = readTempFromFile(tempFile) ?: continue
                if (reading !in 15f..110f) continue

                val typeName = runCatching { typeFile.readText().trim().lowercase() }.getOrDefault("")
                if (preferredTypes.any { typeName.contains(it) }) {
                    return tempFile
                }
                if (fallback == null) {
                    fallback = tempFile
                }
            }
            fallback
        } catch (_: SecurityException) {
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun readTempFromFile(file: File): Float? {
        return try {
            val raw = file.readText().trim().toFloatOrNull() ?: return null
            when {
                raw > 1000f -> raw / 1000f
                raw > 100f -> raw / 10f
                else -> raw
            }
        } catch (_: Throwable) {
            null
        }
    }
}
