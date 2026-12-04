// P-61: the same rule for `suspend fun main(args)`
suspend fun main(args: Array<String>) {
    println("count ${args.size}")
}
