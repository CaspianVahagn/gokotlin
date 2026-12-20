// P-410 (Q599): the struct field behind a property with accessor methods is the property's name (`label`, read as `b.label`) when no method or field of the
// struct, of the structs it embeds or of a subclass in the package has that Go name; Go keeps the field `label` and the method `Label()` apart. Otherwise
// it keeps the `_` (`tag_` below).

interface Named {
    val name: String
}

// an open class: its properties are methods of its interface; the fields keep the Kotlin names
open class Base(open val label: String) : Named {
    override val name: String = "base"
    var hits: Int = 0
        set(value) { field = value.coerceAtLeast(0) }
    open val tag: String = "t"
    open fun show(): String = "$label/$name/$hits/$tag"
}

// a subclass overrides one property (its own field gives way to the base's `label`) and has a private function `tag()`, which the base field leaves alone
class Derived(override val label: String) : Base("base-$label") {
    private fun tag(): String = "own"
    fun both(): String = super.label + "|" + label + "|" + tag()
}

// a final class: custom accessors
class Counter {
    var count: Int = 0
        get() = field * 1
        set(value) { field = value + 1 }

    // a property whose unexported getter has the field's name: the field keeps the `_`
    internal val size: Int = 2
        get() = field + count

    // a Go keyword stays escaped
    var type: String = "k"
        get() = field.uppercase()
}

// a lateinit property: its accessors check the read
class Session {
    lateinit var user: String
    fun login(name: String) { user = name }
}

fun main() {
    val b = Base("x")
    b.hits = -5
    b.hits = b.hits + 2
    println(b.show())
    val d = Derived("y")
    println(d.both() + " " + d.show())
    val c = Counter()
    c.count = 4
    println("${c.count} ${c.size} ${c.type}")
    val s = Session()
    s.login("ada")
    println(s.user)
    val n: Named = d
    println(n.name)
}
