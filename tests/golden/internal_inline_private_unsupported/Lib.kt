package lib

import go.go.scanner.ErrorList
import go.go.token.Position

// P-826: the private uses of an inlined body that have no accessor: the message names the way out

class Box<T>(private val v: T) {
    private fun size() = 1
    internal inline fun use(f: (Any?) -> Unit) { f(v); f(size()) }
}

private val errors = ErrorList()

class Checks {
    private val list = ErrorList()
    internal inline fun check(f: () -> Unit) { f(); list.add(Position(), "x") }
}

internal inline fun check(f: () -> Unit) { f(); errors.add(Position(), "x") }
