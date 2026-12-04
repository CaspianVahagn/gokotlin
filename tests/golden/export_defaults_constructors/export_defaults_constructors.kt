// export mode (the .export marker), P-81: @GoOverloads on a constructor adds a secondary constructor per trailing-default prefix (`NewConfig2`, `NewConfig1`)

import gokotlin.GoName
import gokotlin.GoOverloads

fun trace(label: String, v: Int): Int {
    println("default $label")
    return v
}

class Config @GoOverloads constructor(val name: String, val port: Int = trace("port", 80), val retries: Int = trace("retries", port / 10)) {
    override fun toString(): String = "$name:$port:$retries"
}

// @GoName names the full constructor, the variants derive from it
class Server @GoName("NewSrv") @GoOverloads constructor(val host: String, val workers: Int = 4)

// a secondary constructor with the annotation; the class has no variant without it
class Point(val x: Int, val y: Int) {
    @GoName("NewPointScaled")
    @GoOverloads
    constructor(x: Int, scale: Int = 2, flag: Boolean = false) : this(x * scale, 0)
}

// no @GoOverloads: only the full constructor
class Plain(val a: Int, val b: Int = 3)

fun main() {
    println(Config("a"))
    println(Config("a", 5))
    println(Server("h").workers)
    println(Point(1, 2).x)
    println(Plain(1).b)
}
