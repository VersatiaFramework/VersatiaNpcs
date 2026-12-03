package dev.versatia.npcs.dialogue

import dev.versatia.util.config.ConfigurationValueException
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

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
}
