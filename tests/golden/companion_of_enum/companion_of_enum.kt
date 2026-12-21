enum class Preset(val id: String, val level: Int) {
    LOW("low", 1),
    HIGH("high", 3);

    companion object {
        const val DEFAULT_ID = "low"
        val fallback = LOW
        private var lookups = 0

        fun byId(id: String): Preset? {
            lookups++
            for (p in entries) if (p.id == id) return p
            return null
        }

        @JvmStatic
        fun parse(id: String): Preset = byId(id) ?: fallback

        fun lookupCount(): Int = lookups

        fun maxLevel(): Int {
            var best = 0
            for (p in values()) if (p.level > best) best = p.level
            return best
        }
    }
}

interface Named {
    fun label(): String
}

enum class Kind : Named {
    A, B;

    override fun label() = name.lowercase()

    companion object : Named {
        override fun label() = "kinds"
        fun first(): Kind = entries.first()
    }
}

fun main() {
    println(Preset.byId("high"))
    println(Preset.byId("nope"))
    println(Preset.parse("zzz"))
    println(Preset.parse("high").level)
    println(Preset.DEFAULT_ID)
    println(Preset.fallback)
    println(Preset.lookupCount())
    println(Preset.maxLevel())
    println(Preset.Companion.byId("low"))
    val n: Named = Kind
    println(n.label())
    println(Kind.first().label())
}
