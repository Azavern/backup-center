package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Test

class ParallelPolicyTest {
    @Test fun rootIsNotARenameSourceButRemainsAnUploadDestination() {
        val root = Remote("root", "Drive", FOLDER)
        val child = Remote("child", "Folder", FOLDER, listOf("root"))
        val state = UiState(picker = Pick.SOURCE, tool = ToolForm(Tool.RENAME),
            choosing = Browser(path = listOf(root)))
        assertEquals(true, state.needsSubfolder)
        assertEquals(true, state.copy(picker = Pick.ITEM).needsSubfolder)
        assertEquals(false, state.copy(picker = Pick.UPLOAD).needsSubfolder)
        assertEquals(false, state.copy(choosing = Browser(path = listOf(root, child))).needsSubfolder)
    }

    @Test fun onlySixteenOrMoreEligibleFilesEnableTheSelectedRate() {
        assertEquals(2..8, parallelRates)
        for (rate in 2..8) {
            assertEquals(1, effectiveRate(0, rate))
            assertEquals(1, effectiveRate(15, rate))
            assertEquals(rate, effectiveRate(16, rate))
            assertEquals(rate, effectiveRate(182, rate))
        }
        for (rate in listOf(-1, 0, 1, 9)) assertEquals(1, effectiveRate(182, rate))
    }

    @Test fun intervalsRoundUpToAvoidExceedingTheSelectedRate() {
        assertEquals(listOf(500L, 334L, 250L, 200L, 167L, 143L, 125L),
            (2..8).map(::startIntervalMillis))
    }

    @Test fun uploadThresholdCountsSmallFilesAcrossFoldersOnly() {
        fun file(id: String, size: Long) = UploadItem(Local(id, id, size, 0L, false), null)
        val small = List(14) { file("file$it", 999_999L) } + file("empty", 0L)
        val folder = UploadItem(Local("sub", "Sub", 0L, 0L, true), null, small)
        val entries = listOf(folder, file("large", 1_000_000L), file("unknown", -1L))
        assertEquals(15, entries.eligibleCount())
        assertEquals(16, (entries + file("last", 1L)).eligibleCount())
    }
}
