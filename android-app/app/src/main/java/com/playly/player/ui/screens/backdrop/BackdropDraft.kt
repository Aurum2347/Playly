package com.playly.player.ui.screens.backdrop

import com.playly.player.data.settings.BackdropKind
import com.playly.player.data.settings.BackdropRules
import com.playly.player.data.settings.BackdropStyle
import com.playly.player.data.settings.withParticlesOf

/** What the editor changes: the style and the picture file (in the app's wallpaper folder). */
data class BackdropDraft(val style: BackdropStyle, val file: String?)

/** Pure draft rules of the editor, so unit tests can run them. */
object BackdropDraftRules {
    /** A new kind; leaving "None" starts from that kind's own effects. */
    fun withKind(draft: BackdropDraft, kind: BackdropKind): BackdropDraft {
        val old = draft.style
        if (old.kind == kind) return draft
        val style = if (old.kind == BackdropKind.None) BackdropRules.defaultsFor(kind).copy(
            offsetX = old.offsetX, offsetY = old.offsetY, scale = old.scale, gradient = old.gradient, solidColor = old.solidColor,
        ).withParticlesOf(old) else old.copy(kind = kind)
        return draft.copy(style = style)
    }

    /** A freshly imported picture: shown centred and unzoomed. */
    fun withImage(draft: BackdropDraft, file: String): BackdropDraft {
        val base = withKind(draft, BackdropKind.Image)
        return BackdropDraft(base.style.copy(offsetX = 0f, offsetY = 0f, scale = 1f), file)
    }

    fun withoutImage(draft: BackdropDraft): BackdropDraft {
        val kind = if (draft.style.kind == BackdropKind.Image) BackdropKind.None else draft.style.kind
        return BackdropDraft(draft.style.copy(kind = kind), null)
    }

    fun isDirty(saved: BackdropDraft?, draft: BackdropDraft?): Boolean =
        saved != null && draft != null && (saved.file != draft.file || saved.style.normalized() != draft.style.normalized())
}
