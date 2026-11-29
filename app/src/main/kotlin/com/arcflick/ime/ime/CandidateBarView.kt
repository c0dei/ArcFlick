package com.arcflick.ime.ime

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.arcflick.ime.engine.ConversionCandidate
import com.arcflick.ime.model.KeyboardFontFamily
import com.arcflick.ime.model.KeyboardFontResolver
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes

/**
 * キーボード上部の変換候補バー。
 * - 候補は画面幅で自動折り返しし、下方向へ縦スクロールで続く（1段表示・2段表示どちらも対応）。
 * - 変換キーで選択中候補が変わった際は、選択中チップの行が見えるよう縦方向に自動スクロールする。
 * - 変換中はツールバーボタンを隠して候補エリアを最大化し、確定後にツールバーを復帰する。
 */
class CandidateBarView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

  var onCandidateSelected: ((Int, ConversionCandidate) -> Unit)? = null
  var onToggleExpand: (() -> Unit)? = null
  var onToggleCalendar: (() -> Unit)? = null
  var onToggleEmoji: (() -> Unit)? = null
  var onToggleSymbols: (() -> Unit)? = null
  var onToggleClipboard: (() -> Unit)? = null
  var onToggleHand: (() -> Unit)? = null
  var onOpenSettings: (() -> Unit)? = null

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()

  private val scrollView: ScrollView
  private val flowContainer: FlowWrapLayout
  private val statusText: TextView
  private val expandButton: TextView
  private val calendarButton: TextView
  private val emojiButton: TextView
  private val symbolButton: TextView
  private val clipboardButton: TextView
  private val handButton: TextView
  private val settingsButton: TextView

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var fontFamily: KeyboardFontFamily = KeyboardFontFamily.SYSTEM
  private var fontScalePercent: Int = 100
  private var customFontSeq: Long = 0L
  private var rowCount: Int = 1
  private var toolbarOnlyMode: Boolean = false
  private var lastCandidates: List<ConversionCandidate> = emptyList()
  private var lastSelectedIndex: Int = 0
  private val chipViews = mutableListOf<TextView>()
  private var isExpanded = false
  private var isCalendarOpen = false
  private var isEmojiOpen = false
  private var isSymbolOpen = false
  private var isClipboardOpen = false

  init {
    orientation = HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    setBackgroundColor(Color.parseColor("#181A1F"))
    layoutParams = LayoutParams(
      ViewGroup.LayoutParams.MATCH_PARENT,
      dp(46f),
    )

    val leftFrame = FrameLayout(context).apply {
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
    }

    scrollView = ScrollView(context).apply {
      isVerticalScrollBarEnabled = false
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )
    }

    flowContainer = FlowWrapLayout(context, hGapPx = dp(6f), vGapPx = dp(5f)).apply {
      setPadding(dp(8f), dp(5f), dp(6f), dp(5f))
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      )
    }
    scrollView.addView(flowContainer)
    leftFrame.addView(scrollView)

    statusText = TextView(context).apply {
      setTextColor(Color.parseColor("#6B7280"))
      textSize = 12f
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(12f), 0, dp(8f), 0)
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )
    }
    leftFrame.addView(statusText)
    addView(leftFrame)

    expandButton = createToolbarButton("⌄").apply {
      visibility = GONE
      setOnClickListener { onToggleExpand?.invoke() }
    }
    addView(expandButton)

    calendarButton = createToolbarButton("📅").apply {
      setOnClickListener { onToggleCalendar?.invoke() }
    }
    addView(calendarButton)

    emojiButton = createToolbarButton("☺").apply {
      setOnClickListener { onToggleEmoji?.invoke() }
    }
    addView(emojiButton)

    symbolButton = createToolbarButton("!?").apply {
      textSize = 13.5f
      setOnClickListener { onToggleSymbols?.invoke() }
    }
    addView(symbolButton)

    clipboardButton = createToolbarButton("📋").apply {
      setOnClickListener { onToggleClipboard?.invoke() }
    }
    addView(clipboardButton)

    handButton = createToolbarButton("⇄").apply {
      setOnClickListener { onToggleHand?.invoke() }
    }
    addView(handButton)

    settingsButton = createToolbarButton("⚙").apply {
      setOnClickListener { onOpenSettings?.invoke() }
    }
    addView(settingsButton)
  }

  private fun createToolbarButton(symbol: String): TextView {
    return TextView(context).apply {
      text = symbol
      textSize = 15f
      setTextColor(Color.parseColor("#D1D5DB"))
      gravity = Gravity.CENTER
      layoutParams = LayoutParams(dp(34f), dp(36f)).apply {
        marginEnd = dp(3f)
      }
      background = GradientDrawable().apply {
        cornerRadius = dp(8f).toFloat()
        setColor(Color.parseColor("#252830"))
      }
    }
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    setBackgroundColor(newPalette.barBackground)
    statusText.setTextColor(newPalette.textMuted)
    for (btn in listOf(expandButton, calendarButton, emojiButton, symbolButton, clipboardButton, handButton, settingsButton)) {
      btn.setTextColor(newPalette.textSecondary)
      (btn.background as? GradientDrawable)?.setColor(newPalette.surfaceElevated)
    }
    setExpandedState(isExpanded)
    setCalendarOpenState(isCalendarOpen)
    setEmojiOpenState(isEmojiOpen)
    setSymbolOpenState(isSymbolOpen)
    setClipboardOpenState(isClipboardOpen)
    updateChipStyles(lastSelectedIndex)
  }

  fun applyTypography(newFontFamily: KeyboardFontFamily, newFontScalePercent: Int, newCustomFontSeq: Long = 0L) {
    val clamped = newFontScalePercent.coerceIn(70, 140)
    if (fontFamily == newFontFamily && fontScalePercent == clamped && customFontSeq == newCustomFontSeq) return
    fontFamily = newFontFamily
    fontScalePercent = clamped
    customFontSeq = newCustomFontSeq
    val tf = KeyboardFontResolver.resolve(context, fontFamily)
    val baseSize = if (rowCount == 2) 15f else 15.5f
    val scaledSize = baseSize * (fontScalePercent / 100f)
    chipViews.forEach { chip ->
      chip.typeface = tf
      chip.textSize = scaledSize
    }
  }

  fun setCalendarOpenState(open: Boolean) {
    isCalendarOpen = open
    calendarButton.setTextColor(if (open) palette.textOnAccent else palette.textSecondary)
    (calendarButton.background as? GradientDrawable)?.setColor(
      if (open) palette.accent else palette.surfaceElevated,
    )
  }

  fun setStatusText(text: String) {
    statusText.text = text
  }

  fun setExpandedState(expanded: Boolean) {
    isExpanded = expanded
    expandButton.text = if (expanded) "⌃" else "⌄"
    expandButton.setTextColor(if (expanded) palette.textOnAccent else palette.textSecondary)
    (expandButton.background as? GradientDrawable)?.setColor(
      if (expanded) palette.accent else palette.surfaceElevated,
    )
  }

  fun setEmojiOpenState(open: Boolean) {
    isEmojiOpen = open
    emojiButton.setTextColor(if (open) palette.textOnAccent else palette.textSecondary)
    (emojiButton.background as? GradientDrawable)?.setColor(
      if (open) palette.accent else palette.surfaceElevated,
    )
  }

  fun setSymbolOpenState(open: Boolean) {
    isSymbolOpen = open
    symbolButton.setTextColor(if (open) palette.textOnAccent else palette.textSecondary)
    (symbolButton.background as? GradientDrawable)?.setColor(
      if (open) palette.accent else palette.surfaceElevated,
    )
  }

  fun setClipboardOpenState(open: Boolean) {
    isClipboardOpen = open
    clipboardButton.setTextColor(if (open) palette.textOnAccent else palette.textSecondary)
    (clipboardButton.background as? GradientDrawable)?.setColor(
      if (open) palette.accent else palette.surfaceElevated,
    )
  }

  fun setRowCount(rows: Int) {
    val clamped = rows.coerceIn(1, 2)
    if (rowCount == clamped) return
    rowCount = clamped
    val existing = lastCandidates
    lastCandidates = emptyList()
    setCandidates(existing, lastSelectedIndex)
  }

  fun setToolbarOnlyMode(toolbarOnly: Boolean) {
    if (toolbarOnlyMode == toolbarOnly) return
    toolbarOnlyMode = toolbarOnly
    val existing = lastCandidates
    lastCandidates = emptyList()
    setCandidates(existing, lastSelectedIndex)
  }

  private fun updateBarHeight(hasCandidates: Boolean) {
    val desiredH = if (!toolbarOnlyMode && hasCandidates && rowCount == 2) dp(84f) else dp(46f)
    val lp = layoutParams
    if (lp != null && lp.height != desiredH) {
      lp.height = desiredH
      layoutParams = lp
    }
  }

  fun setCandidates(candidates: List<ConversionCandidate>, selectedIndex: Int) {
    lastSelectedIndex = selectedIndex
    updateBarHeight(candidates.isNotEmpty())

    if (toolbarOnlyMode) {
      lastCandidates = candidates
      chipViews.clear()
      flowContainer.removeAllViews()
      scrollView.visibility = GONE
      statusText.visibility = VISIBLE
      expandButton.visibility = if (candidates.isNotEmpty()) VISIBLE else GONE
      calendarButton.visibility = VISIBLE
      emojiButton.visibility = VISIBLE
      symbolButton.visibility = VISIBLE
      clipboardButton.visibility = VISIBLE
      handButton.visibility = VISIBLE
      settingsButton.visibility = VISIBLE
      return
    }

    if (candidates.isEmpty()) {
      lastCandidates = emptyList()
      chipViews.clear()
      flowContainer.removeAllViews()
      scrollView.visibility = GONE
      statusText.visibility = VISIBLE
      expandButton.visibility = GONE
      calendarButton.visibility = VISIBLE
      emojiButton.visibility = VISIBLE
      symbolButton.visibility = VISIBLE
      clipboardButton.visibility = VISIBLE
      handButton.visibility = VISIBLE
      settingsButton.visibility = VISIBLE
      return
    }

    statusText.visibility = GONE
    scrollView.visibility = VISIBLE
    expandButton.visibility = VISIBLE
    calendarButton.visibility = GONE
    emojiButton.visibility = GONE
    symbolButton.visibility = GONE
    clipboardButton.visibility = GONE
    handButton.visibility = GONE
    settingsButton.visibility = GONE

    val listChanged = candidates != lastCandidates
    if (listChanged) {
      lastCandidates = candidates
      chipViews.clear()
      flowContainer.removeAllViews()

      val vPad = if (rowCount == 2) dp(5f) else dp(6f)
      val fontSize = (if (rowCount == 2) 15f else 15.5f) * (fontScalePercent / 100f)
      val tf = KeyboardFontResolver.resolve(context, fontFamily)

      candidates.forEachIndexed { index, candidate ->
        val chip = TextView(context).apply {
          text = candidate.text
          textSize = fontSize
          typeface = tf
          gravity = Gravity.CENTER
          setPadding(dp(12f), vPad, dp(12f), vPad)
          layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
          )
          setOnClickListener {
            onCandidateSelected?.invoke(index, candidate)
          }
        }
        chipViews.add(chip)
        flowContainer.addView(chip)
      }
    }

    updateChipStyles(selectedIndex, animateSelected = true)

    // 選択中チップの行が見えるよう縦方向に自動スクロール
    scrollView.post {
      if (selectedIndex in chipViews.indices) {
        val target = chipViews[selectedIndex]
        val scrollH = scrollView.height
        if (scrollH > 0) {
          val targetY = (target.top + target.height / 2) - scrollH / 2
          scrollView.smoothScrollTo(0, targetY.coerceAtLeast(0))
        }
      } else {
        scrollView.smoothScrollTo(0, 0)
      }
    }
  }

  private fun updateChipStyles(selectedIndex: Int, animateSelected: Boolean = false) {
    chipViews.forEachIndexed { index, chip ->
      val isSelected = index == selectedIndex
      chip.setTextColor(if (isSelected) palette.textOnAccent else palette.textPrimary)
      chip.background = GradientDrawable().apply {
        cornerRadius = dp(8f).toFloat()
        setColor(if (isSelected) palette.accent else palette.keyFill)
      }
      if (animateSelected && isSelected) {
        chip.animate().scaleX(1.05f).scaleY(1.05f).setDuration(75L).withEndAction {
          chip.animate().scaleX(1f).scaleY(1f).setDuration(75L).start()
        }.start()
      }
    }
  }

  /**
   * 子 View を左から右へ並べ、横幅を超えたら自動で次の行へ折り返す軽量 FlowLayout。
   */
  private class FlowWrapLayout(
    context: Context,
    private val hGapPx: Int,
    private val vGapPx: Int,
  ) : ViewGroup(context) {

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
      val maxWidth = MeasureSpec.getSize(widthMeasureSpec)
      val availWidth = (maxWidth - paddingLeft - paddingRight).coerceAtLeast(0)
      val childWidthSpec = MeasureSpec.makeMeasureSpec(availWidth, MeasureSpec.AT_MOST)
      val childHeightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)

      var lineW = 0
      var lineH = 0
      var totalH = paddingTop + paddingBottom

      for (i in 0 until childCount) {
        val child = getChildAt(i)
        if (child.visibility == GONE) continue
        child.measure(childWidthSpec, childHeightSpec)
        val cw = child.measuredWidth
        val ch = child.measuredHeight

        if (lineW > 0 && lineW + hGapPx + cw > availWidth) {
          totalH += lineH + vGapPx
          lineW = cw
          lineH = ch
        } else {
          if (lineW > 0) lineW += hGapPx
          lineW += cw
          if (ch > lineH) lineH = ch
        }
      }
      totalH += lineH
      setMeasuredDimension(maxWidth, resolveSize(totalH, heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
      val availWidth = (r - l) - paddingLeft - paddingRight
      var x = paddingLeft
      var y = paddingTop
      var lineH = 0

      for (i in 0 until childCount) {
        val child = getChildAt(i)
        if (child.visibility == GONE) continue
        val cw = child.measuredWidth
        val ch = child.measuredHeight

        if (x > paddingLeft && (x - paddingLeft) + cw > availWidth) {
          x = paddingLeft
          y += lineH + vGapPx
          lineH = 0
        }
        child.layout(x, y, x + cw, y + ch)
        x += cw + hGapPx
        if (ch > lineH) lineH = ch
      }
    }
  }
}
