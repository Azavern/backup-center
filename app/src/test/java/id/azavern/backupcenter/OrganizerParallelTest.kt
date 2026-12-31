package id.azavern.backupcenter

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

class OrganizerParallelTest {
    private val fixture = ToolDriveFixture().apply { add("tree", "Inbox", "root", FOLDER) }
    private val clock = AtomicLong()
    private val progress = mutableListOf<Int>()

    private val drive = object : WritableDrive by fixture {
        @Synchronized override fun get(id: String) = fixture.get(id)
        @Synchronized override fun children(parent: String) = fixture.children(parent)
        @Synchronized override fun childNamed(parent: String, name: String) = fixture.childNamed(parent, name)
        @Synchronized override fun create(parent: String, name: String) = fixture.create(parent, name)
        @Synchronized override fun move(id: String, from: String, to: String) = fixture.move(id, from, to)
        @Synchronized override fun renameAndMove(id: String, from: String, to: String, name: String) =
            fixture.renameAndMove(id, from, to, name)
    }

    private fun perform(plan: DrivePlan, remote: WritableDrive = drive, rate: Int = 8): Outcome {
        val timed = object : DrivePlan by plan {
            override fun apply(drive: WritableDrive, rate: Int) = (plan as ParallelToolPlan).execute(
                ToolRun(drive, parallelFiles, rate, clock::get) { clock.addAndGet(it) })
        }
        return runChanges(timed, remote, rate) { done, _ -> progress.add(done) }
    }

    @Test fun prepareEachFolderOnceAndNumberByPreviewRegardlessOfWorkerOrder() {
        for (i in 16 downTo 1) {
            fixture.add("file$i", "file$i." + if (i <= 8) "mp4" else "jpg", "tree")
        }
        val form = ToolForm(Tool.ANIME, drive.get("tree"), drive.get("target"), grouping = Grouping.TYPE,
            pattern = NamePattern("item-"), renameOnMove = true)
        val plan = form.plan(drive, "A")
        assertEquals(16, plan.parallelFiles)
        assertEquals(2, plan.lines.count { it.label == R.string.create_folder })
        assertTrue(fixture.writes.isEmpty())

        // Require four concurrent writes and a barrier between the two categories.
        val together = CyclicBarrier(4)
        val remote = object : WritableDrive by drive {
            override fun renameAndMove(id: String, from: String, to: String, name: String): Remote {
                together.await(5, TimeUnit.SECONDS)
                return drive.renameAndMove(id, from, to, name)
            }
        }
        val result = perform(plan, remote, rate = 4)
        assertNull(result.error)
        assertEquals(18, result.count)
        assertEquals((1..18).toList(), progress)
        assertEquals("Video", fixture.writes[0].name)
        assertEquals("Gambar", fixture.writes[9].name)
        assertEquals(2, drive.children("target").size)
        assertEquals(18, fixture.writes.distinctBy { it.id }.size)
        for (i in 1..16) {
            val item = drive.get("file$i")
            val number = i.toString().padStart(3, '0')
            assertEquals(if (i <= 8) "item-$number.mp4" else "item-$number.jpg", item.name)
            assertEquals(if (i <= 8) "Video" else "Gambar", drive.get(item.parents.single()).name)
        }
        assertFalse(form.plan(drive, "A").actionable)
        assertEquals(R.string.preview_changed, perform(plan).error)
        assertEquals(18, fixture.writes.size)
    }

    @Test fun onlyValidMovesCountAndDuplicateNamesCannotClaimTheSameSlot() {
        fixture.add("folder", "Sub", "tree", FOLDER)
        fixture.add("link", "Link", "tree", SHORTCUT)
        repeat(15) { fixture.add("f$it", "$it.jpg", "tree") }
        fixture.add("duplicate", "0.jpg", "tree")
        val plan = planOrganize(drive, "A", "tree", "target", Grouping.EXTENSION, null)
        assertEquals(15, plan.parallelFiles)
        assertEquals(3, plan.lines.count { it.skipped })
        assertEquals(16, perform(plan).count)
        assertEquals(TimeUnit.MILLISECONDS.toNanos(15 * 300L), clock.get())
        val folder = drive.children("target").single()
        assertEquals("JPG", folder.name)
        assertEquals(15, drive.children(folder.id).distinctBy { it.name }.size)
        assertFalse(planOrganize(drive, "A", "tree", "target", Grouping.EXTENSION, null).actionable)
    }

    @Test fun animeMatchesOriginalTitleBeforeMovingAndRenamingOnce() {
        fixture.add("group", "Anime A", "target", FOLDER)
        fixture.add("title", "Angel Beats! (Batch)", "group", FOLDER)
        for (i in 1..16) fixture.add("ep$i", "[NEW] Angel Beats! - Episode $i.mp4", "tree")
        fixture.add("other", "notes.txt", "tree")
        val plan = planAnime(drive, "A", "tree", "target", 90.0, "Movie", "Movie", "Anime 0-9",
            NamePattern("EP-", LabelOrder.LETTER))
        assertEquals(16, plan.parallelFiles)
        assertEquals(16, perform(plan).count)
        assertEquals(16, fixture.writes.distinctBy { it.id }.size)
        assertEquals("EP-aaa.mp4", drive.get("ep1").name)
        assertEquals("EP-aap.mp4", drive.get("ep16").name)
        assertTrue(fixture.writes.all { it.parents == listOf("title") })
        assertEquals("other", drive.children("tree").single().id)
    }

    @Test fun repeatedSourceIdFailsBeforeAssigningTwoDistinctNames() {
        fixture.add("one", "one.jpg", "tree")
        val malformed = object : WritableDrive by drive {
            override fun children(parent: String): List<Remote> =
                drive.children(parent).let { if (parent == "tree") it + it else it }
        }
        val failure = assertThrows(Problem::class.java) {
            planOrganize(malformed, "A", "tree", "target", Grouping.TYPE, NamePattern())
        }
        assertEquals(R.string.drive_incomplete_list, failure.messageId)
        assertTrue(fixture.writes.isEmpty())
    }

    @Test fun lateNameCollisionLeavesThatSourceInPlace() {
        fixture.add("folder", " JPG ", "target", FOLDER)
        repeat(16) { fixture.add("file$it", "$it.jpg", "tree") }
        val plan = planOrganize(drive, "A", "tree", "target", Grouping.EXTENSION, null)
        val remote = object : WritableDrive by drive {
            override fun childNamed(parent: String, name: String) =
                if (name == "0.jpg") Remote("other", name, "image/jpeg", listOf(parent))
                else drive.childNamed(parent, name)
        }
        val outcome = perform(plan, remote)
        assertEquals(R.string.preview_changed, outcome.error)
        assertEquals(listOf("tree"), drive.get("file0").parents)
        assertEquals(fixture.writes.size, outcome.count)
        assertTrue(fixture.writes.none { it.folder })
    }

    @Test fun refusalStopsFurtherMovesAndNoLaterCategoryIsCreated() {
        fixture.add("existing", "jpg", "target", FOLDER)
        repeat(16) { fixture.add("f$it", "a$it.jpg", "tree") }
        fixture.add("later", "z.txt", "tree")
        val plan = planOrganize(drive, "A", "tree", "target", Grouping.EXTENSION, null)
        val attempts = AtomicInteger()
        val secondStarted = CountDownLatch(1)
        val drained = CountDownLatch(1)
        val remote = object : WritableDrive by drive {
            override fun move(id: String, from: String, to: String): Remote {
                if (attempts.incrementAndGet() == 1) {
                    check(secondStarted.await(5, TimeUnit.SECONDS))
                    throw DriveFailure(429, retryAfterMillis = 4_000L)
                }
                secondStarted.countDown()
                try {
                    CountDownLatch(1).await(5, TimeUnit.SECONDS)
                    error("In-flight worker did not stop")
                } catch (_: InterruptedException) {
                    drained.countDown()
                    throw DriveFailure(403)
                }
            }
        }
        val result = perform(plan, remote, rate = 2)
        assertEquals(R.string.drive_limited, result.error)
        assertEquals(0, result.count)
        assertEquals(2, attempts.get())
        assertEquals(0L, drained.count)
        assertTrue(fixture.writes.isEmpty())
    }
}
