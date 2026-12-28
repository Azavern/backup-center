package id.azavern.backupcenter

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.KeyGenerator

class MappingsTest {
    @get:Rule val folder = TemporaryFolder()
    private val secret = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val vault = AccountVault({ folder.root }) { secret }
    private val config = Mappings(vault)
    private val pair = Mapping("Foto", "main", Local("test:album", "Album", 0, 0, true), Remote("r", "Foto", FOLDER))

    @Test fun previewDoesNotPersistAndCommitIsIsolated() {
        val empty = FolderSettings()
        val add = config.preview("A", empty, Edit.SET, pair)
        assertEquals(empty, config.read("A"))
        config.commit(add)
        assertEquals(listOf(pair), config.read("A").entries)
        assertEquals(empty, config.read("B"))
        assertThrows(Problem::class.java) { config.commit(add) }
        val move = config.preview("A", config.read("A"), Edit.MOVE, pair.copy(scope = "other"))
        config.commit(move)
        val after = config.read("A")
        assertEquals("other", after.entries.single().scope)
        val remove = config.preview("A", after, Edit.REMOVE, after.entries.single())
        assertEquals(after, config.read("A"))
        config.commit(remove)
        assertEquals(empty, config.read("A"))
    }

    @Test fun replacementKeepsOtherAccountAndArchive() {
        config.commit(config.preview("A", FolderSettings(), Edit.QUARTERLY, target = pair.target))
        config.commit(config.preview("A", config.read("A"), Edit.SET, pair))
        val newPair = pair.copy(target = Remote("new", "New", FOLDER))
        val plan = config.preview("A", config.read("A"), Edit.SET, newPair)
        assertEquals(2, plan.lines.size)
        config.commit(plan)
        assertEquals(newPair, config.read("A").entries.single())
        assertEquals(pair.target, config.read("A").quarterly)
        config.commit(config.preview("B", FolderSettings(), Edit.SET, pair))
        config.erase("A")
        assertEquals(FolderSettings(), config.read("A"))
        assertEquals(pair, config.read("B").entries.single())
    }

    @Test fun rejectInvalidKeyAndOrphanMove() {
        for (key in listOf("", "0Ab", "a b", "A".repeat(33))) {
            assertThrows(Problem::class.java) {
                config.preview("A", FolderSettings(), Edit.SET, pair.copy(key = key))
            }
        }
        assertThrows(Problem::class.java) { config.preview("A", FolderSettings(), Edit.MOVE, pair) }
    }
}
