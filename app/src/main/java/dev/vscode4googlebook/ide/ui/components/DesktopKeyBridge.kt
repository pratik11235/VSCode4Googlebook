package dev.vscode4googlebook.ide.ui.components

import android.view.KeyEvent
import dev.vscode4googlebook.ide.data.model.ShortcutConfig

data class WebKeyDispatch(
    val key: String,
    val code: String,
    val keyCode: Int,
    val ctrlKey: Boolean = false,
    val shiftKey: Boolean = false,
    val altKey: Boolean = false,
    val metaKey: Boolean = false
) {
    fun toJavascript(): String {
        val escapedKey = key.replace("\\", "\\\\").replace("'", "\\'")
        return """
            (function() {
              const target = document.activeElement || document.body;
              const init = {
                key: '$escapedKey',
                code: '$code',
                keyCode: $keyCode,
                which: $keyCode,
                ctrlKey: $ctrlKey,
                shiftKey: $shiftKey,
                altKey: $altKey,
                metaKey: $metaKey,
                bubbles: true,
                cancelable: true
              };
              target.dispatchEvent(new KeyboardEvent('keydown', init));
              target.dispatchEvent(new KeyboardEvent('keyup', init));
            })();
        """.trimIndent()
    }
}

/**
 * Maps Android hardware keyboard events that the Android OS or WebView may swallow
 * into explicit KeyboardEvents dispatched inside OpenVSCode Server's Monaco workbench.
 */
object DesktopKeyBridge {

    fun mapKeyEvent(
        androidKeyCode: Int,
        isCtrlPressed: Boolean,
        isShiftPressed: Boolean,
        isAltPressed: Boolean,
        config: ShortcutConfig
    ): WebKeyDispatch? {
        // Alt+Space -> Ctrl+Space (trigger IntelliSense when Android intercepts Ctrl+Space)
        if (config.remapCtrlSpaceToAltSpace && isAltPressed && !isCtrlPressed && androidKeyCode == KeyEvent.KEYCODE_SPACE) {
            return WebKeyDispatch(
                key = " ",
                code = "Space",
                keyCode = 32,
                ctrlKey = true
            )
        }

        // Ctrl+W (close editor tab instead of closing WebView/window)
        if (config.interceptCtrlW && isCtrlPressed && !isAltPressed && androidKeyCode == KeyEvent.KEYCODE_W) {
            return WebKeyDispatch(
                key = if (isShiftPressed) "W" else "w",
                code = "KeyW",
                keyCode = 87,
                ctrlKey = true,
                shiftKey = isShiftPressed
            )
        }

        // Ctrl+P / Ctrl+Shift+P (Quick Open / Command Palette)
        if (config.interceptCtrlP && isCtrlPressed && !isAltPressed && androidKeyCode == KeyEvent.KEYCODE_P) {
            return WebKeyDispatch(
                key = if (isShiftPressed) "P" else "p",
                code = "KeyP",
                keyCode = 80,
                ctrlKey = true,
                shiftKey = isShiftPressed
            )
        }

        // Function keys F1..F12
        if (config.forwardFunctionKeys && androidKeyCode in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12) {
            val fnNumber = (androidKeyCode - KeyEvent.KEYCODE_F1) + 1
            return WebKeyDispatch(
                key = "F$fnNumber",
                code = "F$fnNumber",
                keyCode = 111 + fnNumber,
                ctrlKey = isCtrlPressed,
                shiftKey = isShiftPressed,
                altKey = isAltPressed
            )
        }

        return null
    }
}
