// P-886: a value class without @JvmInline starts like any other class, before the arguments of its constructor (one or several properties); JVM: -XXLanguage:+FullValueClasses
var counter = 0

fun log(s: String): Int {
    println(s)
    return s.length
}

value class One(val n: Int) { companion object { init { println("One") } } }

value class Two(val n: Int, val m: Int = log("default")) {
    init {
        println("init")
    }

    companion object { init { println("Two") } }
}

value class Looped(val n: Int) { companion object { init { println("Looped") } } }

value class Counted(val n: Int, val m: Int) { companion object { init { counter++ } } }

value class Named(val n: Int, val m: Int) { companion object { init { println("Named") } } }

@JvmInline
value class Inline(val n: Int) { companion object { init { println("Inline") } } }

fun show(a: Int, b: Int, c: Int) = println("$a $b $c")

fun main() {
    println(One(log("argument")).n)
    println(Two(log("argument")).m)
    println(Looped(listOf(1, 2).sumOf { log("element") }).n)
    show(counter, Counted(counter, 1).n, counter)
    println(Named(m = log("m"), n = log("nn")).n)
    println(Inline(log("argument")).n)
}
