package app.dalbit.player.playback

import android.net.Uri

/** A video in the folder of the one being played, used for next/previous episode navigation. */
data class Episode(val uri: Uri, val name: String)

/** Video extensions and the folder order shared by local and SMB episode lists. */
object VideoFiles {
    val EXTENSIONS: Set<String> = setOf("mkv", "mp4", "m4v", "avi", "mov", "webm", "ts", "m2ts", "wmv", "flv")

    /** True when the name ends with a video extension, case-insensitively; a bare extension is not a video. */
    fun isVideo(name: String): Boolean {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return false
        return name.substring(dot + 1).lowercase() in EXTENSIONS
    }

    /**
     * Orders names naturally: digit runs compare by length after dropping leading zeros, then
     * lexicographically (no integer conversion, so long numbers cannot overflow); other characters
     * compare case-insensitively.
     */
    val naturalOrder: Comparator<String> = Comparator { left, right -> compareNatural(left, right) }

    private fun compareNatural(left: String, right: String): Int {
        var i = 0
        var j = 0
        while (i < left.length && j < right.length) {
            val leftChar = left[i]
            val rightChar = right[j]
            if (leftChar in '0'..'9' && rightChar in '0'..'9') {
                val leftStart = i
                while (i < left.length && left[i] in '0'..'9') i++
                val rightStart = j
                while (j < right.length && right[j] in '0'..'9') j++
                val leftDigits = left.substring(leftStart, i).trimStart('0')
                val rightDigits = right.substring(rightStart, j).trimStart('0')
                if (leftDigits.length != rightDigits.length) return leftDigits.length - rightDigits.length
                val compared = leftDigits.compareTo(rightDigits)
                if (compared != 0) return compared
            } else {
                val compared = leftChar.lowercaseChar().compareTo(rightChar.lowercaseChar())
                if (compared != 0) return compared
                i++
                j++
            }
        }
        return (left.length - i) - (right.length - j)
    }
}
