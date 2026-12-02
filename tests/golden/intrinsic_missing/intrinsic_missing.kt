@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY")

// A body-less function without @GoIntrinsic has no Go mapping.
fun unmapped(s: String): String

fun main() {
    println(unmapped("x"))
}
