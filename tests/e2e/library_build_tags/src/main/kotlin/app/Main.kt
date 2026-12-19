package app

import platform.Endpoint
import platform.banner
import platform.describe
import platform.driver

// P-198f: one Kotlin source, the Go build selects the library's implementation (go build with CGO_ENABLED=0/1, GOOS=windows)
fun main() {
    println(describe())
    println(banner())
    val seen = mutableMapOf<Endpoint, Int>()
    for (i in 1..2) seen[Endpoint("db", 5432)] = (seen[Endpoint("db", 5432)] ?: 0) + 1
    println("endpoints=" + seen.size + " hits=" + seen[Endpoint("db", 5432)] + " driver=" + driver())
}
