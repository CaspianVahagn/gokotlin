const val MAX = 10
const val LABEL = "lbl"
const val BIG = 1L shl 40
const val RATIO = 0.5
const val INITIAL = 'x'

val greeting = "hi " + name()

var counter = 0

// Go initialises package variables by dependency, not by text: `derived` is 6 here (on the JVM it would be 1)
val derived = next()
val base = 5

val bucket: String = if (base > 3) "big" else "small"

val doubled: Int
    get() = counter * 2

var tracked = 0
    set(v) {
        field = v * 2
    }

fun name() = "there"

fun next() = base + 1

fun bump() {
    counter++
}

fun bumped(): Int {
    counter += 10
    return counter
}

fun main() {
    println(MAX)
    println(LABEL)
    println(BIG)
    println(RATIO)
    println(INITIAL)
    println(greeting)
    println(derived)
    println(bucket)
    bump()
    bump()
    println(counter)
    counter = counter + 5
    counter += 2
    counter--
    println(counter)
    println(doubled)
    tracked = 4
    println(tracked)
    // `counter` is read before bumped() runs, as in Kotlin
    println(counter + bumped())
    println("$LABEL $counter $base")
}
