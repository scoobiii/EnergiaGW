package com.example.telemetry

import com.example.harness.validation.HarnessIntentValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Fetches real public download counts from the GitHub Releases API
 * for `latest` (APK) and `snapshots` (data manifest). Zero mock data.
 */
class GitHubReleasesClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) {

    companion object {
        const val REPO_SLUG = "scoobiii/EnergiaGW"
        val DEFAULT_TAGS = listOf("latest", "snapshots")
        fun releaseTagUrl(tag: String): String =
            "https://api.github.com/repos/$REPO_SLUG/releases/tags/$tag"
    }

    suspend fun fetchDownloadStats(
        tags: List<String> = DEFAULT_TAGS,
        urlBuilder: (String) -> String = ::releaseTagUrl
    ): GitHubDownloadsStatus = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val loaded = mutableListOf<GitHubReleaseStats>()
        val errors = mutableListOf<String>()

        for (tag in tags) {
            val rawUrl = urlBuilder(tag)
            val validated = HarnessIntentValidator.validateEndpoint(rawUrl)
            if (validated == null) {
                errors += "$tag: URL rejeitada (use HTTPS ou loopback)."
                continue
            }
            val result = fetchSingleRelease(tag, validated)
            result.fold(
                onSuccess = { loaded += it },
                onFailure = { err -> errors += "$tag: ${err.localizedMessage ?: err.javaClass.simpleName}" }
            )
        }

        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        if (loaded.isEmpty()) {
            val reason = errors.joinToString(" · ").ifBlank { "Nenhuma release retornada." }
            GitHubDownloadsStatus.Error(reason)
        } else {
            GitHubDownloadsStatus.Loaded(
                releases = loaded,
                totalDownloadsAll = loaded.sumOf { it.totalDownloads },
                fetchedAtMillis = System.currentTimeMillis(),
                latencyMs = elapsed,
                partialError = errors.takeIf { it.isNotEmpty() }?.joinToString(" · ")
            )
        }
    }

    private fun fetchSingleRelease(tag: String, url: String): Result<GitHubReleaseStats> = runCatching {
        val req = Request.Builder()
            .url(url)
            .get()
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MatrizBR-Android/1.1")
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (resp.code == 403) {
                throw IllegalStateException("Limite da API do GitHub (HTTP 403) — tente mais tarde.")
            }
            if (!resp.isSuccessful) {
                throw IllegalStateException("HTTP ${resp.code}")
            }
            parseReleaseJson(tag, body).getOrThrow()
        }
    }

    fun parseReleaseJson(fallbackTag: String, rawJson: String): Result<GitHubReleaseStats> {
        val obj = runCatching { JSONObject(rawJson) }.getOrElse {
            return Result.failure(IllegalArgumentException("JSON inválido retornado pela API do GitHub."))
        }
        val assetsArr = obj.optJSONArray("assets")
            ?: return Result.failure(IllegalArgumentException("Resposta sem campo 'assets'."))

        val assets = (0 until assetsArr.length()).mapNotNull { i ->
            val a = assetsArr.optJSONObject(i) ?: return@mapNotNull null
            GitHubReleaseAsset(
                name = a.optString("name"),
                downloadCount = a.optInt("download_count", 0),
                sizeBytes = a.optLong("size", 0L),
                updatedAt = a.optString("updated_at")
            )
        }
        return Result.success(
            GitHubReleaseStats(
                tag = obj.optString("tag_name").ifBlank { fallbackTag },
                releaseName = obj.optString("name").ifBlank { fallbackTag },
                publishedAt = obj.optString("published_at"),
                totalDownloads = assets.sumOf { it.downloadCount },
                assets = assets
            )
        )
    }
}
