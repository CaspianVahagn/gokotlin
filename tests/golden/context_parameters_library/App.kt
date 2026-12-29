package app

import lib.*

class Sub : Base(), Job {
    context(l: Log) override fun run(n: Int): Int { l.add("run $n"); return work(n) }
    context(l: Log) override fun two(s: String) { super.two(s); l.add("Sub") }
}

fun main() {
    context(Log("m")) {
        println(outer(1))
        println(size)
        around { println(work(5)) }
        println(next(3))
        println(Sub().twice(2))
        Sub().two()
        context(9) { for (m in marks()) m("abc"); maybe(true)?.invoke(contextOf<Log>(), contextOf<Int>(), "four"); println(maybe(false) == null) }
    }
    println(context(compareBy<Int> { -it }) { larger(1, 2) })
}
