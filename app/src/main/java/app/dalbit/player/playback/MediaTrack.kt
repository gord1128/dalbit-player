package app.dalbit.player.playback

/** IDs are unique within a type, not across the entire media file. */
data class MediaTrack(
    val id: Long,
    val type: String,
    val title: String,
    val language: String?,
    val selected: Boolean,
    val external: Boolean,
    val externalFilename: String? = null,
) {
    fun displayTitle(): String = title.ifBlank { language ?: "트랙 $id" }
}
