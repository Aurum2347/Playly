package com.playly.player.ui.screens.backdrop

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.playly.player.R
import com.playly.player.ui.container
import com.playly.player.data.artwork.Artwork
import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.SettingsRepository
import com.playly.player.data.settings.ParticleImageStore
import com.playly.player.data.settings.ParticleRules
import com.playly.player.data.settings.WallpaperStore
import com.playly.player.playback.PlaybackController
import com.playly.player.ui.UiMessage
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The background editor (2.1 stage 7). Everything happens on a draft; Save writes it in one go,
 * leaving discards it (also a picture imported meanwhile). Survives rotation.
 */
class BackdropEditorViewModel(
    private val settings: SettingsRepository,
    private val wallpaper: WallpaperStore,
    playback: PlaybackController,
    private val themes: com.playly.player.data.settings.ThemeLibrary,
    private val particleImages: ParticleImageStore,
) : ViewModel() {
    private val _saved = MutableStateFlow<BackdropDraft?>(null)
    private val _draft = MutableStateFlow<BackdropDraft?>(null)
    /** Null until the saved background has loaded. */
    val draft: StateFlow<BackdropDraft?> = _draft.asStateFlow()
    val saved: StateFlow<BackdropDraft?> = _saved.asStateFlow()


    val artwork: StateFlow<Artwork?> = playback.state
        .map { it.nowPlaying?.artwork }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages: Flow<UiMessage> = _messages.receiveAsFlow()

    private val _closed = MutableStateFlow(false)
    /** True once Save has written the draft; the screen then goes back. */
    val closed: StateFlow<Boolean> = _closed.asStateFlow()

    private var committed = false

    init {
        viewModelScope.launch {
            val app = settings.settings.first()
            val start = BackdropDraft(app.backdrop, app.wallpaperFile)
            _saved.value = start
            if (_draft.value == null) _draft.value = start
        }
    }

    fun edit(transform: (BackdropStyle) -> BackdropStyle) {
        _draft.value = _draft.value?.let { it.copy(style = transform(it.style)) }
    }

    fun setKind(kind: BackdropKind) {
        _draft.value = _draft.value?.let { BackdropDraftRules.withKind(it, kind) }
    }

    fun importImage(uri: Uri) {
        viewModelScope.launch {
            val name = wallpaper.import(uri)
            if (name == null) {
                _messages.send(UiMessage(R.string.message_wallpaper_invalid))
                return@launch
            }
            _draft.value = _draft.value?.let { BackdropDraftRules.withImage(it, name) }
        }
    }

    fun removeImage() {
        _draft.value = _draft.value?.let(BackdropDraftRules::withoutImage)
    }

    fun resetEffects() = edit { it.withDefaultEffects() }

    /** Own particle pictures from [uris], as many as still fit (2.2). */
    fun importParticles(uris: List<Uri>) {
        val room = _draft.value?.style?.particleImages?.let(ParticleRules::roomFor) ?: return
        if (uris.isEmpty()) return
        viewModelScope.launch {
            if (room == 0 || uris.size > room) _messages.send(UiMessage(R.string.particles_images_full, listOf(ParticleRules.MAX_IMAGES)))
            val names = particleImages.import(uris, room)
            if (names.isEmpty() && room > 0) _messages.send(UiMessage(R.string.message_wallpaper_invalid))
            edit { it.copy(particleImages = ParticleRules.addImages(it.particleImages, names)) }
        }
    }

    fun removeParticle(name: String) = edit { it.copy(particleImages = ParticleRules.removeImage(it.particleImages, name)) }

    fun clearParticles() = edit { it.copy(particleImages = emptyList()) }

    /** Own particle pictures still named by the saved background or a saved theme; the rest are deleted. */
    private suspend fun pruneParticles(style: BackdropStyle) {
        val themes = settings.settings.first().userThemes
        particleImages.prune((style.particleImages + themes.flatMap { it.backdrop.particleImages }).toSet())
    }

    fun save() {
        val draft = _draft.value ?: return
        viewModelScope.launch {
            // A theme saved before 2.1 stage 4 still shows this wallpaper: give it a copy first.
            themes.migrateLegacy()
            settings.setBackdrop(draft.style, draft.file)
            committed = true
            wallpaper.prune(draft.file)
            pruneParticles(draft.style)
            _saved.value = draft
            _closed.value = true
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    override fun onCleared() {
        // Left without saving: a picture imported meanwhile goes; the saved one stays.
        val saved = _saved.value ?: return
        if (!committed && _draft.value?.file != saved.file) GlobalScope.launch { wallpaper.prune(saved.file) }
        if (!committed && _draft.value?.style?.particleImages != saved.style.particleImages) GlobalScope.launch { pruneParticles(saved.style) }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer { BackdropEditorViewModel(container.settings, container.wallpaper, container.playback, container.themes, container.particleImages) }
        }
    }
}
