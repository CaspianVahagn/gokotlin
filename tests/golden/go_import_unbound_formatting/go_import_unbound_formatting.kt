// P-199: an unbound Go package is named from the FIR tree, whatever form the import or the name takes: a trailing comment, a `;`, backticks, several lines.
import go.compress.nosuch.newReader as nosuchReader // a trailing comment
import go.nosuchpkg.thing;
import go.`nosuch`.`other`.x
import go
    .nosuchsplit.y

fun main() {
    val t: go.nosuch.T? = null
    println(t)
    go
        .nosuch
        .f(1)
}
