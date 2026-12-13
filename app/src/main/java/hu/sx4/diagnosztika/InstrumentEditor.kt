package hu.sx4.diagnosztika

import android.app.Activity
import android.app.AlertDialog
import android.content.SharedPreferences
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter

/**
 * Add, restyle, reorder and remove instruments. Every change is saved at once and survives restarts.
 * Editing only changes the display; it starts, stops or sends nothing.
 */
internal class InstrumentEditor(
    private val activity: Activity,
    private val panel: InstrumentPanel,
    private val prefs: SharedPreferences,
    /** PIDs the selected ECU reports as supported; null while that is not known (no connection yet). */
    private val supported: () -> Set<Int>?,
    /** True while the support set is the simulator's, not a real ECU's. */
    private val simulated: () -> Boolean = { false },
) {
    init { panel.onEdit = { pid -> edit(pid) } }

    fun save(next: DashboardLayout) {
        prefs.edit().putString(KEY, next.encode()).apply()
        panel.apply(next)
    }

    fun add() {
        val layout = panel.layout
        val page = panel.page
        if (!layout.canAdd(page)) {
            message("Ezen az oldalon nincs több hely (legfeljebb ${DashboardLayout.MAX_PER_PAGE} műszer). Lapozz a másik oldalra, vagy távolíts el egyet.")
            return
        }
        val known = supported()
        val missing = if (simulated()) " • a DEMO nem szimulálja" else " • az ECU nem támogatja"
        val choices = Gauges.catalog.filter { it.pid !in layout.pids }
            .sortedBy { if (known == null || it.pid in known) 0 else 1 }
        if (choices.isEmpty()) { message("Minden elérhető műszer a műszerfalon van."); return }
        val labels = choices.map { spec ->
            "${spec.label} (${spec.unit})" + when {
                known == null -> ""
                spec.pid in known -> ""
                else -> missing
            }
        }
        // Instruments the connected ECU does not support are listed but cannot be chosen.
        val adapter = object : ArrayAdapter<String>(activity, android.R.layout.simple_list_item_1, labels) {
            override fun isEnabled(position: Int) = known == null || choices[position].pid in known
            override fun areAllItemsEnabled() = known == null || choices.all { it.pid in known }
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                super.getView(position, convertView, parent).apply { alpha = if (isEnabled(position)) 1f else .4f }
        }
        AlertDialog.Builder(activity).setTitle("Műszer hozzáadása • ${page + 1}. oldal")
            .setAdapter(adapter) { _, which ->
                val spec = choices[which]
                chooseStyle("${spec.label} megjelenése", GaugeStyle.DIAL) { style -> save(panel.layout.add(page, spec.pid, style)) }
            }
            .setNegativeButton("Mégse", null).show()
    }

    fun edit(pid: Int) {
        val layout = panel.layout
        val spec = Gauges.spec(pid) ?: return
        val page = layout.pageOf(pid) ?: return
        val other = (page + 1) % DashboardLayout.PAGES
        val slot = layout.pages[page].first { it.pid == pid }
        val actions = listOf<Pair<String, () -> Unit>>(
            "Megjelenés: ${slot.style.label}…" to { chooseStyle("${spec.label} megjelenése", slot.style) { save(panel.layout.restyle(pid, it)) } },
            "Előrébb" to { save(panel.layout.move(pid, -1)) },
            "Hátrébb" to { save(panel.layout.move(pid, 1)) },
            "Áthelyezés a(z) ${other + 1}. oldalra" to {
                if (panel.layout.canAdd(other)) save(panel.layout.moveToPage(pid, other))
                else message("A(z) ${other + 1}. oldalon nincs több hely.")
            },
            "Eltávolítás" to { save(panel.layout.remove(pid)) })
        AlertDialog.Builder(activity).setTitle(spec.label)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .setNegativeButton("Mégse", null).show()
    }

    fun reset() {
        AlertDialog.Builder(activity).setTitle("Alapelrendezés visszaállítása?")
            .setMessage("A saját műszerelrendezésed helyére az eredeti kerül.")
            .setPositiveButton("Visszaállítás") { _, _ -> save(DashboardLayout.default) }
            .setNegativeButton("Mégse", null).show()
    }

    private fun chooseStyle(title: String, current: GaugeStyle, done: (GaugeStyle) -> Unit) {
        val styles = GaugeStyle.values()
        var chosen = styles.indexOf(current)
        AlertDialog.Builder(activity).setTitle(title)
            .setSingleChoiceItems(styles.map { it.label }.toTypedArray(), chosen) { _, which -> chosen = which }
            .setPositiveButton("Kész") { _, _ -> done(styles[chosen]) }
            .setNegativeButton("Mégse", null).show()
    }

    private fun message(text: String) { AlertDialog.Builder(activity).setMessage(text).setPositiveButton("Rendben", null).show() }

    companion object {
        const val PREFS = "dashboard"
        const val KEY = "layout"
        fun load(prefs: SharedPreferences) = DashboardLayout.parse(prefs.getString(KEY, null))
    }
}
