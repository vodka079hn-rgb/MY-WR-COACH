package com.mywrcoach

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object VideoFrameProcessor {

    private const val PREVIEW_MAX_WIDTH = 720

    fun readLocalVideoMeta(context: Context, uri: Uri): Result<LocalVideoMeta> {
        return runCatching {
            var displayName = "match_video"
            var sizeBytes = 0L

            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) sizeBytes = cursor.getLong(sizeIdx)
                }
            }

            val retriever = MediaMetadataRetriever()
            var durationMs = 0L
            var width = 0
            var height = 0
            var rotationDeg = 0
            var bitrate = 0
            try {
                retriever.setDataSource(context, uri)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                rotationDeg = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            } finally {
                runCatching { retriever.release() }
            }

            val durationSec = (durationMs / 1000L).toInt()
            require(durationSec > 0 && width > 0 && height > 0) {
                "تعذر قراءة مسار الفيديو أو مدته غير صالحة."
            }

            val sizeMb = sizeBytes / (1024.0 * 1024.0)
            val minDim = minOf(width, height)
            val qualityLabel = when {
                minDim >= 2160 -> "4K"
                minDim >= 1440 -> "1440p"
                minDim >= 1080 -> "1080p"
                minDim >= 720 -> "720p"
                minDim >= 540 -> "540p"
                minDim >= 480 -> "480p"
                minDim > 0 -> "${minDim}p"
                else -> "غير معروف"
            }

            val warning = when {
                durationSec < 15 -> "المقطع قصير جداً (أقل من 15 ثانية) ولا يكفي لتقييم مباراة كاملة."
                durationSec < 120 -> "المقطع قصير (أقل من دقيقتين)؛ سيتم الاكتفاء باللقطات المتوفرة فقط."
                minDim in 1..479 -> "دقة الفيديو منخفضة (${qualityLabel})؛ قد تكون قراءة الخريطة المصغرة غير واضحة."
                else -> null
            }

            require(sizeMb.isFinite() && sizeMb >= 0.0) { "حجم ملف الفيديو غير صالح." }
            require(rotationDeg in setOf(0, 90, 180, 270)) { "زاوية دوران الفيديو غير صالحة ($rotationDeg)." }
            require(bitrate >= 0) { "معدل البت غير صالح." }

            LocalVideoMeta(
                uriString = uri.toString(),
                fileName = displayName,
                sizeMb = sizeMb,
                durationSec = durationSec,
                width = width,
                height = height,
                rotationDeg = rotationDeg,
                bitrateKbps = bitrate / 1000,
                qualityLabel = qualityLabel,
                validationWarning = warning
            )
        }
    }

    /**
     * يحسب منطقة الخريطة المصغرة مع مراعاة اتجاه الشاشة (طولي/عرضي)
     * وموضع الخريطة (يسار افتراضي أو يمين معكوس) والشاشات العريضة مثل S24 Ultra.
     */
    fun computeMinimapRect(
        frameWidth: Int,
        frameHeight: Int,
        rotationDeg: Int,
        placement: MinimapPlacement
    ): PixelRect {
        require(frameWidth > 0 && frameHeight > 0) {
            "أبعاد الإطار (${frameWidth}×${frameHeight}) يجب أن تكون موجبة."
        }

        val isPortraitFrame = frameHeight > frameWidth
        val gameTop: Int
        val gameHeight: Int
        val gameWidth = frameWidth
        if (isPortraitFrame) {
            val estimatedGameH = ((frameWidth * 9.0) / 16.0).toInt().coerceIn(frameHeight / 4, frameHeight)
            gameTop = ((frameHeight - estimatedGameH) / 2).coerceAtLeast(0)
            gameHeight = estimatedGameH
        } else {
            gameTop = 0
            gameHeight = frameHeight
        }

        val aspect = gameWidth.toFloat() / gameHeight.coerceAtLeast(1).toFloat()
        val widthFraction = if (aspect > 2.0f) 0.19f else 0.22f
        val heightFraction = 0.35f

        val cropW = (gameWidth * widthFraction).toInt().coerceIn(minOf(48, frameWidth), frameWidth)
        val cropH = (gameHeight * heightFraction).toInt().coerceIn(minOf(48, frameHeight), frameHeight)

        val sideMargin = if (aspect > 2.0f) (gameWidth * 0.015f).toInt() else 0
        val topMargin = (gameHeight * 0.02f).toInt()

        val effectiveMirror = placement == MinimapPlacement.TOP_RIGHT_MIRRORED

        val left = if (effectiveMirror) {
            (frameWidth - cropW - sideMargin).coerceAtLeast(0)
        } else {
            sideMargin.coerceIn(0, (frameWidth - cropW).coerceAtLeast(0))
        }
        val top = (gameTop + topMargin).coerceIn(0, (frameHeight - cropH).coerceAtLeast(0))

        return PixelRect(left = left, top = top, width = cropW, height = cropH)
    }

    suspend fun extractMatchFramesWithMinimap(
        context: Context,
        meta: LocalVideoMeta,
        focusSec: Int,
        placement: MinimapPlacement
    ): List<ExtractedFrameBundle> {
        val dur = meta.durationSec.coerceAtLeast(1)
        val clampedFocus = focusSec.coerceIn(0, dur)
        val samplePoints = if (dur >= 12) {
            listOf(
                (dur * 0.20).toInt().coerceAtLeast(1),
                clampedFocus,
                (dur * 0.80).toInt().coerceAtLeast(1)
            ).distinct().sorted()
        } else {
            listOf(clampedFocus)
        }

        val retriever = MediaMetadataRetriever()
        val results = mutableListOf<ExtractedFrameBundle>()
        var previousThumbLuma: IntArray? = null

        try {
            retriever.setDataSource(context, Uri.parse(meta.uriString))

            for (sec in samplePoints) {
                currentCoroutineContext().ensureActive()

                val rawOrScaled = decodeScaledFrame(retriever, sec, meta) ?: continue
                var workingBitmap: Bitmap = rawOrScaled

                try {
                    val roi = computeMinimapRect(
                        frameWidth = workingBitmap.width,
                        frameHeight = workingBitmap.height,
                        rotationDeg = meta.rotationDeg,
                        placement = placement
                    )
                    val rightEdge = roi.left.toLong() + roi.width.toLong()
                    val bottomEdge = roi.top.toLong() + roi.height.toLong()
                    val isWithinBounds = workingBitmap.width > 0 && workingBitmap.height > 0 &&
                        rightEdge <= workingBitmap.width.toLong() && bottomEdge <= workingBitmap.height.toLong()

                    val minimapCrop = if (isWithinBounds) {
                        runCatching {
                            val sub = Bitmap.createBitmap(workingBitmap, roi.left, roi.top, roi.width, roi.height)
                            val compact = sub.copy(Bitmap.Config.RGB_565, false)
                            if (compact != null) {
                                if (compact !== sub) sub.recycle()
                                compact
                            } else {
                                sub
                            }
                        }.getOrNull()
                    } else {
                        null
                    }

                    val analysis = analyzeBitmapSignals(
                        frame = workingBitmap,
                        minimap = minimapCrop,
                        sec = sec,
                        cornerLabel = placement.labelAr,
                        previousThumbLuma = previousThumbLuma
                    )
                    previousThumbLuma = analysis.second

                    val preview = toMemoryFriendlyPreview(workingBitmap)
                    if (preview !== workingBitmap) {
                        workingBitmap.recycle()
                        workingBitmap = preview
                    }

                    results.add(
                        ExtractedFrameBundle(
                            timestampSec = sec,
                            fullFrame = workingBitmap,
                            minimapCrop = minimapCrop,
                            signals = analysis.first
                        )
                    )
                } catch (t: Throwable) {
                    if (!workingBitmap.isRecycled) workingBitmap.recycle()
                    throw t
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            results.forEach { bundle ->
                if (!bundle.fullFrame.isRecycled) bundle.fullFrame.recycle()
                bundle.minimapCrop?.let { if (!it.isRecycled) it.recycle() }
            }
            throw ce
        } catch (_: Throwable) {
            // يعيد ما تم استخراجه بأمان دون انهيار التطبيق
        } finally {
            runCatching { retriever.release() }
        }
        return results
    }

    private fun decodeScaledFrame(
        retriever: MediaMetadataRetriever,
        sec: Int,
        meta: LocalVideoMeta
    ): Bitmap? {
        val timeUs = sec.toLong() * 1_000_000L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1 && meta.width > 0 && meta.height > 0) {
            val isSwapped = meta.rotationDeg == 90 || meta.rotationDeg == 270
            val displayW = if (isSwapped) meta.height else meta.width
            val displayH = if (isSwapped) meta.width else meta.height
            val targetW = minOf(displayW, 960)
            val targetH = ((displayH.toLong() * targetW) / displayW.coerceAtLeast(1)).toInt().coerceAtLeast(1)
            val scaled = runCatching {
                retriever.getScaledFrameAtTime(
                    timeUs,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    targetW,
                    targetH
                )
            }.getOrNull()
            if (scaled != null) return scaled
        }
        return retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
    }

    private fun toMemoryFriendlyPreview(source: Bitmap): Bitmap {
        val targetW = minOf(source.width, PREVIEW_MAX_WIDTH)
        val targetH = ((source.height.toLong() * targetW) / source.width.coerceAtLeast(1)).toInt().coerceAtLeast(1)
        val scaled = if (source.width > PREVIEW_MAX_WIDTH) {
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source
        }
        val rgb565 = scaled.copy(Bitmap.Config.RGB_565, false) ?: scaled
        if (scaled !== source && scaled !== rgb565 && !scaled.isRecycled) {
            scaled.recycle()
        }
        return rgb565
    }

    private fun analyzeBitmapSignals(
        frame: Bitmap,
        minimap: Bitmap?,
        sec: Int,
        cornerLabel: String,
        previousThumbLuma: IntArray?
    ): Pair<FrameVisualSignals, IntArray> {
        val sampleW = 48
        val sampleH = 27
        val thumb = Bitmap.createScaledBitmap(frame, sampleW, sampleH, false)
        val pixels = IntArray(sampleW * sampleH)
        thumb.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
        if (thumb !== frame) thumb.recycle()

        var lumaSum = 0.0
        var satSum = 0.0
        val currentLumaArr = IntArray(pixels.size)

        for (i in pixels.indices) {
            val p = pixels[i]
            val r = Color.red(p)
            val g = Color.green(p)
            val b = Color.blue(p)
            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val luma = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0
            val sat = if (maxC == 0) 0.0 else (maxC - minC).toDouble() / maxC.toDouble()
            lumaSum += luma
            satSum += sat
            currentLumaArr[i] = (luma * 255.0).toInt()
        }

        val avgLuma = (lumaSum / pixels.size).toFloat()
        val avgSat = (satSum / pixels.size).toFloat()

        val motionDelta = previousThumbLuma?.let { prev ->
            var diff = 0L
            val n = min(prev.size, currentLumaArr.size)
            for (i in 0 until n) diff += abs(prev[i] - currentLumaArr[i])
            (diff.toFloat() / (n * 255f))
        }

        var minimapActiveRatio = 0f
        if (minimap != null) {
            val mw = 24
            val mh = 24
            val mThumb = Bitmap.createScaledBitmap(minimap, mw, mh, false)
            val mPixels = IntArray(mw * mh)
            mThumb.getPixels(mPixels, 0, mw, 0, 0, mw, mh)
            if (mThumb !== minimap) mThumb.recycle()

            var activeCount = 0
            for (p in mPixels) {
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)
                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val sat = if (maxC == 0) 0f else (maxC - minC).toFloat() / maxC.toFloat()
                if (maxC > 75 && sat > 0.25f) activeCount++
            }
            minimapActiveRatio = activeCount.toFloat() / mPixels.size.toFloat()
        }

        val isBlack = avgLuma < 0.06f
        val isGrayDeath = !isBlack && avgSat < 0.14f && avgLuma in 0.10f..0.65f

        val signals = FrameVisualSignals(
            timestampSec = sec,
            averageLuma = avgLuma,
            averageSaturation = avgSat,
            isLikelyBlackFrame = isBlack,
            isLikelyGrayDeathScreen = isGrayDeath,
            minimapActiveRatio = minimapActiveRatio,
            minimapCornerUsed = cornerLabel,
            frameMotionDelta = motionDelta
        )
        return signals to currentLumaArr
    }
}
