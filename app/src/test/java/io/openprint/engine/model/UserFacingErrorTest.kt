package io.openprint.engine.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException

class UserFacingErrorTest {

    @Test
    fun http500ProducesClearPrinterErrorAndActionAdvice() {
        val raw = "HTTP 500 from 192.168.1.33 (/ipp/print)"
        val error = UserFacingErrorFormatter.format(raw)

        assertEquals("Printer Error (HTTP 500)", error.title)
        assertTrue("Explanation should mention host", error.explanation.contains("192.168.1.33"))
        assertTrue("Explanation should describe printer rejection", error.explanation.contains("rejected the job"))
        assertTrue("Action advice should mention restart/power cycle", error.actionHint.contains("restart") || error.actionHint.contains("power"))
        assertTrue("Action advice should mention paper jam or ink", error.actionHint.contains("paper") && error.actionHint.contains("ink"))
        assertTrue("Action advice should not reference non-existent Route setting", !error.actionHint.contains("Route:"))
        assertEquals(raw, error.technicalDetail)
    }

    @Test
    fun http503WithRetryAfterProvidesClearWaitTime() {
        val raw = "Scanner busy (HTTP 503, Retry-After 20s)"
        val error = UserFacingErrorFormatter.format(raw)

        assertEquals("Device is Busy (HTTP 503)", error.title)
        assertTrue("Explanation should mention busy", error.explanation.contains("busy"))
        assertTrue("Action advice should tell user to wait 20s", error.actionHint.contains("20s") || error.actionHint.contains("20 seconds"))
    }

    @Test
    fun http400GuidesUserOnPrintSettingsAndRoute() {
        val raw = "eSCL HTTP 400 for POST http://192.168.1.33/eSCL/ScanJobs"
        val error = UserFacingErrorFormatter.format(raw)

        assertEquals("Unsupported Print Settings (HTTP 400)", error.title)
        assertTrue("Advice should mention Print Setup and A4", error.actionHint.contains("Print Setup") && error.actionHint.contains("A4"))
        assertTrue("Advice should mention Add Printer", error.actionHint.contains("Add Printer"))
        assertTrue("Advice should not reference non-existent Quality & Transport", !error.actionHint.contains("Quality & Transport"))
        assertTrue("Advice should not reference non-existent Route setting", !error.actionHint.contains("Route:"))
    }

    @Test
    fun connectionRefusedExplainsWifiAndPowerState() {
        val ex = ConnectException("failed to connect to /192.168.1.33 (port 631): connect failed: ECONNREFUSED (Connection refused)")
        val error = UserFacingErrorFormatter.format(ex)

        assertEquals("Cannot Connect to Printer", error.title)
        assertTrue("Explanation should note device refused connection", error.explanation.contains("refused the network connection"))
        assertTrue("Advice should verify printer is ON", error.actionHint.contains("powered ON") || error.actionHint.contains("turned on"))
    }

    @Test
    fun timeoutGuidesUserOnSameNetworkAndSleepState() {
        val ex = SocketTimeoutException("connect timed out to 192.168.1.33:631")
        val error = UserFacingErrorFormatter.format(ex)

        assertEquals("Connection Timed Out", error.title)
        assertTrue("Advice should mention same Wi-Fi network", error.actionHint.contains("same Wi-Fi network"))
        assertTrue("Advice should mention sleep mode", error.actionHint.contains("sleep"))
    }

    @Test
    fun unreachableHostGuidesUserOnWifiNetwork() {
        val error = UserFacingErrorFormatter.format("No route to host 192.168.1.33")

        assertEquals("Printer Unreachable", error.title)
        assertTrue("Advice should mention checking Wi-Fi", error.actionHint.contains("Wi-Fi"))
    }

    @Test
    fun brokenPipeSuggestsRaw9100Route() {
        val error = UserFacingErrorFormatter.format("java.net.SocketException: Broken pipe")

        assertEquals("Connection Interrupted", error.title)
        assertTrue("Advice should suggest Add Printer / Raw 9100 or restart", error.actionHint.contains("Add Printer") && error.actionHint.contains("Raw 9100") && error.actionHint.contains("Restart"))
        assertTrue("Advice should not reference non-existent Print Setup > Transport", !error.actionHint.contains("Print Setup > Transport"))
        assertTrue("Advice should not reference non-existent Route setting", !error.actionHint.contains("Route"))
    }

    @Test
    fun scannerNextDocumentMissingProducesDocumentPlacementAdvice() {
        val error = UserFacingErrorFormatter.format("eSCL NextDocument returned HTTP 404")

        assertEquals("No Scanned Document Received", error.title)
        assertTrue("Advice should mention scanner glass or ADF feeder", error.actionHint.contains("glass") || error.actionHint.contains("feeder"))
    }

    @Test
    fun jobStateFailedPreservesExplicitUserActionHint() {
        val custom = JobState.Failed(
            message = "Paper tray empty",
            userActionHint = "Load paper into Tray 1 and close the door.",
            technicalDetail = "SNMP alert: markerSupplyEmpty"
        )
        val error = UserFacingErrorFormatter.fromJobState(custom)

        assertEquals("Print Job Failed", error.title)
        assertEquals("Paper tray empty", error.explanation)
        assertEquals("Load paper into Tray 1 and close the door.", error.actionHint)
        assertEquals("SNMP alert: markerSupplyEmpty", error.technicalDetail)
    }

    @Test
    fun passwordProtectedPdfGuidesUserOnSavingUnlockedCopy() {
        val ex = SecurityException("cannot create document. Document is password protected.")
        val error = UserFacingErrorFormatter.format(ex)

        assertEquals("Password-Protected PDF", error.title)
        assertTrue("Explanation should mention password or encrypted", error.explanation.contains("password") || error.explanation.contains("encrypted"))
        assertTrue("Advice should advise opening in Drive/Chrome and Save as PDF", error.actionHint.contains("Save as PDF"))
    }

    @Test
    fun formatCompactCombinesTitleAndAdvice() {
        val compact = UserFacingError(
            title = "Printer Error (HTTP 500)",
            explanation = "Internal error",
            actionHint = "Restart printer."
        ).formatCompact()

        assertEquals("Printer Error (HTTP 500): Restart printer.", compact)
    }

    @Test
    fun numericErrorCodeProducesDescriptiveDeviceAlert() {
        val scanError = UserFacingErrorFormatter.format("20", fallbackTitle = "Scan Failed")
        assertEquals("Scanner Hardware Alert (20)", scanError.title)
        assertTrue(scanError.explanation.contains("scanner reported status code 20"))
        assertTrue(scanError.actionHint.contains("scanner lid"))

        val printerError = UserFacingErrorFormatter.format("20", fallbackTitle = "Print Failed")
        assertEquals("Device Hardware Alert (20)", printerError.title)
        assertTrue(printerError.explanation.contains("printer reported status code 20"))
        assertTrue(printerError.actionHint.contains("printer screen for alerts"))
    }
}
