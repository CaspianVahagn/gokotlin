import go.flag.*

class Settings {
    var name: String = "unset"
    var verbose: Boolean = false
}

fun main() {
    // P-107: a `var` that goes to a Go `*T` parameter is passed by address, so the Go function writes into it
    var name = "x"
    var count = 0
    var on = false
    stringVar(name, "n", "from-go", "name")
    intVar(count, "c", 7, "count")
    boolVar(on, "b", true, "on")
    println("$name $count $on")

    // a property of a class
    val s = Settings()
    stringVar(s.name, "m", "field", "name")
    boolVar(s.verbose, "v", true, "verbose")
    println("${s.name} ${s.verbose}")

    // a `var` that a closure captures is still the same variable
    var seen = ""
    val read = { seen }
    stringVar(seen, "s", "captured", "seen")
    println(read())

    // a constant or a call is no variable: a pointer to a copy, nothing to write back
    intVar(0, "z", 1, "zero")
}
