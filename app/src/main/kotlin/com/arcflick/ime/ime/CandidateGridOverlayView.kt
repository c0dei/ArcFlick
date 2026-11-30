package com.arcflick.ime.ime

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.arcflick.ime.engine.ConversionCandidate
import com.arcflick.ime.model.KeyboardFontFamily
import com.arcflick.ime.model.KeyboardFontResolver
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes

/**
 * 候補バーの「⌄」タップ時にキーボード領域全体へ展開する変換候補一覧グリッド。
 */
class CandidateGridOverlayView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

  var onCandidateSelected: ((Int, ConversionCandidate) -> Unit)? = null
  var onCandidateLongPressed: ((ConversionCandidate) -> Unit)? = null
  var onClose: (() -> Unit)? = null

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var fontFamily: KeyboardFontFamily = KeyboardFontFamily.SYSTEM
  private var fontScalePercent: Int = 100
  private var customFontSeq: Long = 0L
  private val header: LinearLayout
  private val titleView: TextView
  private val closeBtn: TextView
  private val scrollView: ScrollView
  private val rowsContainer: LinearLayout
  private var lastCandidates: List<ConversionCandidate> = emptyList()
  private var lastSelectedIndex: Int = 0

  init {
    orientation = VERTICAL
    setBackgroundColor(palette.background)
    isClickable = true
    isFocusable = true

    header = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(12f), dp(6f), dp(12f), dp(6f))
      setBackgroundColor(palette.barBackground)
    }
    titleView = TextView(context).apply {
      text = "変換候補一覧"
      textSize = 13f
      setTextColor(palette.textMuted)
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    closeBtn = TextView(context).apply {
      text = "閉じる ⌃"
      textSize = 13f
      setTextColor(palette.accent)
      setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
      setOnClickListener { onClose?.invoke() }
    }
    header.addView(titleView)
    header.addView(closeBtn)
    addView(header)

    scrollView = ScrollView(context).apply {
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
    }
    rowsContainer = LinearLayout(context).apply {
      orientation = VERTICAL
      setPadding(dp(8f), dp(8f), dp(8f), dp(16f))
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    scrollView.addView(rowsContainer)
    addView(scrollView)

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      rowsContainer.setPadding(dp(8f), dp(8f), dp(8f), dp(16f) + navBottom)
      insets
    }
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    setBackgroundColor(newPalette.background)
    header.setBackgroundColor(newPalette.barBackground)
    titleView.setTextColor(newPalette.textMuted)
    closeBtn.setTextColor(newPalette.accent)
    if (lastCandidates.isNotEmpty()) {
      setCandidates(lastCandidates, lastSelectedIndex)
    }
  }

  fun applyTypography(newFontFamily: KeyboardFontFamily, newFontScalePercent: Int, newCustomFontSeq: Long = 0L) {
    val clamped = newFontScalePercent.coerceIn(70, 140)
    if (fontFamily == newFontFamily && fontScalePercent == clamped && customFontSeq == newCustomFontSeq) return
    fontFamily = newFontFamily
    fontScalePercent = clamped
    customFontSeq = newCustomFontSeq
    if (lastCandidates.isNotEmpty()) {
      setCandidates(lastCandidates, lastSelectedIndex)
    }
  }

  fun setCandidates(candidates: List<ConversionCandidate>, selectedIndex: Int) {
    lastCandidates = candidates
    lastSelectedIndex = selectedIndex
    rowsContainer.removeAllViews()
    if (candidates.isEmpty()) return

    val tf = KeyboardFontResolver.resolve(context, fontFamily)
    val scaledSize = 16f * (fontScalePercent / 100f)
    val columns = 3
    var i = 0
    while (i < candidates.size) {
      val row = LinearLayout(context).apply {
        orientation = HORIZONTAL
        layoutParams = LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
          bottomMargin = dp(6f)
        }
      }
      for (col in 0 until columns) {
        val idx = i + col
        if (idx < candidates.size) {
          val cand = candidates[idx]
          val isSelected = idx == selectedIndex
          val cell = TextView(context).apply {
            text = cand.text
            textSize = scaledSize
            typeface = tf
            setTextColor(if (isSelected) palette.textOnAccent else palette.textPrimary)
            gravity = Gravity.CENTER
            setPadding(dp(8f), dp(10f), dp(8f), dp(10f))
            background = GradientDrawable().apply {
              cornerRadius = dp(8f).toFloat()
              setColor(if (isSelected) palette.accent else palette.keyFill)
            }
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
              if (col < columns - 1) marginEnd = dp(6f)
            }
            setOnClickListener { onCandidateSelected?.invoke(idx, cand) }
            setOnLongClickListener {
              onCandidateLongPressed?.invoke(cand)
              true
            }
          }
          row.addView(cell)
        } else {
          val spacer = TextView(context).apply {
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
          }
          row.addView(spacer)
        }
      }
      rowsContainer.addView(row)
      i += columns
    }
  }
}
