import go.fmt.*
import go.log.*

// P-162: two star imports that declare the same name are a real clash; the error names the package of each candidate and the imports that choose one.
fun main() {
    println("hello")
}
