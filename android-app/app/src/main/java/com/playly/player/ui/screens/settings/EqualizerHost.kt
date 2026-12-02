package com.playly.player.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.data.settings.SettingsRepository
import com.playly.player.playback.audio.Equalizer
import com.playly.player.ui.container
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** The equaliser on its own, for the full-screen player (Settings has the same sheet). */
class EqualizerViewModel(private val settings: SettingsRepository) : ViewModel() {
    val sound: StateFlow<SoundSettingsUi?> = settings.settings
        .map { SoundSettingsUi.of(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setEqEnabled(enabled) }
    }

    /** A preset or a band also turns the equaliser on, as in Settings. */
    fun choosePreset(id: String) {
        viewModelScope.launch {
            settings.setEqPreset(id)
            settings.setEqEnabled(true)
        }
    }

    fun setBands(bands: Map<Int, Float>) {
        viewModelScope.launch {
            settings.setEqBands(bands)
            settings.setEqEnabled(true)
        }
    }

    fun reset() {
        viewModelScope.launch { settings.setEqPreset(Equalizer.FLAT) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { EqualizerViewModel(container.settings) }
        }
    }
}

@Composable
fun EqualizerSheetHost(onDismiss: () -> Unit, viewModel: EqualizerViewModel = viewModel(factory = EqualizerViewModel.Factory)) {
    val sound by viewModel.sound.collectAsStateWithLifecycle()
    val actions = remember(viewModel) {
        EqualizerActions(
            onEnabled = viewModel::setEnabled,
            onPreset = viewModel::choosePreset,
            onBands = viewModel::setBands,
            onReset = viewModel::reset,
        )
    }
    sound?.let { EqualizerSheet(it, actions, onDismiss) }
}
