package id.azavern.backupcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class ToolRunTest {
    private val clock = AtomicLong()
    private val progress = mutableListOf<Pair<Int, String>>()
    private val fixture = ToolDriveFixture().apply { add("tree", "Tree", "root", FOLDER) }

    // Protect the fixture's maps and generated IDs while allowing requests to overlap.
    private val drive = object : WritableDrive by fixture {
        @Synchronized override fun get(id: String) = fixture.get(id)
        @Synchronized override fun children(parent: String) = fixture.children(parent)
        @Synchronized override fun childNamed(parent: String, name: String) = fixture.childNamed(parent, name)
        @Synchronized override fun rename(id: String, name: String) = fixture.rename(id, name)
        @Synchronized override fun create(parent: String, name: String) = fixture.create(parent, name)
        @Synchronized override fun copy(id: String, parent: String, name: String) = fixture.copy(id, parent, name)
    }

    private fun runWithClock(drive: WritableDrive, files: Int, rate: Int) =
        ToolRun(drive, files, rate, clock::get) { clock.addAndGet(it) }

    private fun perform(plan: DrivePlan, remote: WritableDrive = drive, rate: Int = 8): Outcome {
        val timed = object : DrivePlan by plan {
            override fun apply(drive: WritableDrive, rate: Int) =
                (plan as ParallelToolPlan).execute(runWithClock(drive, parallelFiles, rate))
        }
        return runChanges(timed, remote, rate) { done, name -> progress.add(done to name) }
    }

    @Test fun startsAndWritesArePacedSeparatelyWithoutSavingIdleTime() {
        val run = runWithClock(drive, 16, 3)
        val interval = TimeUnit.MILLISECONDS.toNanos(334)
        run.forEach((1..16).toList(), { false }) {}
        assertEquals(15 * interval, clock.get())
        assertEquals("Sub", run.get("sub").name)
        run.rename("sub", "Changed")
        assertEquals(15 * interval, clock.get())
        assertEquals("Changed", run.get("sub").name)
        val folder = run.create("target", "New")
        assertEquals(16 * interval, clock.get())
        val afterIdle = clock.addAndGet(TimeUnit.MINUTES.toNanos(1))
        run.copy("srcfile", folder.id, "One")
        assertEquals(afterIdle, clock.get())
        run.copy("subfile", folder.id, "Two")
        assertEquals(afterIdle + interval, clock.get())
    }

    @Test fun removingSalinanAndItsSpacePreservesSixFoldersAndAll182FileIds() {
        repeat(6) { fixture.add("part$it", "Salinan Bagian $it", "tree", FOLDER) }
        val expected = (1..182).associate { number ->
            val parent = if (number <= 180) "part${number % 6}" else "tree"
            val name = "Episode $number.mp4"
            fixture.add("episode$number", "Salinan $name", parent)
            "episode$number" to (parent to name)
        }
        val form = ToolForm(Tool.RENAME, source = drive.get("tree"), renameMode = RenameMode.REPLACE,
            find = "Salinan ", replacement = "")
        val plan = form.plan(drive, "A")
        assertEquals(182, plan.parallelFiles)
        assertEquals(6, plan.lines.count { it.skipped })
        assertTrue(fixture.writes.isEmpty())

        val result = perform(plan)
        assertNull(result.error)
        assertEquals(182, result.count)
        assertEquals(182, fixture.writes.size)
        assertEquals(expected, fixture.writes.associate { it.id to (it.parents.single() to it.name) })
        assertEquals((1..182).toList(), progress.map { it.first })
        assertEquals(expected.values.map { it.second }.toSet(), progress.map { it.second }.toSet())
        repeat(6) { assertEquals("Salinan Bagian $it", drive.get("part$it").name) }
        assertFalse(form.plan(drive, "A").actionable)
    }

    @Test fun fifteenRenamesKeepSerialDelayAndFinishBeforeRenamingTheirFolder() {
        fixture.add("part", "Salinan Bagian", "tree", FOLDER)
        repeat(15) { fixture.add("f$it", "Salinan $it.txt", "part") }
        fixture.add("keep", "SalinanTanpaSpasi.txt", "part")
        fixture.add("link", "Salinan Link", "part", SHORTCUT)
        val plan = planRename(drive, "A", "tree", null, "Salinan ", scope = RenameScope.BOTH)
        assertEquals(15, plan.parallelFiles)
        val result = perform(plan)
        assertNull(result.error)
        assertEquals(16, result.count)
        assertEquals(TimeUnit.MILLISECONDS.toNanos(15 * 300L), clock.get())
        assertEquals("part", fixture.writes.last().id)
        assertEquals("SalinanTanpaSpasi.txt", drive.get("keep").name)
        assertEquals("Salinan Link", drive.get("link").name)
    }

    @Test fun sixteenNewCopiesRunEightAtATimeWithFolderCreationBetweenGroups() {
        fixture.add("part", "Subfolder", "tree", FOLDER)
        fixture.add("old", "Existing", "tree")
        fixture.add("existing", "Existing", "target", origin = "old")
        fixture.add("link", "Link", "tree", SHORTCUT)
        repeat(8) {
            fixture.add("first$it", "A$it", "tree")
            fixture.add("second$it", "B$it", "part")
        }
        val plan = planClone(drive, "A", "tree", "target")
        assertEquals(16, plan.parallelFiles)
        val group = CyclicBarrier(8)
        val remote = object : WritableDrive by drive {
            override fun copy(id: String, parent: String, name: String): Remote {
                group.await(5, TimeUnit.SECONDS)
                return drive.copy(id, parent, name)
            }
        }
        val result = perform(plan, remote)
        assertNull(result.error)
        assertEquals(17, result.count)
        assertEquals((1..17).toList(), progress.map { it.first })
        assertEquals(9 to "Subfolder", progress[8])
        val folder = fixture.writes.single { it.folder }
        assertEquals(listOf("target"), folder.parents)
        assertEquals((0..7).map { "first$it" }.toSet(), fixture.writes.take(8).map { it.cloneSource }.toSet())
        assertEquals((0..7).map { "second$it" }.toSet(), drive.children(folder.id).map { it.cloneSource }.toSet())
        val repeated = planClone(drive, "A", "tree", "target")
        assertEquals(0, repeated.parallelFiles)
        assertFalse(repeated.actionable)
    }

    @Test fun firstRejectionStopsNewWritesDrainsTheOtherWorkerAndKeepsProgress() {
        for (i in 1..16) fixture.add("f$i", "Salinan $i.txt", "tree")
        val plan = planRename(drive, "A", "tree", null, "Salinan ")
        val thirdReading = CountDownLatch(1)
        val drained = CountDownLatch(1)
        val attempts = AtomicInteger()
        val rejection = DriveFailure(429, retryAfterMillis = 4_000L)
        val remote = object : WritableDrive by drive {
            override fun get(id: String): Remote {
                if (id == "f3") {
                    thirdReading.countDown()
                    try {
                        CountDownLatch(1).await(5, TimeUnit.SECONDS)
                        error("Worker was never interrupted")
                    } catch (_: InterruptedException) {
                        drained.countDown()
                        throw DriveFailure(403)
                    }
                }
                return drive.get(id)
            }

            override fun rename(id: String, name: String): Remote {
                attempts.incrementAndGet()
                if (id == "f2") {
                    check(thirdReading.await(5, TimeUnit.SECONDS))
                    throw rejection
                }
                return drive.rename(id, name)
            }
        }
        val result = perform(plan, remote, rate = 2)
        assertEquals(R.string.drive_limited, result.error)
        assertEquals(rejection.advice, result.advice)
        assertEquals(0L, drained.count)
        assertEquals(2, attempts.get())
        assertEquals(1, result.count)
        assertEquals(listOf(1 to "1.txt"), progress)
        assertEquals("f1", fixture.writes.single().id)
    }

    @Test fun salinanPrefixMatchesLiterallyAndDistinguishesSpacingAndCase() {
        fixture.add("ok1", "Salinan Episode 01.mp4", "tree")
        fixture.add("dbl", "Salinan  Double.mp4", "tree")
        fixture.add("nospace", "SalinanEpisode.mp4", "tree")
        fixture.add("under", "Salinan_Episode.mp4", "tree")
        fixture.add("bare", "Salinan", "tree")
        fixture.add("lower", "salinan lowercase.mp4", "tree")
        fixture.add("upper", "SALINAN UPPER.mp4", "tree")
        fixture.add("mid", "Arsip Salinan Tengah.mp4", "tree")
        fixture.add("repeat", "Salinan Salinan Berlapis.mp4", "tree")
        fixture.add("dir", "Salinan Folder", "tree", FOLDER)
        fixture.add("link", "Salinan Link.mp4", "tree", SHORTCUT)

        val plan = planRename(drive, "A", "tree", null, find = "Salinan ", replace = "")
        assertTrue(fixture.writes.isEmpty())
        assertEquals(4, plan.parallelFiles)
        assertEquals(7, plan.lines.count { it.skipped })
        assertEquals(
            setOf(R.string.rename_no_match, R.string.rename_skip_folder, R.string.rename_skip_shortcut),
            plan.lines.filter { it.skipped }.map { it.label }.toSet()
        )

        val outcome = perform(plan)
        assertNull(outcome.error)
        assertEquals(4, outcome.count)

        assertEquals("Episode 01.mp4", drive.get("ok1").name)
        assertEquals(" Double.mp4", drive.get("dbl").name)
        assertEquals("Arsip Tengah.mp4", drive.get("mid").name)
        assertEquals("Berlapis.mp4", drive.get("repeat").name)

        assertEquals("SalinanEpisode.mp4", drive.get("nospace").name)
        assertEquals("Salinan_Episode.mp4", drive.get("under").name)
        assertEquals("Salinan", drive.get("bare").name)
        assertEquals("salinan lowercase.mp4", drive.get("lower").name)
        assertEquals("SALINAN UPPER.mp4", drive.get("upper").name)
        assertEquals("Salinan Folder", drive.get("dir").name)
        assertEquals("Salinan Link.mp4", drive.get("link").name)
    }

    private fun addDriveDataset182(prefix: String): Map<String, Pair<String, String>> {
        repeat(6) { index -> fixture.add("part$index", "${prefix}Folder $index", "tree", FOLDER) }
        return (1..182).associate { number ->
            val parent = if (number <= 180) "part${(number - 1) % 6}" else "tree"
            val baseName = "File ${number.toString().padStart(3, '0')}.dat"
            fixture.add("item$number", "$prefix$baseName", parent)
            "item$number" to (parent to baseName)
        }
    }

    @Test fun clone182FilesAcross6FoldersEnforcesFolderBarrierAndIsIdempotent() {
        val sourceFiles = addDriveDataset182("")
        val plan = planClone(drive, "A", "tree", "target")
        assertEquals(182, plan.parallelFiles)
        assertEquals(188, plan.lines.size)
        assertEquals(6, plan.lines.count { it.label == R.string.create_folder })
        assertEquals(182, plan.lines.count { it.label == R.string.clone_file })
        assertTrue(fixture.writes.isEmpty())

        val outcome = perform(plan, rate = 6)
        assertNull(outcome.error)
        assertEquals(188, outcome.count)
        assertEquals(188, fixture.writes.size)
        assertEquals((1..188).toList(), progress.map { it.first })

        val folderIndexByName = fixture.writes.withIndex()
            .filter { it.value.folder }
            .associate { it.value.name to it.index }
        assertEquals(6, folderIndexByName.size)

        val folderIdByName = fixture.writes.filter { it.folder }.associate { it.name to it.id }
        val copied = fixture.writes.withIndex().filter { !it.value.folder }
        assertEquals(182, copied.size)
        assertEquals(sourceFiles.keys, copied.map { it.value.cloneSource }.toSet())

        for ((writeIdx, item) in copied) {
            val expectedParent = sourceFiles.getValue(item.cloneSource!!).first
            if (expectedParent == "tree") {
                assertEquals(listOf("target"), item.parents)
            } else {
                val folderName = drive.get(expectedParent).name
                assertEquals(listOf(folderIdByName.getValue(folderName)), item.parents)
                assertTrue(folderIndexByName.getValue(folderName) < writeIdx)
            }
        }

        val second = planClone(drive, "A", "tree", "target")
        assertFalse(second.actionable)
        assertEquals(0, second.parallelFiles)
        assertEquals(0, second.apply(drive))
        assertEquals(188, fixture.writes.size)
    }
}
