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
  var onCandidateLongPressed: ((ConversionCandidate) -> Unit)? = null
  var onToggleSecretMode: (() -> Unit)? = null
  var onToggleExpand: (() -> Unit)? = null
  var onToggleCalendar: (() -> Unit)? = null
  var onToggleEmoji: (() -> Unit)? = null
  var onToggleSymbols: (() -> Unit)? = null
  var onToggleClipboard: (() -> Unit)? = null
  var onToggleTextEdit: (() -> Unit)? = null
  var onToggleHand: (() -> Unit)? = null
  var onOpenSettings: (() -> Unit)? = null
  var onCollapsedHeightChanged: ((Int) -> Unit)? = null

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()
  private var expandedTargetHeightPx: Int = 0
  private var navBarBottomInsetPx: Int = 0
  private var lastCollapsedHeightPx: Int = -1
  private var measuredChipRowHeightPx: Int = 0

  private val scrollView: ScrollView
  private val flowContainer: FlowWrapLayout
  private val statusText: TextView
  private val expandButton: TextView
  private val calendarButton: TextView
  private val emojiButton: TextView
  private val symbolButton: TextView
  private val clipboardButton: TextView
  private val textEditButton: TextView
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
  private var isTextEditOpen = false
  private var isSecretMode = false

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

    flowContainer = FlowWrapLayout(context, hGapPx = dp(6f), vGapPx = dp(7f)).apply {
      setPadding(dp(8f), dp(5f), dp(6f), dp(5f))
      onFirstRowHeightMeasured = { rowH ->
        if (rowH > 0 && rowH != measuredChipRowHeightPx) {
          measuredChipRowHeightPx = rowH
          post { updateBarHeight(lastCandidates.isNotEmpty()) }
        }
      }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      )
    }
    scrollView.addView(flowContainer)
    leftFrame.addView(scrollView)

    statusText = TextView(context).apply {
      setTextColor(Color.parseColor("#6B7280"))
      textSize = 11.5f
      maxLines = 1
      ellipsize = android.text.TextUtils.TruncateAt.END
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(10f), 0, dp(4f), 0)
      setOnClickListener { onToggleSecretMode?.invoke() }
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

    textEditButton = createToolbarButton("↔").apply {
      setOnClickListener { onToggleTextEdit?.invoke() }
    }
    addView(textEditButton)

    handButton = createToolbarButton("⇄").apply {
      setOnClickListener { onToggleHand?.invoke() }
    }
    addView(handButton)

    settingsButton = createToolbarButton("⚙").apply {
      setOnClickListener { onOpenSettings?.invoke() }
    }
    addView(settingsButton)

    androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val bottom = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
      if (bottom != navBarBottomInsetPx) {
        navBarBottomInsetPx = bottom
        updateFlowBottomPadding()
      }
      insets
    }
  }

  private fun updateFlowBottomPadding() {
    val bottomPad = if (isExpanded) dp(12f) + navBarBottomInsetPx else dp(5f)
    flowContainer.setPadding(dp(8f), dp(5f), dp(6f), bottomPad)
  }

  fun setExpandedTargetHeight(heightPx: Int) {
    if (expandedTargetHeightPx == heightPx) return
    expandedTargetHeightPx = heightPx
    if (isExpanded) {
      updateBarHeight(lastCandidates.isNotEmpty())
    }
  }

  private fun createToolbarButton(symbol: String): TextView {
    return TextView(context).apply {
      text = symbol
      textSize = 14.5f
      setTextColor(Color.parseColor("#D1D5DB"))
      gravity = Gravity.CENTER
      layoutParams = LayoutParams(dp(32f), dp(36f)).apply {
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
    statusText.setTextColor(if (isSecretMode) newPalette.accent else newPalette.textMuted)
    for (btn in listOf(expandButton, calendarButton, emojiButton, symbolButton, clipboardButton, textEditButton, handButton, settingsButton)) {
      btn.setTextColor(newPalette.textSecondary)
      (btn.background as? GradientDrawable)?.setColor(newPalette.surfaceElevated)
    }
    setExpandedState(isExpanded)
    setCalendarOpenState(isCalendarOpen)
    setEmojiOpenState(isEmojiOpen)
    setSymbolOpenState(isSymbolOpen)
    setClipboardOpenState(isClipboardOpen)
    setTextEditOpenState(isTextEditOpen)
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
    val chipH = chipHeightPx()
    chipViews.forEach { chip ->
      chip.typeface = tf
      chip.textSize = scaledSize
      val lp = chip.layoutParams
      if (lp != null && lp.height != chipH) {
        lp.height = chipH
        chip.layoutParams = lp
      }
    }
    updateBarHeight(lastCandidates.isNotEmpty())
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

  fun setSecretModeState(secret: Boolean) {
    isSecretMode = secret
    statusText.setTextColor(if (secret) palette.accent else palette.textMuted)
    statusText.paint.isFakeBoldText = secret
    statusText.invalidate()
  }

  fun setExpandedState(expanded: Boolean) {
    val changed = isExpanded != expanded
    isExpanded = expanded
    isClickable = expanded
    isFocusable = expanded
    expandButton.text = if (expanded) "⌃" else "⌄"
    expandButton.setTextColor(if (expanded) palette.textOnAccent else palette.textSecondary)
    (expandButton.background as? GradientDrawable)?.setColor(
      if (expanded) palette.accent else palette.surfaceElevated,
    )
    (expandButton.layoutParams as? LayoutParams)?.let { lp ->
      lp.gravity = if (expanded) Gravity.TOP else Gravity.CENTER_VERTICAL
      lp.topMargin = if (expanded) dp(5f) else 0
      expandButton.layoutParams = lp
    }
    updateFlowBottomPadding()
    if (changed) {
      val existing = lastCandidates
      lastCandidates = emptyList()
      setCandidates(existing, lastSelectedIndex)
    } else {
      updateBarHeight(lastCandidates.isNotEmpty())
    }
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

  fun setTextEditOpenState(open: Boolean) {
    isTextEditOpen = open
    textEditButton.setTextColor(if (open) palette.textOnAccent else palette.textSecondary)
    (textEditButton.background as? GradientDrawable)?.setColor(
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

  private fun chipHeightPx(): Int {
    val baseDp = if (rowCount == 2) 33f else 35f
    return dp(baseDp * (fontScalePercent.coerceIn(70, 140) / 100f)).coerceAtLeast(dp(28f))
  }

  private fun collapsedHeightPx(hasCandidates: Boolean): Int {
    if (toolbarOnlyMode || !hasCandidates) return dp(46f)
    val rowH = chipHeightPx()
    val vGap = dp(7f)
    val topBottomPad = dp(5f) + dp(5f)
    // 顔文字等のフォント高さ差でブレない固定チップ高 × 行数（次行は vGap 7dp 先なので見切れゼロ）
    return if (rowCount == 2) {
      topBottomPad + rowH * 2 + vGap
    } else {
      (topBottomPad + rowH).coerceAtLeast(dp(44f))
    }
  }

  private fun updateBarHeight(hasCandidates: Boolean) {
    val collapsedH = collapsedHeightPx(hasCandidates)
    if (collapsedH != lastCollapsedHeightPx) {
      lastCollapsedHeightPx = collapsedH
      onCollapsedHeightChanged?.invoke(collapsedH)
    }
    val desiredH = if (hasCandidates && isExpanded) {
      expandedTargetHeightPx.coerceAtLeast(collapsedH + dp(180f))
    } else {
      collapsedH
    }
    val lp = layoutParams
    if (lp != null && lp.height != desiredH) {
      lp.height = desiredH
      layoutParams = lp
    }
  }

  fun setCandidates(candidates: List<ConversionCandidate>, selectedIndex: Int) {
    lastSelectedIndex = selectedIndex
    if (candidates.isEmpty() && isExpanded) {
      isExpanded = false
      expandButton.text = "⌄"
    }
    updateBarHeight(candidates.isNotEmpty())

    if (toolbarOnlyMode && !isExpanded) {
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
      textEditButton.visibility = VISIBLE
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
      textEditButton.visibility = VISIBLE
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
    textEditButton.visibility = GONE
    handButton.visibility = GONE
    settingsButton.visibility = GONE

    val listChanged = candidates != lastCandidates
    if (listChanged) {
      lastCandidates = candidates
      chipViews.clear()
      flowContainer.removeAllViews()

      val chipH = chipHeightPx()
      val fontSize = (if (rowCount == 2) 15f else 15.5f) * (fontScalePercent / 100f)
      val tf = KeyboardFontResolver.resolve(context, fontFamily)

      candidates.forEachIndexed { index, candidate ->
        val chip = TextView(context).apply {
          text = candidate.text
          textSize = fontSize
          typeface = tf
          includeFontPadding = false
          maxLines = 1
          gravity = Gravity.CENTER
          setPadding(dp(12f), 0, dp(12f), 0)
          layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            chipH,
          )
          setOnClickListener {
            onCandidateSelected?.invoke(index, candidate)
          }
          setOnLongClickListener {
            onCandidateLongPressed?.invoke(candidate)
            true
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

    var onFirstRowHeightMeasured: ((Int) -> Unit)? = null

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
      val maxWidth = MeasureSpec.getSize(widthMeasureSpec)
      val availWidth = (maxWidth - paddingLeft - paddingRight).coerceAtLeast(0)
      val childWidthSpec = MeasureSpec.makeMeasureSpec(availWidth, MeasureSpec.AT_MOST)

      var lineW = 0
      var lineH = 0
      var firstRowH = 0
      var totalH = paddingTop + paddingBottom

      for (i in 0 until childCount) {
        val child = getChildAt(i)
        if (child.visibility == GONE) continue
        val lpH = child.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
        val childHeightSpec = if (lpH > 0) {
          MeasureSpec.makeMeasureSpec(lpH, MeasureSpec.EXACTLY)
        } else {
          MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        }
        child.measure(childWidthSpec, childHeightSpec)
        val cw = child.measuredWidth
        val ch = child.measuredHeight

        if (lineW > 0 && lineW + hGapPx + cw > availWidth) {
          if (firstRowH == 0) firstRowH = lineH
          totalH += lineH + vGapPx
          lineW = cw
          lineH = ch
        } else {
          if (lineW > 0) lineW += hGapPx
          lineW += cw
          if (ch > lineH) lineH = ch
        }
      }
      if (firstRowH == 0) firstRowH = lineH
      totalH += lineH
      if (firstRowH > 0) {
        onFirstRowHeightMeasured?.invoke(firstRowH)
      }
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
