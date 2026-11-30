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
import com.arcflick.ime.model.SnippetEntry

/**
 * クリップボード履歴 ＆ 定型文（スニペット）パネル（キーボード領域上にオーバーレイ表示）。
 * - 「履歴」タブ: タップで即貼り付け、★で定型文へ保存、📌ピン留め、✕個別削除、未ピン一括消去
 * - 「定型文」タブ: 登録済み定型文をタップで即入力、✕削除
 */
class ClipboardPanelView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

  private enum class Tab {
    HISTORY,
    SNIPPETS,
  }

  var onPasteText: ((String) -> Unit)? = null
  var onTogglePin: ((String) -> Unit)? = null
  var onDeleteItem: ((String) -> Unit)? = null
  var onSaveAsSnippet: ((String) -> Unit)? = null
  var onDeleteSnippet: ((String) -> Unit)? = null
  var onClearUnpinned: (() -> Unit)? = null
  var onClose: (() -> Unit)? = null

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var currentTab: Tab = Tab.HISTORY
  private val header: LinearLayout
  private val historyTabBtn: TextView
  private val snippetsTabBtn: TextView
  private val clearBtn: TextView
  private val closeBtn: TextView
  private val listContainer: LinearLayout
  private var lastItems: List<ClipboardItem> = emptyList()
  private var lastSnippets: List<SnippetEntry> = emptyList()

  init {
    orientation = VERTICAL
    setBackgroundColor(palette.background)
    isClickable = true
    isFocusable = true

    header = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(8f), dp(6f), dp(8f), dp(6f))
      setBackgroundColor(palette.barBackground)
    }

    historyTabBtn = createTabBtn("履歴") {
      currentTab = Tab.HISTORY
      updateTabStyles()
      renderCurrentTab()
    }
    snippetsTabBtn = createTabBtn("定型文") {
      currentTab = Tab.SNIPPETS
      updateTabStyles()
      renderCurrentTab()
    }

    val spacer = TextView(context).apply {
      layoutParams = LayoutParams(0, 1, 1f)
    }

    clearBtn = TextView(context).apply {
      text = "履歴消去"
      textSize = 12f
      setTextColor(Color.parseColor("#F87171"))
      setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
      setOnClickListener { onClearUnpinned?.invoke() }
    }
    closeBtn = TextView(context).apply {
      text = "閉じる"
      textSize = 13f
      setTextColor(palette.accent)
      setPadding(dp(8f), dp(4f), dp(8f), dp(4f))
      setOnClickListener { onClose?.invoke() }
    }

    header.addView(historyTabBtn)
    header.addView(snippetsTabBtn)
    header.addView(spacer)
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

    updateTabStyles()
  }

  private fun createTabBtn(label: String, onClick: () -> Unit): TextView {
    return TextView(context).apply {
      text = label
      textSize = 12.5f
      paint.isFakeBoldText = true
      gravity = Gravity.CENTER
      setPadding(dp(12f), dp(5f), dp(12f), dp(5f))
      layoutParams = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        marginEnd = dp(6f)
      }
      setOnClickListener { onClick() }
    }
  }

  private fun updateTabStyles() {
    val isHist = currentTab == Tab.HISTORY
    historyTabBtn.setTextColor(if (isHist) palette.textOnAccent else palette.textSecondary)
    historyTabBtn.background = GradientDrawable().apply {
      cornerRadius = dp(8f).toFloat()
      setColor(if (isHist) palette.accent else palette.surfaceElevated)
    }
    snippetsTabBtn.setTextColor(if (!isHist) palette.textOnAccent else palette.textSecondary)
    snippetsTabBtn.background = GradientDrawable().apply {
      cornerRadius = dp(8f).toFloat()
      setColor(if (!isHist) palette.accent else palette.surfaceElevated)
    }
    clearBtn.visibility = if (isHist) VISIBLE else GONE
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    setBackgroundColor(newPalette.background)
    header.setBackgroundColor(newPalette.barBackground)
    closeBtn.setTextColor(newPalette.accent)
    updateTabStyles()
    renderCurrentTab()
  }

  fun setItems(items: List<ClipboardItem>) {
    lastItems = items
    if (currentTab == Tab.HISTORY) {
      renderCurrentTab()
    }
  }

  fun setSnippets(snippets: List<SnippetEntry>) {
    lastSnippets = snippets
    if (currentTab == Tab.SNIPPETS) {
      renderCurrentTab()
    }
  }

  private fun renderCurrentTab() {
    listContainer.removeAllViews()
    when (currentTab) {
      Tab.HISTORY -> renderHistory()
      Tab.SNIPPETS -> renderSnippets()
    }
  }

  private fun renderHistory() {
    if (lastItems.isEmpty()) {
      listContainer.addView(createEmptyView("コピーしたテキストがここに保存されます"))
      return
    }

    for (item in lastItems) {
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
          marginEnd = dp(6f)
        }
        setOnClickListener { onPasteText?.invoke(item.text) }
      }

      val starBtn = TextView(context).apply {
        text = "★"
        textSize = 15f
        setTextColor(palette.textSecondary)
        gravity = Gravity.CENTER
        setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
        setOnClickListener {
          onSaveAsSnippet?.invoke(item.text)
          currentTab = Tab.SNIPPETS
          updateTabStyles()
          renderCurrentTab()
        }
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
        text = "✕"
        textSize = 14f
        setTextColor(palette.textMuted)
        gravity = Gravity.CENTER
        setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
        setOnClickListener { onDeleteItem?.invoke(item.text) }
      }

      row.addView(textView)
      row.addView(starBtn)
      row.addView(pinBtn)
      row.addView(delBtn)
      listContainer.addView(row)
    }
  }

  private fun renderSnippets() {
    if (lastSnippets.isEmpty()) {
      listContainer.addView(
        createEmptyView("定型文はまだ登録されていません\n履歴の ★ または設定画面から追加できます"),
      )
      return
    }

    for (snippet in lastSnippets) {
      val row = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(10f), dp(8f), dp(6f), dp(8f))
        background = GradientDrawable().apply {
          cornerRadius = dp(8f).toFloat()
          setColor(palette.keyFill)
        }
        layoutParams = LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
          bottomMargin = dp(6f)
        }
      }

      val textCol = LinearLayout(context).apply {
        orientation = VERTICAL
        layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
          marginEnd = dp(8f)
        }
        setOnClickListener { onPasteText?.invoke(snippet.text) }
      }

      val labelView = TextView(context).apply {
        text = snippet.label
        textSize = 12f
        paint.isFakeBoldText = true
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(palette.accent)
      }
      val bodyView = TextView(context).apply {
        text = snippet.text
        textSize = 14f
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setTextColor(palette.textPrimary)
      }
      textCol.addView(labelView)
      textCol.addView(bodyView)

      val delBtn = TextView(context).apply {
        text = "✕"
        textSize = 14f
        setTextColor(palette.textMuted)
        gravity = Gravity.CENTER
        setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
        setOnClickListener { onDeleteSnippet?.invoke(snippet.id) }
      }

      row.addView(textCol)
      row.addView(delBtn)
      listContainer.addView(row)
    }
  }

  private fun createEmptyView(message: String): TextView {
    return TextView(context).apply {
      text = message
      textSize = 13f
      setTextColor(palette.textMuted)
      gravity = Gravity.CENTER
      setPadding(dp(12f), dp(36f), dp(12f), dp(36f))
    }
  }
}
