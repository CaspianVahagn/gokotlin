// P-61: only `main(args: Array<String>)` has the arguments of the program; any other parameter list is reported
fun main(vararg words: String) {
    println(words.size)
}
