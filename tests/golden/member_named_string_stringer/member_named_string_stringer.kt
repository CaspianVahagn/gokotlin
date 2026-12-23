import gokotlin.GoName
import go.fmt.Stringer
import go.fmt.sprint

// P-445: a member that implements the Go interface is its method; one that implements a Kotlin interface too has that one's name (`String_`), and `String()` calls it
class Plain(val n: Int) : Stringer { override fun string() = "plain $n" }

interface Show { fun string(): String }
class Tag(val n: Int) : Show, Stringer { override fun string() = "tag $n" }

open class Base : Stringer { override fun string() = "base" }
class Derived : Base(), Show { override fun string() = "derived" }

interface Both : Show, Stringer
open class Open : Both { override fun string() = "open" }
class Leaf : Open() { override fun string() = "leaf" }

// `@GoName` asks for the method
class Asked(val n: Int) { @GoName("String") fun string(): String = "asked $n" }

fun viaShow(s: Show) = s.string()
fun viaGo(s: Stringer) = s.string() + " " + sprint(s)
fun viaBoth(b: Both) = b.string() + " " + viaShow(b) + " " + viaGo(b)

fun main() {
    println(sprint(Plain(1)))
    println(viaShow(Tag(2))); println(viaGo(Tag(2)))
    val b: Base = Derived()
    println(b.string()); println(viaGo(b)); println(viaShow(Derived())); println(viaGo(Base()))
    println(viaBoth(Open())); println(viaBoth(Leaf()))
    println(sprint(Asked(3)))
}
