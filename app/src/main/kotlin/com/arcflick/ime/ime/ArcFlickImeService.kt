package com.arcflick.ime.ime

import android.content.Intent
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.inputmethodservice.InputMethodService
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
import android.widget.LinearLayout
import com.arcflick.ime.MainActivity
import com.arcflick.ime.engine.ConversionCandidate
import com.arcflick.ime.engine.ConversionEngine
import com.arcflick.ime.engine.MozcConversionEngine
import com.arcflick.ime.model.ArcConfig
import com.arcflick.ime.model.CandidatePosition
import com.arcflick.ime.model.ClipboardHistoryManager
import com.arcflick.ime.model.FlickDirection
import com.arcflick.ime.model.FlickKey
import com.arcflick.ime.model.InputMode
import com.arcflick.ime.model.JapaneseFlickLayout
import com.arcflick.ime.model.KeyboardPalette
import com.arcflick.ime.model.KeyboardThemes

class ArcFlickImeService : InputMethodService(), ArcKeyboardView.Listener {

  private var candidateBarView: CandidateBarView? = null
  private var keyboardAreaFrame: FrameLayout? = null
  private var arcKeyboardView: ArcKeyboardView? = null
  private var qwertyKeyboardView: QwertyKeyboardView? = null
  private var sideCandidateListView: SideCandidateListView? = null
  private var candidateGridOverlayView: CandidateGridOverlayView? = null
  private var calendarPanelView: CalendarPanelView? = null
  private var emojiPanelView: EmojiPanelView? = null
  private var symbolPanelView: SymbolPanelView? = null
  private var clipboardPanelView: ClipboardPanelView? = null
  private var previewPopup: FlickPreviewPopup? = null

  private lateinit var conversionEngine: ConversionEngine
  private lateinit var clipboardManager: ClipboardHistoryManager

  private var currentConfig: ArcConfig = ArcConfig()
  private var currentPalette: KeyboardPalette = KeyboardThemes.DARK
  /** true = QWERTY（英字＋2ページ記号）、false = 扇形 12 キー（かな/英字12/数字12） */
  private var isQwertyMode: Boolean = false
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

    val topBar = CandidateBarView(this).apply {
      onCandidateSelected = { _, candidate -> commitCandidate(candidate) }
      onToggleExpand = { toggleCandidateGrid() }
      onToggleCalendar = { toggleCalendarPanel() }
      onToggleEmoji = { toggleEmojiPanel() }
      onToggleSymbols = { toggleSymbolPanel() }
      onToggleClipboard = { toggleClipboardPanel() }
      onToggleHand = { onToggleHand() }
      onOpenSettings = { openSettingsActivity() }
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
        }
        override fun onBackspace() = this@ArcFlickImeService.onBackspace()
        override fun onSpace() = this@ArcFlickImeService.onSpace()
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
      onClearUnpinned = { clipboardManager.clearUnpinned() }
      onClose = { setClipboardPanelOpen(false) }
      layoutParams = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        0,
        Gravity.TOP,
      )
    }
    clipboardPanelView = clipPanel

    // キーボード本体の実高さに合わせて各オーバーレイパネルの高さを同期する
    val syncKbOverlayHeight = View.OnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
      val h = bottom - top
      if (h > 0 && v.visibility == View.VISIBLE) {
        kbArea.post {
          for (child in listOf(sideList, gridOverlay, calPanel, emojiPanel, symPanel, clipPanel)) {
            val lp = child.layoutParams
            if (lp.height != h) {
              lp.height = h
              child.layoutParams = lp
            }
          }
        }
      }
    }
    arcKb.addOnLayoutChangeListener(syncKbOverlayHeight)
    qwertyKb.addOnLayoutChangeListener(syncKbOverlayHeight)

    // 横並び候補はキーボードの背面に配置し、候補表示中はキーを半透明にして全文が透けて見えるようにする
    kbArea.addView(sideList)
    kbArea.addView(arcKb)
    kbArea.addView(qwertyKb)
    kbArea.addView(gridOverlay)
    kbArea.addView(calPanel)
    kbArea.addView(emojiPanel)
    kbArea.addView(symPanel)
    kbArea.addView(clipPanel)

    mainColumn.addView(topBar)
    mainColumn.addView(kbArea)
    rootFrame.addView(mainColumn)

    applyConfig(ArcConfig.load(this))
    return rootFrame
  }

  private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

  private fun applyConfig(config: ArcConfig) {
    currentConfig = config
    if (::conversionEngine.isInitialized) {
      conversionEngine.setLearningEnabled(config.enableLearning)
    }
    val palette = KeyboardThemes.resolve(this, config.themePreset)
    currentPalette = palette
    keyboardAreaFrame?.setBackgroundColor(palette.background)
    candidateBarView?.applyTheme(palette)
    candidateBarView?.applyTypography(config.fontFamily, config.fontScalePercent, config.customFontSeq)
    candidateBarView?.setRowCount(config.candidateBarRows)
    arcKeyboardView?.applyTheme(palette)
    arcKeyboardView?.updateConfig(config)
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
    setCandidateGridExpanded(!isCandidateGridExpanded)
  }

  private fun setCandidateGridExpanded(expanded: Boolean) {
    isCandidateGridExpanded = expanded && currentCandidates.isNotEmpty()
    candidateBarView?.setExpandedState(isCandidateGridExpanded)
    val grid = candidateGridOverlayView ?: return
    if (isCandidateGridExpanded) {
      grid.setCandidates(currentCandidates, selectedCandidateIndex)
      grid.visibility = View.VISIBLE
      if (currentConfig.enableAnimations) {
        grid.alpha = 0f
        grid.animate().alpha(1f).setDuration(120L).start()
      }
    } else {
      grid.visibility = View.GONE
    }
  }

  private fun toggleCalendarPanel() {
    setCandidateGridExpanded(false)
    setEmojiPanelOpen(false)
    setSymbolPanelOpen(false)
    setClipboardPanelOpen(false)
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
    setClipboardPanelOpen(!isClipboardOpen)
  }

  private fun setClipboardPanelOpen(open: Boolean) {
    isClipboardOpen = open
    candidateBarView?.setClipboardOpenState(open)
    val panel = clipboardPanelView ?: return
    if (open) {
      clipboardManager.captureCurrentClipboard()
      panel.setItems(clipboardManager.getItems())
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
    if (inputMode == InputMode.KANA && isKanaComposingChar(text)) {
      val insertPos = composingSplitIndex.coerceIn(0, composingReading.length)
      composingReading.insert(insertPos, text)
      composingSplitIndex = insertPos + text.length
      isSelectingCandidate = false
      refreshCandidates()
    } else {
      commitCurrentComposing(commitAll = true)
      currentInputConnection?.commitText(text, 1)
    }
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
    val target = currentTargetReading()
    currentCandidates = conversionEngine.convert(target)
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
    val target = currentTargetReading()
    val tail = currentTailReading()
    currentInputConnection?.commitText(candidate.text, 1)
    conversionEngine.onCommit(target, candidate)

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
    val learn = if (currentConfig.enableLearning) "学習ON" else "学習OFF"
    candidateBarView?.setStatusText("$hand · $mode · $learn")
  }

  companion object {
    const val KEY_LEARNING_CLEAR_SEQ = "learning_clear_seq"
  }
}
