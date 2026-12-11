package app.flixgoplxy.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.flixgoplxy.data.Metadata
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class DownloadInfo(
    val ratingKey: String,
    val title: String,
    val subtitle: String? = null,
    val thumb: String? = null,
    val fileName: String,
    val sizeBytes: Long? = null,
)

data class DownloadState(
    val info: DownloadInfo,
    val file: File,
    val complete: Boolean,
    val progress: Float?,
    val running: Boolean,
    val failed: Boolean,
)

class DownloadRepository(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val dir get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads").apply { mkdirs() }
    private val workManager get() = WorkManager.getInstance(context)

    fun fileFor(info: DownloadInfo) = File(dir, info.fileName)

    fun completedFile(ratingKey: String): File? =
        load().firstOrNull { it.ratingKey == ratingKey }?.let(::fileFor)?.takeIf { it.exists() }

    fun enqueue(item: Metadata, url: String, connections: Int) {
        val media = item.media.firstOrNull()
        val part = media?.parts?.firstOrNull() ?: return
        val ext = part.container ?: media.container ?: "mkv"
        val info = DownloadInfo(
            ratingKey = item.ratingKey,
            title = item.displayTitle,
            subtitle = item.subtitle,
            thumb = item.posterPath,
            fileName = "${item.ratingKey}.$ext",
            sizeBytes = part.size,
        )
        File(dir, "${item.ratingKey}.json").writeText(json.encodeToString(DownloadInfo.serializer(), info))
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(
                DownloadWorker.KEY_URL to url,
                DownloadWorker.KEY_FILE to fileFor(info).absolutePath,
                DownloadWorker.KEY_TITLE to info.title,
                DownloadWorker.KEY_CONNECTIONS to connections,
            ))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .addTag(TAG)
            .addTag(tagFor(item.ratingKey))
            .build()
        workManager.enqueueUniqueWork(tagFor(item.ratingKey), ExistingWorkPolicy.KEEP, request)
    }

    fun delete(info: DownloadInfo) {
        workManager.cancelUniqueWork(tagFor(info.ratingKey))
        val f = fileFor(info)
        listOf(f, File(f.path + ".part"), File(f.path + ".chunks"), File(dir, "${info.ratingKey}.json")).forEach { it.delete() }
    }

    fun load(): List<DownloadInfo> = dir.listFiles { f -> f.extension == "json" }.orEmpty()
        .mapNotNull { runCatching { json.decodeFromString(DownloadInfo.serializer(), it.readText()) }.getOrNull() }
        .sortedBy { it.title }

    fun observe(): Flow<List<DownloadState>> = workManager.getWorkInfosByTagFlow(TAG).map { infos ->
        load().map { d ->
            val work = infos.filter { tagFor(d.ratingKey) in it.tags }.maxByOrNull { it.runAttemptCount }
                ?.takeIf { !it.state.isFinished || it.state == WorkInfo.State.FAILED }
            val file = fileFor(d)
            DownloadState(
                info = d,
                file = file,
                complete = file.exists(),
                progress = work?.progress?.getFloat(DownloadWorker.KEY_PROGRESS, -1f)?.takeIf { it >= 0 },
                running = work?.state == WorkInfo.State.RUNNING || work?.state == WorkInfo.State.ENQUEUED,
                failed = work?.state == WorkInfo.State.FAILED,
            )
        }
    }

    companion object {
        const val TAG = "download"
        fun tagFor(ratingKey: String) = "download-$ratingKey"
    }
}
