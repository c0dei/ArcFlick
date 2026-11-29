package com.arcflick.ime.model

enum class InputMode {
  KANA,
  ALPHA,
  NUM,
}

enum class FlickDirection {
  CENTER,
  LEFT,
  UP,
  RIGHT,
  DOWN,
}

enum class KeyAction {
  FLICK_CHAR,
  DAKUTEN_SMALL,
  TOGGLE_CASE,
  BACKSPACE,
  SPACE,
  ENTER,
  SWITCH_HAND,
  SWITCH_MODE,
  SWITCH_QWERTY,
  OPEN_SYMBOLS,
  CURSOR_LEFT,
  CURSOR_RIGHT,
}

enum class KeyStyle {
  NORMAL,
  FUNCTION,
  ACCENT_MODE,
  ACCENT_ENTER,
}

/**
 * 扇形グリッド（4段 × 5列）上の1キー。
 * ring: 0 (最下段) .. 3 (最上段)
 * col: 0 (左端) .. 4 (右端)
 */
data class FlickKey(
  val ring: Int,
  val col: Int,
  val label: String,
  val subLabel: String = "",
  val action: KeyAction = KeyAction.FLICK_CHAR,
  val style: KeyStyle = KeyStyle.NORMAL,
  val center: String = "",
  val left: String = "",
  val up: String = "",
  val right: String = "",
  val down: String = "",
) {
  fun rawCharFor(direction: FlickDirection): String {
    if (action != KeyAction.FLICK_CHAR) return ""
    return when (direction) {
      FlickDirection.CENTER -> center
      FlickDirection.LEFT -> left
      FlickDirection.UP -> up
      FlickDirection.RIGHT -> right
      FlickDirection.DOWN -> down
    }
  }

  fun charFor(direction: FlickDirection): String {
    if (action != KeyAction.FLICK_CHAR) return ""
    return rawCharFor(direction).ifEmpty { center }
  }
}

object JapaneseFlickLayout {
  const val ROWS = 4
  const val COLS = 5

  /**
   * FLKB 風の 4段 × 5列レイアウトを右手/左手モードおよび入力モードに応じて構築する。
   * - 右手モード: col 0 = 左ユーティリティ, col 1..3 = 12キー, col 4 = 右アクション（親指側）
   * - 左手モード: col 0 = 左アクション（親指側）, col 1..3 = 12キー, col 4 = 右ユーティリティ
   */
  fun buildKeys(
    isRightHanded: Boolean,
    mode: InputMode,
    hasComposing: Boolean = false,
  ): List<FlickKey> {
    val utilCol = if (isRightHanded) 0 else 4
    val c0 = 1
    val c1 = 2
    val c2 = 3
    val actCol = if (isRightHanded) 4 else 0

    val modeLabel = when (mode) {
      InputMode.KANA -> "あa1"
      InputMode.ALPHA -> "a1あ"
      InputMode.NUM -> "1あa"
    }

    val enterLabel = if (hasComposing) "確定" else "改行"
    val spaceLabel = if (hasComposing) "変換" else "空白"

    val utilKeys = listOf(
      FlickKey(ring = 3, col = utilCol, label = "←", action = KeyAction.CURSOR_LEFT, style = KeyStyle.FUNCTION),
      FlickKey(ring = 2, col = utilCol, label = "→", action = KeyAction.CURSOR_RIGHT, style = KeyStyle.FUNCTION),
      FlickKey(ring = 1, col = utilCol, label = modeLabel, action = KeyAction.SWITCH_MODE, style = KeyStyle.FUNCTION),
      FlickKey(ring = 0, col = utilCol, label = "🌐", action = KeyAction.SWITCH_QWERTY, style = KeyStyle.FUNCTION),
    )

    val actionKeys = listOf(
      FlickKey(ring = 3, col = actCol, label = "⌫", action = KeyAction.BACKSPACE, style = KeyStyle.FUNCTION),
      FlickKey(ring = 2, col = actCol, label = spaceLabel, action = KeyAction.SPACE, style = KeyStyle.FUNCTION),
      FlickKey(ring = 1, col = actCol, label = "記号", action = KeyAction.OPEN_SYMBOLS, style = KeyStyle.FUNCTION),
      FlickKey(ring = 0, col = actCol, label = enterLabel, action = KeyAction.ENTER, style = KeyStyle.ACCENT_ENTER),
    )

    val mainKeys = when (mode) {
      InputMode.KANA -> listOf(
        // Ring 3
        FlickKey(ring = 3, col = c0, label = "あ", center = "あ", left = "い", up = "う", right = "え", down = "お"),
        FlickKey(ring = 3, col = c1, label = "か", center = "か", left = "き", up = "く", right = "け", down = "こ"),
        FlickKey(ring = 3, col = c2, label = "さ", center = "さ", left = "し", up = "す", right = "せ", down = "そ"),
        // Ring 2
        FlickKey(ring = 2, col = c0, label = "た", center = "た", left = "ち", up = "つ", right = "て", down = "と"),
        FlickKey(ring = 2, col = c1, label = "な", center = "な", left = "に", up = "ぬ", right = "ね", down = "の"),
        FlickKey(ring = 2, col = c2, label = "は", center = "は", left = "ひ", up = "ふ", right = "へ", down = "ほ"),
        // Ring 1
        FlickKey(ring = 1, col = c0, label = "ま", center = "ま", left = "み", up = "む", right = "め", down = "も"),
        FlickKey(ring = 1, col = c1, label = "や", center = "や", left = "（", up = "ゆ", right = "）", down = "よ"),
        FlickKey(ring = 1, col = c2, label = "ら", center = "ら", left = "り", up = "る", right = "れ", down = "ろ"),
        // Ring 0
        FlickKey(ring = 0, col = c0, label = "゛゜小", action = KeyAction.DAKUTEN_SMALL),
        FlickKey(ring = 0, col = c1, label = "わ", center = "わ", left = "を", up = "ん", right = "ー", down = "～"),
        FlickKey(ring = 0, col = c2, label = "、。?!", center = "、", left = "。", up = "？", right = "！", down = "・"),
      )

      InputMode.ALPHA -> listOf(
        // Ring 3 (小文字のみに統一し、大文字変換は a/A キーで行う)
        FlickKey(ring = 3, col = c0, label = "@#/", center = "@", left = "#", up = "/", right = "&", down = "_"),
        FlickKey(ring = 3, col = c1, label = "abc", center = "a", left = "b", up = "c"),
        FlickKey(ring = 3, col = c2, label = "def", center = "d", left = "e", up = "f"),
        // Ring 2
        FlickKey(ring = 2, col = c0, label = "ghi", center = "g", left = "h", up = "i"),
        FlickKey(ring = 2, col = c1, label = "jkl", center = "j", left = "k", up = "l"),
        FlickKey(ring = 2, col = c2, label = "mno", center = "m", left = "n", up = "o"),
        // Ring 1
        FlickKey(ring = 1, col = c0, label = "pqrs", center = "p", left = "q", up = "r", right = "s"),
        FlickKey(ring = 1, col = c1, label = "tuv", center = "t", left = "u", up = "v"),
        FlickKey(ring = 1, col = c2, label = "wxyz", center = "w", left = "x", up = "y", right = "z"),
        // Ring 0
        FlickKey(ring = 0, col = c0, label = "a/A", action = KeyAction.TOGGLE_CASE),
        FlickKey(ring = 0, col = c1, label = "'\"()", center = "'", left = "\"", up = "(", right = ")", down = "-"),
        FlickKey(ring = 0, col = c2, label = ".,?!", center = ".", left = ",", up = "?", right = "!", down = ":"),
      )

      InputMode.NUM -> listOf(
        // Ring 3 (Samsung Keyboard 00:11 準拠)
        FlickKey(ring = 3, col = c0, label = "1", subLabel = "/@~-", center = "1", left = "/", up = "@", right = "~", down = "-"),
        FlickKey(ring = 3, col = c1, label = "2", subLabel = "\"'%!", center = "2", left = "\"", up = "'", right = "%", down = "!"),
        FlickKey(ring = 3, col = c2, label = "3", subLabel = "*+・_", center = "3", left = "*", up = "+", right = "・", down = "_"),
        // Ring 2
        FlickKey(ring = 2, col = c0, label = "4", subLabel = "*:&,", center = "4", left = "*", up = ":", right = "&", down = ","),
        FlickKey(ring = 2, col = c1, label = "5", subLabel = "¥₩€$", center = "5", left = "¥", up = "₩", right = "€", down = "$"),
        FlickKey(ring = 2, col = c2, label = "6", subLabel = "<^>=", center = "6", left = "<", up = "^", right = ">", down = "="),
        // Ring 1
        FlickKey(ring = 1, col = c0, label = "7", subLabel = "#♪〒※", center = "7", left = "#", up = "♪", right = "〒", down = "※"),
        FlickKey(ring = 1, col = c1, label = "8", subLabel = "[]()", center = "8", left = "[", up = "]", right = "(", down = ")"),
        FlickKey(ring = 1, col = c2, label = "9", subLabel = "☆◯♡♪", center = "9", left = "☆", up = "◯", right = "♡", down = "♪"),
        // Ring 0
        FlickKey(ring = 0, col = c0, label = "*#", subLabel = "+-=/", center = "*", left = "#", up = "+", right = "-", down = "/"),
        FlickKey(ring = 0, col = c1, label = "0", subLabel = "〜…ー", center = "0", left = "00", up = "〜", right = "…", down = "ー"),
        FlickKey(ring = 0, col = c2, label = ".", subLabel = ",?!:", center = ".", left = ",", up = "?", right = "!", down = ":"),
      )
    }

    return utilKeys + mainKeys + actionKeys
  }

  private val dakutenSmallCycle: Map<Char, Char> = mapOf(
    'あ' to 'ぁ', 'ぁ' to 'あ',
    'い' to 'ぃ', 'ぃ' to 'い',
    'う' to 'ぅ', 'ぅ' to 'ヴ', 'ヴ' to 'う',
    'え' to 'ぇ', 'ぇ' to 'え',
    'お' to 'ぉ', 'ぉ' to 'お',
    'か' to 'が', 'が' to 'か',
    'き' to 'ぎ', 'ぎ' to 'き',
    'く' to 'ぐ', 'ぐ' to 'く',
    'け' to 'げ', 'げ' to 'け',
    'こ' to 'ご', 'ご' to 'こ',
    'さ' to 'ざ', 'ざ' to 'さ',
    'し' to 'じ', 'じ' to 'し',
    'す' to 'ず', 'ず' to 'す',
    'せ' to 'ぜ', 'ぜ' to 'せ',
    'そ' to 'ぞ', 'ぞ' to 'そ',
    'た' to 'だ', 'だ' to 'た',
    'ち' to 'ぢ', 'ぢ' to 'ち',
    'つ' to 'っ', 'っ' to 'づ', 'づ' to 'つ',
    'て' to 'で', 'で' to 'て',
    'と' to 'ど', 'ど' to 'と',
    'は' to 'ば', 'ば' to 'ぱ', 'ぱ' to 'は',
    'ひ' to 'び', 'び' to 'ぴ', 'ぴ' to 'ひ',
    'ふ' to 'ぶ', 'ぶ' to 'ぷ', 'ぷ' to 'ふ',
    'へ' to 'べ', 'べ' to 'ぺ', 'ぺ' to 'へ',
    'ほ' to 'ぼ', 'ぼ' to 'ぽ', 'ぽ' to 'ほ',
    'や' to 'ゃ', 'ゃ' to 'や',
    'ゆ' to 'ゅ', 'ゅ' to 'ゆ',
    'よ' to 'ょ', 'ょ' to 'よ',
    'わ' to 'ゎ', 'ゎ' to 'わ',
  )

  fun toggleDakutenOrSmall(ch: Char): Char? = dakutenSmallCycle[ch]

  fun toggleAsciiCase(ch: Char): Char? = when {
    ch in 'a'..'z' -> ch.uppercaseChar()
    ch in 'A'..'Z' -> ch.lowercaseChar()
    else -> null
  }
}
