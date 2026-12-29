package com.imbigdark.wavesnap

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imbigdark.wavesnap.ui.overlay.WaveRippleOverlay
import com.imbigdark.wavesnap.ui.settings.SettingsScreen
import com.imbigdark.wavesnap.ui.theme.WaveSnapTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as WaveSnapApp

        setContent {
            WaveSnapTheme {
                var showPreview by remember { mutableStateOf(false) }

                Box(modifier = Modifier.fillMaxSize()) {
                    SettingsScreen(
                        preferences = app.preferences,
                        modelManager = app.modelManager,
                        onPreviewWave = { showPreview = true },
                    )

                    if (showPreview) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.25f))
                                .clickable { showPreview = false },
                        ) {
                            WaveRippleOverlay(enabled = true)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .systemBarsPadding()
                                    .padding(14.dp)
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC0A1020))
                                    .clickable { showPreview = false },
                            ) {
                                Text("×", color = Color.White, fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
