package com.ikko.aura.reco

import com.ikko.aura.reco.authority.ArtistAuthority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class HtmlTextTest {

    @Test
    fun decodesTheEntitiesSourcesLeave() {
        assertEquals("I'VE MINE", HtmlText.decode("I&apos;VE MINE"))
        assertEquals("High & Dry / Planet Telex", HtmlText.decode("High &amp; Dry / Planet Telex"))
        assertEquals("Kaskade & Tiësto", HtmlText.decode("Kaskade &amp;amp; Tiësto"))
        assertEquals("Child's Play", HtmlText.decode("Child&#39;s Play"))
        assertEquals("Child's Play", HtmlText.decode("Child&#x27;s Play"))
        // Text that is not an entity stays as it is.
        assertEquals("Tom & Jerry", HtmlText.decode("Tom & Jerry"))
        assertEquals("R&B;", HtmlText.decode("R&B;"))
    }

    @Test
    fun anEscapedAlbumMatchesTheCatalogueOne() {
        assertEquals(TrackIdentity.titleKey("I'VE MINE"), TrackIdentity.titleKey("I&apos;VE MINE"))
        assertEquals(TrackIdentity.baseKey("S & M"), TrackIdentity.baseKey("S &amp; M"))
        assertEquals(ArtistNames.key("Simon & Garfunkel"), ArtistNames.key("Simon &amp; Garfunkel"))
    }

    @Test
    fun namesThatDifferByTheirAccentsAreKeptApart() {
        // The plain key confuses them; what is learnt of each is kept apart.
        assertEquals(ArtistNames.key("Jäde"), ArtistNames.key("JADE"))
        assertNotEquals(ArtistAuthority.lookupKey("Jäde"), ArtistAuthority.lookupKey("JADE"))
        // A name without accents keeps its plain key: nothing kept before is lost.
        assertEquals(ArtistNames.key("JADE"), ArtistAuthority.lookupKey("JADE"))
        assertEquals(ArtistAuthority.lookupKey("Jäde"), ArtistAuthority.lookupKey("jäde"))
    }
}
