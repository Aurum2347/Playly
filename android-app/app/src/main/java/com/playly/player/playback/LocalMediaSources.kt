package com.playly.player.playback

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory

/**
 * Media sources for local files, shared by the main player and the crossfade tail so both map a
 * position to the same byte. Files without a seek table (ADTS AAC, AMR, MP3 without a header)
 * get constant-bitrate seeking, always, so they are seekable and the system controls keep their
 * seek bar (2.3: an ADTS file had no ACTION_SEEK_TO at all on the platform session).
 *
 * MP3 index seeking (Mp3Extractor.FLAG_ENABLE_INDEX_SEEKING) was measured and left out: for a
 * VBR file without a Xing/VBRI table it leaves the duration unknown until the whole file is
 * read, while the library length is the same first-frame estimate, so the position could run
 * past the length shown in the shade.
 */
@UnstableApi
internal object LocalMediaSources {
    fun extractors(): ExtractorsFactory = DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)
        .setConstantBitrateSeekingAlwaysEnabled(true)

    fun factory(context: Context): MediaSource.Factory = DefaultMediaSourceFactory(context, extractors())
}
