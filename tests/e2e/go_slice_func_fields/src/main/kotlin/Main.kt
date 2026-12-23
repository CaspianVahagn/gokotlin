import go.example.com.hooks.Config
import go.example.com.hooks.Option
import go.example.com.hooks.Received
import go.example.com.hooks.default
import go.example.com.hooks.failures
import go.example.com.hooks.join
import go.example.com.hooks.run
import go.io.eof

// P-443 (MQ-016, MQ-017): callbacks, errors and structs by value in a Go slice field

fun option(topic: String, qos: UByte = 0u): Option {
    val o = Option()
    o.topic = topic
    o.qoS = qos
    return o
}

fun callbacks() {
    val cfg = Config()
    var closed = 0
    cfg.onReceived.add { _ -> Pair(true, null) }
    val log: (Received) -> Pair<Boolean, GoError?> = { r ->
        println("got ${r.topic} ${r.handled}")
        Pair(false, if (r.topic == "bad") eof else null)
    }
    cfg.onReceived.add(log)
    cfg.onReceived.add(0) { r -> Pair(r.topic == "first", null) }
    cfg.onText.add { topic, body -> if (body.decodeToString() == "body" && topic == "bad") eof else null }
    cfg.onClose.add { closed++ }
    cfg.rename.add { it.uppercase() }
    cfg.rename += { t: String -> t + "!" }
    println(cfg.fire("ok"))
    println(cfg.fire("bad"))
    println(closed)

    cfg.onReceived[0] = { _ -> Pair(false, eof) }
    cfg.onReceived.addAll(listOf(log, log))
    println("${cfg.onReceived.size} ${cfg.fire("x")}")

    // the read side: a callback of Go is a Kotlin function
    cfg.onReceived.clear()
    cfg.addGo()
    val (handled, failure) = cfg.onReceived[0](Received())
    println("$handled ${failure?.message}")
    for (f in cfg.onReceived) println(f(Received()).second != null)
    println(cfg.rename.map { it("a") })

    // a finished list is assigned as before
    cfg.onReceived = mutableListOf(log)
    println(cfg.fire("list"))
}

fun values() {
    val cfg = Config()
    val o = option("a/#", 2u)
    cfg.options.add(o)
    o.topic = "not seen"
    cfg.options.addAll(listOf(option("b"), option("c")))
    cfg.options.add(1, option("d"))
    cfg.options[2] = option("e", 1u)
    cfg.options[0].topic += "!"
    cfg.errors.add(eof)
    cfg.errors.add(null)
    println(cfg.text())
    println(cfg.errors.map { it?.message })
    println(cfg.errors[0] == eof)
    println(cfg.options.filter { it.qoS > 0u }.map { it.topic })
    default.add(option("default"))
    default[0].qoS = 1u
    println(cfg.text())
}

/** The same slices as parameters and results of Go functions. */
fun calls() {
    val cfg = Config()
    val yes: (Received) -> Pair<Boolean, GoError?> = { r -> Pair(r.topic == "run", null) }
    cfg.use(yes, { _ -> Pair(false, eof) })
    println(cfg.fire("calls"))
    println(run(listOf(yes), listOf(eof, null)))
    println(cfg.callbacks().map { it(Received()).first })
    println(failures(2).map { it?.message })
    println("${failures(0).size} ${failures(0)}")
    println(join(eof, null))
}

fun main() {
    callbacks()
    values()
    calls()
}
