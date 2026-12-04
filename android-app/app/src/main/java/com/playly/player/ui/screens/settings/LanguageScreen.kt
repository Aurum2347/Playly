package com.playly.player.ui.screens.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.playly.player.R
import com.playly.player.core.SearchText
import com.playly.player.core.i18n.AppLanguage
import com.playly.player.core.i18n.AppLanguages
import com.playly.player.core.i18n.AppLocale
import com.playly.player.designsystem.PlaylyTheme
import com.playly.player.designsystem.components.PlaylyIcon
import com.playly.player.designsystem.components.PlaylyTextField
import com.playly.player.designsystem.components.PlaylyTopBar
import com.playly.player.designsystem.components.RowDivider
import com.playly.player.designsystem.components.SectionHeader
import com.playly.player.designsystem.components.SettingsGroup

/** The fun languages' names in the UI language (official ones come from the system's locale data). */
internal val FUN_NAMES = mapOf(
    "pirate-en" to R.string.lang_fun_pirate_en,
    "pirate-ru" to R.string.lang_fun_pirate_ru,
    "lolcat-en" to R.string.lang_fun_lolcat_en,
    "lolcat-ru" to R.string.lang_fun_lolcat_ru,
    "morse" to R.string.lang_fun_morse,
    "la" to R.string.lang_fun_la,
)

/** [language]'s name in the UI language ("Немецкий", "German"). */
@Composable
internal fun localizedName(language: AppLanguage): String {
    val res = FUN_NAMES[language.id]
    if (res != null) return stringResource(res)
    val ui = LocalConfiguration.current.locales[0]
    return AppLanguages.displayName(language, ui)
}

/**
 * Settings → Language: "System default", then the official languages and the fun ones, with
 * search. Big rows (flag, the name in the language itself, the name in the UI language). A tap
 * switches at once: the activity is recreated in place (no app restart, playback goes on).
 */
@Composable
fun LanguageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val chosen = remember { AppLocale.chosen(context) }
    val system = remember { AppLocale.systemLanguage() }
    var query by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }

    val names = AppLanguages.ALL.associate { it.id to localizedName(it) }
    val needle = SearchText.normalize(query)
    fun matches(language: AppLanguage): Boolean = needle.isEmpty() ||
        SearchText.key(language.nativeName, names[language.id], AppLanguages.displayName(language, java.util.Locale.ENGLISH), language.id)
            .contains(needle)
    val official = AppLanguages.official.filter(::matches)
    val funny = AppLanguages.funLanguages.filter(::matches)

    fun pick(language: AppLanguage?) {
        if (language?.id == chosen?.id) return
        context.findActivity()?.let { AppLocale.select(it, language) }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        PlaylyTopBar(title = stringResource(R.string.settings_language), onBack = onBack, scrolled = scrolled)
        PlaylyTextField(
            value = query,
            onValueChange = { query = it },
            label = stringResource(R.string.language_search_hint),
            leadingIcon = R.drawable.ic_search,
            onClear = { query = "" },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xs),
        )
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = PlaylyTheme.spacing.xl),
        ) {
            if (needle.isEmpty()) {
                item(key = "system") {
                    Spacer(Modifier.height(PlaylyTheme.spacing.sm))
                    SettingsGroup {
                        LanguageRow(
                            flag = "🌐",
                            title = stringResource(R.string.language_system),
                            subtitle = stringResource(R.string.language_system_summary, system.nativeName),
                            selected = chosen == null,
                            onClick = { pick(null) },
                        )
                    }
                }
            }
            if (official.isNotEmpty()) {
                item(key = "official") {
                    SectionHeader(stringResource(R.string.language_group_official))
                    SettingsGroup {
                        official.forEachIndexed { i, language ->
                            if (i > 0) RowDivider()
                            LanguageRow(language, names.getValue(language.id), language.id == chosen?.id) { pick(language) }
                        }
                    }
                }
            }
            if (funny.isNotEmpty()) {
                item(key = "fun") {
                    SectionHeader(stringResource(R.string.language_group_fun))
                    SettingsGroup {
                        funny.forEachIndexed { i, language ->
                            if (i > 0) RowDivider()
                            LanguageRow(language, names.getValue(language.id), language.id == chosen?.id) { pick(language) }
                        }
                    }
                    Text(
                        stringResource(R.string.language_fun_note),
                        style = PlaylyTheme.typography.subtitle,
                        color = PlaylyTheme.colors.textMuted,
                        modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.sm),
                    )
                }
            }
            if (official.isEmpty() && funny.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.language_empty),
                        style = PlaylyTheme.typography.title,
                        color = PlaylyTheme.colors.textMuted,
                        modifier = Modifier.padding(horizontal = PlaylyTheme.spacing.page, vertical = PlaylyTheme.spacing.xl),
                    )
                }
            }
            item(key = "nav-inset") { Column(Modifier.navigationBarsPadding()) {} }
        }
    }
}

@Composable
private fun LanguageRow(language: AppLanguage, localized: String, selected: Boolean, onClick: () -> Unit) {
    LanguageRow(
        flag = language.flag,
        title = language.nativeName,
        // The UI's own language needs no second name.
        subtitle = localized.takeIf { !it.equals(language.nativeName, ignoreCase = true) },
        selected = selected,
        onClick = onClick,
    )
}

@Composable
private fun LanguageRow(flag: String, title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    val colors = PlaylyTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = PlaylyTheme.spacing.md, vertical = PlaylyTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(PlaylyTheme.spacing.md),
    ) {
        Text(flag, fontSize = 26.sp, modifier = Modifier.width(36.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = PlaylyTheme.typography.title, color = colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = PlaylyTheme.typography.subtitle, color = colors.textMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) {
            PlaylyIcon(R.drawable.ic_check, contentDescription = stringResource(R.string.language_selected), tint = colors.accent)
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
