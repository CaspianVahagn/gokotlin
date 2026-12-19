package lib

// P-198f: a library with @file:GoBuild files compiled alone; this file is in every selection
data class Point(val x: Int, val y: Int)

fun greet(name: String, greeting: String = defaultGreeting()): String = greeting + " " + name
