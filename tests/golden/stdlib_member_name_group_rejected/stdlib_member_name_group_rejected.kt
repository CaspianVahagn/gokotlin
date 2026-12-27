// P-697: names that cannot be the one of the stdlib interface
import go.io.Closer
import gokotlin.GoName

// the Go method of io.Closer returns an error, rt.AutoCloseable's Close does not
class File : AutoCloseable, Closer { override fun close() {} }

interface Door { @GoName("Shut") fun close() }
class Gate : AutoCloseable, Door { override fun close() {} }

// Comparable<Metre> and, through Mile, the interface would both prescribe CompareTo
interface Far { fun compareTo(other: Mile): Int }
class Metre : Comparable<Metre>, Far {
    override fun compareTo(other: Metre) = 0
    override fun compareTo(other: Mile) = 1
}
class Mile : Comparable<Mile>, Far { override fun compareTo(other: Mile) = 0 }

fun main() {}
