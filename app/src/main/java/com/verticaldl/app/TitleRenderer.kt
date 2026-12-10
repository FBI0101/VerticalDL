package com.verticaldl.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import kotlin.math.roundToInt

enum class CorTitulo(val texto: Int, val caixa: Int) {
    BRANCO(Color.WHITE, Color.argb(160, 0, 0, 0)),
    PRETO(Color.BLACK, Color.argb(190, 255, 255, 255)),
    AMARELO(Color.rgb(255, 214, 0), Color.argb(160, 0, 0, 0)),
}

/** size em pixels no vídeo final (1080 de largura). posY de 0f (topo) a 1f (base). */
data class TitleConfig(
    val show: Boolean = false,
    val text: String = "",
    val size: Float = 64f,
    val posY: Float = 0.06f,
    val cor: CorTitulo = CorTitulo.BRANCO,
    val caixa: Boolean = false,
)

/**
 * Desenha o título numa imagem PNG transparente com a largura do vídeo (1080).
 * A mesma imagem é usada na prévia e sobreposta pelo FFmpeg no vídeo final,
 * então não depende de fontes dentro do FFmpeg.
 */
object TitleRenderer {

    private const val MARGIN = 60

    fun render(cfg: TitleConfig, width: Int = VideoLayout.OUT_W): Bitmap? {
        val text = cfg.text.trim()
        if (!cfg.show || text.isEmpty()) return null

        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = cfg.size
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = cfg.cor.texto
            // sombra deixa legível em qualquer fundo (exceto texto preto, que fica limpo)
            if (!cfg.caixa && cfg.cor != CorTitulo.PRETO) {
                setShadowLayer(cfg.size * 0.10f, 0f, cfg.size * 0.04f, Color.argb(220, 0, 0, 0))
            }
        }

        val textWidth = width - MARGIN * 2
        val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.08f)
            .setMaxLines(4)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

        val padV = (cfg.size * 0.35f).roundToInt()
        val padH = (cfg.size * 0.45f).roundToInt()
        val bmp = Bitmap.createBitmap(width, layout.height + padV * 2, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)

        if (cfg.caixa) {
            val maxLine = (0 until layout.lineCount).maxOf { layout.getLineWidth(it) }
            val left = (width - maxLine) / 2f - padH
            val box = RectF(left.coerceAtLeast(8f), 0f, (width - left).coerceAtMost(width - 8f), bmp.height.toFloat())
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cfg.cor.caixa }
            c.drawRoundRect(box, cfg.size * 0.3f, cfg.size * 0.3f, boxPaint)
        }

        c.translate(MARGIN.toFloat(), padV.toFloat())
        layout.draw(c)
        return bmp
    }

    /** Posição Y (em pixels do vídeo final) onde a imagem do título começa. */
    fun y(titleH: Int, posY: Float, outH: Int = VideoLayout.OUT_H): Int =
        ((outH - titleH) * posY).roundToInt().coerceAtLeast(0)
}
