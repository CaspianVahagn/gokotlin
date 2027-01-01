package app

import lib.*

fun show(s: Shape) = println(s.area())

fun attempt(name: String, f: () -> Any?) {
    for (i in 1..2) try {
        println("$name ${f()}")
    } catch (e: ExceptionInInitializerError) {
        println("$name failed ${e.cause != null}")
    } catch (e: NoClassDefFoundError) {
        println("$name ${e.message?.substringAfterLast('/')?.substringAfterLast(' ')}")
    }
}

fun main() {
    println("start")
    attempt("Limits") { Limits.names }
    println(Tables.digits.toList())
    println(Tables.later)
    println(Tables.later.isInitialized())
    println(Tables.later.value)
    println(Tables.later)
    println(Unitary.started)
    show(Unitary)
    attempt("Stopped") { show(Stopped) }
    println(Shapes().all[0].area())
}
