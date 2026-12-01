@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

import gokotlin.internal.GoIntrinsic

// Test-only intrinsics: templates with placeholders used once, twice, reordered and not at all.
@GoIntrinsic("\$0[\$1:]")
fun tail(s: String, from: Int): String

@GoIntrinsic("\$0 + \$0")
fun twice(s: String): String

@GoIntrinsic("\$1 + \$0")
fun swapped(a: String, b: String): String

@GoIntrinsic("\$1")
fun second(a: String, b: String): String

fun say(s: String): String {
    println("say " + s)
    return s
}

fun main() {
    println(tail("abcdef", 2))
    println(tail(say("hello"), 1))
    println(twice(say("ab")))
    println(swapped(say("x"), say("y")))
    println(second(say("dropped"), "kept"))
    val k = "k"
    println(twice(k) + second(k, "z"))
}
