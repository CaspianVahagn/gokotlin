// P-240 (GK-062): a private class of one name in two files of one package is one name in the Go package; the second file's uses are not reported as well
private class Row(val id: Int)

fun firstRow() = Row(1).id

fun main() {
    println(firstRow() + secondRow())
}
