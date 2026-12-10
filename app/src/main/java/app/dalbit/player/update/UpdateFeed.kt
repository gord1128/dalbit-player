package app.dalbit.player.update

import app.dalbit.player.BuildConfig
import java.io.IOException
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/** Raw feed response: [Body] holds the JSON, [NotFound] means no release is published yet. */
sealed interface FeedResponse {
    data class Body(val json: String) : FeedResponse
    data object NotFound : FeedResponse
    data class Failure(val message: String) : FeedResponse
}

/** Fetching is a function so tests can replace the network. */
fun interface FeedFetcher {
    fun fetch(url: String): FeedResponse
}

/** GitHub release feed over OkHttp; 404 is a normal answer (the repo has no published release). */
class HttpFeedFetcher(private val client: OkHttpClient = UpdateFeed.client()) : FeedFetcher {
    override fun fetch(url: String): FeedResponse = try {
        if (!UpdateFeed.isAllowedUrl(url)) throw IllegalArgumentException("plain http feed")
        val request = Request.Builder().url(url).header("Accept", UpdateFeed.GITHUB_ACCEPT).build()
        client.newCall(request).execute().use { response ->
            when {
                response.code == 404 -> FeedResponse.NotFound
                response.code == 403 || response.code == 429 -> FeedResponse.Failure(UpdateFeed.RATE_LIMITED)
                !response.isSuccessful -> FeedResponse.Failure(UpdateFeed.CHECK_FAILED)
                else -> response.body?.string()?.let(FeedResponse::Body)
                    ?: FeedResponse.Failure(UpdateFeed.CHECK_FAILED)
            }
        }
    } catch (e: IOException) {
        FeedResponse.Failure(UpdateFeed.CHECK_FAILED)
    } catch (e: IllegalArgumentException) {
        FeedResponse.Failure(UpdateFeed.CHECK_FAILED)
    }
}

/** Release JSON and version comparison. */
object UpdateFeed {
    const val GITHUB_ACCEPT = "application/vnd.github+json"
    const val CHECK_FAILED = "업데이트를 확인할 수 없습니다"
    const val RATE_LIMITED = "GitHub가 요청을 잠시 막았습니다. 나중에 다시 확인해 주세요"

    /** Release builds only talk https, and never follow a redirect from https down to http. */
    fun isAllowedUrl(url: String): Boolean = BuildConfig.DEBUG || url.startsWith("https://")

    fun client(): OkHttpClient = OkHttpClient.Builder().followSslRedirects(false).build()

    const val NO_APK = "이 릴리스에 APK가 없습니다"
    const val INVALID_RELEASE = "릴리스 정보를 읽을 수 없습니다"
    const val INVALID_VERSION = "버전을 읽을 수 없습니다"

    sealed interface Parsed {
        data class Release(val info: ReleaseInfo) : Parsed
        data object NoApk : Parsed
        data class Invalid(val message: String) : Parsed
    }

    fun parse(json: String): Parsed {
        val root = runCatching { JSONObject(json) }.getOrNull()
            ?: return Parsed.Invalid(INVALID_RELEASE)
        val tag = root.optString("tag_name").trim()
        if (tag.isEmpty()) return Parsed.Invalid(INVALID_RELEASE)
        val assets = root.optJSONArray("assets") ?: JSONArray()
        val apk = (0 until assets.length())
            .mapNotNull { assets.optJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
            ?: return Parsed.NoApk
        val apkUrl = apk.optString("browser_download_url")
        if (apkUrl.isEmpty()) return Parsed.Invalid(INVALID_RELEASE)
        return Parsed.Release(
            ReleaseInfo(
                version = normalizeTag(tag),
                apkUrl = apkUrl,
                apkBytes = apk.optLong("size", 0L).takeIf { it > 0L },
                notes = if (root.isNull("body")) "" else root.optString("body"),
                pageUrl = root.optString("html_url"),
            )
        )
    }

    /** Drops the leading v/V of a release tag. */
    fun normalizeTag(tag: String): String = tag.trim().removePrefix("v").removePrefix("V")

    /** Drops the build suffix ("0.1.0-debug" -> "0.1.0"). */
    fun stripBuildSuffix(versionName: String): String = versionName.substringBefore('-')

    /** Dot-separated integers, or null when any part is not a number. */
    fun parts(version: String): List<Int>? {
        if (version.isEmpty()) return null
        return version.split('.').map { it.toIntOrNull() ?: return null }
    }

    /** Missing parts count as 0; equal versions are not newer. */
    fun isNewer(available: List<Int>, installed: List<Int>): Boolean {
        for (index in 0 until maxOf(available.size, installed.size)) {
            val candidate = available.getOrElse(index) { 0 }
            val current = installed.getOrElse(index) { 0 }
            if (candidate != current) return candidate > current
        }
        return false
    }
}
