// P-308 (GK-116): the spread of a new array (`*args.toTypedArray()`, `*arr.copyOf()`) into the vararg of an inline function that passes it on (`gokotlin.exec`'s
// `command`) is that spread in the Go call: `exec.CommandContext(ctx, "git", append([]string{}, args...)...)`, one copy (the list's, Go may keep the slice), no
// `slices.Clone` of the new array and no temporary. The copy reads the list when it runs, so it moves only where nothing runs before the call.
import go.context.Context
import go.context.background
import go.os.environ
import gokotlin.exec.*

fun git(ctx: Context, repo: String, args: List<String>): List<String> = command(ctx, "git", *args.toTypedArray()) { dir = repo }.args

fun goArgs(args: List<String>): List<String> = command("go", *args.toTypedArray()) {}.args

fun copied(words: Array<String>): List<String> = command("echo", *words.copyOf()) {}.args

// mixed with other elements: a Go variadic takes a spread only as a whole, so the slice stays a temporary (`append([]string{"-C", repo}, args...)`, no copy of the copy)
fun gitIn(ctx: Context, repo: String, args: List<String>): List<String> = command(ctx, "git", "-C", repo, *args.toTypedArray()) {}.args

// the array of the caller: the vararg array is a copy of it (`slices.Clone(words)`)
fun echo(words: Array<String>): List<String> = command("echo", *words) {}.args

fun count(vararg a: String): Int = a.size

fun zeroFirst(vararg a: Int): String {
    a[0] = 0
    return a.joinToString(",")
}

// the list changes before the spread: the copy stays where the argument was given (Kotlin copies first)
inline fun addThenCount(xs: MutableList<String>, vararg a: String): Int {
    xs.add("late")
    return count(*a)
}

// a Kotlin function that writes to its vararg gets the new array itself (no second copy); the caller's list is not changed
inline fun zeroFirstOf(vararg a: Int): String = zeroFirst(*a)

// read in a loop: the array stays one value (a temporary)
inline fun countTwice(vararg a: String): Int {
    var n = 0
    for (i in 0 until 2) n += count(*a)
    return n
}

// `inheritEnv` appends to the new slice of `os.Environ()`: `c.Env = append(os.Environ(), "A=1", "B=2")`, a spread `append(os.Environ(), _t1...)`
fun envTail(n: Int, cmd: go.os.exec.Cmd): List<String> = cmd.env.takeLast(n)

fun main() {
    println(git(background(), "/", listOf("status", "-s")))
    println(goArgs(listOf("env", "GOOS")))
    println(copied(arrayOf("a", "b")))
    println(gitIn(background(), "/r", listOf("log")))
    val words = arrayOf("x", "y")
    println(echo(words))

    val ml = mutableListOf("p", "q")
    println(addThenCount(ml, *ml.toTypedArray()))
    println(ml)
    val nums = listOf(7, 8)
    println(zeroFirstOf(*nums.toIntArray()))
    println(nums)
    val names = listOf("n", "m")
    println(countTwice(*names.toTypedArray()))

    println(envTail(2, command("true") { inheritEnv("A=1", "B=2") }))
    val kv = arrayOf("C=3")
    println(envTail(1, command("true") { inheritEnv(*kv) }))
    val v = 4
    println(envTail(2, command("true") { inheritEnv("D=$v", *kv) }))
    println(envTail(1, command("true") { inheritEnv(listOf("E=5")) }))
    println(command("true") { inheritEnv() }.env.size == environ().size)
}
