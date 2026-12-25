import go.example.com.lib.level.Big
import go.example.com.lib.level.Code
import go.example.com.lib.level.Flag
import go.example.com.lib.level.High
import go.example.com.lib.level.Letter
import go.example.com.lib.level.Level
import go.example.com.lib.level.Low
import go.example.com.lib.level.Name
import go.example.com.lib.level.On
import go.example.com.lib.level.Own
import go.example.com.lib.level.Rate
import go.example.com.lib.level.Slow
import go.example.com.lib.level.Small
import go.example.com.lib.level.Tag
import go.example.com.lib.level.Three
import go.example.com.lib.level.Yes
import go.example.com.lib.level.find
import go.example.com.lib.level.join

const val LOW = "low"

data class Row(val name: Name, val on: On, val level: Level)
@JvmInline value class Wrapped(val name: Name)

fun named(s: String): Name = Name(s)
fun <T> show(x: T): String = "<$x>"

fun main() {
    // made from Kotlin values, and back
    val a = Name("a")
    println(a.toPlainString().length); println(a.len()); println(On(true).toBoolean()); println(named("b").toPlainString() + "!")
    println(Name("a") == a); println(Name(LOW) == Low); println(On(1 > 2) == Yes); println(if (On(true).toBoolean()) "on" else "off")
    println(find(Name("low")).on.toBoolean()); println(join(Low, Name("-"), named("x")).toPlainString())
    val item = find(Name("q"))
    item.name = Name("r"); item.on = On(true); item.rate = Rate(2.5)
    println("${item.name} ${item.on} ${item.rate}")

    // a template prints the value, as println does
    println(Low); println("name $Low"); println("n: " + High); println("on $Yes ${On(false)}"); println("level $Three ${Level(4)}"); println("big ${Big(5_000_000_000)}")
    println("small ${Small(200)} letter ${Letter(65)}"); println("rate ${Rate(2.0)} ${Slow(0.5)} ${Rate(1e10)}"); println(Rate(2.0)); println(Letter(65)); println(Rate(2.0).toDouble() + 1)
    println("error ${Code(7)}"); println(Code(7).toString()); println(a.toString()); println(Three.toString() + Yes.toString())
    println(listOf(Low, Name("z")).joinToString()); println(listOf(Name("m"), Name("k")).joinToString("+") { "$it" }); println(show(Low) + show(Three))
    println("$LOW${Name(LOW)}".length)

    // a type with a String method prints that; toPlainString() is the text itself
    println("${Tag("t")} ${Tag("t").toString()} ${Tag("t").toPlainString()} ${Tag("t").string()}"); println("${Flag(true)} ${Flag(true).toBoolean()}"); println(Own("o").toPlainString())

    // map keys: one constant is one key
    println(mapOf(Name("a") to 1, Name("a") to 2)); println(mapOf(Low to 1, Name("low") to 2).size); println(mapOf(Name(LOW + "er") to 1, Name("lower") to 2).size)
    println(mapOf(a to 1, Name("a") to 2)[Name("a")]); println(mapOf(On(true) to 1, Yes to 2)); println(setOf(Name("a"), Name("b"), named("a")).size)
    val counts = mutableMapOf<Name, Int>()
    for (w in "x y x".split(" ")) counts[Name(w)] = (counts[Name(w)] ?: 0) + 1
    println(counts[Name("x")]); println(Name("y") in counts)

    val row = Row(Name("n"), On(true), Level(2))
    println(row); println(row == Row(named("n"), Yes, Level(2))); println(Wrapped(Low))
    val none: Name? = null
    val some: Name? = Low
    println("$none $some ${none?.toPlainString()} ${some?.toPlainString()}")
    val rate: Rate? = Rate(3.0)
    val noRate: Rate? = null
    println(rate); println("$rate $noRate"); println(noRate); println(some)
    val any: Any = Rate(4.0)
    println(any); println("$any"); println(StringBuilder().append(Low).append(Rate(5.0)).append(On(false)).toString())
    println("in a string " + Low + '/' + Three); println(listOf(Rate(1.0), Rate(2.5)))
    println(when (named("low")) { Low -> "low"; High -> "high"; else -> "?" })
    println(when (named("b")) { Name("a") -> 1; Name("b") -> 2; else -> 3 })
}
