package com.ivy.main

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ivy.base.model.TransactionType
import com.ivy.data.voice.GeminiKeyStore
import com.ivy.data.voice.VoiceEntryUseCase
import com.ivy.data.voice.VoiceError
import com.ivy.data.voice.VoiceField
import com.ivy.data.voice.VoiceRecorder
import com.ivy.data.voice.VoiceResult
import com.ivy.data.voice.VoiceSelection
import com.ivy.navigation.EditTransactionScreen
import com.ivy.navigation.Navigation
import com.ivy.ui.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface VoiceState {
    data object Idle : VoiceState
    data object Listening : VoiceState

    /** Recorded, and can still be cancelled before it's sent. */
    data object Sending : VoiceState
    data object Thinking : VoiceState
    data class Error(val message: Int) : VoiceState
}

@HiltViewModel
class VoiceViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val keyStore: GeminiKeyStore,
    private val recorder: VoiceRecorder,
    private val voiceEntry: VoiceEntryUseCase,
    private val nav: Navigation,
) : ViewModel() {
    var enabled by mutableStateOf(false)
        private set
    var state by mutableStateOf<VoiceState>(VoiceState.Idle)
        private set
    var cancelMillis by mutableStateOf(keyStore.cancelMillis)
        private set

    private var job: Job? = null

    fun refresh() {
        enabled = keyStore.hasKey()
        cancelMillis = keyStore.cancelMillis
    }

    fun permissionDenied() {
        state = VoiceState.Error(R.string.voice_error_permission)
    }

    fun listen() {
        job?.cancel()
        state = VoiceState.Listening
        recorder.prepare()
        job = viewModelScope.launch {
            val recording = recorder.record()
            if (recording == null) {
                state = VoiceState.Error(R.string.voice_error_microphone)
                return@launch
            }
            state = VoiceState.Sending
            delay(cancelMillis.toLong())
            state = VoiceState.Thinking
            when (val result = voiceEntry(recording)) {
                is VoiceResult.Failure -> state = VoiceState.Error(message(result.error))
                is VoiceResult.Success -> open(result.selection)
            }
        }
    }

    fun finishListening() {
        recorder.stop()
    }

    fun cancel() {
        recorder.stop()
        job?.cancel()
        state = VoiceState.Idle
    }

    private fun open(selection: VoiceSelection) {
        state = VoiceState.Idle
        // shown from here, as the screen which started voice entry is about to go away
        if (selection.uncertain.isNotEmpty()) askToCheck(selection.uncertain)
        nav.navigateTo(
            EditTransactionScreen(
                initialTransactionId = null,
                type = selection.type,
                accountId = selection.accountId?.value,
                categoryId = selection.categoryId?.value,
                toAccountId = selection.toAccountId?.value,
                amount = selection.amount,
                fromVoice = true,
                accountsChosen = selection.accountId != null &&
                    (selection.type != TransactionType.TRANSFER || selection.toAccountId != null)
            )
        )
    }

    private fun askToCheck(fields: Set<VoiceField>) {
        val names = fields.joinToString(", ") {
            context.getString(
                when (it) {
                    VoiceField.Type -> R.string.voice_field_type
                    VoiceField.Category -> R.string.voice_field_category
                    VoiceField.Account -> R.string.voice_field_account
                    VoiceField.ToAccount -> R.string.voice_field_to_account
                    VoiceField.Amount -> R.string.voice_field_amount
                }
            )
        }
        val message = context.getString(R.string.voice_check, names)
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    private fun message(error: VoiceError): Int = when (error) {
        VoiceError.NoKey -> R.string.voice_error_no_key
        VoiceError.BadKey -> R.string.voice_error_bad_key
        VoiceError.NoSpeech -> R.string.voice_error_no_speech
        VoiceError.NotATransaction -> R.string.voice_error_not_transaction
        VoiceError.NoAccounts -> R.string.voice_error_no_accounts
        VoiceError.Busy -> R.string.voice_error_busy
        VoiceError.Network -> R.string.voice_error_network
        VoiceError.Service -> R.string.voice_error_service
    }
}
