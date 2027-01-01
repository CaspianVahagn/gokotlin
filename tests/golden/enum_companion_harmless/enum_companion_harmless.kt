// P-886: companions whose start the program cannot tell cost nothing: an entry is a plain constant, a value class a plain conversion
enum class Code(val code: Int) {
    X(1), Y(2);

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun of(code: Int) = byCode[code]
    }
}

enum class Label(val label: String) {
    X("x"), Y("y");

    companion object {
        private val table = mutableMapOf<String, Label>()

        init {
            for (e in entries) table[e.label] = e
        }

        val labels = entries.joinToString { it.label }

        fun of(label: String) = table[label]
    }
}

enum class Plain {
    X, Y;

    companion object {
        val DEFAULT = X
        const val N = 2
    }
}

@JvmInline
value class Id(val n: Int) {
    companion object {
        val NONE = Id(0)
        private val small = List(4) { Id(it) }

        fun of(n: Int) = small[n]
    }
}

fun main() {
    println(Code.X)
    println(Code.of(2))
    println(Label.Y)
    println(Label.of("x"))
    println(Label.labels)
    println(Plain.DEFAULT == Plain.X)
    println(Id(3).n + Id.of(2).n + Id.NONE.n)
}
