package com.verticaldl.app

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.launch

/** Tela inicial: cola/recebe o link, baixa e abre o editor. */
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
        txtStatus.setTextIsSelectable(true)   // segurar para copiar o erro

        btnColar.setOnClickListener {
            val cm = getSystemService(ClipboardManager::class.java)
            val txt = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            extractUrl(txt)?.let { editUrl.setText(it) } ?: toast("Nenhum link na área de transferência")
        }
        btnBaixar.setOnClickListener { iniciar() }

        if (savedInstanceState == null) Engine.cleanCache(applicationContext)

        // Prepara o motor, confere/conserta e atualiza o yt-dlp
        lifecycleScope.launch {
            status("Preparando (só demora na 1ª vez)...")
            runCatching { Engine.ensureReady(applicationContext) }
                .onFailure { status("Erro ao iniciar: ${it.message}") }
            status("Verificando atualização do downloader...")
            val v = runCatching { Engine.checkAndUpdate(applicationContext) }.getOrNull()
            if (!busy) status("Pronto. Cole um link ou compartilhe um vídeo para cá." + (v?.let { "\n(yt-dlp $it)" } ?: ""))
        }

        handleShare(intent)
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

    private fun iniciar() {
        if (busy) return
        val url = extractUrl(editUrl.text?.toString().orEmpty())
            ?: return toast("Cole um link válido")

        setBusy(true)
        lifecycleScope.launch {
            try {
                status("Baixando...")
                val dl = Engine.download(applicationContext, url) { p ->
                    runOnUiThread { setProgress(p, "Baixando... ${p.toInt()}%") }
                }
                status("Download concluído. Abrindo editor...")
                startActivity(
                    Intent(this@MainActivity, EditorActivity::class.java)
                        .putExtra(EditorActivity.EXTRA_FILE, dl.file.absolutePath)
                        .putExtra(EditorActivity.EXTRA_TITLE, dl.title)
                )
                status("Pronto. Cole outro link quando quiser.")
            } catch (e: Exception) {
                status("Erro: " + Engine.friendlyError(e))
            } finally {
                setBusy(false)
            }
        }
    }

    private fun setBusy(b: Boolean) {
        busy = b
        btnBaixar.isEnabled = !b
        progress.visibility = if (b) View.VISIBLE else View.INVISIBLE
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
