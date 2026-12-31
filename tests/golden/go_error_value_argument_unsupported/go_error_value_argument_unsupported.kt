import go.errors.`is`
import go.io.fs.PathError
import go.syscall.ENOENT

fun take(e: GoError) = println(e)

fun main() {
    val p = PathError()
    p.err = ENOENT
    take(ENOENT)
    val e: Exception = p
    throw ENOENT
}
