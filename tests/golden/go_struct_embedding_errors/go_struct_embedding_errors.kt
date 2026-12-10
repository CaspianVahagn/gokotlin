import gokotlin.GoEmbedded
import gokotlin.GoTag

// the error cases of @GoEmbedded (P-153, ADR-0046)

data class Envelope(var v: Int = 1, var type: String = "")
data class Other(var v: Int = 0)
open class Base(var id: Int = 0)
interface Marker

class NotAClass(@GoEmbedded var n: Int = 0)
class OnInterface(@GoEmbedded var m: Marker? = null)
class OnOpen(@GoEmbedded var b: Base = Base())
class OnList(@GoEmbedded var l: List<Int> = emptyList())
class Private(@GoEmbedded private var e: Envelope = Envelope())
class Tagged(@GoEmbedded @GoTag.Json("env") var e: Envelope = Envelope())
class Twice(@GoEmbedded var a: Envelope = Envelope(), @GoEmbedded var b: Envelope = Envelope())
class Hides(@GoEmbedded var e: Envelope = Envelope(), var v: Int = 0)
class Both(@GoEmbedded var e: Envelope = Envelope(), @GoEmbedded var o: Other = Other())
class NameClash(@GoEmbedded var e: Envelope = Envelope(), var envelope: String = "")
class Custom(@GoEmbedded val e: Envelope = Envelope()) {
    fun type() = 1
}

fun main() {}
