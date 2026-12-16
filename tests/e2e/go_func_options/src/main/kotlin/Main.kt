import go.example.com.opts.*

// P-304 (GK-112): Go's func values go back to Go as they are; Kotlin's lambdas get the conversion of P-65 / P-287
fun twiceOf(h: Hook): Int = twice(h)

fun main() {
    // an option whose signature names an unexported type is a class: Go's values pass through, directly, through a val and as a spread
    println(sum(add(1), add(2)))
    val three = add(3)
    println(twice(three))
    // P-322 review: a defined func type is passed by value (its `Hook?` is the Go `Hook`, no box): a `val` and a parameter go to `Twice(h Hook)` as they are
    println(twiceOf(three) + twice(add(1)))
    val hooks = listOf(add(4), add(5))
    println(sum(*hooks.toTypedArray()))

    // an option with an exported signature is the alias of its function type: Go's values pass through
    val c = connect(withHost("h1"), withPort(80))
    println(c.host + ":" + c.port)
    val host = withHost("h2")
    println(connect(host).host)
    val port = withPort(8080)
    apply(c, port)
    println(c.port)

    // a Kotlin lambda next to Go's values, and a function value of the alias
    println(connect(withHost("h3"), { cfg -> cfg.port = 3; null }).port)
    val kotlinOption: Option = { cfg -> cfg.host = "h4"; null }
    println(connect(withPort(4), kotlinOption).host)

    // the error of Go's option is thrown as it is
    try {
        connect(withHost("h5"), fail("boom"))
    } catch (e: GoError) {
        println(e.message)
    }

    // a Go field of the alias: Go set it, Kotlin reads it and writes Go's value into another field
    val client = newClient()
    val other = newClient()
    other.onConnect = withHost("h6")
    client.onConnect = other.onConnect
    client.run(c)
    println(c.host)

    // a local that Kotlin also calls stays Kotlin's function value
    val local = withPort(9)
    local(c)
    println(connect(local).port)
}
