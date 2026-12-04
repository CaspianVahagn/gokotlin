// export mode: a top-level var next to a class of the same name would be Counter_2 in Go, a name that depends on the order of the declarations

class Counter(var n: Int)

var counter = 0

fun main() {
    counter += 1
    println(counter + Counter(2).n)
}
