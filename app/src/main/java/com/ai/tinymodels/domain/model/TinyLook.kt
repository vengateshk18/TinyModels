package com.ai.tinymodels.domain.model

/** Colour of Tiny's body. THEME follows the app's own colours. [key] is stored and must never change. */
enum class TinyShell(val key: String, val top: Long, val bottom: Long, val accent: Long) {
    THEME("theme", 0, 0, 0),
    MINT("mint", 0xFFA8F0D2, 0xFF3DB88B, 0xFFFFC857),
    CORAL("coral", 0xFFFFB8A3, 0xFFEE6C4D, 0xFF57C4E5),
    SKY("sky", 0xFFA9D8FF, 0xFF3F8EF0, 0xFFFFD166),
    SUN("sun", 0xFFFFE7A0, 0xFFF2A92B, 0xFF7B61FF),
    BLOSSOM("blossom", 0xFFFFC9E1, 0xFFE5609C, 0xFF7BE0AD),
    CLOUD("cloud", 0xFFFFFFFF, 0xFFC3CCDD, 0xFF6C8CFF),
    NIGHT("night", 0xFF6A7191, 0xFF2B3050, 0xFF8BE9FD)
}

/** Something to wear. [key] is stored and must never change. */
enum class TinyOutfit(val key: String) {
    NONE("none"), SPROUT("sprout"), SCARF("scarf"), GLASSES("glasses"), HEADPHONES("headphones"), BOW("bow"), BEANIE("beanie"),
    PARTY("party"), ARTIST("artist"), CROWN("crown"), SANTA("santa")
}

/** How much Tiny moves. The phone's own setting for less movement always wins. */
enum class TinyMotion(val key: String) { FULL("full"), CALM("calm"), OFF("off") }

/** How Tiny looks, how lively it is, and whether it shows up on Home. */
data class TinyLook(
    val shell: TinyShell = TinyShell.THEME,
    val outfit: TinyOutfit = TinyOutfit.NONE,
    val onHome: Boolean = true,
    val motion: TinyMotion = TinyMotion.FULL
) {
    /**
     * One ad opens the colours and the movements for a day. What was chosen stays after that; only the next change
     * costs an ad again. The theme's colour and the one Tiny has are always free. [until] is 0 while no ad was watched.
     */
    fun locked(other: TinyShell, until: Long): Boolean = until == 0L && other != TinyShell.THEME && other != shell

    fun locked(other: TinyMotion, until: Long): Boolean = until == 0L && other != TinyMotion.FULL && other != motion

    fun encode(): String = "${shell.key},${outfit.key},${if (onHome) 1 else 0},${motion.key}"

    companion object {
        fun decode(text: String?): TinyLook {
            val parts = text?.split(',') ?: return TinyLook()
            return TinyLook(
                TinyShell.entries.firstOrNull { it.key == parts.getOrNull(0) } ?: TinyShell.THEME,
                TinyOutfit.entries.firstOrNull { it.key == parts.getOrNull(1) } ?: TinyOutfit.NONE,
                parts.getOrNull(2) != "0",
                TinyMotion.entries.firstOrNull { it.key == parts.getOrNull(3) } ?: TinyMotion.FULL
            )
        }
    }
}
