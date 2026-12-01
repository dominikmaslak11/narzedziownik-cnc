package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class UsageTest {
    private fun Usage.times(key: String, n: Int) = (1..n).fold(this) { usage, _ -> usage.used(key) }

    @Test fun functionAppearsAfterSecondUse() {
        assertEquals(emptyList<String>(), Usage().used("A").quick)
        assertEquals(listOf("A"), Usage().times("A", 2).quick)
    }

    @Test fun placesStayStable() {
        val four = Usage().times("A", 5).times("B", 3).times("C", 8).times("D", 4)
        assertEquals(listOf("A", "B", "C", "D"), four.quick)
        // Większa liczba użyć nie przestawia kafli.
        assertEquals(four.quick, four.times("D", 10).quick)
    }

    @Test fun strongNewcomerReplacesWeakestInPlace() {
        val four = Usage().times("A", 6).times("B", 2).times("C", 6).times("D", 6)
        assertEquals(listOf("A", "B", "C", "D"), four.quick)
        assertEquals(listOf("A", "E", "C", "D"), four.times("E", 4).quick)
    }

    @Test fun groupsSortedByUseAndStableOtherwise() {
        val usage = Usage().times("c", 3)
        assertEquals(listOf("c", "a", "b"), usage.order(listOf("a", "b", "c")) { listOf(it) })
        assertEquals(listOf("a", "b"), Usage().order(listOf("a", "b")) { listOf(it) })
    }

    @Test fun survivesSavingAndBrokenData() {
        val usage = Usage().times("A", 3)
        assertEquals(usage, Usage.decode(usage.encode()))
        assertEquals(Usage(), Usage.decode("śmieci"))
        val list = (1..8).fold(emptyList<Recent>()) { all, i -> Recent.push(all, Recent("drill", "X", "W$i")) }
        assertEquals(Recent.LIMIT, list.size)
        val again = Recent.push(list, list[3])
        assertEquals(list[3], again.first())
        assertEquals(again, Recent.decode(Recent.encode(again)))
        assertEquals(emptyList<Recent>(), Recent.decode(null))
    }
}
