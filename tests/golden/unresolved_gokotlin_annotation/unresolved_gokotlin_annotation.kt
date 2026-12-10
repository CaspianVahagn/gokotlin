// P-148 (GK-004): the annotation of package gokotlin without its import; the error names the import.
@GoTags("json") data class X(val a: Int)

fun main() {
    println(X(1))
}
