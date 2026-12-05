package com.arcflick.ime

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arcflick.ime.engine.UserLearningStore
import com.arcflick.ime.ime.ArcFlickImeService
import com.arcflick.ime.model.ArcConfig
import com.arcflick.ime.model.ArcPreset
import com.arcflick.ime.model.CandidatePosition
import com.arcflick.ime.model.FlickPreviewStyle
import com.arcflick.ime.model.HapticStrength
import com.arcflick.ime.model.KeyboardBackgroundResolver
import com.arcflick.ime.model.KeyboardFontFamily
import com.arcflick.ime.model.KeyboardFontResolver
import com.arcflick.ime.model.KeyboardThemePreset
import com.arcflick.ime.model.KeyboardThemes
import com.arcflick.ime.model.LandscapeLayoutMode
import com.arcflick.ime.model.UserDictionaryStore
import com.arcflick.ime.ui.theme.ArcFlickTheme
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      ArcFlickTheme {
        ArcFlickSettingsApp()
      }
    }
  }
}

private enum class SettingsPage(val title: String) {
  HOME("ArcFlick"),
  APPEARANCE("テーマと外観"),
  LAYOUT("レイアウトとサイズ"),
  CANDIDATES("変換候補と表示"),
  FLICK("フリックと入力操作"),
  PRIVACY("学習・プライバシー・情報"),
}

private enum class CategoryIcon {
  KEYBOARD,
  PALETTE,
  LAYOUT,
  CANDIDATES,
  FLICK,
  SHIELD,
  RESET,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArcFlickSettingsApp() {
  val context = LocalContext.current
  var config by remember { mutableStateOf(ArcConfig.load(context)) }
  var currentPage by remember { mutableStateOf(SettingsPage.HOME) }
  var testText by remember { mutableStateOf("") }
  var learningClearedNotice by remember { mutableStateOf(false) }
  var showResetDialog by remember { mutableStateOf(false) }

  DisposableEffect(context) {
    val prefs = ArcConfig.prefs(context)
    val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
      config = ArcConfig.load(context)
    }
    prefs.registerOnSharedPreferenceChangeListener(listener)
    onDispose {
      prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }
  }

  BackHandler(enabled = currentPage != SettingsPage.HOME) {
    currentPage = SettingsPage.HOME
  }

  fun update(transform: (ArcConfig) -> ArcConfig) {
    val next = transform(config)
    config = next
    ArcConfig.save(context, next)
  }

  if (showResetDialog) {
    AlertDialog(
      onDismissRequest = { showResetDialog = false },
      title = { Text("設定を初期値に戻す") },
      text = { Text("テーマ・レイアウト・フリック設定をすべて初期値に戻しますか？（学習履歴は保持されます）") },
      confirmButton = {
        TextButton(
          onClick = {
            update { ArcConfig() }
            showResetDialog = false
          },
        ) {
          Text("戻す")
        }
      },
      dismissButton = {
        TextButton(onClick = { showResetDialog = false }) {
          Text("キャンセル")
        }
      },
    )
  }

  val homeScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
  val subScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
  val activeScrollBehavior = if (currentPage == SettingsPage.HOME) homeScrollBehavior else subScrollBehavior

  Scaffold(
    modifier = Modifier.nestedScroll(activeScrollBehavior.nestedScrollConnection),
    containerColor = MaterialTheme.colorScheme.surface,
    topBar = {
      if (currentPage == SettingsPage.HOME) {
        LargeTopAppBar(
          title = {
            Text(
              text = currentPage.title,
              fontWeight = FontWeight.Normal,
            )
          },
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
          ),
          scrollBehavior = homeScrollBehavior,
        )
      } else {
        TopAppBar(
          title = {
            Text(
              text = currentPage.title,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          navigationIcon = {
            IconButton(onClick = { currentPage = SettingsPage.HOME }) {
              BackArrowIcon(tint = MaterialTheme.colorScheme.onSurface)
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
          ),
          scrollBehavior = subScrollBehavior,
        )
      }
    },
  ) { innerPadding ->
    AnimatedContent(
      targetState = currentPage,
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .imePadding(),
      transitionSpec = {
        val goingForward = targetState != SettingsPage.HOME
        if (goingForward) {
          (slideInHorizontally(tween(220)) { it / 4 } + fadeIn(tween(180))) togetherWith
            (slideOutHorizontally(tween(220)) { -it / 6 } + fadeOut(tween(140)))
        } else {
          (slideInHorizontally(tween(220)) { -it / 4 } + fadeIn(tween(180))) togetherWith
            (slideOutHorizontally(tween(220)) { it / 6 } + fadeOut(tween(140)))
        }
      },
      label = "settings_page_transition",
    ) { page ->
      when (page) {
        SettingsPage.HOME -> HomeSettingsPage(
          config = config,
          testText = testText,
          onTestTextChange = { testText = it },
          onOpenImeSettings = {
            context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
          },
          onShowImePicker = {
            val imm = context.getSystemService(InputMethodManager::class.java)
            imm?.showInputMethodPicker()
          },
          onNavigate = { currentPage = it },
          onRequestReset = { showResetDialog = true },
        )

        SettingsPage.APPEARANCE -> AppearanceSettingsPage(
          config = config,
          testText = testText,
          onTestTextChange = { testText = it },
          onUpdate = ::update,
        )

        SettingsPage.LAYOUT -> LayoutSettingsPage(
          config = config,
          testText = testText,
          onTestTextChange = { testText = it },
          onUpdate = ::update,
        )

        SettingsPage.CANDIDATES -> CandidatesSettingsPage(
          config = config,
          testText = testText,
          onTestTextChange = { testText = it },
          onUpdate = ::update,
        )

        SettingsPage.FLICK -> FlickSettingsPage(
          config = config,
          testText = testText,
          onTestTextChange = { testText = it },
          onUpdate = ::update,
        )

        SettingsPage.PRIVACY -> PrivacySettingsPage(
          config = config,
          learningClearedNotice = learningClearedNotice,
          onUpdate = ::update,
          onClearLearning = {
            UserLearningStore(context).clear()
            val prefs = ArcConfig.prefs(context)
            val seq = prefs.getLong(ArcFlickImeService.KEY_LEARNING_CLEAR_SEQ, 0L) + 1L
            prefs.edit().putLong(ArcFlickImeService.KEY_LEARNING_CLEAR_SEQ, seq).apply()
            learningClearedNotice = true
          },
        )
      }
    }
  }
}

@Composable
private fun HomeSettingsPage(
  config: ArcConfig,
  testText: String,
  onTestTextChange: (String) -> Unit,
  onOpenImeSettings: () -> Unit,
  onShowImePicker: () -> Unit,
  onNavigate: (SettingsPage) -> Unit,
  onRequestReset: () -> Unit,
) {
  val handLabel = if (config.isRightHanded) "右手" else "左手"
  val tiltSummary = when {
    config.columnTiltDeg <= 0.2f && config.flatFullWidth -> "フラット（全幅）"
    config.columnTiltDeg <= 0.2f -> "フラット（片手）"
    else -> String.format(Locale.US, "傾き %.1f°", config.columnTiltDeg)
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 4.dp),
  ) {
    SettingsSectionHeader("キーボードの有効化と試し打ち")
    SettingsGroup {
      SettingsActionRow(
        title = "キーボードを有効にする",
        subtitle = "システム設定の仮想キーボード一覧を開く",
        icon = CategoryIcon.KEYBOARD,
        onClick = onOpenImeSettings,
      )
      SettingsDivider()
      SettingsActionRow(
        title = "入力方法を切り替え",
        subtitle = "ArcFlick を選択",
        onClick = onShowImePicker,
      )
      SettingsDivider()
      TryOutFieldRow(
        testText = testText,
        onTestTextChange = onTestTextChange,
      )
    }

    SettingsSectionHeader("設定")
    SettingsGroup {
      SettingsCategoryRow(
        icon = CategoryIcon.PALETTE,
        title = SettingsPage.APPEARANCE.title,
        subtitle = "${config.themePreset.label} · ${config.fontFamily.label} · 文字 ${config.fontScalePercent}%",
        onClick = { onNavigate(SettingsPage.APPEARANCE) },
      )
      SettingsDivider()
      SettingsCategoryRow(
        icon = CategoryIcon.LAYOUT,
        title = SettingsPage.LAYOUT.title,
        subtitle = "$handLabel · $tiltSummary · ${config.keyWidthDp.roundToInt()}×${config.keyHeightDp.roundToInt()} dp",
        onClick = { onNavigate(SettingsPage.LAYOUT) },
      )
      SettingsDivider()
      SettingsCategoryRow(
        icon = CategoryIcon.CANDIDATES,
        title = SettingsPage.CANDIDATES.title,
        subtitle = "${config.candidatePosition.label} · 上部 ${config.candidateBarRows}段",
        onClick = { onNavigate(SettingsPage.CANDIDATES) },
      )
      SettingsDivider()
      SettingsCategoryRow(
        icon = CategoryIcon.FLICK,
        title = SettingsPage.FLICK.title,
        subtitle = "感度 ${config.flickThresholdDp.roundToInt()} dp · ${config.flickPreviewStyle.label}",
        onClick = { onNavigate(SettingsPage.FLICK) },
      )
      SettingsDivider()
      SettingsCategoryRow(
        icon = CategoryIcon.SHIELD,
        title = SettingsPage.PRIVACY.title,
        subtitle = if (config.enableLearning) "オフライン学習 ON · 通信権限なし" else "オフライン学習 OFF · 通信権限なし",
        onClick = { onNavigate(SettingsPage.PRIVACY) },
      )
    }

    SettingsSectionHeader("その他")
    SettingsGroup {
      SettingsActionRow(
        title = "設定を初期値に戻す",
        subtitle = "すべてのレイアウト・外観設定をリセット",
        icon = CategoryIcon.RESET,
        onClick = onRequestReset,
      )
    }

    Spacer(modifier = Modifier.height(24.dp))
  }
}

@Composable
private fun AppearanceSettingsPage(
  config: ArcConfig,
  testText: String,
  onTestTextChange: (String) -> Unit,
  onUpdate: ((ArcConfig) -> ArcConfig) -> Unit,
) {
  val context = LocalContext.current
  var importMessage by remember { mutableStateOf<String?>(null) }
  var bgMessage by remember { mutableStateOf<String?>(null) }

  val fontPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      val importedName = KeyboardFontResolver.importCustomFont(context, uri)
      if (importedName != null) {
        importMessage = "「$importedName」を読み込みました"
        onUpdate {
          it.copy(
            fontFamily = KeyboardFontFamily.CUSTOM,
            customFontName = importedName,
            customFontSeq = it.customFontSeq + 1L,
          )
        }
      } else {
        importMessage = "フォントファイルの読み込みに失敗しました（.ttf / .otf を選択してください）"
      }
    }
  }

  val bgPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      val ok = KeyboardBackgroundResolver.importBackgroundImage(context, uri)
      if (ok) {
        bgMessage = "背景画像を設定しました（キーの不透明度を下げるとより鮮明に見えます）"
        onUpdate {
          it.copy(
            enableBackgroundImage = true,
            keyOpacityPercent = if (it.keyOpacityPercent > 85) 75 else it.keyOpacityPercent,
            customBgSeq = it.customBgSeq + 1L,
          )
        }
      } else {
        bgMessage = "画像の読み込みに失敗しました（別の画像でお試しください）"
      }
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 4.dp),
  ) {
    SettingsGroup {
      TryOutFieldRow(testText = testText, onTestTextChange = onTestTextChange)
    }

    SettingsSectionHeader("透過・アニメーション")
    SettingsGroup {
      SettingsSliderRow(
        title = "キーの不透明度",
        subtitle = "扇形・フラット・QWERTY のすべてのレイアウトに適用（100% 時でも横候補表示中は自動で半透明）",
        value = config.keyOpacityPercent.toFloat(),
        valueRange = 20f..100f,
        valueText = "${config.keyOpacityPercent}%",
        onValueChange = { v ->
          val stepped = ((v / 5f).roundToInt() * 5).coerceIn(20, 100)
          onUpdate { it.copy(keyOpacityPercent = stepped) }
        },
      )
      SettingsDivider()
      SettingsSwitchRow(
        title = "アニメーションを有効化",
        subtitle = "キー押下・波紋・フリックプレビューを滑らかに表示",
        checked = config.enableAnimations,
        onCheckedChange = { v -> onUpdate { it.copy(enableAnimations = v) } },
      )
    }

    val hasBg = remember(config.customBgSeq, config.enableBackgroundImage) {
      KeyboardBackgroundResolver.hasBackgroundImage(context)
    }
    SettingsSectionHeader("背景画像（カスタム壁紙）")
    SettingsGroup {
      SettingsSwitchRow(
        title = "キーボードに背景画像を表示",
        subtitle = bgMessage ?: if (hasBg) "端末内の画像をオフライン表示中（権限不要）" else "ON にすると端末内の画像を選択できます",
        checked = config.enableBackgroundImage && hasBg,
        onCheckedChange = { v ->
          if (v && !hasBg) {
            bgPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
          } else {
            onUpdate { it.copy(enableBackgroundImage = v) }
          }
        },
      )
      SettingsDivider()
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Button(
          onClick = { bgPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
          modifier = Modifier.weight(1f),
        ) {
          Text(if (hasBg) "画像を変更" else "画像を選択")
        }
        if (hasBg) {
          OutlinedButton(
            onClick = {
              KeyboardBackgroundResolver.clearBackgroundImage(context)
              bgMessage = "背景画像を削除しました"
              onUpdate { it.copy(enableBackgroundImage = false, customBgSeq = it.customBgSeq + 1L) }
            },
          ) {
            Text("削除")
          }
        }
      }
      if (config.enableBackgroundImage && hasBg) {
        SettingsDivider()
        SettingsSliderRow(
          title = "背景の暗さ",
          subtitle = "数字が大きいほどキー文字が読みやすくなります",
          value = config.backgroundDimPercent.toFloat(),
          valueRange = 0f..85f,
          valueText = "${config.backgroundDimPercent}%",
          onValueChange = { v ->
            val stepped = ((v / 5f).roundToInt() * 5).coerceIn(0, 85)
            onUpdate { it.copy(backgroundDimPercent = stepped) }
          },
        )
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
          SettingsDivider()
          SettingsSliderRow(
            title = "背景のぼかし",
            value = config.backgroundBlurRadius.toFloat(),
            valueRange = 0f..24f,
            valueText = if (config.backgroundBlurRadius == 0) "なし" else "${config.backgroundBlurRadius}",
            onValueChange = { v ->
              onUpdate { it.copy(backgroundBlurRadius = v.roundToInt().coerceIn(0, 24)) }
            },
          )
        }
      }
    }

    SettingsSectionHeader("文字サイズとフォント")
    SettingsGroup {
      SettingsSliderRow(
        title = "文字サイズ",
        subtitle = "キー・変換候補・フリックプレビューの文字サイズ倍率",
        value = config.fontScalePercent.toFloat(),
        valueRange = 70f..140f,
        valueText = "${config.fontScalePercent}%",
        onValueChange = { v ->
          val stepped = ((v / 5f).roundToInt() * 5).coerceIn(70, 140)
          onUpdate { it.copy(fontScalePercent = stepped) }
        },
      )
      KeyboardFontFamily.entries.forEach { family ->
        SettingsDivider()
        val hasCustom = KeyboardFontResolver.hasCustomFont(context)
        val composeFamily = remember(family, config.customFontSeq) {
          FontFamily(KeyboardFontResolver.resolve(context, family))
        }
        val titleText = when {
          family == KeyboardFontFamily.CUSTOM && hasCustom && config.customFontName.isNotEmpty() ->
            "カスタム（${config.customFontName}）"
          family == KeyboardFontFamily.CUSTOM ->
            "カスタムフォント（.ttf / .otf）"
          else -> family.label
        }
        val previewText = when {
          family == KeyboardFontFamily.CUSTOM && !hasCustom ->
            importMessage ?: "タップして端末内のフォントファイルを選択"
          family == KeyboardFontFamily.CUSTOM ->
            importMessage ?: "あいうえお Abc 123"
          else -> "あいうえお Abc 123"
        }
        val useDefaultStyle = family == KeyboardFontFamily.CUSTOM && !hasCustom
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              if (family == KeyboardFontFamily.CUSTOM && !hasCustom) {
                fontPickerLauncher.launch(arrayOf("font/*", "application/octet-stream", "*/*"))
              } else {
                onUpdate { it.copy(fontFamily = family) }
              }
            }
            .padding(horizontal = 16.dp, vertical = 13.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = titleText,
              style = MaterialTheme.typography.bodyLarge,
              fontFamily = if (useDefaultStyle) FontFamily.Default else composeFamily,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = previewText,
              style = MaterialTheme.typography.bodyMedium,
              fontFamily = if (useDefaultStyle || importMessage != null && family == KeyboardFontFamily.CUSTOM) {
                FontFamily.Default
              } else {
                composeFamily
              },
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (family == KeyboardFontFamily.CUSTOM && hasCustom) {
            TextButton(
              onClick = {
                fontPickerLauncher.launch(arrayOf("font/*", "application/octet-stream", "*/*"))
              },
            ) {
              Text("変更")
            }
          }
          Spacer(modifier = Modifier.width(4.dp))
          RadioButton(
            selected = config.fontFamily == family,
            onClick = null,
          )
        }
      }
    }

    SettingsSectionHeader("キーボードテーマ")
    SettingsGroup {
      KeyboardThemePreset.entries.forEachIndexed { idx, theme ->
        if (idx > 0) SettingsDivider()
        val previewPalette = KeyboardThemes.resolve(context, theme)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onUpdate { it.copy(themePreset = theme) } }
            .padding(horizontal = 16.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(
              modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(Color(previewPalette.background))
                .border(1.dp, Color(previewPalette.keyBorder), CircleShape),
            )
            Box(
              modifier = Modifier
                .size(18.dp)
                .clip(CircleShape)
                .background(Color(previewPalette.accent)),
            )
          }
          Spacer(modifier = Modifier.width(14.dp))
          Text(
            text = theme.label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
          )
          RadioButton(
            selected = config.themePreset == theme,
            onClick = null,
          )
        }
      }
    }

    Spacer(modifier = Modifier.height(24.dp))
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LayoutSettingsPage(
  config: ArcConfig,
  testText: String,
  onTestTextChange: (String) -> Unit,
  onUpdate: ((ArcConfig) -> ArcConfig) -> Unit,
) {
  var showCalibration by remember { mutableStateOf(false) }

  if (showCalibration) {
    ThumbCalibrationDialog(
      currentConfig = config,
      onApply = { calibrated -> onUpdate { calibrated } },
      onDismiss = { showCalibration = false },
    )
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 4.dp),
  ) {
    SettingsGroup {
      TryOutFieldRow(testText = testText, onTestTextChange = onTestTextChange)
    }

    SettingsSectionHeader("親指キャリブレーション")
    SettingsGroup {
      SettingsActionRow(
        title = "親指の軌道から自動調整",
        subtitle = "画面を 3 回なぞるだけで手の大きさに合う扇形角度・サイズを自動算出",
        onClick = { showCalibration = true },
      )
    }

    SettingsSectionHeader("横画面（ランドスケープ）レイアウト")
    SettingsGroup {
      LandscapeLayoutMode.entries.forEachIndexed { idx, mode ->
        if (idx > 0) SettingsDivider()
        SettingsRadioRow(
          title = mode.label,
          selected = config.landscapeLayoutMode == mode,
          onClick = { onUpdate { it.copy(landscapeLayoutMode = mode) } },
        )
      }
    }

    SettingsSectionHeader("プリセット")
    SettingsGroup {
      FlowRow(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        ArcPreset.entries.forEach { preset ->
          val isActive = kotlin.math.abs(config.columnTiltDeg - preset.columnTiltDeg) < 0.15f &&
            kotlin.math.abs(config.keyWidthDp - preset.keyWidthDp) < 0.5f &&
            kotlin.math.abs(config.keyHeightDp - preset.keyHeightDp) < 0.5f &&
            kotlin.math.abs(config.keyGapDp - preset.keyGapDp) < 0.5f &&
            config.flatFullWidth == preset.flatFullWidth
          FilterChip(
            selected = isActive,
            onClick = { onUpdate { it.applyPreset(preset) } },
            label = { Text(preset.label) },
          )
        }
      }
    }

    SettingsSectionHeader("利き手")
    SettingsGroup {
      SettingsRadioRow(
        title = "右手モード",
        subtitle = "右側にキーボード、左側に空きスペース",
        selected = config.isRightHanded,
        onClick = { onUpdate { it.copy(isRightHanded = true) } },
      )
      SettingsDivider()
      SettingsRadioRow(
        title = "左手モード",
        subtitle = "左側にキーボード、右側に空きスペース",
        selected = !config.isRightHanded,
        onClick = { onUpdate { it.copy(isRightHanded = false) } },
      )
    }

    SettingsSectionHeader("形状とサイズ")
    SettingsGroup {
      SettingsSliderRow(
        title = "扇形の傾き（1列あたり）",
        value = config.columnTiltDeg,
        valueRange = 0f..8f,
        valueText = if (config.columnTiltDeg <= 0.2f) {
          "0.0° (フラット)"
        } else {
          String.format(Locale.US, "%.1f° (全体 %.0f°)", config.columnTiltDeg, config.columnTiltDeg * 4f)
        },
        onValueChange = { v -> onUpdate { it.copy(columnTiltDeg = v) } },
      )

      if (config.columnTiltDeg <= 0.2f) {
        SettingsDivider()
        SettingsSwitchRow(
          title = "フラット時に画面幅いっぱい（フルサイズ）",
          subtitle = "通常の横幅いっぱいのフリックキーボードとして使う",
          checked = config.flatFullWidth,
          onCheckedChange = { v -> onUpdate { it.copy(flatFullWidth = v) } },
        )
      }

      if (!(config.columnTiltDeg <= 0.2f && config.flatFullWidth)) {
        SettingsDivider()
        SettingsSliderRow(
          title = "キーの幅",
          value = config.keyWidthDp,
          valueRange = 44f..76f,
          valueText = "${config.keyWidthDp.roundToInt()} dp",
          onValueChange = { v -> onUpdate { it.copy(keyWidthDp = v) } },
        )
      }

      SettingsDivider()
      SettingsSliderRow(
        title = "キーの高さ",
        value = config.keyHeightDp,
        valueRange = 40f..68f,
        valueText = "${config.keyHeightDp.roundToInt()} dp",
        onValueChange = { v -> onUpdate { it.copy(keyHeightDp = v) } },
      )

      SettingsDivider()
      SettingsSliderRow(
        title = "キー間隔",
        value = config.keyGapDp,
        valueRange = 2f..12f,
        valueText = "${config.keyGapDp.roundToInt()} dp",
        onValueChange = { v -> onUpdate { it.copy(keyGapDp = v) } },
      )
    }

    SettingsSectionHeader("QWERTY レイアウト")
    SettingsGroup {
      SettingsSliderRow(
        title = "QWERTY のカーブ",
        subtitle = "両端を垂直に密着させたまま中央へ滑らかに曲がる U 字カーブ",
        value = config.qwertyCurveDeg,
        valueRange = 0f..24f,
        valueText = if (config.qwertyCurveDeg <= 0.5f) {
          "0° (フラット)"
        } else {
          String.format(Locale.US, "%.0f°", config.qwertyCurveDeg)
        },
        onValueChange = { v ->
          onUpdate { it.copy(qwertyCurveDeg = v.roundToInt().toFloat().coerceIn(0f, 24f)) }
        },
      )
      SettingsDivider()
      QwertyCurveMiniPreview(curveDeg = config.qwertyCurveDeg)
      SettingsDivider()
      SettingsSwitchRow(
        title = "横画面で左右に分割",
        subtitle = "横向き表示のときに QWERTY を左右 2 つに分けて両手で打ちやすくします",
        checked = config.qwertyLandscapeSplit,
        onCheckedChange = { v -> onUpdate { it.copy(qwertyLandscapeSplit = v) } },
      )
      if (config.qwertyLandscapeSplit) {
        SettingsDivider()
        SettingsSliderRow(
          title = "分割時の中央スペース幅",
          value = config.qwertySplitGapPercent.toFloat(),
          valueRange = 10f..36f,
          valueText = "${config.qwertySplitGapPercent}%",
          onValueChange = { v ->
            val stepped = ((v / 2f).roundToInt() * 2).coerceIn(10, 36)
            onUpdate { it.copy(qwertySplitGapPercent = stepped) }
          },
        )
      }
    }

    SettingsSectionHeader("余白")
    SettingsGroup {
      SettingsSliderRow(
        title = "端からの横余白",
        value = config.horizontalMarginDp,
        valueRange = 0f..36f,
        valueText = "${config.horizontalMarginDp.roundToInt()} dp",
        onValueChange = { v -> onUpdate { it.copy(horizontalMarginDp = v) } },
      )
      SettingsDivider()
      SettingsSliderRow(
        title = "下端の余白",
        value = config.bottomMarginDp,
        valueRange = 0f..40f,
        valueText = "${config.bottomMarginDp.roundToInt()} dp",
        onValueChange = { v -> onUpdate { it.copy(bottomMarginDp = v) } },
      )
    }

    Spacer(modifier = Modifier.height(24.dp))
  }
}

@Composable
private fun CandidatesSettingsPage(
  config: ArcConfig,
  testText: String,
  onTestTextChange: (String) -> Unit,
  onUpdate: ((ArcConfig) -> ArcConfig) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 4.dp),
  ) {
    SettingsGroup {
      TryOutFieldRow(testText = testText, onTestTextChange = onTestTextChange)
    }

    SettingsSectionHeader("変換候補の表示位置")
    SettingsGroup {
      CandidatePosition.entries.forEachIndexed { idx, pos ->
        if (idx > 0) SettingsDivider()
        val desc = when (pos) {
          CandidatePosition.TOP -> "上部バーに変換候補を横並び表示"
          CandidatePosition.SIDE -> "キーボードの背面〜空きスペースに縦並び表示（上部バーはツールボタン専用）"
          CandidatePosition.BOTH -> "上部バーと横スペースの両方に表示"
        }
        SettingsRadioRow(
          title = pos.label,
          subtitle = desc,
          selected = config.candidatePosition == pos,
          onClick = { onUpdate { it.copy(candidatePosition = pos) } },
        )
      }
    }

    SettingsSectionHeader("上部バーの候補表示行数")
    SettingsGroup {
      SettingsRadioRow(
        title = "1段表示",
        subtitle = "スリムな 1 行表示（縦スクロールで続きを表示）",
        selected = config.candidateBarRows == 1,
        onClick = { onUpdate { it.copy(candidateBarRows = 1) } },
      )
      SettingsDivider()
      SettingsRadioRow(
        title = "2段表示",
        subtitle = "一度に多くの候補を一覧表示",
        selected = config.candidateBarRows == 2,
        onClick = { onUpdate { it.copy(candidateBarRows = 2) } },
      )
    }

    Spacer(modifier = Modifier.height(24.dp))
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlickSettingsPage(
  config: ArcConfig,
  testText: String,
  onTestTextChange: (String) -> Unit,
  onUpdate: ((ArcConfig) -> ArcConfig) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 4.dp),
  ) {
    SettingsGroup {
      TryOutFieldRow(testText = testText, onTestTextChange = onTestTextChange)
    }

    SettingsSectionHeader("ジェスチャーと入力方式")
    SettingsGroup {
      SettingsSwitchRow(
        title = "スペースキーなぞりカーソル移動",
        subtitle = "スペースキーを左右になぞってカーソルや変換区切り位置を移動",
        checked = config.enableSpaceCursorMove,
        onCheckedChange = { v -> onUpdate { it.copy(enableSpaceCursorMove = v) } },
      )
      SettingsDivider()
      SettingsSwitchRow(
        title = "削除キー（⌫）左スワイプで一括削除",
        subtitle = "⌫ を左にスワイプして単語・文節を選択削除（右へ戻すとキャンセル）",
        checked = config.enableSwipeDelete,
        onCheckedChange = { v -> onUpdate { it.copy(enableSwipeDelete = v) } },
      )
      SettingsDivider()
      SettingsSwitchRow(
        title = "トグル入力（連続タップ切替）",
        subtitle = "OFF 時はフリック専用（同じキー連続タップで同文字を高速入力）",
        checked = config.enableToggleInput,
        onCheckedChange = { v -> onUpdate { it.copy(enableToggleInput = v) } },
      )
    }

    SettingsSectionHeader("打鍵フィードバック（振動・音）")
    SettingsGroup {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 12.dp),
      ) {
        Text(
          text = "キー押下の振動（バイブ強度）",
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          HapticStrength.entries.forEach { strength ->
            FilterChip(
              selected = config.hapticStrength == strength,
              onClick = { onUpdate { it.copy(hapticStrength = strength) } },
              label = { Text(strength.label) },
            )
          }
        }
      }
      if (config.hapticStrength != HapticStrength.OFF) {
        SettingsDivider()
        SettingsSwitchRow(
          title = "フリック方向切替時の振動",
          subtitle = "指をスライドして入力文字が変わったときに軽く振動",
          checked = config.enableFlickHaptic,
          onCheckedChange = { v -> onUpdate { it.copy(enableFlickHaptic = v) } },
        )
      }
      SettingsDivider()
      SettingsSwitchRow(
        title = "キー操作音",
        subtitle = "システム音量に連動して打鍵音を再生",
        checked = config.enableKeySound,
        onCheckedChange = { v -> onUpdate { it.copy(enableKeySound = v) } },
      )
      if (config.enableKeySound) {
        SettingsDivider()
        SettingsSliderRow(
          title = "キー操作音の大きさ",
          subtitle = "システム音量に対する倍率を調整",
          value = config.keySoundVolumePercent.toFloat(),
          valueRange = 10f..100f,
          valueText = "${config.keySoundVolumePercent}%",
          onValueChange = { v ->
            val stepped = ((v / 5f).roundToInt() * 5).coerceIn(10, 100)
            onUpdate { it.copy(keySoundVolumePercent = stepped) }
          },
        )
      }
    }

    SettingsSectionHeader("フリック感度とプレビュー位置")
    SettingsGroup {
      SettingsSliderRow(
        title = "フリック判定距離（感度）",
        value = config.flickThresholdDp,
        valueRange = 12f..36f,
        valueText = "${config.flickThresholdDp.roundToInt()} dp",
        onValueChange = { v -> onUpdate { it.copy(flickThresholdDp = v) } },
      )
      SettingsDivider()
      SettingsSliderRow(
        title = "プレビューの位置（キー上端からの余白）",
        value = config.flickPreviewOffsetDp,
        valueRange = 0f..36f,
        valueText = "${config.flickPreviewOffsetDp.roundToInt()} dp",
        onValueChange = { v -> onUpdate { it.copy(flickPreviewOffsetDp = v) } },
      )
    }

    SettingsSectionHeader("フリックプレビューのスタイル")
    SettingsGroup {
      FlickPreviewStyle.entries.forEachIndexed { idx, style ->
        if (idx > 0) SettingsDivider()
        SettingsRadioRow(
          title = style.label,
          selected = config.flickPreviewStyle == style,
          onClick = { onUpdate { it.copy(flickPreviewStyle = style) } },
        )
      }
    }

    SettingsSectionHeader("フリック補助")
    SettingsGroup {
      SettingsSwitchRow(
        title = "プレビューをキーボードに合わせて傾ける",
        subtitle = "丸型・四角型・シンプルのプレビューをキーの傾きに合わせて回転",
        checked = config.rotatePreviewWithArc,
        onCheckedChange = { v -> onUpdate { it.copy(rotatePreviewWithArc = v) } },
      )
      SettingsDivider()
      SettingsSwitchRow(
        title = "傾きに合わせてフリック方向を回転",
        subtitle = "扇形の傾きに沿った上下左右でフリックを判定",
        checked = config.alignFlickToArc,
        onCheckedChange = { v -> onUpdate { it.copy(alignFlickToArc = v) } },
      )
      SettingsDivider()
      SettingsSwitchRow(
        title = "親指ガイド弧を表示",
        subtitle = "扇形の軌道ガイドラインを薄く表示",
        checked = config.showThumbGuide,
        onCheckedChange = { v -> onUpdate { it.copy(showThumbGuide = v) } },
      )
    }

    Spacer(modifier = Modifier.height(24.dp))
  }
}

@Composable
private fun PrivacySettingsPage(
  config: ArcConfig,
  learningClearedNotice: Boolean,
  onUpdate: ((ArcConfig) -> ArcConfig) -> Unit,
  onClearLearning: () -> Unit,
) {
  val context = LocalContext.current
  var dictEntries by remember { mutableStateOf(UserDictionaryStore.getDictEntries(context)) }
  var dictReading by remember { mutableStateOf("") }
  var dictWord by remember { mutableStateOf("") }

  var snippets by remember { mutableStateOf(UserDictionaryStore.getSnippets(context)) }
  var snippetLabel by remember { mutableStateOf("") }
  var snippetText by remember { mutableStateOf("") }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 4.dp),
  ) {
    SettingsSectionHeader("ユーザー辞書（オフライン）")
    SettingsGroup {
      Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = dictReading,
            onValueChange = { dictReading = it },
            label = { Text("よみ（ひらがな）") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = dictWord,
            onValueChange = { dictWord = it },
            label = { Text("単語") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(
          onClick = {
            if (UserDictionaryStore.addDictEntry(context, dictReading, dictWord)) {
              dictEntries = UserDictionaryStore.getDictEntries(context)
              dictReading = ""
              dictWord = ""
            }
          },
          enabled = dictReading.isNotBlank() && dictWord.isNotBlank(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("ユーザー辞書に追加")
        }
      }
      if (dictEntries.isNotEmpty()) {
        dictEntries.forEach { entry ->
          SettingsDivider()
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = entry.word,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = entry.reading,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            TextButton(
              onClick = {
                UserDictionaryStore.removeDictEntry(context, entry.reading, entry.word)
                dictEntries = UserDictionaryStore.getDictEntries(context)
              },
            ) {
              Text("削除")
            }
          }
        }
      }
    }

    SettingsSectionHeader("定型文（スニペット）")
    SettingsGroup {
      Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        OutlinedTextField(
          value = snippetLabel,
          onValueChange = { snippetLabel = it },
          label = { Text("タイトル（任意）") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedTextField(
          value = snippetText,
          onValueChange = { snippetText = it },
          label = { Text("定型文の本文") },
          maxLines = 3,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        Button(
          onClick = {
            if (UserDictionaryStore.addSnippet(context, snippetLabel, snippetText)) {
              snippets = UserDictionaryStore.getSnippets(context)
              snippetLabel = ""
              snippetText = ""
            }
          },
          enabled = snippetText.isNotBlank(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("定型文に追加")
        }
      }
      if (snippets.isNotEmpty()) {
        snippets.forEach { snippet ->
          SettingsDivider()
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = snippet.label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = snippet.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            TextButton(
              onClick = {
                UserDictionaryStore.removeSnippet(context, snippet.id)
                snippets = UserDictionaryStore.getSnippets(context)
              },
            ) {
              Text("削除")
            }
          }
        }
      }
    }

    SettingsSectionHeader("入力学習")
    SettingsGroup {
      SettingsSwitchRow(
        title = "オフライン学習を有効化",
        subtitle = "変換履歴を端末内のみに保存して候補順位を改善（OFF 時はシークレットモード）",
        checked = config.enableLearning,
        onCheckedChange = { v -> onUpdate { it.copy(enableLearning = v) } },
      )
      SettingsDivider()
      SettingsActionRow(
        title = "学習履歴をリセット",
        subtitle = if (learningClearedNotice) "学習履歴をリセットしました" else "端末内に保存された変換学習データをすべて消去",
        onClick = onClearLearning,
      )
    }

    SettingsSectionHeader("プライバシーとライセンス")
    SettingsGroup {
      SettingsInfoRow(
        title = "完全オフライン動作",
        subtitle = "ネットワーク権限（INTERNET）を持たず、入力内容・クリップボード履歴・学習データを外部へ送信しません。",
      )
      SettingsDivider()
      SettingsInfoRow(
        title = "かな漢字変換エンジン",
        subtitle = "Google Mozc（OSS / BSD-3-Clause License）を端末内でローカル実行しています。",
      )
      SettingsDivider()
      SettingsInfoRow(
        title = "同梱フォント",
        subtitle = "M PLUS Rounded 1c / BIZ UDPGothic / Zen Kaku Gothic New / Shippori Mincho / DotGothic16（SIL Open Font License 1.1）",
      )
      SettingsDivider()
      SettingsInfoRow(
        title = "バージョン",
        subtitle = "ArcFlick 1.1.0",
      )
    }

    Spacer(modifier = Modifier.height(24.dp))
  }
}

/* =========================================================================
 * Android OS Settings スタイル共通 UI コンポーネント
 * ========================================================================= */

@Composable
private fun SettingsSectionHeader(title: String) {
  Text(
    text = title,
    style = MaterialTheme.typography.labelLarge,
    fontWeight = FontWeight.Medium,
    color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp),
  )
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.surfaceContainerLow,
  ) {
    Column(content = content)
  }
}

@Composable
private fun SettingsDivider() {
  HorizontalDivider(
    modifier = Modifier.padding(horizontal = 16.dp),
    thickness = 0.5.dp,
    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
  )
}

@Composable
private fun TryOutFieldRow(
  testText: String,
  onTestTextChange: (String) -> Unit,
) {
  OutlinedTextField(
    value = testText,
    onValueChange = onTestTextChange,
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 14.dp, vertical = 12.dp),
    shape = RoundedCornerShape(16.dp),
    singleLine = true,
    label = { Text("試し打ち（設定変更が即時反映）") },
    trailingIcon = {
      if (testText.isNotEmpty()) {
        TextButton(onClick = { onTestTextChange("") }) {
          Text("クリア")
        }
      }
    },
  )
}

@Composable
private fun SettingsCategoryRow(
  icon: CategoryIcon,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 15.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    CategoryBadgeIcon(icon = icon)
    Spacer(modifier = Modifier.width(16.dp))
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.width(8.dp))
    ChevronRightIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
  }
}

@Composable
private fun SettingsActionRow(
  title: String,
  subtitle: String? = null,
  icon: CategoryIcon? = null,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 15.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (icon != null) {
      CategoryBadgeIcon(icon = icon)
      Spacer(modifier = Modifier.width(16.dp))
    }
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      if (!subtitle.isNullOrEmpty()) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Spacer(modifier = Modifier.width(8.dp))
    ChevronRightIcon(tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
  }
}

@Composable
private fun SettingsInfoRow(
  title: String,
  subtitle: String,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 14.dp),
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(modifier = Modifier.height(3.dp))
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun SettingsRadioRow(
  title: String,
  subtitle: String? = null,
  selected: Boolean,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      if (!subtitle.isNullOrEmpty()) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Spacer(modifier = Modifier.width(12.dp))
    RadioButton(selected = selected, onClick = null)
  }
}

@Composable
private fun SettingsSwitchRow(
  title: String,
  subtitle: String? = null,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onCheckedChange(!checked) }
      .padding(horizontal = 16.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
      if (!subtitle.isNullOrEmpty()) {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = subtitle,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    Spacer(modifier = Modifier.width(12.dp))
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
private fun SettingsSliderRow(
  title: String,
  subtitle: String? = null,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  valueText: String,
  onValueChange: (Float) -> Unit,
) {
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.weight(1f),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = valueText,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
      )
    }
    if (!subtitle.isNullOrEmpty()) {
      Spacer(modifier = Modifier.height(2.dp))
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Slider(
      value = value.coerceIn(valueRange.start, valueRange.endInclusive),
      onValueChange = onValueChange,
      valueRange = valueRange,
    )
  }
}

/* =========================================================================
 * 依存ゼロのベクターアイコン（Material You 設定スタイル）
 * ========================================================================= */

@Composable
private fun CategoryBadgeIcon(icon: CategoryIcon) {
  val bg = MaterialTheme.colorScheme.secondaryContainer
  val fg = MaterialTheme.colorScheme.onSecondaryContainer
  Box(
    modifier = Modifier
      .size(40.dp)
      .clip(CircleShape)
      .background(bg),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.size(20.dp)) {
      val sw = 1.8.dp.toPx()
      val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
      val w = size.width
      val h = size.height
      when (icon) {
        CategoryIcon.KEYBOARD -> {
          drawRoundRect(
            color = fg,
            topLeft = Offset(w * 0.08f, h * 0.22f),
            size = Size(w * 0.84f, h * 0.56f),
            cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
            style = stroke,
          )
          for (col in 0..3) {
            val x = w * (0.24f + col * 0.17f)
            drawCircle(color = fg, radius = sw * 0.65f, center = Offset(x, h * 0.42f))
          }
          drawLine(fg, Offset(w * 0.30f, h * 0.62f), Offset(w * 0.70f, h * 0.62f), strokeWidth = sw, cap = StrokeCap.Round)
        }
        CategoryIcon.PALETTE -> {
          drawCircle(color = fg, radius = w * 0.40f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
          drawCircle(color = fg, radius = sw * 0.8f, center = Offset(w * 0.36f, h * 0.40f))
          drawCircle(color = fg, radius = sw * 0.8f, center = Offset(w * 0.56f, h * 0.33f))
          drawCircle(color = fg, radius = sw * 0.8f, center = Offset(w * 0.65f, h * 0.52f))
          drawCircle(color = fg, radius = sw * 0.8f, center = Offset(w * 0.42f, h * 0.64f))
        }
        CategoryIcon.LAYOUT -> {
          val s = w * 0.34f
          val r = CornerRadius(w * 0.08f, w * 0.08f)
          drawRoundRect(fg, Offset(w * 0.10f, h * 0.10f), Size(s, s), r, style = stroke)
          drawRoundRect(fg, Offset(w * 0.56f, h * 0.10f), Size(s, s), r, style = stroke)
          drawRoundRect(fg, Offset(w * 0.10f, h * 0.56f), Size(s, s), r, style = stroke)
          drawRoundRect(fg, Offset(w * 0.56f, h * 0.56f), Size(s, s), r, style = stroke)
        }
        CategoryIcon.CANDIDATES -> {
          drawLine(fg, Offset(w * 0.14f, h * 0.28f), Offset(w * 0.86f, h * 0.28f), strokeWidth = sw, cap = StrokeCap.Round)
          drawLine(fg, Offset(w * 0.14f, h * 0.50f), Offset(w * 0.72f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
          drawLine(fg, Offset(w * 0.14f, h * 0.72f), Offset(w * 0.56f, h * 0.72f), strokeWidth = sw, cap = StrokeCap.Round)
        }
        CategoryIcon.FLICK -> {
          drawLine(fg, Offset(w * 0.5f, h * 0.14f), Offset(w * 0.5f, h * 0.86f), strokeWidth = sw, cap = StrokeCap.Round)
          drawLine(fg, Offset(w * 0.14f, h * 0.5f), Offset(w * 0.86f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
          drawCircle(fg, radius = w * 0.13f, center = Offset(w * 0.5f, h * 0.5f))
        }
        CategoryIcon.SHIELD -> {
          val path = Path().apply {
            moveTo(w * 0.50f, h * 0.10f)
            lineTo(w * 0.84f, h * 0.24f)
            lineTo(w * 0.84f, h * 0.52f)
            cubicTo(w * 0.84f, h * 0.74f, w * 0.66f, h * 0.86f, w * 0.50f, h * 0.92f)
            cubicTo(w * 0.34f, h * 0.86f, w * 0.16f, h * 0.74f, w * 0.16f, h * 0.52f)
            lineTo(w * 0.16f, h * 0.24f)
            close()
          }
          drawPath(path, color = fg, style = stroke)
        }
        CategoryIcon.RESET -> {
          drawArc(
            color = fg,
            startAngle = -50f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, h * 0.14f),
            size = Size(w * 0.72f, h * 0.72f),
            style = stroke,
          )
          val arrow = Path().apply {
            moveTo(w * 0.62f, h * 0.10f)
            lineTo(w * 0.78f, h * 0.24f)
            lineTo(w * 0.58f, h * 0.32f)
          }
          drawPath(arrow, color = fg, style = stroke)
        }
      }
    }
  }
}

@Composable
private fun BackArrowIcon(tint: Color) {
  Canvas(modifier = Modifier.size(22.dp)) {
    val sw = 2.dp.toPx()
    val w = size.width
    val h = size.height
    drawLine(tint, Offset(w * 0.82f, h * 0.50f), Offset(w * 0.20f, h * 0.50f), strokeWidth = sw, cap = StrokeCap.Round)
    val head = Path().apply {
      moveTo(w * 0.46f, h * 0.22f)
      lineTo(w * 0.18f, h * 0.50f)
      lineTo(w * 0.46f, h * 0.78f)
    }
    drawPath(head, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
  }
}

@Composable
private fun ChevronRightIcon(tint: Color) {
  Canvas(modifier = Modifier.size(18.dp)) {
    val sw = 1.8.dp.toPx()
    val w = size.width
    val h = size.height
    val path = Path().apply {
      moveTo(w * 0.36f, h * 0.20f)
      lineTo(w * 0.68f, h * 0.50f)
      lineTo(w * 0.36f, h * 0.80f)
    }
    drawPath(path, color = tint, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
  }
}

@Composable
private fun QwertyCurveMiniPreview(curveDeg: Float) {
  val keyFill = MaterialTheme.colorScheme.surfaceContainerHighest
  val fnFill = MaterialTheme.colorScheme.secondaryContainer
  val enterFill = MaterialTheme.colorScheme.primary
  val borderColor = MaterialTheme.colorScheme.outlineVariant

  Canvas(
    modifier = Modifier
      .fillMaxWidth()
      .height(104.dp)
      .padding(horizontal = 16.dp, vertical = 10.dp),
  ) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@Canvas

    val rows = listOf(
      List(10) { 1f },
      List(10) { 1f },
      List(9) { 1f },
      listOf(1.45f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 1.45f),
      listOf(1.4f, 1.2f, 0.9f, 3.8f, 0.9f, 1.8f),
    )
    val gap = 2.5.dp.toPx()
    val cr = CornerRadius(3.dp.toPx(), 3.dp.toPx())
    val stroke = Stroke(width = 0.75.dp.toPx())
    val clampedDeg = curveDeg.coerceIn(0f, 24f)

    if (clampedDeg <= 0.5f) {
      val rowH = (h - 4f * gap) / 5f
      rows.forEachIndexed { rIdx, weights ->
        val y0 = rIdx * (rowH + gap)
        val totalW = weights.sum()
        val sideInset = if (rIdx == 2) w * 0.05f else 0f
        val usableW = w - sideInset * 2f - (weights.size - 1) * gap
        var x = sideInset
        weights.forEachIndexed { kIdx, wt ->
          val kw = usableW * (wt / totalW)
          val fill = when {
            rIdx == 4 && kIdx == weights.lastIndex -> enterFill
            rIdx == 3 && (kIdx == 0 || kIdx == weights.lastIndex) -> fnFill
            rIdx == 4 && kIdx <= 1 -> fnFill
            else -> keyFill
          }
          drawRoundRect(fill, Offset(x, y0), Size(kw, rowH), cr)
          drawRoundRect(borderColor, Offset(x, y0), Size(kw, rowH), cr, style = stroke)
          x += kw + gap
        }
      }
      return@Canvas
    }

    val tanMax = kotlin.math.tan(Math.toRadians(clampedDeg.toDouble())).toFloat()
    val baseRowH = ((h - 4f * gap) / 5.7f).coerceIn(8.dp.toPx(), 15.dp.toPx())
    val sag = ((w / kotlin.math.PI.toFloat()) * tanMax).coerceIn(0f, baseRowH * 1.15f)
    val maxSlope = sag * kotlin.math.PI.toFloat() / w
    val cosMaxTilt = 1f / kotlin.math.sqrt(1f + maxSlope * maxSlope)
    val rowPitch = max(baseRowH + gap, (baseRowH + gap * 0.75f) / cosMaxTilt)
    val contentH = sag + 4f * rowPitch + baseRowH
    val scale = (h / contentH).coerceAtMost(1f)
    val topOffset = (h - contentH * scale) * 0.5f
    val rowHScaled = baseRowH * scale
    val pitchScaled = rowPitch * scale
    val sagScaled = sag * scale

    fun curveY(x: Float): Float {
      val u = ((x / w) * 2f - 1f).coerceIn(-1f, 1f)
      return sagScaled * 0.5f * (1f + cos(kotlin.math.PI * u).toFloat())
    }

    fun slopeAt(x: Float): Float {
      val u = ((x / w) * 2f - 1f).coerceIn(-1f, 1f)
      return -(sagScaled * kotlin.math.PI.toFloat() / w) * sin(kotlin.math.PI * u).toFloat()
    }

    rows.forEachIndexed { rIdx, weights ->
      val rowMidY = topOffset + rowHScaled * 0.5f + rIdx * pitchScaled
      val sideInset = if (rIdx == 2) w * 0.05f else 0f
      val totalWeight = weights.sum()
      val usableW = (w - sideInset * 2f - (weights.size - 1) * gap).coerceAtLeast(20f)
      var x = sideInset
      weights.forEachIndexed { kIdx, wt ->
        val kw = usableW * (wt / totalWeight)
        val midX = x + kw * 0.5f
        val cy = rowMidY + curveY(midX)
        val rotDeg = Math.toDegrees(kotlin.math.atan(slopeAt(midX).toDouble())).toFloat()
        val fill = when {
          rIdx == 4 && kIdx == weights.lastIndex -> enterFill
          rIdx == 3 && (kIdx == 0 || kIdx == weights.lastIndex) -> fnFill
          rIdx == 4 && kIdx <= 1 -> fnFill
          else -> keyFill
        }
        rotate(degrees = rotDeg, pivot = Offset(midX, cy)) {
          drawRoundRect(
            color = fill,
            topLeft = Offset(midX - kw * 0.5f, cy - rowHScaled * 0.5f),
            size = Size(kw, rowHScaled),
            cornerRadius = cr,
          )
          drawRoundRect(
            color = borderColor,
            topLeft = Offset(midX - kw * 0.5f, cy - rowHScaled * 0.5f),
            size = Size(kw, rowHScaled),
            cornerRadius = cr,
            style = stroke,
          )
        }
        x += kw + gap
      }
    }
  }
}
