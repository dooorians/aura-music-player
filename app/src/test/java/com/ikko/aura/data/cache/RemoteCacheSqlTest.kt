package com.ikko.aura.data.cache

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteCacheSqlTest {
    @Test
    fun `a prefix read by range finds the same rows as the scan, and can use the key's index`() {
        java.sql.DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            db.createStatement().use { s ->
                s.execute("CREATE TABLE remote_cache (`key` TEXT NOT NULL, `value` TEXT NOT NULL, `fetchedAtMs` INTEGER NOT NULL, PRIMARY KEY(`key`))")
                s.execute("INSERT INTO remote_cache VALUES ('lastfm:tags_v2:a', 'x', 1), ('lastfm:tags_v2:b', 'y', 1), ('lastfm:sim:a', 'z', 1), ('lastfm;', 'w', 1)")
                fun keys(sql: String) = s.executeQuery(sql).use { r -> generateSequence { if (r.next()) r.getString(1) else null }.toList() }
                val prefix = "lastfm:tags_v2:"
                val until = InsightCache.prefixEnd(prefix)
                val scan = keys("SELECT `key` FROM remote_cache WHERE substr(`key`, 1, length('$prefix')) = '$prefix' ORDER BY `key`")
                val range = keys("SELECT `key` FROM remote_cache WHERE `key` >= '$prefix' AND `key` < '$until' ORDER BY `key`")
                assertEquals(listOf("lastfm:tags_v2:a", "lastfm:tags_v2:b"), scan)
                assertEquals(scan, range)
                // The fourth column of EXPLAIN QUERY PLAN is the step's description: SEARCH is an index lookup, SCAN a walk of the table.
                val plan = s.executeQuery("EXPLAIN QUERY PLAN SELECT `key` FROM remote_cache WHERE `key` >= '$prefix' AND `key` < '$until'")
                    .use { r -> generateSequence { if (r.next()) r.getString(4) else null }.toList() }
                assertTrue(plan.toString(), plan.isNotEmpty() && plan.all { it.startsWith("SEARCH") })
            }
        }
    }
}
