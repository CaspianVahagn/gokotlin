import go.context.Context
import go.context.background
import go.io.fs.FileMode
import go.net.netip.Addr
import go.net.netip.mustParseAddr
import go.time.Duration
import go.time.Month
import go.time.Second
import go.time.Time
import go.time.unix
import gokotlin.concurrent.seconds

// NG-003 (P-444): data class members of Go types. A defined number is its underlying value, a Go struct is a pointer and compares by identity
data class Timeouts(val read: Duration = 2.seconds, val idle: Duration? = null, val mode: FileMode = FileMode(420), val month: Month = Month(3))

data class Stamped(val at: Time, val addr: Addr, val ctx: Context)


fun main() {
    val a = Timeouts()
    val b = Timeouts()
    println(a == b)
    println(a.hashCode() == b.hashCode())
    println(a)
    println(Timeouts(idle = Second))
    println(a == a.copy(idle = Second))
    println(Timeouts(idle = Second) == Timeouts(idle = Second))
    println(Timeouts(idle = Second).hashCode() == Timeouts(idle = Second).hashCode())
    println(a == a.copy(read = Second))
    println(setOf(a, b, a.copy(month = Month(4))).size)
    println(Second.hashCode())
    println(Second.equals(Second))

    val t = unix(0, 0).utc()
    val s = Stamped(t, mustParseAddr("10.0.0.1"), background())
    println(s == s.copy())
    println(s == s.copy(at = unix(0, 0).utc()))
    println(s)
    println(s.hashCode() == s.copy().hashCode())
}
