package dev.versatia.npcs.skin

/**
 * The skins builders give NPCs with `/npcs skin`, from the sources plugins register, such as the looks of a plugin of
 * characters. Inject it: every plugin gets its own, and the sources it registered go when it stops (the NPCs keep the
 * skins they wear). Call it on the server thread.
 */
interface NpcSkins {
    /**
     * Offers the skins of [source] under [name], a word of lower-case letters, digits, `_` and `-`. Registering a name
     * again replaces its source and dresses every NPC wearing one of its skins again, so register at every start and
     * reload of what the skins are read from. A name another plugin registered fails, naming that plugin.
     */
    fun register(name: String, source: NpcSkinSource)
}

/** Where the skins of one [NpcSkins.register]ed name come from. Called on the server thread. */
interface NpcSkinSource {
    /** The path of every skin it gives, its words separated by `/`, such as `warrior/noble`. */
    fun paths(): Collection<String>

    /** The texture of the skin at [path], null when it gives none there. */
    fun texture(path: String): SkinTexture?
}

/** A skin as mineskin.org gives it: the texture [value] and Mojang's [signature] of it, both Base64. */
data class SkinTexture(val value: String, val signature: String)
