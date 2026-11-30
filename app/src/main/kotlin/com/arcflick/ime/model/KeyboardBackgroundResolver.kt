package com.arcflick.ime.model

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import java.io.File
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 権限不要（Android 標準 Photo Picker / SAF）でキーボード背景画像をアプリ専用領域へ保存・読み込みするリゾルバー。
 * API 28+ では ImageDecoder を使用し、HEIC / HEIF / WebP / EXIF 回転付き画像も確実に読み込む。
 */
object KeyboardBackgroundResolver {
  private const val TAG = "ArcFlickBg"
  private const val CUSTOM_BG_FILENAME = "custom_bg.jpg"
  private const val MAX_DIM_PX = 1280

  private var cachedBitmap: Bitmap? = null
  private var cachedMtime: Long = -1L

  fun backgroundFile(context: Context): File =
    File(context.applicationContext.filesDir, CUSTOM_BG_FILENAME)

  fun hasBackgroundImage(context: Context): Boolean =
    backgroundFile(context).let { it.exists() && it.length() > 0L }

  @Synchronized
  fun loadBitmap(context: Context): Bitmap? {
    val file = backgroundFile(context)
    if (!file.exists() || file.length() <= 0L) {
      cachedBitmap = null
      cachedMtime = -1L
      return null
    }
    val mtime = file.lastModified()
    val cached = cachedBitmap
    if (cached != null && !cached.isRecycled && cachedMtime == mtime) {
      return cached
    }
    return runCatching {
      BitmapFactory.decodeFile(file.absolutePath)?.also {
        cachedBitmap = it
        cachedMtime = mtime
      }
    }.getOrNull()
  }

  @Synchronized
  fun importBackgroundImage(context: Context, uri: Uri): Boolean {
    val appCtx = context.applicationContext
    val dest = backgroundFile(appCtx)
    return try {
      val finalBmp: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(appCtx.contentResolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
          // Bitmap.compress のため必ず SOFTWARE ビットマップとしてデコードする
          decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
          val w = info.size.width
          val h = info.size.height
          val maxSide = max(w, h)
          if (maxSide > MAX_DIM_PX && w > 0 && h > 0) {
            val scale = MAX_DIM_PX.toFloat() / maxSide.toFloat()
            decoder.setTargetSize(
              (w * scale).roundToInt().coerceAtLeast(1),
              (h * scale).roundToInt().coerceAtLeast(1),
            )
          }
        }
      } else {
        val bytes = appCtx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
          ?: return false
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
        var sample = 1
        val maxSide = max(bounds.outWidth, bounds.outHeight)
        while (maxSide / sample > MAX_DIM_PX * 2) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return false
        if (max(decoded.width, decoded.height) > MAX_DIM_PX) {
          val scale = MAX_DIM_PX.toFloat() / max(decoded.width, decoded.height).toFloat()
          val tw = (decoded.width * scale).roundToInt().coerceAtLeast(1)
          val th = (decoded.height * scale).roundToInt().coerceAtLeast(1)
          Bitmap.createScaledBitmap(decoded, tw, th, true).also {
            if (it !== decoded) decoded.recycle()
          }
        } else {
          decoded
        }
      }

      val tmp = File(appCtx.cacheDir, "import_bg_tmp.jpg")
      val compressed = tmp.outputStream().use { out ->
        finalBmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
      }
      if (!compressed || tmp.length() <= 0L) {
        tmp.delete()
        return false
      }
      tmp.copyTo(dest, overwrite = true)
      tmp.delete()

      cachedBitmap = finalBmp
      cachedMtime = dest.lastModified()
      true
    } catch (e: Exception) {
      Log.e(TAG, "Failed to import background image from $uri", e)
      false
    }
  }

  @Synchronized
  fun clearBackgroundImage(context: Context) {
    backgroundFile(context).delete()
    cachedBitmap = null
    cachedMtime = -1L
  }
}
