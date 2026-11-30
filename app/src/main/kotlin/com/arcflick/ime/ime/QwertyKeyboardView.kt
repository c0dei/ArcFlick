package com.arcflick.ime.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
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
import com.arcflick.ime.model.KeyboardFontResolver
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes

/**
 * Samsung キーボード準拠の 5 段 QWERTY（数字行付き）＋ 2 ページ記号キーボード。
 * - 全ページ（ABC / 1/2 / 2/2）で最下段（特に改行キー）のボタンサイズを完全固定
 * - 🌐（地球儀）キーは他キーと同じトーンで統一
 */
class QwertyKeyboardView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : View(context, attrs) {

  interface Listener {
    fun onCommitText(text: String)
    fun onBackspace()
    fun onSwipeDeleteStart()
    fun onSwipeDeleteUpdate(stepsLeft: Int)
    fun onSwipeDeleteCommit()
    fun onSwipeDeleteCancel()
    fun onSpace()
    fun onCursorLeft()
    fun onCursorRight()
    fun onEnter()
    fun onSwitchToArc12()
  }

  interface PreviewListener {
    fun onShowSinglePreview(label: String, xInKeyboard: Float, yInKeyboard: Float)
    fun onHidePreview()
  }

  private enum class QPage {
    ALPHA,
    SYM1,
    SYM2,
  }

  private enum class QKeyType {
    CHAR,
    SHIFT,
    BACKSPACE,
    TO_SYM1,
    TO_SYM2,
    TO_ALPHA,
    TO_ARC12,
    SPACE,
    ENTER,
  }

  private data class QKey(
    val label: String,
    val type: QKeyType = QKeyType.CHAR,
    val weight: Float = 1f,
    val rect: RectF = RectF(),
  )

  var listener: Listener? = null
  var previewListener: PreviewListener? = null

  private var config: ArcConfig = ArcConfig.load(context)
  private var navBarBottomInsetPx = 0
  private var hasBackgroundImage = false

  private var currentPage: QPage = QPage.ALPHA
  private var shiftOnce = false
  private var capsLock = false
  private var lastShiftTapMs = 0L

  private var activeKey: QKey? = null
  private var activePressStartMs = 0L
  private var touchDownX = 0f
  private var touchDownY = 0f
  private var isSpaceCursorDragging = false
  private var spaceLastStepX = 0f
  private var isBackspaceSwiping = false
  private var backspaceSwipeSteps = 0
  private var backspaceDidRepeat = false

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Float = v * density

  private val repeatHandler = Handler(Looper.getMainLooper())
  private val backspaceRepeat = object : Runnable {
    override fun run() {
      if (activeKey?.type == QKeyType.BACKSPACE && !isBackspaceSwiping) {
        backspaceDidRepeat = true
        listener?.onBackspace()
        KeyboardFeedbackHelper.playStepTick(this@QwertyKeyboardView, config)
        repeatHandler.postDelayed(this, 65L)
      }
    }
  }

  private fun bottomRow(leftLabel: String, leftType: QKeyType): List<QKey> = listOf(
    QKey(leftLabel, leftType, weight = 1.4f),
    QKey("🌐", QKeyType.TO_ARC12, weight = 1.2f),
    QKey(",", weight = 0.9f),
    QKey("English", QKeyType.SPACE, weight = 3.8f),
    QKey(".", weight = 0.9f),
    QKey("改行", QKeyType.ENTER, weight = 1.8f),
  )

  private val alphaRows: List<List<QKey>> = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map { QKey(it) },
    listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p").map { QKey(it) },
    listOf("a", "s", "d", "f", "g", "h", "j", "k", "l").map { QKey(it) },
    listOf(
      QKey("⇧", QKeyType.SHIFT, weight = 1.45f),
      QKey("z"), QKey("x"), QKey("c"), QKey("v"), QKey("b"), QKey("n"), QKey("m"),
      QKey("⌫", QKeyType.BACKSPACE, weight = 1.45f),
    ),
    bottomRow("!#1", QKeyType.TO_SYM1),
  )

  // Samsung Keyboard 1/2 記号配列
  private val sym1Rows: List<List<QKey>> = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map { QKey(it) },
    listOf("+", "×", "÷", "=", "/", "_", "<", ">", "[", "]").map { QKey(it) },
    listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")").map { QKey(it) },
    listOf(
      QKey("1/2", QKeyType.TO_SYM2, weight = 1.45f),
      QKey("-"), QKey("'"), QKey("\""), QKey(":"), QKey(";"), QKey(","), QKey("?"),
      QKey("⌫", QKeyType.BACKSPACE, weight = 1.45f),
    ),
    bottomRow("ABC", QKeyType.TO_ALPHA),
  )

  // Samsung Keyboard 2/2 記号配列
  private val sym2Rows: List<List<QKey>> = listOf(
    listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map { QKey(it) },
    listOf("`", "~", "\\", "|", "{", "}", "€", "£", "¥", "₩").map { QKey(it) },
    listOf("°", "•", "○", "●", "□", "■", "♠", "♡", "◇", "♣").map { QKey(it) },
    listOf(
      QKey("2/2", QKeyType.TO_SYM1, weight = 1.45f),
      QKey("☆"), QKey("▪"), QKey("¤"), QKey("《"), QKey("》"), QKey("¡"), QKey("¿"),
      QKey("⌫", QKeyType.BACKSPACE, weight = 1.45f),
    ),
    bottomRow("ABC", QKeyType.TO_ALPHA),
  )

  private fun currentRows(): List<List<QKey>> = when (currentPage) {
    QPage.ALPHA -> alphaRows
    QPage.SYM1 -> sym1Rows
    QPage.SYM2 -> sym2Rows
  }

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var bgColor = palette.background
  private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A2D34") }
  private val fnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#353942") }
  private val accentEnterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1E3A5F") }
  private val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2563EB") }
  private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = dp(1f)
    color = Color.parseColor("#3F4450")
  }
  private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#F3F4F6")
    textAlign = Paint.Align.CENTER
    textSize = dp(18.5f)
  }
  private val fnTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = Color.parseColor("#E5E7EB")
    textAlign = Paint.Align.CENTER
    textSize = dp(13.5f)
    isFakeBoldText = true
  }
  private val globeIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = dp(1.5f)
    color = Color.parseColor("#E5E7EB")
  }
  private val globeOval = RectF()

  init {
    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      if (bottom != navBarBottomInsetPx) {
        navBarBottomInsetPx = bottom
        requestLayout()
        layoutKeys()
        invalidate()
      }
      insets
    }
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    bgColor = newPalette.background
    keyPaint.color = newPalette.keyFill
    fnPaint.color = newPalette.fnKeyFill
    accentEnterPaint.color = newPalette.enterKeyFill
    activePaint.color = newPalette.accent
    strokePaint.color = newPalette.keyBorder
    textPaint.color = newPalette.textPrimary
    fnTextPaint.color = newPalette.textSecondary
    globeIconPaint.color = newPalette.textSecondary
    invalidate()
  }

  fun updateConfig(newConfig: ArcConfig) {
    config = newConfig
    val scale = config.fontScalePercent.coerceIn(70, 140) / 100f
    val tf = KeyboardFontResolver.resolve(context, config.fontFamily)
    textPaint.textSize = dp(18.5f) * scale
    textPaint.typeface = tf
    fnTextPaint.textSize = dp(13.5f) * scale
    fnTextPaint.typeface = tf
    requestLayout()
    layoutKeys()
    invalidate()
  }

  fun resetToAlpha() {
    if (currentPage != QPage.ALPHA) {
      currentPage = QPage.ALPHA
      layoutKeys()
      invalidate()
    }
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val w = MeasureSpec.getSize(widthMeasureSpec)
    val rowH = dp((config.keyHeightDp * 0.84f).coerceIn(40f, 52f))
    val gap = dp(5f)
    val totalH = (dp(8f) + 5 * rowH + 4 * gap + dp(config.bottomMarginDp) + navBarBottomInsetPx).toInt()
    setMeasuredDimension(w, totalH)
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    layoutKeys()
  }

  private fun layoutKeys() {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return

    val hPad = dp(4f)
    val gap = dp(5f)
    val topPad = dp(8f)
    val bottomPad = dp(config.bottomMarginDp) + navBarBottomInsetPx
    val availH = (h - topPad - bottomPad).coerceAtLeast(dp(180f))
    val rows = currentRows()
    val rowH = (availH - (rows.size - 1) * gap) / rows.size

    rows.forEachIndexed { rIdx, row ->
      val y0 = topPad + rIdx * (rowH + gap)
      val y1 = y0 + rowH
      val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat()
      val sideInset = if (currentPage == QPage.ALPHA && rIdx == 2) (w - hPad * 2f) * 0.05f else 0f
      val usableW = w - hPad * 2f - sideInset * 2f - (row.size - 1) * gap
      var x = hPad + sideInset
      for (key in row) {
        val kw = usableW * (key.weight / totalWeight)
        key.rect.set(x, y0, x + kw, y1)
        x += kw + gap
      }
    }
  }

  private fun displayLabel(key: QKey): String {
    if (key.type == QKeyType.SHIFT) {
      return when {
        capsLock -> "⇪"
        shiftOnce -> "⬆"
        else -> "⇧"
      }
    }
    if (key.type == QKeyType.CHAR && key.label.length == 1 && key.label[0] in 'a'..'z') {
      return if (shiftOnce || capsLock) key.label.uppercase() else key.label
    }
    return key.label
  }

  fun setHasBackgroundImage(enabled: Boolean) {
    if (hasBackgroundImage == enabled) return
    hasBackgroundImage = enabled
    invalidate()
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (!hasBackgroundImage) {
      canvas.drawColor(bgColor)
    }
    val opacityPct = config.keyOpacityPercent.coerceIn(20, 100)
    val fillAlpha = (opacityPct * 255 / 100).coerceIn(50, 255)
    val strokeAlpha = (((opacityPct + 12).coerceAtMost(100)) * 255 / 100).coerceIn(70, 255)
    keyPaint.alpha = fillAlpha
    fnPaint.alpha = fillAlpha
    accentEnterPaint.alpha = fillAlpha
    strokePaint.alpha = strokeAlpha

    val now = SystemClock.uptimeMillis()
    var needsNext = false
    val cr = dp(7f)

    for (row in currentRows()) {
      for (key in row) {
        val isActive = key == activeKey
        val fill = when {
          isActive -> activePaint
          key.type == QKeyType.ENTER -> accentEnterPaint
          key.type == QKeyType.SHIFT && (shiftOnce || capsLock) -> activePaint
          key.type != QKeyType.CHAR && key.type != QKeyType.SPACE -> fnPaint
          else -> keyPaint
        }

        var scale = 1f
        if (config.enableAnimations && isActive) {
          val t = ((now - activePressStartMs) / 70f).coerceIn(0f, 1f)
          scale = 1f - 0.07f * t
          if (t < 1f) needsNext = true
        }

        canvas.save()
        if (scale != 1f) {
          canvas.scale(scale, scale, key.rect.centerX(), key.rect.centerY())
        }
        canvas.drawRoundRect(key.rect, cr, cr, fill)
        canvas.drawRoundRect(key.rect, cr, cr, strokePaint)

        val isOnAccent = isActive || key.type == QKeyType.ENTER || (key.type == QKeyType.SHIFT && (shiftOnce || capsLock))
        if (key.type == QKeyType.TO_ARC12) {
          globeIconPaint.color = if (isOnAccent) palette.textOnAccent else palette.textSecondary
          val cx = key.rect.centerX()
          val cy = key.rect.centerY()
          val r = dp(9f)
          canvas.drawCircle(cx, cy, r, globeIconPaint)
          canvas.drawLine(cx - r, cy, cx + r, cy, globeIconPaint)
          globeOval.set(cx - r * 0.48f, cy - r, cx + r * 0.48f, cy + r)
          canvas.drawOval(globeOval, globeIconPaint)
        } else {
          val lbl = displayLabel(key)
          val tp = if (lbl.length >= 2) fnTextPaint else textPaint
          tp.color = when {
            isOnAccent -> palette.textOnAccent
            key.type != QKeyType.CHAR && key.type != QKeyType.SPACE -> palette.textSecondary
            else -> palette.textPrimary
          }
          val yOff = -(tp.descent() + tp.ascent()) * 0.5f
          canvas.drawText(lbl, key.rect.centerX(), key.rect.centerY() + yOff, tp)
        }
        canvas.restore()
      }
    }

    if (needsNext) postInvalidateOnAnimation()
  }

  private fun findKeyAt(x: Float, y: Float): QKey? {
    for (row in currentRows()) {
      for (key in row) {
        if (key.rect.contains(x, y)) return key
      }
    }
    return null
  }

  private fun soundTypeFor(type: QKeyType): KeyboardFeedbackHelper.KeySoundType = when (type) {
    QKeyType.SPACE -> KeyboardFeedbackHelper.KeySoundType.SPACE
    QKeyType.BACKSPACE -> KeyboardFeedbackHelper.KeySoundType.DELETE
    QKeyType.ENTER -> KeyboardFeedbackHelper.KeySoundType.RETURN
    else -> KeyboardFeedbackHelper.KeySoundType.STANDARD
  }

  override fun onTouchEvent(event: MotionEvent): Boolean {
    when (event.actionMasked) {
      MotionEvent.ACTION_DOWN -> {
        val key = findKeyAt(event.x, event.y) ?: return false
        activeKey = key
        activePressStartMs = SystemClock.uptimeMillis()
        touchDownX = event.x
        touchDownY = event.y
        isSpaceCursorDragging = false
        spaceLastStepX = event.x
        isBackspaceSwiping = false
        backspaceSwipeSteps = 0
        backspaceDidRepeat = false

        KeyboardFeedbackHelper.playKeyPress(this, config, soundTypeFor(key.type))

        if (key.type == QKeyType.CHAR) {
          previewListener?.onShowSinglePreview(displayLabel(key), key.rect.centerX(), key.rect.centerY())
        } else if (key.type == QKeyType.BACKSPACE) {
          if (config.enableSwipeDelete) {
            repeatHandler.removeCallbacks(backspaceRepeat)
            repeatHandler.postDelayed(backspaceRepeat, 320L)
          } else {
            listener?.onBackspace()
            repeatHandler.removeCallbacks(backspaceRepeat)
            repeatHandler.postDelayed(backspaceRepeat, 350L)
          }
        }
        invalidate()
        return true
      }

      MotionEvent.ACTION_MOVE -> {
        val key = activeKey ?: return false
        val mx = event.x
        val my = event.y
        when (key.type) {
          QKeyType.SPACE -> {
            if (config.enableSpaceCursorMove) {
              val dx = mx - touchDownX
              val dy = my - touchDownY
              if (!isSpaceCursorDragging && kotlin.math.abs(dx) >= dp(14f) && kotlin.math.abs(dx) >= kotlin.math.abs(dy) * 0.8f) {
                isSpaceCursorDragging = true
                spaceLastStepX = mx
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
          QKeyType.BACKSPACE -> {
            if (config.enableSwipeDelete && !backspaceDidRepeat) {
              val leftPull = touchDownX - mx
              if (!isBackspaceSwiping && leftPull >= dp(20f)) {
                repeatHandler.removeCallbacks(backspaceRepeat)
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
        val key = activeKey
        val wasSpaceDragging = isSpaceCursorDragging
        val wasBsSwiping = isBackspaceSwiping
        val bsSteps = backspaceSwipeSteps
        val bsRepeated = backspaceDidRepeat
        clearTouch()
        if (key != null) {
          when (key.type) {
            QKeyType.CHAR -> {
              listener?.onCommitText(displayLabel(key))
              if (shiftOnce && !capsLock) {
                shiftOnce = false
                invalidate()
              }
            }
            QKeyType.SHIFT -> {
              val now = SystemClock.uptimeMillis()
              if (now - lastShiftTapMs < 320L) {
                capsLock = !capsLock
                shiftOnce = false
              } else if (capsLock) {
                capsLock = false
                shiftOnce = false
              } else {
                shiftOnce = !shiftOnce
              }
              lastShiftTapMs = now
              invalidate()
            }
            QKeyType.BACKSPACE -> {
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
            QKeyType.SPACE -> {
              if (!wasSpaceDragging) {
                listener?.onSpace()
              }
            }
            QKeyType.ENTER -> listener?.onEnter()
            QKeyType.TO_SYM1 -> {
              currentPage = QPage.SYM1
              layoutKeys()
              invalidate()
            }
            QKeyType.TO_SYM2 -> {
              currentPage = QPage.SYM2
              layoutKeys()
              invalidate()
            }
            QKeyType.TO_ALPHA -> {
              currentPage = QPage.ALPHA
              layoutKeys()
              invalidate()
            }
            QKeyType.TO_ARC12 -> listener?.onSwitchToArc12()
          }
        }
        return true
      }

      MotionEvent.ACTION_CANCEL -> {
        val wasBsSwiping = isBackspaceSwiping
        clearTouch()
        if (wasBsSwiping) {
          listener?.onSwipeDeleteCancel()
        }
        return true
      }
    }
    return super.onTouchEvent(event)
  }

  private fun clearTouch() {
    repeatHandler.removeCallbacks(backspaceRepeat)
    activeKey = null
    isSpaceCursorDragging = false
    isBackspaceSwiping = false
    backspaceSwipeSteps = 0
    backspaceDidRepeat = false
    previewListener?.onHidePreview()
    invalidate()
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    repeatHandler.removeCallbacks(backspaceRepeat)
  }
}
