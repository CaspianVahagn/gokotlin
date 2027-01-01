package app

import lib.*

class Sub : Middle() {
    companion object {
        val list = listOf("a")
    }

    override fun name() = "sub"
}

class OfHidden : Hidden("s") {
    companion object {
        fun make() = OfHidden()
    }
}

class Arguments : Hidden("${show("argument")}")

class OfLimits : Limits() {
    companion object {
        val xs = listOf(1)
    }
}

class OfQuiet : Quiet() {
    companion object {
        val xs = listOf(2)
    }
}

object Single : Limits() {
    fun f() = println("f")
}

fun attempt(f: () -> Any?) {
    for (i in 1..2) try {
        println(f())
    } catch (e: ExceptionInInitializerError) {
        println("failed ${e.cause != null}")
    } catch (e: NoClassDefFoundError) {
        println(e.message?.substringAfterLast('/')?.substringAfterLast(' ')?.substringAfterLast('.'))
    }
}

fun main() {
    println("start")
    println(Middle.K)
    println(Sub.list)
    println(Sub().name())
    attempt { Single.f() }
    println(Inner.list)
    println(Arguments().s)
    println(OfHidden.make().tag())
    attempt { OfLimits.xs }
    println(OfQuiet.xs)
    println(OfQuiet().first())
}
