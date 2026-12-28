package lib

// P-788: generic declarations with a `T?` in a library
interface Shape { fun area(): Int }
open class Cell<T>(var v: T?) { fun set(x: T?) { v = x } }
fun <T> pick(a: T?, b: T): T = a ?: b
fun <T> show(v: T?): String = if (v == null) "null" else "v=$v"
