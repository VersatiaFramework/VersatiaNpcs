package dev.versatia.npcs.dialogue

import dev.versatia.util.config.ConfigurationValueException
import java.io.File
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.error.YAMLException

/**
 * The `dialogues` folder of the data folder: every `.yml` file in it, to any depth, is a dialogue whose id is its path
 * without `.yml` (`talmeria/guard`). All of them are read or none: the error names every file that fails and its place.
 */
internal object DialogueFiles {
    const val FOLDER = "dialogues"

    /** The longest id a dialogue may have, as the database keeps it. */
    const val MAX_ID = 200

    fun any(folder: File) = files(folder).any()

    /** What tells that a file changed: its path, when it was last written and its size. */
    data class Stamp(val path: String, val modified: Long, val size: Long)

    fun stamp(folder: File) = files(folder).map { Stamp(it.path, it.lastModified(), it.length()) }.toList()

    fun read(folder: File, reader: DialogueReader): Map<String, Dialogue> {
        val errors = mutableListOf<String>()
        val dialogues = files(folder).mapNotNull { file ->
            val path = file.relativeTo(folder).invariantSeparatorsPath
            try {
                val id = path.removeSuffix(".yml")
                if (id.split('/').any { !DialogueReader.NAME.matches(it) }) {
                    throw ConfigurationValueException("Its folders and its name, the dialogue's id, are each ${DialogueReader.NAMING}")
                }
                if (id.length > MAX_ID) throw ConfigurationValueException("Its path, the dialogue's id, is longer than $MAX_ID characters")
                id to parse(id, file.readText(), reader)
            } catch (e: ConfigurationValueException) {
                errors += "$FOLDER/$path: ${e.message}"
                null
            }
        }.toMap()
        if (errors.isNotEmpty()) throw ConfigurationValueException("Dialogues cannot be read:\n" + errors.joinToString("\n"))
        return dialogues
    }

    /** Which dialogue's `npcs:` names each NPC, by number and by name; an NPC that two files name fails, naming both. */
    fun speakers(dialogues: Collection<Dialogue>): Pair<Map<Int, Dialogue>, Map<String, Dialogue>> {
        val errors = mutableListOf<String>()
        fun <K> index(keys: (Dialogue) -> Set<K>, what: (K) -> String) = HashMap<K, Dialogue>().also { index ->
            for (dialogue in dialogues) for (key in keys(dialogue)) {
                index.putIfAbsent(key, dialogue)?.let { errors += "${what(key)} is in the npcs: of both \"${path(it)}\" and \"${path(dialogue)}\"" }
            }
        }
        val speakers = index(Dialogue::numbers) { "The NPC $it" } to index(Dialogue::names) { "The name \"$it\"" }
        if (errors.isNotEmpty()) throw ConfigurationValueException("Dialogues cannot be read; an NPC is in the npcs: of one file at most:\n" + errors.joinToString("\n"))
        return speakers
    }

    fun path(dialogue: Dialogue) = "$FOLDER/${dialogue.id}.yml"

    private fun files(folder: File) =
        if (folder.isDirectory) folder.walkTopDown().filter { it.isFile && it.extension == "yml" }.sortedBy { it.invariantSeparatorsPath } else emptySequence()

    fun parse(id: String, yaml: String, reader: DialogueReader): Dialogue {
        val root = try {
            Yaml(SafeConstructor(LoaderOptions().apply { isAllowDuplicateKeys = false })).load<Any?>(yaml)
        } catch (e: YAMLException) {
            throw ConfigurationValueException("Not YAML: ${e.message}")
        }
        return reader.read(id, DialogueValue(root, ""))
    }
}
