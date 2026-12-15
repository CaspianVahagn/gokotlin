import go.encoding.json.unmarshal
import gokotlin.GoTags

// P-319 (RW-09): a non-null property of a class of the program in a class tagged for json is a Go pointer: a JSON null makes it nil. Warned; `Inner?`, a primitive or a String is not.
@GoTags("json")
class Inner(var x: Long = 0)

@GoTags("json")
class Outer(var inner: Inner = Inner(), var maybe: Inner? = null, var name: String = "", var n: Long = 0)

// encode-only: a val never warns
@GoTags("json")
class Response(val inner: Inner)

fun main() {
    val o = Outer()
    unmarshal("""{"maybe":null,"name":"a"}""".toByteArray(), o)
    println("${o.inner.x} ${o.maybe == null} ${o.name}")
}
