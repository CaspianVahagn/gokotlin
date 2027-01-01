// P-880: the companion of a superclass uses the subclass, started from either side: no deadlock, and the subclass sees what is initialised so far
fun log(s: String): Int { println(s); return s.length }

// the subclass is used first: its superclass makes an instance of it before its own companion has run
open class Early { companion object { val first = log("early first"); val made = EarlySub(); val last = log("early last") } }
class EarlySub : Early() {
    companion object { val y = log("earlySub"); var count = 5 }
    init { println("EarlySub() y=$y count=$count first=$first last=$last") }
}

// the superclass is used first
open class Base { companion object { val z = log("base"); val fromSub = Sub.y; val end = log("base end $fromSub") } }
class Sub : Base() { companion object { val y = log("sub") + z } }

open class Registry { companion object { val list = mutableListOf<String>(); val size = Plugin.register() } }
class Plugin : Registry() { companion object { val name = "plugin"; fun register(): Int { list.add(name); return list.size } } }

open class Root { companion object { val t = log("root"); val made: Root = Holder(Leaf()).v; val u = log("root end") } }
class Holder<T>(val v: T)
class Leaf : Root() { companion object { val w = 1; fun k() = w }; val q = k() }

open class Shape { companion object { val k = log("shape"); val unit: Shape = Unit1 } }
open class Mid : Shape() { companion object { val x = 1 } }
object Unit1 : Mid() { val t = log("unit") }

fun main() {
    println("-- subclass first"); println(EarlySub.y); println(EarlySub.count); EarlySub()
    println("-- superclass first"); println(Base.fromSub); println(Sub.y)
    println("-- registry"); println(Registry.list); println(Plugin.register()); println(Registry.list)
    println("-- root"); println((Root.made as Leaf).q); println(Leaf.k())
    println("-- object"); println(Shape.unit === Unit1); println(Unit1.t); println(Mid.x)
}
