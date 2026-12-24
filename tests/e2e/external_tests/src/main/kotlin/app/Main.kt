package app

import codec.Frame
import codec.encode
import config.acl

fun main() {
    val a = acl { admin("root") }
    println(encode(Frame(1, a.allows("root").toString())))
}
