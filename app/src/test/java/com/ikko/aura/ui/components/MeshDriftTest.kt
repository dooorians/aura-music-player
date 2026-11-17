package com.ikko.aura.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeshDriftTest {
    @Test fun `the field holds while a cover goes to its page`() = assertTrue(MeshDrift.heldDuring(HeroPhase.Opening))

    @Test fun `the field holds while a page goes back to its cover`() = assertTrue(MeshDrift.heldDuring(HeroPhase.Closing))

    @Test fun `the field drifts when nothing is travelling`() = assertFalse(MeshDrift.heldDuring(HeroPhase.Idle))

    @Test fun `the field drifts on a page that is open`() = assertFalse(MeshDrift.heldDuring(HeroPhase.Settled))
}
