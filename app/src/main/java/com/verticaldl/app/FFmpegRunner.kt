package com.verticaldl.app

import android.content.Context
import java.io.File

/**
 * Roda o binário do FFmpeg que já vem dentro do youtubedl-android
 * (o mesmo que o yt-dlp usa para juntar vídeo + áudio).
 */
object FFmpegRunner {

    fun run(ctx: Context, args: List<String>, durationMs: Long, onProgress: (Float) -> Unit) {
        val bin = File(ctx.applicationInfo.nativeLibraryDir, "libffmpeg.so")
        if (!bin.exists()) error("FFmpeg não encontrado no app.")

        // Bibliotecas que o ffmpeg precisa ficam em .../packages/<pacote>/usr/lib
        val packages = File(ctx.noBackupFilesDir, "youtubedl-android/packages")
        val libDirs = packages.walkTopDown()
            .filter { it.isDirectory && it.name == "lib" && it.parentFile?.name == "usr" }
            .joinToString(":") { it.absolutePath }

        val cmd = listOf(bin.absolutePath, "-y", "-nostdin", "-hide_banner", "-nostats",
            "-loglevel", "error", "-progress", "pipe:1") + args

        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        pb.environment()["LD_LIBRARY_PATH"] = libDirs

        val process = pb.start()
        val tail = ArrayDeque<String>()
        process.inputStream.bufferedReader().forEachLine { line ->
            // -progress manda "out_time_us=123456" (microssegundos)
            if (line.startsWith("out_time_us=") || line.startsWith("out_time_ms=")) {
                val us = line.substringAfter('=').toLongOrNull()
                if (us != null && durationMs > 0) {
                    onProgress((us / 1000f / durationMs * 100f).coerceIn(0f, 100f))
                }
            } else if (!line.contains('=')) {
                tail.addLast(line)
                if (tail.size > 15) tail.removeFirst()
            }
        }
        val code = process.waitFor()
        if (code != 0) error("FFmpeg falhou ($code): ${tail.joinToString("\n")}")
        onProgress(100f)
    }
}
