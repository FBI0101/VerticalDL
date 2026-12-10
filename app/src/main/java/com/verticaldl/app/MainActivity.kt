package com.verticaldl.app

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.ImageView
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var editUrl: TextInputEditText
    private lateinit var btnBaixar: MaterialButton
    private lateinit var btnColar: MaterialButton
    private lateinit var progress: LinearProgressIndicator
    private lateinit var txtStatus: TextView

    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        editUrl = findViewById(R.id.editUrl)
        btnBaixar = findViewById(R.id.btnBaixar)
        btnColar = findViewById(R.id.btnColar)
        progress = findViewById(R.id.progress)
        txtStatus = findViewById(R.id.txtStatus)

        btnColar.setOnClickListener {
            val cm = getSystemService(ClipboardManager::class.java)
            val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            extractUrl(txt)?.let { editUrl.setText(it) } ?: toast("Nenhum link na área de transferência")
        }
        btnBaixar.setOnClickListener { iniciar() }

        handleShare(intent)

        // Prepara o motor e atualiza o yt-dlp em segundo plano
        lifecycleScope.launch {
            Engine.cleanCache(applicationContext)
            status("Preparando (só demora na 1ª vez)...")
            runCatching { Engine.ensureReady(applicationContext) }
                .onSuccess { status("Pronto. Cole um link ou compartilhe um vídeo para cá.") }
                .onFailure { status("Erro ao iniciar: ${it.message}") }
            Engine.tryUpdate(applicationContext)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** Recebe o link pelo botão "Compartilhar" de outros apps e já começa. */
    private fun handleShare(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            val url = extractUrl(intent.getStringExtra(Intent.EXTRA_TEXT).orEmpty()) ?: return
            editUrl.setText(url)
            iniciar()
        }
    }

    private fun extractUrl(text: String): String? =
        Regex("""https?://\S+""").find(text)?.value

    // ---------------- Fluxo principal ----------------

    private fun iniciar() {
        if (busy) return
        val url = extractUrl(editUrl.text?.toString().orEmpty())
            ?: return toast("Cole um link válido")

        setBusy(true)
        lifecycleScope.launch {
            try {
                status("Baixando...")
                val file = Engine.download(applicationContext, url) { p ->
                    runOnUiThread { setProgress(p, "Baixando... ${p.toInt()}%") }
                }
                status("Lendo vídeo...")
                val info = Engine.readInfo(file)
                setBusy(false)
                status("Escolha o layout")
                mostrarDialogo(file, info)
            } catch (e: Exception) {
                setBusy(false)
                status("Erro: ${e.message?.take(300)}")
            }
        }
    }

    private fun mostrarDialogo(file: File, info: Engine.VideoInfo) {
        val v = layoutInflater.inflate(R.layout.dialog_layout, null)
        val frameViews = listOf<ImageView>(v.findViewById(R.id.frame0), v.findViewById(R.id.frame1), v.findViewById(R.id.frame2))
        val preview = v.findViewById<ImageView>(R.id.preview)
        val grp = v.findViewById<RadioGroup>(R.id.grpFundo)
        val sldZoom = v.findViewById<Slider>(R.id.sldZoom)
        val sldX = v.findViewById<Slider>(R.id.sldX)
        val sldY = v.findViewById<Slider>(R.id.sldY)

        info.frames.forEachIndexed { i, bmp -> frameViews.getOrNull(i)?.setImageBitmap(bmp) }
        val ref = info.frames[info.frames.size / 2]   // frame do meio para a prévia

        fun cfg() = LayoutConfig(
            fundo = when (grp.checkedRadioButtonId) {
                R.id.rbBranco -> Fundo.BRANCO
                R.id.rbDesfocado -> Fundo.DESFOCADO
                else -> Fundo.PRETO
            },
            zoom = sldZoom.value / 100f,
            posX = sldX.value / 100f,
            posY = sldY.value / 100f,
        )

        fun atualizar() = preview.setImageBitmap(VideoLayout.preview(ref, cfg()))
        grp.setOnCheckedChangeListener { _, _ -> atualizar() }
        listOf(sldZoom, sldX, sldY).forEach { s -> s.addOnChangeListener { _, _, _ -> atualizar() } }
        atualizar()

        MaterialAlertDialogBuilder(this)
            .setTitle("Vídeo 1/1")
            .setView(v)
            .setCancelable(false)
            .setNeutralButton("Sem layout") { _, _ -> salvarOriginal(file) }
            .setPositiveButton("Gerar") { _, _ -> gerar(file, ref.width, ref.height, info.durationMs, cfg()) }
            .setNegativeButton("Cancelar") { _, _ -> status("Cancelado") }
            .show()
    }

    private fun salvarOriginal(file: File) {
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) { Engine.saveToGallery(applicationContext, file) }
                status("✅ Salvo em Galeria › Movies/VerticalDL")
            } catch (e: Exception) {
                status("Erro ao salvar: ${e.message}")
            }
        }
    }

    private fun gerar(file: File, w: Int, h: Int, durationMs: Long, cfg: LayoutConfig) {
        setBusy(true)
        lifecycleScope.launch {
            try {
                val out = Engine.applyLayout(applicationContext, file, w, h, durationMs, cfg) { p ->
                    runOnUiThread { setProgress(p, "Gerando vídeo 9:16... ${p.toInt()}%") }
                }
                withContext(Dispatchers.IO) { Engine.saveToGallery(applicationContext, out) }
                status("✅ Pronto! Salvo em Galeria › Movies/VerticalDL")
            } catch (e: Exception) {
                status("Erro ao gerar: ${e.message?.take(400)}")
            } finally {
                setBusy(false)
            }
        }
    }

    // ---------------- UI helpers ----------------

    private fun setBusy(b: Boolean) {
        busy = b
        btnBaixar.isEnabled = !b
        progress.visibility = if (b) android.view.View.VISIBLE else android.view.View.INVISIBLE
        if (b) progress.isIndeterminate = true
    }

    private fun setProgress(p: Float, msg: String) {
        if (p > 0f) {
            progress.isIndeterminate = false
            progress.setProgressCompat(p.toInt(), true)
        }
        txtStatus.text = msg
    }

    private fun status(msg: String) { txtStatus.text = msg }
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
