package com.arcflick.ime.model

import android.content.ClipboardManager
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ClipboardItem(
  val text: String,
  val pinned: Boolean = false,
  val timestamp: Long = System.currentTimeMillis(),
)

/**
 * 完全オフラインのローカルクリップボード履歴管理。
 * 最大 25 件（ピン留め優先）を SharedPreferences に保持する。
 */
class ClipboardHistoryManager(context: Context) {

  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val clipboard = appContext.getSystemService(ClipboardManager::class.java)

  private val items = mutableListOf<ClipboardItem>()
  var onChanged: (() -> Unit)? = null
  /** false の間（シークレットモード等）は新規クリップボード記録を停止する。 */
  var captureEnabled: Boolean = true

  private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
    captureCurrentClipboard()
  }

  init {
    load()
  }

  fun startListening() {
    captureCurrentClipboard()
    try {
      clipboard?.addPrimaryClipChangedListener(clipListener)
    } catch (_: Exception) {
    }
  }

  fun stopListening() {
    try {
      clipboard?.removePrimaryClipChangedListener(clipListener)
    } catch (_: Exception) {
    }
  }

  fun captureCurrentClipboard() {
    if (!captureEnabled) return
    val clip = try {
      clipboard?.primaryClip
    } catch (_: Exception) {
      null
    } ?: return
    if (clip.itemCount <= 0) return
    val text = clip.getItemAt(0)?.coerceToText(appContext)?.toString()?.trim().orEmpty()
    if (text.isEmpty()) return
    addText(text)
  }

  fun getItems(): List<ClipboardItem> = items.toList()

  fun addText(text: String) {
    val existingIdx = items.indexOfFirst { it.text == text }
    val wasPinned = if (existingIdx >= 0) items[existingIdx].pinned else false
    if (existingIdx >= 0) {
      items.removeAt(existingIdx)
    }
    items.add(0, ClipboardItem(text = text, pinned = wasPinned, timestamp = System.currentTimeMillis()))
    sortAndTrim()
    save()
    onChanged?.invoke()
  }

  fun togglePin(text: String) {
    val idx = items.indexOfFirst { it.text == text }
    if (idx < 0) return
    val item = items[idx]
    items[idx] = item.copy(pinned = !item.pinned)
    sortAndTrim()
    save()
    onChanged?.invoke()
  }

  fun remove(text: String) {
    if (items.removeAll { it.text == text }) {
      save()
      onChanged?.invoke()
    }
  }

  fun clearUnpinned() {
    if (items.removeAll { !it.pinned }) {
      save()
      onChanged?.invoke()
    }
  }

  private fun sortAndTrim() {
    val pinned = items.filter { it.pinned }
    val unpinned = items.filter { !it.pinned }
    items.clear()
    items.addAll(pinned)
    val remainingSlots = (MAX_ITEMS - pinned.size).coerceAtLeast(0)
    items.addAll(unpinned.take(remainingSlots))
  }

  private fun load() {
    items.clear()
    val raw = prefs.getString(KEY_ITEMS, null) ?: return
    try {
      val arr = JSONArray(raw)
      for (i in 0 until arr.length()) {
        val obj = arr.getJSONObject(i)
        val text = obj.optString("text", "")
        if (text.isNotEmpty()) {
          items.add(
            ClipboardItem(
              text = text,
              pinned = obj.optBoolean("pinned", false),
              timestamp = obj.optLong("ts", 0L),
            ),
          )
        }
      }
    } catch (_: Exception) {
    }
  }

  private fun save() {
    val arr = JSONArray()
    for (item in items) {
      arr.put(
        JSONObject().apply {
          put("text", item.text)
          put("pinned", item.pinned)
          put("ts", item.timestamp)
        },
      )
    }
    prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
  }

  companion object {
    private const val PREFS_NAME = "arcflick_clipboard"
    private const val KEY_ITEMS = "items"
    private const val MAX_ITEMS = 25
  }
}
