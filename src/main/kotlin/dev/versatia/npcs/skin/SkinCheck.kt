package dev.versatia.npcs.skin

/**
 * What the words after `/npcs skin set` name: a source, then the words of a path of its skins, one word each. [paths]
 * holds the paths of each source by its name.
 */
internal sealed interface SkinCheck {
    data class Valid(val skin: ChosenSkin) : SkinCheck

    /** [typed] names a source or part of a path, not yet a skin; one of [next] may follow it. */
    data class Incomplete(val typed: String, val next: List<String>) : SkinCheck

    /** Nothing is named [typed]; [next] would fit where it goes wrong. */
    data class Unknown(val typed: String, val next: List<String>) : SkinCheck

    companion object {
        fun of(paths: Map<String, Collection<String>>, words: List<String>): SkinCheck {
            val typed = words.joinToString(" ")
            val source = words.firstOrNull()
            val path = words.drop(1).joinToString("/")
            if (source != null && path in paths[source].orEmpty()) return Valid(ChosenSkin(source, path))
            var matched = 0
            while (matched < words.size && words[matched] in nextWords(paths, words.take(matched))) matched++
            val next = nextWords(paths, words.take(matched))
            return if (matched == words.size) Incomplete(typed, next) else Unknown(typed, next)
        }
    }
}

/** The words that may follow [words]: a source first, then the words of its paths. */
internal fun nextWords(paths: Map<String, Collection<String>>, words: List<String>): List<String> {
    val source = words.firstOrNull() ?: return paths.keys.sorted()
    val prefix = words.drop(1)
    return paths[source].orEmpty()
        .map { it.split('/') }
        .filter { it.size > prefix.size && it.subList(0, prefix.size) == prefix }
        .map { it[prefix.size] }
        .distinct()
        .sorted()
}

/** What completes the last word of [typed], everything written after `/npcs skin set`. */
internal fun skinCompletions(typed: String, paths: Map<String, Collection<String>>): List<String> {
    val words = typed.split(' ')
    return nextWords(paths, words.dropLast(1).filter(String::isNotEmpty)).filter { it.startsWith(words.last(), ignoreCase = true) }
}
