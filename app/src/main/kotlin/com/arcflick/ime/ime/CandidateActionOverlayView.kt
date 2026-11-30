package com.arcflick.ime.ime

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes

/**
 * 変換候補を長押ししたときに表示する軽量アクションオーバーレイ。
 * - 学習履歴からこの候補を削除
 * - ユーザー辞書に登録
 * - 定型文に保存
 */
class CandidateActionOverlayView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : FrameLayout(context, attrs) {

  var onRemoveLearning: ((reading: String, candidateText: String) -> Unit)? = null
  var onAddUserDict: ((reading: String, candidateText: String) -> Unit)? = null
  var onSaveSnippet: ((candidateText: String) -> Unit)? = null
  var onDismiss: (() -> Unit)? = null

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var targetReading: String = ""
  private var targetText: String = ""

  private val card: LinearLayout
  private val titleView: TextView
  private val subtitleView: TextView
  private val removeBtn: TextView
  private val dictBtn: TextView
  private val snippetBtn: TextView
  private val cancelBtn: TextView

  init {
    setBackgroundColor(Color.argb(160, 0, 0, 0))
    isClickable = true
    isFocusable = true
    setOnClickListener { onDismiss?.invoke() }

    card = LinearLayout(context).apply {
      orientation = LinearLayout.VERTICAL
      setPadding(dp(14f), dp(12f), dp(14f), dp(12f))
      isClickable = true
      layoutParams = LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
        Gravity.CENTER,
      ).apply {
        marginStart = dp(18f)
        marginEnd = dp(18f)
      }
    }

    titleView = TextView(context).apply {
      textSize = 16f
      paint.isFakeBoldText = true
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      gravity = Gravity.CENTER
    }
    subtitleView = TextView(context).apply {
      textSize = 12f
      maxLines = 1
      ellipsize = TextUtils.TruncateAt.END
      gravity = Gravity.CENTER
      setPadding(0, dp(2f), 0, dp(10f))
    }

    removeBtn = createActionButton("この候補を学習履歴から削除") {
      onRemoveLearning?.invoke(targetReading, targetText)
    }
    dictBtn = createActionButton("ユーザー辞書に登録") {
      onAddUserDict?.invoke(targetReading, targetText)
    }
    snippetBtn = createActionButton("定型文に保存") {
      onSaveSnippet?.invoke(targetText)
    }
    cancelBtn = createActionButton("キャンセル", isCancel = true) {
      onDismiss?.invoke()
    }

    card.addView(titleView)
    card.addView(subtitleView)
    card.addView(removeBtn)
    card.addView(dictBtn)
    card.addView(snippetBtn)
    card.addView(cancelBtn)
    addView(card)

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      setPadding(0, 0, 0, navBottom)
      insets
    }

    applyTheme(palette)
  }

  private fun createActionButton(
    label: String,
    isCancel: Boolean = false,
    onClick: () -> Unit,
  ): TextView {
    return TextView(context).apply {
      text = label
      textSize = 13.5f
      gravity = Gravity.CENTER
      paint.isFakeBoldText = !isCancel
      setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      ).apply {
        if (!isCancel) bottomMargin = dp(6f)
      }
      setOnClickListener { onClick() }
    }
  }

  fun showFor(reading: String, candidateText: String) {
    targetReading = reading
    targetText = candidateText
    titleView.text = "「$candidateText」"
    subtitleView.text = if (reading.isNotEmpty()) "よみ：$reading" else "変換候補の操作"
    removeBtn.visibility = if (reading.isNotEmpty()) VISIBLE else GONE
    dictBtn.visibility = if (reading.isNotEmpty()) VISIBLE else GONE
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    card.background = GradientDrawable().apply {
      cornerRadius = dp(14f).toFloat()
      setColor(newPalette.barBackground)
      setStroke(dp(1f), newPalette.keyBorder)
    }
    titleView.setTextColor(newPalette.textPrimary)
    subtitleView.setTextColor(newPalette.textMuted)
    for (btn in listOf(removeBtn, dictBtn, snippetBtn)) {
      btn.setTextColor(newPalette.textPrimary)
      btn.background = GradientDrawable().apply {
        cornerRadius = dp(9f).toFloat()
        setColor(newPalette.keyFill)
        setStroke(dp(1f), newPalette.keyBorder)
      }
    }
    cancelBtn.setTextColor(newPalette.textSecondary)
    cancelBtn.background = GradientDrawable().apply {
      cornerRadius = dp(9f).toFloat()
      setColor(newPalette.fnKeyFill)
    }
  }
}
