import go.example.com.widgets.*

class Jdk(val path: String, val version: String)

// a Kotlin class that implements the generic Go interface Accessor[T] (P-108): the value of the select is stored in it
class Cell(var text: String) : Accessor<String> {
    override fun get(): String = text
    override fun set(value: String) {
        text = value
    }
}

class JdkCell : Accessor<Jdk> {
    var picked: Jdk? = null
    override fun get(): Jdk = picked!!
    override fun set(value: Jdk) {
        picked = value
    }
}

// a generic Kotlin class that implements the generic Go interface Accessor[T] with its own type parameter (P-115)
class Answer<T>(var value: T) : Accessor<T> {
    override fun get(): T = value
    override fun set(value: T) {
        this.value = value
    }
}

fun main() {
    // a generic Go struct as a value with a class as its type argument: `NewSelect[*Jdk]()` and the builder chain on it
    val jdks = JdkCell()
    val jdk = newSelect<Jdk>()!!
        .title("Which JDK?")!!
        .options(newOption("Temurin 25", Jdk("/a", "25")), newOption("SDKMAN 25.0.1", Jdk("/b", "25.0.1")))!!
        .pick(1)!!
        .accessor(jdks)

    // a String type argument: the variable is bound with its address (P-107), the validator is a lambda
    var name = ""
    val flavor = newSelect<String>()!!
        .title("Flavor")!!
        .options(newOption("Sweet", "s"), newOption("Salty", "t"))!!
        .value(name)!!
        .validate { v -> if (v == "x") throw IllegalArgumentException("no x") else null }

    // Select[T] is a Field for every T: it goes where the non-generic interface is expected, next to a Text
    val cell = Cell("")
    val viaAccessor = newSelect<String>()!!.title("Accessor")!!.options(newOption("A", "a"))!!.accessor(cell)
    newForm(newText("Welcome"), jdk, flavor, viaAccessor)!!.run()
    println(name + " " + cell.text + " " + jdks.picked!!.path + " " + jdks.picked!!.version)

    // an option that does not exist fails in Go: the error comes back as a Result
    val broken = newSelect<String>()!!.title("Broken")!!.pick(3)
    println(newForm(broken)!!.runResult().isFailure)
    println(jdk!!.getTitle() + " / " + viaAccessor!!.getTitle())

    // the value of an option is a field of the generic struct
    val option = newOption("k", "v")
    println(option.key + "=" + option.value)

    // P-115: a spread of Go struct values into the variadic, any number of them, and a slice of structs as a result and as the result of a callback
    val labels = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen")
    val list = ArrayList<Option<Int>>()
    for (i in labels.indices) list.add(newOption(labels[i], i))
    val answer = Answer(0)
    val many = newSelect<Int>()!!.title("Many")!!.options(*list.toTypedArray())!!.pick(17)!!.accessor(answer)
    println(many!!.count())
    val fromFunc = newSelect<String>()!!.title("Func")!!.optionsFunc { newOptions("a", "b", "c") }!!.pick(2)!!.accessor(cell)
    newForm(many, fromFunc)!!.run()
    println("${answer.value} ${cell.text} ${fromFunc!!.count()}")
    val generated = newOptions(7, 8, 9)
    println(generated.size.toString() + " " + generated[1].key + " " + generated[2].value)
    val viaList = newSelect<String>()!!.options(*newOptions("x", "y").toTypedArray())!!
    println(viaList!!.count())
}
