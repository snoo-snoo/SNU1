package com.snoo.snu1.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ToolheadInfo(
    val index: Int = 0,
    val label: String = "T1",
    val loaded: Boolean = false,
    val material: String = "PLA",
    @SerialName("sub_type") val subType: String? = null,
    val vendor: String? = null,
    @SerialName("color_hex") val colorHex: String = "#808080",
    val temperature: Double? = null,
    val target: Double? = null,
)

@Serializable
data class PrinterStatus(
    val online: Boolean = false,
    @SerialName("printer_url") val printerUrl: String = "",
    val state: String = "offline",
    val filename: String? = null,
    val progress: Double = 0.0,
    @SerialName("print_duration_sec") val printDurationSec: Int = 0,
    @SerialName("estimated_remaining_sec") val estimatedRemainingSec: Int? = null,
    @SerialName("bed_temp") val bedTemp: Double? = null,
    @SerialName("bed_target") val bedTarget: Double? = null,
    val toolheads: List<ToolheadInfo> = emptyList(),
    val error: String? = null,
)

@Serializable
data class ImportedFile(
    @SerialName("file_id") val fileId: String,
    val filename: String,
    val extension: String,
    @SerialName("size_bytes") val sizeBytes: Long? = null,
)

@Serializable
data class ImportUrlRequest(val url: String)

@Serializable
data class ImportUrlResponse(
    val source: String,
    val title: String,
    @SerialName("source_url") val sourceUrl: String,
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
    val files: List<ImportedFile> = emptyList(),
)

@Serializable
data class SliceFromImportRequest(
    @SerialName("file_id") val fileId: String,
    val toolhead: Int = 0,
    val material: String? = null,
    val quality: String = "standard",
    val supports: String = "none",
    val infill: Int = 15,
    val copies: Int = 1,
    @SerialName("auto_orient") val autoOrient: Boolean = true,
)

@Serializable
data class SliceJobResponse(
    @SerialName("job_id") val jobId: String,
    val filename: String,
    @SerialName("gcode_filename") val gcodeFilename: String,
    val toolhead: Int = 0,
    val material: String = "PLA",
    val quality: String = "standard",
    val supports: String = "none",
    val infill: Int = 15,
    val copies: Int = 1,
    @SerialName("print_time_sec") val printTimeSec: Int? = null,
    @SerialName("print_time_text") val printTimeText: String? = null,
    @SerialName("filament_grams") val filamentGrams: Double? = null,
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
    val warnings: List<String> = emptyList(),
)

@Serializable
data class SendJobRequest(val start: Boolean = false)

@Serializable
data class SendJobResponse(
    val ok: Boolean = false,
    @SerialName("job_id") val jobId: String = "",
    @SerialName("remote_filename") val remoteFilename: String = "",
    val started: Boolean = false,
    val message: String = "",
)

@Serializable
data class ControlResponse(
    val ok: Boolean = false,
    val action: String = "",
    val message: String = "",
)

@Serializable
data class ApiErrorDetail(val detail: String? = null)
