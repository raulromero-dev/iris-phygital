package app.phygital

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// The board's 911 pill (2026-12-05): SOS,<source> from the board raises one ask; the number comes
// from the setting or the trusted contact and is never made up (State.kt; same rules in State.swift).
class SosTest {
    @After fun reset() { AppState.sos.value = null; AppState.onSos = null }

    @Test fun sosLineRaisesOneAsk() {
        val got = ArrayList<SosAsk>()
        AppState.onSos = { got += it }
        AppState.onLine("SOS,touch")
        assertEquals("touch", AppState.sos.value?.source)
        AppState.onLine("SOS,touch")                       // a second tap while the countdown is up
        assertEquals(1, got.size)                          // ... is not a second ask
        AppState.sos.value = null                          // call, text or cancel ends it
        AppState.onLine("SOS,button")
        assertEquals(listOf("touch", "button"), got.map { it.source })
    }

    @Test fun sosWithoutSourceStillCounts() {
        AppState.onLine("SOS")
        assertEquals("?", AppState.sos.value?.source)
        AppState.sos.value = null
        AppState.onLine("SOS,")
        assertEquals("?", AppState.sos.value?.source)
    }

    @Test fun otherLinesLeaveItAlone() {
        AppState.onLine("SOSACK,ask")                      // the phone's own reply, echoed by a bridge
        AppState.onLine("INFO,phygital,sim,1,517")
        assertNull(AppState.sos.value)
    }

    @Test fun numberPrefersTheSettingThenTheContact() {
        assertEquals("+16175550123", sosNumberOf("+1 (617) 555-0123", "6175550199"))
        assertEquals("6175550199", sosNumberOf("", "617-555-0199"))
        assertEquals("6175550199", sosNumberOf("   ", "617 555 0199"))
        assertEquals("", sosNumberOf("", ""))              // nothing set: no number, never a default
        assertEquals("", sosNumberOf("12", "6175550199"))  // too short to dial (the dialog refuses it too)
        assertEquals("911", sosNumberOf("911", "6175550199"))   // only when the person typed it
    }
}
