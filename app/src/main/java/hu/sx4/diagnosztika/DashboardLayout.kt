package hu.sx4.diagnosztika

/** How one instrument is drawn on its page. */
enum class GaugeStyle(val code: Char, val label: String) {
    BIG('B', "Nagy óra"), DIAL('D', "Óra"), DIGITAL('N', "Digitális kijelző");
    companion object { fun of(code: Char) = values().firstOrNull { it.code == code } }
}

data class GaugeSlot(val pid: Int, val style: GaugeStyle)

/**
 * The user's instrument arrangement: a fixed number of pages, each an ordered list of slots. Only PIDs
 * from [Gauges.catalog] are allowed and each PID appears once, so a stored layout can never ask for an
 * instrument the app cannot decode. Immutable; every edit returns a new layout.
 */
data class DashboardLayout(val pages: List<List<GaugeSlot>>) {
    init {
        require(pages.size == PAGES) { "Hibás oldalszám" }
        require(pages.all { it.size <= MAX_PER_PAGE }) { "Túl sok műszer egy oldalon" }
        val pids = pages.flatten().map { it.pid }
        require(pids.size == pids.toSet().size) { "Ismétlődő műszer" }
        require(pids.all { Gauges.spec(it) != null }) { "Ismeretlen műszer" }
    }

    val pids: Set<Int> get() = pages.flatten().map { it.pid }.toSet()

    fun canAdd(page: Int) = page in pages.indices && pages[page].size < MAX_PER_PAGE

    fun add(page: Int, pid: Int, style: GaugeStyle): DashboardLayout {
        require(canAdd(page)) { "Ezen az oldalon nincs több hely" }
        require(pid !in pids) { "Ez a műszer már a műszerfalon van" }
        return edit(page) { it + GaugeSlot(pid, style) }
    }

    fun remove(pid: Int): DashboardLayout = DashboardLayout(pages.map { page -> page.filter { it.pid != pid } })

    fun restyle(pid: Int, style: GaugeStyle): DashboardLayout =
        DashboardLayout(pages.map { page -> page.map { if (it.pid == pid) it.copy(style = style) else it } })

    /** Moves the slot [by] positions within its page (clamped at the ends). */
    fun move(pid: Int, by: Int): DashboardLayout {
        val page = pageOf(pid) ?: return this
        val list = pages[page].toMutableList()
        val from = list.indexOfFirst { it.pid == pid }
        val to = (from + by).coerceIn(list.indices)
        list.add(to, list.removeAt(from))
        return edit(page) { list }
    }

    /** Moves the slot to the end of another page, if that page has room. */
    fun moveToPage(pid: Int, target: Int): DashboardLayout {
        val slot = pages.flatten().firstOrNull { it.pid == pid } ?: return this
        if (pageOf(pid) == target || !canAdd(target)) return this
        return remove(pid).edit(target) { it + slot }
    }

    fun pageOf(pid: Int): Int? = pages.indexOfFirst { page -> page.any { it.pid == pid } }.takeIf { it >= 0 }

    private fun edit(page: Int, change: (List<GaugeSlot>) -> List<GaugeSlot>) =
        DashboardLayout(pages.mapIndexed { i, slots -> if (i == page) change(slots) else slots })

    /** Compact storage form, e.g. "0C:B,0D:D|14:D"; [parse] reads it back. */
    fun encode(): String = pages.joinToString("|") { page -> page.joinToString(",") { "%02X:%c".format(it.pid, it.style.code) } }

    companion object {
        const val PAGES = 2
        const val MAX_PER_PAGE = 10

        val default = DashboardLayout(listOf(
            listOf(GaugeSlot(Gauges.rpm.pid, GaugeStyle.BIG)) +
                Gauges.engineDials.map { GaugeSlot(it.pid, GaugeStyle.DIAL) } +
                Gauges.engineDigital.map { GaugeSlot(it.pid, GaugeStyle.DIGITAL) },
            Gauges.mixtureDials.map { GaugeSlot(it.pid, GaugeStyle.DIAL) } +
                Gauges.mixtureDigital.map { GaugeSlot(it.pid, GaugeStyle.DIGITAL) }))

        /** A damaged or outdated stored value falls back to [default] instead of failing the app. */
        fun parse(text: String?): DashboardLayout {
            if (text.isNullOrBlank()) return default
            return try {
                val pages = text.split("|").map { page ->
                    if (page.isEmpty()) emptyList() else page.split(",").map { item ->
                        val (pid, style) = item.split(":").also { require(it.size == 2 && it[1].length == 1) }
                        GaugeSlot(pid.toInt(16), GaugeStyle.of(style[0]) ?: error("Ismeretlen megjelenés"))
                    }
                }
                DashboardLayout(pages)
            } catch (e: Exception) { default }
        }
    }
}
