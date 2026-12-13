package hu.sx4.diagnosztika

import org.junit.Assert.*
import org.junit.Test

class DashboardLayoutTest {
    private val base = DashboardLayout.default

    @Test fun defaultMatchesTheBuiltInPagesAndSurvivesStorage() {
        assertEquals(GaugeSlot(0x0C, GaugeStyle.BIG), base.pages[0].first())
        assertTrue(0x14 in base.pages[1].map { it.pid })
        assertEquals(base, DashboardLayout.parse(base.encode()))
        assertEquals(base, DashboardLayout.parse(null))
    }

    @Test fun damagedOrUnsafeStoredValuesFallBackToTheDefault() {
        listOf("", "zz", "0C:B", "0C:X|", "0C:B,0C:D|", "99:D|", "0C:B|0D:D|05:D", "0C:BB|").forEach {
            assertEquals(it, base, DashboardLayout.parse(it))
        }
        assertEquals(DashboardLayout(listOf(emptyList(), emptyList())), DashboardLayout.parse("|"))
    }

    @Test fun addRestyleMoveAndRemoveKeepEveryInstrumentUnique() {
        val added = base.add(1, 0x3C, GaugeStyle.DIGITAL)
        assertEquals(GaugeSlot(0x3C, GaugeStyle.DIGITAL), added.pages[1].last())
        assertThrows(IllegalArgumentException::class.java) { added.add(0, 0x3C, GaugeStyle.DIAL) }
        assertEquals(GaugeStyle.BIG, added.restyle(0x3C, GaugeStyle.BIG).pages[1].last().style)
        assertEquals(0x3C, added.move(0x3C, -1).pages[1].dropLast(1).last().pid)
        assertEquals(added, added.move(0x3C, 5))
        val moved = added.moveToPage(0x3C, 0)
        assertEquals(0, moved.pageOf(0x3C)); assertFalse(0x3C in moved.pages[1].map { it.pid })
        assertNull(moved.remove(0x3C).pageOf(0x3C))
        assertEquals(added.remove(0x3C), base)
    }

    @Test fun pagesAreLimitedAndOnlyCatalogInstrumentsAreAccepted() {
        var full = DashboardLayout(listOf(emptyList(), emptyList()))
        Gauges.catalog.take(DashboardLayout.MAX_PER_PAGE).forEach { full = full.add(0, it.pid, GaugeStyle.DIGITAL) }
        assertFalse(full.canAdd(0)); assertTrue(full.canAdd(1))
        val spare = Gauges.catalog.drop(DashboardLayout.MAX_PER_PAGE).first().pid
        assertThrows(IllegalArgumentException::class.java) { full.add(0, spare, GaugeStyle.DIAL) }
        assertEquals(full, full.moveToPage(spare, 0))
        assertThrows(IllegalArgumentException::class.java) { DashboardLayout(listOf(listOf(GaugeSlot(0x99, GaugeStyle.DIAL)), emptyList())) }
        assertEquals(Gauges.catalog.size, Gauges.catalog.map { it.pid }.toSet().size)
    }
}
