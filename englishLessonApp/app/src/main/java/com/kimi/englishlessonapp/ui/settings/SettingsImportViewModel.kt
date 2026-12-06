package com.kimi.englishlessonapp.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.kimi.englishlessonapp.backup.ProgressSnapshot

/**
 * Activity-scoped holder for a decoded progress import. Keeping the snapshot here — not in the
 * saved-instance-state Bundle — survives rotation in memory without a multi-MB Bundle write and,
 * crucially, without a `ProgressJson` re-encode that would re-derive `presentPreferenceKeys` as the
 * full set and re-introduce F6 (a partial file resetting local role/onboarding on Override).
 */
class SettingsImportViewModel : ViewModel() {
    var pendingSnapshot: ProgressSnapshot? by mutableStateOf(null)
        private set

    fun setPending(snapshot: ProgressSnapshot?) {
        pendingSnapshot = snapshot
    }
}
