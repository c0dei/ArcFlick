package com.arcflick.ime.model

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface

enum class KeyboardFontFamily(val label: String) {
  DEFAULT("システム標準"),
  SANS_SERIF("ゴシック（サンセリフ）"),
  SERIF("明朝（セリフ）"),
  MONOSPACE("等幅（モノスペース）"),
  BOLD("太字（ボールド）"),
  LIGHT("細字（ライト）"),
  CONDENSED("長体（コンデンス）");

  fun resolveTypeface(): Typeface = when (this) {
    DEFAULT -> Typeface.DEFAULT
    SANS_SERIF -> Typeface.SANS_SERIF
    SERIF -> Typeface.SERIF
    MONOSPACE -> Typeface.MONOSPACE
    BOLD -> Typeface.DEFAULT_BOLD
    LIGHT -> Typeface.create("sans-serif-light", Typeface.NORMAL)
    CONDENSED -> Typeface.create("sans-serif-condensed", Typeface.NORMAL)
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
  val fontFamily: KeyboardFontFamily = KeyboardFontFamily.DEFAULT,
  val enableAnimations: Boolean = true,
  val enableLearning: Boolean = true,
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
    private const val KEY_ANIMATIONS = "enable_animations"
    private const val KEY_LEARNING = "enable_learning"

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
      return ArcConfig(
        isRightHanded = p.getBoolean(KEY_RIGHT_HANDED, d.isRightHanded),
        columnTiltDeg = p.getFloat(KEY_COLUMN_TILT, d.columnTiltDeg),
        keyWidthDp = p.getFloat(KEY_WIDTH, d.keyWidthDp),
        keyHeightDp = p.getFloat(KEY_HEIGHT, d.keyHeightDp),
        keyGapDp = p.getFloat(KEY_GAP, d.keyGapDp),
        horizontalMarginDp = p.getFloat(KEY_H_MARGIN, d.horizontalMarginDp),
        bottomMarginDp = p.getFloat(KEY_B_MARGIN, d.bottomMarginDp),
        flatFullWidth = p.getBoolean(KEY_FLAT_FULL_WIDTH, d.flatFullWidth),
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
        enableAnimations = p.getBoolean(KEY_ANIMATIONS, d.enableAnimations),
        enableLearning = p.getBoolean(KEY_LEARNING, d.enableLearning),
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
        .putBoolean(KEY_ANIMATIONS, config.enableAnimations)
        .putBoolean(KEY_LEARNING, config.enableLearning)
        .apply()
    }
  }
}
