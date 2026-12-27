// P-720: the constraint follows where a T is handed on: classes, signatures, variables and results of the bound; a declaration that needs nothing stays [T any]
class R : AutoCloseable { override fun close() { println("r") } }
class It : Iterator<Int> { var i = 0; override fun next() = i++; override fun hasNext() = i < 2 }
fun closer(t: AutoCloseable) = t.close()
fun <T : AutoCloseable> a(t: T) { closer(t) }
fun <T : AutoCloseable> b(t: T): AutoCloseable = t
fun <T : AutoCloseable> c(t: T) { val x: AutoCloseable = t; x.close() }
fun drain(i: Iterator<Int>) = i.next()
fun <T : Iterator<Int>> d(t: T) = drain(t)
fun <T : Throwable> e(t: T): Throwable = t
fun <T : Throwable> f(t: T) = t.stackTraceToString().length > 0
fun <T : Throwable> g(t: T) { t.printStackTrace() }
fun main() { a(R()); b(R()).close(); c(R()); println(d(It())); println(e(Error("e")).message); println(f(Error())) }
