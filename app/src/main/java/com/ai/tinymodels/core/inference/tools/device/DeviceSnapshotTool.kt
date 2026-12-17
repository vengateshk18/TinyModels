package com.ai.tinymodels.core.inference.tools.device

import com.ai.tinymodels.core.inference.tools.ChatTool
import com.ai.tinymodels.core.inference.tools.ToolSpec
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** One reading of the phone's state. Null fields could not be read on this device. */
data class DeviceSnapshot(
    val measuredAt: ZonedDateTime,
    val ramTotalBytes: Long,
    val ramAvailableBytes: Long,
    val lowMemory: Boolean,
    val storageTotalBytes: Long,
    val storageFreeBytes: Long,
    val batteryPercent: Int?,
    val charging: Boolean?,
    val batteryCelsius: Double?,
    /** `PowerManager.THERMAL_STATUS_*`: 0 none … 6 shutdown. */
    val thermalStatus: Int?,
)

/** Plain sentences the model can quote, each reading tied to when it was taken. */
object DeviceSnapshotFormat {
    private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
    private val HEAT = listOf("normal", "light", "moderate", "severe", "critical", "emergency", "shutdown")

    fun format(snapshot: DeviceSnapshot): String = buildString {
        val at = snapshot.measuredAt
        appendLine("Measured on this phone at ${at.format(TIME)} on ${at.toLocalDate()} (${at.zone.id}).")
        append("Memory (RAM): ${size(snapshot.ramAvailableBytes)} free of ${size(snapshot.ramTotalBytes)}")
        append(" (${used(snapshot.ramTotalBytes, snapshot.ramAvailableBytes)}% in use).")
        if (snapshot.lowMemory) append(" Android reports low memory.")
        appendLine()
        append("Storage: ${size(snapshot.storageFreeBytes)} free of ${size(snapshot.storageTotalBytes)}")
        appendLine(" (${used(snapshot.storageTotalBytes, snapshot.storageFreeBytes)}% in use).")
        val battery = listOfNotNull(
            snapshot.batteryPercent?.let { "$it%" },
            snapshot.charging?.let { if (it) "charging" else "not charging" },
            snapshot.batteryCelsius?.let { "${BigDecimal(it).setScale(1, RoundingMode.HALF_UP).toPlainString()} °C" },
        )
        appendLine("Battery: ${if (battery.isEmpty()) "not available" else battery.joinToString(", ")}.")
        val heat = snapshot.thermalStatus?.let { HEAT.getOrNull(it) }
        append(
            when (heat) {
                null -> "Heat: not available."
                "normal" -> "Heat: normal."
                else -> "Heat: $heat; the phone may slow down to cool off."
            }
        )
    }

    /** Decimal units, as Android's Settings shows them. */
    private fun size(bytes: Long): String {
        if (bytes < 1_000_000_000) return "${(bytes / 1_000_000.0).roundToInt()} MB"
        val gigabytes = BigDecimal(bytes).divide(BigDecimal(1_000_000_000)).setScale(1, RoundingMode.HALF_UP)
        return "${gigabytes.stripTrailingZeros().toPlainString()} GB"
    }

    private fun used(total: Long, free: Long): Int =
        if (total <= 0) 0 else ((total - free) * 100.0 / total).roundToInt().coerceIn(0, 100)
}

/** The model-facing device snapshot. Reads fresh every call; needs no permission. */
class DeviceSnapshotTool(private val read: suspend () -> DeviceSnapshot) : ChatTool {
    override val spec = ToolSpec(
        name = NAME,
        description = "Read this phone's current free memory (RAM), free storage, battery level, charging state, " +
            "battery temperature and heat level, with the time they were measured. Use it for questions about the phone.",
        parameters = emptyList()
    )

    override suspend fun run(arguments: Map<String, String>): String = DeviceSnapshotFormat.format(read())

    companion object {
        const val NAME = "device_snapshot"
    }
}
