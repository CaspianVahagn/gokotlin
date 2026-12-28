// P-786 (Q824): what the message of `zeroValue<UserId>()` names: the constructor of the value class, which runs `init`
import gokotlin.json.decodeJson

@JvmInline
value class UserId(val raw: String) {
    init { require(raw != "root") { "no root" } }
}

value class Segment(val from: Int, val to: Int)

class SegmentData(var from: Int = 0, var to: Int = 0)

fun main() {
    val id = UserId("")
    val none: UserId? = null
    val read = UserId("\"ada\"".decodeJson<String>())
    println("'${id.raw}' $none ${read.raw}")
    val refused = try { UserId("\"root\"".decodeJson<String>()).raw } catch (e: IllegalArgumentException) { e.message }
    println(refused)
    for (text in listOf("null", "\"bob\"")) println(text.decodeJson<String?>()?.let { UserId(it) }?.raw)

    val zero = Segment(0, 0)
    val data = """{"from":2,"to":5}""".decodeJson(SegmentData())
    val s = Segment(data.from, data.to)
    println("${zero.to} ${s.to - s.from}")
}
