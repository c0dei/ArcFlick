package com.arcflick.ime.engine

import android.content.Context
import android.util.Log
import com.google.android.apps.inputmethod.libs.mozc.session.MozcJni
import java.io.File

/**
 * google/mozc ネイティブライブラリ (libmozc.so + assets/mozc.data) を使うかな漢字変換エンジン。
 * 学習 ON 時は Mozc 内部履歴 + ローカル頻度学習ストアを併用し、OFF 時はシークレットモードで学習を無効化する。
 */
class MozcConversionEngine(context: Context) : ConversionEngine {

  private val fallback = FallbackConversionEngine()
  private val learningStore = UserLearningStore(context)
  private var sessionId: Long = 0L
  private var ready: Boolean = false
  private var dataVersion: String = ""
  private var learningEnabled: Boolean = true

  override val engineName: String
    get() = if (ready) "Mozc ($dataVersion)" else fallback.engineName

  init {
    ready = initMozc(context.applicationContext)
  }

  private fun initMozc(appContext: Context): Boolean {
    if (!MozcJni.loadLibrary()) {
      Log.w(TAG, "libmozc.so not found; falling back to FallbackConversionEngine")
      return false
    }

    val dataFile = ensureMozcDataExtracted(appContext)
    if (dataFile == null) {
      Log.w(TAG, "assets/mozc.data not found; falling back to FallbackConversionEngine")
      return false
    }

    val profileDir = File(appContext.filesDir, "mozc_profile").apply { mkdirs() }
    val loaded = MozcJni.onPostLoad(profileDir.absolutePath, dataFile.absolutePath)
    if (!loaded) {
      Log.e(TAG, "MozcJni.onPostLoad failed")
      return false
    }

    dataVersion = MozcJni.getDataVersion().ifEmpty { "OSS" }

    val createOut = MozcWireCodec.decodeCommandOutput(
      MozcJni.evalCommand(MozcWireCodec.encodeCreateSession()),
    )
    if (createOut.sessionId == 0L) {
      Log.e(TAG, "Failed to create Mozc session")
      return false
    }

    sessionId = createOut.sessionId
    MozcJni.evalCommand(MozcWireCodec.encodeSetMobileRequest(sessionId, incognitoMode = !learningEnabled))
    Log.i(TAG, "Mozc initialized: sessionId=$sessionId, dataVersion=$dataVersion")
    return true
  }

  private fun ensureMozcDataExtracted(appContext: Context): File? {
    val assetList = try {
      appContext.assets.list("")?.toSet().orEmpty()
    } catch (_: Exception) {
      emptySet()
    }
    if (MOZC_DATA_FILENAME !in assetList) return null

    val outFile = File(appContext.filesDir, MOZC_DATA_FILENAME)
    val expectedSize = try {
      appContext.assets.openFd(MOZC_DATA_FILENAME).use { it.length }
    } catch (_: Exception) {
      -1L
    }

    if (outFile.exists() && outFile.length() > 0L && (expectedSize < 0L || outFile.length() == expectedSize)) {
      return outFile
    }

    val tmpFile = File(appContext.filesDir, "$MOZC_DATA_FILENAME.tmp")
    return try {
      appContext.assets.open(MOZC_DATA_FILENAME).use { input ->
        tmpFile.outputStream().use { output ->
          input.copyTo(output, bufferSize = 64 * 1024)
        }
      }
      if (outFile.exists()) outFile.delete()
      tmpFile.renameTo(outFile)
      outFile
    } catch (e: Exception) {
      Log.e(TAG, "Failed to extract $MOZC_DATA_FILENAME", e)
      tmpFile.delete()
      null
    }
  }

  @Synchronized
  override fun setLearningEnabled(enabled: Boolean) {
    if (learningEnabled == enabled) return
    learningEnabled = enabled
    if (ready && sessionId != 0L) {
      try {
        MozcJni.evalCommand(MozcWireCodec.encodeSetMobileRequest(sessionId, incognitoMode = !enabled))
      } catch (e: Exception) {
        Log.e(TAG, "Failed to update learning mode", e)
      }
    }
  }

  @Synchronized
  override fun removeLearningCandidate(reading: String, candidateText: String) {
    learningStore.remove(reading, candidateText)
  }

  @Synchronized
  override fun clearLearningHistory() {
    learningStore.clear()
    if (ready && sessionId != 0L) {
      try {
        MozcJni.evalCommand(MozcWireCodec.encodeSimpleCommand(MozcWireCodec.CMD_CLEAR_USER_HISTORY, sessionId))
        MozcJni.evalCommand(MozcWireCodec.encodeSimpleCommand(MozcWireCodec.CMD_CLEAR_USER_PREDICTION, sessionId))
        MozcJni.evalCommand(MozcWireCodec.encodeSimpleCommand(MozcWireCodec.CMD_SYNC_DATA, sessionId))
      } catch (e: Exception) {
        Log.e(TAG, "Failed to clear Mozc user history", e)
      }
    }
  }

  @Synchronized
  override fun convert(reading: String): List<ConversionCandidate> {
    if (!ready || sessionId == 0L) {
      val base = fallback.convert(reading)
      return if (learningEnabled) learningStore.boostCandidates(reading, base) else base
    }
    if (reading.isEmpty()) {
      MozcJni.evalCommand(MozcWireCodec.encodeSessionCommand(sessionId, MozcWireCodec.SESSION_REVERT))
      return emptyList()
    }

    return try {
      val resp = MozcJni.evalCommand(MozcWireCodec.encodeUpdateComposition(sessionId, reading))
      val output = MozcWireCodec.decodeCommandOutput(resp)
      val base = if (output.candidates.isEmpty()) {
        fallback.convert(reading)
      } else {
        output.candidates.map { c ->
          ConversionCandidate(text = c.value, id = c.id)
        }
      }
      if (learningEnabled) learningStore.boostCandidates(reading, base) else base
    } catch (e: Exception) {
      Log.e(TAG, "Mozc convert error", e)
      fallback.convert(reading)
    }
  }

  @Synchronized
  override fun onCommit(reading: String, candidate: ConversionCandidate) {
    if (learningEnabled && reading.isNotEmpty() && candidate.text.isNotEmpty()) {
      learningStore.record(reading, candidate.text)
    }
    if (!ready || sessionId == 0L) return
    try {
      val cmd = if (candidate.id != null) {
        MozcWireCodec.encodeSubmitCandidate(sessionId, candidate.id)
      } else {
        MozcWireCodec.encodeSessionCommand(sessionId, MozcWireCodec.SESSION_SUBMIT)
      }
      MozcJni.evalCommand(cmd)
      if (learningEnabled) {
        MozcJni.evalCommand(MozcWireCodec.encodeSimpleCommand(MozcWireCodec.CMD_SYNC_DATA, sessionId))
      }
    } catch (e: Exception) {
      Log.e(TAG, "Mozc onCommit error", e)
    }
  }

  @Synchronized
  override fun reset() {
    if (!ready || sessionId == 0L) return
    try {
      MozcJni.evalCommand(MozcWireCodec.encodeSessionCommand(sessionId, MozcWireCodec.SESSION_RESET_CONTEXT))
    } catch (_: Exception) {
    }
  }

  @Synchronized
  override fun close() {
    if (ready && sessionId != 0L) {
      try {
        if (learningEnabled) {
          MozcJni.evalCommand(MozcWireCodec.encodeSimpleCommand(MozcWireCodec.CMD_SYNC_DATA, sessionId))
        }
        MozcJni.evalCommand(MozcWireCodec.encodeDeleteSession(sessionId))
      } catch (_: Exception) {
      }
      sessionId = 0L
      ready = false
    }
  }

  companion object {
    private const val TAG = "MozcConversionEngine"
    private const val MOZC_DATA_FILENAME = "mozc.data"
  }
}
