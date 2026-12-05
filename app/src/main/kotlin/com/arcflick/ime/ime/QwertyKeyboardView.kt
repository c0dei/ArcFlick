package com.arcflick.ime.ime

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.arcflick.ime.model.ArcConfig
import com.arcflick.ime.model.KeyboardFontResolver
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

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
    var cx: Float = 0f,
    var cy: Float = 0f,
    var keyW: Float = 0f,
    var keyH: Float = 0f,
    var rotationDeg: Float = 0f,
    var flatX0: Float = 0f,
    var flatX1: Float = 0f,
    var rowMidY: Float = 0f,
    var curveMapper: CurveMapper? = null,
    var useCurvedPath: Boolean = false,
    val curvedPath: Path = Path(),
  )

  private data class SplitRow(
    val left: List<QKey>,
    val right: List<QKey>,
    val rightInnerInsetFrac: Float = 0f,
  )

  /**
   * 端（u = ±1）で傾き 0（垂直に画面端へ密着）し、中央（u = 0）へ滑らかに沈み込むコサイン曲線マッパー。
   * - 全幅: u ∈ [-1, +1]
   * - 分割左半分: u ∈ [-1, 0]
   * - 分割右半分: u ∈ [0, +1]
   */
  private class CurveMapper(
    val xMin: Float,
    val xMax: Float,
    val uStart: Float,
    val uEnd: Float,
    val sag: Float,
  ) {
    private val spanX = (xMax - xMin).coerceAtLeast(1f)
    private val duDx = (uEnd - uStart) / spanX

    fun curveY(x: Float): Float {
      if (sag <= 0.01f) return 0f
      val t = ((x - xMin) / spanX).coerceIn(0f, 1f)
      val u = uStart + t * (uEnd - uStart)
      return sag * 0.5f * (1f + cos(PI * u).toFloat())
    }

    fun slope(x: Float): Float {
      if (sag <= 0.01f) return 0f
      val t = ((x - xMin) / spanX).coerceIn(0f, 1f)
      val u = uStart + t * (uEnd - uStart)
      return -(sag * 0.5f * PI.toFloat() * duDx) * sin(PI * u).toFloat()
    }

    fun mapX(x: Float, yOff: Float): Float {
      val sl = slope(x)
      if (sl == 0f) return x
      val invLen = 1f / sqrt(1f + sl * sl)
      return x - yOff * sl * invLen
    }

    fun mapY(x: Float, rowMidY: Float, yOff: Float): Float {
      val by = rowMidY + curveY(x)
      val sl = slope(x)
      if (sl == 0f) return by + yOff
      val invLen = 1f / sqrt(1f + sl * sl)
      return by + yOff * invLen
    }
  }

  private data class LayoutMetrics(
    val isSplit: Boolean,
    val isCurved: Boolean,
    val rowH: Float,
    val gap: Float,
    val rowPitch: Float,
    val sag: Float,
    val splitGapW: Float,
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

  private fun splitBottomRow(leftLabel: String, leftType: QKeyType): SplitRow = SplitRow(
    left = listOf(
      QKey(leftLabel, leftType, weight = 1.3f),
      QKey("🌐", QKeyType.TO_ARC12, weight = 1.1f),
      QKey(",", weight = 0.9f),
      QKey("Space", QKeyType.SPACE, weight = 2.2f),
    ),
    right = listOf(
      QKey("Space", QKeyType.SPACE, weight = 2.2f),
      QKey(".", weight = 0.9f),
      QKey("改行", QKeyType.ENTER, weight = 1.9f),
    ),
  )

  private val splitAlphaRows: List<SplitRow> = listOf(
    SplitRow(
      left = listOf("1", "2", "3", "4", "5").map { QKey(it) },
      right = listOf("6", "7", "8", "9", "0").map { QKey(it) },
    ),
    SplitRow(
      left = listOf("q", "w", "e", "r", "t").map { QKey(it) },
      right = listOf("y", "u", "i", "o", "p").map { QKey(it) },
    ),
    SplitRow(
      left = listOf("a", "s", "d", "f", "g").map { QKey(it) },
      right = listOf("h", "j", "k", "l").map { QKey(it) },
      rightInnerInsetFrac = 0.14f,
    ),
    SplitRow(
      left = listOf(
        QKey("⇧", QKeyType.SHIFT, weight = 1.35f),
        QKey("z"), QKey("x"), QKey("c"), QKey("v"),
      ),
      right = listOf(
        QKey("b"), QKey("n"), QKey("m"),
        QKey("⌫", QKeyType.BACKSPACE, weight = 1.45f),
      ),
    ),
    splitBottomRow("!#1", QKeyType.TO_SYM1),
  )

  private val splitSym1Rows: List<SplitRow> = listOf(
    SplitRow(
      left = listOf("1", "2", "3", "4", "5").map { QKey(it) },
      right = listOf("6", "7", "8", "9", "0").map { QKey(it) },
    ),
    SplitRow(
      left = listOf("+", "×", "÷", "=", "/").map { QKey(it) },
      right = listOf("_", "<", ">", "[", "]").map { QKey(it) },
    ),
    SplitRow(
      left = listOf("!", "@", "#", "$", "%").map { QKey(it) },
      right = listOf("^", "&", "*", "(", ")").map { QKey(it) },
    ),
    SplitRow(
      left = listOf(
        QKey("1/2", QKeyType.TO_SYM2, weight = 1.35f),
        QKey("-"), QKey("'"), QKey("\""), QKey(":"),
      ),
      right = listOf(
        QKey(";"), QKey(","), QKey("?"),
        QKey("⌫", QKeyType.BACKSPACE, weight = 1.45f),
      ),
    ),
    splitBottomRow("ABC", QKeyType.TO_ALPHA),
  )

  private val splitSym2Rows: List<SplitRow> = listOf(
    SplitRow(
      left = listOf("1", "2", "3", "4", "5").map { QKey(it) },
      right = listOf("6", "7", "8", "9", "0").map { QKey(it) },
    ),
    SplitRow(
      left = listOf("`", "~", "\\", "|", "{").map { QKey(it) },
      right = listOf("}", "€", "£", "¥", "₩").map { QKey(it) },
    ),
    SplitRow(
      left = listOf("°", "•", "○", "●", "□").map { QKey(it) },
      right = listOf("■", "♠", "♡", "◇", "♣").map { QKey(it) },
    ),
    SplitRow(
      left = listOf(
        QKey("2/2", QKeyType.TO_SYM1, weight = 1.35f),
        QKey("☆"), QKey("▪"), QKey("¤"), QKey("《"),
      ),
      right = listOf(
        QKey("》"), QKey("¡"), QKey("¿"),
        QKey("⌫", QKeyType.BACKSPACE, weight = 1.45f),
      ),
    ),
    splitBottomRow("ABC", QKeyType.TO_ALPHA),
  )

  private var laidOutKeys: List<QKey> = emptyList()

  private fun isLandscapeNow(): Boolean =
    resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

  private fun isSplitMode(): Boolean =
    config.qwertyLandscapeSplit && isLandscapeNow()

  private fun currentRows(): List<List<QKey>> = when (currentPage) {
    QPage.ALPHA -> alphaRows
    QPage.SYM1 -> sym1Rows
    QPage.SYM2 -> sym2Rows
  }

  private fun currentSplitRows(): List<SplitRow> = when (currentPage) {
    QPage.ALPHA -> splitAlphaRows
    QPage.SYM1 -> splitSym1Rows
    QPage.SYM2 -> splitSym2Rows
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
  private val drawRect = RectF()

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

  private fun applyTypography() {
    val scale = config.fontScalePercent.coerceIn(70, 140) / 100f
    val orientScale = if (isLandscapeNow()) 0.88f else 1f
    val tf = KeyboardFontResolver.resolve(context, config.fontFamily)
    textPaint.textSize = dp(18.5f) * scale * orientScale
    textPaint.typeface = tf
    fnTextPaint.textSize = dp(13.5f) * scale * orientScale
    fnTextPaint.typeface = tf
  }

  fun updateConfig(newConfig: ArcConfig) {
    config = newConfig
    applyTypography()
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

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    clearTouch()
    applyTypography()
    requestLayout()
    layoutKeys()
    invalidate()
  }

  private fun computeLayoutMetrics(availWidthPx: Float): LayoutMetrics {
    val landscape = isLandscapeNow()
    val split = isSplitMode()
    val rowH = if (landscape) {
      dp((config.keyHeightDp * 0.64f).coerceIn(30f, 40f))
    } else {
      dp((config.keyHeightDp * 0.84f).coerceIn(40f, 52f))
    }
    val gap = if (landscape) dp(4f) else dp(5f)
    val hPad = dp(4f)
    val innerW = (availWidthPx - hPad * 2f).coerceAtLeast(dp(200f))
    val splitGapW = if (split) {
      val pct = config.qwertySplitGapPercent.coerceIn(10, 36) / 100f
      (innerW * pct).coerceAtLeast(dp(40f))
    } else {
      0f
    }

    val curveDeg = config.qwertyCurveDeg.coerceIn(0f, 24f)
    if (curveDeg <= 0.5f || availWidthPx <= 0f) {
      return LayoutMetrics(
        isSplit = split,
        isCurved = false,
        rowH = rowH,
        gap = gap,
        rowPitch = rowH + gap,
        sag = 0f,
        splitGapW = splitGapW,
      )
    }

    val tanMax = tan(Math.toRadians(curveDeg.toDouble())).toFloat()
    val halfW = if (split) ((innerW - splitGapW) * 0.5f).coerceAtLeast(dp(100f)) else innerW
    // コサイン曲線の最大傾き（変曲点 u = ±0.5）が curveDeg になる sag を算出
    val effectiveSpan = if (split) halfW * 1.45f else innerW
    val maxSag = if (landscape) rowH * 0.78f else rowH * 1.15f
    val sag = ((effectiveSpan / PI.toFloat()) * tanMax).coerceIn(0f, maxSag)
    val actualMaxSlope = if (split) {
      sag * 0.5f * PI.toFloat() / halfW
    } else {
      sag * PI.toFloat() / innerW
    }
    val cosMaxTilt = 1f / sqrt(1f + actualMaxSlope * actualMaxSlope)
    val rowPitch = max(rowH + gap, (rowH + gap * 0.75f) / cosMaxTilt)
    return LayoutMetrics(
      isSplit = split,
      isCurved = true,
      rowH = rowH,
      gap = gap,
      rowPitch = rowPitch,
      sag = sag,
      splitGapW = splitGapW,
    )
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val w = MeasureSpec.getSize(widthMeasureSpec)
    val effectiveW = if (w > 0) w.toFloat() else resources.displayMetrics.widthPixels.toFloat()
    val m = computeLayoutMetrics(effectiveW)
    val topPad = dp(8f)
    val bottomPad = dp(config.bottomMarginDp) + navBarBottomInsetPx
    val totalH = if (m.isCurved) {
      (topPad + m.sag + 4 * m.rowPitch + m.rowH + bottomPad).toInt()
    } else {
      (topPad + 5 * m.rowH + 4 * m.gap + bottomPad).toInt()
    }
    setMeasuredDimension(w, totalH)
  }

  override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)
    layoutKeys()
  }

  private fun buildCurvedKeyPath(
    outPath: Path,
    mapper: CurveMapper,
    x0: Float,
    x1: Float,
    rowMidY: Float,
    rowH: Float,
    cornerRadius: Float,
  ) {
    outPath.reset()
    val kw = (x1 - x0).coerceAtLeast(2f)
    val halfH = rowH * 0.5f
    val cr = cornerRadius.coerceAtMost(min(kw, rowH) * 0.42f)
    val steps = (kw / dp(14f)).toInt().coerceIn(3, 14)

    val topStartX = x0 + cr
    val topEndX = x1 - cr
    outPath.moveTo(mapper.mapX(topStartX, -halfH), mapper.mapY(topStartX, rowMidY, -halfH))
    for (i in 1..steps) {
      val x = topStartX + (topEndX - topStartX) * (i.toFloat() / steps)
      outPath.lineTo(mapper.mapX(x, -halfH), mapper.mapY(x, rowMidY, -halfH))
    }

    // 右上角丸
    outPath.quadTo(
      mapper.mapX(x1, -halfH), mapper.mapY(x1, rowMidY, -halfH),
      mapper.mapX(x1, -halfH + cr), mapper.mapY(x1, rowMidY, -halfH + cr),
    )
    // 右辺
    outPath.lineTo(mapper.mapX(x1, halfH - cr), mapper.mapY(x1, rowMidY, halfH - cr))
    // 右下角丸
    outPath.quadTo(
      mapper.mapX(x1, halfH), mapper.mapY(x1, rowMidY, halfH),
      mapper.mapX(topEndX, halfH), mapper.mapY(topEndX, rowMidY, halfH),
    )

    // 下辺（右→左）
    for (i in 1..steps) {
      val x = topEndX - (topEndX - topStartX) * (i.toFloat() / steps)
      outPath.lineTo(mapper.mapX(x, halfH), mapper.mapY(x, rowMidY, halfH))
    }

    // 左下角丸
    outPath.quadTo(
      mapper.mapX(x0, halfH), mapper.mapY(x0, rowMidY, halfH),
      mapper.mapX(x0, halfH - cr), mapper.mapY(x0, rowMidY, halfH - cr),
    )
    // 左辺
    outPath.lineTo(mapper.mapX(x0, -halfH + cr), mapper.mapY(x0, rowMidY, -halfH + cr))
    // 左上角丸
    outPath.quadTo(
      mapper.mapX(x0, -halfH), mapper.mapY(x0, rowMidY, -halfH),
      mapper.mapX(topStartX, -halfH), mapper.mapY(topStartX, rowMidY, -halfH),
    )
    outPath.close()
  }

  private fun layoutSegment(
    keys: List<QKey>,
    segStartX: Float,
    segEndX: Float,
    rowMidY: Float,
    rowH: Float,
    gap: Float,
    mapper: CurveMapper?,
    cornerRadius: Float,
    outList: MutableList<QKey>,
  ) {
    if (keys.isEmpty()) return
    val totalWeight = keys.sumOf { it.weight.toDouble() }.toFloat()
    val usableW = (segEndX - segStartX - (keys.size - 1) * gap).coerceAtLeast(dp(40f))
    var x = segStartX
    for (key in keys) {
      val kw = usableW * (key.weight / totalWeight)
      val x0 = x
      val x1 = x + kw
      val midX = (x0 + x1) * 0.5f

      key.flatX0 = x0
      key.flatX1 = x1
      key.rowMidY = rowMidY
      key.keyW = kw
      key.keyH = rowH
      key.curveMapper = mapper

      if (mapper != null) {
        key.cx = mapper.mapX(midX, 0f)
        key.cy = mapper.mapY(midX, rowMidY, 0f)
        key.rotationDeg = Math.toDegrees(atan(mapper.slope(midX).toDouble())).toFloat()
        key.useCurvedPath = true
        buildCurvedKeyPath(key.curvedPath, mapper, x0, x1, rowMidY, rowH, cornerRadius)
      } else {
        key.cx = midX
        key.cy = rowMidY
        key.rotationDeg = 0f
        key.useCurvedPath = false
      }
      outList.add(key)
      x += kw + gap
    }
  }

  private fun layoutKeys() {
    val w = width.toFloat()
    val h = height.toFloat()
    if (w <= 0f || h <= 0f) return

    val hPad = dp(4f)
    val topPad = dp(8f)
    val cr = dp(7f)
    val m = computeLayoutMetrics(w)
    val rowH = m.rowH
    val gap = m.gap
    val row0MidY = topPad + rowH * 0.5f
    val all = ArrayList<QKey>(56)

    if (m.isSplit) {
      val innerW = (w - hPad * 2f).coerceAtLeast(dp(200f))
      val halfW = ((innerW - m.splitGapW) * 0.5f).coerceAtLeast(dp(100f))
      val leftX0 = hPad
      val leftX1 = hPad + halfW
      val rightX0 = w - hPad - halfW
      val rightX1 = w - hPad

      val leftMapper = if (m.isCurved) CurveMapper(leftX0, leftX1, -1f, 0f, m.sag) else null
      val rightMapper = if (m.isCurved) CurveMapper(rightX0, rightX1, 0f, 1f, m.sag) else null

      currentSplitRows().forEachIndexed { rIdx, splitRow ->
        val rowMidY = row0MidY + rIdx * m.rowPitch
        layoutSegment(
          keys = splitRow.left,
          segStartX = leftX0,
          segEndX = leftX1,
          rowMidY = rowMidY,
          rowH = rowH,
          gap = gap,
          mapper = leftMapper,
          cornerRadius = cr,
          outList = all,
        )
        val rightInset = halfW * splitRow.rightInnerInsetFrac
        layoutSegment(
          keys = splitRow.right,
          segStartX = rightX0 + rightInset,
          segEndX = rightX1,
          rowMidY = rowMidY,
          rowH = rowH,
          gap = gap,
          mapper = rightMapper,
          cornerRadius = cr,
          outList = all,
        )
      }
    } else {
      val fullX0 = hPad
      val fullX1 = w - hPad
      val fullMapper = if (m.isCurved) CurveMapper(fullX0, fullX1, -1f, 1f, m.sag) else null

      currentRows().forEachIndexed { rIdx, row ->
        val rowMidY = row0MidY + rIdx * m.rowPitch
        val sideInset = if (currentPage == QPage.ALPHA && rIdx == 2) (fullX1 - fullX0) * 0.05f else 0f
        layoutSegment(
          keys = row,
          segStartX = fullX0 + sideInset,
          segEndX = fullX1 - sideInset,
          rowMidY = rowMidY,
          rowH = rowH,
          gap = gap,
          mapper = fullMapper,
          cornerRadius = cr,
          outList = all,
        )
      }
    }

    laidOutKeys = all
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

    for (key in laidOutKeys) {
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

      if (key.useCurvedPath) {
        canvas.save()
        if (scale != 1f) {
          canvas.scale(scale, scale, key.cx, key.cy)
        }
        canvas.drawPath(key.curvedPath, fill)
        canvas.drawPath(key.curvedPath, strokePaint)
        canvas.restore()

        canvas.save()
        canvas.translate(key.cx, key.cy)
        if (key.rotationDeg != 0f) {
          canvas.rotate(key.rotationDeg)
        }
        if (scale != 1f) {
          canvas.scale(scale, scale)
        }
      } else {
        canvas.save()
        canvas.translate(key.cx, key.cy)
        if (scale != 1f) {
          canvas.scale(scale, scale)
        }
        drawRect.set(-key.keyW * 0.5f, -key.keyH * 0.5f, key.keyW * 0.5f, key.keyH * 0.5f)
        canvas.drawRoundRect(drawRect, cr, cr, fill)
        canvas.drawRoundRect(drawRect, cr, cr, strokePaint)
      }

      val isOnAccent = isActive || key.type == QKeyType.ENTER || (key.type == QKeyType.SHIFT && (shiftOnce || capsLock))
      if (key.type == QKeyType.TO_ARC12) {
        globeIconPaint.color = if (isOnAccent) palette.textOnAccent else palette.textSecondary
        val r = dp(9f)
        canvas.drawCircle(0f, 0f, r, globeIconPaint)
        canvas.drawLine(-r, 0f, r, 0f, globeIconPaint)
        globeOval.set(-r * 0.48f, -r, r * 0.48f, r)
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
        canvas.drawText(lbl, 0f, yOff, tp)
      }
      canvas.restore()
    }

    if (needsNext) postInvalidateOnAnimation()
  }

  private fun hitTestKey(key: QKey, tx: Float, ty: Float, slop: Float): Float {
    val mapper = key.curveMapper
    val flatX: Float
    val yOff: Float
    if (mapper != null) {
      var x = tx.coerceIn(mapper.xMin - slop, mapper.xMax + slop)
      repeat(2) {
        val by = key.rowMidY + mapper.curveY(x)
        val sl = mapper.slope(x)
        x = (tx + (ty - by) * sl).coerceIn(mapper.xMin - slop, mapper.xMax + slop)
      }
      val by = key.rowMidY + mapper.curveY(x)
      val sl = mapper.slope(x)
      flatX = x
      yOff = (ty - by) * sqrt(1f + sl * sl)
    } else {
      flatX = tx
      yOff = ty - key.rowMidY
    }

    val hh = key.keyH * 0.5f
    if (flatX in (key.flatX0 - slop)..(key.flatX1 + slop) && abs(yOff) <= hh + slop) {
      val ex = when {
        flatX < key.flatX0 -> key.flatX0 - flatX
        flatX > key.flatX1 -> flatX - key.flatX1
        else -> 0f
      }
      val ey = (abs(yOff) - hh).coerceAtLeast(0f)
      return hypot(ex, ey)
    }
    return -1f
  }

  private fun findKeyAt(x: Float, y: Float): QKey? {
    val slop = dp(2.5f)
    var bestKey: QKey? = null
    var bestOutDist = Float.MAX_VALUE
    var bestCenterDist = Float.MAX_VALUE

    for (key in laidOutKeys) {
      val outDist = hitTestKey(key, x, y, slop)
      if (outDist >= 0f) {
        val centerDist = hypot(x - key.cx, y - key.cy)
        if (outDist < bestOutDist - 0.01f ||
          (abs(outDist - bestOutDist) <= 0.01f && centerDist < bestCenterDist)
        ) {
          bestOutDist = outDist
          bestCenterDist = centerDist
          bestKey = key
        }
      }
    }
    return bestKey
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
          previewListener?.onShowSinglePreview(displayLabel(key), key.cx, key.cy)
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
