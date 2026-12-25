package com.jin10telegraph.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.jin10telegraph.data.AiBrief
import com.jin10telegraph.data.FlashItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object ShareCardRenderer {
    private const val CARD_WIDTH = 1080
    private const val OUTER_PAD = 44f
    private const val INNER_PAD = 52f

    suspend fun renderAndShareCard(
        context: Context,
        item: FlashItem,
        brief: AiBrief? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val bitmap = renderBitmap(item, brief)
            val dir = File(context.cacheDir, "share_cards").apply { mkdirs() }
            dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(8)?.forEach { it.delete() }

            val outFile = File(dir, "tickwire_card_${System.currentTimeMillis()}.png")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 96, fos)
            }
            bitmap.recycle()

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                outFile
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "[${item.displayTime} · ${item.source}] ${item.fullText}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "分享快讯卡片").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun renderBitmap(item: FlashItem, brief: AiBrief?): Bitmap {
        val cardLeft = OUTER_PAD
        val cardRight = CARD_WIDTH - OUTER_PAD
        val textLeft = cardLeft + INNER_PAD
        val textWidth = (cardRight - cardLeft - INNER_PAD * 2).toInt()

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 46f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            color = if (item.isImportant) Color.parseColor("#B3261E") else Color.parseColor("#1F1F1F")
        }

        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 38f
            typeface = Typeface.DEFAULT
            color = if (item.isImportant) Color.parseColor("#8C1D18") else Color.parseColor("#1F1F1F")
        }

        val briefPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 30f
            typeface = Typeface.DEFAULT
            color = Color.parseColor("#334155")
        }

        val titleLayout = if (item.title.isNotBlank()) {
            buildStaticLayout("【${item.title}】", titlePaint, textWidth, 1.32f)
        } else null

        val bodyLayout = buildStaticLayout(item.content, bodyPaint, textWidth, 1.48f)

        val briefLayout = if (brief != null) {
            val briefText = "核心与影响：${brief.coreImpact}\n后续催化：${brief.watchNext}\n▲ A股利好：${brief.aShareBullish}\n▼ A股利空：${brief.aShareBearish}"
            buildStaticLayout(briefText, briefPaint, textWidth - 56, 1.42f)
        } else null

        val headerHeight = 168f
        val metaHeight = 84f
        val titleBlockH = if (titleLayout != null) titleLayout.height + 24f else 0f
        val bodyBlockH = bodyLayout.height + 36f
        val briefBlockH = if (briefLayout != null) briefLayout.height + 92f else 0f
        val footerHeight = 112f

        val cardHeight = headerHeight + metaHeight + titleBlockH + bodyBlockH + briefBlockH + footerHeight
        val totalHeight = (cardHeight + OUTER_PAD * 2).toInt().coerceAtLeast(620)

        val bitmap = Bitmap.createBitmap(CARD_WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        canvas.drawColor(Color.parseColor("#F0F4F9"))

        val cardRect = RectF(cardLeft, OUTER_PAD, cardRight, OUTER_PAD + cardHeight)

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(22f, 0f, 8f, Color.argb(24, 15, 23, 42))
        }
        canvas.drawRoundRect(cardRect, 32f, 32f, shadowPaint)

        val headerRect = RectF(cardLeft, OUTER_PAD, cardRight, OUTER_PAD + headerHeight)
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B57D0")
        }
        canvas.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(cardRect, 32f, 32f, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clipPath)
        canvas.drawRect(headerRect, headerPaint)

        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 48f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        canvas.drawText("TickWire", textLeft, OUTER_PAD + 76f, brandPaint)

        val subBrandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D3E3FD")
            textSize = 26f
        }
        canvas.drawText("极速权威市场电报", textLeft, OUTER_PAD + 122f, subBrandPaint)

        val timeStr = listOf(item.dateHeader, item.displayTime).filter { it.isNotBlank() }.joinToString(" ")
        val timePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E8F0FE")
            textSize = 28f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(timeStr, cardRight - INNER_PAD, OUTER_PAD + 94f, timePaint)

        if (item.isImportant) {
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#B3261E")
            }
            canvas.drawRect(
                cardLeft,
                OUTER_PAD + headerHeight,
                cardLeft + 11f,
                OUTER_PAD + cardHeight - footerHeight,
                barPaint
            )
        }

        var cursorY = OUTER_PAD + headerHeight + 34f
        var badgeX = textLeft

        badgeX = drawBadge(
            canvas = canvas,
            text = item.source,
            x = badgeX,
            y = cursorY,
            bgColor = Color.parseColor("#E9EEF6"),
            textColor = Color.parseColor("#444746")
        ) + 16f

        if (item.isImportant) {
            drawBadge(
                canvas = canvas,
                text = "要闻",
                x = badgeX,
                y = cursorY,
                bgColor = Color.parseColor("#F9DEDC"),
                textColor = Color.parseColor("#B3261E")
            )
        }

        cursorY = OUTER_PAD + headerHeight + metaHeight

        if (titleLayout != null) {
            canvas.save()
            canvas.translate(textLeft, cursorY)
            titleLayout.draw(canvas)
            canvas.restore()
            cursorY += titleLayout.height + 24f
        }

        canvas.save()
        canvas.translate(textLeft, cursorY)
        bodyLayout.draw(canvas)
        canvas.restore()
        cursorY += bodyLayout.height + 36f

        if (briefLayout != null) {
            val boxRect = RectF(textLeft, cursorY, cardRight - INNER_PAD, cursorY + briefLayout.height + 64f)
            val boxBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F6F9FD") }
            canvas.drawRoundRect(boxRect, 20f, 20f, boxBg)

            val briefTagPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0B57D0")
                textSize = 26f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            canvas.drawText("✦ AI 研判与 A股映射", textLeft + 28f, cursorY + 36f, briefTagPaint)

            canvas.save()
            canvas.translate(textLeft + 28f, cursorY + 50f)
            briefLayout.draw(canvas)
            canvas.restore()
            cursorY += briefLayout.height + 92f
        }

        val footerTop = OUTER_PAD + cardHeight - footerHeight
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DCE2EA")
            strokeWidth = 2f
        }
        canvas.drawLine(textLeft, footerTop + 12f, cardRight - INNER_PAD, footerTop + 12f, linePaint)

        val footerLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#444746")
            textSize = 25f
        }
        canvas.drawText("信源：${item.source} · 由 TickWire 生成", textLeft, footerTop + 68f, footerLeftPaint)

        val footerRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#747775")
            textSize = 24f
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText("仅供参考，不构成投资建议", cardRight - INNER_PAD, footerTop + 68f, footerRightPaint)

        canvas.restore()
        return bitmap
    }

    private fun drawBadge(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        bgColor: Int,
        textColor: Int
    ): Float {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textColor
            textSize = 26f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tw = textPaint.measureText(text)
        val padH = 18f
        val boxH = 42f
        val rect = RectF(x, y, x + tw + padH * 2, y + boxH)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor }
        canvas.drawRoundRect(rect, 12f, 12f, bgPaint)
        canvas.drawText(text, x + padH, y + 30f, textPaint)
        return rect.right
    }

    private fun buildStaticLayout(
        text: String,
        paint: TextPaint,
        width: Int,
        lineSpacingMult: Float
    ): StaticLayout {
        return StaticLayout.Builder
            .obtain(text, 0, text.length, paint, width.coerceAtLeast(100))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(0f, lineSpacingMult)
            .setIncludePad(false)
            .build()
    }
}
