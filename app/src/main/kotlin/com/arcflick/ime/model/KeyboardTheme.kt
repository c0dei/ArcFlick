package com.arcflick.ime.model

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color

enum class KeyboardThemePreset(val label: String) {
  SYSTEM("端末に合わせる"),
  DARK("ダーク"),
  AMOLED("AMOLED 黒"),
  LIGHT("ライト"),
  CATPPUCCIN_MOCHA("Catppuccin Mocha"),
  CATPPUCCIN_LATTE("Catppuccin Latte"),
  TOKYO_NIGHT("Tokyo Night"),
  GITHUB_DARK("GitHub Dark"),
  GITHUB_LIGHT("GitHub Light"),
  NORD("Nord"),
  DRACULA("Dracula"),
  GRUVBOX_DARK("Gruvbox Dark"),
}

/**
 * IME 全体（扇形・QWERTY・候補バー・記号・絵文字・クリップボード・プレビュー）で共有する配色パレット。
 */
data class KeyboardPalette(
  val background: Int,
  val barBackground: Int,
  val surfaceElevated: Int,
  val keyFill: Int,
  val fnKeyFill: Int,
  val enterKeyFill: Int,
  val keyBorder: Int,
  val accent: Int,
  val accentBorder: Int,
  val textPrimary: Int,
  val textSecondary: Int,
  val textMuted: Int,
  val textOnAccent: Int,
  val guideLine: Int,
  val previewPlate: Int,
)

object KeyboardThemes {

  val DARK = KeyboardPalette(
    background = Color.parseColor("#121316"),
    barBackground = Color.parseColor("#181A1F"),
    surfaceElevated = Color.parseColor("#252830"),
    keyFill = Color.parseColor("#2A2D34"),
    fnKeyFill = Color.parseColor("#353942"),
    enterKeyFill = Color.parseColor("#1E3A5F"),
    keyBorder = Color.parseColor("#3F4450"),
    accent = Color.parseColor("#2563EB"),
    accentBorder = Color.parseColor("#60A5FA"),
    textPrimary = Color.parseColor("#F3F4F6"),
    textSecondary = Color.parseColor("#D1D5DB"),
    textMuted = Color.parseColor("#8E96A4"),
    textOnAccent = Color.WHITE,
    guideLine = Color.parseColor("#2E3440"),
    previewPlate = Color.parseColor("#EE141821"),
  )

  val AMOLED = KeyboardPalette(
    background = Color.parseColor("#000000"),
    barBackground = Color.parseColor("#0A0B0E"),
    surfaceElevated = Color.parseColor("#16181F"),
    keyFill = Color.parseColor("#1A1D24"),
    fnKeyFill = Color.parseColor("#232730"),
    enterKeyFill = Color.parseColor("#173054"),
    keyBorder = Color.parseColor("#2E3340"),
    accent = Color.parseColor("#3B82F6"),
    accentBorder = Color.parseColor("#93C5FD"),
    textPrimary = Color.parseColor("#F9FAFB"),
    textSecondary = Color.parseColor("#D1D5DB"),
    textMuted = Color.parseColor("#7C8594"),
    textOnAccent = Color.WHITE,
    guideLine = Color.parseColor("#222630"),
    previewPlate = Color.parseColor("#F2080A0F"),
  )

  val LIGHT = KeyboardPalette(
    background = Color.parseColor("#E7ECF3"),
    barBackground = Color.parseColor("#F3F6FA"),
    surfaceElevated = Color.parseColor("#DCE3EE"),
    keyFill = Color.parseColor("#FFFFFF"),
    fnKeyFill = Color.parseColor("#D5DDE9"),
    enterKeyFill = Color.parseColor("#2563EB"),
    keyBorder = Color.parseColor("#C7D0DF"),
    accent = Color.parseColor("#2563EB"),
    accentBorder = Color.parseColor("#93C5FD"),
    textPrimary = Color.parseColor("#111827"),
    textSecondary = Color.parseColor("#374151"),
    textMuted = Color.parseColor("#6B7280"),
    textOnAccent = Color.WHITE,
    guideLine = Color.parseColor("#CBD5E1"),
    previewPlate = Color.parseColor("#F5FFFFFF"),
  )

  // Catppuccin Mocha (Official: Base #1e1e2e, Mantle #181825, Surface0 #313244, Surface1 #45475a, Text #cdd6f4, Mauve #cba6f7)
  val CATPPUCCIN_MOCHA = KeyboardPalette(
    background = Color.parseColor("#181825"),
    barBackground = Color.parseColor("#1E1E2E"),
    surfaceElevated = Color.parseColor("#313244"),
    keyFill = Color.parseColor("#313244"),
    fnKeyFill = Color.parseColor("#45475A"),
    enterKeyFill = Color.parseColor("#89B4FA"),
    keyBorder = Color.parseColor("#585B70"),
    accent = Color.parseColor("#CBA6F7"),
    accentBorder = Color.parseColor("#F5C2E7"),
    textPrimary = Color.parseColor("#CDD6F4"),
    textSecondary = Color.parseColor("#BAC2DE"),
    textMuted = Color.parseColor("#9399B2"),
    textOnAccent = Color.parseColor("#11111B"),
    guideLine = Color.parseColor("#313244"),
    previewPlate = Color.parseColor("#F21E1E2E"),
  )

  // Catppuccin Latte (Official: Base #eff1f5, Mantle #e6e9ef, Surface0 #ccd0da, Text #4c4f69, Mauve #8839ef, Blue #1e66f5)
  val CATPPUCCIN_LATTE = KeyboardPalette(
    background = Color.parseColor("#E6E9EF"),
    barBackground = Color.parseColor("#EFF1F5"),
    surfaceElevated = Color.parseColor("#DCE0E8"),
    keyFill = Color.parseColor("#FFFFFF"),
    fnKeyFill = Color.parseColor("#CCD0DA"),
    enterKeyFill = Color.parseColor("#1E66F5"),
    keyBorder = Color.parseColor("#BCC0CC"),
    accent = Color.parseColor("#8839EF"),
    accentBorder = Color.parseColor("#CA9EE6"),
    textPrimary = Color.parseColor("#4C4F69"),
    textSecondary = Color.parseColor("#5C5F77"),
    textMuted = Color.parseColor("#7C7F93"),
    textOnAccent = Color.WHITE,
    guideLine = Color.parseColor("#CCD0DA"),
    previewPlate = Color.parseColor("#F5EFF1F5"),
  )

  // Tokyo Night (Official: Bg #1a1b26, Surface #24283b, Highlight #292e42, Fg #a9b1d6, Blue #7aa2f7, Cyan #7dcfff)
  val TOKYO_NIGHT = KeyboardPalette(
    background = Color.parseColor("#16161E"),
    barBackground = Color.parseColor("#1A1B26"),
    surfaceElevated = Color.parseColor("#24283B"),
    keyFill = Color.parseColor("#24283B"),
    fnKeyFill = Color.parseColor("#2F3549"),
    enterKeyFill = Color.parseColor("#3D59A1"),
    keyBorder = Color.parseColor("#414868"),
    accent = Color.parseColor("#7AA2F7"),
    accentBorder = Color.parseColor("#7DCFFF"),
    textPrimary = Color.parseColor("#C0CAF5"),
    textSecondary = Color.parseColor("#A9B1D6"),
    textMuted = Color.parseColor("#565F89"),
    textOnAccent = Color.parseColor("#15161E"),
    guideLine = Color.parseColor("#292E42"),
    previewPlate = Color.parseColor("#F21A1B26"),
  )

  // GitHub Dark (Official Primer Dark Default: Canvas #0d1117, Subtle #161b22, Surface #21262d, Border #30363d, Text #f0f6fc, Accent #2f81f7)
  val GITHUB_DARK = KeyboardPalette(
    background = Color.parseColor("#0D1117"),
    barBackground = Color.parseColor("#161B22"),
    surfaceElevated = Color.parseColor("#21262D"),
    keyFill = Color.parseColor("#21262D"),
    fnKeyFill = Color.parseColor("#2B313B"),
    enterKeyFill = Color.parseColor("#1F6FEB"),
    keyBorder = Color.parseColor("#30363D"),
    accent = Color.parseColor("#2F81F7"),
    accentBorder = Color.parseColor("#58A6FF"),
    textPrimary = Color.parseColor("#F0F6FC"),
    textSecondary = Color.parseColor("#C9D1D9"),
    textMuted = Color.parseColor("#8B949E"),
    textOnAccent = Color.WHITE,
    guideLine = Color.parseColor("#21262D"),
    previewPlate = Color.parseColor("#F2161B22"),
  )

  // GitHub Light (Official Primer Light: Canvas #f6f8fa, Key #ffffff, Fn #eaeef2, Border #d0d7de, Text #1f2328, Accent #0969da)
  val GITHUB_LIGHT = KeyboardPalette(
    background = Color.parseColor("#EAEFF4"),
    barBackground = Color.parseColor("#F6F8FA"),
    surfaceElevated = Color.parseColor("#E2E8F0"),
    keyFill = Color.parseColor("#FFFFFF"),
    fnKeyFill = Color.parseColor("#DCE3EC"),
    enterKeyFill = Color.parseColor("#0969DA"),
    keyBorder = Color.parseColor("#D0D7DE"),
    accent = Color.parseColor("#0969DA"),
    accentBorder = Color.parseColor("#54AEFF"),
    textPrimary = Color.parseColor("#1F2328"),
    textSecondary = Color.parseColor("#424A53"),
    textMuted = Color.parseColor("#656D76"),
    textOnAccent = Color.WHITE,
    guideLine = Color.parseColor("#D0D7DE"),
    previewPlate = Color.parseColor("#F5FFFFFF"),
  )

  // Nord (Official: nord0 #2e3440, nord1 #3b4252, nord2 #434c5e, nord3 #4c566a, nord6 #eceff4, nord8 #88c0d0, nord9 #81a1c1)
  val NORD = KeyboardPalette(
    background = Color.parseColor("#2E3440"),
    barBackground = Color.parseColor("#272C36"),
    surfaceElevated = Color.parseColor("#3B4252"),
    keyFill = Color.parseColor("#3B4252"),
    fnKeyFill = Color.parseColor("#434C5E"),
    enterKeyFill = Color.parseColor("#5E81AC"),
    keyBorder = Color.parseColor("#4C566A"),
    accent = Color.parseColor("#88C0D0"),
    accentBorder = Color.parseColor("#8FBCBB"),
    textPrimary = Color.parseColor("#ECEFF4"),
    textSecondary = Color.parseColor("#D8DEE9"),
    textMuted = Color.parseColor("#81A1C1"),
    textOnAccent = Color.parseColor("#2E3440"),
    guideLine = Color.parseColor("#3B4252"),
    previewPlate = Color.parseColor("#F22E3440"),
  )

  // Dracula (Official: Bg #282a36, CurrentLine #44475a, Fg #f8f8f2, Purple #bd93f9, Pink #ff79c6)
  val DRACULA = KeyboardPalette(
    background = Color.parseColor("#21222C"),
    barBackground = Color.parseColor("#282A36"),
    surfaceElevated = Color.parseColor("#343746"),
    keyFill = Color.parseColor("#343746"),
    fnKeyFill = Color.parseColor("#44475A"),
    enterKeyFill = Color.parseColor("#6272A4"),
    keyBorder = Color.parseColor("#565B73"),
    accent = Color.parseColor("#BD93F9"),
    accentBorder = Color.parseColor("#FF79C6"),
    textPrimary = Color.parseColor("#F8F8F2"),
    textSecondary = Color.parseColor("#E2E2DC"),
    textMuted = Color.parseColor("#6272A4"),
    textOnAccent = Color.parseColor("#21222C"),
    guideLine = Color.parseColor("#343746"),
    previewPlate = Color.parseColor("#F2282A36"),
  )

  // Gruvbox Dark (Official: bg0 #282828, bg1 #3c3836, bg2 #504945, fg #ebdbb2, yellow #d79921, orange #fe8019)
  val GRUVBOX_DARK = KeyboardPalette(
    background = Color.parseColor("#1D2021"),
    barBackground = Color.parseColor("#282828"),
    surfaceElevated = Color.parseColor("#3C3836"),
    keyFill = Color.parseColor("#3C3836"),
    fnKeyFill = Color.parseColor("#504945"),
    enterKeyFill = Color.parseColor("#D65D0E"),
    keyBorder = Color.parseColor("#665C54"),
    accent = Color.parseColor("#D79921"),
    accentBorder = Color.parseColor("#FABD2F"),
    textPrimary = Color.parseColor("#EBDBB2"),
    textSecondary = Color.parseColor("#D5C4A1"),
    textMuted = Color.parseColor("#A89984"),
    textOnAccent = Color.parseColor("#1D2021"),
    guideLine = Color.parseColor("#3C3836"),
    previewPlate = Color.parseColor("#F2282828"),
  )

  fun resolve(context: Context, preset: KeyboardThemePreset): KeyboardPalette {
    return when (preset) {
      KeyboardThemePreset.SYSTEM -> {
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (nightMask == Configuration.UI_MODE_NIGHT_YES) DARK else LIGHT
      }
      KeyboardThemePreset.DARK -> DARK
      KeyboardThemePreset.AMOLED -> AMOLED
      KeyboardThemePreset.LIGHT -> LIGHT
      KeyboardThemePreset.CATPPUCCIN_MOCHA -> CATPPUCCIN_MOCHA
      KeyboardThemePreset.CATPPUCCIN_LATTE -> CATPPUCCIN_LATTE
      KeyboardThemePreset.TOKYO_NIGHT -> TOKYO_NIGHT
      KeyboardThemePreset.GITHUB_DARK -> GITHUB_DARK
      KeyboardThemePreset.GITHUB_LIGHT -> GITHUB_LIGHT
      KeyboardThemePreset.NORD -> NORD
      KeyboardThemePreset.DRACULA -> DRACULA
      KeyboardThemePreset.GRUVBOX_DARK -> GRUVBOX_DARK
    }
  }
}
