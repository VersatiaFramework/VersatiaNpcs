package dev.versatia.npcs.skin

import kotlin.test.Test
import kotlin.test.assertEquals

/** The words after `/npcs skin set`: a source, then the words of one of its paths. */
class SkinCheckTest {
    private val paths = mapOf("characters" to listOf("warrior/default", "warrior/noble", "mage/default"), "village" to listOf("guards/captain"))

    @Test
    fun `a source and a whole path name a skin`() =
        assertEquals(SkinCheck.Valid(ChosenSkin("characters", "warrior/noble")), SkinCheck.of(paths, listOf("characters", "warrior", "noble")))

    @Test
    fun `part of a path offers what goes on`() =
        assertEquals(SkinCheck.Incomplete("characters warrior", listOf("default", "noble")), SkinCheck.of(paths, listOf("characters", "warrior")))

    @Test
    fun `a wrong word offers what fits there`() =
        assertEquals(SkinCheck.Unknown("characters rogue", listOf("mage", "warrior")), SkinCheck.of(paths, listOf("characters", "rogue")))

    @Test
    fun `an unknown source offers the sources`() =
        assertEquals(SkinCheck.Unknown("town", listOf("characters", "village")), SkinCheck.of(paths, listOf("town")))

    @Test
    fun `completions replace the last word only`() {
        assertEquals(listOf("characters"), skinCompletions("ch", paths))
        assertEquals(listOf("noble"), skinCompletions("characters warrior n", paths))
        assertEquals(listOf("captain"), skinCompletions("village guards ", paths))
    }

    @Test
    fun `a skin reads as the command takes it`() = assertEquals("characters warrior noble", ChosenSkin("characters", "warrior/noble").toString())

    @Test
    fun `a trait holding the texture under the name in other case holds the skin`() {
        val texture = SkinTexture("value", "signature")
        assertEquals(true, SkinRegistry.holds("characters/warrior/noble", "value", "signature", "Characters/Warrior/Noble", texture))
        assertEquals(false, SkinRegistry.holds("characters/warrior/noble", "other", "signature", "characters/warrior/noble", texture))
    }
}
