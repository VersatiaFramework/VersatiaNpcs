package dev.versatia.npcs.dialogue

import dev.versatia.util.config.ConfigurationValueException
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

/** The dialogues folder: one dialogue per .yml file, its id the path, all read or none. */
class DialogueFilesTest {
    private val folder = createTempDirectory("dialogues").toFile()
    private val reader = DialogueReader(DialogueVocabulary.EMPTY)

    @AfterTest
    fun cleanUp() {
        folder.deleteRecursively()
    }

    private fun write(path: String, yaml: String) = File(folder, path).apply { parentFile.mkdirs() }.writeText(yaml)

    @Test
    fun `every yml file to any depth is a dialogue named by its path`() {
        write("old-captain.yml", "start: a\nnodes:\n  a: {text: A}")
        write("talmeria/guard.yml", "start: a\nnodes:\n  a: {text: A}")
        write("notes.txt", "not a dialogue")
        assertEquals(listOf("old-captain", "talmeria/guard"), DialogueFiles.read(folder, reader).keys.toList())
    }

    @Test
    fun `no folder means no dialogues`() = assertEquals(emptyMap(), DialogueFiles.read(File(folder, "missing"), reader))

    @Test
    fun `every file that fails is named, and none is read`() {
        write("a.yml", "start: x\nnodes:\n  a: {text: A}")
        write("b.yml", "start: a\nnodes:\n  a: {text: A}")
        write("Guard.yml", "start: a\nnodes:\n  a: {text: A}")
        val message = assertFailsWith<ConfigurationValueException> { DialogueFiles.read(folder, reader) }.message.orEmpty()
        assertContains(message, "dialogues/a.yml: Value at \"start\"")
        assertContains(message, "dialogues/Guard.yml")
        assertEquals(3, message.lines().size)
    }

    @Test
    fun `npcs names the speakers of a file, by number and by name`() {
        write("guard.yml", "npcs: [3, Strażnik Talmerii]\nstart: a\nnodes:\n  a: {text: A}")
        write("captain.yml", "npcs: 6\nstart: a\nnodes:\n  a: {text: A}")
        val (numbers, names) = DialogueFiles.speakers(DialogueFiles.read(folder, reader).values)
        assertEquals(mapOf(3 to "guard", 6 to "captain"), numbers.mapValues { it.value.id })
        assertEquals(mapOf("Strażnik Talmerii" to "guard"), names.mapValues { it.value.id })
    }

    @Test
    fun `an NPC two files name fails naming both`() {
        write("a.yml", "npcs: [3, Guard]\nstart: a\nnodes:\n  a: {text: A}")
        write("b.yml", "npcs: [3, Guard]\nstart: a\nnodes:\n  a: {text: A}")
        val message = assertFailsWith<ConfigurationValueException> { DialogueFiles.speakers(DialogueFiles.read(folder, reader).values) }.message.orEmpty()
        assertContains(message, "The NPC 3 is in the npcs: of both \"dialogues/a.yml\" and \"dialogues/b.yml\"")
        assertContains(message, "The name \"Guard\"")
    }

    @Test
    fun `the stamp changes when a file is written, added or removed`() {
        write("a.yml", "start: a\nnodes:\n  a: {text: A}")
        val before = DialogueFiles.stamp(folder)
        assertEquals(before, DialogueFiles.stamp(folder))
        write("a.yml", "start: a\nnodes:\n  a: {text: Changed}")
        val written = DialogueFiles.stamp(folder)
        assertNotEquals(before, written)
        write("b.yml", "start: a\nnodes:\n  a: {text: B}")
        assertNotEquals(written, DialogueFiles.stamp(folder))
        File(folder, "b.yml").delete()
        assertEquals(written, DialogueFiles.stamp(folder))
    }
}
