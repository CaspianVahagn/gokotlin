package app

import go.fmt.fprintf
import go.strings.Builder
import sinks.Sink
import sinks.Tagged

fun main() {
    val out = Builder()
    val sink = Tagged(out, 7)
    // from another package: the Go method `Write`, not the unexported member
    val n = sink.write("direct\n".encodeToByteArray().asList())
    println(n)
    fprintf(sink, "via Go %s\n", "fmt")
    print(out.string())
    println(sink.describe())
    val plain: Sink = Sink(Builder())
    println(plain.write("x".encodeToByteArray().asList()))
}
