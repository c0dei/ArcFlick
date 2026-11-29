package com.arcflick.ime.ime

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * FLKB 風のカレンダー日付簡易入力パネル。
 * - 日〜土の月間カレンダーからワンタップで日付を入力
 * - 「今日」「明日」ショートカット、「書式」切替（5パターン、永続保存）、相対日数プレビュー対応
 */
class CalendarPanelView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

  var onDateSelected: ((String) -> Unit)? = null
  var onBackspace: (() -> Unit)? = null
  var onClose: (() -> Unit)? = null

  private enum class DateFormatStyle(val label: String) {
    MD_DOW("M月d日(曜)"),
    YMD_DOW("yyyy年M月d日(曜)"),
    SLASH("yyyy/MM/dd"),
    ISO("yyyy-MM-dd"),
    SHORT_SLASH_DOW("M/d(曜)"),
  }

  private val prefs = context.applicationContext.getSharedPreferences("arcflick_calendar", Context.MODE_PRIVATE)
  private val density = resources.displayMetrics.density
  private fun dp(v: Float): Int = (v * density).toInt()

  private var palette: KeyboardPalette = KeyboardThemes.DARK
  private var displayedMonth: YearMonth = YearMonth.now()
  private var previewDate: LocalDate = LocalDate.now()
  private var formatStyle: DateFormatStyle = loadFormatStyle()

  private val headerRow: LinearLayout
  private val prevBtn: TextView
  private val nextBtn: TextView
  private val bsBtn: TextView
  private val monthTitle: TextView
  private val subPreviewText: TextView
  private val calendarCard: LinearLayout
  private val dowRow: LinearLayout
  private val daysGrid: LinearLayout
  private val footerRow: LinearLayout
  private val backBtn: TextView
  private val todayBtn: TextView
  private val tomorrowBtn: TextView
  private val formatBtn: TextView

  private val dowLabels = listOf("日", "月", "火", "水", "木", "金", "土")

  init {
    orientation = VERTICAL
    setBackgroundColor(palette.background)
    setPadding(dp(8f), dp(6f), dp(8f), dp(8f))
    isClickable = true
    isFocusable = true

    // ヘッダー: < | 2026年12月 + 書式プレビュー | > | ⌫
    headerRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        bottomMargin = dp(6f)
      }
    }

    prevBtn = createActionBtn("<", dp(40f)).apply {
      setOnClickListener {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        displayedMonth = displayedMonth.minusMonths(1)
        renderCalendar()
      }
    }
    headerRow.addView(prevBtn)

    val titleBox = LinearLayout(context).apply {
      orientation = VERTICAL
      gravity = Gravity.CENTER
      layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
    }
    monthTitle = TextView(context).apply {
      textSize = 15.5f
      gravity = Gravity.CENTER
      paint.isFakeBoldText = true
    }
    subPreviewText = TextView(context).apply {
      textSize = 11f
      gravity = Gravity.CENTER
    }
    titleBox.addView(monthTitle)
    titleBox.addView(subPreviewText)
    headerRow.addView(titleBox)

    nextBtn = createActionBtn(">", dp(40f)).apply {
      layoutParams = (layoutParams as LayoutParams).apply { marginEnd = dp(4f) }
      setOnClickListener {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        displayedMonth = displayedMonth.plusMonths(1)
        renderCalendar()
      }
    }
    headerRow.addView(nextBtn)

    bsBtn = createActionBtn("⌫", dp(44f)).apply {
      setOnClickListener {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onBackspace?.invoke()
      }
    }
    headerRow.addView(bsBtn)
    addView(headerRow)

    // カレンダーカード本体
    calendarCard = LinearLayout(context).apply {
      orientation = VERTICAL
      setPadding(dp(4f), dp(4f), dp(4f), dp(4f))
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
        bottomMargin = dp(6f)
      }
    }

    dowRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        bottomMargin = dp(2f)
      }
    }
    calendarCard.addView(dowRow)

    daysGrid = LinearLayout(context).apply {
      orientation = VERTICAL
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
    }
    calendarCard.addView(daysGrid)
    addView(calendarCard)

    // ボトム行: あいう | 今日 | 明日 | 書式
    footerRow = LinearLayout(context).apply {
      orientation = HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(38f))
    }

    backBtn = createFooterBtn("あいう").apply {
      setOnClickListener {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        onClose?.invoke()
      }
    }
    todayBtn = createFooterBtn("今日").apply {
      setOnClickListener {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val today = LocalDate.now()
        previewDate = today
        displayedMonth = YearMonth.from(today)
        renderCalendar()
        onDateSelected?.invoke(formatDate(today))
      }
    }
    tomorrowBtn = createFooterBtn("明日").apply {
      setOnClickListener {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val tomorrow = LocalDate.now().plusDays(1)
        previewDate = tomorrow
        displayedMonth = YearMonth.from(tomorrow)
        renderCalendar()
        onDateSelected?.invoke(formatDate(tomorrow))
      }
    }
    formatBtn = createFooterBtn("書式").apply {
      setOnClickListener {
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val all = DateFormatStyle.entries
        formatStyle = all[(formatStyle.ordinal + 1) % all.size]
        saveFormatStyle(formatStyle)
        updateHeaderTexts()
      }
    }

    listOf(backBtn, todayBtn, tomorrowBtn, formatBtn).forEachIndexed { idx, btn ->
      val lp = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f).apply {
        if (idx < 3) marginEnd = dp(5f)
      }
      btn.layoutParams = lp
      footerRow.addView(btn)
    }
    addView(footerRow)

    ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
      val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      setPadding(dp(8f), dp(6f), dp(8f), dp(10f) + navBottom)
      insets
    }

    applyTheme(palette)
  }

  private fun createActionBtn(label: String, widthPx: Int): TextView {
    return TextView(context).apply {
      text = label
      textSize = 15f
      gravity = Gravity.CENTER
      layoutParams = LayoutParams(widthPx, dp(34f))
    }
  }

  private fun createFooterBtn(label: String): TextView {
    return TextView(context).apply {
      text = label
      textSize = 13.5f
      gravity = Gravity.CENTER
      paint.isFakeBoldText = true
    }
  }

  fun resetToToday() {
    val today = LocalDate.now()
    previewDate = today
    displayedMonth = YearMonth.from(today)
    renderCalendar()
  }

  fun applyTheme(newPalette: KeyboardPalette) {
    palette = newPalette
    setBackgroundColor(newPalette.background)

    for (btn in listOf(prevBtn, nextBtn, bsBtn)) {
      btn.setTextColor(newPalette.textSecondary)
      btn.background = GradientDrawable().apply {
        cornerRadius = dp(8f).toFloat()
        setColor(newPalette.fnKeyFill)
      }
    }

    monthTitle.setTextColor(newPalette.textPrimary)
    subPreviewText.setTextColor(newPalette.textMuted)

    calendarCard.background = GradientDrawable().apply {
      cornerRadius = dp(12f).toFloat()
      setColor(newPalette.barBackground)
      setStroke(dp(1f), newPalette.keyBorder)
    }

    backBtn.setTextColor(newPalette.textOnAccent)
    backBtn.background = GradientDrawable().apply {
      cornerRadius = dp(8f).toFloat()
      setColor(newPalette.accent)
    }

    for (btn in listOf(todayBtn, tomorrowBtn, formatBtn)) {
      btn.setTextColor(newPalette.textPrimary)
      btn.background = GradientDrawable().apply {
        cornerRadius = dp(8f).toFloat()
        setColor(newPalette.keyFill)
        setStroke(dp(1f), newPalette.keyBorder)
      }
    }

    renderCalendar()
  }

  private fun updateHeaderTexts() {
    monthTitle.text = "${displayedMonth.year}年${displayedMonth.monthValue}月"
    val today = LocalDate.now()
    val diff = ChronoUnit.DAYS.between(today, previewDate)
    val rel = when {
      diff == 0L -> "今日"
      diff == 1L -> "明日"
      diff == -1L -> "昨日"
      diff > 0L -> "${diff}日後"
      else -> "${-diff}日前"
    }
    subPreviewText.text = "${formatDate(previewDate)} · $rel"
  }

  private fun renderCalendar() {
    updateHeaderTexts()

    // 曜日ヘッダー
    dowRow.removeAllViews()
    dowLabels.forEachIndexed { idx, lbl ->
      val tv = TextView(context).apply {
        text = lbl
        textSize = 11f
        gravity = Gravity.CENTER
        setTextColor(
          when (idx) {
            0 -> Color.parseColor("#EF4444")
            6 -> Color.parseColor("#3B82F6")
            else -> palette.textMuted
          },
        )
        layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
      }
      dowRow.addView(tv)
    }

    // 日付グリッド（最大 6 行 × 7 列）
    daysGrid.removeAllViews()
    val today = LocalDate.now()
    val firstDay = displayedMonth.atDay(1)
    // Java DayOfWeek: MONDAY=1 .. SUNDAY=7 -> 日曜=0, 月曜=1 .. 土曜=6
    val startOffset = firstDay.dayOfWeek.value % 7
    val daysInMonth = displayedMonth.lengthOfMonth()
    val totalCells = startOffset + daysInMonth
    val numRows = ((totalCells + 6) / 7).coerceIn(5, 6)

    var dayNum = 1 - startOffset
    for (r in 0 until numRows) {
      val row = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
      }
      for (c in 0 until 7) {
        val d = dayNum++
        val cell = TextView(context).apply {
          gravity = Gravity.CENTER
          textSize = 14f
          layoutParams = LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        }
        if (d in 1..daysInMonth) {
          val date = displayedMonth.atDay(d)
          cell.text = d.toString()
          val isToday = date == today
          val isSelected = date == previewDate

          cell.setTextColor(
            when {
              isSelected -> palette.textOnAccent
              c == 0 -> Color.parseColor("#EF4444")
              c == 6 -> Color.parseColor("#3B82F6")
              else -> palette.textPrimary
            },
          )
          cell.paint.isFakeBoldText = isToday || isSelected

          if (isSelected) {
            cell.background = GradientDrawable().apply {
              shape = GradientDrawable.OVAL
              setColor(palette.accent)
            }
          } else if (isToday) {
            cell.background = GradientDrawable().apply {
              shape = GradientDrawable.OVAL
              setColor(Color.TRANSPARENT)
              setStroke(dp(1.5f), palette.accent)
            }
          }

          cell.setOnClickListener {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            previewDate = date
            renderCalendar()
            onDateSelected?.invoke(formatDate(date))
          }
        }
        row.addView(cell)
      }
      daysGrid.addView(row)
    }
  }

  private fun formatDate(date: LocalDate): String {
    val dow = dowLabels[date.dayOfWeek.value % 7]
    return when (formatStyle) {
      DateFormatStyle.MD_DOW -> "${date.monthValue}月${date.dayOfMonth}日($dow)"
      DateFormatStyle.YMD_DOW -> "${date.year}年${date.monthValue}月${date.dayOfMonth}日($dow)"
      DateFormatStyle.SLASH -> String.format(Locale.US, "%04d/%02d/%02d", date.year, date.monthValue, date.dayOfMonth)
      DateFormatStyle.ISO -> String.format(Locale.US, "%04d-%02d-%02d", date.year, date.monthValue, date.dayOfMonth)
      DateFormatStyle.SHORT_SLASH_DOW -> "${date.monthValue}/${date.dayOfMonth}($dow)"
    }
  }

  private fun loadFormatStyle(): DateFormatStyle {
    val name = prefs.getString("date_format", DateFormatStyle.MD_DOW.name)
    return runCatching { DateFormatStyle.valueOf(name ?: DateFormatStyle.MD_DOW.name) }
      .getOrDefault(DateFormatStyle.MD_DOW)
  }

  private fun saveFormatStyle(style: DateFormatStyle) {
    prefs.edit().putString("date_format", style.name).apply()
  }
}
