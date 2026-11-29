package com.google.android.apps.inputmethod.libs.mozc.session

/**
 * Upstream google/mozc (src/android/jni/mozcjni.cc) と完全に一致する JNI ブリッジクラス。
 * パッケージ名・クラス名・メソッドシグネチャを変更してはならない。
 */
object MozcJni {
  @Volatile
  var isLoaded: Boolean = false
    private set

  @Synchronized
  fun loadLibrary(): Boolean {
    if (isLoaded) return true
    return try {
      System.loadLibrary("mozc")
      isLoaded = initialize()
      isLoaded
    } catch (_: UnsatisfiedLinkError) {
      false
    } catch (_: SecurityException) {
      false
    }
  }

  @JvmStatic
  external fun initialize(): Boolean

  @JvmStatic
  external fun onPostLoad(
    userProfileDirectoryPath: String,
    dataFilePath: String,
  ): Boolean

  @JvmStatic
  external fun evalCommand(command: ByteArray): ByteArray

  @JvmStatic
  external fun getDataVersion(): String
}
