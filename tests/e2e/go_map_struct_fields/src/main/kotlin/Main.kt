import go.example.com.store.Item
import go.example.com.store.Shelf
import go.example.com.store.Store
import go.example.com.store.common
import go.example.com.store.fill
import go.example.com.store.newShelf
import go.example.com.store.show

// P-452: a write through a Go field `map[K]Struct` reaches the Go map; `text()` is what Go sees

fun item(name: String, count: Int = 0): Item {
    val i = Item()
    i.name = name
    i.count = count
    return i
}

fun writes() {
    val s = newShelf()
    val v = item("kt")
    s.items["a"] = v
    v.name = "not seen"
    s.items["b"] = item("new")
    println(s.text())
    println(s.items.put("b", item("put"))?.name)
    println(s.items.put("c", item("first")) == null)
    println(s.items.remove("c")?.name)
    println(s.items.remove("none") == null)
    println(s.items.getOrPut("a") { item("unused") }.name + s.items.getOrPut("d") { item("made") }.name)
    println(s.items.putIfAbsent("d", item("unused"))?.name)
    println(s.text())
    s.items.remove("d")
    val m = s.items
    m["local"] = item("l")
    m.remove("a")
    println("${s.text()} ${m.size}")
    s.byID[7] = item("seven")
    println(s.byID[7]?.name)
    fill(s.items)
    fill(m)
    println(s.items.keys.sorted())
    s.items.clear()
    println(s.text())
}

fun key(k: String): String {
    print("key ")
    return k
}

fun value(name: String): Item {
    print("value ")
    return item(name)
}

fun shelf(s: Shelf): Shelf {
    print("shelf ")
    return s
}

/** Kotlin's order: the map, the key, the value. */
fun order() {
    val s = newShelf()
    shelf(s).items[key("k")] = value("v")
    println(shelf(s).items.put(key("k"), value("w"))?.name)
    println(s.text())
}

class Doc(var shelf: Shelf?)

fun places(doc: Doc?) {
    doc?.shelf?.items?.put("safe", item("s"))
    doc?.shelf?.items?.set("safe2", item("s2"))
    doc?.shelf?.items?.remove("a")
    println("${doc?.shelf?.items?.size} ${doc?.shelf?.items?.get("safe")?.name} ${doc?.shelf?.items?.containsKey("safe2")} ${doc?.shelf?.text()}")
}

fun nested() {
    val store = Store()
    store.main = newShelf()
    store.shelves.add(newShelf())
    store.main!!.items["m"] = item("main")
    store.shelves[0].items["n"] = item("nested")
    with(store.shelves[0]) { items["w"] = item("with") }
    store.shelves[0].items.apply {
        put("p", item("apply"))
        remove("a")
    }
    println("${store.main?.text()} ${store.shelves[0].text()}")
}

fun total(items: Map<String, Item>): Int = items.values.sumOf { it.count }

fun reads() {
    val s = Shelf()
    println("${s.items.size} ${s.items.isEmpty()} ${"a" in s.items} ${s.items["a"]?.name} ${s.items.keys.size} ${s.items}")
    s.items = mutableMapOf("x" to item("ex", 1), "y" to item("why", 2))
    var n = 0
    for ((k, v) in s.items) n += k.length + v.count
    for (k in s.items.keys) n += k.length
    for (v in s.items.values) n += v.count
    for ((_, v) in s.items.entries) n += v.count
    s.items.forEach { (_, v) -> n += v.count }
    println("$n ${total(s.items)} ${s.items.values.size} ${s.items.entries.size}")
    println("${"x" in s.items} ${"z" !in s.items} ${s.items.containsKey("y")} ${s.items.isNotEmpty()}")
    println(s.items.getValue("x").name + (s.items["z"] ?: item("default")).name + s.items.getOrDefault("y", item("no")).name)
    println(s.items.filter { it.value.count > 1 }.keys.sorted())
    println(s.items.map { (k, v) -> k + v.count }.sorted())
    try {
        println(s.items.getValue("z").name)
    } catch (e: NoSuchElementException) {
        println(e.message)
    }
    // another field shares the Go map, a copy does not
    val t = Shelf()
    t.items = s.items
    t.items["shared"] = item("sh")
    val copy = s.items.toMutableMap()
    copy["copy"] = item("c")
    println(s.items.keys.sorted())
    for (k in s.items.keys) if (k != "x") s.items.remove(k)
    println(s.text())
}

fun variable() {
    println(show(common))
    // a write to a nil map panics, as for a map with the same values in Go and Kotlin
    for (write in listOf({ common["a"] = item("a") }, { common.getOrPut("a") { item("a") }; Unit }, { Shelf().names["a"] = "a" })) {
        try {
            write()
        } catch (e: GoError) {
            println(e.message)
        }
    }
    common = mutableMapOf()
    common["a"] = item("a")
    println(show(common))
}

fun Item.named(s: String): Item {
    name = s
    return this
}

fun mark(i: Item) {
    i.count = 9
}

/** The value of a Go map has no address: each of these writes goes to a copy (`expected.warn`). */
fun lost(s: Shelf, doc: Doc?) {
    s.items["a"]?.count = 1
    s.items["a"]!!.count = 1
    s.items.getValue("a").count++
    doc?.shelf?.items?.get("a")?.count = 1
    (s.items["a"] ?: item("n")).count = 1
    s.items.getOrPut("a") { item("n") }.count = 1
    s.items.getOrDefault("a", item("n")).count = 1
    s.items["a"]?.size?.w = 1
    s.items["a"]?.tags?.add("t")
    s.items["a"]?.apply { count = 1 }
    val v = s.items["a"] ?: return
    v.count = 1
    for ((_, x) in s.items) x.count = 1
    s.items.values.forEach { it.count = 1 }
    s.items["a"]?.named("n")
    mark(s.items.getValue("a"))
}

/** No warning: put back, passed on, taken out of the map. */
fun kept(s: Shelf): Item {
    val v = s.items["a"]!!
    v.count = 1
    s.items["a"] = v
    s.items["a"]?.let {
        it.count++
        s.items["a"] = it
    }
    s.items["a"] = s.items.getValue("a").named("fluent")
    println(s.text())
    for ((k, x) in s.items) {
        x.count += 10
        s.items[k] = x
    }
    println(s.text())
    s.items = s.items.mapValues { it.value.named("all") }.toMutableMap()
    println(s.text())
    val gone = s.items.remove("a")!!
    gone.name = "gone"
    println(s.text())
    return gone
}

/** P-460: the values of a copy are found in it; the keys are compared by value. */
fun identity(s: Shelf) {
    val m: Map<String, Item> = s.items
    println(m == m)
    println(m.values.contains(m.getValue("a")))
    println(m.keys == s.items.keys)
    println(s.items.any { it.value.name == m.getValue("a").name })
}

fun main() {
    writes()
    order()
    places(Doc(newShelf()))
    places(Doc(null))
    places(null)
    nested()
    reads()
    variable()
    val s = newShelf()
    lost(s, Doc(s))
    println(s.text())
    println(kept(s).name)
    identity(newShelf())
}
