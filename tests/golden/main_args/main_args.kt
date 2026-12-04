// P-61: `fun main(args: Array<String>)` is `func main()` with `args := os.Args[1:]`; `gokt run -- a b` gives the two words
fun main(args: Array<String>) {
    println("args: ${args.size}")
    for (a in args) {
        println("arg $a")
    }
    if (args.size > 0) println(args[0])
}
