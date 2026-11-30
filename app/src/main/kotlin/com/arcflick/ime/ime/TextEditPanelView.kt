package com.arcflick.ime.ime

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.arcflick.ime.model.ArcConfig
import com.arcflick.ime.model.KeyboardFontResolver
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes

/**
 * Samsung Keyboard / Gboard 風のテキスト編集パネル。
 * - 十字カーソルキー（長押し連続移動対応）＋ 範囲選択トグル
 * - 行頭 / 行末 / 元に戻す / やり直す / 全選択 / コピー / 切り取り / 貼り付け / 選択解除 / ⌫
 */
class TextEditPanelView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

  enum class Direction {
    UP,
    DOWN,
    LEFT,
    RIGHT,
    HOME,
    END,
  }

  var onMoveCursor: ((direction: Direction, selecting: Boolean) -> Unit)? = null
  var onSelectAll: (() -> Unit)? = null
  var onCopy: (() -> Unit)? = null
  var onCut: (() -> Unit)? = null
  var onPaste: (() -> Unit)? = null
  var onUndo: (() -> Unit)? = null
  var onRedo: (() -> Unit)? = null
  var onClearSelection: (() -> Unit)? = null
  var onBackspace: (() -> Unit)? = null
  var onClose: (() -> Unit)? = null

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()

  private var config: ArcConfig = ArcConfig.load(context)
  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var navBarBottomInsetPx = 0
  private var isSelecting = false

  private val repeatHandler = Handler(Looper.getMainLooper())
  private var activeRepeatAction: (() -> Unit)? = null
  private val repeatRunnable = object : Runnable {
    override fun run() {
      val action = activeRepeatAction ?: return
      action.invoke()
      KeyboardFeedbackHelper.playStepTick(this@TextEditPanelView, config)
      repeatHandler.postDelayed(this, 65L)
    }
  }

  private val normalButtons = mutableListOf<TextView>()
  private val fnButtons = mutableListOf<TextView>()
  private val selectToggleButton: TextView
  private val backButton: TextView
  private val clearSelButton: TextView
  private val backspaceButton: TextView

  init {
    orientation = VERTICAL
    setBackgroundColor(palette.background)
    setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
    isClickable = true
    isFocusable = true

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      if (bottom != navBarBottomInsetPx) {
        navBarBottomInsetPx = bottom
        setPadding(dp(8f), dp(8f), dp(8f), dp(8f) + navBarBottomInsetPx)
      }
      insets
    }

    val bodyRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
        bottomMargin = dp(6f)
      }
    }

    // 左側：3×3 カーソル＆選択＆Undo/Redo パッド
    val leftPad = LinearLayout(context).apply {
      orientation = VERTICAL
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.35f).apply {
        marginEnd = dp(6f)
      }
    }

    val row1 = createGridRow(bottomGap = true)
    row1.addView(createActionBtn("|◀", isFn = true) { onMoveCursor?.invoke(Direction.HOME, isSelecting) })
    row1.addView(createRepeatableBtn("▲") { onMoveCursor?.invoke(Direction.UP, isSelecting) })
    row1.addView(createActionBtn("▶|", isFn = true, last = true) { onMoveCursor?.invoke(Direction.END, isSelecting) })
    leftPad.addView(row1)

    val row2 = createGridRow(bottomGap = true)
    row2.addView(createRepeatableBtn("◀") { onMoveCursor?.invoke(Direction.LEFT, isSelecting) })
    selectToggleButton = createActionBtn("選択", isFn = true) {
      isSelecting = !isSelecting
      updateSelectButtonStyle()
    }
    row2.addView(selectToggleButton)
    row2.addView(createRepeatableBtn("▶", last = true) { onMoveCursor?.invoke(Direction.RIGHT, isSelecting) })
    leftPad.addView(row2)

    val row3 = createGridRow(bottomGap = false)
    row3.addView(createActionBtn("↶ 戻す", isFn = true, textSp = 12.5f) { onUndo?.invoke() })
    row3.addView(createRepeatableBtn("▼") { onMoveCursor?.invoke(Direction.DOWN, isSelecting) })
    row3.addView(createActionBtn("やり直し ↷", isFn = true, textSp = 11.5f, last = true) { onRedo?.invoke() })
    leftPad.addView(row3)

    bodyRow.addView(leftPad)

    // 右側：4段 クリップボード・選択アクション
    val rightCol = LinearLayout(context).apply {
      orientation = VERTICAL
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 0.85f)
    }

    rightCol.addView(createSideActionBtn("全選択") { onSelectAll?.invoke() })
    rightCol.addView(createSideActionBtn("コピー") {
      onCopy?.invoke()
      resetSelectionToggle()
    })
    rightCol.addView(createSideActionBtn("切り取り") {
      onCut?.invoke()
      resetSelectionToggle()
    })
    rightCol.addView(createSideActionBtn("貼り付け", last = true) {
      onPaste?.invoke()
      resetSelectionToggle()
    })

    bodyRow.addView(rightCol)
    addView(bodyRow)

    // 下部フッター: あいう | 選択解除 | ⌫
    val footerRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38f))
    }

    backButton = createFooterBtn("あいう", weight = 1f) {
      resetSelectionToggle()
      onClose?.invoke()
    }
    clearSelButton = createFooterBtn("選択解除", weight = 1f) {
      resetSelectionToggle()
      onClearSelection?.invoke()
    }
    backspaceButton = createRepeatableFooterBtn("⌫", weight = 0.85f, last = true) {
      onBackspace?.invoke()
    }

    footerRow.addView(backButton)
    footerRow.addView(clearSelButton)
    footerRow.addView(backspaceButton)
    addView(footerRow)

    applyTheme(palette)
  }

  private fun createGridRow(bottomGap: Boolean): LinearLayout = LinearLayout(context).apply {
    orientation = HORIZONTAL
    layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
      if (bottomGap) bottomMargin = dp(5f)
    }
  }

  private fun createActionBtn(
    label: String,
    isFn: Boolean = false,
    textSp: Float = 15f,
    last: Boolean = false,
    onClick: () -> Unit,
  ): TextView {
    return TextView(context).apply {
      text = label
      textSize = textSp
      gravity = Gravity.CENTER
      paint.isFakeBoldText = true
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
        if (!last) marginEnd = dp(5f)
      }
      background = GradientDrawable().apply {
        cornerRadius = dp(10f).toFloat()
      }
      setOnClickListener {
        KeyboardFeedbackHelper.playKeyPress(this@TextEditPanelView, config)
        onClick()
      }
      if (isFn) fnButtons.add(this) else normalButtons.add(this)
    }
  }

  private fun createRepeatableBtn(
    label: String,
    last: Boolean = false,
    action: () -> Unit,
  ): TextView {
    return TextView(context).apply {
      text = label
      textSize = 18f
      gravity = Gravity.CENTER
      paint.isFakeBoldText = true
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
        if (!last) marginEnd = dp(5f)
      }
      background = GradientDrawable().apply {
        cornerRadius = dp(10f).toFloat()
      }
      setOnTouchListener { v, event ->
        when (event.actionMasked) {
          MotionEvent.ACTION_DOWN -> {
            v.isPressed = true
            (v.background as? GradientDrawable)?.setColor(palette.accent)
            (v as TextView).setTextColor(palette.textOnAccent)
            KeyboardFeedbackHelper.playKeyPress(this@TextEditPanelView, config)
            action()
            activeRepeatAction = action
            repeatHandler.removeCallbacks(repeatRunnable)
            repeatHandler.postDelayed(repeatRunnable, 320L)
            true
          }
          MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            v.isPressed = false
            stopRepeat()
            (v.background as? GradientDrawable)?.setColor(palette.keyFill)
            (v as TextView).setTextColor(palette.textPrimary)
            true
          }
          else -> false
        }
      }
      normalButtons.add(this)
    }
  }

  private fun createSideActionBtn(
    label: String,
    last: Boolean = false,
    onClick: () -> Unit,
  ): TextView {
    return TextView(context).apply {
      text = label
      textSize = 13.5f
      gravity = Gravity.CENTER
      paint.isFakeBoldText = true
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
        if (!last) bottomMargin = dp(5f)
      }
      background = GradientDrawable().apply {
        cornerRadius = dp(10f).toFloat()
      }
      setOnClickListener {
        KeyboardFeedbackHelper.playKeyPress(this@TextEditPanelView, config)
        onClick()
      }
      fnButtons.add(this)
    }
  }

  private fun createFooterBtn(
    label: String,
    weight: Float,
    last: Boolean = false,
    onClick: () -> Unit,
  ): TextView {
    return TextView(context).apply {
      text = label
      textSize = 13.5f
      gravity = Gravity.CENTER
      paint.isFakeBoldText = true
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
        if (!last) marginEnd = dp(5f)
      }
      background = GradientDrawable().apply {
        cornerRadius = dp(10f).toFloat()
      }
      setOnClickListener {
        KeyboardFeedbackHelper.playKeyPress(this@TextEditPanelView, config)
        onClick()
      }
      fnButtons.add(this)
    }
  }

  private fun createRepeatableFooterBtn(
    label: String,
    weight: Float,
    last: Boolean = false,
    action: () -> Unit,
  ): TextView {
    return TextView(context).apply {
      text = label
      textSize = 15.5f
      gravity = Gravity.CENTER
      paint.isFakeBoldText = true
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight).apply {
        if (!last) marginEnd = dp(5f)
      }
      background = GradientDrawable().apply {
        cornerRadius = dp(10f).toFloat()
      }
      setOnTouchListener { v, event ->
        when (event.actionMasked) {
          MotionEvent.ACTION_DOWN -> {
            v.isPressed = true
            (v.background as? GradientDrawable)?.setColor(palette.accent)
            (v as TextView).setTextColor(palette.textOnAccent)
            KeyboardFeedbackHelper.playKeyPress(
              this@TextEditPanelView,
              config,
              KeyboardFeedbackHelper.KeySoundType.DELETE,
            )
            action()
            activeRepeatAction = action
            repeatHandler.removeCallbacks(repeatRunnable)
            repeatHandler.postDelayed(repeatRunnable, 320L)
            true
          }
          MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
            v.isPressed = false
            stopRepeat()
            (v.background as? GradientDrawable)?.setColor(palette.fnKeyFill)
            (v as TextView).setTextColor(palette.textSecondary)
            true
          }
          else -> false
        }
      }
      fnButtons.add(this)
    }
  }

  private fun stopRepeat() {
    repeatHandler.removeCallbacks(repeatRunnable)
    activeRepeatAction = null
  }

  fun resetSelectionToggle() {
    if (isSelecting) {
      isSelecting = false
      updateSelectButtonStyle()
    }
  }

  private fun updateSelectButtonStyle() {
    selectToggleButton.text = if (isSelecting) "選択中" else "選択"
    selectToggleButton.setTextColor(if (isSelecting) palette.textOnAccent else palette.textSecondary)
    (selectToggleButton.background as? GradientDrawable)?.apply {
      setColor(if (isSelecting) palette.accent else palette.fnKeyFill)
      setStroke(dp(1f), if (isSelecting) palette.accentBorder else palette.keyBorder)
    }
  }

  fun updateConfig(newConfig: ArcConfig) {
    config = newConfig
    val tf = KeyboardFontResolver.resolve(context, config.fontFamily)
    for (btn in normalButtons + fnButtons) {
      btn.typeface = tf
    }
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    setBackgroundColor(newPalette.background)
    for (btn in normalButtons) {
      btn.setTextColor(newPalette.textPrimary)
      (btn.background as? GradientDrawable)?.apply {
        setColor(newPalette.keyFill)
        setStroke(dp(1f), newPalette.keyBorder)
      }
    }
    for (btn in fnButtons) {
      btn.setTextColor(newPalette.textSecondary)
      (btn.background as? GradientDrawable)?.apply {
        setColor(newPalette.fnKeyFill)
        setStroke(dp(1f), newPalette.keyBorder)
      }
    }
    updateSelectButtonStyle()
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    stopRepeat()
  }
}
