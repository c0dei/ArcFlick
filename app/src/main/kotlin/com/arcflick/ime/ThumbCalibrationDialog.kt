package com.arcflick.ime

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.arcflick.ime.model.ArcConfig
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private data class CalibrationResult(
  val isRightHanded: Boolean,
  val columnTiltDeg: Float,
  val keyWidthDp: Float,
  val keyHeightDp: Float,
  val horizontalMarginDp: Float,
)

@Composable
fun ThumbCalibrationDialog(
  currentConfig: ArcConfig,
  onApply: (ArcConfig) -> Unit,
  onDismiss: () -> Unit,
) {
  val density = LocalDensity.current
  val strokes = remember { mutableStateListOf<List<Offset>>() }
  var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
  var canvasSize by remember { mutableStateOf(IntSize.Zero) }

  val targetStrokes = 3
  val result = remember(strokes.size, canvasSize) {
    if (strokes.size >= targetStrokes && canvasSize.width > 0 && canvasSize.height > 0) {
      computeCalibration(strokes, canvasSize, density.density)
    } else {
      null
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(
      usePlatformDefaultWidth = false,
      decorFitsSystemWindows = false,
    ),
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(Color.Black.copy(alpha = 0.52f))
        .clickable(
          interactionSource = remember { MutableInteractionSource() },
          indication = null,
          onClick = onDismiss,
        ),
      contentAlignment = Alignment.BottomCenter,
    ) {
      // 画面最下部（実際のキーボード位置）にぴったり配置するボトムシート型パネル
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = {},
          ),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        ) {
          // 上部ヘッダー＆操作ボタン
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 20.dp, vertical = 14.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "親指キャリブレーション",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Row(verticalAlignment = Alignment.CenterVertically) {
                if (strokes.isNotEmpty()) {
                  OutlinedButton(
                    onClick = {
                      strokes.clear()
                      currentStroke = emptyList()
                    },
                  ) {
                    Text("やり直す")
                  }
                  Spacer(modifier = Modifier.padding(horizontal = 3.dp))
                }
                if (result != null) {
                  Button(
                    onClick = {
                      onApply(
                        currentConfig.copy(
                          isRightHanded = result.isRightHanded,
                          columnTiltDeg = result.columnTiltDeg,
                          keyWidthDp = result.keyWidthDp,
                          keyHeightDp = result.keyHeightDp,
                          horizontalMarginDp = result.horizontalMarginDp,
                          flatFullWidth = false,
                        ),
                      )
                      onDismiss()
                    },
                  ) {
                    Text("適用")
                  }
                } else {
                  TextButton(onClick = onDismiss) {
                    Text("閉じる")
                  }
                }
              }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = if (result == null) {
                "普段の片手持ちのまま、下のキーボード領域を親指で自然な弧を描くように左右へ ${targetStrokes} 回なぞってください（残り ${(targetStrokes - strokes.size).coerceAtLeast(0)} 回）。"
              } else {
                val handLabel = if (result.isRightHanded) "右手モード" else "左手モード"
                String.format(
                  Locale.US,
                  "おすすめ（%s）：傾き %.1f° / キー幅 %d dp / 高さ %d dp / 横余白 %d dp",
                  handLabel,
                  result.columnTiltDeg,
                  result.keyWidthDp.roundToInt(),
                  result.keyHeightDp.roundToInt(),
                  result.horizontalMarginDp.roundToInt(),
                )
              },
              style = MaterialTheme.typography.bodySmall,
              color = if (result != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          val primaryColor = MaterialTheme.colorScheme.primary
          val strokeMuted = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
          val borderColor = MaterialTheme.colorScheme.outlineVariant

          // 実際のキーボードと同じ位置・幅（画面下端フル幅・高さ 270dp）のなぞりエリア
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .height(270.dp)
              .padding(horizontal = 8.dp, vertical = 8.dp)
              .clip(RoundedCornerShape(18.dp))
              .background(MaterialTheme.colorScheme.surfaceContainerLow)
              .border(1.dp, borderColor, RoundedCornerShape(18.dp))
              .onSizeChanged { canvasSize = it }
              .pointerInput(strokes.size) {
                detectDragGestures(
                  onDragStart = { offset ->
                    if (strokes.size < targetStrokes) {
                      currentStroke = listOf(offset)
                    }
                  },
                  onDrag = { change, _ ->
                    if (strokes.size < targetStrokes) {
                      change.consume()
                      currentStroke = currentStroke + change.position
                    }
                  },
                  onDragEnd = {
                    if (strokes.size < targetStrokes && currentStroke.size >= 5) {
                      strokes.add(currentStroke)
                    }
                    currentStroke = emptyList()
                  },
                  onDragCancel = {
                    currentStroke = emptyList()
                  },
                )
              },
            contentAlignment = Alignment.Center,
          ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
              val drawStroke: (List<Offset>, Color, Float) -> Unit = { pts, color, width ->
                if (pts.size >= 2) {
                  val path = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 1 until pts.size) {
                      lineTo(pts[i].x, pts[i].y)
                    }
                  }
                  drawPath(
                    path = path,
                    color = color,
                    style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round),
                  )
                }
              }
              for (s in strokes) {
                drawStroke(s, strokeMuted, 10f)
              }
              if (currentStroke.isNotEmpty()) {
                drawStroke(currentStroke, primaryColor, 12f)
              }
            }

            if (strokes.isEmpty() && currentStroke.isEmpty()) {
              Text(
                text = "キーボード位置で親指を左右になぞる",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
              )
            }
          }
        }
      }
    }
  }
}

private fun computeCalibration(
  strokes: List<List<Offset>>,
  canvasSize: IntSize,
  density: Float,
): CalibrationResult {
  val allPts = strokes.flatten()
  val meanX = allPts.map { it.x }.average().toFloat()
  val isRightHanded = meanX >= canvasSize.width * 0.5f

  val minX = allPts.minOf { it.x }
  val maxX = allPts.maxOf { it.x }
  val minY = allPts.minOf { it.y }
  val maxY = allPts.maxOf { it.y }

  val spanXDp = (maxX - minX) / density
  val spanYDp = (maxY - minY) / density

  val curvatures = strokes.mapNotNull { pts ->
    if (pts.size < 5) return@mapNotNull null
    val p0 = pts.first()
    val p1 = pts.last()
    val chordX = abs(p1.x - p0.x)
    if (chordX < 40f * density) return@mapNotNull null
    val mid = pts[pts.size / 2]
    val chordMidY = (p0.y + p1.y) * 0.5f
    abs(chordMidY - mid.y) / chordX
  }
  val avgCurvature = if (curvatures.isNotEmpty()) curvatures.average().toFloat() else 0.12f
  val rawTilt = (1.5f + avgCurvature * 14f).coerceIn(1.5f, 5.0f)
  val steppedTilt = (rawTilt * 2f).roundToInt() / 2f

  val keyWidthDp = (spanXDp / 4.6f).coerceIn(48f, 66f).roundToInt().toFloat()
  val keyHeightDp = (spanYDp / 2.2f).coerceIn(46f, 58f).roundToInt().toFloat()

  val edgeDistPx = if (isRightHanded) (canvasSize.width - maxX) else minX
  val hMarginDp = (edgeDistPx / density).coerceIn(6f, 16f).roundToInt().toFloat()

  return CalibrationResult(
    isRightHanded = isRightHanded,
    columnTiltDeg = steppedTilt,
    keyWidthDp = keyWidthDp,
    keyHeightDp = keyHeightDp,
    horizontalMarginDp = hMarginDp,
  )
}
