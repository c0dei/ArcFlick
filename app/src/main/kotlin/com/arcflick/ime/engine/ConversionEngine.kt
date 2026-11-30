package com.arcflick.ime.engine

data class ConversionCandidate(
  val text: String,
  val id: Int? = null,
  val annotation: String? = null,
)

/**
 * かな漢字変換エンジンの共通インターフェース。
 * Mozc ネイティブエンジン (MozcConversionEngine) とフォールバックエンジンを切り替え可能。
 */
interface ConversionEngine {
  val engineName: String
  fun convert(reading: String): List<ConversionCandidate>
  fun onCommit(reading: String, candidate: ConversionCandidate) {}
  fun setLearningEnabled(enabled: Boolean) {}
  fun removeLearningCandidate(reading: String, candidateText: String) {}
  fun clearLearningHistory() {}
  fun reset() {}
  fun close() {}
}

/**
 * Mozc ネイティブ組み込み前のフォールバックエンジン。
 */
class FallbackConversionEngine : ConversionEngine {
  override val engineName: String = "Fallback"

  override fun convert(reading: String): List<ConversionCandidate> {
    if (reading.isEmpty()) return emptyList()
    val candidates = linkedSetOf<String>()
    candidates.add(reading)

    val katakana = toKatakana(reading)
    if (katakana != reading) {
      candidates.add(katakana)
    }

    return candidates.map { ConversionCandidate(text = it) }
  }

  private fun toKatakana(src: String): String {
    val sb = StringBuilder(src.length)
    for (ch in src) {
      if (ch in '\u3041'..'\u3096') {
        sb.append((ch.code + 0x60).toChar())
      } else {
        sb.append(ch)
      }
    }
    return sb.toString()
  }
}
