// P-270: a Go struct whose methods take the value (slog.Attr) is the struct value wherever it becomes a Go `any`, as Go code writes it
import go.bytes.Buffer
import go.fmt.println as goPrintln
import go.fmt.sprint
import go.log.slog.Attr
import go.log.slog.HandlerOptions
import go.log.slog.Logger
import go.log.slog.new as newLogger
import go.log.slog.newTextHandler
import go.log.slog.setDefault
import go.log.slog.info
import go.log.slog.string
import go.os.stdout
import go.time.unix

fun show(x: Any) = goPrintln("show", x)

fun maybe(on: Boolean): Attr? = if (on) string("n", "1") else null

fun main() {
    // a handler without the time, so the output is the same on every run
    val opts = HandlerOptions()
    opts.replaceAttr = { _, a -> if (a.key == "time") Attr() else a }
    setDefault(newLogger(newTextHandler(stdout, opts)))

    // the repro: a call result and a `val` given to slog's `...any`
    info("hello", string("k", "v"))
    val a = string("k2", "v2")
    info("again", a)
    // the Kotlin variable is still the pointer: changing it is seen by the next use
    a.key = "k3"
    info("changed", a)

    // fmt prints the value as Go does (`k=v`, not `&{...}` or an address)
    goPrintln(a, string("x", "y"))
    println(sprint(a))

    // a nullable struct: the value, or the nil interface for null
    goPrintln(maybe(true), maybe(false))

    // stored as `Any` first: an explicit cast, a `val`, a Kotlin `Any` parameter
    val held: Any = a
    info("as any", a as Any, held)
    show(a)

    // a `List<Any>` of structs, passed on as one value and spread into `...any`
    val attrs: List<Any> = listOf(string("a", "1"), string("b", "2"))
    goPrintln(attrs)
    info("listed", *attrs.toTypedArray())
    val more = mutableListOf<Any>()
    more.add(string("c", "3"))
    more.add("d")
    more.add(4)
    info("mutable", *more.toTypedArray())
    // a `List<Attr>` as a `List<Any>`, and a spread array of structs
    val typed: List<Attr> = listOf(string("e", "5"))
    val widened: List<Any> = typed
    goPrintln(widened)
    info("spread", *arrayOf(string("f", "6"), string("g", "7")))

    // a map of `Any` values, and a `() -> Attr` used as a `() -> Any`
    val byName = mutableMapOf<String, Any>()
    byName["h"] = string("h", "8")
    goPrintln(byName)
    val make: () -> Attr = { string("i", "9") }
    val anyMaker: () -> Any = make
    goPrintln(anyMaker())

    // Kotlin reads the values back as structs
    val back = attrs[0] as Attr
    println(back.key + "=" + back.value.string())
    // and compares them by their contents: the list holds a copy of the struct (slog.Attr cannot be compared with Go's ==)
    println(attrs.contains(back))
    for (x in more) if (x is Attr) println("attr " + x.key)

    // time.Time prints as Go prints it
    goPrintln(unix(0L, 0L).utc())

    // a struct with pointer-receiver methods stays the pointer: `*bytes.Buffer` is the Stringer
    val b = Buffer()
    b.writeString("buf")
    goPrintln(b)
}
