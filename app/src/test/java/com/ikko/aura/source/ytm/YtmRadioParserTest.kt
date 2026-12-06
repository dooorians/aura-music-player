package com.ikko.aura.source.ytm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YtmRadioParserTest {

    @Test
    fun parsesRadioTracksSkippingSeedDuplicatesAndVideos() {
        val json = """
            {
              "contents": {
                "singleColumnMusicWatchNextResultsRenderer": {
                  "tabbedRenderer": {
                    "watchNextTabbedResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "musicQueueRenderer": {
                              "content": {
                                "playlistPanelRenderer": {
                                  "contents": [
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "videoId": "seed1234567",
                                        "title": { "runs": [{ "text": "Seed Track" }] },
                                        "longBylineText": { "runs": [{ "text": "Seed Artist", "navigationEndpoint": { "browseEndpoint": { "browseId": "UCseed" } } }] },
                                        "lengthText": { "runs": [{ "text": "3:15" }] }
                                      }
                                    },
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "videoId": "sim00000001",
                                        "title": { "runs": [{ "text": "Similar Song" }] },
                                        "longBylineText": {
                                          "runs": [
                                            { "text": "Artist A", "navigationEndpoint": { "browseEndpoint": { "browseId": "UCa" } } },
                                            { "text": " & " },
                                            { "text": "Artist B", "navigationEndpoint": { "browseEndpoint": { "browseId": "UCb" } } },
                                            { "text": " • " },
                                            { "text": "Great Album", "navigationEndpoint": { "browseEndpoint": { "browseId": "MPREb_123" } } },
                                            { "text": " • " },
                                            { "text": "2024" }
                                          ]
                                        },
                                        "lengthText": { "runs": [{ "text": "3:42" }] },
                                        "thumbnail": { "thumbnails": [{ "url": "https://lh3.googleusercontent.com/abc=w120-h120", "width": 120 }] }
                                      }
                                    },
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "videoId": "sim00000001",
                                        "title": { "runs": [{ "text": "Similar Song" }] },
                                        "longBylineText": { "runs": [{ "text": "Artist A" }] },
                                        "lengthText": { "runs": [{ "text": "3:42" }] }
                                      }
                                    },
                                    {
                                      "playlistPanelVideoRenderer": {
                                        "videoId": "vid00000002",
                                        "title": { "runs": [{ "text": "Some Song (Official Music Video)" }] },
                                        "longBylineText": { "runs": [{ "text": "Artist C" }] },
                                        "lengthText": { "runs": [{ "text": "4:00" }] }
                                      }
                                    }
                                  ]
                                }
                              }
                            }
                          }
                        }
                      }]
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val tracks = YtmClient.parseRadioTracks(json, seedVideoId = "seed1234567", limit = 10)
        assertEquals(1, tracks.size)
        val first = tracks[0]
        assertEquals("sim00000001", first.videoId)
        assertEquals("Similar Song", first.title)
        assertEquals("Artist A, Artist B", first.artist)
        assertEquals("Great Album", first.albumTitle)
        assertEquals("MPREb_123", first.albumId)
        assertEquals(222_000L, first.durationMs)
        assertTrue(first.isSong)
    }
}
