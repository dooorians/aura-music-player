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
}
