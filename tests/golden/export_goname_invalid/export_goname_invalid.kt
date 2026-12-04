// @GoName in user code: an exported Go identifier, not a keyword, unique; the parameters of the binding stubs are not for user code

import gokotlin.GoName

@GoName("parse")
fun lower(): Int = 1

@GoName("type")
fun keyword(): Int = 2

@GoName("Not-Go")
fun dashed(): Int = 3

@GoName
fun unnamed(): Int = 4

@GoName("Same")
fun first(): Int = 5

@GoName("Same")
fun second(): Int = 6

@GoName("Main", pkg = "net/http", recv = "value")
fun stub(): Int = 7

@GoName("Hidden")
private fun hidden(): Int = 8

interface Named {
    fun name(): String
}

class Dog : Named {
    @GoName("Title")
    override fun name(): String = "dog"
}

fun main() {
    println(lower() + keyword() + dashed() + unnamed() + first() + second() + stub() + hidden())
    println(Dog().name())
}
