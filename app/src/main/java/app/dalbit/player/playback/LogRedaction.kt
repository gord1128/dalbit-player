package app.dalbit.player.playback

/**
 * Network URLs in engine logs carry stream tokens, file names and, for network folders, credentials.
 * Matches http/https/smb/dav/davs URLs: optional userinfo, the host, and any path/query/fragment.
 * File names contain spaces, so a path runs to the end of the line or a closing quote.
 */
private val urlPattern = Regex("""(?i)\b(https?|smb|davs?)://(?:[^\s/?#@]*@)?([^\s/?#]+)([/?#][^'"\r\n]*)?""")

/** Keeps the scheme and host of every URL in [text] and replaces everything after them with /<가림>. */
fun redactLogUrls(text: String): String = urlPattern.replace(text) { match ->
    val scheme = match.groupValues[1]
    val host = match.groupValues[2]
    if (match.groupValues[3].isEmpty()) "$scheme://$host" else "$scheme://$host/<가림>"
}
