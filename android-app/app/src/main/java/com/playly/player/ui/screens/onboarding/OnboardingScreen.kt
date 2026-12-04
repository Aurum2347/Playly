package com.playly.player.ui.screens.onboarding

import com.playly.player.ui.screens.settings.LanguageScreen
import com.playly.player.core.i18n.AppLocale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import com.playly.player.ui.PlaylySnackbarHost
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.appear
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawBehind
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.playly.player.R
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyButton
import com.playly.player.designsystem.components.PlaylyButtonStyle
import com.playly.player.designsystem.components.PlaylyLogo
import com.playly.player.ui.CollectMessages
import com.playly.player.ui.LocalSnackbarHostState
import com.playly.player.ui.PlaylySnackbar
import com.playly.player.ui.rememberFolderPicker
import com.playly.player.ui.screens.library.LibraryViewModel

/**
 * First launch (spec §4, §15): explain the offline idea and let the user pick the one folder
 * the library is built from. No device-wide permission: the system picker grants that folder only.
 * "Later" never blocks: the empty library offers the same picker.
 */
@Composable
fun OnboardingScreen(
    onFinished: (openLibrary: Boolean) -> Unit,
    viewModel: LibraryViewModel = viewModel(factory = LibraryViewModel.Factory),
) {
    CollectMessages(viewModel.messages)
    val pickFolder = rememberFolderPicker { uri -> viewModel.addSource(uri) { onFinished(true) } }

    // The language can be changed before anything else (the list is the one from Settings).
    var languageOpen by rememberSaveable { mutableStateOf(false) }
    if (languageOpen) {
        BackHandler { languageOpen = false }
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            LanguageScreen(onBack = { languageOpen = false })
        }
        return
    }

    val motion = PlaylyTheme.motion
    val glow = PlaylyTheme.colors.accent
    Box(
        Modifier
            .fillMaxSize()
            // A soft glow behind the logo, so the first screen is not a flat black page.
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(glow.copy(alpha = GLOW_ALPHA), Color.Transparent),
                        center = Offset(size.width / 2, size.height * 0.32f),
                        radius = size.minDimension * 0.75f,
                    ),
                )
            }
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        LanguageChip(Modifier.align(Alignment.TopEnd).padding(PlaylyTheme.spacing.md)) { languageOpen = true }
        Column(Modifier.fillMaxSize().padding(horizontal = PlaylyTheme.spacing.xl)) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    modifier = Modifier.widthIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PlaylyLogo(size = 88.dp, modifier = Modifier.appear(motion))
                    Spacer(Modifier.height(PlaylyTheme.spacing.xl))
                    Text(
                        stringResource(R.string.onboarding_title),
                        style = PlaylyTheme.typography.pageTitle,
                        color = PlaylyTheme.colors.textPrimary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.appear(motion, STAGGER_MS).semantics { heading() },
                    )
                    Spacer(Modifier.height(PlaylyTheme.spacing.xs))
                    Text(
                        stringResource(R.string.onboarding_subtitle),
                        style = PlaylyTheme.typography.body,
                        color = PlaylyTheme.colors.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.appear(motion, STAGGER_MS * 2),
                    )
                    Spacer(Modifier.height(PlaylyTheme.spacing.xxl))
                    Column(verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.md)) {
                        Point(R.drawable.ic_music_note, stringResource(R.string.onboarding_point_offline), Modifier.appear(motion, STAGGER_MS * 3))
                        Point(R.drawable.ic_check, stringResource(R.string.onboarding_point_account), Modifier.appear(motion, STAGGER_MS * 4))
                        Point(R.drawable.ic_folder, stringResource(R.string.onboarding_point_device), Modifier.appear(motion, STAGGER_MS * 5))
                    }
                }
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = PlaylyTheme.spacing.md).appear(motion, STAGGER_MS * 6),
                verticalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
            ) {
                PlaylyButton(
                    text = stringResource(R.string.action_pick_folder),
                    onClick = pickFolder,
                    modifier = Modifier.fillMaxWidth(),
                    icon = R.drawable.ic_folder,
                )
                PlaylyButton(
                    text = stringResource(R.string.action_later),
                    onClick = { onFinished(false) },
                    modifier = Modifier.fillMaxWidth(),
                    style = PlaylyButtonStyle.Text,
                )
            }
        }
        PlaylySnackbarHost(LocalSnackbarHostState.current, Modifier.align(Alignment.BottomCenter)) { PlaylySnackbar(it.visuals.message, onDismiss = it::dismiss) }
    }
}

@Composable
private fun Point(@DrawableRes icon: Int, text: String, modifier: Modifier = Modifier) {
    val colors = PlaylyTheme.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(36.dp).clip(PlaylyTheme.shapes.pill).background(colors.element), contentAlignment = Alignment.Center) {
            PlaylyIcon(icon, contentDescription = null, tint = colors.textPrimary, size = 18.dp)
        }
        Spacer(Modifier.size(PlaylyTheme.spacing.sm))
        Text(text, style = PlaylyTheme.typography.body, color = colors.textSecondary)
    }
}

private const val STAGGER_MS = 70
private const val GLOW_ALPHA = 0.16f

/** "🇩🇪 Deutsch" in the corner of the first screen: opens the language list. */
@Composable
private fun LanguageChip(modifier: Modifier = Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val language = remember { AppLocale.effective(context) }
    val colors = PlaylyTheme.colors
    val label = stringResource(R.string.settings_language)
    Row(
        modifier
            .clip(PlaylyTheme.shapes.pill)
            .background(colors.element)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label + ": " + language.nativeName }
            .padding(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.xs),
    ) {
        PlaylyIcon(R.drawable.ic_language, contentDescription = null, tint = colors.textSecondary, size = 18.dp)
        Text(language.nativeName, style = PlaylyTheme.typography.body, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp))
    }
}

