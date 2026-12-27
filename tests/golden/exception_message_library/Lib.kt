package lib

// P-706: exceptions of a library that narrow `message` and `cause`: the program sees the types that they declare
class Bad(val code: Int) : Exception() {
    override val message: String get() = "code $code"
}

open class Named(override val message: String) : RuntimeException()

class Inner : RuntimeException("inner")

class Wrapped(override val cause: Inner) : Exception("wrapped")

abstract class Shape : Exception() {
    abstract override val message: String
}
