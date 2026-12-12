package sample

import go.fmt.sprintf
import go.os.args
import go.sort.strings
import go.strconv.atoi
import go.strings.Builder
import go.strings.fields
import go.strings.toUpper
import go.time.now

// The training project of the start-up cache (P-250): Go packages, so a training build binds them, generates their stubs and compiles calls into them.

fun count(text: String): Map<String, Int> {
    val words = fields(text).map { toUpper(it) }.toMutableList()
    strings(words)
    return words.groupBy { it }.mapValues { it.value.size }
}

fun main() {
    val n = if (args.size > 1) runCatching { atoi(args[1]) }.getOrDefault(3) else 3
    val b = Builder()
    b.writeString(report(listOf("c:1.5", "r:2:3", "r:2:2", "o", "c:x", "t")))
    for ((word, times) in count("the quick brown fox jumps over the lazy dog the end")) {
        if (times > 1) b.writeString(sprintf("%s=%d\n", word, times))
    }
    println(b.string())
    println("n=$n at ${now().year()}")
}
