enum class Color(val rgb: Int) {
    RED(1), GREEN(2), DARK_BLUE(3);

    fun double() = rgb * 2
    fun isWarm(): Boolean = this == RED
}

enum class Level(val label: String, var hits: Int = 0) {
    LOW("low"), HIGH("high", 5);

    val shout = label + "!"
}

enum class Plain { A, B }

enum class Tag(val code: Int) {
    ALPHA(1), BETA(2);

    override fun toString() = "tag#" + code
}

interface Describe {
    fun describe(): String
    fun twice() = describe() + describe()
}

enum class Dir : Describe {
    NORTH, SOUTH;

    override fun describe() = name.lowercase()
}

fun word(c: Color): String = when (c) {
    Color.RED -> "red"
    Color.GREEN -> "green"
    Color.DARK_BLUE -> "blue"
}

fun warm(c: Color): Int {
    when (c) {
        Color.RED -> return 1
        Color.GREEN -> return 2
        else -> return 0
    }
}

fun main() {
    val c = Color.GREEN
    println(c.name)
    println(c.ordinal)
    println(c.rgb)
    println(c)
    println("color: " + c + " / $c")
    for (x in Color.entries) println(x.double())
    println(Color.entries.size)
    println(Color.values().size)
    println(Color.valueOf("DARK_BLUE").rgb)
    println(word(c))
    println(word(Color.DARK_BLUE))
    println(warm(Color.RED) + warm(Color.DARK_BLUE))
    println(c.compareTo(Color.DARK_BLUE))
    println(c == Color.GREEN)
    println(c != Color.GREEN)
    println(Color.RED.isWarm())

    val lv = Level.HIGH
    println(lv.label + " " + lv.hits + " " + lv.shout)
    lv.hits = 9
    lv.hits++
    println(Level.HIGH.hits)
    println(Level.LOW.hits)
    println(Level.LOW.shout)

    println(Plain.A)
    println(Plain.entries.map { it.name }.joinToString(","))

    val d: Describe = Dir.SOUTH
    println(d.describe())
    println(Dir.NORTH.twice())

    println(Tag.ALPHA)
    println("${Tag.BETA} ${Tag.BETA.name} ${Tag.BETA.ordinal}")
    println(Tag.BETA.toString())

    val counts = mutableMapOf<Color, Int>()
    counts[Color.RED] = 2
    println(counts.getValue(Color.RED))
    println(Color.valueOf("PURPLE"))
}
