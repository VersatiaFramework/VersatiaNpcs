package dev.versatia.npcs

import dev.versatia.ConditionalOnPlugin
import dev.versatia.VersatiaInternalApi
import dev.versatia.engine.descriptor.MemberTarget
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** VersatiaNpcs with and without CommandAPI and the Database module, as the generated descriptor tells VersatiaCore. */
@OptIn(VersatiaInternalApi::class)
class SoftDependenciesTest {
    private fun conditionsOf(simpleName: String): Set<String> {
        val elements = VersatiaDescriptor.elements.filter { it.target.className.substringAfterLast('.') == simpleName }
        assertTrue(elements.isNotEmpty(), "$simpleName is not in the descriptor")
        return elements.flatMap { element ->
            val annotations = element.target.annotations + (element.target as? MemberTarget)?.classAnnotations.orEmpty()
            annotations.filter { it.annotationClass == ConditionalOnPlugin::class.java.name }.flatMap { it.arguments["value"] as List<*> }.map { it.toString() }
        }.toSet()
    }

    @Test
    fun `the command needs CommandAPI, the progress of dialogues the Database module, the rest nothing`() {
        assertEquals(setOf("CommandAPI"), conditionsOf("NpcsCommand"))
        for (name in listOf("Progresses", "StoredProgress")) assertEquals(setOf("VersatiaModule-Database"), conditionsOf(name), name)
        for (name in listOf("NpcFile", "NpcPatrols", "NpcListener", "SkinRegistry", "NpcSkinsImpl", "NpcEditor", "EditorTool", "NpcSelection", "DialogueBook", "DialogueRegistry", "DialoguesImpl", "Conversations")) assertEquals(emptySet(), conditionsOf(name), name)
    }
}
