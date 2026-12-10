// P-155: override checks (return/property type, parameters, missing implementation) are reported like Kotlin does
typealias Cmd = () -> Int

interface I {
    fun s(): String
    fun p(): Pair<Int, String>
    fun c(): Cmd
    fun a(x: String)
    val v: String
}

class C : I {
    override fun s(): String? = null
    override fun p(): Pair<Int, String?> = Pair(1, null)
    override fun c(): Cmd? = null
    override fun a(x: String?) {}
    override val v: String? = null
}

class D : I

fun main() {
    println(C().s())
}
