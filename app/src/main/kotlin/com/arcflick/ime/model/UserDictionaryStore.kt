package com.arcflick.ime.model

import android.content.Context
import com.arcflick.ime.engine.ConversionCandidate
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class UserDictEntry(
  val reading: String,
  val word: String,
)

data class SnippetEntry(
  val id: String,
  val label: String,
  val text: String,
)

/**
 * 完全オフラインのユーザー辞書 ＆ 定型文（スニペット）ストア。
 * SharedPreferences にローカル保存され、外部送信・クラウドバックアップは行わない。
 */
object UserDictionaryStore {

  private const val PREFS_NAME = "arcflick_user_dict"
  private const val KEY_DICT = "user_dict_entries"
  private const val KEY_SNIPPETS = "snippet_entries"

  private fun prefs(context: Context) =
    context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  /* ---------- ユーザー辞書 ---------- */

  fun getDictEntries(context: Context): List<UserDictEntry> {
    val raw = prefs(context).getString(KEY_DICT, null) ?: return emptyList()
    return runCatching {
      val arr = JSONArray(raw)
      buildList {
        for (i in 0 until arr.length()) {
          val o = arr.optJSONObject(i) ?: continue
          val r = o.optString("r", "").trim()
          val w = o.optString("w", "").trim()
          if (r.isNotEmpty() && w.isNotEmpty()) {
            add(UserDictEntry(reading = r, word = w))
          }
        }
      }
    }.getOrDefault(emptyList())
  }

  fun addDictEntry(context: Context, reading: String, word: String): Boolean {
    val r = reading.trim()
    val w = word.trim()
    if (r.isEmpty() || w.isEmpty()) return false
    val list = getDictEntries(context).toMutableList()
    list.removeAll { it.reading == r && it.word == w }
    list.add(0, UserDictEntry(r, w))
    saveDictEntries(context, list)
    return true
  }

  fun removeDictEntry(context: Context, reading: String, word: String) {
    val list = getDictEntries(context).toMutableList()
    if (list.removeAll { it.reading == reading && it.word == word }) {
      saveDictEntries(context, list)
    }
  }

  fun lookupCandidates(context: Context, reading: String): List<ConversionCandidate> {
    if (reading.isEmpty()) return emptyList()
    val entries = getDictEntries(context)
    if (entries.isEmpty()) return emptyList()
    val exact = entries.filter { it.reading == reading }
    val prefix = if (reading.length >= 2) {
      entries.filter { it.reading != reading && it.reading.startsWith(reading) }
    } else {
      emptyList()
    }
    return (exact + prefix)
      .distinctBy { it.word }
      .map { ConversionCandidate(text = it.word, annotation = "辞書") }
  }

  private fun saveDictEntries(context: Context, list: List<UserDictEntry>) {
    val arr = JSONArray()
    for (e in list) {
      arr.put(
        JSONObject().apply {
          put("r", e.reading)
          put("w", e.word)
        },
      )
    }
    prefs(context).edit().putString(KEY_DICT, arr.toString()).apply()
  }

  /* ---------- 定型文（スニペット） ---------- */

  fun getSnippets(context: Context): List<SnippetEntry> {
    val raw = prefs(context).getString(KEY_SNIPPETS, null) ?: return emptyList()
    return runCatching {
      val arr = JSONArray(raw)
      buildList {
        for (i in 0 until arr.length()) {
          val o = arr.optJSONObject(i) ?: continue
          val id = o.optString("id", "")
          val label = o.optString("label", "")
          val text = o.optString("text", "")
          if (text.isNotEmpty()) {
            add(
              SnippetEntry(
                id = id.ifEmpty { UUID.randomUUID().toString() },
                label = label.ifBlank { text.take(12) },
                text = text,
              ),
            )
          }
        }
      }
    }.getOrDefault(emptyList())
  }

  fun addSnippet(context: Context, label: String, text: String): Boolean {
    val t = text.trim()
    if (t.isEmpty()) return false
    val l = label.trim().ifEmpty { t.replace('\n', ' ').take(14) }
    val list = getSnippets(context).toMutableList()
    list.removeAll { it.text == t }
    list.add(0, SnippetEntry(id = UUID.randomUUID().toString(), label = l, text = t))
    saveSnippets(context, list)
    return true
  }

  fun removeSnippet(context: Context, id: String) {
    val list = getSnippets(context).toMutableList()
    if (list.removeAll { it.id == id }) {
      saveSnippets(context, list)
    }
  }

  private fun saveSnippets(context: Context, list: List<SnippetEntry>) {
    val arr = JSONArray()
    for (s in list) {
      arr.put(
        JSONObject().apply {
          put("id", s.id)
          put("label", s.label)
          put("text", s.text)
        },
      )
    }
    prefs(context).edit().putString(KEY_SNIPPETS, arr.toString()).apply()
  }
}
