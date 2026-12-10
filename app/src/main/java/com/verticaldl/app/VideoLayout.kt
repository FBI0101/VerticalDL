package com.verticaldl.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class Fundo { PRETO, BRANCO, DESFOCADO }

/** zoom, posX e posY vão de 0f a 1f. */
data class LayoutConfig(
    val fundo: Fundo = Fundo.PRETO,
    val zoom: Float = 0f,
    val posX: Float = 0.5f,
    val posY: Float = 0.5f,
)

/**
 * A mesma conta serve para a prévia (Canvas) e para o vídeo final (FFmpeg),
 * então o que você vê na prévia é o que sai no arquivo.
 */
object VideoLayout {
    const val OUT_W = 1080
    const val OUT_H = 1920

    data class Placement(val w: Int, val h: Int, val x: Int, val y: Int)

    fun place(srcW: Int, srcH: Int, cfg: LayoutConfig, outW: Int = OUT_W, outH: Int = OUT_H): Placement {
        val fit = min(outW.toFloat() / srcW, outH.toFloat() / srcH)   // vídeo inteiro
        val fill = max(outW.toFloat() / srcW, outH.toFloat() / srcH)  // preenche a tela
        val s = fit + (fill - fit) * cfg.zoom
        val w = even((srcW * s).roundToInt())
        val h = even((srcH * s).roundToInt())
        // Se o vídeo for menor que a tela, desloca dentro dela; se for maior, escolhe o recorte.
        val x = ((outW - w) * cfg.posX).roundToInt()
        val y = ((outH - h) * cfg.posY).roundToInt()
        return Placement(w, h, x, y)
    }

    private fun even(v: Int) = max(2, v - v % 2)

    /**
     * filter_complex do FFmpeg. Saída rotulada [v].
     * titleY != null => existe uma 2ª entrada (-i titulo.png) sobreposta nessa altura.
     */
    fun ffmpegFilter(srcW: Int, srcH: Int, cfg: LayoutConfig, titleY: Int? = null): String {
        val p = place(srcW, srcH, cfg)
        val fg = "scale=${p.w}:${p.h},setsar=1"
        val base = when (cfg.fundo) {
            Fundo.DESFOCADO ->
                "[0:v]split=2[a][b];" +
                    // desfoca numa versão pequena (rápido) e depois amplia
                    "[a]scale=270:480:force_original_aspect_ratio=increase,crop=270:480," +
                    "boxblur=10:2,scale=$OUT_W:$OUT_H,setsar=1[bg];" +
                    "[b]$fg[fg];" +
                    "[bg][fg]overlay=${p.x}:${p.y}[base]"
            else -> {
                val cor = if (cfg.fundo == Fundo.PRETO) "black" else "white"
                "color=c=$cor:s=${OUT_W}x$OUT_H:r=30[bg];" +
                    "[0:v]$fg[fg];" +
                    "[bg][fg]overlay=${p.x}:${p.y}:shortest=1[base]"
            }
        }
        return if (titleY != null) {
            "$base;[base][1:v]overlay=0:$titleY,format=yuv420p[v]"
        } else {
            "$base;[base]format=yuv420p[v]"
        }
    }

    /** Gera a prévia 9:16 a partir de um frame. */
    fun preview(
        frame: Bitmap,
        cfg: LayoutConfig,
        title: Bitmap? = null,
        titlePosY: Float = 0f,
        pw: Int = 270,
        ph: Int = 480,
    ): Bitmap {
        val out = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

        when (cfg.fundo) {
            Fundo.PRETO -> c.drawColor(Color.BLACK)
            Fundo.BRANCO -> c.drawColor(Color.WHITE)
            Fundo.DESFOCADO -> {
                // reduz muito e amplia com filtro = desfoque barato
                val tiny = Bitmap.createBitmap(18, 32, Bitmap.Config.ARGB_8888)
                drawCover(Canvas(tiny), frame, 18, 32, paint)
                c.drawBitmap(tiny, null, Rect(0, 0, pw, ph), paint)
                c.drawColor(Color.argb(40, 0, 0, 0))
                tiny.recycle()
            }
        }

        val p = place(frame.width, frame.height, cfg, pw, ph)
        c.drawBitmap(frame, null, RectF(p.x.toFloat(), p.y.toFloat(), (p.x + p.w).toFloat(), (p.y + p.h).toFloat()), paint)

        if (title != null) {
            val s = pw.toFloat() / OUT_W
            val ty = TitleRenderer.y(title.height, titlePosY) * s
            c.drawBitmap(title, null, RectF(0f, ty, pw.toFloat(), ty + title.height * s), paint)
        }
        return out
    }

    private fun drawCover(c: Canvas, bmp: Bitmap, w: Int, h: Int, paint: Paint) {
        val s = max(w.toFloat() / bmp.width, h.toFloat() / bmp.height)
        val dw = bmp.width * s
        val dh = bmp.height * s
        val l = (w - dw) / 2f
        val t = (h - dh) / 2f
        c.drawBitmap(bmp, null, RectF(l, t, l + dw, t + dh), paint)
    }
}
