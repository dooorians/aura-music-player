package com.ikko.aura.viewmodel

import androidx.lifecycle.ViewModel
import com.ikko.aura.reco.authority.ArtistDiscographies
import com.ikko.aura.reco.authority.ReleaseType
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the album of the song playing is (an album, an EP, a single), for the words of the player's menu. */
@HiltViewModel
class ReleaseKindViewModel @Inject constructor(
    private val discographies: ArtistDiscographies,
) : ViewModel() {

    /**
     * The kind of [album] among [artist]'s releases, as their discography (Deezer's and MusicBrainz's lists) says it: null when it cannot be told
     * (no network, an artist the catalogues do not know, a release they do not list). The first answer for an artist asks the catalogues; the
     * next ones are kept.
     */
    suspend fun kindOf(artist: String, album: String): ReleaseType? = withContext(Dispatchers.IO) {
        com.ikko.aura.util.runCatchingCancellable { discographies.of(artist)?.typeOf(album) }.getOrNull()
    }

    companion object {
        private val KIND_AT_THE_END = Regex("""(?i)(?:\s[-–—]\s|\s*[(\[])\s*(single|ep)\s*[)\]]?\s*$""")

        /** What the title says by itself: "Honey - EP", "Honey (Single)". Null when it says nothing. */
        fun fromTitle(title: String?): ReleaseType? {
            val word = title?.let { KIND_AT_THE_END.find(it.trim())?.groupValues?.get(1) }?.lowercase() ?: return null
            return if (word == "ep") ReleaseType.EP else ReleaseType.SINGLE
        }

        /** The words of the row that opens the release: "Voir l'album", "Voir l'EP", "Voir le single". */
        fun rowLabel(kind: ReleaseType?): String = when (kind) {
            ReleaseType.EP -> "Voir l'EP"
            ReleaseType.SINGLE -> "Voir le single"
            else -> "Voir l'album"
        }
    }
}
