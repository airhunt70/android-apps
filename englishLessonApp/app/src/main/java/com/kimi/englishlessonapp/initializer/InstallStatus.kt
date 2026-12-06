package com.kimi.englishlessonapp.initializer

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Non-fatal install status surfaced to the UI. The app never crashes on a bad bundled pack; it
 * opens with a clear message (SPEC locked decision #3). [finished] flips once the first-run install
 * attempt has completed (success or failure), so the Review tab can wait for content to exist.
 */
object InstallStatus {
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _finished = MutableStateFlow(false)
    val finished: StateFlow<Boolean> = _finished

    fun report(message: String) {
        _message.value = message
        _finished.value = true
    }

    fun clear() {
        _message.value = null
        _finished.value = true
    }
}
