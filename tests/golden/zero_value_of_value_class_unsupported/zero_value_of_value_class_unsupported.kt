// P-786 (Q824): the Go zero value of a value class is a value (`UserId("")`), no nil pointer, but one that skipped the constructor and its `init`
import gokotlin.json.decodeJson

@JvmInline
value class UserId(val raw: String) {
    init { require(raw.isNotEmpty()) { "empty id" } }
}

@JvmInline
value class Meters(val v: Double)

value class Segment(val from: Int, val to: Int)

value class Named(val id: UserId, val n: Int)

@JvmInline
value class Token private constructor(val s: String) {
    companion object { fun of(s: String): Token = Token(s.trim()) }
}

fun main() {
    val id = zeroValue<UserId>()
    val none = zeroValue<UserId?>()
    val m = "1.5".decodeJson<Meters>()
    val s = zeroValue<Segment>()
    val sn = zeroValue<Segment?>()
    val n = zeroValue<Named>()
    val t = zeroValue<Token>()
    println("$id $none $m $s $sn $n $t")
}
