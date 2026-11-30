package com.arcflick.ime.ime

import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import com.arcflick.ime.MainActivity
import com.arcflick.ime.engine.ConversionCandidate
import com.arcflick.ime.engine.ConversionEngine
import com.arcflick.ime.engine.InlineConversionProvider
import com.arcflick.ime.engine.MozcConversionEngine
import com.arcflick.ime.model.ArcConfig
import com.arcflick.ime.model.CandidatePosition
import com.arcflick.ime.model.ClipboardHistoryManager
import com.arcflick.ime.model.FlickDirection
import com.arcflick.ime.model.FlickKey
import com.arcflick.ime.model.InputMode
import com.arcflick.ime.model.JapaneseFlickLayout
import com.arcflick.ime.model.KeyboardBackgroundResolver
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes
import com.arcflick.ime.model.LandscapeLayoutMode
import com.arcflick.ime.model.UserDictionaryStore

class ArcFlickImeService : InputMethodService(), ArcKeyboardView.Listener {

  private var candidateBarView: CandidateBarView? = null
  private var keyboardAreaFrame: FrameLayout? = null
  private var backgroundImageView: ImageView? = null
  private var backgroundDimView: View? = null
  private var arcKeyboardView: ArcKeyboardView? = null
  private var qwertyKeyboardView: QwertyKeyboardView? = null
  private var sideCandidateListView: SideCandidateListView? = null
  private var candidateGridOverlayView: CandidateGridOverlayView? = null
  private var calendarPanelView: CalendarPanelView? = null
  private var emojiPanelView: EmojiPanelView? = null
  private var symbolPanelView: SymbolPanelView? = null
  private var clipboardPanelView: ClipboardPanelView? = null
  private var textEditPanelView: TextEditPanelView? = null
  private var candidateActionOverlayView: CandidateActionOverlayView? = null
  private var previewPopup: FlickPreviewPopup? = null

  private lateinit var conversionEngine: ConversionEngine
  private lateinit var clipboardManager: ClipboardHistoryManager

  private var currentConfig: ArcConfig = ArcConfig()
  private var currentPalette: KeyboardPalette = KeyboardThemes.DARK
  /** true = QWERTY（英字＋2ページ記号）、false = 扇形 12 キー（かな/英字12/数字12） */
  private var isQwertyMode: Boolean = false
  /** 横画面で自動 QWERTY へ切り替えた場合に縦画面復帰時に戻すための記憶フラグ */
  private var autoSwitchedQwertyInLandscape: Boolean = false
  private var portraitQwertyBeforeLandscape: Boolean = false
  private var inputMode: InputMode = InputMode.KANA
  private val composingReading = StringBuilder()
  /** 未確定文字列内の変換区切り位置（1..composingReading.length）。矢印キーで任意位置に調整可能。 */
  private var composingSplitIndex: Int = 0
  private var currentCandidates: List<ConversionCandidate> = emptyList()
  private var selectedCandidateIndex: Int = 0
  /** 変換キーで候補を明示選択中かどうか */
  private var isSelectingCandidate: Boolean = false
  private var isCandidateGridExpanded: Boolean = false
  private var isCalendarPanelOpen: Boolean = false
  private var isEmojiPanelOpen: Boolean = false
  private var isSymbolPanelOpen: Boolean = false
  private var isClipboardOpen: Boolean = false
  private var isTextEditOpen: Boolean = false
  /** ツールバー左ステータス欄タップで切り替える手動シークレットモード（学習＆クリップボード記録を一時停止） */
  private var manualSecretMode: Boolean = false
  /** `=` 入力直後のインライン計算結果候補を表示中かどうか */
  private var isShowingFormulaCandidates: Boolean = false

  // ⌫ 左スワイプ一括削除の状態
  private var swipeDeleteActive: Boolean = false
  private var swipeDeleteWasComposing: Boolean = false
  private var swipeDeleteComposingBackup: String = ""
  private var swipeDeleteComposingSplitBackup: Int = 0
  private var swipeDeleteAnchorEnd: Int = -1
  private var swipeDeleteBoundaries: List<Int> = emptyList()
  private var swipeDeleteCurrentSteps: Int = 0

  private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
    if (key == KEY_LEARNING_CLEAR_SEQ) {
      if (::conversionEngine.isInitialized) {
        conversionEngine.clearLearningHistory()
      }
      return@OnSharedPreferenceChangeListener
    }
    applyConfig(ArcConfig.load(this))
  }

  override fun onCreate() {
    super.onCreate()
    currentConfig = ArcConfig.load(this)
    conversionEngine = MozcConversionEngine(this).apply {
      setLearningEnabled(currentConfig.enableLearning)
    }
    clipboardManager = ClipboardHistoryManager(this).apply {
      onChanged = {
        clipboardPanelView?.setItems(getItems())
      }
      startListening()
    }
    ArcConfig.prefs(this).registerOnSharedPreferenceChangeListener(prefsListener)
  }

  override fun onDestroy() {
    previewPopup?.hide()
    ArcConfig.prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
    clipboardManager.stopListening()
    conversionEngine.close()
    super.onDestroy()
  }

  override fun onCreateInputView(): View {
    val rootFrame = FrameLayout(this).apply {
      layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      )
    }

    val mainColumn = LinearLayout(this).apply {
      orientation = LinearLayout.VERTICAL
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      )
    }

    val topBarSpacer = View(this).apply {
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        dp(46f),
      )
    }

    var latestKbHeightPx = 0
    var latestBarCollapsedHeightPx = dp(46f)

    val topBar = CandidateBarView(this).apply {
      onCandidateSelected = { _, candidate -> commitCandidate(candidate) }
      onCandidateLongPressed = { candidate -> openCandidateActionOverlay(candidate) }
      onToggleSecretMode = { toggleManualSecretMode() }
      onToggleExpand = { toggleCandidateGrid() }
      onToggleCalendar = { toggleCalendarPanel() }
      onToggleEmoji = { toggleEmojiPanel() }
      onToggleSymbols = { toggleSymbolPanel() }
      onToggleClipboard = { toggleClipboardPanel() }
      onToggleTextEdit = { toggleTextEditPanel() }
      onToggleHand = { onToggleHand() }
      onOpenSettings = { openSettingsActivity() }
      onCollapsedHeightChanged = { collapsedH ->
        latestBarCollapsedHeightPx = collapsedH
        val lp = topBarSpacer.layoutParams
        if (lp.height != collapsedH) {
          lp.height = collapsedH
          topBarSpacer.layoutParams = lp
        }
        if (latestKbHeightPx > 0) {
          setExpandedTargetHeight(collapsedH + latestKbHeightPx)
          candidateActionOverlayView?.let { ov ->
            val ovLp = ov.layoutParams
            val totalH = collapsedH + latestKbHeightPx
            if (ovLp.height != totalH) {
              ovLp.height = totalH
              ov.layoutParams = ovLp
            }
          }
        }
      }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        dp(46f),
        Gravity.TOP,
      )
    }
    candidateBarView = topBar

    val kbArea = FrameLayout(this).apply {
      layoutParams = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      )
    }
    keyboardAreaFrame = kbArea

    previewPopup = FlickPreviewPopup(this)

    val arcKb = ArcKeyboardView(this).apply {
      listener = this@ArcFlickImeService
      previewListener = object : ArcKeyboardView.PreviewListener {
        override fun onShowFlickPreview(
          key: FlickKey,
          keyCenterXInKeyboard: Float,
          keyTopYInKeyboard: Float,
          rotationDeg: Float,
          direction: FlickDirection,
        ) {
          previewPopup?.showFlick(
            anchorView = this@apply,
            key = key,
            keyCenterXInAnchor = keyCenterXInKeyboard,
            keyTopYInAnchor = keyTopYInKeyboard,
            rotationDeg = rotationDeg,
            rotateWithArc = currentConfig.rotatePreviewWithArc,
            dir = direction,
            style = currentConfig.flickPreviewStyle,
            clearanceDp = currentConfig.flickPreviewOffsetDp.coerceIn(0f, 36f),
            animate = currentConfig.enableAnimations,
          )
        }

        override fun onHidePreview() {
          previewPopup?.hide()
        }
      }
      onSideSpaceChanged = { sideWidthPx, isRightHanded ->
        updateSideCandidateLayout(sideWidthPx, isRightHanded)
      }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      )
    }
    arcKeyboardView = arcKb

    val qwertyKb = QwertyKeyboardView(this).apply {
      visibility = View.GONE
      listener = object : QwertyKeyboardView.Listener {
        override fun onCommitText(text: String) {
          commitCurrentComposing()
          currentInputConnection?.commitText(text, 1)
          if (text == "=" || text == "＝") {
            checkInlineFormulaCandidates()
          } else if (isShowingFormulaCandidates) {
            clearFormulaCandidates()
          }
        }
        override fun onBackspace() = this@ArcFlickImeService.onBackspace()
        override fun onSwipeDeleteStart() = this@ArcFlickImeService.onSwipeDeleteStart()
        override fun onSwipeDeleteUpdate(stepsLeft: Int) = this@ArcFlickImeService.onSwipeDeleteUpdate(stepsLeft)
        override fun onSwipeDeleteCommit() = this@ArcFlickImeService.onSwipeDeleteCommit()
        override fun onSwipeDeleteCancel() = this@ArcFlickImeService.onSwipeDeleteCancel()
        override fun onSpace() = this@ArcFlickImeService.onSpace()
        override fun onCursorLeft() = this@ArcFlickImeService.onCursorLeft()
        override fun onCursorRight() = this@ArcFlickImeService.onCursorRight()
        override fun onEnter() = this@ArcFlickImeService.onEnter()
        override fun onSwitchToArc12() {
          isQwertyMode = false
          updateKeyboardVisibility()
          updateStatusLabel()
        }
      }
      previewListener = object : QwertyKeyboardView.PreviewListener {
        override fun onShowSinglePreview(label: String, xInKeyboard: Float, yInKeyboard: Float) {
          previewPopup?.showSingleKey(
            anchorView = this@apply,
            label = label,
            keyCenterXInAnchor = xInKeyboard,
            keyTopYInAnchor = yInKeyboard - dp(22f),
            clearanceDp = currentConfig.flickPreviewOffsetDp.coerceIn(0f, 36f),
            animate = currentConfig.enableAnimations,
          )
        }
        override fun onHidePreview() {
          previewPopup?.hide()
        }
      }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
      )
    }
    qwertyKeyboardView = qwertyKb

    val sideList = SideCandidateListView(this).apply {
      visibility = View.GONE
      onCandidateSelected = { _, candidate -> commitCandidate(candidate) }
      onCandidateLongPressed = { candidate -> openCandidateActionOverlay(candidate) }
      layoutParams = FrameLayout.LayoutParams(
        dp(220f),
        0,
        Gravity.START or Gravity.TOP,
      )
    }
    sideCandidateListView = sideList

    val gridOverlay = CandidateGridOverlayView(this).apply {
      visibility = View.GONE
      onCandidateSelected = { _, candidate -> commitCandidate(candidate) }
      onCandidateLongPressed = { candidate -> openCandidateActionOverlay(candidate) }
      onClose = { setCandidateGridExpanded(false) }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    candidateGridOverlayView = gridOverlay

    val calPanel = CalendarPanelView(this).apply {
      visibility = View.GONE
      onDateSelected = { formatted ->
        commitCurrentComposing(commitAll = true)
        currentInputConnection?.commitText(formatted, 1)
      }
      onBackspace = { this@ArcFlickImeService.onBackspace() }
      onClose = { setCalendarPanelOpen(false) }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    calendarPanelView = calPanel

    val emojiPanel = EmojiPanelView(this).apply {
      visibility = View.GONE
      onEmojiSelected = { emoji ->
        commitCurrentComposing(commitAll = true)
        currentInputConnection?.commitText(emoji, 1)
      }
      onBackspace = { this@ArcFlickImeService.onBackspace() }
      onClose = { setEmojiPanelOpen(false) }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    emojiPanelView = emojiPanel

    val symPanel = SymbolPanelView(this).apply {
      visibility = View.GONE
      onSymbolSelected = { sym ->
        commitCurrentComposing(commitAll = true)
        currentInputConnection?.commitText(sym, 1)
      }
      onBackspace = { this@ArcFlickImeService.onBackspace() }
      onClose = { setSymbolPanelOpen(false) }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    symbolPanelView = symPanel

    val clipPanel = ClipboardPanelView(this).apply {
      visibility = View.GONE
      onPasteText = { text ->
        commitCurrentComposing()
        currentInputConnection?.commitText(text, 1)
        setClipboardPanelOpen(false)
      }
      onTogglePin = { text -> clipboardManager.togglePin(text) }
      onDeleteItem = { text -> clipboardManager.remove(text) }
      onSaveAsSnippet = { text ->
        UserDictionaryStore.addSnippet(this@ArcFlickImeService, "", text)
        clipboardPanelView?.setSnippets(UserDictionaryStore.getSnippets(this@ArcFlickImeService))
      }
      onDeleteSnippet = { id ->
        UserDictionaryStore.removeSnippet(this@ArcFlickImeService, id)
        clipboardPanelView?.setSnippets(UserDictionaryStore.getSnippets(this@ArcFlickImeService))
      }
      onClearUnpinned = { clipboardManager.clearUnpinned() }
      onClose = { setClipboardPanelOpen(false) }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    clipboardPanelView = clipPanel

    val editPanel = TextEditPanelView(this).apply {
      visibility = View.GONE
      onMoveCursor = { dir, selecting -> performTextEditMove(dir, selecting) }
      onSelectAll = {
        commitCurrentComposing(commitAll = true)
        currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
      }
      onCopy = {
        commitCurrentComposing(commitAll = true)
        currentInputConnection?.performContextMenuAction(android.R.id.copy)
      }
      onCut = {
        commitCurrentComposing(commitAll = true)
        currentInputConnection?.performContextMenuAction(android.R.id.cut)
      }
      onPaste = {
        commitCurrentComposing(commitAll = true)
        currentInputConnection?.performContextMenuAction(android.R.id.paste)
      }
      onUndo = { performTextEditUndoRedo(isRedo = false) }
      onRedo = { performTextEditUndoRedo(isRedo = true) }
      onClearSelection = { clearCurrentSelection() }
      onBackspace = { this@ArcFlickImeService.onBackspace() }
      onClose = { setTextEditPanelOpen(false) }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    textEditPanelView = editPanel

    val actionOverlay = CandidateActionOverlayView(this).apply {
      visibility = View.GONE
      onRemoveLearning = { reading, candidateText ->
        conversionEngine.removeLearningCandidate(reading, candidateText)
        dismissCandidateActionOverlay()
        if (composingReading.isNotEmpty()) {
          refreshCandidates()
        }
      }
      onAddUserDict = { reading, candidateText ->
        UserDictionaryStore.addDictEntry(this@ArcFlickImeService, reading, candidateText)
        dismissCandidateActionOverlay()
        if (composingReading.isNotEmpty()) {
          refreshCandidates()
        }
      }
      onSaveSnippet = { candidateText ->
        UserDictionaryStore.addSnippet(this@ArcFlickImeService, "", candidateText)
        clipboardPanelView?.setSnippets(UserDictionaryStore.getSnippets(this@ArcFlickImeService))
        dismissCandidateActionOverlay()
      }
      onDismiss = { dismissCandidateActionOverlay() }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    candidateActionOverlayView = actionOverlay

    val bgImage = ImageView(this).apply {
      scaleType = ImageView.ScaleType.CENTER_CROP
      visibility = View.GONE
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    backgroundImageView = bgImage

    val bgDim = View(this).apply {
      visibility = View.GONE
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    backgroundDimView = bgDim

    // キーボード本体の実高さに合わせて各オーバーレイパネルの高さを同期する
    val syncKbOverlayHeight = View.OnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
      val h = bottom - top
      if (h > 0 && v.visibility == View.VISIBLE) {
        latestKbHeightPx = h
        kbArea.post {
          for (child in listOf(bgImage, bgDim, sideList, gridOverlay, calPanel, emojiPanel, symPanel, clipPanel, editPanel)) {
            val lp = child.layoutParams
            if (lp.height != h) {
              lp.height = h
              child.layoutParams = lp
            }
          }
          val totalH = latestBarCollapsedHeightPx + h
          topBar.setExpandedTargetHeight(totalH)
          val ovLp = actionOverlay.layoutParams
          if (ovLp.height != totalH) {
            ovLp.height = totalH
            actionOverlay.layoutParams = ovLp
          }
        }
      }
    }
    arcKb.addOnLayoutChangeListener(syncKbOverlayHeight)
    qwertyKb.addOnLayoutChangeListener(syncKbOverlayHeight)

    // 背景画像・暗さオーバーレイを最背面、その上に横並び候補・キーボード本体を配置
    kbArea.addView(bgImage)
    kbArea.addView(bgDim)
    kbArea.addView(sideList)
    kbArea.addView(arcKb)
    kbArea.addView(qwertyKb)
    kbArea.addView(gridOverlay)
    kbArea.addView(calPanel)
    kbArea.addView(emojiPanel)
    kbArea.addView(symPanel)
    kbArea.addView(clipPanel)
    kbArea.addView(editPanel)

    mainColumn.addView(topBarSpacer)
    mainColumn.addView(kbArea)
    rootFrame.addView(mainColumn)
    // 上部候補バーは rootFrame 上端に重ね、展開時に上端を動かさず下方向（キーボード領域）へ広がる
    rootFrame.addView(topBar)
    rootFrame.addView(actionOverlay)

    applyConfig(ArcConfig.load(this))
    return rootFrame
  }

  private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

  private fun applyConfig(config: ArcConfig) {
    currentConfig = config
    if (::conversionEngine.isInitialized) {
      conversionEngine.setLearningEnabled(effectiveLearningEnabled())
    }
    if (::clipboardManager.isInitialized) {
      clipboardManager.captureEnabled = !manualSecretMode
    }
    val palette = KeyboardThemes.resolve(this, config.themePreset)
    currentPalette = palette
    keyboardAreaFrame?.setBackgroundColor(palette.background)
    candidateBarView?.applyTheme(palette)
    candidateBarView?.applyTypography(config.fontFamily, config.fontScalePercent, config.customFontSeq)
    candidateBarView?.setRowCount(config.candidateBarRows)
    val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (isLandscape && config.landscapeLayoutMode == LandscapeLayoutMode.QWERTY) {
      if (!autoSwitchedQwertyInLandscape) {
        portraitQwertyBeforeLandscape = isQwertyMode
        autoSwitchedQwertyInLandscape = true
      }
      isQwertyMode = true
    } else if (autoSwitchedQwertyInLandscape) {
      isQwertyMode = portraitQwertyBeforeLandscape
      autoSwitchedQwertyInLandscape = false
    }

    val effectiveArcConfig = if (isLandscape && config.landscapeLayoutMode == LandscapeLayoutMode.FLAT_FULL) {
      config.copy(columnTiltDeg = 0f, flatFullWidth = true)
    } else {
      config
    }

    val bgBmp = if (config.enableBackgroundImage) KeyboardBackgroundResolver.loadBitmap(this) else null
    val hasBg = bgBmp != null
    backgroundImageView?.apply {
      if (hasBg) {
        setImageBitmap(bgBmp)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          val blur = config.backgroundBlurRadius.coerceIn(0, 24).toFloat()
          setRenderEffect(
            if (blur > 0.5f) {
              RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
            } else {
              null
            },
          )
        }
        visibility = View.VISIBLE
      } else {
        setImageDrawable(null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          setRenderEffect(null)
        }
        visibility = View.GONE
      }
    }
    backgroundDimView?.apply {
      if (hasBg) {
        val dimAlpha = (config.backgroundDimPercent.coerceIn(0, 85) * 255 / 100).coerceIn(0, 220)
        setBackgroundColor(Color.argb(dimAlpha, 0, 0, 0))
        visibility = View.VISIBLE
      } else {
        visibility = View.GONE
      }
    }

    arcKeyboardView?.setHasBackgroundImage(hasBg)
    arcKeyboardView?.applyTheme(palette)
    arcKeyboardView?.updateConfig(effectiveArcConfig)
    qwertyKeyboardView?.setHasBackgroundImage(hasBg)
    qwertyKeyboardView?.applyTheme(palette)
    qwertyKeyboardView?.updateConfig(config)
    sideCandidateListView?.applyTheme(palette)
    sideCandidateListView?.applyTypography(config.fontFamily, config.fontScalePercent, config.customFontSeq)
    candidateGridOverlayView?.applyTheme(palette)
    candidateGridOverlayView?.applyTypography(config.fontFamily, config.fontScalePercent, config.customFontSeq)
    calendarPanelView?.applyTheme(palette)
    emojiPanelView?.applyTheme(palette)
    symbolPanelView?.applyTheme(palette)
    clipboardPanelView?.applyTheme(palette)
    textEditPanelView?.applyTheme(palette)
    textEditPanelView?.updateConfig(config)
    candidateActionOverlayView?.applyTheme(palette)
    previewPopup?.applyTheme(palette)
    previewPopup?.applyTypography(config.fontFamily, config.fontScalePercent)
    updateKeyboardVisibility()
    updateCandidateBarVisibility()
    updateStatusLabel()
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    applyConfig(currentConfig)
  }

  private fun openSettingsActivity() {
    val intent = Intent(this, MainActivity::class.java).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    startActivity(intent)
  }

  private fun updateKeyboardVisibility() {
    arcKeyboardView?.visibility = if (isQwertyMode) View.GONE else View.VISIBLE
    qwertyKeyboardView?.visibility = if (isQwertyMode) View.VISIBLE else View.GONE
    arcKeyboardView?.updateInputState(inputMode, composingReading.isNotEmpty())
    updateCandidateBarVisibility()
  }

  private fun updateCandidateBarVisibility() {
    val pos = currentConfig.candidatePosition

    val showSide = !isQwertyMode && (pos == CandidatePosition.SIDE || pos == CandidatePosition.BOTH)
    val toolbarOnlyTop = !isQwertyMode && pos == CandidatePosition.SIDE

    // 上部バーは常に表示（横のみモード時はツールバー専用として全ボタンを見やすく表示）
    candidateBarView?.visibility = View.VISIBLE
    candidateBarView?.setToolbarOnlyMode(toolbarOnlyTop)
    sideCandidateListView?.visibility = if (showSide) View.VISIBLE else View.GONE
    arcKeyboardView?.setSideCandidatesBehind(showSide, currentCandidates.isNotEmpty())
  }

  private fun updateSideCandidateLayout(sideWidthPx: Int, isRightHanded: Boolean) {
    val sideView = sideCandidateListView ?: return
    // キーボード背面に透けて表示するため、空きスペースだけでなく画面幅の約62%まで広く確保する
    val desiredWidth = (resources.displayMetrics.widthPixels * 0.62f).toInt()
      .coerceAtLeast(sideWidthPx.coerceAtLeast(dp(200f)))
    val lp = sideView.layoutParams as? FrameLayout.LayoutParams ?: return
    val desiredGravity = if (isRightHanded) Gravity.START else Gravity.END
    sideView.setAlignEnd(!isRightHanded)
    if (lp.width != desiredWidth || lp.gravity != desiredGravity) {
      lp.width = desiredWidth
      lp.gravity = desiredGravity
      sideView.layoutParams = lp
    }
  }

  override fun onStartInputView(editorInfo: EditorInfo?, restarting: Boolean) {
    super.onStartInputView(editorInfo, restarting)
    clipboardManager.captureCurrentClipboard()
    closeAllPanels()
    clearComposingState()
    applyConfig(ArcConfig.load(this))
  }

  private fun closeAllPanels() {
    setCandidateGridExpanded(false)
    setCalendarPanelOpen(false)
    setEmojiPanelOpen(false)
    setSymbolPanelOpen(false)
    setClipboardPanelOpen(false)
    setTextEditPanelOpen(false)
    dismissCandidateActionOverlay()
  }

  private fun effectiveLearningEnabled(): Boolean = !manualSecretMode && currentConfig.enableLearning

  private fun toggleManualSecretMode() {
    manualSecretMode = !manualSecretMode
    if (::conversionEngine.isInitialized) {
      conversionEngine.setLearningEnabled(effectiveLearningEnabled())
    }
    if (::clipboardManager.isInitialized) {
      clipboardManager.captureEnabled = !manualSecretMode
    }
    candidateBarView?.setSecretModeState(manualSecretMode)
    updateStatusLabel()
  }

  private fun openCandidateActionOverlay(candidate: ConversionCandidate) {
    val overlay = candidateActionOverlayView ?: return
    val reading = if (isShowingFormulaCandidates) "" else currentTargetReading()
    overlay.showFor(reading, candidate.text)
    overlay.visibility = View.VISIBLE
    if (currentConfig.enableAnimations) {
      overlay.alpha = 0f
      overlay.animate().alpha(1f).setDuration(110L).start()
    }
  }

  private fun dismissCandidateActionOverlay() {
    candidateActionOverlayView?.visibility = View.GONE
  }

  override fun onFinishInputView(finishingInput: Boolean) {
    commitCurrentComposing()
    previewPopup?.hide()
    super.onFinishInputView(finishingInput)
  }

  private fun toggleCandidateGrid() {
    if (currentCandidates.isEmpty()) return
    setCalendarPanelOpen(false)
    setEmojiPanelOpen(false)
    setSymbolPanelOpen(false)
    setClipboardPanelOpen(false)
    setTextEditPanelOpen(false)
    setCandidateGridExpanded(!isCandidateGridExpanded)
  }

  private fun setCandidateGridExpanded(expanded: Boolean) {
    isCandidateGridExpanded = expanded && currentCandidates.isNotEmpty()
    // キーボード領域を覆うオーバーレイは使わず、上部候補バー自体を下方向へ展開する
    candidateGridOverlayView?.visibility = View.GONE
    candidateBarView?.setExpandedState(isCandidateGridExpanded)
  }

  private fun toggleCalendarPanel() {
    setCandidateGridExpanded(false)
    setEmojiPanelOpen(false)
    setSymbolPanelOpen(false)
    setClipboardPanelOpen(false)
    setTextEditPanelOpen(false)
    setCalendarPanelOpen(!isCalendarPanelOpen)
  }

  private fun setCalendarPanelOpen(open: Boolean) {
    isCalendarPanelOpen = open
    candidateBarView?.setCalendarOpenState(open)
    val panel = calendarPanelView ?: return
    if (open) {
      panel.resetToToday()
      panel.visibility = View.VISIBLE
      if (currentConfig.enableAnimations) {
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(120L).start()
      }
    } else {
      panel.visibility = View.GONE
    }
  }

  private fun toggleEmojiPanel() {
    setCandidateGridExpanded(false)
    setCalendarPanelOpen(false)
    setSymbolPanelOpen(false)
    setClipboardPanelOpen(false)
    setTextEditPanelOpen(false)
    setEmojiPanelOpen(!isEmojiPanelOpen)
  }

  private fun setEmojiPanelOpen(open: Boolean) {
    isEmojiPanelOpen = open
    candidateBarView?.setEmojiOpenState(open)
    val panel = emojiPanelView ?: return
    if (open) {
      panel.visibility = View.VISIBLE
      if (currentConfig.enableAnimations) {
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(120L).start()
      }
    } else {
      panel.visibility = View.GONE
    }
  }

  private fun toggleSymbolPanel() {
    setCandidateGridExpanded(false)
    setCalendarPanelOpen(false)
    setEmojiPanelOpen(false)
    setClipboardPanelOpen(false)
    setTextEditPanelOpen(false)
    setSymbolPanelOpen(!isSymbolPanelOpen)
  }

  private fun setSymbolPanelOpen(open: Boolean) {
    isSymbolPanelOpen = open
    candidateBarView?.setSymbolOpenState(open)
    val panel = symbolPanelView ?: return
    if (open) {
      panel.visibility = View.VISIBLE
      if (currentConfig.enableAnimations) {
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(120L).start()
      }
    } else {
      panel.visibility = View.GONE
    }
  }

  private fun toggleClipboardPanel() {
    setCandidateGridExpanded(false)
    setCalendarPanelOpen(false)
    setEmojiPanelOpen(false)
    setSymbolPanelOpen(false)
    setTextEditPanelOpen(false)
    setClipboardPanelOpen(!isClipboardOpen)
  }

  private fun toggleTextEditPanel() {
    setCandidateGridExpanded(false)
    setCalendarPanelOpen(false)
    setEmojiPanelOpen(false)
    setSymbolPanelOpen(false)
    setClipboardPanelOpen(false)
    setTextEditPanelOpen(!isTextEditOpen)
  }

  private fun setTextEditPanelOpen(open: Boolean) {
    isTextEditOpen = open
    candidateBarView?.setTextEditOpenState(open)
    val panel = textEditPanelView ?: return
    if (open) {
      commitCurrentComposing(commitAll = true)
      panel.resetSelectionToggle()
      panel.visibility = View.VISIBLE
      if (currentConfig.enableAnimations) {
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(120L).start()
      }
    } else {
      panel.resetSelectionToggle()
      panel.visibility = View.GONE
    }
  }

  private fun setClipboardPanelOpen(open: Boolean) {
    isClipboardOpen = open
    candidateBarView?.setClipboardOpenState(open)
    val panel = clipboardPanelView ?: return
    if (open) {
      clipboardManager.captureCurrentClipboard()
      panel.setItems(clipboardManager.getItems())
      panel.setSnippets(UserDictionaryStore.getSnippets(this))
      panel.visibility = View.VISIBLE
      if (currentConfig.enableAnimations) {
        panel.alpha = 0f
        panel.animate().alpha(1f).setDuration(120L).start()
      }
    } else {
      panel.visibility = View.GONE
    }
  }

  override fun onFlickChar(text: String) {
    setCandidateGridExpanded(false)
    setClipboardPanelOpen(false)
    setTextEditPanelOpen(false)
    dismissCandidateActionOverlay()
    if (isShowingFormulaCandidates) {
      clearFormulaCandidates()
    }
    if (inputMode == InputMode.KANA && isKanaComposingChar(text)) {
      val insertPos = composingSplitIndex.coerceIn(0, composingReading.length)
      composingReading.insert(insertPos, text)
      composingSplitIndex = insertPos + text.length
      isSelectingCandidate = false
      refreshCandidates()
    } else {
      commitCurrentComposing(commitAll = true)
      currentInputConnection?.commitText(text, 1)
      if (text == "=" || text == "＝") {
        checkInlineFormulaCandidates()
      }
    }
  }

  private fun checkInlineFormulaCandidates() {
    val before = currentInputConnection?.getTextBeforeCursor(48, 0)?.toString().orEmpty()
    val results = InlineConversionProvider.evaluateTrailingFormula(before)
    if (results.isEmpty()) return
    isShowingFormulaCandidates = true
    currentCandidates = results
    selectedCandidateIndex = 0
    syncCandidateViews()
  }

  private fun clearFormulaCandidates() {
    if (!isShowingFormulaCandidates) return
    isShowingFormulaCandidates = false
    currentCandidates = emptyList()
    selectedCandidateIndex = 0
    syncCandidateViews()
  }

  override fun onToggleReplaceLastChar(text: String) {
    if (inputMode == InputMode.KANA && composingReading.isNotEmpty() && isKanaComposingChar(text)) {
      val targetIdx = (composingSplitIndex - 1).coerceIn(0, composingReading.length - 1)
      composingReading.replace(targetIdx, targetIdx + 1, text)
      composingSplitIndex = targetIdx + text.length
      isSelectingCandidate = false
      refreshCandidates()
      return
    }
    val ic = currentInputConnection ?: return
    ic.beginBatchEdit()
    ic.deleteSurroundingText(1, 0)
    ic.commitText(text, 1)
    ic.endBatchEdit()
  }

  override fun onDakutenSmall() {
    if (composingReading.isNotEmpty()) {
      val targetIdx = (composingSplitIndex - 1).coerceIn(0, composingReading.length - 1)
      val transformed = JapaneseFlickLayout.toggleDakutenOrSmall(composingReading[targetIdx]) ?: return
      composingReading.setCharAt(targetIdx, transformed)
      isSelectingCandidate = false
      refreshCandidates()
      return
    }

    val ic = currentInputConnection ?: return
    val before = ic.getTextBeforeCursor(1, 0)
    if (before.isNullOrEmpty()) return
    val transformed = JapaneseFlickLayout.toggleDakutenOrSmall(before[0]) ?: return
    ic.beginBatchEdit()
    ic.deleteSurroundingText(1, 0)
    ic.commitText(transformed.toString(), 1)
    ic.endBatchEdit()
  }

  override fun onToggleCase() {
    val ic = currentInputConnection ?: return
    val before = ic.getTextBeforeCursor(1, 0)
    if (before.isNullOrEmpty()) return
    val transformed = JapaneseFlickLayout.toggleAsciiCase(before[0]) ?: return
    ic.beginBatchEdit()
    ic.deleteSurroundingText(1, 0)
    ic.commitText(transformed.toString(), 1)
    ic.endBatchEdit()
  }

  override fun onBackspace() {
    if (composingReading.isNotEmpty()) {
      val deleteIdx = composingSplitIndex - 1
      if (deleteIdx in 0 until composingReading.length) {
        composingReading.deleteCharAt(deleteIdx)
        composingSplitIndex = deleteIdx.coerceAtLeast(if (composingReading.isNotEmpty()) 1 else 0)
      }
      isSelectingCandidate = false
      if (composingReading.isEmpty()) {
        currentInputConnection?.setComposingText("", 1)
        clearComposingState()
      } else {
        refreshCandidates()
      }
      return
    }

    val ic = currentInputConnection ?: return
    val selected = ic.getSelectedText(0)
    if (!selected.isNullOrEmpty()) {
      ic.commitText("", 1)
    } else {
      ic.deleteSurroundingText(1, 0)
    }
  }

  override fun onSwipeDeleteStart() {
    swipeDeleteActive = true
    swipeDeleteCurrentSteps = 0
    if (composingReading.isNotEmpty()) {
      swipeDeleteWasComposing = true
      swipeDeleteComposingBackup = composingReading.toString()
      swipeDeleteComposingSplitBackup = composingSplitIndex
      swipeDeleteAnchorEnd = -1
      swipeDeleteBoundaries = emptyList()
      return
    }

    swipeDeleteWasComposing = false
    swipeDeleteComposingBackup = ""
    val ic = currentInputConnection ?: return
    val et = ic.getExtractedText(ExtractedTextRequest(), 0)
    if (et == null || et.text == null || et.selectionEnd < 0) {
      swipeDeleteAnchorEnd = -1
      swipeDeleteBoundaries = emptyList()
      return
    }
    val localEnd = et.selectionEnd.coerceIn(0, et.text.length)
    swipeDeleteAnchorEnd = et.startOffset + localEnd
    swipeDeleteBoundaries = computeLeftDeleteBoundaries(et.text.toString(), localEnd, et.startOffset)
  }

  override fun onSwipeDeleteUpdate(stepsLeft: Int) {
    if (!swipeDeleteActive) return
    swipeDeleteCurrentSteps = stepsLeft
    val ic = currentInputConnection ?: return

    if (swipeDeleteWasComposing) {
      if (stepsLeft > 0) {
        // 未確定文字列全体を削除予定として一時非表示
        ic.setComposingText("", 1)
      } else {
        // 右へ戻してキャンセル → 未確定文字列を復元
        composingReading.clear()
        composingReading.append(swipeDeleteComposingBackup)
        composingSplitIndex = swipeDeleteComposingSplitBackup.coerceIn(0, composingReading.length)
        updateComposingDisplay()
      }
      return
    }

    if (swipeDeleteAnchorEnd < 0) return
    if (stepsLeft <= 0) {
      ic.setSelection(swipeDeleteAnchorEnd, swipeDeleteAnchorEnd)
      return
    }
    val targetStart = swipeDeleteBoundaries.getOrElse(stepsLeft - 1) {
      swipeDeleteBoundaries.lastOrNull() ?: 0
    }
    ic.setSelection(targetStart, swipeDeleteAnchorEnd)
  }

  override fun onSwipeDeleteCommit() {
    if (!swipeDeleteActive) return
    val ic = currentInputConnection
    if (swipeDeleteWasComposing) {
      if (swipeDeleteCurrentSteps > 0) {
        ic?.setComposingText("", 1)
        clearComposingState()
      } else {
        updateComposingDisplay()
      }
    } else if (ic != null && swipeDeleteCurrentSteps > 0) {
      val selected = ic.getSelectedText(0)
      if (!selected.isNullOrEmpty()) {
        ic.commitText("", 1)
      }
    }
    resetSwipeDeleteState()
  }

  override fun onSwipeDeleteCancel() {
    if (!swipeDeleteActive) return
    val ic = currentInputConnection
    if (swipeDeleteWasComposing) {
      composingReading.clear()
      composingReading.append(swipeDeleteComposingBackup)
      composingSplitIndex = swipeDeleteComposingSplitBackup.coerceIn(0, composingReading.length)
      updateComposingDisplay()
    } else if (ic != null && swipeDeleteAnchorEnd >= 0) {
      ic.setSelection(swipeDeleteAnchorEnd, swipeDeleteAnchorEnd)
    }
    resetSwipeDeleteState()
  }

  private fun resetSwipeDeleteState() {
    swipeDeleteActive = false
    swipeDeleteWasComposing = false
    swipeDeleteComposingBackup = ""
    swipeDeleteComposingSplitBackup = 0
    swipeDeleteAnchorEnd = -1
    swipeDeleteBoundaries = emptyList()
    swipeDeleteCurrentSteps = 0
  }

  private fun computeLeftDeleteBoundaries(text: String, localEnd: Int, startOffset: Int): List<Int> {
    if (localEnd <= 0) return emptyList()
    val result = mutableListOf<Int>()
    var pos = localEnd
    while (pos > 0) {
      var next = pos - 1
      val endCat = charCategory(text[next])
      var run = 1
      while (next > 0 && run < 6) {
        val prevChar = text[next - 1]
        if (prevChar == '\n') break
        val prevCat = charCategory(prevChar)
        if (prevCat != endCat) break
        next--
        run++
      }
      // 空白の直前に文字がある場合は、空白＋直前の語をまとめず1ステップずつ自然な区切りにする
      result.add((startOffset + next).coerceAtLeast(0))
      pos = next
      if (result.size >= 40) break
    }
    return result
  }

  private fun charCategory(ch: Char): Int = when {
    ch.isWhitespace() -> 0
    ch in '\u3040'..'\u309F' || ch == 'ー' -> 1 // ひらがな
    ch in '\u30A0'..'\u30FF' -> 2 // カタカナ
    ch in '\u4E00'..'\u9FFF' -> 3 // 漢字
    ch.isLetterOrDigit() -> 4 // 英数字
    else -> 5 // 記号・句読点
  }

  private fun performTextEditMove(direction: TextEditPanelView.Direction, selecting: Boolean) {
    val ic = currentInputConnection ?: return
    val keyCode = when (direction) {
      TextEditPanelView.Direction.UP -> KeyEvent.KEYCODE_DPAD_UP
      TextEditPanelView.Direction.DOWN -> KeyEvent.KEYCODE_DPAD_DOWN
      TextEditPanelView.Direction.LEFT -> KeyEvent.KEYCODE_DPAD_LEFT
      TextEditPanelView.Direction.RIGHT -> KeyEvent.KEYCODE_DPAD_RIGHT
      TextEditPanelView.Direction.HOME -> KeyEvent.KEYCODE_MOVE_HOME
      TextEditPanelView.Direction.END -> KeyEvent.KEYCODE_MOVE_END
    }
    val meta = if (selecting) KeyEvent.META_SHIFT_ON else 0
    val now = android.os.SystemClock.uptimeMillis()
    ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
    ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
  }

  private fun performTextEditUndoRedo(isRedo: Boolean) {
    val ic = currentInputConnection ?: return
    commitCurrentComposing(commitAll = true)
    val actionId = if (isRedo) android.R.id.redo else android.R.id.undo
    if (ic.performContextMenuAction(actionId)) return
    val now = android.os.SystemClock.uptimeMillis()
    val meta = if (isRedo) {
      KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON
    } else {
      KeyEvent.META_CTRL_ON
    }
    ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_Z, 0, meta))
    ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_Z, 0, meta))
  }

  private fun clearCurrentSelection() {
    val ic = currentInputConnection ?: return
    val et = ic.getExtractedText(ExtractedTextRequest(), 0) ?: return
    if (et.selectionEnd >= 0) {
      val pos = et.startOffset + et.selectionEnd
      ic.setSelection(pos, pos)
    }
  }

  override fun onSpace() {
    if (composingReading.isNotEmpty() && currentCandidates.isNotEmpty()) {
      if (!isSelectingCandidate) {
        isSelectingCandidate = true
        selectedCandidateIndex = 0
      } else {
        selectedCandidateIndex = (selectedCandidateIndex + 1) % currentCandidates.size
      }
      updateComposingDisplay()
      syncCandidateViews()
      return
    }
    val space = if (inputMode == InputMode.KANA) "　" else " "
    currentInputConnection?.commitText(space, 1)
  }

  override fun onEnter() {
    if (composingReading.isNotEmpty()) {
      commitCurrentComposing(commitAll = false)
      return
    }

    val ic = currentInputConnection ?: return
    val info = currentInputEditorInfo
    val action = info?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
    val isMultiLine = info?.inputType?.and(android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0

    if (!isMultiLine && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
      ic.performEditorAction(action)
    } else {
      ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
      ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
    }
  }

  override fun onToggleHand() {
    val toggled = currentConfig.copy(isRightHanded = !currentConfig.isRightHanded)
    ArcConfig.save(this, toggled)
    applyConfig(toggled)
  }

  override fun onSwitchMode() {
    val nextMode = when (inputMode) {
      InputMode.KANA -> InputMode.ALPHA
      InputMode.ALPHA -> InputMode.NUM
      InputMode.NUM -> InputMode.KANA
    }
    setInputMode(nextMode)
  }

  override fun onSwitchToQwerty() {
    commitCurrentComposing(commitAll = true)
    closeAllPanels()
    isQwertyMode = true
    qwertyKeyboardView?.resetToAlpha()
    updateKeyboardVisibility()
    updateStatusLabel()
  }

  override fun onOpenSymbols() {
    toggleSymbolPanel()
  }

  private fun setInputMode(mode: InputMode) {
    commitCurrentComposing(commitAll = true)
    closeAllPanels()
    inputMode = mode
    updateKeyboardVisibility()
    updateStatusLabel()
  }

  override fun onCursorLeft() {
    if (composingReading.isNotEmpty()) {
      if (composingSplitIndex > 1) {
        composingSplitIndex -= 1
        isSelectingCandidate = false
        refreshCandidates()
      }
      return
    }
    currentInputConnection?.apply {
      sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT))
      sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT))
    }
  }

  override fun onCursorRight() {
    if (composingReading.isNotEmpty()) {
      if (composingSplitIndex < composingReading.length) {
        composingSplitIndex += 1
        isSelectingCandidate = false
        refreshCandidates()
      }
      return
    }
    currentInputConnection?.apply {
      sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT))
      sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT))
    }
  }

  private fun isKanaComposingChar(text: String): Boolean {
    if (text.isEmpty()) return false
    val ch = text[0]
    return ch in '\u3041'..'\u3096' || ch == 'ー' || ch == 'ヴ'
  }

  private fun currentTargetReading(): String {
    val end = composingSplitIndex.coerceIn(0, composingReading.length)
    return composingReading.substring(0, end)
  }

  private fun currentTailReading(): String {
    val start = composingSplitIndex.coerceIn(0, composingReading.length)
    return composingReading.substring(start)
  }

  private fun refreshCandidates() {
    isShowingFormulaCandidates = false
    val target = currentTargetReading()
    val userDict = UserDictionaryStore.lookupCandidates(this, target)
    val inlineDate = InlineConversionProvider.candidatesForReading(target)
    val engineCands = conversionEngine.convert(target)
    val merged = mutableListOf<ConversionCandidate>()
    val seen = hashSetOf<String>()
    for (c in userDict + inlineDate + engineCands) {
      if (seen.add(c.text)) merged.add(c)
    }
    currentCandidates = merged
    selectedCandidateIndex = 0
    updateComposingDisplay()
    syncCandidateViews()
    arcKeyboardView?.updateInputState(inputMode, true)
  }

  private fun updateComposingDisplay() {
    val ic = currentInputConnection ?: return
    val target = currentTargetReading()
    val tail = currentTailReading()
    val headDisplay = if (isSelectingCandidate) {
      currentCandidates.getOrNull(selectedCandidateIndex)?.text ?: target
    } else {
      target
    }

    val span = SpannableStringBuilder()
    span.append(headDisplay)
    if (tail.isNotEmpty() || isSelectingCandidate) {
      // 部分変換中・候補選択中は変換対象部分を青ハイライトで明示
      span.setSpan(
        BackgroundColorSpan(currentPalette.accent),
        0,
        headDisplay.length,
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
      )
      span.setSpan(
        ForegroundColorSpan(currentPalette.textOnAccent),
        0,
        headDisplay.length,
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
      )
    } else {
      span.setSpan(
        UnderlineSpan(),
        0,
        headDisplay.length,
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
      )
    }

    if (tail.isNotEmpty()) {
      val tailStart = span.length
      span.append(tail)
      span.setSpan(
        UnderlineSpan(),
        tailStart,
        span.length,
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
      )
    }

    // Compose の InputConnection は beginBatchEdit 中だと setComposingText が反映前の値を返すため、
    // 先に setComposingText を確定させてから最新の selectionEnd を取得してカーソル位置を合わせる
    ic.setComposingText(span, 1)
    if (tail.isNotEmpty()) {
      val et = ic.getExtractedText(ExtractedTextRequest(), 0)
      if (et != null && et.selectionEnd >= 0) {
        val absEnd = et.startOffset + et.selectionEnd
        val targetCursor = (absEnd - tail.length).coerceAtLeast(0)
        ic.setSelection(targetCursor, targetCursor)
      }
    }
  }

  private fun syncCandidateViews() {
    candidateBarView?.setCandidates(currentCandidates, selectedCandidateIndex)
    sideCandidateListView?.setCandidates(currentCandidates, selectedCandidateIndex)
    val pos = currentConfig.candidatePosition
    val showSide = !isQwertyMode && (pos == CandidatePosition.SIDE || pos == CandidatePosition.BOTH)
    arcKeyboardView?.setSideCandidatesBehind(showSide, currentCandidates.isNotEmpty())
    if (isCandidateGridExpanded) {
      candidateGridOverlayView?.setCandidates(currentCandidates, selectedCandidateIndex)
    }
  }

  private fun commitCandidate(candidate: ConversionCandidate) {
    if (isShowingFormulaCandidates) {
      currentInputConnection?.commitText(candidate.text, 1)
      clearFormulaCandidates()
      return
    }
    val target = currentTargetReading()
    val tail = currentTailReading()
    currentInputConnection?.commitText(candidate.text, 1)
    if (effectiveLearningEnabled()) {
      conversionEngine.onCommit(target, candidate)
    }

    if (tail.isNotEmpty()) {
      // 残りの未確定文字があれば引き続き部分変換を継続する
      composingReading.clear()
      composingReading.append(tail)
      composingSplitIndex = composingReading.length
      isSelectingCandidate = false
      setCandidateGridExpanded(false)
      refreshCandidates()
    } else {
      clearComposingState()
    }
  }

  private fun commitCurrentComposing(commitAll: Boolean = true) {
    if (composingReading.isEmpty()) return
    val target = currentTargetReading()
    val tail = currentTailReading()
    val chosen = if (isSelectingCandidate) {
      currentCandidates.getOrNull(selectedCandidateIndex) ?: ConversionCandidate(target)
    } else {
      ConversionCandidate(target)
    }

    if (!commitAll && tail.isNotEmpty()) {
      commitCandidate(chosen)
      return
    }

    val fullText = chosen.text + tail
    currentInputConnection?.commitText(fullText, 1)
    conversionEngine.onCommit(target, chosen)
    clearComposingState()
  }

  private fun clearComposingState() {
    composingReading.clear()
    composingSplitIndex = 0
    isSelectingCandidate = false
    currentCandidates = emptyList()
    selectedCandidateIndex = 0
    setCandidateGridExpanded(false)
    if (::conversionEngine.isInitialized) {
      conversionEngine.reset()
    }
    syncCandidateViews()
    arcKeyboardView?.updateInputState(inputMode, false)
  }

  private fun updateStatusLabel() {
    val hand = if (currentConfig.isRightHanded) "右手" else "左手"
    val mode = if (isQwertyMode) {
      "QWERTY"
    } else {
      when (inputMode) {
        InputMode.KANA -> "かな"
        InputMode.ALPHA -> "英字12"
        InputMode.NUM -> "数字12"
      }
    }
    if (manualSecretMode) {
      candidateBarView?.setStatusText("🔒 シークレット · $mode")
      candidateBarView?.setSecretModeState(true)
    } else {
      val learn = if (currentConfig.enableLearning) "学習ON" else "学習OFF"
      candidateBarView?.setStatusText("$hand · $mode · $learn")
      candidateBarView?.setSecretModeState(false)
    }
  }

  companion object {
    const val KEY_LEARNING_CLEAR_SEQ = "learning_clear_seq"
  }
}
