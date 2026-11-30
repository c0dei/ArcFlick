package com.arcflick.ime.engine

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 完全オフラインのインライン日付・時刻・簡易四則演算プロバイダー。
 */
object InlineConversionProvider {

  private fun dowJa(dow: DayOfWeek): String = when (dow) {
    DayOfWeek.SUNDAY -> "日"
    DayOfWeek.MONDAY -> "月"
    DayOfWeek.TUESDAY -> "火"
    DayOfWeek.WEDNESDAY -> "水"
    DayOfWeek.THURSDAY -> "木"
    DayOfWeek.FRIDAY -> "金"
    DayOfWeek.SATURDAY -> "土"
  }

  private fun formatDateCandidates(date: LocalDate): List<ConversionCandidate> {
    val dow = dowJa(date.dayOfWeek)
    val y = date.year
    val m = date.monthValue
    val d = date.dayOfMonth
    return listOf(
      "${y}年${m}月${d}日($dow)",
      String.format(Locale.US, "%04d/%02d/%02d", y, m, d),
      "${m}月${d}日($dow)",
      String.format(Locale.US, "%04d-%02d-%02d", y, m, d),
    ).map { ConversionCandidate(text = it, annotation = "日付") }
  }

  /**
   * かな読みに応じた日付・時刻候補を返す。
   */
  fun candidatesForReading(reading: String): List<ConversionCandidate> {
    val today = LocalDate.now()
    val now = LocalTime.now()
    return when (reading) {
      "きょう", "ほんじつ" -> formatDateCandidates(today)
      "あした", "あす" -> formatDateCandidates(today.plusDays(1))
      "あさって" -> formatDateCandidates(today.plusDays(2))
      "きのう", "さくじつ" -> formatDateCandidates(today.minusDays(1))
      "おととい" -> formatDateCandidates(today.minusDays(2))
      "いま", "じかん", "げんざい" -> {
        val hm = now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
        val hms = now.format(DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US))
        val ja = "${now.hour}時${now.minute}分"
        listOf(hm, ja, hms).map { ConversionCandidate(text = it, annotation = "時刻") }
      }
      "にちじ" -> {
        val dow = dowJa(today.dayOfWeek)
        val hm = now.format(DateTimeFormatter.ofPattern("HH:mm", Locale.US))
        listOf(
          "${today.year}年${today.monthValue}月${today.dayOfMonth}日($dow) $hm",
          String.format(Locale.US, "%04d/%02d/%02d %s", today.year, today.monthValue, today.dayOfMonth, hm),
        ).map { ConversionCandidate(text = it, annotation = "日時") }
      }
      "ことし" -> listOf(
        ConversionCandidate("${today.year}年", annotation = "年"),
        ConversionCandidate("${today.year}", annotation = "年"),
      )
      "らいねん" -> listOf(
        ConversionCandidate("${today.year + 1}年", annotation = "年"),
        ConversionCandidate("${today.year + 1}", annotation = "年"),
      )
      "きょねん", "さくねん" -> listOf(
        ConversionCandidate("${today.year - 1}年", annotation = "年"),
        ConversionCandidate("${today.year - 1}", annotation = "年"),
      )
      "ようび" -> {
        val dow = dowJa(today.dayOfWeek)
        listOf(
          ConversionCandidate("${dow}曜日", annotation = "曜日"),
          ConversionCandidate("($dow)", annotation = "曜日"),
        )
      }
      else -> emptyList()
    }
  }

  /**
   * 末尾が `=` のテキスト（例: `1200*1.1=`）から直前の数式を抽出して計算候補を返す。
   * 演算子が含まれない単なる数値（`123=`）は無視する。
   */
  fun evaluateTrailingFormula(textBeforeCursor: String): List<ConversionCandidate> {
    if (!textBeforeCursor.endsWith("=") && !textBeforeCursor.endsWith("＝")) return emptyList()
    val body = textBeforeCursor.dropLast(1)
    if (body.isEmpty()) return emptyList()

    // 末尾から数式として有効な文字を逆順に抽出
    val allowed = setOf('0', '1', '2', '3', '4', '5', '6', '7', '8', '9', '.', '+', '-', '*', '/', '×', '÷', '(', ')', ' ')
    var start = body.length
    while (start > 0 && body[start - 1] in allowed) {
      start--
    }
    val rawExpr = body.substring(start).trim()
    if (rawExpr.isEmpty()) return emptyList()
    val hasOperator = rawExpr.any { it in setOf('+', '-', '*', '/', '×', '÷') }
    if (!hasOperator) return emptyList()

    val normalized = rawExpr
      .replace('×', '*')
      .replace('÷', '/')
      .replace(" ", "")

    val value = runCatching { ExprParser(normalized).parse() }.getOrNull() ?: return emptyList()
    if (!value.isFinite()) return emptyList()

    val bd = BigDecimal.valueOf(value)
      .setScale(6, RoundingMode.HALF_UP)
      .stripTrailingZeros()
    val plain = bd.toPlainString()
    val formatted = runCatching {
      val df = DecimalFormat("#,##0.######")
      df.format(bd)
    }.getOrDefault(plain)

    val out = linkedSetOf<String>()
    out.add(plain)
    if (formatted != plain) out.add(formatted)
    return out.map { ConversionCandidate(text = it, annotation = "計算") }
  }

  /**
   * 再帰下降の安全な四則演算パーサー（+ - * / 括弧・単項マイナス対応）。
   */
  private class ExprParser(private val src: String) {
    private var pos = 0

    fun parse(): Double {
      val v = parseExpr()
      if (pos != src.length) throw IllegalArgumentException("Unexpected char")
      return v
    }

    private fun parseExpr(): Double {
      var v = parseTerm()
      while (pos < src.length) {
        when (src[pos]) {
          '+' -> {
            pos++
            v += parseTerm()
          }
          '-' -> {
            pos++
            v -= parseTerm()
          }
          else -> break
        }
      }
      return v
    }

    private fun parseTerm(): Double {
      var v = parseFactor()
      while (pos < src.length) {
        when (src[pos]) {
          '*' -> {
            pos++
            v *= parseFactor()
          }
          '/' -> {
            pos++
            val denom = parseFactor()
            if (denom == 0.0) throw ArithmeticException("Division by zero")
            v /= denom
          }
          else -> break
        }
      }
      return v
    }

    private fun parseFactor(): Double {
      if (pos >= src.length) throw IllegalArgumentException("Unexpected end")
      return when (src[pos]) {
        '+' -> {
          pos++
          parseFactor()
        }
        '-' -> {
          pos++
          -parseFactor()
        }
        '(' -> {
          pos++
          val v = parseExpr()
          if (pos >= src.length || src[pos] != ')') throw IllegalArgumentException("Missing ')'")
          pos++
          v
        }
        else -> parseNumber()
      }
    }

    private fun parseNumber(): Double {
      val start = pos
      var dotSeen = false
      while (pos < src.length) {
        val c = src[pos]
        if (c in '0'..'9') {
          pos++
        } else if (c == '.' && !dotSeen) {
          dotSeen = true
          pos++
        } else {
          break
        }
      }
      if (pos == start) throw IllegalArgumentException("Expected number")
      return src.substring(start, pos).toDouble()
    }
  }
}
