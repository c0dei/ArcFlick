package com.arcflick.ime.engine

import android.content.Context
import org.json.JSONObject

/**
 * 完全オフラインのローカル変換学習ストア。
 * 読みごとの確定頻度・直近使用時刻を保存し、次回変換時によく使う候補を優先表示する。
 */
class UserLearningStore(context: Context) {

  private data class Entry(
    val text: String,
    var count: Int,
    var lastUsedMs: Long,
  )

  private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val readingMap = linkedMapOf<String, MutableList<Entry>>()

  init {
    load()
  }

  @Synchronized
  fun record(reading: String, committed: String) {
    if (reading.isEmpty() || committed.isEmpty()) return
    val list = readingMap.getOrPut(reading) { mutableListOf() }
    val now = System.currentTimeMillis()
    val existing = list.firstOrNull { it.text == committed }
    if (existing != null) {
      existing.count += 1
      existing.lastUsedMs = now
    } else {
      list.add(Entry(text = committed, count = 1, lastUsedMs = now))
    }
    list.sortWith(compareByDescending<Entry> { it.count }.thenByDescending { it.lastUsedMs })
    if (list.size > MAX_ENTRIES_PER_READING) {
      list.subList(MAX_ENTRIES_PER_READING, list.size).clear()
    }
    // 読みの件数上限管理（LRU）
    if (readingMap.size > MAX_READINGS) {
      val oldestKey = readingMap.keys.firstOrNull()
      if (oldestKey != null && oldestKey != reading) {
        readingMap.remove(oldestKey)
      }
    }
    save()
  }

  @Synchronized
  fun boostCandidates(reading: String, baseCandidates: List<ConversionCandidate>): List<ConversionCandidate> {
    val learned = readingMap[reading] ?: return baseCandidates
    if (learned.isEmpty()) return baseCandidates

    val byText = baseCandidates.associateBy { it.text }
    val result = mutableListOf<ConversionCandidate>()
    val seen = hashSetOf<String>()

    // 学習済み候補を頻度・直近順で先頭に配置
    for (entry in learned) {
      val existing = byText[entry.text]
      result.add(existing ?: ConversionCandidate(text = entry.text))
      seen.add(entry.text)
    }

    // 元の候補から未追加のものを後ろに続ける
    for (cand in baseCandidates) {
      if (seen.add(cand.text)) {
        result.add(cand)
      }
    }
    return result
  }

  @Synchronized
  fun remove(reading: String, text: String): Boolean {
    val list = readingMap[reading] ?: return false
    val removed = list.removeAll { it.text == text }
    if (removed) {
      if (list.isEmpty()) {
        readingMap.remove(reading)
      }
      save()
    }
    return removed
  }

  @Synchronized
  fun clear() {
    readingMap.clear()
    prefs.edit().remove(KEY_DATA).apply()
  }

  private fun load() {
    readingMap.clear()
    val raw = prefs.getString(KEY_DATA, null) ?: return
    try {
      val root = JSONObject(raw)
      val keys = root.keys()
      while (keys.hasNext()) {
        val reading = keys.next()
        val arr = root.optJSONArray(reading) ?: continue
        val entries = mutableListOf<Entry>()
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val text = obj.optString("t", "")
          if (text.isNotEmpty()) {
            entries.add(
              Entry(
                text = text,
                count = obj.optInt("c", 1),
                lastUsedMs = obj.optLong("ts", 0L),
              ),
            )
          }
        }
        if (entries.isNotEmpty()) {
          readingMap[reading] = entries
        }
      }
    } catch (_: Exception) {
    }
  }

  private fun save() {
    val root = JSONObject()
    for ((reading, entries) in readingMap) {
      val arr = org.json.JSONArray()
      for (e in entries) {
        arr.put(
          JSONObject().apply {
            put("t", e.text)
            put("c", e.count)
            put("ts", e.lastUsedMs)
          },
        )
      }
      root.put(reading, arr)
    }
    prefs.edit().putString(KEY_DATA, root.toString()).apply()
  }

  companion object {
    private const val PREFS_NAME = "arcflick_learning"
    private const val KEY_DATA = "reading_history"
    private const val MAX_READINGS = 500
    private const val MAX_ENTRIES_PER_READING = 8
  }
}
