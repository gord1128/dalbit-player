package app.dalbit.player.playback

/** IDs are unique within a type, not across the entire media file. */
data class MediaTrack(
    val id: Long,
    val type: String,
    val title: String,
    val language: String?,
    /** Primary selection only; a secondary subtitle reports [secondary] instead. */
    val selected: Boolean,
    val external: Boolean,
    val externalFilename: String? = null,
    val codec: String? = null,
    val channels: Int? = null,
    val isDefault: Boolean = false,
    val forced: Boolean = false,
    val secondary: Boolean = false,
) {
    fun displayTitle(): String = title.ifBlank { TrackLabels.koreanName(language) ?: "트랙 $id" }
}
