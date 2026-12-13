package hu.sx4.diagnosztika

import android.app.AlertDialog
import android.os.Looper
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35])
@LooperMode(LooperMode.Mode.PAUSED)
class InstrumentEditorTest {
    private fun get(a: MainActivity, name: String) = MainActivity::class.java.getDeclaredField(name).apply { isAccessible = true }.get(a)
    private fun gauge(a: MainActivity, pid: Int): GaugeView? = a.window.decorView.findViewWithTag("gauge-%02X".format(pid))
    private fun latestDialog() = ShadowDialog.getLatestDialog() as AlertDialog

    @Test fun addedInstrumentIsShownAndSurvivesANewActivity() {
        val first = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val a = first.get()
            assertNull(gauge(a, 0x3C))
            val editor = get(a, "instrumentEditor") as InstrumentEditor
            val panel = get(a, "instruments") as InstrumentPanel
            editor.save(panel.layout.add(1, 0x3C, GaugeStyle.DIGITAL).remove(0x0D))
            assertNotNull(gauge(a, 0x3C)); assertNull(gauge(a, 0x0D))
        } finally { first.pause().stop().destroy() }
        val second = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val a = second.get()
            assertNotNull(gauge(a, 0x3C)); assertNull(gauge(a, 0x0D))
            assertEquals(1, (get(a, "instruments") as InstrumentPanel).layout.pageOf(0x3C))
        } finally { second.pause().stop().destroy() }
    }

    @Test fun sensorListOffersOnlySupportedInstrumentsInDemo() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val a = controller.get()
            a.window.decorView.findViewWithTag<View>("dashboard-tab-4").performClick()
            (get(a, "instrumentEditor") as InstrumentEditor).save(DashboardLayout(listOf(emptyList(), emptyList())))
            (get(a, "instrumentEditor") as InstrumentEditor).add()
            shadowOf(Looper.getMainLooper()).idle()
            val list = latestDialog().listView
            val adapter = list.adapter
            val labels = (0 until adapter.count).map { adapter.getItem(it).toString() }
            val rpm = labels.indexOfFirst { it.startsWith("Fordulatszám") }
            val speed = labels.indexOfFirst { it.startsWith("Sebesség") }
            assertTrue(adapter.isEnabled(rpm))
            assertFalse(adapter.isEnabled(speed)); assertTrue(labels[speed].contains("a DEMO nem szimulálja"))
            assertTrue(rpm < speed)
        } finally { controller.pause().stop().destroy() }
    }

    @Test fun longPressOpensTheInstrumentMenuAndRemoveDeletesIt() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        try {
            val a = controller.get()
            a.window.decorView.findViewWithTag<View>("dashboard-tab-4").performClick()
            assertTrue(gauge(a, 0x05)!!.performLongClick())
            shadowOf(Looper.getMainLooper()).idle()
            val dialog = latestDialog()
            val items = (0 until dialog.listView.adapter.count).map { dialog.listView.adapter.getItem(it).toString() }
            assertTrue(items.contains("Eltávolítás"))
            shadowOf(dialog.listView).performItemClick(items.indexOf("Eltávolítás"))
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(gauge(a, 0x05))
            assertNull((get(a, "instruments") as InstrumentPanel).layout.pageOf(0x05))
        } finally { controller.pause().stop().destroy() }
    }
}
