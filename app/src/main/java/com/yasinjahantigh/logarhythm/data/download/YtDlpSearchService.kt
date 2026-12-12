package com.yasinjahantigh.logarhythm.data.download

import com.yasinjahantigh.logarhythm.domain.model.DownloadErrorKind
import com.yasinjahantigh.logarhythm.domain.model.DownloadSearchResult
import com.yasinjahantigh.logarhythm.domain.model.DownloadSource
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Disabled external search provider: We Listen! no longer ships yt-dlp or any
 * online catalog search. It always returns an empty result set.
 */
@Singleton
class YtDlpSearchService @Inject constructor() : ExternalMusicSearchProvider {

    override suspend fun search(
        query: String,
        sources: Set<DownloadSource>
    ): ExternalSearchOutcome = ExternalSearchOutcome(
        results = emptyList(),
        failure = DownloadErrorKind.RUNTIME
    )

    override suspend fun searchSoundCloud(query: String): List<DownloadSearchResult> = emptyList()

    override suspend fun searchSoundCloudOutcome(query: String): ExternalSearchOutcome =
        ExternalSearchOutcome(results = emptyList(), failure = DownloadErrorKind.RUNTIME)
}
