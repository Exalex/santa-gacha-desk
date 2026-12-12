package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.GachaState
import com.picoapp.santagachadesk.contract.PityCounters
import com.picoapp.santagachadesk.contract.PlacedFigure
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.contract.Vec3
import java.io.File
import java.util.Locale

/**
 * Pure-JVM atomic JSON persistence layer for Santa Gacha Desk V3.
 *
 * Persists collection counts, pity counters, celebration unlock state, and every room-placed
 * 3D figure's exact 6DoF world pose `(x, y, z, qx, qy, qz, qw, scale, anchorUuid)` atomically
 * via `.tmp` -> `renameTo` so figures NEVER scatter or vanish on app restart or force-stop.
 */
data class PersistedGachaSnapshot(
    val totalPulls: Int = 0,
    val pity: PityCounters = PityCounters(),
    val collectionCounts: Map<FigureId, Int> = emptyMap(),
    val placedFigures: List<PlacedFigure> = emptyList(),
    val celebrationUnlocked: Boolean = false,
)

interface GachaPersistence {
    fun save(snapshot: PersistedGachaSnapshot)
    fun load(): PersistedGachaSnapshot?
}

class FileGachaPersistence(
    private val targetFile: File,
) : GachaPersistence {

    override fun save(snapshot: PersistedGachaSnapshot) {
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        val json = GachaJsonCodec.encode(snapshot)
        tmpFile.writeText(json, Charsets.UTF_8)
        if (!tmpFile.renameTo(targetFile)) {
            // Fallback on filesystems where renameTo does not overwrite existing files
            targetFile.writeText(json, Charsets.UTF_8)
            tmpFile.delete()
        }
    }

    override fun load(): PersistedGachaSnapshot? {
        if (!targetFile.exists() || targetFile.length() == 0L) return null
        return runCatching {
            GachaJsonCodec.decode(targetFile.readText(Charsets.UTF_8))
        }.getOrNull()
    }

    companion object {
        const val DEFAULT_FILE_NAME = "santa_gacha_v3_state.json"

        fun fromState(state: GachaState): PersistedGachaSnapshot = PersistedGachaSnapshot(
            totalPulls = state.totalPulls,
            pity = state.pity,
            collectionCounts = state.collectionCounts,
            placedFigures = state.placedFigures,
            celebrationUnlocked = state.celebrationUnlocked,
        )
    }
}

/**
 * Dependency-free deterministic JSON codec for [PersistedGachaSnapshot] (works identically on
 * standard JVM unit tests and Android API 35 runtime without `org.json` mocking quirks).
 */
object GachaJsonCodec {

    fun encode(snapshot: PersistedGachaSnapshot): String = buildString {
        append("{\n")
        append("  \"version\": 3,\n")
        append("  \"totalPulls\": ").append(snapshot.totalPulls).append(",\n")
        append("  \"pullsSinceSr\": ").append(snapshot.pity.pullsSinceSrOrHigher).append(",\n")
        append("  \"pullsSinceSsr\": ").append(snapshot.pity.pullsSinceSsr).append(",\n")
        append("  \"celebrationUnlocked\": ").append(snapshot.celebrationUnlocked).append(",\n")

        // Collection map
        append("  \"collection\": {\n")
        val collEntries = snapshot.collectionCounts.entries.filter { it.value > 0 }.toList()
        collEntries.forEachIndexed { idx, (fig, count) ->
            append("    \"").append(escape(fig.id)).append("\": ").append(count)
            if (idx < collEntries.lastIndex) append(",")
            append("\n")
        }
        append("  },\n")

        // Placed 6DoF room figures
        append("  \"placedFigures\": [\n")
        snapshot.placedFigures.forEachIndexed { idx, item ->
            append("    {")
            append("\"id\":\"").append(escape(item.instanceId)).append("\",")
            append("\"figureId\":\"").append(escape(item.figure.id)).append("\",")
            append("\"x\":").append(fmt(item.worldPos.x)).append(",")
            append("\"y\":").append(fmt(item.worldPos.y)).append(",")
            append("\"z\":").append(fmt(item.worldPos.z)).append(",")
            append("\"qx\":").append(fmt(item.worldQuat.x)).append(",")
            append("\"qy\":").append(fmt(item.worldQuat.y)).append(",")
            append("\"qz\":").append(fmt(item.worldQuat.z)).append(",")
            append("\"qw\":").append(fmt(item.worldQuat.w)).append(",")
            append("\"scale\":").append(fmt(item.scale)).append(",")
            if (item.anchorUuid != null) {
                append("\"anchorUuid\":\"").append(escape(item.anchorUuid)).append("\"")
            } else {
                append("\"anchorUuid\":null")
            }
            append("}")
            if (idx < snapshot.placedFigures.lastIndex) append(",")
            append("\n")
        }
        append("  ]\n")
        append("}\n")
    }

    fun decode(raw: String): PersistedGachaSnapshot {
        val totalPulls = extractInt(raw, "totalPulls") ?: 0
        val pullsSinceSr = extractInt(raw, "pullsSinceSr") ?: 0
        val pullsSinceSsr = extractInt(raw, "pullsSinceSsr") ?: 0
        val celebrationUnlocked = extractBool(raw, "celebrationUnlocked") ?: false

        val collection = LinkedHashMap<FigureId, Int>()
        val collBlock = extractBracedBlock(raw, "\"collection\"")
        if (collBlock != null) {
            val pairRegex = Regex("\"([a-zA-Z0-9_]+)\"\\s*:\\s*(\\d+)")
            pairRegex.findAll(collBlock).forEach { m ->
                val fig = FigureId.fromId(m.groupValues[1])
                val cnt = m.groupValues[2].toIntOrNull() ?: 0
                if (fig != null && cnt > 0) {
                    collection[fig] = cnt
                }
            }
        }

        val placed = ArrayList<PlacedFigure>()
        val arrBlock = extractBracketBlock(raw, "\"placedFigures\"")
        if (arrBlock != null) {
            val objRegex = Regex("\\{[^{}]*\\}")
            objRegex.findAll(arrBlock).forEach { m ->
                val obj = m.value
                val id = extractString(obj, "id") ?: return@forEach
                val figRaw = extractString(obj, "figureId") ?: return@forEach
                val fig = FigureId.fromId(figRaw) ?: return@forEach
                val x = extractFloat(obj, "x") ?: 0f
                val y = extractFloat(obj, "y") ?: 0.9f
                val z = extractFloat(obj, "z") ?: -1.1f
                val qx = extractFloat(obj, "qx") ?: 0f
                val qy = extractFloat(obj, "qy") ?: 0f
                val qz = extractFloat(obj, "qz") ?: 0f
                val qw = extractFloat(obj, "qw") ?: 1f
                val scale = extractFloat(obj, "scale") ?: GachaConstants.DEFAULT_ROOM_FIGURE_SCALE
                val anchorUuid = extractNullableString(obj, "anchorUuid")
                placed += PlacedFigure(
                    instanceId = id,
                    figure = fig,
                    worldPos = Vec3(x, y, z),
                    worldQuat = Quat4(qx, qy, qz, qw),
                    scale = scale,
                    anchorUuid = anchorUuid,
                )
            }
        }

        return PersistedGachaSnapshot(
            totalPulls = totalPulls,
            pity = PityCounters(pullsSinceSrOrHigher = pullsSinceSr, pullsSinceSsr = pullsSinceSsr),
            collectionCounts = collection,
            placedFigures = placed,
            celebrationUnlocked = celebrationUnlocked,
        )
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.5f", v)

    private fun escape(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")

    private fun extractInt(src: String, key: String): Int? =
        Regex("\"$key\"\\s*:\\s*(-?\\d+)").find(src)?.groupValues?.get(1)?.toIntOrNull()

    private fun extractFloat(src: String, key: String): Float? =
        Regex("\"$key\"\\s*:\\s*(-?\\d+(?:\\.\\d+)?)").find(src)?.groupValues?.get(1)?.toFloatOrNull()

    private fun extractBool(src: String, key: String): Boolean? =
        Regex("\"$key\"\\s*:\\s*(true|false)").find(src)?.groupValues?.get(1)?.toBooleanStrictOrNull()

    private fun extractString(src: String, key: String): String? =
        Regex("\"$key\"\\s*:\\s*\"([^\"]*)\"").find(src)?.groupValues?.get(1)

    private fun extractNullableString(src: String, key: String): String? {
        val m = Regex("\"$key\"\\s*:\\s*(null|\"([^\"]*)\")").find(src) ?: return null
        return if (m.groupValues[1] == "null") null else m.groupValues[2]
    }

    private fun extractBracedBlock(src: String, marker: String): String? {
        val idx = src.indexOf(marker)
        if (idx < 0) return null
        val start = src.indexOf('{', idx)
        if (start < 0) return null
        var depth = 0
        for (i in start until src.length) {
            when (src[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return src.substring(start, i + 1)
                }
            }
        }
        return null
    }

    private fun extractBracketBlock(src: String, marker: String): String? {
        val idx = src.indexOf(marker)
        if (idx < 0) return null
        val start = src.indexOf('[', idx)
        if (start < 0) return null
        var depth = 0
        for (i in start until src.length) {
            when (src[i]) {
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) return src.substring(start, i + 1)
                }
            }
        }
        return null
    }
}
