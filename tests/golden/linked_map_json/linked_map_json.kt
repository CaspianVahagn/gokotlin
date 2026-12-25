// P-506: encoding/json keeps the order of a LinkedHashMap; a LinkedHashSet is an array
import gokotlin.GoTags
import gokotlin.json.*

@GoTags("json")
class Conf(var name: String = "n", var limits: LinkedHashMap<String, Int> = linkedMapOf("z" to 1, "a" to 2), var tags: LinkedHashSet<String> = linkedSetOf("y", "b"), var opt: LinkedHashMap<String, Int>? = null)

fun main() {
    val c = Conf()
    println(c.toJson())
    val d = """{"name":"q","limits":{"m":3,"a":5,"b":1},"tags":["x","b","y"],"opt":{"k":1}}""".decodeJson(Conf())
    println("${d.name} ${d.limits} ${d.tags} ${d.opt}")
    println(linkedMapOf(3 to linkedMapOf("x<" to listOf(1.5)), 1 to linkedMapOf()).toJson())
    println(linkedMapOf("b" to null, "a" to 1).toJson())
    println(linkedMapOf<String, Int>().toJson()); println(linkedSetOf<Int>().toJson())
    println("""{"opt":null}""".decodeJson(Conf()).opt)
    try { println(linkedMapOf(1.5 to 1).toJson()) } catch (e: Exception) { println(e.message) }
    try { println("""{"limits":[1]}""".decodeJson(Conf()).limits) } catch (e: Exception) { println(e.message) }
    try { println("""{"limits":{"a":"x"}}""".decodeJson(Conf()).limits) } catch (e: Exception) { println(e.message) }
    println(mapOf(listOf(1) to 2).size)
}
