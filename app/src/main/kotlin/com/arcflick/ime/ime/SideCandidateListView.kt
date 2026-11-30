package com.arcflick.ime.ime

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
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
 * 扇形キーボードの背面〜空きスペースに縦並びで変換候補を表示するパネル。
 *
 * キーボード本体（ArcKeyboardView）の背面に配置され、候補があるときはキーが半透明になるため、
 * 長い変換候補もキーボードの裏側に透けて全文を確認できる。
 * 空きスペース側の露出部分をタップ・スクロールしてそのまま確定できる。
 */
class SideCandidateListView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

  var onCandidateSelected: ((Int, ConversionCandidate) -> Unit)? = null
  var onCandidateLongPressed: ((ConversionCandidate) -> Unit)? = null

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()

  private val scrollView: ScrollView
  private val listContainer: LinearLayout

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var fontFamily: KeyboardFontFamily = KeyboardFontFamily.SYSTEM
  private var fontScalePercent: Int = 100
  private var customFontSeq: Long = 0L
  private var lastCandidates: List<ConversionCandidate> = emptyList()
  private var lastSelectedIndex: Int = 0
  private var alignEnd: Boolean = false
  private var navBarBottomInsetPx: Int = 0
  private val itemViews = mutableListOf<TextView>()

  init {
    orientation = VERTICAL
    setBackgroundColor(Color.TRANSPARENT)
    updateInsetsPadding()

    scrollView = ScrollView(context).apply {
      isVerticalScrollBarEnabled = false
      clipToPadding = false
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
    }

    listContainer = LinearLayout(context).apply {
      orientation = VERTICAL
      gravity = Gravity.START
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    scrollView.addView(listContainer)
    addView(scrollView)

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
      if (nav.bottom != navBarBottomInsetPx) {
        navBarBottomInsetPx = nav.bottom
        updateInsetsPadding()
      }
      insets
    }
  }

  private fun updateInsetsPadding() {
    setPadding(dp(6f), dp(8f), dp(6f), dp(8f) + navBarBottomInsetPx)
  }

  fun setAlignEnd(end: Boolean) {
    if (alignEnd == end) return
    alignEnd = end
    listContainer.gravity = if (end) Gravity.END else Gravity.START
    val itemGravity = Gravity.CENTER_VERTICAL or if (end) Gravity.END else Gravity.START
    itemViews.forEach { tv ->
      tv.gravity = itemGravity
    }
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    itemViews.forEachIndexed { index, tv ->
      val isSelected = index == lastSelectedIndex
      tv.setTextColor(if (isSelected) palette.textOnAccent else palette.textPrimary)
      tv.background = GradientDrawable().apply {
        cornerRadius = dp(8f).toFloat()
        setColor(if (isSelected) palette.accent else palette.surfaceElevated)
      }
    }
  }

  fun applyTypography(newFontFamily: KeyboardFontFamily, newFontScalePercent: Int, newCustomFontSeq: Long = 0L) {
    val clamped = newFontScalePercent.coerceIn(70, 140)
    if (fontFamily == newFontFamily && fontScalePercent == clamped && customFontSeq == newCustomFontSeq) return
    fontFamily = newFontFamily
    fontScalePercent = clamped
    customFontSeq = newCustomFontSeq
    val tf = KeyboardFontResolver.resolve(context, fontFamily)
    val scaledSize = 15.5f * (fontScalePercent / 100f)
    itemViews.forEach { tv ->
      tv.typeface = tf
      tv.textSize = scaledSize
    }
  }

  fun setCandidates(candidates: List<ConversionCandidate>, selectedIndex: Int) {
    lastSelectedIndex = selectedIndex
    if (candidates.isEmpty()) {
      lastCandidates = emptyList()
      itemViews.clear()
      listContainer.removeAllViews()
      return
    }

    val changed = candidates != lastCandidates
    if (changed) {
      lastCandidates = candidates
      itemViews.clear()
      listContainer.removeAllViews()
      val itemGravity = Gravity.CENTER_VERTICAL or if (alignEnd) Gravity.END else Gravity.START
      val tf = KeyboardFontResolver.resolve(context, fontFamily)
      val scaledSize = 15.5f * (fontScalePercent / 100f)
      candidates.forEachIndexed { index, candidate ->
        val tv = TextView(context).apply {
          text = candidate.text
          textSize = scaledSize
          typeface = tf
          maxLines = 1
          ellipsize = TextUtils.TruncateAt.END
          gravity = itemGravity
          minWidth = dp(52f)
          setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
          layoutParams = LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
          ).apply {
            bottomMargin = dp(5f)
          }
          setOnClickListener { onCandidateSelected?.invoke(index, candidate) }
          setOnLongClickListener {
            onCandidateLongPressed?.invoke(candidate)
            true
          }
        }
        itemViews.add(tv)
        listContainer.addView(tv)
      }
    }

    itemViews.forEachIndexed { index, tv ->
      val isSelected = index == selectedIndex
      tv.setTextColor(if (isSelected) palette.textOnAccent else palette.textPrimary)
      tv.background = GradientDrawable().apply {
        cornerRadius = dp(8f).toFloat()
        setColor(if (isSelected) palette.accent else palette.surfaceElevated)
      }
    }

    scrollView.post {
      if (selectedIndex in itemViews.indices) {
        val target = itemViews[selectedIndex]
        val h = scrollView.height
        if (h > 0) {
          val targetY = (target.top + target.height / 2) - h / 2
          scrollView.smoothScrollTo(0, targetY.coerceAtLeast(0))
        }
      } else {
        scrollView.smoothScrollTo(0, 0)
      }
    }
  }
}
