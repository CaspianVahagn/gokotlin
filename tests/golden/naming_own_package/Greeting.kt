package greeting

import util.twice

// a local named like its own package: no clash, a package never imports itself
fun greet(name: String): String {
    val greeting = "Hello, $name"
    return greeting
}

// this file imports `util`, but this function does not use it: the parameter keeps its name
fun loud(word: String, util: Int): String = word.uppercase() + "!".repeat(util)

fun twiceGreeting(name: String): String {
    val util = greet(name)
    return util + twice(1)
}
