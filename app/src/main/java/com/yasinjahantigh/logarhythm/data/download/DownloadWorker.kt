package com.yasinjahantigh.logarhythm.data.download

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.yasinjahantigh.logarhythm.data.analytics.AppLog
import com.yasinjahantigh.logarhythm.data.room.DownloadDao
import com.yasinjahantigh.logarhythm.domain.model.DownloadErrorKind
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/**
 * We Listen! is an offline app. The online downloader was removed in
 * Fase 1 (no yt-dlp, Deezer, iTunes or Saavn pipeline), so any stale
 * queued work fails cleanly instead of performing network I/O.
 */
@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val dao: DownloadDao,
    private val workspace: DownloadWorkspace
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val id = inputData.getString(EXTRA_ID).orEmpty()
        if (id.isBlank()) return Result.failure()

        AppLog.w("Download", "Online downloader disabled in We Listen! id=$id")
        runCatching {
            dao.markFailed(
                id = id,
                kind = DownloadErrorKind.CONTENT.raw,
                message = "The online downloader is disabled in this build.",
                detail = null,
                now = System.currentTimeMillis()
            )
        }
        runCatching { workspace.cleanup(id) }
        return Result.failure()
    }

    companion object {
        const val EXTRA_ID = "download_id"
        const val WORK_TAG = "download"
    }
}
