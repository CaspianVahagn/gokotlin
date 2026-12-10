import go.example.com.cb.*
import go.time.*
import gokotlin.concurrent.*

fun main() {
    // tea.Tick: the lambda takes the time that Go passes by value; a function of the package that makes its func type is non-null (P-160)
    val cmd = tick(5.minutes, { t: Time -> "tick at " + t.format("15:04") })
    println(cmd())
    val p = Point()
    p.x = 3
    p.y = 4
    println(visit(p) { q: Point -> "visit " + q.x + "," + q.y })
    // the result is a struct by value as well
    val moved = shift(p) { q: Point ->
        val r = Point()
        r.x = q.x + 10
        r.y = q.y + 20
        r
    }
    println("moved " + moved.x + "," + moved.y)
    println(both(p, stamp) { q: Point, t: Time -> "both " + q.x + " " + t.year() })
    // a Go function value that is read: Kotlin calls it with a pointer, Go gets the value
    val h = newHandler()
    val doubled = h.onPoint!!(p)
    println("doubled " + doubled.x + "," + doubled.y)
}
