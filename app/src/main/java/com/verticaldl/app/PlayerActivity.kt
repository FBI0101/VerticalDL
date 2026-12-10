package com.verticaldl.app

import android.os.Bundle
import android.view.View
import android.widget.MediaController
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import java.io.File

/** Reprodutor simples para pré-visualizar vídeos baixados e clipes da biblioteca. */
class PlayerActivity : AppCompatActivity() {
    companion object {
        const val EXTRA_FILE = "player_file"
        const val EXTRA_TITLE = "player_title"
    }

    private lateinit var videoView: VideoView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)

        videoView = findViewById(R.id.videoView)
        findViewById<MaterialButton>(R.id.btnFecharPlayer).setOnClickListener { finish() }
        findViewById<TextView>(R.id.txtTituloPlayer).text = intent.getStringExtra(EXTRA_TITLE).orEmpty()

        val file = intent.getStringExtra(EXTRA_FILE)?.let(::File)
        if (file == null || !file.isFile || file.length() == 0L) {
            Toast.makeText(this, "Vídeo não encontrado.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val controls = MediaController(this)
        controls.setAnchorView(videoView)
        videoView.setMediaController(controls)
        videoView.setVideoPath(file.absolutePath)
        videoView.setOnPreparedListener { player ->
            player.isLooping = false
            videoView.start()
        }
        videoView.setOnErrorListener { _, _, _ ->
            findViewById<TextView>(R.id.txtErroPlayer).visibility = View.VISIBLE
            true
        }
    }

    override fun onPause() {
        if (::videoView.isInitialized && videoView.isPlaying) videoView.pause()
        super.onPause()
    }

    override fun onDestroy() {
        if (::videoView.isInitialized) videoView.stopPlayback()
        super.onDestroy()
    }
}
