package com.arcflick.ime.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.arcflick.ime.model.ArcConfig
import com.arcflick.ime.model.FlickDirection
import com.arcflick.ime.model.FlickKey
import com.arcflick.ime.model.InputMode
import com.arcflick.ime.model.JapaneseFlickLayout
import com.arcflick.ime.model.KeyAction
import com.arcflick.ime.model.KeyStyle
import com.arcflick.ime.model.KeyboardFontResolver
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class ArcKeyboardView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : View(context, attrs) {

  interface Listener {
    fun onFlickChar(text: String)
    fun onToggleReplaceLastChar(text: String)
    fun onDakutenSmall()
    fun onToggleCase()
    fun onBackspace()
    fun onSwipeDeleteStart()
    fun onSwipeDeleteUpdate(stepsLeft: Int)
    fun onSwipeDeleteCommit()
    fun onSwipeDeleteCancel()
    fun onSpace()
    fun onEnter()
    fun onToggleHand()
    fun onSwitchMode()
    fun onSwitchToQwerty()
    fun onOpenSymbols()
    fun onCursorLeft()
    fun onCursorRight()
  }

  interface PreviewListener {
    fun onShowFlickPreview(
      key: FlickKey,
      keyCenterXInKeyboard: Float,
      keyTopYInKeyboard: Float,
      rotationDeg: Float,
      direction: FlickDirection,
    )
    fun onHidePreview()
  }

  private data class KeyGeometry(
    val key: FlickKey,
    val cx: Float,
    val cy: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float,
  )

  private data class RippleEffect(
    val cx: Float,
    val cy: Float,
    val startMs: Long,
  )

  var listener: Listener? = null
  var previewListener: PreviewListener? = null
  var onSideSpaceChanged: ((sideWidthPx: Int, isRightHanded: Boolean) -> Unit)? = null

  private var config: ArcConfig = ArcConfig.load(context)
  private var inputMode: InputMode = InputMode.KANA
  private var hasComposing: Boolean = false
  private var keys: List<FlickKey> = JapaneseFlickLayout.buildKeys(config.isRightHanded, inputMode, hasComposing)
  private var keyGeometries: List<KeyGeometry> = emptyList()

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Float = v * density

  private var navBarBottomInsetPx = 0
  private var sideCandidatesBehind = false
  private var sideCandidatesActive = false
  private var hasBackgroundImage = false
  private var guidePivotX = 0f
  private var guidePivotY = 0f
  private var guideRadii: List<Float> = emptyList()

  // Active touch & animation state
  private var activePointerId = MotionEvent.INVALID_POINTER_ID
  private var activeGeom: KeyGeometry? = null
  private var activePressStartMs = 0L
  private var releasedGeom: KeyGeometry? = null
  private var releaseStartMs = 0L
  private val ripples = mutableListOf<RippleEffect>()

  private var touchDownX = 0f
  private var touchDownY = 0f
  private var currentDirection = FlickDirection.CENTER

  // スペースキーなぞりカーソル移動
  private var isSpaceCursorDragging = false
  private var spaceLastStepX = 0f

  // ⌫ 左スワイプ一括削除
  private var isBackspaceSwiping = false
  private var backspaceSwipeSteps = 0
  private var backspaceDidRepeat = false

  // トグル入力（連続タップ切替）状態
  private var lastToggleKeyLabel: String? = null
  private var lastToggleChars: List<String> = emptyList()
  private var lastToggleIndex = 0
  private var lastToggleTimeMs = 0L

  // Auto-repeat for Backspace / Cursor keys
  private val repeatHandler = Handler(Looper.getMainLooper())
  private val repeatRunnable = object : Runnable {
    override fun run() {
      val action = activeGeom?.key?.action ?: return
      when (action) {
        KeyAction.BACKSPACE -> {
          if (isBackspaceSwiping) return
          backspaceDidRepeat = true
          listener?.onBackspace()
        }
        KeyAction.CURSOR_LEFT -> listener?.onCursorLeft()
        KeyAction.CURSOR_RIGHT -> listener?.onCursorRight()
        else -> return
      }
      KeyboardFeedbackHelper.playStepTick(this@ArcKeyboardView, config)
      repeatHandler.postDelayed(this, 65L)
    }
  }

  // Paints (KeyboardPalette から動的反映)
  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var bgColor = palette.background

  private val keyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.parseColor("#2A2D34")
  }

  private val fnKeyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.parseColor("#353942")
  }

  private val modeAccentFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.parseColor("#C2410C")
  }

  private val enterAccentFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.parseColor("#1E3A5F")
  }

  private val activeKeyFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = Color.parseColor("#2563EB")
  }

  private val keyStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = dp(1f)
    color = Color.parseColor("#3F4450")
  }

  private val keyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#F3F4F6")
    textAlign = Paint.Align.CENTER
    textSize = dp(20f)
  }

  private val smallKeyTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#E5E7EB")
    textAlign = Paint.Align.CENTER
    textSize = dp(13.5f)
    isFakeBoldText = true
  }

  private val subLabelTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#8E96A4")
    textAlign = Paint.Align.CENTER
    textSize = dp(9.5f)
  }

  private val globeIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = dp(1.5f)
    color = Color.parseColor("#E5E7EB")
  }

  private val globeOval = RectF()

  private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = dp(1f)
    color = Color.parseColor("#2E3440")
    pathEffect = DashPathEffect(floatArrayOf(dp(5f), dp(5f)), 0f)
  }

  private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = dp(2f)
    color = Color.parseColor("#60A5FA")
  }

  private val keyRect = RectF()

  init {
    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      if (bottom != navBarBottomInsetPx) {
        navBarBottomInsetPx = bottom
        requestLayout()
        recomputeGeometry()
        invalidate()
      }
      insets
    }
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    bgColor = newPalette.background
    keyFillPaint.color = newPalette.keyFill
    fnKeyFillPaint.color = newPalette.fnKeyFill
    modeAccentFillPaint.color = newPalette.fnKeyFill
    enterAccentFillPaint.color = newPalette.enterKeyFill
    activeKeyFillPaint.color = newPalette.accent
    keyStrokePaint.color = newPalette.keyBorder
    keyTextPaint.color = newPalette.textPrimary
    smallKeyTextPaint.color = newPalette.textSecondary
    subLabelTextPaint.color = newPalette.textMuted
    globeIconPaint.color = newPalette.textSecondary
    guidePaint.color = newPalette.guideLine
    ripplePaint.color = newPalette.accentBorder
    invalidate()
  }

  fun updateConfig(newConfig: ArcConfig) {
    config = newConfig
    val scale = config.fontScalePercent.coerceIn(70, 140) / 100f
    val tf = KeyboardFontResolver.resolve(context, config.fontFamily)
    keyTextPaint.textSize = dp(20f) * scale
    keyTextPaint.typeface = tf
    smallKeyTextPaint.textSize = dp(13.5f) * scale
    smallKeyTextPaint.typeface = tf
    subLabelTextPaint.textSize = dp(9.5f) * scale
    subLabelTextPaint.typeface = tf
    rebuildKeys()
    requestLayout()
    recomputeGeometry()
    invalidate()
  }

  fun updateInputState(mode: InputMode, composing: Boolean) {
    if (inputMode == mode && hasComposing == composing) return
    if (inputMode != mode) resetToggleState()
    inputMode = mode
    hasComposing = composing
    rebuildKeys()
    recomputeGeometry()
    invalidate()
  }

  fun resetToggleState() {
    lastToggleKeyLabel = null
    lastToggleChars = emptyList()
    lastToggleIndex = 0
    lastToggleTimeMs = 0L
  }

  private fun rebuildKeys() {
    keys = JapaneseFlickLayout.buildKeys(config.isRightHanded, inputMode, hasComposing)
  }

  private fun effectiveKeyWidthPx(availableWidthPx: Float): Float {
    val desiredW = dp(config.keyWidthDp)
    val gap = dp(config.keyGapDp)
    val hMargin = dp(config.horizontalMarginDp)
    if (availableWidthPx <= 0f) return desiredW

    val maxTotalW = (availableWidthPx - hMargin * 2f).coerceAtLeast(dp(200f))
    val maxKeyW = (maxTotalW - (COLS - 1) * gap) / COLS
    if (config.columnTiltDeg <= 0.2f && config.flatFullWidth) {
      return maxKeyW.coerceAtLeast(dp(36f))
    }
    return desiredW.coerceAtMost(maxKeyW).coerceAtLeast(dp(36f))
  }

  private fun computeRequiredHeightPx(availableWidthPx: Float): Int {
    val keyW = effectiveKeyWidthPx(availableWidthPx)
    val keyH = dp(config.keyHeightDp)
    val gap = dp(config.keyGapDp)
    val topPadding = dp(12f)
    val bottomPadding = dp(config.bottomMarginDp) + navBarBottomInsetPx

    val rowPitch = keyH + gap
    val colPitch = keyW + gap
    val tiltDeg = config.columnTiltDeg

    val extraDrop = if (tiltDeg > 0.2f) {
      val stepRad = Math.toRadians(tiltDeg.toDouble())
      val rBase = (colPitch / stepRad).toFloat()
      val rOuter = rBase + (ROWS - 1) * rowPitch
      val maxAngleRad = Math.toRadians((tiltDeg * (COLS - 1)).toDouble())
      val arcDrop = (rOuter * (1.0 - cos(maxAngleRad))).toFloat()
      val cornerDrop = (keyW * 0.5f * sin(maxAngleRad)).toFloat()
      arcDrop + cornerDrop
    } else {
      0f
    }

    val contentHeight = ROWS * keyH + (ROWS - 1) * gap + extraDrop
    return (topPadding + contentHeight + bottomPadding).toInt().coerceAtLeast(dp(220f).toInt())
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val width = MeasureSpec.getSize(widthMeasureSpec)
    setMeasuredDimension(width, computeRequiredHeightPx(width.toFloat()))
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    recomputeGeometry()
  }

  private fun recomputeGeometry() {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return

    val keyW = effectiveKeyWidthPx(w)
    val keyH = dp(config.keyHeightDp)
    val gap = dp(config.keyGapDp)
    val hMargin = dp(config.horizontalMarginDp)
    val bMargin = dp(config.bottomMarginDp) + navBarBottomInsetPx

    val colPitch = keyW + gap
    val rowPitch = keyH + gap
    val tiltDeg = config.columnTiltDeg

    val rawGeoms = if (tiltDeg <= 0.2f) {
      guideRadii = emptyList()
      val totalW = COLS * keyW + (COLS - 1) * gap
      val startX = if (config.isRightHanded) {
        w - hMargin - totalW + keyW * 0.5f
      } else {
        hMargin + keyW * 0.5f
      }
      val bottomY = h - bMargin - keyH * 0.5f

      keys.map { key ->
        val cx = startX + key.col * colPitch
        val cy = bottomY - key.ring * rowPitch
        KeyGeometry(key, cx, cy, keyW, keyH, 0f)
      }
    } else {
      val stepRad = Math.toRadians(tiltDeg.toDouble())
      val rBase = (colPitch / stepRad).toFloat()

      val temp = keys.map { key ->
        val colFromThumbEdge = if (config.isRightHanded) {
          (COLS - 1) - key.col
        } else {
          key.col
        }
        val signedAngleDeg = if (config.isRightHanded) {
          -colFromThumbEdge * tiltDeg
        } else {
          colFromThumbEdge * tiltDeg
        }
        val rad = Math.toRadians(signedAngleDeg.toDouble())
        val radius = rBase + key.ring * rowPitch

        val rx = (radius * sin(rad)).toFloat()
        val ry = (-radius * cos(rad)).toFloat()
        KeyGeometry(key, rx, ry, keyW, keyH, signedAngleDeg)
      }

      var minX = Float.MAX_VALUE
      var maxX = -Float.MAX_VALUE
      var maxY = -Float.MAX_VALUE
      for (g in temp) {
        val rad = Math.toRadians(abs(g.rotationDeg).toDouble())
        val halfW = (g.width * 0.5f * cos(rad) + g.height * 0.5f * sin(rad)).toFloat()
        val halfH = (g.width * 0.5f * sin(rad) + g.height * 0.5f * cos(rad)).toFloat()
        if (g.cx - halfW < minX) minX = g.cx - halfW
        if (g.cx + halfW > maxX) maxX = g.cx + halfW
        if (g.cy + halfH > maxY) maxY = g.cy + halfH
      }

      val shiftX = if (config.isRightHanded) {
        ((w - hMargin) - maxX).coerceAtLeast(hMargin - minX)
      } else {
        (hMargin - minX).coerceAtMost((w - hMargin) - maxX)
      }
      val shiftY = (h - bMargin) - maxY

      guidePivotX = shiftX
      guidePivotY = shiftY
      guideRadii = (0 until ROWS).map { rBase + it * rowPitch }

      temp.map { it.copy(cx = it.cx + shiftX, cy = it.cy + shiftY) }
    }

    keyGeometries = rawGeoms

    // 空きスペース幅を通知（横並び候補パネル用）
    if (rawGeoms.isNotEmpty()) {
      var minX = Float.MAX_VALUE
      var maxX = -Float.MAX_VALUE
      for (g in rawGeoms) {
        val rad = Math.toRadians(abs(g.rotationDeg).toDouble())
        val halfW = (g.width * 0.5f * cos(rad) + g.height * 0.5f * sin(rad)).toFloat()
        if (g.cx - halfW < minX) minX = g.cx - halfW
        if (g.cx + halfW > maxX) maxX = g.cx + halfW
      }
      val sidePx = if (config.isRightHanded) minX.toInt() else (w - maxX).toInt()
      onSideSpaceChanged?.invoke(sidePx.coerceAtLeast(0), config.isRightHanded)
    }
  }

  fun setSideCandidatesBehind(enabled: Boolean, hasCandidates: Boolean) {
    val active = enabled && hasCandidates
    if (sideCandidatesBehind == enabled && sideCandidatesActive == active) return
    sideCandidatesBehind = enabled
    sideCandidatesActive = active
    invalidate()
  }

  fun setHasBackgroundImage(enabled: Boolean) {
    if (hasBackgroundImage == enabled) return
    hasBackgroundImage = enabled
    invalidate()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (!sideCandidatesBehind && !hasBackgroundImage) {
      canvas.drawColor(bgColor)
    }

    if (width == 0 || height == 0) return

    val effectivePercent = if (sideCandidatesActive && config.keyOpacityPercent >= 95) {
      60
    } else {
      config.keyOpacityPercent.coerceIn(20, 100)
    }
    val fillAlpha = (effectivePercent * 255 / 100).coerceIn(50, 255)
    val strokeAlpha = (((effectivePercent + 12).coerceAtMost(100)) * 255 / 100).coerceIn(70, 255)
    keyFillPaint.alpha = fillAlpha
    fnKeyFillPaint.alpha = fillAlpha
    modeAccentFillPaint.alpha = fillAlpha
    enterAccentFillPaint.alpha = fillAlpha
    keyStrokePaint.alpha = strokeAlpha

    val now = SystemClock.uptimeMillis()
    var needsNextFrame = false

    if (config.showThumbGuide && guideRadii.isNotEmpty()) {
      for (r in guideRadii) {
        canvas.drawCircle(guidePivotX, guidePivotY, r, guidePaint)
      }
    }

    val cornerRadius = dp(10f)
    for (g in keyGeometries) {
      val isActive = g == activeGeom
      val fillPaint = when {
        isActive -> activeKeyFillPaint
        g.key.style == KeyStyle.ACCENT_MODE -> modeAccentFillPaint
        g.key.style == KeyStyle.ACCENT_ENTER -> enterAccentFillPaint
        g.key.style == KeyStyle.FUNCTION -> fnKeyFillPaint
        else -> keyFillPaint
      }

      var scale = 1f
      if (config.enableAnimations) {
        if (isActive) {
          val t = ((now - activePressStartMs) / 70f).coerceIn(0f, 1f)
          scale = 1f - 0.08f * t
          if (t < 1f) needsNextFrame = true
        } else if (g == releasedGeom) {
          val t = ((now - releaseStartMs) / 140f).coerceIn(0f, 1f)
          if (t < 1f) {
            // 離したときの軽快なスプリングバウンス
            scale = 0.92f + 0.13f * t - 0.05f * t * t
            needsNextFrame = true
          } else {
            releasedGeom = null
          }
        }
      }

      canvas.save()
      canvas.translate(g.cx, g.cy)
      canvas.rotate(g.rotationDeg)
      if (scale != 1f) {
        canvas.scale(scale, scale)
      }

      keyRect.set(-g.width * 0.5f, -g.height * 0.5f, g.width * 0.5f, g.height * 0.5f)
      canvas.drawRoundRect(keyRect, cornerRadius, cornerRadius, fillPaint)
      canvas.drawRoundRect(keyRect, cornerRadius, cornerRadius, keyStrokePaint)

      val isOnAccent = isActive || g.key.style == KeyStyle.ACCENT_ENTER
      if (g.key.action == KeyAction.SWITCH_QWERTY) {
        globeIconPaint.color = if (isOnAccent) palette.textOnAccent else palette.textSecondary
        drawMonochromeGlobe(canvas, 0f, 0f, dp(9.5f))
      } else if (g.key.subLabel.isNotEmpty()) {
        val textPaint = if (g.key.label.length >= 2) smallKeyTextPaint else keyTextPaint
        textPaint.color = if (isOnAccent) palette.textOnAccent else palette.textPrimary
        val mainYOffset = -(textPaint.descent() + textPaint.ascent()) * 0.5f - dp(6.5f)
        canvas.drawText(g.key.label, 0f, mainYOffset, textPaint)
        val subYOffset = -(subLabelTextPaint.descent() + subLabelTextPaint.ascent()) * 0.5f + dp(12.5f)
        canvas.drawText(g.key.subLabel, 0f, subYOffset, subLabelTextPaint)
      } else {
        val textPaint = if (g.key.label.length >= 2) smallKeyTextPaint else keyTextPaint
        textPaint.color = when {
          isOnAccent -> palette.textOnAccent
          g.key.style == KeyStyle.FUNCTION -> palette.textSecondary
          else -> palette.textPrimary
        }
        val textYOffset = -(textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText(g.key.label, 0f, textYOffset, textPaint)
      }

      canvas.restore()
    }

    // タップ波紋アニメーション
    if (config.enableAnimations && ripples.isNotEmpty()) {
      val iter = ripples.iterator()
      while (iter.hasNext()) {
        val rp = iter.next()
        val t = (now - rp.startMs) / 220f
        if (t >= 1f) {
          iter.remove()
        } else {
          needsNextFrame = true
          ripplePaint.alpha = ((1f - t) * 140f).toInt().coerceIn(0, 255)
          val radius = dp(12f) + dp(28f) * t
          canvas.drawCircle(rp.cx, rp.cy, radius, ripplePaint)
        }
      }
    }

    if (needsNextFrame) {
      postInvalidateOnAnimation()
    }
  }

  private fun drawMonochromeGlobe(canvas: Canvas, cx: Float, cy: Float, r: Float) {
    canvas.drawCircle(cx, cy, r, globeIconPaint)
    // 赤道
    canvas.drawLine(cx - r, cy, cx + r, cy, globeIconPaint)
    // 縦の楕円子午線
    globeOval.set(cx - r * 0.48f, cy - r, cx + r * 0.48f, cy + r)
    canvas.drawOval(globeOval, globeIconPaint)
  }

  private fun hitTestKey(x: Float, y: Float): KeyGeometry? {
    val hitSlop = dp(config.keyGapDp) * 0.5f
    var best: KeyGeometry? = null
    var bestDist = Float.MAX_VALUE

    for (g in keyGeometries) {
      val dx = x - g.cx
      val dy = y - g.cy
      val rad = Math.toRadians(-g.rotationDeg.toDouble())
      val lx = (dx * cos(rad) - dy * sin(rad)).toFloat()
      val ly = (dx * sin(rad) + dy * cos(rad)).toFloat()

      if (abs(lx) <= g.width * 0.5f + hitSlop && abs(ly) <= g.height * 0.5f + hitSlop) {
        val dist = hypot(lx, ly)
        if (dist < bestDist) {
          bestDist = dist
          best = g
        }
      }
    }
    return best
  }

  private fun computeFlickDirection(dx: Float, dy: Float, rotationDeg: Float): FlickDirection {
    val threshold = dp(config.flickThresholdDp)
    if (hypot(dx, dy) < threshold) return FlickDirection.CENTER

    val alongRight: Float
    val alongUp: Float
    if (config.alignFlickToArc) {
      val rad = Math.toRadians(rotationDeg.toDouble())
      val cosR = cos(rad).toFloat()
      val sinR = sin(rad).toFloat()
      alongRight = dx * cosR + dy * sinR
      alongUp = dx * sinR - dy * cosR
    } else {
      alongRight = dx
      alongUp = -dy
    }

    return if (abs(alongRight) >= abs(alongUp)) {
      if (alongRight >= 0f) FlickDirection.RIGHT else FlickDirection.LEFT
    } else {
      if (alongUp >= 0f) FlickDirection.UP else FlickDirection.DOWN
    }
  }

  private fun soundTypeFor(action: KeyAction): KeyboardFeedbackHelper.KeySoundType = when (action) {
    KeyAction.SPACE -> KeyboardFeedbackHelper.KeySoundType.SPACE
    KeyAction.BACKSPACE -> KeyboardFeedbackHelper.KeySoundType.DELETE
    KeyAction.ENTER -> KeyboardFeedbackHelper.KeySoundType.RETURN
    else -> KeyboardFeedbackHelper.KeySoundType.STANDARD
  }

  private fun toggleCandidatesFor(key: FlickKey): List<String> {
    if (key.action != KeyAction.FLICK_CHAR) return emptyList()
    return listOf(
      FlickDirection.CENTER,
      FlickDirection.LEFT,
      FlickDirection.UP,
      FlickDirection.RIGHT,
      FlickDirection.DOWN,
    ).map { key.rawCharFor(it) }.filter { it.isNotEmpty() }.distinct()
  }

  override fun onTouchEvent(event: MotionEvent): Boolean {
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        val x = event.x
        val y = event.y
        val hit = hitTestKey(x, y) ?: return false

        val now = SystemClock.uptimeMillis()
        activePointerId = event.getPointerId(0)
        activeGeom = hit
        activePressStartMs = now
        touchDownX = x
        touchDownY = y
        currentDirection = FlickDirection.CENTER
        isSpaceCursorDragging = false
        spaceLastStepX = x
        isBackspaceSwiping = false
        backspaceSwipeSteps = 0
        backspaceDidRepeat = false

        if (config.enableAnimations) {
          ripples.add(RippleEffect(hit.cx, hit.cy, now))
        }

        KeyboardFeedbackHelper.playKeyPress(this, config, soundTypeFor(hit.key.action))

        if (hit.key.action == KeyAction.FLICK_CHAR) {
          previewListener?.onShowFlickPreview(
            key = hit.key,
            keyCenterXInKeyboard = hit.cx,
            keyTopYInKeyboard = hit.cy - hit.height * 0.5f,
            rotationDeg = hit.rotationDeg,
            direction = currentDirection,
          )
        }

        when (hit.key.action) {
          KeyAction.BACKSPACE -> {
            resetToggleState()
            if (config.enableSwipeDelete) {
              // 左スワイプ一括削除と両立するため、タップ時は ACTION_UP、長押し時は 320ms 後に削除開始
              repeatHandler.removeCallbacks(repeatRunnable)
              repeatHandler.postDelayed(repeatRunnable, 320L)
            } else {
              listener?.onBackspace()
              repeatHandler.removeCallbacks(repeatRunnable)
              repeatHandler.postDelayed(repeatRunnable, 350L)
            }
          }
          KeyAction.CURSOR_LEFT -> {
            resetToggleState()
            listener?.onCursorLeft()
            repeatHandler.removeCallbacks(repeatRunnable)
            repeatHandler.postDelayed(repeatRunnable, 350L)
          }
          KeyAction.CURSOR_RIGHT -> {
            resetToggleState()
            listener?.onCursorRight()
            repeatHandler.removeCallbacks(repeatRunnable)
            repeatHandler.postDelayed(repeatRunnable, 350L)
          }
          else -> Unit
        }

        invalidate()
        return true
      }

      MotionEvent.ACTION_MOVE -> {
        val idx = event.findPointerIndex(activePointerId)
        val geom = activeGeom
        if (idx < 0 || geom == null) return false
        val mx = event.getX(idx)
        val my = event.getY(idx)

        when (geom.key.action) {
          KeyAction.FLICK_CHAR -> {
            val newDir = computeFlickDirection(
              dx = mx - touchDownX,
              dy = my - touchDownY,
              rotationDeg = geom.rotationDeg,
            )
            if (newDir != currentDirection) {
              currentDirection = newDir
              KeyboardFeedbackHelper.playFlickChange(this, config)
              previewListener?.onShowFlickPreview(
                key = geom.key,
                keyCenterXInKeyboard = geom.cx,
                keyTopYInKeyboard = geom.cy - geom.height * 0.5f,
                rotationDeg = geom.rotationDeg,
                direction = currentDirection,
              )
              invalidate()
            }
          }

          KeyAction.SPACE -> {
            if (config.enableSpaceCursorMove) {
              val dx = mx - touchDownX
              val dy = my - touchDownY
              if (!isSpaceCursorDragging && abs(dx) >= dp(14f) && abs(dx) >= abs(dy) * 0.8f) {
                isSpaceCursorDragging = true
                spaceLastStepX = mx
                resetToggleState()
              }
              if (isSpaceCursorDragging) {
                val stepPx = dp(12f)
                while (mx - spaceLastStepX >= stepPx) {
                  spaceLastStepX += stepPx
                  listener?.onCursorRight()
                  KeyboardFeedbackHelper.playStepTick(this, config)
                }
                while (spaceLastStepX - mx >= stepPx) {
                  spaceLastStepX -= stepPx
                  listener?.onCursorLeft()
                  KeyboardFeedbackHelper.playStepTick(this, config)
                }
              }
            }
          }

          KeyAction.BACKSPACE -> {
            if (config.enableSwipeDelete && !backspaceDidRepeat) {
              val leftPull = touchDownX - mx
              if (!isBackspaceSwiping && leftPull >= dp(20f)) {
                repeatHandler.removeCallbacks(repeatRunnable)
                isBackspaceSwiping = true
                backspaceSwipeSteps = 0
                listener?.onSwipeDeleteStart()
              }
              if (isBackspaceSwiping) {
                val newSteps = if (leftPull <= dp(12f)) {
                  0
                } else {
                  ((leftPull - dp(12f)) / dp(22f)).toInt() + 1
                }
                if (newSteps != backspaceSwipeSteps) {
                  backspaceSwipeSteps = newSteps
                  listener?.onSwipeDeleteUpdate(newSteps)
                  KeyboardFeedbackHelper.playStepTick(this, config)
                }
              }
            }
          }

          else -> Unit
        }
        return true
      }

      MotionEvent.ACTION_UP -> {
        val geom = activeGeom
        val dir = currentDirection
        val wasSpaceDragging = isSpaceCursorDragging
        val wasBsSwiping = isBackspaceSwiping
        val bsSteps = backspaceSwipeSteps
        val bsRepeated = backspaceDidRepeat
        clearActiveState(animateRelease = true)

        if (geom != null) {
          when (geom.key.action) {
            KeyAction.FLICK_CHAR -> {
              val text = geom.key.charFor(dir)
              if (text.isNotEmpty()) {
                val now = SystemClock.uptimeMillis()
                val canToggle = config.enableToggleInput &&
                  inputMode != InputMode.NUM &&
                  dir == FlickDirection.CENTER
                if (canToggle &&
                  lastToggleKeyLabel == geom.key.label &&
                  lastToggleChars.size > 1 &&
                  now - lastToggleTimeMs <= 850L
                ) {
                  lastToggleIndex = (lastToggleIndex + 1) % lastToggleChars.size
                  lastToggleTimeMs = now
                  listener?.onToggleReplaceLastChar(lastToggleChars[lastToggleIndex])
                } else {
                  listener?.onFlickChar(text)
                  if (canToggle) {
                    val candidates = toggleCandidatesFor(geom.key)
                    if (candidates.size > 1) {
                      lastToggleKeyLabel = geom.key.label
                      lastToggleChars = candidates
                      lastToggleIndex = candidates.indexOf(text).coerceAtLeast(0)
                      lastToggleTimeMs = now
                    } else {
                      resetToggleState()
                    }
                  } else {
                    resetToggleState()
                  }
                }
              }
            }
            KeyAction.DAKUTEN_SMALL -> {
              resetToggleState()
              listener?.onDakutenSmall()
            }
            KeyAction.TOGGLE_CASE -> {
              resetToggleState()
              listener?.onToggleCase()
            }
            KeyAction.BACKSPACE -> {
              if (wasBsSwiping) {
                if (bsSteps > 0) {
                  listener?.onSwipeDeleteCommit()
                } else {
                  listener?.onSwipeDeleteCancel()
                }
              } else if (config.enableSwipeDelete && !bsRepeated) {
                listener?.onBackspace()
              }
            }
            KeyAction.CURSOR_LEFT, KeyAction.CURSOR_RIGHT -> Unit
            KeyAction.SPACE -> {
              resetToggleState()
              if (!wasSpaceDragging) {
                listener?.onSpace()
              }
            }
            KeyAction.ENTER -> {
              resetToggleState()
              listener?.onEnter()
            }
            KeyAction.SWITCH_HAND -> {
              resetToggleState()
              listener?.onToggleHand()
            }
            KeyAction.SWITCH_MODE -> {
              resetToggleState()
              listener?.onSwitchMode()
            }
            KeyAction.SWITCH_QWERTY -> {
              resetToggleState()
              listener?.onSwitchToQwerty()
            }
            KeyAction.OPEN_SYMBOLS -> {
              resetToggleState()
              listener?.onOpenSymbols()
            }
          }
        }
        return true
      }

      MotionEvent.ACTION_CANCEL -> {
        val wasBsSwiping = isBackspaceSwiping
        clearActiveState(animateRelease = false)
        if (wasBsSwiping) {
          listener?.onSwipeDeleteCancel()
        }
        return true
      }
    }
    return super.onTouchEvent(event)
  }

  private fun clearActiveState(animateRelease: Boolean) {
    repeatHandler.removeCallbacks(repeatRunnable)
    if (animateRelease && config.enableAnimations && activeGeom != null) {
      releasedGeom = activeGeom
      releaseStartMs = SystemClock.uptimeMillis()
    }
    activePointerId = MotionEvent.INVALID_POINTER_ID
    activeGeom = null
    currentDirection = FlickDirection.CENTER
    isSpaceCursorDragging = false
    isBackspaceSwiping = false
    backspaceSwipeSteps = 0
    backspaceDidRepeat = false
    previewListener?.onHidePreview()
    invalidate()
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    repeatHandler.removeCallbacks(repeatRunnable)
  }

  companion object {
    private const val ROWS = JapaneseFlickLayout.ROWS
    private const val COLS = JapaneseFlickLayout.COLS
  }
}
