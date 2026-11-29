package com.arcflick.ime.ime

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes

/**
 * Samsung キーボード風のカテゴリ別絵文字キーボード。
 */
class EmojiPanelView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

  var onEmojiSelected: ((String) -> Unit)? = null
  var onBackspace: (() -> Unit)? = null
  var onClose: (() -> Unit)? = null

  private data class Category(
    val tabIcon: String,
    val emojis: List<String>,
  )

  private val categories = listOf(
    Category(
      tabIcon = "😀",
      emojis = listOf(
        "😀", "😃", "😄", "😁", "😆", "😅", "🤣",
        "😂", "🙂", "😉", "😊", "😇", "🥰", "😍",
        "🤩", "😘", "😋", "😛", "😜", "🤪", "🤔",
        "🫡", "🤭", "🤫", "😐", "😑", "😶", "😏",
        "😒", "🙄", "😬", "😌", "😔", "😪", "😴",
        "😷", "🤒", "🥵", "🥶", "😵", "🤯", "🥳",
        "😎", "🤓", "😕", "😟", "😮", "😲", "😳",
        "🥺", "🥹", "😭", "😱", "😤", "😡", "🤬",
      ),
    ),
    Category(
      tabIcon = "👍",
      emojis = listOf(
        "👍", "👎", "👏", "🙌", "🫶", "🤝", "🙏",
        "✌️", "🤞", "🤟", "🤘", "👌", "🤌", "🤏",
        "👈", "👉", "👆", "👇", "☝️", "✋", "🤚",
        "👋", "🤙", "💪", "👀", "❤️", "🧡", "💛",
        "💚", "💙", "💜", "🖤", "🤍", "💔", "❣️",
        "💕", "💞", "💓", "💗", "💖", "💘", "💝",
      ),
    ),
    Category(
      tabIcon = "🐶",
      emojis = listOf(
        "🐶", "🐱", "🐭", "🐹", "🐰", "🦊", "🐻",
        "🐼", "🐨", "🐯", "🦁", "🐮", "🐷", "🐸",
        "🐵", "🐔", "🐧", "🐦", "🐤", "🦆", "🦉",
        "🌸", "🌺", "🌻", "🌹", "🌷", "🌱", "🌲",
        "🍀", "🍁", "🍂", "☀️", "🌤️", "☁️", "🌧️",
        "⛈️", "❄️", "🌈", "⭐", "🌟", "✨", "🔥",
      ),
    ),
    Category(
      tabIcon = "🍔",
      emojis = listOf(
        "🍎", "🍊", "🍋", "🍌", "🍉", "🍇", "🍓",
        "🍑", "🍒", "🥝", "🍅", "🥑", "🍞", "🥐",
        "🍙", "🍚", "🍛", "🍜", "🍝", "🍣", "🍤",
        "🍔", "🍟", "🍕", "🌭", "🥪", "🌮", "🍱",
        "🍰", "🎂", "🧁", "🍩", "🍪", "🍫", "🍦",
        "☕", "🍵", "🧋", "🍺", "🍻", "🥂", "🍷",
      ),
    ),
    Category(
      tabIcon = "⚽",
      emojis = listOf(
        "⚽", "⚾", "🏀", "🏐", "🎾", "🏓", "🏸",
        "🎮", "🕹️", "🎲", "🎯", " bowling".trim().let { "🎳" }, "🎸", "🎹",
        "🎤", "🎧", "🎬", "🎨", "📷", "📚", "💻",
        "📱", "🚗", "🚕", "🚌", "🚃", "🚅", "✈️",
        "🚀", "🚲", "🏠", "🏢", "🏥", "🏫", "⛩️",
        "🗼", "🗾", "🎉", "🎊", "🎈", "🎁", "🏆",
      ),
    ),
    Category(
      tabIcon = "💡",
      emojis = listOf(
        "💡", "🔔", "📢", "💬", "💭", "🗯️", "✉️",
        "📩", "📅", "📆", "📌", "📍", "📎", "✏️",
        "📝", "🔍", "🔒", "🔓", "🔑", "⚙️", "🛠️",
        "✅", "❌", "⭕", "❗", "❓", "‼️", "⁉️",
        "💯", "💢", "💥", "💫", "💦", "💨", "💤",
        "🎵", "🎶", "♻️", "⚠️", "🚫", "🆕", "🆗",
      ),
    ),
  )

  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var selectedCategoryIndex = 0
  private val topBar: LinearLayout
  private val bsBtn: TextView
  private val closeBtn: TextView
  private val tabViews = mutableListOf<TextView>()
  private val gridContainer: LinearLayout

  init {
    orientation = VERTICAL
    setBackgroundColor(palette.background)
    isClickable = true
    isFocusable = true

    topBar = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setBackgroundColor(palette.barBackground)
      setPadding(dp(6f), dp(4f), dp(6f), dp(4f))
    }

    val tabScroll = HorizontalScrollView(context).apply {
      isHorizontalScrollBarEnabled = false
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    val tabRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
    }
    categories.forEachIndexed { idx, cat ->
      val tv = TextView(context).apply {
        text = cat.tabIcon
        textSize = 18f
        gravity = Gravity.CENTER
        setPadding(dp(11f), dp(5f), dp(11f), dp(5f))
        layoutParams = LayoutParams(
          ViewGroup.LayoutParams.WRAP_CONTENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
          marginEnd = dp(4f)
        }
        setOnClickListener { selectCategory(idx) }
      }
      tabViews.add(tv)
      tabRow.addView(tv)
    }
    tabScroll.addView(tabRow)
    topBar.addView(tabScroll)

    bsBtn = TextView(context).apply {
      text = "⌫"
      textSize = 15f
      setTextColor(palette.textSecondary)
      gravity = Gravity.CENTER
      setPadding(dp(10f), dp(6f), dp(10f), dp(6f))
      background = GradientDrawable().apply {
        cornerRadius = dp(6f).toFloat()
        setColor(palette.keyFill)
      }
      layoutParams = LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        marginStart = dp(4f)
      }
      setOnClickListener {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onBackspace?.invoke()
      }
    }
    topBar.addView(bsBtn)

    closeBtn = TextView(context).apply {
      text = "戻る"
      textSize = 13f
      setTextColor(palette.accent)
      gravity = Gravity.CENTER
      setPadding(dp(10f), dp(6f), dp(8f), dp(6f))
      setOnClickListener { onClose?.invoke() }
    }
    topBar.addView(closeBtn)
    addView(topBar)

    val scrollView = ScrollView(context).apply {
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
    }
    gridContainer = LinearLayout(context).apply {
      orientation = VERTICAL
      setPadding(dp(6f), dp(6f), dp(6f), dp(16f))
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
    scrollView.addView(gridContainer)
    addView(scrollView)

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      gridContainer.setPadding(dp(6f), dp(6f), dp(6f), dp(16f) + navBottom)
      insets
    }

    selectCategory(0)
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    setBackgroundColor(newPalette.background)
    topBar.setBackgroundColor(newPalette.barBackground)
    bsBtn.setTextColor(newPalette.textSecondary)
    (bsBtn.background as? GradientDrawable)?.setColor(newPalette.keyFill)
    closeBtn.setTextColor(newPalette.accent)
    selectCategory(selectedCategoryIndex)
  }

  private fun selectCategory(index: Int) {
    selectedCategoryIndex = index
    tabViews.forEachIndexed { i, tv ->
      val selected = i == index
      tv.background = GradientDrawable().apply {
        cornerRadius = dp(7f).toFloat()
        setColor(if (selected) palette.accent else Color.TRANSPARENT)
      }
    }

    gridContainer.removeAllViews()
    val emojis = categories[index].emojis
    val cols = 7
    var i = 0
    while (i < emojis.size) {
      val row = LinearLayout(context).apply {
        orientation = HORIZONTAL
        layoutParams = LayoutParams(
          ViewGroup.LayoutParams.MATCH_PARENT,
          ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
          bottomMargin = dp(4f)
        }
      }
      for (c in 0 until cols) {
        val idx = i + c
        if (idx < emojis.size) {
          val emoji = emojis[idx]
          val cell = TextView(context).apply {
            text = emoji
            textSize = 23f
            gravity = Gravity.CENTER
            setPadding(dp(2f), dp(6f), dp(2f), dp(6f))
            val mask = GradientDrawable().apply {
              cornerRadius = dp(8f).toFloat()
              setColor(Color.WHITE)
            }
            background = RippleDrawable(ColorStateList.valueOf(palette.accent), null, mask)
            layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { v ->
              v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
              v.animate().scaleX(0.86f).scaleY(0.86f).setDuration(55L).withEndAction {
                v.animate().scaleX(1f).scaleY(1f).setDuration(90L).start()
              }.start()
              onEmojiSelected?.invoke(emoji)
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
      gridContainer.addView(row)
      i += cols
    }
  }
}
