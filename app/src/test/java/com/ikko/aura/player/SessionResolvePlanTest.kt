package com.ikko.aura.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SessionResolvePlanTest {
    @Test fun aSmallAdditionIsResolvedWholeAsBefore() {
        // Ajouter un titre, mettre à jour une pochette : tout est résolu tout de suite, comme avant.
        assertNull(SessionResolvePlan.deferrable(hasAddress = List(10) { true }))
        assertNull(SessionResolvePlan.deferrable(hasAddress = List(SessionResolvePlan.EAGER_MAX) { true }))
    }

    @Test fun aLargeQueueDefersOnlyWhatAlreadyPlays() {
        // Une bibliothèque mélangée : ce qui a déjà une adresse part tel quel, le reste est résolu tout de suite.
        val has = List(1695) { it % 100 != 7 }
        val plan = SessionResolvePlan.deferrable(has)!!
        assertEquals(has.count { it }, plan.size)
        for (i in plan) assertEquals(true, has[i])
    }

    @Test fun aWholeShuffledLibraryIsReplacedInTwoGoesAroundTheSongPlaying() {
        // 1 700 titres dont presque tous ont une meilleure adresse : remplacés un par un, chaque remplacement refaisait toute la
        // file de Media3 sur le fil de l'interface (des secondes : l'appli ne répondait plus après des « Aléatoire » répétés).
        val changed = BooleanArray(1_700) { it % 3 != 0 }
        val ranges = SessionResolvePlan.replacementRanges(playing = 800, changed = changed)
        org.junit.Assert.assertEquals(2, ranges.size)
        org.junit.Assert.assertTrue(ranges.none { 800 in it })
        // Every changed song is in a range.
        for (i in changed.indices) if (changed[i] && i != 800) org.junit.Assert.assertTrue("$i", ranges.any { i in it })
        // Each range starts and ends on a change (nothing replaced beyond them).
        for (r in ranges) { org.junit.Assert.assertTrue(changed[r.first]); org.junit.Assert.assertTrue(changed[r.last]) }
    }

    @Test fun nothingChangedNothingReplaced() {
        org.junit.Assert.assertTrue(SessionResolvePlan.replacementRanges(playing = 2, changed = BooleanArray(10)).isEmpty())
        // Only after the song playing: one range.
        val after = BooleanArray(10).also { it[5] = true; it[8] = true }
        org.junit.Assert.assertEquals(listOf(5..8), SessionResolvePlan.replacementRanges(playing = 2, changed = after))
    }
}
