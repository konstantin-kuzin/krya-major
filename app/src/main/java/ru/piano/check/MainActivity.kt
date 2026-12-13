package ru.piano.check

import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

class MainActivity : ComponentActivity() {
    private lateinit var midi: MidiController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        midi = MidiController(applicationContext)
        setContent {
            val panel by midi.state.collectAsState()
            MaterialTheme(colorScheme = PianoColors) {
                PianoApp(panel, midi)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        midi.start()
    }

    override fun onResume() {
        super.onResume()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        midi.trainer.pause()
        midi.lesson.pause()
        midi.touch(emptyMap())
        midi.stopSound()
        super.onConfigurationChanged(newConfig)
    }

    override fun onPause() {
        midi.trainer.pause()
        midi.lesson.pause()
        midi.touch(emptyMap())
        midi.stopSound()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onPause()
    }

    override fun onStop() {
        midi.stop()
        super.onStop()
    }

    override fun onDestroy() {
        midi.destroy()
        super.onDestroy()
    }
}
