package ro.gabriel.studio360

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import ro.gabriel.studio360.ui.Studio360App
import ro.gabriel.studio360.ui.Studio360Theme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Studio360Theme { Studio360App() }
        }
    }
}
