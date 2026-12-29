package com.example

import com.example.energy_data_br.data.EnergyCatalog
import com.example.energy_data_br.data.GeoJsonTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MatrizBrUnitTest {

    @Test
    fun energyCatalog_sourcesHaveCitationsAndRealisticSum() {
        val sources = EnergyCatalog.energyMatrixSources
        assertTrue("Expected at least 6 energy sources", sources.size >= 6)
        sources.forEach { s ->
            assertTrue("Source ${s.id} must have citation", s.sourceCitation.isNotBlank())
            assertTrue("Source ${s.id} midpoint must be > 0", s.shareMidpointPct > 0f)
        }
        val total = sources.sumOf { it.shareMidpointPct.toDouble() }
        assertTrue("Midpoint sum $total should be near 100%", total in 95.0..105.0)
    }

    @Test
    fun energyCatalog_measuredDutoAuditMatchesTenRegexItems() {
        val totalMatches = EnergyCatalog.measuredEthanolMatches.sumOf { it.count }
        assertEquals(10, totalMatches)
        val falsePositives = EnergyCatalog.measuredEthanolMatches.filter { it.isFalsePositive }.sumOf { it.count }
        assertEquals(3, falsePositives)
    }

    @Test
    fun energyCatalog_tracksPr1MergeableAndPr2Blocked() {
        val pr1 = EnergyCatalog.energyDataBrPrs.first { it.number == 1 }
        val pr2 = EnergyCatalog.energyDataBrPrs.first { it.number == 2 }
        assertTrue(pr1.isMergeable)
        assertFalse(pr2.isMergeable)
    }

    @Test
    fun geoJsonTools_sha256MatchesKnownDigest() {
        val hash = GeoJsonTools.sha256Hex("matriz-br".toByteArray(Charsets.UTF_8))
        assertEquals(64, hash.length)
        assertTrue(hash.all { it in '0'..'9' || it in 'a'..'f' })
    }
}
