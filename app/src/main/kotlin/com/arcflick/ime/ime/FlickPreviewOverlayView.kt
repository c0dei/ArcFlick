package com.arcflick.ime.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.widget.PopupWindow
import com.arcflick.ime.model.FlickDirection
import com.arcflick.ime.model.FlickKey
import com.arcflick.ime.model.FlickPreviewStyle
import com.arcflick.ime.model.KeyboardFontFamily
import com.arcflick.ime.model.KeyboardFontResolver
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes
import kotlin.math.cos
import kotlin.math.sin

/**
 * 非タッチ透過 PopupWindow を使ってキーボード外（上部）にもはみ出して描画できるフリックプレビュー。
 * これにより、最上段〜最下段のどのキーを押してもボタン上端から完全に一定の距離にプレビューを表示できる。
 */
class FlickPreviewPopup(context: Context) {

  private val density = context.resources.displayMetrics.density
  private val screenWidth = context.resources.displayMetrics.widthPixels
  private fun dp(v: Float): Float = v * density
  private fun dpInt(v: Float): Int = (v * density).toInt()

  private val contentView = PreviewCanvasView(context)
  private val popupWindow = PopupWindow(contentView, 1, 1, false).apply {
    isTouchable = false
    isClippingEnabled = false
    setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
    elevation = dp(6f)
  }

  private val anchorLoc = IntArray(2)

  fun applyTheme(palette: KeyboardPalette) {
    contentView.applyTheme(palette)
  }

  fun applyTypography(fontFamily: KeyboardFontFamily, fontScalePercent: Int) {
    contentView.applyTypography(fontFamily, fontScalePercent)
  }

  fun showFlick(
    anchorView: View,
    key: FlickKey,
    keyCenterXInAnchor: Float,
    keyTopYInAnchor: Float,
    rotationDeg: Float,
    rotateWithArc: Boolean,
    dir: FlickDirection,
    style: FlickPreviewStyle,
    clearanceDp: Float,
    animate: Boolean,
  ) {
    if (!anchorView.isAttachedToWindow) return

    val (wPx, hPx) = when (style) {
      FlickPreviewStyle.SIMPLE -> dpInt(84f) to dpInt(84f)
      FlickPreviewStyle.FIVE_WAY_SQUARE -> dpInt(156f) to dpInt(156f)
      FlickPreviewStyle.FIVE_WAY_ROUND -> dpInt(148f) to dpInt(148f)
    }

    contentView.setFlickState(
      key = key,
      rotationDeg = rotationDeg,
      rotateWithArc = rotateWithArc,
      dir = dir,
      style = style,
      animate = animate,
    )

    anchorView.getLocationInWindow(anchorLoc)
    val x = (anchorLoc[0] + keyCenterXInAnchor - wPx * 0.5f).toInt()
      .coerceIn(dpInt(4f), (screenWidth - wPx - dpInt(4f)).coerceAtLeast(0))
    // プレビューの下端がボタン上端から clearanceDp だけ上に来るよう全段で厳密統一
    val y = (anchorLoc[1] + keyTopYInAnchor - hPx - dp(clearanceDp)).toInt()

    showOrUpdate(anchorView, x, y, wPx, hPx)
  }

  fun showSingleKey(
    anchorView: View,
    label: String,
    keyCenterXInAnchor: Float,
    keyTopYInAnchor: Float,
    clearanceDp: Float,
    animate: Boolean,
  ) {
    if (!anchorView.isAttachedToWindow) return
    val wPx = dpInt(68f)
    val hPx = dpInt(72f)
    contentView.setSingleState(label = label, animate = animate)

    anchorView.getLocationInWindow(anchorLoc)
    val x = (anchorLoc[0] + keyCenterXInAnchor - wPx * 0.5f).toInt()
      .coerceIn(dpInt(4f), (screenWidth - wPx - dpInt(4f)).coerceAtLeast(0))
    val y = (anchorLoc[1] + keyTopYInAnchor - hPx - dp(clearanceDp)).toInt()

    showOrUpdate(anchorView, x, y, wPx, hPx)
  }

  private fun showOrUpdate(anchorView: View, x: Int, y: Int, w: Int, h: Int) {
    try {
      if (popupWindow.isShowing) {
        popupWindow.update(x, y, w, h)
      } else {
        popupWindow.width = w
        popupWindow.height = h
        popupWindow.showAtLocation(anchorView, Gravity.NO_GRAVITY, x, y)
      }
    } catch (_: Exception) {
    }
  }

  fun hide() {
    contentView.clearState()
    if (popupWindow.isShowing) {
      try {
        popupWindow.dismiss()
      } catch (_: Exception) {
      }
    }
  }

  private class PreviewCanvasView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private var visibleKey: FlickKey? = null
    private var singleChar: String? = null
    private var keyRotationDeg = 0f
    private var rotatePreviewWithArc = false
    private var direction = FlickDirection.CENTER
    private var previewStyle = FlickPreviewStyle.SIMPLE
    private var enableAnimations = true

    private var showStartTimeMs = 0L
    private var dirChangeTimeMs = 0L

    private val cardRect = RectF()
    private val tileRect = RectF()

    private val simpleCardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = Color.parseColor("#2B303B")
    }
    private val simpleCardStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = dp(1.5f)
      color = Color.parseColor("#4B5563")
    }
    private val simpleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textAlign = Paint.Align.CENTER
      textSize = dp(30f)
    }
    private val shadowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = Color.parseColor("#EE141821")
    }
    private val centerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = Color.parseColor("#2563EB")
    }
    private val petalBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.FILL
      color = Color.parseColor("#232834")
    }
    private val inactiveStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = dp(1.2f)
      color = Color.parseColor("#3F4756")
    }
    private val activeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = dp(1.8f)
      color = Color.parseColor("#60A5FA")
    }
    private val mainTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.WHITE
      textAlign = Paint.Align.CENTER
      textSize = dp(22f)
      isFakeBoldText = true
    }
    private val petalTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      color = Color.parseColor("#CBD5E1")
      textAlign = Paint.Align.CENTER
      textSize = dp(15f)
    }

    private var palette: KeyboardPalette = KeyboardThemes.DARK

    fun applyTheme(newPalette: KeyboardPalette) {
      palette = newPalette
      simpleCardBgPaint.color = newPalette.keyFill
      simpleCardStrokePaint.color = newPalette.keyBorder
      simpleTextPaint.color = newPalette.textPrimary
      shadowBgPaint.color = newPalette.previewPlate
      centerBgPaint.color = newPalette.accent
      petalBgPaint.color = newPalette.surfaceElevated
      inactiveStrokePaint.color = newPalette.keyBorder
      activeStrokePaint.color = newPalette.accentBorder
      mainTextPaint.color = newPalette.textOnAccent
      petalTextPaint.color = newPalette.textSecondary
      invalidate()
    }

    fun applyTypography(fontFamily: KeyboardFontFamily, fontScalePercent: Int) {
      val scale = fontScalePercent.coerceIn(70, 140) / 100f
      val tf = KeyboardFontResolver.resolve(context, fontFamily)
      simpleTextPaint.textSize = dp(30f) * scale
      simpleTextPaint.typeface = tf
      mainTextPaint.textSize = dp(22f) * scale
      mainTextPaint.typeface = tf
      petalTextPaint.textSize = dp(15f) * scale
      petalTextPaint.typeface = tf
      invalidate()
    }

    fun setFlickState(
      key: FlickKey,
      rotationDeg: Float,
      rotateWithArc: Boolean,
      dir: FlickDirection,
      style: FlickPreviewStyle,
      animate: Boolean,
    ) {
      val isNew = visibleKey != key
      val isDirChanged = direction != dir
      visibleKey = key
      singleChar = null
      keyRotationDeg = rotationDeg
      rotatePreviewWithArc = rotateWithArc
      direction = dir
      previewStyle = style
      enableAnimations = animate
      val now = SystemClock.uptimeMillis()
      if (isNew) showStartTimeMs = now
      if (isNew || isDirChanged) dirChangeTimeMs = now
      invalidate()
    }

    fun setSingleState(label: String, animate: Boolean) {
      val isNew = singleChar != label
      visibleKey = null
      singleChar = label
      enableAnimations = animate
      if (isNew) showStartTimeMs = SystemClock.uptimeMillis()
      invalidate()
    }

    fun clearState() {
      visibleKey = null
      singleChar = null
    }

    override fun onDraw(canvas: Canvas) {
      super.onDraw(canvas)
      if (width <= 0 || height <= 0) return
      val now = SystemClock.uptimeMillis()
      val cx = width * 0.5f
      val cy = height * 0.5f

      val popScale = if (enableAnimations) {
        val t = ((now - showStartTimeMs) / 95f).coerceIn(0f, 1f)
        if (t < 1f) {
          postInvalidateOnAnimation()
          0.82f + 0.23f * t - 0.05f * t * t
        } else {
          1f
        }
      } else {
        1f
      }

      val single = singleChar
      if (single != null) {
        drawSimpleCard(canvas, single, cx, cy, popScale, rotationDeg = 0f)
        return
      }

      val key = visibleKey ?: return
      val dirPulse = if (enableAnimations) {
        val dt = ((now - dirChangeTimeMs) / 85f).coerceIn(0f, 1f)
        if (dt < 1f) {
          postInvalidateOnAnimation()
          1.12f - 0.12f * dt
        } else {
          1f
        }
      } else {
        1f
      }

      val appliedRotation = if (rotatePreviewWithArc) keyRotationDeg else 0f

      when (previewStyle) {
        FlickPreviewStyle.SIMPLE -> {
          drawSimpleCard(canvas, key.charFor(direction), cx, cy, popScale * dirPulse, appliedRotation)
        }
        FlickPreviewStyle.FIVE_WAY_SQUARE -> {
          drawSingleBoxFiveWay(canvas, key, cx, cy, popScale, dirPulse, appliedRotation)
        }
        FlickPreviewStyle.FIVE_WAY_ROUND -> {
          drawRoundFiveWay(canvas, key, cx, cy, popScale, dirPulse, appliedRotation)
        }
      }
    }

    private fun drawSimpleCard(
      canvas: Canvas,
      text: String,
      cx: Float,
      cy: Float,
      scale: Float,
      rotationDeg: Float,
    ) {
      val halfW = dp(30f)
      val halfH = dp(32f)
      canvas.save()
      canvas.translate(cx, cy)
      if (rotationDeg != 0f) canvas.rotate(rotationDeg)
      canvas.scale(scale, scale)
      cardRect.set(-halfW, -halfH, halfW, halfH)
      canvas.drawRoundRect(cardRect, dp(12f), dp(12f), simpleCardBgPaint)
      canvas.drawRoundRect(cardRect, dp(12f), dp(12f), simpleCardStrokePaint)
      val yOff = -(simpleTextPaint.descent() + simpleTextPaint.ascent()) * 0.5f
      canvas.drawText(text, 0f, yOff, simpleTextPaint)
      canvas.restore()
    }

    private fun drawSingleBoxFiveWay(
      canvas: Canvas,
      key: FlickKey,
      cx: Float,
      cy: Float,
      popScale: Float,
      dirPulse: Float,
      rotationDeg: Float,
    ) {
      val boxHalf = dp(58f)
      val cellStep = dp(35f)
      val highlightHalf = dp(17f)

      canvas.save()
      canvas.translate(cx, cy)
      if (rotationDeg != 0f) canvas.rotate(rotationDeg)
      canvas.scale(popScale, popScale)

      cardRect.set(-boxHalf, -boxHalf, boxHalf, boxHalf)
      canvas.drawRoundRect(cardRect, dp(16f), dp(16f), shadowBgPaint)
      canvas.drawRoundRect(cardRect, dp(16f), dp(16f), simpleCardStrokePaint)

      val slots = listOf(
        Triple(FlickDirection.CENTER, 0f, 0f),
        Triple(FlickDirection.LEFT, -cellStep, 0f),
        Triple(FlickDirection.UP, 0f, -cellStep),
        Triple(FlickDirection.RIGHT, cellStep, 0f),
        Triple(FlickDirection.DOWN, 0f, cellStep),
      )

      for ((dir, sx, sy) in slots) {
        val ch = key.rawCharFor(dir)
        if (ch.isEmpty()) continue
        val selected = direction == dir
        if (selected) {
          val h = highlightHalf * dirPulse
          tileRect.set(sx - h, sy - h, sx + h, sy + h)
          canvas.drawRoundRect(tileRect, dp(9f), dp(9f), centerBgPaint)
          canvas.drawRoundRect(tileRect, dp(9f), dp(9f), activeStrokePaint)
        }
        val tp = if (selected) mainTextPaint else petalTextPaint.apply {
          color = palette.textSecondary
          isFakeBoldText = false
        }
        val yOff = -(tp.descent() + tp.ascent()) * 0.5f
        canvas.drawText(ch, sx, sy + yOff, tp)
      }
      canvas.restore()
    }

    private fun drawRoundFiveWay(
      canvas: Canvas,
      key: FlickKey,
      cx: Float,
      cy: Float,
      popScale: Float,
      dirPulse: Float,
      rotationDeg: Float,
    ) {
      val outerRadius = dp(62f)
      val cellStep = dp(37f)
      val highlightRadius = dp(18f)

      canvas.save()
      canvas.translate(cx, cy)
      if (rotationDeg != 0f) canvas.rotate(rotationDeg)
      canvas.scale(popScale, popScale)

      // 四角型と同じく外枠1枚のみを描画し、文字ごとの個別枠線は描かない
      canvas.drawCircle(0f, 0f, outerRadius, shadowBgPaint)
      canvas.drawCircle(0f, 0f, outerRadius, simpleCardStrokePaint)

      val slots = listOf(
        Triple(FlickDirection.CENTER, 0f, 0f),
        Triple(FlickDirection.LEFT, -cellStep, 0f),
        Triple(FlickDirection.UP, 0f, -cellStep),
        Triple(FlickDirection.RIGHT, cellStep, 0f),
        Triple(FlickDirection.DOWN, 0f, cellStep),
      )

      for ((dir, sx, sy) in slots) {
        val ch = key.rawCharFor(dir)
        if (ch.isEmpty()) continue
        val selected = direction == dir
        if (selected) {
          val r = highlightRadius * dirPulse
          canvas.drawCircle(sx, sy, r, centerBgPaint)
          canvas.drawCircle(sx, sy, r, activeStrokePaint)
        }
        val tp = if (selected) mainTextPaint else petalTextPaint.apply {
          color = palette.textSecondary
          isFakeBoldText = false
        }
        val yOff = -(tp.descent() + tp.ascent()) * 0.5f
        canvas.drawText(ch, sx, sy + yOff, tp)
      }

      canvas.restore()
    }
  }
}
