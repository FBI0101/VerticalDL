package com.verticaldl.app

import android.content.Context
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Cria arquivos de clipe independentes e os mantém fora do cache temporário do app. */
object ClipLibrary {
    data class SavedClip(val file: File, val title: String, val part: Int, val savedAt: Long)

    private fun root(ctx: Context) = File(ctx.filesDir, "VerticalDL/clips")

    fun list(ctx: Context): List<SavedClip> = root(ctx).listFiles()
        .orEmpty()
        .filter { it.isFile && it.extension.equals("mp4", ignoreCase = true) && it.length() > 0L }
        .mapNotNull { f ->
            val match = Regex("^(\\d{8}_\\d{6})_(.+)_(\\d{3})$").matchEntire(f.nameWithoutExtension)
                ?: return@mapNotNull null
            val stamp = match.groupValues[1]
            val title = match.groupValues[2].replace('_', ' ')
            val part = match.groupValues[3].toIntOrNull() ?: 0
            val time = runCatching {
                SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse(stamp)?.time
            }.getOrNull() ?: f.lastModified()
            SavedClip(f, title, part, time)
        }
        .sortedByDescending { it.savedAt }

    suspend fun splitAndSave(
        ctx: Context,
        input: File,
        title: String,
        clipSeconds: Int,
        onProgress: (Float) -> Unit,
    ): List<SavedClip> = withContext(Dispatchers.IO) {
        require(clipSeconds in 5..600) { "A duração deve ficar entre 5 e 600 segundos." }
        require(input.exists() && input.length() > 0L) { "O vídeo baixado não foi encontrado." }

        val durationMs = MediaMetadataRetriever().run {
            try {
                setDataSource(input.absolutePath)
                extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } finally {
                release()
            }
        }?.takeIf { it > 0L } ?: error("Não consegui identificar a duração do vídeo.")

        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val safeTitle = title.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .take(55)
            .ifBlank { "Video" }
        val id = "${stamp}_${safeTitle}"
        val dest = root(ctx).apply { mkdirs() }
        val tempDir = File(dest, ".${id}_${System.nanoTime()}").apply { mkdirs() }
        val segmentMs = clipSeconds * 1000L
        val total = ((durationMs + segmentMs - 1L) / segmentMs).toInt().coerceAtLeast(1)
        val outputs = mutableListOf<File>()
        val committedFiles = mutableListOf<File>()

        try {
            for (index in 0 until total) {
                val startMs = index * segmentMs
                val thisDurationMs = (durationMs - startMs).coerceAtMost(segmentMs)
                val output = File(tempDir, "%03d.mp4".format(Locale.US, index + 1))
                val startSec = startMs / 1000.0
                val lengthSec = thisDurationMs / 1000.0
                val inputArgs = listOf(
                    "-ss", "%.3f".format(Locale.US, startSec),
                    "-i", input.absolutePath,
                    "-t", "%.3f".format(Locale.US, lengthSec),
                    "-map", "0:v:0", "-map", "0:a?",
                    "-threads", "2",
                )
                val common = listOf("-movflags", "+faststart", output.absolutePath)
                try {
                    FFmpegRunner.run(
                        ctx,
                        inputArgs + listOf("-c:v", "libx264", "-preset", "ultrafast", "-crf", "23", "-c:a", "aac", "-b:a", "128k") + common,
                        thisDurationMs,
                    ) { p -> onProgress(((index + p / 100f) / total * 100f).coerceIn(0f, 100f)) }
                } catch (first: Exception) {
                    output.delete()
                    FFmpegRunner.run(
                        ctx,
                        inputArgs + listOf("-c:v", "mpeg4", "-q:v", "4", "-c:a", "aac", "-b:a", "128k") + common,
                        thisDurationMs,
                    ) { p -> onProgress(((index + p / 100f) / total * 100f).coerceIn(0f, 100f)) }
                }
                check(output.exists() && output.length() > 0L) { "O FFmpeg não criou o clipe ${index + 1}." }
                outputs += output
            }

            val saved = outputs.mapIndexed { index, file ->
                val target = File(dest, "${id}_%03d.mp4".format(Locale.US, index + 1))
                check(file.renameTo(target)) { "Não consegui salvar o clipe ${index + 1} na biblioteca." }
                committedFiles += target
                target
            }
            onProgress(100f)
            saved.mapIndexed { index, file -> SavedClip(file, safeTitle.replace('_', ' '), index + 1, file.lastModified()) }
        } catch (e: Exception) {
            outputs.forEach { it.delete() }
            committedFiles.forEach { it.delete() }
            throw e
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
