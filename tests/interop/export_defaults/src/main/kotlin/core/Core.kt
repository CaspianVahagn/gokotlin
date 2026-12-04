package core

import gokotlin.GoName
import gokotlin.GoOverloads

// P-38: a Go consumer has no default arguments; @GoOverloads adds the variants ParseUser1 / Configure1 / Configure2 ...

var log = ""

fun note(label: String, v: Int): Int {
    log += "$label;"
    return v
}

fun flag(label: String, v: Boolean): Boolean {
    log += "$label;"
    return v
}

@GoOverloads
fun parseUser(s: String, strict: Boolean = false): Int = if (strict) s.length * 2 else s.length

// the defaults have effects: a variant evaluates the omitted ones once per call, in declaration order
@GoOverloads
fun configure(name: String, port: Int = note("port", 8080), tls: Boolean = flag("tls", false), retries: Int = note("retries", port / 1000)): String =
    "$name:$port:$tls:$retries"

fun scale(a: Int, factor: Int = 3): Int = a * factor

@GoOverloads
fun String.shout(times: Int = 2, mark: String = "!"): String = uppercase().repeat(times) + mark

class Counter(var n: Int) {
    @GoOverloads
    fun add(by: Int = note("by", 1), times: Int = 1): Int {
        n += by * times
        return n
    }
}

@GoOverloads
@Throws(IllegalArgumentException::class)
fun divide(a: Int, b: Int = 1): Int {
    require(b != 0) { "division by zero" }
    return a / b
}

// Kotlin calls fill the defaults in the same way
fun viaKotlin(): String = configure("k") + "|" + configure("k", 1)

// P-81: @GoOverloads on a constructor: NewConfig(name, port, tls), NewConfig2(name, port), NewConfig1(name)
class Config @GoOverloads constructor(val name: String, val port: Int = note("cport", 80), val tls: Boolean = flag("ctls", false)) {
    fun describe(): String = "$name:$port:$tls"
}

// @GoName names the full constructor, the variants derive from it: NewSrv, NewSrv1
class Server @GoName("NewSrv") @GoOverloads constructor(val host: String, val workers: Int = note("workers", 4)) {
    fun describe(): String = "$host:$workers"
}

fun configViaKotlin(): String = Config("k").describe() + "|" + Config("k", 1).describe()
