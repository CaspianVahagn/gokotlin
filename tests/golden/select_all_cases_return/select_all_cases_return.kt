// P-256 (Q605): a `select` whose every case jumps cannot complete; the statement Kotlin asks for after it (`return null`) is not generated (go vet: unreachable code)
data class Job(val name: String)

class QueueClosed(message: String) : Exception(message)

fun closed(queue: String): Nothing = throw QueueClosed("$queue is closed")

// the shape of the finding: every case returns, Kotlin wants the `return null` after the `select`
fun nextJob(urgent: Chan<Job>, normal: Chan<Job>): Job? {
    select {
        onReceive(urgent) { job -> return job }
        onReceive(normal) { job -> return job }
        default { return null }
    }
    return null
}

// a value declared before the `select` and read only after it
fun nextOrIdle(normal: Chan<Job>): Job {
    val idle = Job("idle")
    select {
        onReceive(normal) { job -> return job }
        default { return Job("none") }
    }
    return idle
}

// a case that throws through a `Nothing` function: Go needs to see that the case ends the function
fun take(normal: Chan<Job>): Job {
    select {
        onReceiveOk(normal) { job, ok -> if (ok) return job else closed("normal") }
        default { closed("empty") }
    }
    return Job("never")
}

// in a loop: every case breaks or continues, so the line after the `select` never runs
fun drain(ch: Chan<Int>, limit: Int): Int {
    var total = 0
    while (true) {
        select {
            onReceive(ch) { v ->
                total += v
                if (total >= limit) break else continue
            }
            default { break }
        }
        println("never printed")
    }
    return total
}

// `return@onReceive` ends the case only: the code after the `select` runs and stays
fun firstName(normal: Chan<Job>): String {
    select {
        onReceive(normal) { job ->
            if (job.name.isEmpty()) return@onReceive
            return job.name
        }
        default { return "empty" }
    }
    return "unnamed"
}

// in an inlined lambda: every case returns the lambda's value, the value Kotlin asks for after the `select` is not generated
fun heads(queues: List<Chan<Job>>): List<String> = queues.map { queue ->
    select {
        onReceive(queue) { job -> return@map job.name }
        default { return@map "-" }
    }
    "never"
}

fun main() {
    val urgent = Chan<Job>(1)
    val normal = Chan<Job>(2)
    println(nextJob(urgent, normal))
    normal.send(Job("backup"))
    urgent.send(Job("restart"))
    println(nextJob(urgent, Chan<Job>()))
    println(nextJob(Chan<Job>(), normal))
    println(nextOrIdle(normal))
    normal.send(Job("deploy"))
    println(nextOrIdle(normal))
    normal.send(Job("report"))
    println(take(normal))
    try { take(normal) } catch (e: QueueClosed) { println(e.message) }
    val done = Chan<Job>(1)
    done.close()
    try { take(done) } catch (e: QueueClosed) { println(e.message) }
    val numbers = Chan<Int>(5)
    for (n in listOf(4, 5, 6, 7)) numbers.send(n)
    println(drain(numbers, 9))
    println(drain(numbers, 100))
    normal.send(Job(""))
    println(firstName(normal))
    normal.send(Job("audit"))
    println(firstName(normal))
    println(firstName(normal))
    val busy = Chan<Job>(1)
    busy.send(Job("index"))
    println(heads(listOf(busy, Chan<Job>())))
}
