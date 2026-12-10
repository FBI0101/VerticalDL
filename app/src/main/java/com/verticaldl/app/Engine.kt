package com.verticaldl.app

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Download (yt-dlp), processamento (FFmpeg) e salvar na galeria. */
object Engine {

    private val initLock = Mutex()
    private var ready = false

    /** Extrai yt-dlp/python/ffmpeg na 1ª execução (demora alguns segundos só da 1ª vez). */
    suspend fun ensureReady(ctx: Context) = withContext(Dispatchers.IO) {
        initLock.withLock {
            if (!ready) {
                YoutubeDL.getInstance().init(ctx)
                FFmpeg.getInstance().init(ctx)
                ready = true
            }
        }
    }

    /** Impede que a atualização do yt-dlp aconteça ao mesmo tempo que um download. */
    private val ytLock = Mutex()

    /** Atualiza o yt-dlp sozinho, para não quebrar quando os sites mudam. */
    suspend fun tryUpdate(ctx: Context): String? = withContext(Dispatchers.IO) {
        ytLock.withLock {
            val result = runCatching {
                ensureReady(ctx)
                YoutubeDL.getInstance().updateYoutubeDL(ctx, YoutubeDL.UpdateChannel.STABLE)?.name
            }.getOrNull()
            // Confere se o yt-dlp continua funcionando depois de atualizar
            val ok = runCatching {
                val req = YoutubeDLRequest(emptyList<String>()).apply { addOption("--version") }
                YoutubeDL.getInstance().execute(req).exitCode == 0
            }.getOrDefault(false)
            if (!ok) repairYtDlp(ctx)
            result
        }
    }

    private fun isCorrupted(e: Throwable): Boolean {
        val msg = (e.message.orEmpty() + e.cause?.message.orEmpty())
        return msg.contains("ZipImportError") || msg.contains("bad local file", ignoreCase = true) ||
            msg.contains("zipimport", ignoreCase = true)
    }

    /** Apaga o yt-dlp danificado; o init reinstala a versão que vem dentro do app. */
    private suspend fun repairYtDlp(ctx: Context) {
        File(ctx.noBackupFilesDir, "youtubedl-android/yt-dlp").deleteRecursively()
        File(ctx.dataDir, "shared_prefs").listFiles { f -> f.name.contains("youtubedl", ignoreCase = true) }
            ?.forEach { it.delete() }
        initLock.withLock { ready = false }
        ensureReady(ctx)
    }

    fun cleanCache(ctx: Context) {
        File(ctx.cacheDir, "dl").deleteRecursively()
    }

    // ---------------- Download ----------------

    class Download(val file: File, val title: String)

    suspend fun download(ctx: Context, url: String, onProgress: (Float) -> Unit): Download =
        withContext(Dispatchers.IO) {
            ytLock.withLock {
                try {
                    downloadOnce(ctx, url, onProgress)
                } catch (e: Exception) {
                    if (!isCorrupted(e)) throw e
                    // yt-dlp danificado: restaura e tenta de novo uma vez
                    repairYtDlp(ctx)
                    downloadOnce(ctx, url, onProgress)
                }
            }
        }

    private suspend fun downloadOnce(ctx: Context, url: String, onProgress: (Float) -> Unit): Download =
        withContext(Dispatchers.IO) {
            ensureReady(ctx)
            val dir = File(ctx.cacheDir, "dl/${System.currentTimeMillis()}").apply { mkdirs() }
            val req = YoutubeDLRequest(url).apply {
                addOption("--no-playlist")
                addOption("-f", "bv*[height<=1080]+ba/b[height<=1080]/bv*+ba/b")
                addOption("-S", "vcodec:h264,ext:mp4:m4a")   // prefere H.264/MP4 (abre em qualquer lugar)
                addOption("--merge-output-format", "mp4")
                addOption("--write-info-json")   // traz o título do vídeo
                addOption("-o", "${dir.absolutePath}/video.%(ext)s")
            }
            YoutubeDL.getInstance().execute(req, processId = null) { progress, _, _ ->
                onProgress(progress.coerceIn(0f, 100f))
            }
            val title = runCatching {
                JSONObject(File(dir, "video.info.json").readText()).optString("title")
            }.getOrDefault("")
            val file = dir.listFiles()
                ?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.endsWith(".json") }
                ?.maxByOrNull { it.length() }
                ?: error("O download terminou, mas o arquivo não foi encontrado.")
            Download(file, title)
        }

    // ---------------- Frames ----------------

    class VideoInfo(val frames: List<Bitmap>, val durationMs: Long)

    suspend fun readInfo(file: File): VideoInfo = withContext(Dispatchers.IO) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(file.absolutePath)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val frames = listOf(0.05, 0.5, 0.95).mapNotNull { f ->
                val us = (dur * f * 1000).toLong()
                r.getScaledFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 540, 960)
            }
            if (frames.isEmpty()) error("Não consegui ler os frames do vídeo.")
            VideoInfo(frames, dur)
        } finally {
            r.release()
        }
    }

    // ---------------- Layout 9:16 ----------------

    /**
     * srcW/srcH = tamanho do vídeo já rotacionado (o mesmo dos frames).
     * Usamos a proporção do frame, então o tamanho exato não importa.
     */
    suspend fun applyLayout(
        ctx: Context,
        input: File,
        srcW: Int,
        srcH: Int,
        durationMs: Long,
        cfg: LayoutConfig,
        title: TitleConfig,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        ensureReady(ctx)
        val out = File(input.parentFile, "vertical.mp4")

        // Título vira um PNG transparente 1080px de largura, sobreposto pelo FFmpeg
        val titleBmp = TitleRenderer.render(title)
        val titlePng = titleBmp?.let { bmp ->
            File(input.parentFile, "titulo.png").also { f ->
                f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                bmp.recycle()
            }
        }
        val titleY = titleBmp?.let { TitleRenderer.y(it.height, title.posY) }
        val filter = VideoLayout.ffmpegFilter(srcW, srcH, cfg, titleY)
        val titleInput = titlePng?.let { listOf("-i", it.absolutePath) } ?: emptyList()

        fun args(videoCodec: List<String>) = listOf(
            "-i", input.absolutePath,
        ) + titleInput + listOf(
            "-filter_complex", filter,
            "-map", "[v]", "-map", "0:a?",
        ) + videoCodec + listOf(
            "-c:a", "aac", "-b:a", "128k",
            "-movflags", "+faststart",
            out.absolutePath,
        )

        try {
            FFmpegRunner.run(ctx, args(listOf("-c:v", "libx264", "-preset", "veryfast", "-crf", "23")), durationMs, onProgress)
        } catch (e: Exception) {
            // Se o ffmpeg embutido não tiver x264, usa o codificador mpeg4 (sempre disponível)
            FFmpegRunner.run(ctx, args(listOf("-c:v", "mpeg4", "-q:v", "3")), durationMs, onProgress)
        }
        out
    }

    // ---------------- Galeria ----------------

    /** Salva em Movies/VerticalDL. Não precisa de permissão no Android 10+. */
    fun saveToGallery(ctx: Context, file: File): Uri {
        val ext = file.extension.ifBlank { "mp4" }
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "VerticalDL_${System.currentTimeMillis()}.$ext")
            put(MediaStore.Video.Media.MIME_TYPE, if (ext == "webm") "video/webm" else "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/VerticalDL")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Não consegui criar o arquivo na galeria.")
        resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }
}
