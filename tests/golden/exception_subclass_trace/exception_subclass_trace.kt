open class AppError(m: String) : Exception(m)

class DbError(m: String) : AppError(m)

class TimeoutError(m: String, val ms: Int) : AppError(m)

fun fail(n: Int) {
    if (n == 0) throw DbError("db down")
    throw TimeoutError("slow", n)
}

// the constructor frames of the exception and of its superclasses are not in the trace: the first frame is the function that threw
fun check(e: AppError) {
    val frames = e.stackTraceToString().lines()
    println(frames[0])
    println(frames[1].contains("main.Fail ("))
    println(frames[1].contains("exception_subclass_trace.kt:8)") || frames[1].contains("exception_subclass_trace.kt:9)"))
    println(e.stackTraceToString().contains("initAppError"))
    println(e.stackTraceToString().contains("NewDbError") || e.stackTraceToString().contains("NewTimeoutError"))
}

fun main() {
    try {
        fail(0)
    } catch (e: AppError) {
        check(e)
    }
    try {
        fail(5)
    } catch (e: AppError) {
        check(e)
    }
}
