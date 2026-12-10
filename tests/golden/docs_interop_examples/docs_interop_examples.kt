// P-152: the examples of the agents reference and the interop pages: a Go out-parameter takes ptr(x) on a var, unmarshal fills var properties,
// GoError.message is the Go error text and err the Go error value, and go { } / Chan need no import
import go.encoding.json.*
import go.strconv.*
import gokotlin.GoTags

@GoTags("json")
data class Task(var id: Int = 0, var title: String = "", var done: Boolean = false)

fun main() {
    var id = 0L
    unmarshal("42".encodeToByteArray().asList(), ptr(id))
    println(id)

    val task = Task()
    unmarshal("""{"id": 7, "title": "read", "done": true}""".encodeToByteArray().asList(), task)
    println("${task.id} ${task.title} ${task.done}")

    try {
        atoi("x")
    } catch (e: GoError) {
        println(e.message)
        println(e.err != null)
    }

    val done = Chan<Int>(1)
    go {
        done.send(5)
    }
    println(done.receive())
}
