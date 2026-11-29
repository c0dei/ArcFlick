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
import com.arcflick.ime.model.ClipboardItem
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes

/**
 * クリップボード履歴パネル（キーボード領域上にオーバーレイ表示）。
 * タップで即貼り付け、ピン留め・個別削除・未ピン一括消去に対応。
 */
class ClipboardPanelView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

  var onPasteText: ((String) -> Unit)? = null
  var onTogglePin: ((String) -> Unit)? = null
  var onDeleteItem: ((String) -> Unit)? = null
  var onClearUnpinned: (() -> Unit)? = null
  var onClose: (() -> Unit)? = null

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private val header: LinearLayout
  private val titleView: TextView
  private val closeBtn: TextView
  private val listContainer: LinearLayout
  private var lastItems: List<ClipboardItem> = emptyList()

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
      text = "クリップボード履歴"
      textSize = 13f
      setTextColor(palette.textSecondary)
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val clearBtn = TextView(context).apply {
      text = "履歴消去"
      textSize = 12f
      setTextColor(Color.parseColor("#F87171"))
      setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
      setOnClickListener { onClearUnpinned?.invoke() }
    }
    closeBtn = TextView(context).apply {
      text = "閉じる"
      textSize = 13f
      setTextColor(palette.accent)
      setPadding(dp(10f), dp(4f), dp(10f), dp(4f))
      setOnClickListener { onClose?.invoke() }
    }
    header.addView(titleView)
    header.addView(clearBtn)
    header.addView(closeBtn)
    addView(header)

    val scrollView = ScrollView(context).apply {
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
    }
    listContainer = LinearLayout(context).apply {
      orientation = VERTICAL
      setPadding(dp(10f), dp(8f), dp(10f), dp(16f))
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    scrollView.addView(listContainer)
    addView(scrollView)

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      listContainer.setPadding(dp(10f), dp(8f), dp(10f), dp(16f) + navBottom)
      insets
    }
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    setBackgroundColor(newPalette.background)
    header.setBackgroundColor(newPalette.barBackground)
    titleView.setTextColor(newPalette.textSecondary)
    closeBtn.setTextColor(newPalette.accent)
    setItems(lastItems)
  }

  fun setItems(items: List<ClipboardItem>) {
    lastItems = items
    listContainer.removeAllViews()
    if (items.isEmpty()) {
      val empty = TextView(context).apply {
        text = "コピーしたテキストがここに保存されます"
        textSize = 13f
        setTextColor(palette.textMuted)
        gravity = Gravity.CENTER
        setPadding(dp(12f), dp(36f), dp(12f), dp(36f))
      }
      listContainer.addView(empty)
      return
    }

    for (item in items) {
      val row = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10f), dp(8f), dp(6f), dp(8f))
        background = GradientDrawable().apply {
          cornerRadius = dp(8f).toFloat()
          setColor(if (item.pinned) palette.fnKeyFill else palette.keyFill)
        }
        layoutParams = LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
          bottomMargin = dp(6f)
        }
      }

      val textView = TextView(context).apply {
        text = item.text
        textSize = 14f
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(palette.textPrimary)
        layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
          marginEnd = dp(8f)
        }
        setOnClickListener { onPasteText?.invoke(item.text) }
      }

      val pinBtn = TextView(context).apply {
        text = if (item.pinned) "📌" else "📍"
        textSize = 15f
        alpha = if (item.pinned) 1.0f else 0.45f
        gravity = Gravity.CENTER
        setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
        setOnClickListener { onTogglePin?.invoke(item.text) }
      }

      val delBtn = TextView(context).apply {
        text = "×"
        textSize = 17f
        setTextColor(palette.textMuted)
        gravity = Gravity.CENTER
        setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
        setOnClickListener { onDeleteItem?.invoke(item.text) }
      }

      row.addView(textView)
      row.addView(pinBtn)
      row.addView(delBtn)
      listContainer.addView(row)
    }
  }
}
