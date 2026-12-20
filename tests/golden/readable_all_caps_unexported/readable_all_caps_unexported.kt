// P-410 (Q867): an unexported all-caps word of two or more letters is lower case in Go (`URL` -> `url`, `HTTP2` -> `http2`), not `uRL`;
// where the lower case name meets another name of its scope it keeps the first letter lowered (`iD`, `iNT`, `jSON`). Exported names keep their spelling.
import go.encoding.json.valid

private const val URL = "https://example.com"
private val HTTP2 = 2
private fun ABC(): String = "abc"

// exported: the Kotlin name is the Go API
val API = "v1"

// `id` is a function of the package too: the property keeps `iD`
private val ID = 7
private fun id(): Int = 8

// `int` is a Go type, `max` a Go builtin (`maxOf` is `max(a, b)`) and `json` an imported package: lowering would hide them
private val INT = 64
private val MAX = 5
private val JSON = "{}"

private class HTTP(val code: Int) {
    // members: a private all-caps property and method
    private val MAX = 3
    private fun OK(): Boolean = code < 400
    fun describe(): String = "$code ok=${OK()} max=$MAX"
}

// a member that a function of the class shares the lower case name with
class Limits {
    private val CAP = 10
    private fun cap(): Int = 20
    fun total(): Int = CAP + cap()
}

// SCREAMING_CASE (P-367) is unchanged
private const val MAX_RETRIES = 3

fun main() {
    println("$URL $HTTP2 ${ABC()} $API $ID ${id()} $INT ${maxOf(MAX, HTTP2)} ${valid(JSON.encodeToByteArray())} $MAX_RETRIES")
    println(HTTP(200).describe())
    println(Limits().total())
}
