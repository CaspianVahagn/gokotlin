// P-705: an entry body cannot call the member of the enum that it overrides; the diagnostic has the position of the call
enum class Op {
    ADD {
        override fun hint() = super.hint() + "+"
    },
    SUB;

    open fun hint() = "-"
}

fun main() {
    println(Op.ADD.hint())
}
