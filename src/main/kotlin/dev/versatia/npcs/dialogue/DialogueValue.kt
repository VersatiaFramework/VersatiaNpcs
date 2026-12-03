package dev.versatia.npcs.dialogue

import dev.versatia.util.config.ConfigurationValueException

/**
 * A value of a dialogue file, at [place], its path in the file (`nodes.greeting.choices[2].actions[1].give`). An action
 * or a condition reads what follows its name through it; every getter, and [fail], throws an error naming the place.
 */
class DialogueValue internal constructor(private val value: Any?, val place: String) {
    /** True when nothing follows the name: `- checkpoint` rather than `- checkpoint: stand-by`. */
    val isAbsent get() = value == null
    val isMap get() = value is Map<*, *>
    val isList get() = value is List<*>
    internal val isText get() = value is String

    /** Text, a number or a boolean as text. */
    fun string(): String = when (value) {
        is String -> value
        is Number, is Boolean -> value.toString()
        null -> fail("is missing")
        else -> fail("is not text")
    }

    fun int(): Int = value as? Int ?: fail("is not a whole number")

    /** One text or a list of them. */
    fun strings(): List<String> = if (isList) list().map(DialogueValue::string) else listOf(string())

    fun list(): List<DialogueValue> = (value as? List<*> ?: fail("is not a list")).mapIndexed { index, item -> DialogueValue(item, "$place[${index + 1}]") }

    /** The keys of a map, in the order of the file. */
    val keys: Set<String> get() = map().keys

    /** The value under [key] of a map; [isAbsent] when the map has none. */
    operator fun get(key: String) = DialogueValue(map()[key], if (place.isEmpty()) key else "$place.$key")

    fun fail(reason: String): Nothing = throw ConfigurationValueException(if (place.isEmpty()) "The file $reason" else "Value at \"$place\" $reason")

    private fun map(): Map<String, Any?> = (value as? Map<*, *> ?: fail(if (value == null) "is missing" else "is not a map")).entries.associate { (key, item) -> key.toString() to item }
}
