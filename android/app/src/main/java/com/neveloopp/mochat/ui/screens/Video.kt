package com.neveloopp.mochat.ui.screens

import kotlin.coroutines.resumeWithException
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.*
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

fun isVideo(context: Context, uri: Uri) = context.contentResolver.getType(uri)?.startsWith("video/") == true

fun videoFrame(context: Context, uri: Uri): Pair<Bitmap, Long> {
    val reader = MediaMetadataRetriever()
    try {
        reader.setDataSource(context, uri)
        val frame = reader.getFrameAtTime(0)!!
        val scale = minOf(1f, 1280f / maxOf(frame.width, frame.height))
        val width = (frame.width * scale).toInt() / 2 * 2
        val height = (frame.height * scale).toInt() / 2 * 2
        val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L
        return Bitmap.createScaledBitmap(frame, width, height, true) to duration
    } finally { reader.release() }
}

suspend fun exportVideo(context: Context, uri: Uri, layer: Bitmap, start: Long, end: Long, muted: Boolean): Uri = suspendCancellableCoroutine { waiting ->
    val file = File(context.cacheDir, "edit_${System.currentTimeMillis()}.mp4")
    val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(start)
    if (end > start) clip.setEndPositionMs(end)
    val overlay: TextureOverlay = BitmapOverlay.createStaticBitmapOverlay(layer)
    val item = EditedMediaItem.Builder(MediaItem.Builder().setUri(uri).setClippingConfiguration(clip.build()).build())
        .setRemoveAudio(muted)
        .setEffects(Effects(emptyList(), listOf(
            Presentation.createForWidthAndHeight(layer.width, layer.height, Presentation.LAYOUT_SCALE_TO_FIT),
            OverlayEffect(ImmutableList.of(overlay)),
        )))
        .build()
    val transformer = Transformer.Builder(context).setVideoMimeType(MimeTypes.VIDEO_H264).setAudioMimeType(MimeTypes.AUDIO_AAC)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) { waiting.resume(Uri.fromFile(file)) }
            override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                waiting.resumeWithException(exportException)
            }
        }).build()
    transformer.start(item, file.absolutePath)
    waiting.invokeOnCancellation { transformer.cancel() }
}
