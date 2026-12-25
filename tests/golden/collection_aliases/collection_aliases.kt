// P-62: ArrayList and HashMap are the MutableList / MutableMap of the dialect (no insertion order for the map, D14); a LinkedHashMap is a type of its own (P-506, linked_map_order)
fun fill(out: ArrayList<String>) {
    out.add("x")
}

fun main() {
    val list = ArrayList<Int>()
    list.add(1)
    list.add(2)
    println(list)
    val sized = ArrayList<String>(10)
    fill(sized)
    println(sized)
    val copy = ArrayList(list)
    copy.add(3)
    println(copy.size)
    println(list.size)
    val hm = HashMap<String, Int>()
    hm["b"] = 2
    hm["a"] = 1
    println(hm.keys.sorted())
    println(hm)
    val lm = mutableMapOf<String, Int>()
    lm["z"] = 26
    lm["y"] = 25
    for (k in lm.keys.sorted()) println("$k=${lm[k]}")
    val typed: MutableMap<String, Int> = lm
    println(typed.size)
}
