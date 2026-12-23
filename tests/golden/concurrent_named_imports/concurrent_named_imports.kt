import go.context.background
import go.sync.Mutex
import go.sync.Once
import go.sync.RWMutex
import go.time.now
import gokotlin.concurrent.AtomicBoolean
import gokotlin.concurrent.AtomicLong
import gokotlin.concurrent.AtomicRef
import gokotlin.concurrent.Group
import gokotlin.concurrent.contextWithCancel
import gokotlin.concurrent.contextWithDeadline
import gokotlin.concurrent.contextWithTimeout
import gokotlin.concurrent.contextWithValue
import gokotlin.concurrent.days
import gokotlin.concurrent.doOnce
import gokotlin.concurrent.group
import gokotlin.concurrent.hours
import gokotlin.concurrent.microseconds
import gokotlin.concurrent.milliseconds
import gokotlin.concurrent.minutes
import gokotlin.concurrent.nanoseconds
import gokotlin.concurrent.newGroup
import gokotlin.concurrent.onAfter
import gokotlin.concurrent.onDone
import gokotlin.concurrent.onTick
import gokotlin.concurrent.runSuspending
import gokotlin.concurrent.seconds
import gokotlin.concurrent.ticker
import gokotlin.concurrent.withCancel
import gokotlin.concurrent.withDeadline
import gokotlin.concurrent.withLock
import gokotlin.concurrent.withRLock
import gokotlin.concurrent.withTimeout
import gokotlin.concurrent.withValue

// P-180 (GK-044): every public declaration of gokotlin.concurrent is imported by name (no `.*`); `Chan`, `go`, `defer` and `select` are package
// `kotlin`'s and need no import. The list is checked against the library source by UnresolvedLibraryNameTest.
suspend fun twice(n: Int): Int = n * 2

fun main() {
    println(1.nanoseconds + 2.microseconds + 3.milliseconds)
    println(1.seconds + 2.minutes + 1L.hours)
    println(2.days)
    val root = background()
    val (c1, stop1) = root.withCancel()
    val (c2, stop2) = root.withTimeout(1.hours)
    val (c3, stop3) = root.withDeadline(now().add(1.hours))
    val c4 = root.withValue("k", "v")
    val (c5, stop5) = contextWithCancel(root)
    val (c6, stop6) = contextWithTimeout(root, 1.hours)
    val (c7, stop7) = contextWithDeadline(root, now().add(1.hours))
    val c8 = contextWithValue(root, "k", "w")
    println(c4.value("k"))
    println(c8.value("k"))
    println("${c1.err() == null} ${c2.err() == null} ${c3.err() == null}")
    stop1(); stop2(); stop3(); stop5(); stop6(); stop7()
    println("${c1.err() != null} ${c5.err() != null} ${c6.err() != null} ${c7.err() != null}")

    val mu = Mutex()
    val rw = RWMutex()
    val once = Once()
    var n = 0
    mu.withLock { n++ }
    rw.withLock { n++ }
    rw.withRLock { n++ }
    once.doOnce { n++ }
    once.doOnce { n++ }
    println(n)

    val hits = AtomicLong()
    val flag = AtomicBoolean()
    val ref = AtomicRef<String>()
    hits.add(2L)
    flag.store(true)
    ref.store("r")
    println("${hits.load()} ${flag.load()} ${ref.load()}")

    val total = AtomicLong()
    group(root) { gctx ->
        go { total.add(1L) }
        go { total.add(2L) }
    }
    group {
        go { total.add(4L) }
    }
    val g: Group = newGroup(root)
    g.go { total.add(8L) }
    g.wait()
    println(total.load())

    val t = ticker(1.milliseconds)
    var ticks = 0
    while (ticks < 2) {
        select {
            onTick(t) { ticks++ }
            onAfter(5.seconds) { ticks = 99 }
        }
    }
    t.stop()
    val (done, cancel) = root.withCancel()
    cancel()
    var answer = ""
    select {
        onDone(done) { answer = "done" }
        onAfter(5.seconds) { answer = "timeout" }
    }
    println("$ticks $answer")
    println(runSuspending(root) { twice(21) })
}
