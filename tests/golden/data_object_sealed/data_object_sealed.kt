sealed class Result {
    data class Ok(val value: Int) : Result()
    data object None : Result()
    object Plain : Result()
}

fun show(r: Result): String = when (r) {
    is Result.Ok -> "ok " + r.value
    Result.None -> "none"
    Result.Plain -> "plain"
}

fun isNone(r: Result): Boolean = r is Result.None

fun main() {
    println(show(Result.Ok(1)))
    println(show(Result.None))
    println(show(Result.Plain))
    println(Result.None)
    println(Result.None == Result.None)
    println(Result.None.hashCode() == Result.None.hashCode())
    println(Result.None.equals(Result.None))
    println(Result.None.equals(Result.Plain))
    println(isNone(Result.None))
    println(isNone(Result.Ok(2)))
}
