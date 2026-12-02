package com.playly.player.data.library

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale

/**
 * The localized unit patterns of the track details card (2.1 stage 5). The UI fills it from string
 * resources; the English defaults keep unit tests short.
 */
data class DetailUnits(
    val kbps: String = "%1\$d kbps",
    val khz: String = "%1\$s kHz",
    val bits: String = "%1\$d-bit",
    val bytes: String = "%1\$s B",
    val kilobytes: String = "%1\$s kB",
    val megabytes: String = "%1\$s MB",
    val gigabytes: String = "%1\$s GB",
    val hoursMinutes: String = "%1\$d h %2\$d min",
    val hours: String = "%1\$d h",
    val minutes: String = "%1\$d min",
    val seconds: String = "%1\$d s",
    val today: String = "Today",
    val yesterday: String = "Yesterday",
)

/** The format tile: the container ("M4A") and, when it says something more, the codec ("AAC"). */
data class FormatInfo(val format: String?, val codec: String?)

/**
 * Pure text of the track details card. Every function returns null for an unknown value, and the
 * card shows [DASH] instead, so a file that could not be read never breaks the card.
 */
object TrackDetailsFormat {
    const val DASH = "—"
    const val SEPARATOR = " · "

    /** [text] itself, or [DASH] when it is missing or blank. */
    fun orDash(text: String?): String = text?.takeIf { it.isNotBlank() } ?: DASH

    /** "FLAC", "M4A"…: the file extension (up to 5 letters), else the MIME subtype, with the codec when it differs. */
    fun format(fileName: String, mimeType: String?, codecMime: String?): FormatInfo {
        val extension = fileName.substringAfterLast('.', "").trim().takeIf { it.isNotEmpty() && it.length <= 5 }
        val container = (extension ?: mimeType?.substringAfter('/', "")?.removePrefix("x-")?.takeIf { it.isNotBlank() })?.uppercase()
        val codec = TrackDetailsRules.codecName(codecMime)
        return when {
            container == null -> FormatInfo(codec, null)
            codec == null || codec.equals(container, ignoreCase = true) -> FormatInfo(container, null)
            else -> FormatInfo(container, codec)
        }
    }

    /** "320 kbps"; null when unknown or not positive. */
    fun bitrate(bps: Int?, units: DetailUnits, locale: Locale): String? =
        bps?.takeIf { it > 0 }?.let { units.kbps.format(locale, TrackDetailsRules.kbps(it)) }

    /** "44.1 kHz · 16-bit", or whichever half is known; null when neither is. */
    fun quality(sampleRateHz: Int?, bitsPerSample: Int?, units: DetailUnits, locale: Locale): String? {
        val rate = sampleRateHz?.takeIf { it > 0 }?.let { units.khz.format(locale, TrackDetailsRules.khz(it, locale)) }
        val bits = bitsPerSample?.takeIf { it > 0 }?.let { units.bits.format(locale, it) }
        return listOfNotNull(rate, bits).takeIf { it.isNotEmpty() }?.joinToString(SEPARATOR)
    }

    /**
     * File size in decimal units like Android's own formatter: "512 B", "8.4 MB", "124 MB",
     * "1.2 GB" (one decimal below 100, the locale's separator). Null for an unknown (0) size.
     */
    fun size(bytes: Long, units: DetailUnits, locale: Locale): String? {
        if (bytes <= 0) return null
        if (bytes < 1000) return units.bytes.format(locale, bytes.toString())
        var value = bytes / 1000.0
        var pattern = units.kilobytes
        for (next in listOf(units.megabytes, units.gigabytes)) {
            if (value < 999.95) break
            value /= 1000.0
            pattern = next
        }
        val number = DecimalFormat(if (value < 99.95) "0.#" else "0", DecimalFormatSymbols.getInstance(locale)).format(value)
        return pattern.format(locale, number)
    }

    /** Total listening time: "45 s", "12 min", "2 h", "1 h 5 min"; null when nothing was heard. */
    fun listened(ms: Long, units: DetailUnits, locale: Locale): String? {
        val totalSeconds = ms / 1000
        if (totalSeconds <= 0) return null
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        return when {
            hours > 0 && minutes > 0 -> units.hoursMinutes.format(locale, hours, minutes)
            hours > 0 -> units.hours.format(locale, hours)
            minutes > 0 -> units.minutes.format(locale, minutes)
            else -> units.seconds.format(locale, totalSeconds)
        }
    }

    /**
     * When the track was last heard: "Today", "Yesterday", else the [date] text. [day] and
     * [today] are local epoch days (listening_days); null when it was never played.
     */
    fun lastPlayed(day: Long?, today: Long, units: DetailUnits, date: (LocalDate) -> String): String? = when (day) {
        null -> null
        today -> units.today
        today - 1 -> units.yesterday
        else -> date(LocalDate.ofEpochDay(day))
    }

    /** "Music/Album/Song.flac": the volume-relative folder and the file name. */
    fun path(folderPath: String?, fileName: String): String {
        val folder = folderPath?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() } ?: return fileName
        return "$folder/$fileName"
    }
}
