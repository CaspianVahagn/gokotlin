import gokotlin.GoEmbedded
import gokotlin.GoTags
import go.encoding.json.*

// @GoEmbedded (P-153, ADR-0046): the property is an anonymous Go field, so encoding/json flattens it; Kotlin still reads it as `m.env.v`

@GoTags("json")
data class Envelope(var v: Int = 1, var type: String = "", var ts: Long = 0)

@GoTags("json")
data class Msg(@GoEmbedded var env: Envelope = Envelope(), var payload: String = "")

// nullable: nil is skipped when marshalling, allocated when unmarshalling
@GoTags("json")
class Opt(@GoEmbedded var env: Envelope? = null, var note: String = "")

fun main() {
    val m = Msg(Envelope(2, "greet", 99), "hello")
    println(marshal(m).toByteArray().decodeToString())
    m.env.v = 3
    m.env = Envelope(4, "x", 5)
    println(m.env.type + " " + m.env.v)

    val back = Msg()
    unmarshal("{\"v\":7,\"type\":\"bye\",\"ts\":1,\"payload\":\"p\"}".encodeToByteArray().asList(), back)
    println(back)
    println(back == Msg(Envelope(7, "bye", 1), "p"))
    println(back.hashCode() == Msg(Envelope(7, "bye", 1), "p").hashCode())
    val c = back.copy(payload = "q")
    println(c)
    println(c.env === back.env)

    println(marshal(Opt(null, "n")).toByteArray().decodeToString())
    val o = Opt()
    unmarshal("{\"v\":9,\"note\":\"z\"}".encodeToByteArray().asList(), o)
    println(o.env?.v)
    println(marshal(o).toByteArray().decodeToString())
}
