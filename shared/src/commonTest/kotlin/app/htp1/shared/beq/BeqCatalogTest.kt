package app.htp1.shared.beq

import app.htp1.shared.client.BeqFilterType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BeqCatalogTest {

    private val sample = """
    [
      {"digest":"d1","title":"10 Cloverfield Lane","sortTitle":"10 cloverfield lane",
       "year":"2016","content_type":"film","author":"aron7awol","audioTypes":["Atmos"],
       "language":"English","source":"Disc","mv":"0",
       "filters":[{"type":"LowShelf","freq":33.0,"gain":5.6,"q":0.68,"count":2},
                  {"type":"PeakingEQ","freq":62.0,"gain":-2.4,"q":1.1}]},
      {"digest":"d2","title":"The Bear","sortTitle":"bear","year":"2022","content_type":"TV",
       "season":"1","episode":"3","audioTypes":["DD+"],"language":"English","source":"Hulu",
       "filters":[{"type":"HighShelf","freq":90.0,"gain":3.0,"q":0.7}]},
      {"digest":"d3","title":"Broken Entry","year":"2020","content_type":"film",
       "filters":[{"type":"AllPass","freq":50.0,"gain":0.0,"q":1.0}]}
    ]
    """.trimIndent()

    private val catalog = BeqCatalog.parse(sample)

    @Test
    fun unknownFilterTypeDropsEntryWhole() {
        assertEquals(listOf("d1", "d2"), catalog.entries.map { it.digest })
        assertNull(catalog.lookup("d3"))
    }

    @Test
    fun countExpandsIntoRepeatedBiquads() {
        val filters = catalog.lookup("d1")!!.toBeqFilters()!!
        assertEquals(3, filters.size) // LowShelf ×2 + PeakingEQ
        assertEquals(BeqFilterType.LOW_SHELF, filters[0].type)
        assertEquals(BeqFilterType.LOW_SHELF, filters[1].type)
        assertEquals(BeqFilterType.PEAKING, filters[2].type)
    }

    @Test
    fun highShelfMapsToDeviceType2() {
        assertEquals(
            BeqFilterType.HIGH_SHELF,
            catalog.lookup("d2")!!.toBeqFilters()!![0].type,
        )
        assertEquals(2, BeqFilterType.HIGH_SHELF.deviceValue)
    }

    @Test
    fun searchByTitleAndFilters() {
        assertEquals(listOf("d1"), catalog.search(BeqSearchFilters(query = "cloverfield")).map { it.digest })
        assertEquals(listOf("d2"), catalog.search(BeqSearchFilters(contentType = "TV")).map { it.digest })
        assertEquals(listOf("d1"), catalog.search(BeqSearchFilters(contentType = "film")).map { it.digest })
        assertEquals(listOf("d2"), catalog.search(BeqSearchFilters(source = "Hulu")).map { it.digest })
        assertTrue(catalog.search(BeqSearchFilters(query = "nothing")).isEmpty())
    }

    @Test
    fun displayTitles() {
        assertEquals("10 Cloverfield Lane (2016)", catalog.lookup("d1")!!.displayTitle)
        assertEquals("The Bear (2022) S1E3", catalog.lookup("d2")!!.displayTitle)
        assertTrue(catalog.lookup("d2")!!.isTv)
    }

    @Test
    fun shelfGainHeadroom() {
        assertEquals(11.2, catalog.lookup("d1")!!.totalPositiveShelfGain(), 0.001)
    }

    @Test
    fun slimUpstreamDropsUnknownTypesAndKeepsFields() {
        val (slim, count) = BeqCatalogRepository.slimUpstream(sample)
        assertEquals(2, count)
        val reparsed = BeqCatalog.parse(slim)
        assertEquals(listOf("d1", "d2"), reparsed.entries.map { it.digest })
        assertEquals("Disc", reparsed.lookup("d1")!!.source)
        assertEquals(2, reparsed.lookup("d1")!!.filters[0].count) // count preserved
    }
}
