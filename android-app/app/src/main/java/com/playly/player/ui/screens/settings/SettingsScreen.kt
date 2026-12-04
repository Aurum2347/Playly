package com.playly.player.ui.screens.settings

import com.playly.player.ui.showNow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedContent
import androidx.activity.compose.BackHandler
import android.content.ActivityNotFoundException
import android.content.Intent
import android.text.format.DateUtils
import android.text.format.Formatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.playly.player.data.artwork.CoverCache
import com.playly.player.ui.rememberCreateDocument
import com.playly.player.ui.rememberOpenDocument
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.BuildConfig
import androidx.compose.foundation.layout.padding
import com.playly.player.R
import com.playly.player.data.library.scan.LibraryFilter
import com.playly.player.data.settings.CROSSFADE_CHOICES
import com.playly.player.data.settings.QueueEndAction
import com.playly.player.data.settings.BackdropKind
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.ConfirmDialog
import com.playly.player.designsystem.components.LoadingState
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyIconButton
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.designsystem.components.RowDivider
import com.playly.player.designsystem.components.SectionHeader
import com.playly.player.designsystem.components.SettingsChoiceRow
import com.playly.player.designsystem.components.SettingsGroup
import com.playly.player.designsystem.components.SettingsRow
import com.playly.player.designsystem.components.SettingsSwitchRow
import com.playly.player.ui.CollectMessages
import com.playly.player.ui.LocalSnackbarHostState
import com.playly.player.ui.rememberFolderPicker
import com.playly.player.ui.importing.rememberAddTracks
import kotlinx.coroutines.launch

private const val SOURCE_URL = "https://github.com/Aurum2347/Playly"
private const val BACKUP_MIME = "application/json"
private val BACKUP_OPEN_MIMES = arrayOf("application/json", "text/plain", "application/octet-stream")

/** "playly-backup-2026-11-19.json" */
private fun backupFileName(): String =
    "playly-backup-" + SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date()) + ".json"

/** Only settings that actually work today; each later stage adds its own section. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenErrorLog: () -> Unit = {},
    onOpenLicenses: () -> Unit = {},
    onOpenBackdrop: () -> Unit = {},
    onOpenLanguage: () -> Unit = {},
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val progress by viewModel.scanProgress.collectAsStateWithLifecycle()
    CollectMessages(viewModel.messages)
    val context = LocalContext.current
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    val noBrowser = stringResource(R.string.message_no_browser)
    val pickFolder = rememberFolderPicker(viewModel::addSource)
    var pendingRemovalId by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmResetLibrary by rememberSaveable { mutableStateOf(false) }
    val addTracks = rememberAddTracks()
    var equalizerOpen by rememberSaveable { mutableStateOf(false) }
    var accentOpen by rememberSaveable { mutableStateOf(false) }
    var appIconOpen by rememberSaveable { mutableStateOf(false) }
    var confirmResetAppearance by rememberSaveable { mutableStateOf(false) }
    var confirmForget by rememberSaveable { mutableStateOf(false) }
    var showMissing by rememberSaveable { mutableStateOf(false) }
    var confirmClearCovers by rememberSaveable { mutableStateOf(false) }
    var confirmRestore by rememberSaveable { mutableStateOf<String?>(null) }
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val coverCacheBytes by viewModel.coverCacheBytes.collectAsStateWithLifecycle()
    val errorCount by viewModel.errorCount.collectAsStateWithLifecycle()
    var background by remember { mutableStateOf(readBackgroundStatus(context)) }
    LifecycleResumeEffect(Unit) {
        viewModel.refreshCoverCache()
        background = readBackgroundStatus(context)
        onPauseOrDispose { }
    }
    val createBackup = rememberCreateDocument(BACKUP_MIME, viewModel::exportBackup)
    // Some file managers label .json as text or binary: accept those, the content is checked.
    val openBackup = rememberOpenDocument(BACKUP_OPEN_MIMES) { confirmRestore = it.toString() }
    val openFont = rememberOpenDocument(FONT_OPEN_MIMES) { viewModel.importFont(it) }

    // A list of sections first; a section opens on its own page (Back returns to the list).
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    BackHandler(enabled = page != null) { page = null }
    val pageEnter = PlaylyTheme.motion.enter<Float>()
    val pageSlide = PlaylyTheme.motion.enter<IntOffset>()
    val pageExit = PlaylyTheme.motion.fade<Float>()

    Column(Modifier.fillMaxSize()) {
        PlaylyTopBar(
            title = stringResource(page?.title ?: R.string.settings_title),
            onBack = { if (page != null) page = null else onBack() },
        )
        val current = state
        if (current == null) {
            LoadingState(stringResource(R.string.state_loading_settings))
        } else AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState != null
                (fadeIn(pageEnter) + slideInHorizontally(pageSlide) { w -> if (forward) w / 8 else -w / 8 }) togetherWith fadeOut(pageExit)
            },
            label = "settingsPage",
        ) { shown ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = PlaylyTheme.spacing.xl),
        ) {
            if (shown == null) {
                item(key = "categories") { SettingsCategories(current, errorCount, onOpenLanguage) { page = it } }
            }
            if (shown == SettingsPage.Library) {
            item(key = "library") {
                SettingsGroup {
                    // 2.1 fix stage 2: any number of music folders, each removable. Tapping a lost one re-picks it.
                    current.sources.forEach { (source, folderTracks) ->
                        SettingsRow(
                            title = source.displayName,
                            subtitle = if (source.isAccessible) {
                                pluralStringResource(R.plurals.tracks_count, folderTracks, folderTracks)
                            } else {
                                stringResource(R.string.settings_folder_no_access)
                            },
                            icon = if (source.isAccessible) R.drawable.ic_folder else R.drawable.ic_error,
                            onClick = if (source.isAccessible) null else pickFolder,
                            trailing = {
                                PlaylyIconButton(
                                    icon = R.drawable.ic_delete,
                                    contentDescription = stringResource(R.string.action_remove_folder, source.displayName),
                                    onClick = { pendingRemovalId = source.id },
                                    tint = PlaylyTheme.colors.textSecondary,
                                )
                            },
                        )
                        RowDivider()
                    }
                    if (current.looseTrackCount > 0) {
                        SettingsRow(
                            title = stringResource(R.string.settings_loose_tracks_title),
                            subtitle = stringResource(
                                R.string.settings_loose_tracks_subtitle,
                                pluralStringResource(R.plurals.tracks_count, current.looseTrackCount, current.looseTrackCount),
                            ),
                            icon = R.drawable.ic_music_note,
                        )
                        RowDivider()
                    }
                    SettingsRow(
                        title = stringResource(if (current.sources.isEmpty()) R.string.action_pick_folder else R.string.action_add_folder),
                        subtitle = stringResource(R.string.settings_add_folder_subtitle),
                        icon = R.drawable.ic_add,
                        onClick = pickFolder,
                    )
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.action_add_tracks),
                        subtitle = stringResource(R.string.settings_add_tracks_subtitle),
                        icon = R.drawable.ic_file_download,
                        onClick = addTracks,
                    )
                    RowDivider()
                    // 2.2 S2c: shown while the last .playly import can still be taken back.
                    com.playly.player.ui.transfer.PackUndoSettingsRow()
                    SettingsRow(
                        title = stringResource(R.string.action_rescan),
                        subtitle = when {
                            progress != null -> stringResource(R.string.state_scanning_found, progress?.found ?: 0)
                            current.lastScanAt != null -> {
                                val now = System.currentTimeMillis()
                                // DateUtils renders anything under a minute as "0 minutes ago".
                                if (now - current.lastScanAt < DateUtils.MINUTE_IN_MILLIS) {
                                    stringResource(R.string.settings_rescan_subtitle_just_now)
                                } else {
                                    stringResource(
                                        R.string.settings_rescan_subtitle_last,
                                        DateUtils.getRelativeTimeSpanString(current.lastScanAt, now, DateUtils.MINUTE_IN_MILLIS).toString(),
                                    )
                                }
                            }
                            else -> stringResource(R.string.settings_rescan_subtitle_never)
                        },
                        icon = R.drawable.ic_refresh,
                        onClick = viewModel::rescan,
                    )
                    RowDivider()
                    val tracksLabel = pluralStringResource(R.plurals.tracks_count, current.trackCount, current.trackCount)
                    SettingsRow(
                        title = stringResource(R.string.settings_stats_title),
                        subtitle = if (current.unavailableCount > 0) {
                            stringResource(R.string.settings_stats_unavailable, tracksLabel, current.unavailableCount)
                        } else {
                            tracksLabel
                        },
                        icon = R.drawable.ic_music_note,
                    )
                    RowDivider()
                    SettingsChoiceRow(
                        title = stringResource(R.string.settings_min_duration_title),
                        options = LibraryFilter.MIN_DURATION_CHOICES,
                        selected = current.minTrackSeconds,
                        label = { minDurationLabel(it) },
                        onSelect = viewModel::setMinTrackSeconds,
                    )
                    current.excludedFolders.forEach { path ->
                        RowDivider()
                        HiddenFolderRow(path, onShow = { viewModel.includeFolder(path) })
                    }
                    if (current.unavailableCount > 0) {
                        RowDivider()
                        SettingsRow(
                            title = stringResource(R.string.missing_tracks_title),
                            subtitle = stringResource(R.string.missing_tracks_subtitle),
                            icon = R.drawable.ic_file_search,
                            onClick = { showMissing = true },
                        )
                        RowDivider()
                        SettingsRow(
                            title = stringResource(R.string.settings_forget_unavailable_title),
                            subtitle = pluralStringResource(
                                R.plurals.settings_forget_unavailable_subtitle,
                                current.unavailableCount,
                                current.unavailableCount,
                            ),
                            icon = R.drawable.ic_delete,
                            onClick = { confirmForget = true },
                        )
                    }
                    if (current.sources.isNotEmpty() || current.looseTrackCount > 0) {
                        RowDivider()
                        SettingsRow(
                            title = stringResource(R.string.settings_reset_library_title),
                            subtitle = stringResource(R.string.settings_reset_library_subtitle),
                            icon = R.drawable.ic_restore,
                            onClick = { confirmResetLibrary = true },
                        )
                    }
                }
            }

            }
            if (shown == SettingsPage.Playback) {
            item(key = "playback") {
                val playback = current.playback
                SettingsGroup {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_resume_title),
                        subtitle = stringResource(R.string.settings_resume_subtitle),
                        checked = playback.resumePosition,
                        onCheckedChange = viewModel::setResumePosition,
                    )
                    RowDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_noisy_title),
                        subtitle = stringResource(R.string.settings_noisy_subtitle),
                        checked = playback.pauseOnNoisy,
                        onCheckedChange = viewModel::setPauseOnNoisy,
                    )
                    RowDivider()
                    SettingsChoiceRow(
                        title = stringResource(R.string.settings_queue_end_title),
                        options = QueueEndAction.entries,
                        selected = playback.queueEnd,
                        label = { stringResource(it.label) },
                        onSelect = viewModel::setQueueEnd,
                    )
                    RowDivider()
                    SettingsChoiceRow(
                        title = stringResource(R.string.settings_crossfade_title),
                        options = CROSSFADE_CHOICES,
                        selected = playback.crossfadeSeconds,
                        label = { crossfadeLabel(it) },
                        onSelect = viewModel::setCrossfadeSeconds,
                    )
                    RowDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_level_volume_title),
                        subtitle = stringResource(R.string.settings_level_volume_subtitle),
                        checked = playback.levelVolume,
                        onCheckedChange = viewModel::setLevelVolume,
                    )
                }
            }

            }
            if (shown == SettingsPage.Sound) {
            item(key = "sound") {
                val sound = current.sound
                SettingsGroup {
                    SettingsRow(
                        title = stringResource(R.string.settings_eq_title),
                        subtitle = if (sound.eqEnabled) {
                            stringResource(R.string.settings_eq_on, stringResource(eqPresetLabel(sound.eqPreset)))
                        } else {
                            stringResource(R.string.settings_eq_off)
                        },
                        icon = R.drawable.ic_equalizer,
                        onClick = { equalizerOpen = true },
                    )
                    RowDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_mono_title),
                        subtitle = stringResource(R.string.settings_mono_subtitle),
                        checked = sound.mono,
                        onCheckedChange = viewModel::setMonoAudio,
                    )
                    RowDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_normalize_title),
                        subtitle = stringResource(R.string.settings_normalize_subtitle),
                        checked = sound.normalize,
                        onCheckedChange = viewModel::setNormalizeVolume,
                    )
                    RowDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_skip_silence_title),
                        subtitle = stringResource(R.string.settings_skip_silence_subtitle),
                        checked = sound.skipSilence,
                        onCheckedChange = viewModel::setSkipSilence,
                    )
                }
            }

            }
            if (shown == SettingsPage.Appearance) {
            item(key = "appearance") {
                SettingsGroup {
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_reduce_motion_title),
                        subtitle = stringResource(R.string.settings_reduce_motion_subtitle),
                        checked = current.reduceMotion,
                        onCheckedChange = viewModel::setReduceMotion,
                    )
                    RowDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_open_player_title),
                        subtitle = stringResource(R.string.settings_open_player_subtitle),
                        checked = current.openPlayerOnPlay,
                        onCheckedChange = viewModel::setOpenPlayerOnPlay,
                    )
                    RowDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_player_tint_title),
                        subtitle = stringResource(R.string.settings_player_tint_subtitle),
                        checked = current.playerArtworkTint,
                        onCheckedChange = viewModel::setPlayerArtworkTint,
                    )
                    RowDivider()
                    SettingsChoiceRow(
                        title = stringResource(R.string.settings_visualizer_title),
                        options = com.playly.player.data.settings.VisualizerStyle.entries,
                        selected = current.playerVisualizer,
                        label = { visualizerLabel(it) },
                        onSelect = viewModel::setPlayerVisualizer,
                    )
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.backdrop_title),
                        subtitle = stringResource(current.backdropKind.label),
                        icon = R.drawable.ic_wallpaper,
                        onClick = onOpenBackdrop,
                    )
                    RowDivider()
                    AppearanceRows(
                        current.appearance, viewModel,
                        onOpenAccent = { accentOpen = true },
                        onOpenAppIcon = { appIconOpen = true },
                    )
                    RowDivider()
                    ThemesSection(current.appearance, viewModel)
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.settings_font_title),
                        subtitle = current.customFontName ?: stringResource(R.string.settings_font_system),
                        onClick = openFont,
                        trailing = if (current.customFontName != null) {
                            {
                                PlaylyButton(
                                    text = stringResource(R.string.action_reset),
                                    onClick = viewModel::resetFont,
                                    style = PlaylyButtonStyle.Text,
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            // 2.1 stage 4: one way back to the look the app ships with.
            item(key = "appearance-reset") {
                SettingsGroup(Modifier.padding(top = PlaylyTheme.spacing.md)) {
                    SettingsRow(
                        title = stringResource(R.string.appearance_reset_title),
                        subtitle = stringResource(R.string.appearance_reset_subtitle),
                        icon = R.drawable.ic_restore,
                        onClick = { confirmResetAppearance = true },
                    )
                }
            }

            }
            if (shown == SettingsPage.Background) {
            item(key = "background") { BackgroundGroup(current.playback.keepPlayingOnSwipe, background, viewModel) }

            }
            if (shown == SettingsPage.Data) {
            item(key = "data") {
                SettingsGroup {
                    SettingsRow(
                        title = stringResource(R.string.settings_backup_title),
                        subtitle = stringResource(if (busy) R.string.settings_backup_busy else R.string.settings_backup_subtitle),
                        icon = R.drawable.ic_save,
                        onClick = if (busy) null else { { createBackup(backupFileName()) } },
                    )
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.settings_restore_title),
                        subtitle = stringResource(R.string.settings_restore_subtitle),
                        icon = R.drawable.ic_restore,
                        onClick = if (busy) null else openBackup,
                    )
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.settings_cover_cache_title),
                        subtitle = coverCacheBytes?.let {
                            stringResource(
                                R.string.settings_cover_cache_value,
                                Formatter.formatShortFileSize(context, it),
                                Formatter.formatShortFileSize(context, CoverCache.MAX_BYTES),
                            )
                        } ?: stringResource(R.string.state_loading_short),
                        icon = R.drawable.ic_image,
                        trailing = {
                            PlaylyButton(
                                text = stringResource(R.string.action_clear),
                                onClick = { confirmClearCovers = true },
                                style = PlaylyButtonStyle.Text,
                                enabled = (coverCacheBytes ?: 0) > 0,
                            )
                        },
                    )
                }
            }

            }
            if (shown == SettingsPage.About) {
            item(key = "about") {
                SettingsGroup {
                    SettingsRow(
                        title = stringResource(R.string.settings_version_title),
                        subtitle = stringResource(R.string.settings_version_value, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
                    )
                    RowDivider()
                    BuildRow()
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.settings_offline_title),
                        subtitle = stringResource(R.string.settings_offline_subtitle),
                    )
                    RowDivider()
                    SettingsRow(
                        title = stringResource(R.string.settings_source_title),
                        subtitle = SOURCE_URL.removePrefix("https://"),
                        icon = R.drawable.ic_chevron_right,
                        onClick = {
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, SOURCE_URL.toUri()))
                            } catch (_: ActivityNotFoundException) {
                                scope.launch { snackbar.showNow(noBrowser) }
                            }
                        },
                    )
                    AboutRows(errorCount, onOpenErrorLog, onOpenLicenses)
                }
            }
            }
            // Respects the inset consumed by the scaffold when the mini-player is under the page.
            item(key = "nav-inset") { Spacer(Modifier.navigationBarsPadding()) }
        }
        }

        if (accentOpen && current != null) {
            val look = current.appearance
            AccentSheet(
                current = AccentDraft(look.accentColor, look.accentGradient),
                onSave = { draft -> viewModel.setAccentStyle(draft.color, draft.gradient) },
                onDismiss = { accentOpen = false },
            )
        }

        if (appIconOpen && current != null) {
            AppIconSheet(current = current.appearance.appIcon, onSelect = viewModel::setAppIcon, onDismiss = { appIconOpen = false })
        }

        if (confirmResetAppearance) {
            ConfirmDialog(
                title = stringResource(R.string.appearance_reset_confirm_title),
                message = stringResource(R.string.appearance_reset_confirm_message),
                confirmLabel = stringResource(R.string.action_reset),
                onConfirm = {
                    confirmResetAppearance = false
                    viewModel.resetAppearance()
                },
                onDismiss = { confirmResetAppearance = false },
                dangerous = true,
            )
        }

        if (equalizerOpen && current != null) {
            EqualizerSheet(
                sound = current.sound,
                actions = EqualizerActions(
                    onEnabled = viewModel::setEqEnabled,
                    onPreset = viewModel::chooseEqPreset,
                    onBands = viewModel::setEqBands,
                    onReset = viewModel::resetEq,
                ),
                onDismiss = { equalizerOpen = false },
            )
        }

        val pending = current?.sources?.firstOrNull { it.source.id == pendingRemovalId }?.source
        if (confirmClearCovers) {
            ConfirmDialog(
                title = stringResource(R.string.dialog_clear_covers_title),
                message = stringResource(R.string.dialog_clear_covers_message),
                confirmLabel = stringResource(R.string.action_clear),
                onConfirm = {
                    confirmClearCovers = false
                    viewModel.clearCoverCache()
                },
                onDismiss = { confirmClearCovers = false },
            )
        }
        confirmRestore?.let { uri ->
            ConfirmDialog(
                title = stringResource(R.string.dialog_restore_title),
                message = stringResource(R.string.dialog_restore_message),
                confirmLabel = stringResource(R.string.action_restore),
                onConfirm = {
                    confirmRestore = null
                    viewModel.restoreBackup(uri.toUri())
                },
                onDismiss = { confirmRestore = null },
            )
        }
        if (showMissing) {
            val missing by viewModel.missingTracks.collectAsStateWithLifecycle(initialValue = emptyList())
            MissingTracksSheet(
                tracks = missing,
                onLocate = viewModel::relink,
                onForgetAll = { confirmForget = true },
                onDismiss = { showMissing = false },
            )
        }
        if (confirmForget && current != null) {
            ConfirmDialog(
                title = stringResource(R.string.dialog_forget_unavailable_title),
                message = pluralStringResource(
                    R.plurals.dialog_forget_unavailable_message,
                    current.unavailableCount,
                    current.unavailableCount,
                ),
                confirmLabel = stringResource(R.string.action_forget),
                dangerous = true,
                onConfirm = {
                    confirmForget = false
                    viewModel.forgetUnavailable()
                },
                onDismiss = { confirmForget = false },
            )
        }
        if (confirmResetLibrary) {
            ConfirmDialog(
                title = stringResource(R.string.dialog_reset_library_title),
                message = stringResource(R.string.dialog_reset_library_message),
                confirmLabel = stringResource(R.string.action_reset),
                dangerous = true,
                onConfirm = {
                    confirmResetLibrary = false
                    viewModel.resetLibrary()
                },
                onDismiss = { confirmResetLibrary = false },
            )
        }
        if (pending != null) {
            ConfirmDialog(
                title = stringResource(R.string.dialog_remove_folder_title),
                message = stringResource(R.string.dialog_remove_folder_message, pending.displayName),
                confirmLabel = stringResource(R.string.action_remove),
                dangerous = true,
                onConfirm = {
                    pendingRemovalId = null
                    viewModel.removeSource(pending)
                },
                onDismiss = { pendingRemovalId = null },
            )
        }
    }
}

/** A folder hidden from the library (stage 9.1); the button puts it back. */
@Composable
private fun HiddenFolderRow(path: String, onShow: () -> Unit) {
    val name = path.substringAfterLast('/')
    SettingsRow(
        title = stringResource(R.string.settings_hidden_folder_title, name),
        subtitle = path,
        icon = R.drawable.ic_folder,
        trailing = {
            PlaylyButton(
                text = stringResource(R.string.action_show_folder),
                onClick = onShow,
                style = PlaylyButtonStyle.Text,
            )
        },
    )
}

/** TTF / OTF under every name file managers give them; anything else is refused after the copy. */
private val FONT_OPEN_MIMES = arrayOf(
    "font/ttf", "font/otf", "font/sfnt", "application/x-font-ttf", "application/x-font-otf",
    "application/font-sfnt", "application/vnd.ms-opentype", "application/octet-stream",
)

@Composable
private fun crossfadeLabel(seconds: Int): String =
    if (seconds <= 0) stringResource(R.string.settings_crossfade_off) else stringResource(R.string.settings_crossfade_value, seconds)

@Composable
private fun minDurationLabel(seconds: Int): String =
    if (seconds <= 0) stringResource(R.string.settings_min_duration_off) else stringResource(R.string.settings_min_duration_value, seconds)

private val QueueEndAction.label: Int
    get() = when (this) {
        QueueEndAction.Stop -> R.string.settings_queue_end_stop
        QueueEndAction.Rewind -> R.string.settings_queue_end_rewind
    }

private val BackdropKind.label: Int
    get() = when (this) {
        BackdropKind.None -> R.string.settings_wallpaper_none
        BackdropKind.Image -> R.string.settings_wallpaper_custom
        BackdropKind.Cover -> R.string.backdrop_kind_cover
        BackdropKind.Gradient -> R.string.backdrop_kind_gradient
        BackdropKind.Solid -> R.string.backdrop_kind_solid
    }

@Composable
private fun visualizerLabel(style: com.playly.player.data.settings.VisualizerStyle): String = stringResource(
    when (style) {
        com.playly.player.data.settings.VisualizerStyle.Off -> R.string.settings_visualizer_off
        com.playly.player.data.settings.VisualizerStyle.Bars -> R.string.settings_visualizer_bars
        com.playly.player.data.settings.VisualizerStyle.Wave -> R.string.settings_visualizer_wave
    },
)
