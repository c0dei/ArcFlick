package com.arcflick.ime.model

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

enum class KeyboardFontFamily(val label: String, val assetPath: String?) {
  SYSTEM("システム標準", null),
  M_PLUS_ROUNDED("M PLUS Rounded 1c", "fonts/MPLUSRounded1c-Regular.ttf"),
  BIZ_UDPGOTHIC("BIZ UDPGothic", "fonts/BIZUDPGothic-Regular.ttf"),
  ZEN_KAKU_GOTHIC("Zen Kaku Gothic New", "fonts/ZenKakuGothicNew-Regular.ttf"),
  SHIPPORI_MINCHO("Shippori Mincho", "fonts/ShipporiMincho-Regular.ttf"),
  DOT_GOTHIC("DotGothic16", "fonts/DotGothic16-Regular.ttf"),
  CUSTOM("カスタムフォント", null);
}

object KeyboardFontResolver {
  private const val CUSTOM_FONT_FILENAME = "custom_font.ttf"
  private val assetCache = mutableMapOf<String, Typeface>()
  private var customCache: Typeface? = null
  private var customCacheMtime: Long = -1L

  fun customFontFile(context: Context): File =
    File(context.applicationContext.filesDir, CUSTOM_FONT_FILENAME)

  fun hasCustomFont(context: Context): Boolean = customFontFile(context).let { it.exists() && it.length() > 0L }

  @Synchronized
  fun resolve(context: Context, family: KeyboardFontFamily): Typeface {
    if (family == KeyboardFontFamily.SYSTEM) return Typeface.DEFAULT
    if (family == KeyboardFontFamily.CUSTOM) {
      val file = customFontFile(context)
      if (!file.exists() || file.length() <= 0L) return Typeface.DEFAULT
      val mtime = file.lastModified()
      val cached = customCache
      if (cached != null && customCacheMtime == mtime) return cached
      return runCatching {
        Typeface.createFromFile(file).also {
          customCache = it
          customCacheMtime = mtime
        }
      }.getOrDefault(Typeface.DEFAULT)
    }
    val path = family.assetPath ?: return Typeface.DEFAULT
    assetCache[path]?.let { return it }
    return runCatching {
      Typeface.createFromAsset(context.applicationContext.assets, path).also {
        assetCache[path] = it
      }
    }.getOrDefault(Typeface.DEFAULT)
  }

  /**
   * 端末から選択した .ttf / .otf ファイルをアプリ専用領域へコピーし、検証できた場合ファイル名を返す。
   */
  @Synchronized
  fun importCustomFont(context: Context, uri: Uri): String? {
    val appCtx = context.applicationContext
    val tempFile = File(appCtx.cacheDir, "import_font_tmp.ttf")
    val destFile = customFontFile(appCtx)
    return runCatching {
      appCtx.contentResolver.openInputStream(uri)?.use { input ->
        tempFile.outputStream().use { output ->
          input.copyTo(output)
        }
      } ?: return null

      // 有効なフォントか事前検証
      val tf = Typeface.createFromFile(tempFile)
      if (tf == null || tf == Typeface.DEFAULT) {
        tempFile.delete()
        return null
      }

      tempFile.copyTo(destFile, overwrite = true)
      tempFile.delete()
      customCache = Typeface.createFromFile(destFile)
      customCacheMtime = destFile.lastModified()

      queryDisplayName(appCtx, uri) ?: "custom_font.ttf"
    }.getOrNull()
  }

  private fun queryDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
      }
    }.getOrNull()
  }
}

enum class CandidatePosition(val label: String) {
  TOP("上部バーのみ"),
  SIDE("横の空きスペースのみ"),
  BOTH("上部＋横の両方"),
}

enum class FlickPreviewStyle(val label: String) {
  SIMPLE("シンプル（1文字）"),
  FIVE_WAY_ROUND("5方向（丸型）"),
  FIVE_WAY_SQUARE("5方向（四角型）"),
}

enum class HapticStrength(val label: String) {
  OFF("オフ"),
  LIGHT("弱め"),
  MEDIUM("標準"),
  STRONG("強め"),
}

enum class LandscapeLayoutMode(val label: String) {
  FOLLOW_PORTRAIT("縦画面と同じ"),
  FLAT_FULL("横画面はフラット全幅"),
  QWERTY("横画面は自動で QWERTY"),
}

enum class ArcPreset(
  val label: String,
  val columnTiltDeg: Float,
  val keyWidthDp: Float,
  val keyHeightDp: Float,
  val keyGapDp: Float,
  val horizontalMarginDp: Float,
  val bottomMarginDp: Float,
  val flatFullWidth: Boolean = false,
) {
  STANDARD(
    label = "標準",
    columnTiltDeg = 3.0f,
    keyWidthDp = 58f,
    keyHeightDp = 54f,
    keyGapDp = 6f,
    horizontalMarginDp = 10f,
    bottomMarginDp = 14f,
  ),
  COMPACT(
    label = "コンパクト",
    columnTiltDeg = 3.5f,
    keyWidthDp = 50f,
    keyHeightDp = 46f,
    keyGapDp = 5f,
    horizontalMarginDp = 12f,
    bottomMarginDp = 14f,
  ),
  LARGE(
    label = "大きめ",
    columnTiltDeg = 2.5f,
    keyWidthDp = 66f,
    keyHeightDp = 58f,
    keyGapDp = 6f,
    horizontalMarginDp = 6f,
    bottomMarginDp = 14f,
  ),
  FLAT(
    label = "フラット（片手）",
    columnTiltDeg = 0.0f,
    keyWidthDp = 60f,
    keyHeightDp = 54f,
    keyGapDp = 6f,
    horizontalMarginDp = 8f,
    bottomMarginDp = 14f,
    flatFullWidth = false,
  ),
  FLAT_FULL(
    label = "フラット（全幅）",
    columnTiltDeg = 0.0f,
    keyWidthDp = 76f,
    keyHeightDp = 54f,
    keyGapDp = 5f,
    horizontalMarginDp = 6f,
    bottomMarginDp = 14f,
    flatFullWidth = true,
  ),
}

/**
 * 扇形キーボードのレイアウトおよびフリック判定パラメータ。
 */
data class ArcConfig(
  val isRightHanded: Boolean = true,
  val columnTiltDeg: Float = ArcPreset.STANDARD.columnTiltDeg,
  val keyWidthDp: Float = ArcPreset.STANDARD.keyWidthDp,
  val keyHeightDp: Float = ArcPreset.STANDARD.keyHeightDp,
  val keyGapDp: Float = ArcPreset.STANDARD.keyGapDp,
  val horizontalMarginDp: Float = ArcPreset.STANDARD.horizontalMarginDp,
  val bottomMarginDp: Float = ArcPreset.STANDARD.bottomMarginDp,
  val flatFullWidth: Boolean = false,
  /** QWERTY キーボードの U 字カーブ角度（0〜24°、0 = フラット）。 */
  val qwertyCurveDeg: Float = 12f,
  /** 横画面時に QWERTY キーボードを左右分割して表示するかどうか。 */
  val qwertyLandscapeSplit: Boolean = true,
  /** 横画面で左右分割したときの中央スペース幅（画面幅の 10〜36%）。 */
  val qwertySplitGapPercent: Int = 22,
  val flickThresholdDp: Float = 18f,
  /** キー上端からプレビュー下端までの余白（dp）。全段で均一に適用される。 */
  val flickPreviewOffsetDp: Float = 8f,
  val alignFlickToArc: Boolean = true,
  val rotatePreviewWithArc: Boolean = false,
  val showThumbGuide: Boolean = false,
  val candidatePosition: CandidatePosition = CandidatePosition.TOP,
  val candidateBarRows: Int = 1,
  val flickPreviewStyle: FlickPreviewStyle = FlickPreviewStyle.SIMPLE,
  val themePreset: KeyboardThemePreset = KeyboardThemePreset.SYSTEM,
  /** キーの背景不透明度（20〜100%）。全レイアウト（扇形・フラット・QWERTY）に適用される。 */
  val keyOpacityPercent: Int = 100,
  /** キー・候補・プレビューの文字サイズ倍率（70〜140%）。 */
  val fontScalePercent: Int = 100,
  /** キー・候補・プレビューのフォント種類。 */
  val fontFamily: KeyboardFontFamily = KeyboardFontFamily.SYSTEM,
  /** カスタムフォントの表示ファイル名。 */
  val customFontName: String = "",
  /** カスタムフォント再読み込みトリガ用カウンタ。 */
  val customFontSeq: Long = 0L,
  val enableAnimations: Boolean = true,
  val enableLearning: Boolean = true,
  /** トグル入力（同じキー連続タップで文字切替）。OFF = フリック専用（連続タップで同文字を高速入力）。 */
  val enableToggleInput: Boolean = false,
  /** スペースキーを左右になぞってカーソル移動する機能。 */
  val enableSpaceCursorMove: Boolean = true,
  /** ⌫ キーを左スワイプして単語・文節を一括選択削除する機能。 */
  val enableSwipeDelete: Boolean = true,
  /** キー押下時のバイブレーション強度（権限不要の HapticFeedback）。 */
  val hapticStrength: HapticStrength = HapticStrength.MEDIUM,
  /** フリック方向が切り替わったときの振動フィードバック。 */
  val enableFlickHaptic: Boolean = true,
  /** キー操作音（システム音量に連動）。 */
  val enableKeySound: Boolean = false,
  /** キー操作音の音量倍率（10〜100%、システム音量に掛けて適用）。 */
  val keySoundVolumePercent: Int = 50,
  /** 横画面時のレイアウト自動切替モード。 */
  val landscapeLayoutMode: LandscapeLayoutMode = LandscapeLayoutMode.FOLLOW_PORTRAIT,
  /** カスタム背景画像を表示するかどうか。 */
  val enableBackgroundImage: Boolean = false,
  /** 背景画像の暗さオーバーレイ（0〜85%）。 */
  val backgroundDimPercent: Int = 45,
  /** 背景画像のぼかし強度（0〜24）。 */
  val backgroundBlurRadius: Int = 0,
  /** 背景画像再読み込みトリガ用カウンタ。 */
  val customBgSeq: Long = 0L,
) {
  fun applyPreset(preset: ArcPreset): ArcConfig = copy(
    columnTiltDeg = preset.columnTiltDeg,
    keyWidthDp = preset.keyWidthDp,
    keyHeightDp = preset.keyHeightDp,
    keyGapDp = preset.keyGapDp,
    horizontalMarginDp = preset.horizontalMarginDp,
    bottomMarginDp = preset.bottomMarginDp,
    flatFullWidth = preset.flatFullWidth,
  )

  companion object {
    const val PREFS_NAME = "arcflick_prefs_v3"

    private const val KEY_RIGHT_HANDED = "is_right_handed"
    private const val KEY_COLUMN_TILT = "column_tilt_deg"
    private const val KEY_WIDTH = "key_width_dp"
    private const val KEY_HEIGHT = "key_height_dp"
    private const val KEY_GAP = "key_gap_dp"
    private const val KEY_H_MARGIN = "horizontal_margin_dp"
    private const val KEY_B_MARGIN = "bottom_margin_dp"
    private const val KEY_FLAT_FULL_WIDTH = "flat_full_width"
    private const val KEY_QWERTY_CURVE_DEG = "qwerty_curve_deg"
    private const val KEY_QWERTY_LANDSCAPE_SPLIT = "qwerty_landscape_split"
    private const val KEY_QWERTY_SPLIT_GAP_PERCENT = "qwerty_split_gap_percent"
    private const val KEY_FLICK_THRESHOLD = "flick_threshold_dp"
    private const val KEY_PREVIEW_OFFSET = "flick_preview_clearance_dp"
    private const val KEY_ALIGN_FLICK = "align_flick_to_arc"
    private const val KEY_ROTATE_PREVIEW = "rotate_preview_with_arc"
    private const val KEY_SHOW_GUIDE = "show_thumb_guide"
    private const val KEY_CANDIDATE_POS = "candidate_position"
    private const val KEY_CANDIDATE_ROWS = "candidate_bar_rows"
    private const val KEY_PREVIEW_STYLE = "flick_preview_style"
    private const val KEY_THEME_PRESET = "theme_preset"
    private const val KEY_OPACITY_PERCENT = "key_opacity_percent"
    private const val KEY_FONT_SCALE_PERCENT = "font_scale_percent"
    private const val KEY_FONT_FAMILY = "font_family"
    private const val KEY_CUSTOM_FONT_NAME = "custom_font_name"
    private const val KEY_CUSTOM_FONT_SEQ = "custom_font_seq"
    private const val KEY_ANIMATIONS = "enable_animations"
    private const val KEY_LEARNING = "enable_learning"
    private const val KEY_TOGGLE_INPUT = "enable_toggle_input"
    private const val KEY_SPACE_CURSOR_MOVE = "enable_space_cursor_move"
    private const val KEY_SWIPE_DELETE = "enable_swipe_delete"
    private const val KEY_HAPTIC_STRENGTH = "haptic_strength"
    private const val KEY_FLICK_HAPTIC = "enable_flick_haptic"
    private const val KEY_KEY_SOUND = "enable_key_sound"
    private const val KEY_KEY_SOUND_VOLUME = "key_sound_volume_percent"
    private const val KEY_LANDSCAPE_MODE = "landscape_layout_mode"
    private const val KEY_ENABLE_BG_IMAGE = "enable_background_image"
    private const val KEY_BG_DIM_PERCENT = "background_dim_percent"
    private const val KEY_BG_BLUR_RADIUS = "background_blur_radius"
    private const val KEY_CUSTOM_BG_SEQ = "custom_bg_seq"

    fun prefs(context: Context): SharedPreferences =
      context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(context: Context): ArcConfig {
      val p = prefs(context)
      val d = ArcConfig()
      val posName = p.getString(KEY_CANDIDATE_POS, d.candidatePosition.name)
      val pos = runCatching { CandidatePosition.valueOf(posName ?: d.candidatePosition.name) }
        .getOrDefault(d.candidatePosition)
      val styleName = p.getString(KEY_PREVIEW_STYLE, d.flickPreviewStyle.name)
      val previewStyle = runCatching { FlickPreviewStyle.valueOf(styleName ?: d.flickPreviewStyle.name) }
        .getOrDefault(d.flickPreviewStyle)
      val themeName = p.getString(KEY_THEME_PRESET, d.themePreset.name)
      val themePreset = runCatching { KeyboardThemePreset.valueOf(themeName ?: d.themePreset.name) }
        .getOrDefault(d.themePreset)
      val fontName = p.getString(KEY_FONT_FAMILY, d.fontFamily.name)
      val fontFamily = runCatching { KeyboardFontFamily.valueOf(fontName ?: d.fontFamily.name) }
        .getOrDefault(d.fontFamily)
      val hapticName = p.getString(KEY_HAPTIC_STRENGTH, d.hapticStrength.name)
      val hapticStrength = runCatching { HapticStrength.valueOf(hapticName ?: d.hapticStrength.name) }
        .getOrDefault(d.hapticStrength)
      val landName = p.getString(KEY_LANDSCAPE_MODE, d.landscapeLayoutMode.name)
      val landscapeMode = runCatching { LandscapeLayoutMode.valueOf(landName ?: d.landscapeLayoutMode.name) }
        .getOrDefault(d.landscapeLayoutMode)
      return ArcConfig(
        isRightHanded = p.getBoolean(KEY_RIGHT_HANDED, d.isRightHanded),
        columnTiltDeg = p.getFloat(KEY_COLUMN_TILT, d.columnTiltDeg),
        keyWidthDp = p.getFloat(KEY_WIDTH, d.keyWidthDp),
        keyHeightDp = p.getFloat(KEY_HEIGHT, d.keyHeightDp),
        keyGapDp = p.getFloat(KEY_GAP, d.keyGapDp),
        horizontalMarginDp = p.getFloat(KEY_H_MARGIN, d.horizontalMarginDp),
        bottomMarginDp = p.getFloat(KEY_B_MARGIN, d.bottomMarginDp),
        flatFullWidth = p.getBoolean(KEY_FLAT_FULL_WIDTH, d.flatFullWidth),
        qwertyCurveDeg = p.getFloat(KEY_QWERTY_CURVE_DEG, d.qwertyCurveDeg).coerceIn(0f, 24f),
        qwertyLandscapeSplit = p.getBoolean(KEY_QWERTY_LANDSCAPE_SPLIT, d.qwertyLandscapeSplit),
        qwertySplitGapPercent = p.getInt(KEY_QWERTY_SPLIT_GAP_PERCENT, d.qwertySplitGapPercent).coerceIn(10, 36),
        flickThresholdDp = p.getFloat(KEY_FLICK_THRESHOLD, d.flickThresholdDp),
        flickPreviewOffsetDp = p.getFloat(KEY_PREVIEW_OFFSET, d.flickPreviewOffsetDp),
        alignFlickToArc = p.getBoolean(KEY_ALIGN_FLICK, d.alignFlickToArc),
        rotatePreviewWithArc = p.getBoolean(KEY_ROTATE_PREVIEW, d.rotatePreviewWithArc),
        showThumbGuide = p.getBoolean(KEY_SHOW_GUIDE, d.showThumbGuide),
        candidatePosition = pos,
        candidateBarRows = p.getInt(KEY_CANDIDATE_ROWS, d.candidateBarRows).coerceIn(1, 2),
        flickPreviewStyle = previewStyle,
        themePreset = themePreset,
        keyOpacityPercent = p.getInt(KEY_OPACITY_PERCENT, d.keyOpacityPercent).coerceIn(20, 100),
        fontScalePercent = p.getInt(KEY_FONT_SCALE_PERCENT, d.fontScalePercent).coerceIn(70, 140),
        fontFamily = fontFamily,
        customFontName = p.getString(KEY_CUSTOM_FONT_NAME, d.customFontName) ?: "",
        customFontSeq = p.getLong(KEY_CUSTOM_FONT_SEQ, d.customFontSeq),
        enableAnimations = p.getBoolean(KEY_ANIMATIONS, d.enableAnimations),
        enableLearning = p.getBoolean(KEY_LEARNING, d.enableLearning),
        enableToggleInput = p.getBoolean(KEY_TOGGLE_INPUT, d.enableToggleInput),
        enableSpaceCursorMove = p.getBoolean(KEY_SPACE_CURSOR_MOVE, d.enableSpaceCursorMove),
        enableSwipeDelete = p.getBoolean(KEY_SWIPE_DELETE, d.enableSwipeDelete),
        hapticStrength = hapticStrength,
        enableFlickHaptic = p.getBoolean(KEY_FLICK_HAPTIC, d.enableFlickHaptic),
        enableKeySound = p.getBoolean(KEY_KEY_SOUND, d.enableKeySound),
        keySoundVolumePercent = p.getInt(KEY_KEY_SOUND_VOLUME, d.keySoundVolumePercent).coerceIn(10, 100),
        landscapeLayoutMode = landscapeMode,
        enableBackgroundImage = p.getBoolean(KEY_ENABLE_BG_IMAGE, d.enableBackgroundImage),
        backgroundDimPercent = p.getInt(KEY_BG_DIM_PERCENT, d.backgroundDimPercent).coerceIn(0, 85),
        backgroundBlurRadius = p.getInt(KEY_BG_BLUR_RADIUS, d.backgroundBlurRadius).coerceIn(0, 24),
        customBgSeq = p.getLong(KEY_CUSTOM_BG_SEQ, d.customBgSeq),
      )
    }

    fun save(context: Context, config: ArcConfig) {
      prefs(context).edit()
        .putBoolean(KEY_RIGHT_HANDED, config.isRightHanded)
        .putFloat(KEY_COLUMN_TILT, config.columnTiltDeg)
        .putFloat(KEY_WIDTH, config.keyWidthDp)
        .putFloat(KEY_HEIGHT, config.keyHeightDp)
        .putFloat(KEY_GAP, config.keyGapDp)
        .putFloat(KEY_H_MARGIN, config.horizontalMarginDp)
        .putFloat(KEY_B_MARGIN, config.bottomMarginDp)
        .putBoolean(KEY_FLAT_FULL_WIDTH, config.flatFullWidth)
        .putFloat(KEY_QWERTY_CURVE_DEG, config.qwertyCurveDeg.coerceIn(0f, 24f))
        .putBoolean(KEY_QWERTY_LANDSCAPE_SPLIT, config.qwertyLandscapeSplit)
        .putInt(KEY_QWERTY_SPLIT_GAP_PERCENT, config.qwertySplitGapPercent.coerceIn(10, 36))
        .putFloat(KEY_FLICK_THRESHOLD, config.flickThresholdDp)
        .putFloat(KEY_PREVIEW_OFFSET, config.flickPreviewOffsetDp)
        .putBoolean(KEY_ALIGN_FLICK, config.alignFlickToArc)
        .putBoolean(KEY_ROTATE_PREVIEW, config.rotatePreviewWithArc)
        .putBoolean(KEY_SHOW_GUIDE, config.showThumbGuide)
        .putString(KEY_CANDIDATE_POS, config.candidatePosition.name)
        .putInt(KEY_CANDIDATE_ROWS, config.candidateBarRows.coerceIn(1, 2))
        .putString(KEY_PREVIEW_STYLE, config.flickPreviewStyle.name)
        .putString(KEY_THEME_PRESET, config.themePreset.name)
        .putInt(KEY_OPACITY_PERCENT, config.keyOpacityPercent.coerceIn(20, 100))
        .putInt(KEY_FONT_SCALE_PERCENT, config.fontScalePercent.coerceIn(70, 140))
        .putString(KEY_FONT_FAMILY, config.fontFamily.name)
        .putString(KEY_CUSTOM_FONT_NAME, config.customFontName)
        .putLong(KEY_CUSTOM_FONT_SEQ, config.customFontSeq)
        .putBoolean(KEY_ANIMATIONS, config.enableAnimations)
        .putBoolean(KEY_LEARNING, config.enableLearning)
        .putBoolean(KEY_TOGGLE_INPUT, config.enableToggleInput)
        .putBoolean(KEY_SPACE_CURSOR_MOVE, config.enableSpaceCursorMove)
        .putBoolean(KEY_SWIPE_DELETE, config.enableSwipeDelete)
        .putString(KEY_HAPTIC_STRENGTH, config.hapticStrength.name)
        .putBoolean(KEY_FLICK_HAPTIC, config.enableFlickHaptic)
        .putBoolean(KEY_KEY_SOUND, config.enableKeySound)
        .putInt(KEY_KEY_SOUND_VOLUME, config.keySoundVolumePercent.coerceIn(10, 100))
        .putString(KEY_LANDSCAPE_MODE, config.landscapeLayoutMode.name)
        .putBoolean(KEY_ENABLE_BG_IMAGE, config.enableBackgroundImage)
        .putInt(KEY_BG_DIM_PERCENT, config.backgroundDimPercent.coerceIn(0, 85))
        .putInt(KEY_BG_BLUR_RADIUS, config.backgroundBlurRadius.coerceIn(0, 24))
        .putLong(KEY_CUSTOM_BG_SEQ, config.customBgSeq)
        .apply()
    }
  }
}
