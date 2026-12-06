package com.example.ui.components

import android.content.Context
import android.graphics.Color as AndroidColor
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.engine.J2meKeyCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lightweight native EditText bridge configured with [EditorInfo.IME_FLAG_NO_EXTRACT_UI] and
 * [EditorInfo.IME_FLAG_NO_FULLSCREEN] so the device's main keyboard (e.g., Gboard) opens
 * directly over the live J2ME game without fullscreen extract UI or an intermediate keypad sheet.
 */
private class J2meDirectImeEditText(context: Context) : EditText(context) {
    var onEmptyBackspace: (Int) -> Unit = {}
    var onEnterPressed: () -> Unit = {}
    var onBackDismiss: () -> Unit = {}

    init {
        isSingleLine = true
        isCursorVisible = false
        isFocusable = true
        isFocusableInTouchMode = true
        background = null
        setBackgroundColor(AndroidColor.TRANSPARENT)
        setTextColor(AndroidColor.TRANSPARENT)
        setPadding(0, 0, 0, 0)
        inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_DONE or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        outAttrs.imeOptions = outAttrs.imeOptions or
            EditorInfo.IME_ACTION_DONE or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI or
            EditorInfo.IME_FLAG_NO_FULLSCREEN
        val base = super.onCreateInputConnection(outAttrs) ?: return null
        return object : InputConnectionWrapper(base, true) {
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (text.isNullOrEmpty() && beforeLength > 0) {
                    onEmptyBackspace(beforeLength.coerceAtMost(4))
                    return true
                }
                return super.deleteSurroundingText(beforeLength, afterLength)
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.keyCode == KeyEvent.KEYCODE_DEL && text.isNullOrEmpty()) {
                        onEmptyBackspace(1)
                        return true
                    }
                    if (event.keyCode == KeyEvent.KEYCODE_ENTER) {
                        onEnterPressed()
                        return true
                    }
                }
                return super.sendKeyEvent(event)
            }
        }
    }

    override fun onKeyPreIme(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && event?.action == KeyEvent.ACTION_UP) {
            onBackDismiss()
        }
        return super.onKeyPreIme(keyCode, event)
    }
}

/**
 * Headless direct bridge to Android's main soft keyboard (e.g., Gboard).
 * When [visible] is true, immediately summons the system keyboard and forwards typed characters,
 * backspace, and Enter/Done directly to the active J2ME game.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmulatorKeyboardOverlay(
    visible: Boolean,
    onKeyDown: (Int) -> Unit,
    onKeyUp: (Int) -> Unit,
    onRawKeyDown: (Int) -> Unit,
    onRawKeyUp: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!visible) return

    val scope = rememberCoroutineScope()
    val onKeyDownRef by rememberUpdatedState(onKeyDown)
    val onKeyUpRef by rememberUpdatedState(onKeyUp)
    val onRawKeyDownRef by rememberUpdatedState(onRawKeyDown)
    val onRawKeyUpRef by rememberUpdatedState(onRawKeyUp)
    val onDismissRef by rememberUpdatedState(onDismiss)

    var editTextRef by remember { mutableStateOf<J2meDirectImeEditText?>(null) }

    // Sync dismissal when the user hides a docked system keyboard via its own down-chevron button.
    // Floating keyboards report imeVisible = false throughout, so they are never dismissed early.
    val imeVisible = WindowInsets.isImeVisible
    var sawImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (imeVisible) {
            sawImeVisible = true
        } else if (sawImeVisible) {
            onDismissRef()
        }
    }

    fun sendChars(chars: String) {
        if (chars.isEmpty()) return
        scope.launch {
            for (ch in chars) {
                onRawKeyDownRef(ch.code)
                delay(45L)
                onRawKeyUpRef(ch.code)
                delay(20L)
            }
        }
    }

    fun sendBackspaces(count: Int) {
        if (count <= 0) return
        scope.launch {
            repeat(count.coerceAtMost(8)) {
                onRawKeyDownRef(J2meKeyCode.KEY_CLEAR)
                delay(45L)
                onRawKeyUpRef(J2meKeyCode.KEY_CLEAR)
                delay(20L)
            }
        }
    }

    fun sendOk() {
        scope.launch {
            onKeyDownRef(J2meKeyCode.KEY_FIRE)
            delay(50L)
            onKeyUpRef(J2meKeyCode.KEY_FIRE)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            editTextRef?.let { et ->
                val imm = et.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                imm?.hideSoftInputFromWindow(et.windowToken, 0)
                et.clearFocus()
            }
        }
    }

    AndroidView(
        factory = { ctx ->
            var previousText = ""
            var suppressWatcher = false
            J2meDirectImeEditText(ctx).apply {
                onEmptyBackspace = { count -> sendBackspaces(count) }
                onEnterPressed = { sendOk() }
                onBackDismiss = { onDismissRef() }
                setOnEditorActionListener { _, actionId, _ ->
                    if (actionId == EditorInfo.IME_ACTION_DONE ||
                        actionId == EditorInfo.IME_ACTION_GO ||
                        actionId == EditorInfo.IME_ACTION_SEND
                    ) {
                        sendOk()
                        true
                    } else {
                        false
                    }
                }
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(s: Editable?) {
                        if (suppressWatcher) return
                        val updated = s?.toString().orEmpty()
                        if (updated == previousText) return
                        var common = 0
                        val minLen = minOf(previousText.length, updated.length)
                        while (common < minLen && previousText[common] == updated[common]) {
                            common++
                        }
                        val removed = previousText.length - common
                        val added = updated.substring(common)
                        previousText = updated
                        if (removed > 0) sendBackspaces(removed)
                        if (added.isNotEmpty()) sendChars(added)

                        // Keep hidden buffer compact so typing indefinitely stays lightweight
                        if (updated.length > 64) {
                            suppressWatcher = true
                            val tail = updated.takeLast(16)
                            previousText = tail
                            setText(tail)
                            setSelection(tail.length)
                            suppressWatcher = false
                        }
                    }
                })
                editTextRef = this
                val showIme = Runnable {
                    if (isAttachedToWindow) {
                        requestFocus()
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                        imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
                    }
                }
                post(showIme)
                postDelayed(showIme, 100L)
            }
        },
        modifier = modifier
            .size(1.dp)
            .alpha(0f)
            .testTag("emulator_keyboard_bridge")
    )
}
