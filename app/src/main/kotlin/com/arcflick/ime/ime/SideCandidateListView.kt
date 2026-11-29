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
import com.arcflick.ime.engine.ConversionCandidate
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes

/**
 * 扇形キーボードの反対側（空きスペース）に縦並びで変換候補を表示するパネル（FLKB 風）。
 */
class SideCandidateListView @JvmOverloads constructor(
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

  private val toolRow: LinearLayout
  private val expandBtn: TextView
  private val clipBtn: TextView
  private val scrollView: ScrollView
  private val listContainer: LinearLayout

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var lastCandidates: List<ConversionCandidate> = emptyList()
  private var lastSelectedIndex: Int = 0
  private val itemViews = mutableListOf<TextView>()

  init {
    orientation = VERTICAL
    setBackgroundColor(Color.TRANSPARENT)
    setPadding(dp(4f), dp(6f), dp(4f), dp(6f))

    toolRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        bottomMargin = dp(4f)
      }
    }
    clipBtn = createMiniBtn("📋").apply {
      setOnClickListener { onToggleClipboard?.invoke() }
    }
    expandBtn = createMiniBtn("⌄").apply {
      visibility = GONE
      setOnClickListener { onToggleExpand?.invoke() }
    }
    val calBtn = createMiniBtn("📅").apply {
      setOnClickListener { onToggleCalendar?.invoke() }
    }
    val emojiBtn = createMiniBtn("☺").apply {
      setOnClickListener { onToggleEmoji?.invoke() }
    }
    val symBtn = createMiniBtn("!?").apply {
      textSize = 12f
      setOnClickListener { onToggleSymbols?.invoke() }
    }
    val handBtn = createMiniBtn("⇄").apply {
      setOnClickListener { onToggleHand?.invoke() }
    }
    val settingsBtn = createMiniBtn("⚙").apply {
      setOnClickListener { onOpenSettings?.invoke() }
    }
    toolRow.addView(calBtn)
    toolRow.addView(emojiBtn)
    toolRow.addView(symBtn)
    toolRow.addView(clipBtn)
    toolRow.addView(expandBtn)
    toolRow.addView(handBtn)
    toolRow.addView(settingsBtn)
    addView(toolRow)

    scrollView = ScrollView(context).apply {
      isVerticalScrollBarEnabled = false
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
    }

    listContainer = LinearLayout(context).apply {
      orientation = VERTICAL
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    scrollView.addView(listContainer)
    addView(scrollView)
  }

  private fun createMiniBtn(label: String): TextView {
    return TextView(context).apply {
      text = label
      textSize = 14f
      setTextColor(Color.parseColor("#D1D5DB"))
      gravity = Gravity.CENTER
      layoutParams = LayoutParams(dp(34f), dp(30f)).apply {
        marginEnd = dp(4f)
      }
      background = GradientDrawable().apply {
        cornerRadius = dp(6f).toFloat()
        setColor(Color.parseColor("#252830"))
      }
    }
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    for (i in 0 until toolRow.childCount) {
      val tv = toolRow.getChildAt(i) as? TextView ?: continue
      tv.setTextColor(newPalette.textSecondary)
      (tv.background as? GradientDrawable)?.setColor(newPalette.surfaceElevated)
    }
    itemViews.forEachIndexed { index, tv ->
      val isSelected = index == lastSelectedIndex
      tv.setTextColor(if (isSelected) palette.textOnAccent else palette.textPrimary)
      tv.background = GradientDrawable().apply {
        cornerRadius = dp(8f).toFloat()
        setColor(if (isSelected) palette.accent else palette.surfaceElevated)
      }
    }
  }

  fun setShowMiniToolbar(show: Boolean) {
    toolRow.visibility = if (show) VISIBLE else GONE
  }

  fun setCandidates(candidates: List<ConversionCandidate>, selectedIndex: Int) {
    lastSelectedIndex = selectedIndex
    if (candidates.isEmpty()) {
      lastCandidates = emptyList()
      itemViews.clear()
      listContainer.removeAllViews()
      expandBtn.visibility = GONE
      return
    }

    expandBtn.visibility = VISIBLE
    val changed = candidates != lastCandidates
    if (changed) {
      lastCandidates = candidates
      itemViews.clear()
      listContainer.removeAllViews()
      candidates.forEachIndexed { index, candidate ->
        val tv = TextView(context).apply {
          text = candidate.text
          textSize = 15f
          maxLines = 1
          ellipsize = TextUtils.TruncateAt.END
          gravity = Gravity.CENTER_VERTICAL or Gravity.START
          setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
          layoutParams = LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
          ).apply {
            bottomMargin = dp(4f)
          }
          setOnClickListener { onCandidateSelected?.invoke(index, candidate) }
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
