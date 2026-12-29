package com.imbigdark.wavesnap.ui.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.imbigdark.wavesnap.capture.ScreenCaptureService
import com.imbigdark.wavesnap.data.AppPreferences
import com.imbigdark.wavesnap.data.CloseCorner
import com.imbigdark.wavesnap.data.ComputeDelegate
import com.imbigdark.wavesnap.data.UserSettings
import com.imbigdark.wavesnap.ml.ModelDownloadState
import com.imbigdark.wavesnap.ml.ModelManager
import com.imbigdark.wavesnap.ui.theme.WaveCyan
import com.imbigdark.wavesnap.ui.theme.WaveDeep
import com.imbigdark.wavesnap.ui.theme.WaveSurface
import com.imbigdark.wavesnap.ui.theme.WaveTextPrimary
import com.imbigdark.wavesnap.ui.theme.WaveTextSecondary
import com.imbigdark.wavesnap.ui.theme.WaveViolet
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    preferences: AppPreferences,
    modelManager: ModelManager,
    onPreviewWave: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by preferences.settings.collectAsStateWithLifecycle(initialValue = UserSettings())
    val downloadState by modelManager.downloadState.collectAsStateWithLifecycle()

    var statusRefreshTick by remember { mutableIntStateOf(0) }
    val serviceActive = remember(statusRefreshTick) { ScreenCaptureService.isRunning }
    val magicTouchReady = remember(downloadState, statusRefreshTick) { modelManager.isMagicTouchReady() }
    val persianReady = remember(downloadState, statusRefreshTick) { modelManager.isPersianOcrReady() }
    var storageMb by remember(downloadState, statusRefreshTick) {
        mutableStateOf("%.1f MB".format(modelManager.storageUsageBytes() / (1024f * 1024f)))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WaveDeep)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Header
        Text(
            text = "WaveSnap",
            color = WaveTextPrimary,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = "Press Volume Up + Volume Down together to lift objects, select Persian text, copy links, and scan QR codes.",
            color = WaveTextSecondary,
            fontSize = 13.sp,
        )

        // Accessibility Service Card
        SettingsCard(title = "Accessibility Service") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = if (serviceActive) "Active & listening for Vol+ / Vol-" else "Disabled",
                    color = if (serviceActive) WaveCyan else Color(0xFFFBBF24),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
                Button(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        statusRefreshTick++
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = WaveCyan),
                ) {
                    Text(if (serviceActive) "Manage" else "Enable")
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    statusRefreshTick++
                    onPreviewWave()
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Preview wave effect")
            }
        }

        // On-device AI Models Card
        SettingsCard(title = "On-Device Models ($storageMb stored)") {
            ModelStatusRow(
                name = "MagicTouch v2 INT8 (Object Lifting)",
                subtitle = "~30.5 MB · MediaPipe Interactive Segmenter",
                ready = magicTouchReady,
                actionLabel = if (magicTouchReady) "Ready" else "Download",
                onAction = {
                    scope.launch {
                        modelManager.downloadMagicTouch()
                        statusRefreshTick++
                    }
                },
            )
            Spacer(modifier = Modifier.height(10.dp))
            ModelStatusRow(
                name = "Persian OCR (fas.traineddata only)",
                subtitle = if (settings.persianFastModel) "~421 KB · tessdata_fast" else "~3.17 MB · tessdata_best (higher accuracy)",
                ready = persianReady,
                actionLabel = if (persianReady) "Ready" else "Download",
                onAction = {
                    scope.launch {
                        modelManager.downloadPersianOcr(settings.persianFastModel)
                        statusRefreshTick++
                    }
                },
            )

            when (val st = downloadState) {
                is ModelDownloadState.Downloading -> {
                    Spacer(modifier = Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { st.progress },
                        modifier = Modifier.fillMaxWidth(),
                        color = WaveCyan,
                    )
                    Text(
                        text = "Downloading ${st.kind.name}: ${(st.progress * 100).roundToInt()}%",
                        color = WaveTextSecondary,
                        fontSize = 11.sp,
                    )
                }
                is ModelDownloadState.Error -> {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Download error: ${st.message}",
                        color = Color(0xFFF87171),
                        fontSize = 12.sp,
                    )
                }
                else -> Unit
            }

            Spacer(modifier = Modifier.height(8.dp))
            ToggleRow(
                title = "Use compact Persian OCR (421 KB)",
                checked = settings.persianFastModel,
                onCheckedChange = { scope.launch { preferences.setPersianFastModel(it) } },
            )
            ToggleRow(
                title = "Latin link assist (~260 KB ML Kit)",
                checked = settings.enableLatinLinkAssist,
                onCheckedChange = { scope.launch { preferences.setLatinLinkAssist(it) } },
            )

            if (magicTouchReady || persianReady) {
                OutlinedButton(
                    onClick = {
                        modelManager.deleteDownloadedModels()
                        statusRefreshTick++
                        storageMb = "0.0 MB"
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Clear downloaded models")
                }
            }
        }

        // Trigger & Overlay Preferences
        SettingsCard(title = "Trigger & Overlay") {
            ToggleRow(
                title = "Enable Vol+ & Vol− shortcut",
                checked = settings.triggerEnabled,
                onCheckedChange = { scope.launch { preferences.setTriggerEnabled(it) } },
            )
            ToggleRow(
                title = "Light wave ripple effect",
                checked = settings.waveEnabled,
                onCheckedChange = { scope.launch { preferences.setWaveEnabled(it) } },
            )
            ToggleRow(
                title = "Haptic feedback on capture",
                checked = settings.hapticEnabled,
                onCheckedChange = { scope.launch { preferences.setHapticEnabled(it) } },
            )

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Key chord window: ${settings.chordWindowMs} ms",
                color = WaveTextPrimary,
                fontSize = 13.sp,
            )
            Slider(
                value = settings.chordWindowMs.toFloat(),
                onValueChange = { scope.launch { preferences.setChordWindowMs(it.roundToInt()) } },
                valueRange = 100f..350f,
            )

            Text(
                text = "Close (×) button opacity: ${(settings.closeButtonAlpha * 100).roundToInt()}%",
                color = WaveTextPrimary,
                fontSize = 13.sp,
            )
            Slider(
                value = settings.closeButtonAlpha,
                onValueChange = { scope.launch { preferences.setCloseButtonAlpha(it) } },
                valueRange = 0.35f..1.0f,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        val next = if (settings.closeCorner == CloseCorner.TOP_END) {
                            CloseCorner.TOP_START
                        } else {
                            CloseCorner.TOP_END
                        }
                        scope.launch { preferences.setCloseCorner(next) }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (settings.closeCorner == CloseCorner.TOP_END) "Close: Top-Right" else "Close: Top-Left")
                }
                OutlinedButton(
                    onClick = {
                        val next = if (settings.delegate == ComputeDelegate.CPU) {
                            ComputeDelegate.GPU
                        } else {
                            ComputeDelegate.CPU
                        }
                        scope.launch { preferences.setDelegate(next) }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Delegate: ${settings.delegate.name}")
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(WaveSurface, RoundedCornerShape(18.dp))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
            .padding(16.dp),
    ) {
        Text(
            text = title,
            color = WaveViolet,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

@Composable
private fun ModelStatusRow(
    name: String,
    subtitle: String,
    ready: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(text = name, color = WaveTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(text = subtitle, color = WaveTextSecondary, fontSize = 11.sp)
        }
        Button(
            onClick = onAction,
            enabled = !ready,
            colors = ButtonDefaults.buttonColors(
                containerColor = WaveCyan,
                disabledContainerColor = Color(0xFF1E3A4C),
                disabledContentColor = WaveCyan,
            ),
        ) {
            Text(actionLabel, fontSize = 12.sp)
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = title, color = WaveTextPrimary, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
