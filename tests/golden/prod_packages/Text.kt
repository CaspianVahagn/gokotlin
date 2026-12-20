// P-401 (ADR-0057): the one implementation of an interface of another package. A call names it without a new import edge: it is in the
// interface's package, which the caller reaches already. An unexported one gets an exported alias in its package.
package text

interface BlockReader {
    val position: Int
    fun advance(n: Int)
}

private class BlockReaderImpl : BlockReader {
    override var position: Int = 0
    override fun advance(n: Int) { position += n }
}

fun newReader(): BlockReader = BlockReaderImpl()

interface Navigable {
    fun next(): Int
}

class Cursor : Navigable {
    private var i = 0
    override fun next(): Int = ++i
}
