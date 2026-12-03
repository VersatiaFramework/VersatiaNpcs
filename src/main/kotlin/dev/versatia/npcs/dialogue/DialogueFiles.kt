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
