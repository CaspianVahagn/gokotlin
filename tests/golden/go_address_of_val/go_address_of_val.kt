import go.flag.*

class Settings {
    val name: String = "unset"
}

fun main() {
    val name = "x"
    stringVar(name, "n", "from-go", "name")
    stringVar(Settings().name, "m", "field", "name")
}

fun param(p: Int) {
    intVar(p, "p", 1, "p")
}
