package gr.erevos.calendar

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import gr.erevos.calendar.sync.SyncService
import gr.erevos.calendar.ui.ErevosRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dark = when (Graph.prefs.theme.value) {
            1 -> false
            2 -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            else -> true
        }
        val style = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        if (Graph.prefs.bgSync.value && Graph.prefs.family.value != null) {
            SyncService.setEnabled(this, true)
        }
        setContent { ErevosRoot() }
    }

    override fun onStart() {
        super.onStart()
        Graph.sync.acquire("ui")
    }

    override fun onStop() {
        Graph.sync.release("ui")
        super.onStop()
    }
}
