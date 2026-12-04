// P-61: a `main(args)` that does not read `args` has no `args :=` (Go rejects an unused variable)
fun main(args: Array<String>) {
    println("no arguments used")
}
