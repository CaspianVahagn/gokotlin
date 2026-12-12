package app

// P-245: a local named like a Go package is renamed only where its file imports that package and its function uses it

import greeting.greet
import greeting.loud
import util.twice

fun main() {
    val util = 3
    println(greet("Go"))
    println(loud("go", util))
    // `util.Twice` is called in this function: the local `util` above is `util_`
    println(twice(util))
}
