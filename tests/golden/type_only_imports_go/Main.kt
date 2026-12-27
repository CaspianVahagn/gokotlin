import gokotlin.sync.WaitGroup
import shared.*

fun main() {
    val j = Job(WaitGroup(), 3)
    j.done.add(1)
    groupOf(j).done()
    groupOf(j).wait()
    println("done ${j.n}")
}
