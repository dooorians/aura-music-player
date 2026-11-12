package com.ikko.aura.source.jiosaavn

import com.ikko.aura.source.PlayableSource
import com.ikko.aura.source.SourceId
import com.ikko.aura.source.SourceProvider
import com.ikko.aura.source.SourceTrackRef
import com.ikko.aura.source.ytm.YtmDownloads
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JioSaavnSource @Inject constructor(
    private val downloads: YtmDownloads,
) : SourceProvider {

    override val id = SourceId("jiosaavn")
    
    override suspend fun playable(itemId: String): PlayableSource? {
        downloads.fileFor("jiosaavn:$itemId")?.let { (file, mime) ->
            return PlayableSource(
                ref = SourceTrackRef(id, itemId),
                uri = android.net.Uri.fromFile(file).toString(),
                mimeType = mime,
                randomAccess = true,
            )
        }
        return PlayableSource(
            ref = SourceTrackRef(id, itemId),
            uri = "jiosaavn://$itemId",
            mimeType = null,
            randomAccess = false,
        )
    }
}
