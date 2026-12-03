package dev.versatia.npcs.editor

import dev.versatia.config.Value
import dev.versatia.di.LocalBean
import org.bukkit.Material

/** The `editor` keys of config.yml, read at start and at every reload. */
@LocalBean
internal class EditorSettings {
    /** The item builders edit NPCs with. */
    @Value("editor.tool")
    var tool = Material.BLAZE_ROD

    /** How far a click into the air reaches, in blocks. */
    @Value("editor.reach")
    var reach = 200

    /** The block outlining the block each point of a route stands on. */
    @Value("editor.point-block")
    var pointBlock = Material.ORANGE_STAINED_GLASS

    /** The same for a point a leg too long for the pathfinder goes through. */
    @Value("editor.too-far-block")
    var tooFarBlock = Material.RED_STAINED_GLASS

    /** Whether the outlines glow, seen through the terrain, in the colour of the dye their block is made with. */
    @Value("editor.mark-glow")
    var markGlow = true
}
