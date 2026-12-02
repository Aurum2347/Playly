package com.playly.player.data.library

import com.playly.player.data.db.LibrarySourceEntity

/**
 * 2.1 fix stage 2: tracks added as single files, without moving them into a music folder, belong
 * to one hidden source row with this marker instead of a tree URI. Their rows are owned by it like
 * a folder's (rescans check them, "Reset" forgets them) and each file keeps its own persisted
 * read grant. The row never shows up as a folder.
 */
object LooseFiles {
    const val SOURCE_URI = "playly:files"
}

/** The hidden source of separately added files, not a folder. */
val LibrarySourceEntity.isLoose: Boolean get() = treeUri == LooseFiles.SOURCE_URI
