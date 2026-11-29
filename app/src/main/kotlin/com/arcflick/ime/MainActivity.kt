package com.arcflick.ime

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.arcflick.ime.engine.UserLearningStore
import com.arcflick.ime.ime.ArcFlickImeService
import com.arcflick.ime.model.ArcConfig
import com.arcflick.ime.model.ArcPreset
import com.arcflick.ime.model.CandidatePosition
import com.arcflick.ime.model.FlickPreviewStyle
import com.arcflick.ime.model.KeyboardThemePreset
import com.arcflick.ime.model.KeyboardThemes
import com.arcflick.ime.ui.theme.ArcFlickTheme
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      ArcFlickTheme {
        ArcFlickSetupScreen()
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ArcFlickSetupScreen() {
  val context = LocalContext.current
  var config by remember { mutableStateOf(ArcConfig.load(context)) }
  var testText by remember { mutableStateOf("") }
  var learningClearedNotice by remember { mutableStateOf(false) }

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

  fun update(transform: (ArcConfig) -> ArcConfig) {
    val next = transform(config)
    config = next
    ArcConfig.save(context, next)
  }

  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text("ArcFlick") },
        actions = {
          TextButton(onClick = { update { ArcConfig() } }) {
            Text("初期値に戻す")
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // 1. セットアップ & 試し打ち
      SettingsCard(title = "キーボードの有効化と試し打ち") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = {
              context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            },
            modifier = Modifier.weight(1f),
          ) {
            Text("IME設定を開く")
          }
          OutlinedButton(
            onClick = {
              val imm = context.getSystemService(InputMethodManager::class.java)
              imm?.showInputMethodPicker()
            },
            modifier = Modifier.weight(1f),
          ) {
            Text("キーボード切替")
          }
        }

        OutlinedTextField(
          value = testText,
          onValueChange = { testText = it },
          modifier = Modifier.fillMaxWidth(),
          label = { Text("試し打ちエリア（設定変更が即時反映されます）") },
          minLines = 2,
          maxLines = 4,
          trailingIcon = {
            if (testText.isNotEmpty()) {
              TextButton(onClick = { testText = "" }) {
                Text("クリア")
              }
            }
          },
        )
      }

      // 2. キーボードテーマ
      SettingsCard(title = "キーボードテーマ") {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          KeyboardThemePreset.entries.forEach { theme ->
            val previewPalette = KeyboardThemes.resolve(context, theme)
            FilterChip(
              selected = config.themePreset == theme,
              onClick = { update { it.copy(themePreset = theme) } },
              leadingIcon = {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                  Box(
                    modifier = Modifier
                      .size(10.dp)
                      .clip(CircleShape)
                      .background(Color(previewPalette.background))
                      .border(0.8.dp, Color(previewPalette.keyBorder), CircleShape),
                  )
                  Box(
                    modifier = Modifier
                      .size(10.dp)
                      .clip(CircleShape)
                      .background(Color(previewPalette.accent)),
                  )
                }
              },
              label = { Text(theme.label) },
            )
          }
        }

        SliderRow(
          label = "キーの不透明度",
          value = config.keyOpacityPercent.toFloat(),
          valueRange = 20f..100f,
          valueText = "${config.keyOpacityPercent}%",
          onValueChange = { v ->
            val stepped = ((v / 5f).roundToInt() * 5).coerceIn(20, 100)
            update { it.copy(keyOpacityPercent = stepped) }
          },
        )
      }

      // 3. レイアウト & サイズ
      SettingsCard(title = "レイアウト & サイズ") {
        Text(
          text = "プリセット",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          ArcPreset.entries.forEach { preset ->
            OutlinedButton(onClick = { update { it.applyPreset(preset) } }) {
              Text(preset.label)
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = config.isRightHanded,
            onClick = { update { it.copy(isRightHanded = true) } },
            label = { Text("右手モード") },
          )
          FilterChip(
            selected = !config.isRightHanded,
            onClick = { update { it.copy(isRightHanded = false) } },
            label = { Text("左手モード") },
          )
        }

        SliderRow(
          label = "扇形の傾き（1列あたり）",
          value = config.columnTiltDeg,
          valueRange = 0f..8f,
          valueText = if (config.columnTiltDeg <= 0.2f) {
            "0.0° (フラット)"
          } else {
            String.format(Locale.US, "%.1f° (全体 %.0f°)", config.columnTiltDeg, config.columnTiltDeg * 4f)
          },
          onValueChange = { v -> update { it.copy(columnTiltDeg = v) } },
        )

        if (config.columnTiltDeg <= 0.2f) {
          ToggleRow(
            title = "フラット時に画面幅いっぱい（フルサイズ）",
            subtitle = "通常の横幅いっぱいのフリックキーボードとして使います",
            checked = config.flatFullWidth,
            onCheckedChange = { v -> update { it.copy(flatFullWidth = v) } },
          )
        }

        if (!(config.columnTiltDeg <= 0.2f && config.flatFullWidth)) {
          SliderRow(
            label = "キーの幅",
            value = config.keyWidthDp,
            valueRange = 44f..76f,
            valueText = "${config.keyWidthDp.roundToInt()} dp",
            onValueChange = { v -> update { it.copy(keyWidthDp = v) } },
          )
        }

        SliderRow(
          label = "キーの高さ",
          value = config.keyHeightDp,
          valueRange = 40f..68f,
          valueText = "${config.keyHeightDp.roundToInt()} dp",
          onValueChange = { v -> update { it.copy(keyHeightDp = v) } },
        )

        SliderRow(
          label = "キー間隔",
          value = config.keyGapDp,
          valueRange = 2f..12f,
          valueText = "${config.keyGapDp.roundToInt()} dp",
          onValueChange = { v -> update { it.copy(keyGapDp = v) } },
        )

        SliderRow(
          label = "端からの横余白",
          value = config.horizontalMarginDp,
          valueRange = 0f..36f,
          valueText = "${config.horizontalMarginDp.roundToInt()} dp",
          onValueChange = { v -> update { it.copy(horizontalMarginDp = v) } },
        )

        SliderRow(
          label = "下端の余白",
          value = config.bottomMarginDp,
          valueRange = 0f..40f,
          valueText = "${config.bottomMarginDp.roundToInt()} dp",
          onValueChange = { v -> update { it.copy(bottomMarginDp = v) } },
        )
      }

      // 4. 変換・フリック・学習
      SettingsCard(title = "変換・フリック・学習") {
        Text(
          text = "変換候補の表示位置",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          CandidatePosition.entries.forEach { pos ->
            FilterChip(
              selected = config.candidatePosition == pos,
              onClick = { update { it.copy(candidatePosition = pos) } },
              label = { Text(pos.label) },
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = config.candidateBarRows == 1,
            onClick = { update { it.copy(candidateBarRows = 1) } },
            label = { Text("上部候補: 1段") },
          )
          FilterChip(
            selected = config.candidateBarRows == 2,
            onClick = { update { it.copy(candidateBarRows = 2) } },
            label = { Text("上部候補: 2段") },
          )
        }

        Text(
          text = "フリックプレビュー表示",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          FlickPreviewStyle.entries.forEach { style ->
            FilterChip(
              selected = config.flickPreviewStyle == style,
              onClick = { update { it.copy(flickPreviewStyle = style) } },
              label = { Text(style.label) },
            )
          }
        }

        SliderRow(
          label = "フリックプレビューの浮かせ高さ（ボタン上端から）",
          value = config.flickPreviewOffsetDp.coerceIn(0f, 36f),
          valueRange = 0f..36f,
          valueText = "${config.flickPreviewOffsetDp.coerceIn(0f, 36f).roundToInt()} dp",
          onValueChange = { v -> update { it.copy(flickPreviewOffsetDp = v) } },
        )

        SliderRow(
          label = "フリック判定距離",
          value = config.flickThresholdDp,
          valueRange = 12f..40f,
          valueText = "${config.flickThresholdDp.roundToInt()} dp",
          onValueChange = { v -> update { it.copy(flickThresholdDp = v) } },
        )

        ToggleRow(
          title = "扇形の角度に沿ってフリック判定",
          subtitle = "ON: 各キーの傾きに合わせて判定 / OFF: 画面の上下左右",
          checked = config.alignFlickToArc,
          onCheckedChange = { v -> update { it.copy(alignFlickToArc = v) } },
        )

        ToggleRow(
          title = "扇形ガイド弧を表示",
          subtitle = "カーブの曲率ラインをうっすら表示します",
          checked = config.showThumbGuide,
          onCheckedChange = { v -> update { it.copy(showThumbGuide = v) } },
        )

        ToggleRow(
          title = "キー操作アニメーション",
          subtitle = "押下バウンス・波紋・プレビューのポップ演出",
          checked = config.enableAnimations,
          onCheckedChange = { v -> update { it.copy(enableAnimations = v) } },
        )

        ToggleRow(
          title = "入力・変換の学習機能",
          subtitle = "ON: よく使う変換候補を自動で上位に学習 / OFF: 履歴を記録しない",
          checked = config.enableLearning,
          onCheckedChange = { v -> update { it.copy(enableLearning = v) } },
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          OutlinedButton(
            onClick = {
              UserLearningStore(context).clear()
              val prefs = ArcConfig.prefs(context)
              val nextSeq = prefs.getInt(ArcFlickImeService.KEY_LEARNING_CLEAR_SEQ, 0) + 1
              prefs.edit().putInt(ArcFlickImeService.KEY_LEARNING_CLEAR_SEQ, nextSeq).apply()
              learningClearedNotice = true
            },
          ) {
            Text("学習履歴をリセット")
          }
          if (learningClearedNotice) {
            Text(
              text = "リセットしました",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      // 5. プライバシー・ライセンス情報
      SettingsCard(title = "プライバシー・ライセンス") {
        Text(
          text = "ArcFlick はインターネット権限（INTERNET）を使用しない完全オフライン設計です。入力内容・クリップボード履歴・学習データは端末内のみに保存されます。",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "かな漢字変換エンジン: Google Mozc（BSD-3-Clause License）",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Spacer(modifier = Modifier.height(24.dp))
    }
  }
}

@Composable
private fun SettingsCard(
  title: String,
  content: @Composable ColumnScope.() -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
      )
      content()
    }
  }
}

@Composable
private fun ToggleRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
      Text(text = title, style = MaterialTheme.typography.bodyMedium)
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Switch(checked = checked, onCheckedChange = onCheckedChange)
  }
}

@Composable
private fun SliderRow(
  label: String,
  value: Float,
  valueRange: ClosedFloatingPointRange<Float>,
  valueText: String,
  onValueChange: (Float) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(text = label, style = MaterialTheme.typography.bodyMedium)
      Text(
        text = valueText,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
      )
    }
    Slider(
      value = value,
      onValueChange = onValueChange,
      valueRange = valueRange,
    )
  }
}
