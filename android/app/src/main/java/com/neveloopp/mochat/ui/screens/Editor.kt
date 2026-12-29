package com.neveloopp.mochat.ui.screens

import com.neveloopp.mochat.ui.theme.Ink
import android.content.Context
import android.graphics.Canvas as Board
import android.graphics.Paint
import android.graphics.PointF
import androidx.activity.compose.BackHandler
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.neveloopp.mochat.ui.kit.*
import com.neveloopp.mochat.ui.theme.*
import kotlinx.coroutines.*
import java.io.File

private class Mark(val color: Int, val text: String?, val points: List<PointF>)

private val Palette = listOf(0xFFFFFFFF, 0xFF000000, 0xFFFF6B6B, 0xFFF5D547, 0xFF7CE38B, 0xFF5E8BB8).map { it.toInt() }

private fun Board.marks(list: List<Mark>, width: Int) = list.forEach { mark ->
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mark.color }
    if (mark.text != null) {
        paint.textSize = width / 13f
        paint.textAlign = Paint.Align.CENTER
        paint.isFakeBoldText = true
        paint.setShadowLayer(width / 160f, 0f, 0f, if (mark.color == Palette[1]) Palette[0] else Palette[1])
        drawText(mark.text, mark.points[0].x, mark.points[0].y, paint)
    } else {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width / 90f
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        val path = android.graphics.Path()
        path.moveTo(mark.points[0].x, mark.points[0].y)
        mark.points.forEach { path.lineTo(it.x, it.y) }
        drawPath(path, paint)
    }
}

private fun load(context: Context, uri: Uri) = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
    val largest = maxOf(info.size.width, info.size.height)
    if (largest > 1600) decoder.setTargetSize(info.size.width * 1600 / largest, info.size.height * 1600 / largest)
    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
}

private fun export(context: Context, source: Bitmap, marks: List<Mark>, index: Int): Uri {
    val copy = source.copy(Bitmap.Config.ARGB_8888, true)
    Board(copy).marks(marks, copy.width)
    val file = File(context.cacheDir, "edit_${System.currentTimeMillis()}_$index.jpg")
    file.outputStream().use { copy.compress(Bitmap.CompressFormat.JPEG, 92, it) }
    return Uri.fromFile(file)
}

@Composable
fun Editor(uris: List<Uri>, onClose: () -> Unit, onSend: (List<Uri>, List<suspend () -> Uri>, String, Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val videos = remember(uris) { uris.map { isVideo(context, it) } }
    val lengths = remember(uris) { LongArray(uris.size) }
    val ranges = remember(uris) { List(uris.size) { mutableStateOf(0f..1f) } }
    val muted = remember(uris) { List(uris.size) { mutableStateOf(false) } }
    val pictures by produceState<List<Bitmap>?>(null, uris) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                uris.mapIndexed { i, uri -> if (videos[i]) videoFrame(context, uri).also { lengths[i] = it.second }.first else load(context, uri) }
            }.getOrNull()
        }
    }
    val marks = remember(uris) { List(uris.size) { mutableStateListOf<Mark>() } }
    var index by remember(uris) { mutableIntStateOf(0) }
    var tool by remember(uris) { mutableIntStateOf(0) }
    var color by remember { mutableIntStateOf(Palette[2]) }
    var label by remember(uris) { mutableStateOf("") }
    var caption by remember(uris) { mutableStateOf("") }
    var once by remember(uris) { mutableStateOf(false) }
    var sending by remember(uris) { mutableStateOf(false) }
    BackHandler(onBack = onClose)
    Column(
        Modifier.fillMaxSize().background(Ink.Black).pointerInput(Unit) {}.statusBarsPadding().navigationBarsPadding().imePadding().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircleButton(Icons.Rounded.Close, "Cancelar", onClick = onClose)
            Spacer(Modifier.weight(1f))
            CircleButton(Icons.AutoMirrored.Rounded.Undo, "Deshacer") { marks.getOrNull(index)?.removeLastOrNull() }
            CircleButton(Icons.Rounded.Brush, "Dibujar", filled = tool == 1) { tool = if (tool == 1) 0 else 1 }
            CircleButton(Icons.Rounded.TextFields, "Texto", filled = tool == 2) { tool = if (tool == 2) 0 else 2 }
        }
        AnimatedVisibility(tool != 0) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().height(36.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                    Palette.forEach { option ->
                        val side by animateDpAsState(if (option == color) 34.dp else 24.dp, label = "dot")
                        Box(Modifier.size(side).clip(CircleShape).background(Color(option)).border(2.dp, Ink.White.copy(alpha = 0.6f), CircleShape).tap { color = option })
                    }
                }
                if (tool == 2) Field(label, { label = it.take(60) }, "Escribe y toca la foto")
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            val bitmap = pictures?.getOrNull(index)
            if (bitmap == null) {
                val pulse by rememberInfiniteTransition(label = "load").animateFloat(0.4f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
                Box(Modifier.fillMaxWidth().aspectRatio(1f).graphicsLayer(alpha = pulse).clip(RoundedCornerShape(22.dp)).background(Ink.Field))
            } else Canvas(
                Modifier.aspectRatio(bitmap.width.toFloat() / bitmap.height).clip(RoundedCornerShape(22.dp))
                    .pointerInput(bitmap, tool, color, label) {
                        if (tool == 0 || (tool == 2 && label.isBlank())) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val scale = bitmap.width / size.width.toFloat()
                            fun point(at: Offset) = PointF(at.x * scale, at.y * scale)
                            val list = marks[index]
                            list.add(Mark(color, label.takeIf { tool == 2 }, listOf(point(down.position))))
                            drag(down.id) { change ->
                                change.consume()
                                val last = list.last()
                                list[list.lastIndex] = Mark(last.color, last.text, if (last.text == null) last.points + point(change.position) else listOf(point(change.position)))
                            }
                        }
                    },
            ) {
                drawIntoCanvas {
                    val board = it.nativeCanvas
                    val scale = size.width / bitmap.width
                    board.save()
                    board.scale(scale, scale)
                    board.drawBitmap(bitmap, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                    board.marks(marks[index], bitmap.width)
                    board.restore()
                }
            }
        }
        if (videos.getOrNull(index) == true && pictures != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircleButton(Icons.AutoMirrored.Rounded.VolumeOff, "Silenciar", filled = muted[index].value) { muted[index].value = !muted[index].value }
            androidx.compose.material3.RangeSlider(ranges[index].value, { if (it.endInclusive - it.start > 0.02f) ranges[index].value = it }, Modifier.weight(1f))
            val range = ranges[index].value
            androidx.compose.material3.Text("${((range.endInclusive - range.start) * lengths[index] / 1000).toInt()} s", color = Ink.White)
        }
        if (sending) androidx.compose.material3.Text("Procesando…", Modifier.align(Alignment.CenterHorizontally).shimmer(Color.Transparent), color = Ink.White)
        if (uris.size > 1) Row(Modifier.fillMaxWidth().height(60.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            pictures?.forEachIndexed { i, picture ->
                val side by animateDpAsState(if (i == index) 58.dp else 46.dp, label = "thumb")
                Image(
                    picture.asImageBitmap(), null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(side).clip(RoundedCornerShape(14.dp))
                        .then(if (i == index) Modifier.border(2.dp, Ink.White, RoundedCornerShape(14.dp)) else Modifier).tap { index = i },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (uris.size == 1 && !videos[0]) CircleButton(Icons.Rounded.LooksOne, "Ver una sola vez", filled = once, size = 52.dp) { once = !once }
            Field(caption, { caption = it }, "Añade un mensaje", Modifier.weight(1f))
            CircleButton(Icons.AutoMirrored.Rounded.Send, "Enviar", filled = true, size = 52.dp) {
                val ready = pictures ?: return@CircleButton
                if (sending) return@CircleButton
                sending = true
                scope.launch {
                    val app = context.applicationContext
                    val jobs = mutableListOf<suspend () -> Uri>()
                    val out = runCatching {
                        ready.indices.mapNotNull { i ->
                            val picture = ready[i]
                            if (!videos[i]) withContext(Dispatchers.IO) { export(context, picture, marks[i], i) }
                            else {
                                val layer = Bitmap.createBitmap(picture.width, picture.height, Bitmap.Config.ARGB_8888)
                                Board(layer).marks(marks[i], layer.width)
                                val source = uris[i]
                                val range = ranges[i].value
                                val start = (range.start * lengths[i]).toLong()
                                val end = (range.endInclusive * lengths[i]).toLong()
                                val silent = muted[i].value
                                jobs.add { exportVideo(app, source, layer, start, end, silent) }
                                null
                            }
                        }
                    }.getOrNull()
                    if (out != null) onSend(out, jobs, caption.trim(), once) else sending = false
                }
            }
        }
    }
}
