package com.ikko.aura.reco

/**
 * What keeps a station one thing: the songs that come after the seed are of its style. Judged on the artists' own tags (the style families their leading tags
 * are in, see [StyleFit]), so that a station of a rapper does not go on with a folk singer because a source listed them as "similar", and a quiet night does
 * not slide into metal. A song whose artist is of no known style is kept out unless there is too little left, and then comes last.
 * Pure, so it is checked without a device.
 */
object StationCoherence {
    /** Fewer songs than this of the seed's style: what no style is known of fills the station up. */
    const val MIN_KEPT = 8

    /**
     * [songs] with their artists' tags ([tagsOf], by the artist's key), reduced to the ones that are of the seed's style. With no style known for the seed,
     * nothing can be judged and the list is returned as it is.
     */
    fun <T> keep(seedTags: Collection<String>, songs: List<T>, artistOf: (T) -> String, tagsOf: (String) -> Collection<String>?): List<T> {
        val seed = StyleFit.families(seedTags)
        if (seed.isEmpty()) return songs
        val of = ArrayList<T>()
        val unknown = ArrayList<T>()
        for (s in songs) {
            val families = tagsOf(ArtistNames.primaryKey(artistOf(s)))?.let { StyleFit.families(it) }.orEmpty()
            when {
                families.isEmpty() -> unknown += s
                families.any { it in seed } -> of += s
            }
        }
        return if (of.size >= MIN_KEPT) of else of + unknown
    }
}
