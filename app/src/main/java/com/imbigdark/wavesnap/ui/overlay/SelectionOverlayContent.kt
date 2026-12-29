package com.imbigdark.wavesnap.ui.overlay

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.imbigdark.wavesnap.data.CloseCorner
import com.imbigdark.wavesnap.data.UserSettings
import com.imbigdark.wavesnap.ml.BrushKind
import com.imbigdark.wavesnap.ml.CoordinateMapper
import com.imbigdark.wavesnap.ml.DetectedCode
import com.imbigdark.wavesnap.ml.DetectedTextLine
import com.imbigdark.wavesnap.ml.LinkExtractor
import com.imbigdark.wavesnap.ml.SubjectResult
import com.imbigdark.wavesnap.ui.theme.WaveCyan
import com.imbigdark.wavesnap.ui.theme.WaveViolet
import kotlin.math.roundToInt

data class OverlayUiState(
    val screenshot: Bitmap,
    val settings: UserSettings,
    val isSegmenterReady: Boolean = false,
    val isSegmenting: Boolean = false,
    val isAnalyzingText: Boolean = false,
    val brushKind: BrushKind = BrushKind.POSITIVE,
    val subjectResult: SubjectResult? = null,
    val textLines: List<DetectedTextLine> = emptyList(),
    val selectedTextLine: DetectedTextLine? = null,
    val codes: List<DetectedCode> = emptyList(),
    val selectedCode: DetectedCode? = null,
    val statusHint: String? = null,
)

@Composable
fun SelectionOverlayContent(
    state: OverlayUiState,
    onTapPoint: (normX: Float, normY: Float) -> Unit,
    onToggleBrushKind: () -> Unit,
    onClearSubject: () -> Unit,
    onShareSubject: (Bitmap) -> Unit,
    onSaveSticker: (Bitmap) -> Unit,
    onCopySticker: (Bitmap) -> Unit,
    onDragSticker: (Bitmap) -> Unit,
    onSelectTextLine: (DetectedTextLine?) -> Unit,
    onSelectCode: (DetectedCode?) -> Unit,
    onCopyText: (String) -> Unit,
    onShareText: (String) -> Unit,
    onOpenUri: (String) -> Unit,
    onClose: () -> Unit,
) {
    val safeInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val viewW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val viewH = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val bmpW = state.screenshot.width.coerceAtLeast(1)
        val bmpH = state.screenshot.height.coerceAtLeast(1)

        // 1. Frozen screenshot background with tap-to-lift subject gesture
        Image(
            bitmap = state.screenshot.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.FillBounds,
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state.screenshot) {
                    detectTapGestures { offset ->
                        val (nx, ny) = CoordinateMapper.toNormalized(
                            x = offset.x,
                            y = offset.y,
                            width = viewW.roundToInt(),
                            height = viewH.roundToInt(),
                        )
                        onSelectTextLine(null)
                        onSelectCode(null)
                        onTapPoint(nx, ny)
                    }
                },
        )

        // 2. Subtle highlight rectangles for detected text lines and links
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sx = size.width / bmpW.toFloat()
            val sy = size.height / bmpH.toFloat()
            state.textLines.forEach { line ->
                val isSelected = state.selectedTextLine == line
                val hasLink = line.links.isNotEmpty()
                val rectLeft = line.bounds.left * sx
                val rectTop = line.bounds.top * sy
                val rectW = line.bounds.width * sx
                val rectH = line.bounds.height * sy
                val strokeColor = when {
                    isSelected -> WaveCyan
                    hasLink -> WaveViolet.copy(alpha = 0.72f)
                    else -> Color.White.copy(alpha = 0.28f)
                }
                drawRoundRect(
                    color = if (isSelected) WaveCyan.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f),
                    topLeft = Offset(rectLeft, rectTop),
                    size = Size(rectW, rectH),
                    cornerRadius = CornerRadius(6f, 6f),
                )
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(rectLeft, rectTop),
                    size = Size(rectW, rectH),
                    cornerRadius = CornerRadius(6f, 6f),
                    style = Stroke(width = if (isSelected) 3f else 1.4f),
                )
            }
        }

        // 3. Invisible tap targets over detected text lines so Persian/link text can be picked effortlessly
        state.textLines.forEach { line ->
            val sx = viewW / bmpW.toFloat()
            val sy = viewH / bmpH.toFloat()
            val leftDp = with(density) { (line.bounds.left * sx).toDp() }
            val topDp = with(density) { (line.bounds.top * sy).toDp() }
            val wDp = with(density) { (line.bounds.width * sx).coerceAtLeast(36f).toDp() }
            val hDp = with(density) { (line.bounds.height * sy).coerceAtLeast(28f).toDp() }
            Box(
                modifier = Modifier
                    .offset(x = leftDp, y = topDp)
                    .size(width = wDp, height = hDp)
                    .clickable {
                        onSelectCode(null)
                        onSelectTextLine(line)
                    },
            )
        }

        // 4. Segmented subject mask overlay + subtle lift border
        state.subjectResult?.let { subject ->
            Image(
                bitmap = subject.maskOverlayBitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize(),
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val l = subject.boundsNormLeft * size.width
                val t = subject.boundsNormTop * size.height
                val w = (subject.boundsNormRight - subject.boundsNormLeft) * size.width
                val h = (subject.boundsNormBottom - subject.boundsNormTop) * size.height
                drawRoundRect(
                    color = WaveCyan.copy(alpha = 0.88f),
                    topLeft = Offset(l, t),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx()),
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }

        // 5. Compact QR / barcode corner badges
        state.codes.forEach { code ->
            val sx = viewW / bmpW.toFloat()
            val sy = viewH / bmpH.toFloat()
            val xPx = (code.bounds.left * sx).roundToInt().coerceIn(8, (viewW - 140).roundToInt().coerceAtLeast(8))
            val yPx = ((code.bounds.top * sy) - 44).roundToInt().coerceAtLeast(16)
            Box(
                modifier = Modifier
                    .offset { IntOffset(xPx, yPx) }
                    .shadow(6.dp, RoundedCornerShape(999.dp))
                    .clip(RoundedCornerShape(999.dp))
                    .background(Color(0xDD0B1324))
                    .border(1.dp, WaveCyan.copy(alpha = 0.8f), RoundedCornerShape(999.dp))
                    .clickable {
                        onSelectTextLine(null)
                        onSelectCode(code)
                    }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "${code.label}: ${code.displayValue}",
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
            }
        }

        // 6. Luminous light ripple wave effect (non-obstructing)
        WaveRippleOverlay(enabled = state.settings.waveEnabled)

        // 7. Tiny unobtrusive Close (×) button in user-chosen top corner
        val closeAlign = if (state.settings.closeCorner == CloseCorner.TOP_START) {
            Alignment.TopStart
        } else {
            Alignment.TopEnd
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(closeAlign)
                .padding(safeInsets)
                .padding(10.dp)
                .size(44.dp) // Comfortable touch target
                .clickable(onClick = onClose),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(30.dp)
                    .alpha(state.settings.closeButtonAlpha)
                    .clip(CircleShape)
                    .background(Color(0xCC0A1020))
                    .border(0.75.dp, Color.White.copy(alpha = 0.35f), CircleShape),
            ) {
                Text(
                    text = "×",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }

        // 8. Transient micro status hint (e.g. while model loads)
        AnimatedVisibility(
            visible = state.statusHint != null && state.subjectResult == null && state.selectedTextLine == null && state.selectedCode == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(safeInsets)
                .padding(bottom = 18.dp),
        ) {
            state.statusHint?.let { hint ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xBB0A1020),
                ) {
                    Text(
                        text = hint,
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // 9. Minimal floating pill for lifted subject actions
        AnimatedVisibility(
            visible = state.subjectResult != null,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(safeInsets)
                .padding(bottom = 20.dp, start = 12.dp, end = 12.dp),
        ) {
            state.subjectResult?.let { subject ->
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xEB0E172B),
                    shadowElevation = 10.dp,
                    modifier = Modifier.border(1.dp, WaveCyan.copy(alpha = 0.35f), RoundedCornerShape(999.dp)),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        PillAction("Share") { onShareSubject(subject.cutoutBitmap) }
                        PillAction("Sticker") { onSaveSticker(subject.cutoutBitmap) }
                        PillAction("Copy") { onCopySticker(subject.cutoutBitmap) }
                        PillAction("Drag") { onDragSticker(subject.cutoutBitmap) }
                        PillAction(if (state.brushKind == BrushKind.POSITIVE) "+" else "−", onToggleBrushKind)
                        PillAction("Clear", onClearSubject)
                    }
                }
            }
        }

        // 10. Compact floating card for selected Persian/Latin text & extracted links
        AnimatedVisibility(
            visible = state.selectedTextLine != null,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(safeInsets)
                .padding(bottom = 20.dp, start = 14.dp, end = 14.dp),
        ) {
            state.selectedTextLine?.let { line ->
                val dir = if (line.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xF00E172B),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp)),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides dir) {
                            SelectionContainer {
                                Text(
                                    text = line.text,
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                        ) {
                            PillAction("Copy") { onCopyText(line.text) }
                            PillAction("Share") { onShareText(line.text) }
                            line.links.forEach { link ->
                                val label = when (link.type) {
                                    LinkExtractor.LinkType.URL -> "Open URL"
                                    LinkExtractor.LinkType.EMAIL -> "Email"
                                    LinkExtractor.LinkType.PHONE -> "Call"
                                }
                                PillAction(label) { onOpenUri(link.launchUri) }
                            }
                            PillAction("Close") { onSelectTextLine(null) }
                        }
                    }
                }
            }
        }

        // 11. Compact floating card for selected QR / barcode
        AnimatedVisibility(
            visible = state.selectedCode != null,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(safeInsets)
                .padding(bottom = 20.dp, start = 14.dp, end = 14.dp),
        ) {
            state.selectedCode?.let { code ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xF00E172B),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, WaveCyan.copy(alpha = 0.4f), RoundedCornerShape(18.dp)),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = code.label,
                            color = WaveCyan,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        SelectionContainer {
                            Text(
                                text = code.rawValue,
                                color = Color.White,
                                fontSize = 14.sp,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            code.launchUri?.let { uri ->
                                PillAction("Open") { onOpenUri(uri) }
                            }
                            PillAction("Copy") { onCopyText(code.rawValue) }
                            PillAction("Share") { onShareText(code.rawValue) }
                            PillAction("Close") { onSelectCode(null) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PillAction(
    label: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
