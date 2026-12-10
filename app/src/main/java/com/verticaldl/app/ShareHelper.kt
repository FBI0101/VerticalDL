package com.verticaldl.app

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Menu "Compartilhar em..." com as principais redes. */
object ShareHelper {

    private class Rede(val nome: String, val pacotes: List<String>)

    private val redes = listOf(
        Rede("TikTok", listOf("com.zhiliaoapp.musically", "com.ss.android.ugc.trill", "com.zhiliaoapp.musically.go")),
        Rede("Kwai", listOf("com.kwai.video")),
        Rede("Instagram (Reels)", listOf("com.instagram.android")),
        Rede("Facebook", listOf("com.facebook.katana", "com.facebook.lite")),
        Rede("YouTube (Shorts)", listOf("com.google.android.youtube")),
        Rede("WhatsApp", listOf("com.whatsapp", "com.whatsapp.w4b")),
    )

    private fun baseIntent(uri: Uri, mime: String) = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun show(act: Activity, uri: Uri, mime: String, titulo: String = "✅ Vídeo pronto! Compartilhar em:") {
        val nomes = redes.map { it.nome } + "Outros apps…"
        MaterialAlertDialogBuilder(act)
            .setTitle(titulo)
            .setItems(nomes.toTypedArray()) { _, i ->
                if (i == redes.size) {
                    act.startActivity(Intent.createChooser(baseIntent(uri, mime), "Compartilhar vídeo"))
                } else {
                    abrir(act, redes[i], uri, mime)
                }
            }
            .setNegativeButton("Fechar", null)
            .show()
    }

    private fun abrir(act: Activity, rede: Rede, uri: Uri, mime: String) {
        val pm = act.packageManager
        for (pkg in rede.pacotes) {
            val intent = baseIntent(uri, mime).setPackage(pkg)
            if (intent.resolveActivity(pm) != null) {
                try {
                    act.startActivity(intent)
                    return
                } catch (_: ActivityNotFoundException) { }
            }
        }
        Toast.makeText(act, "${rede.nome} não está instalado neste celular", Toast.LENGTH_LONG).show()
    }
}
