fun <K : Comparable<K>, V> Map<K, V>.sortedText(): String =
    keys.sorted().joinToString(prefix = "{", postfix = "}") { "$it=${this[it]}" }
fun main() {
    val words = arrayOf("a", "bb", "cc", "d")
    println(arrayOf("a").groupByTo(linkedMapOf<Int, MutableList<String>>()) { it.length })
    println(words.groupByTo(linkedMapOf<Int, MutableList<String>>()) { it.length })
    println(words.groupByTo(mutableMapOf<Int, MutableList<String>>()) { it.length }.sortedText())
    println(words.groupByTo(HashMap<Int, MutableList<String>>()) { it.length }.sortedText())
    println(intArrayOf(1, 2, 3, 4).groupByTo(linkedMapOf<Boolean, MutableList<Int>>()) { it > 2 })
    println(intArrayOf(1, 2, 3, 4).groupByTo(HashMap<Boolean, MutableList<Int>>()) { it > 2 }.sortedText())
    println("abca".groupByTo(linkedMapOf<Char, MutableList<Char>>()) { it })
    println("abca".groupByTo(mutableMapOf<Char, MutableList<Char>>()) { it }.sortedText())

    println(arrayOf("a").associateTo(linkedMapOf<Int, String>()) { it.length to it })
    println(words.associateTo(mutableMapOf<Int, String>()) { it.length to it }.sortedText())
    println(intArrayOf(5, 6).associateTo(HashMap<Int, Int>()) { it to it * 2 }.sortedText())
    println("ab".associateTo(linkedMapOf<Char, Int>()) { it to it.code })
    println("ab".associateTo(HashMap<Char, Int>()) { it to it.code }.sortedText())

    println("ab".associateByTo(linkedMapOf<Int, Char>()) { it.code })
    println(words.associateByTo(linkedMapOf<Int, String>()) { it.length })
    println(words.associateByTo(mutableMapOf<Int, String>()) { it.length }.sortedText())
    println(intArrayOf(7, 8).associateByTo(HashMap<Int, Int>()) { it * 10 }.sortedText())

    println(arrayOf("x", "yy").associateWithTo(linkedMapOf<String, Int>()) { it.length })
    println(words.associateWithTo(mutableMapOf<String, Int>()) { it.length }.sortedText())
    println("ab".associateWithTo(linkedMapOf<Char, Int>()) { it.code })
    println("ab".associateWithTo(HashMap<Char, Int>()) { it.code }.sortedText())
    println(intArrayOf(1, 2).associateWithTo(linkedMapOf<Int, String>()) { "v$it" })

    val pairs = arrayOf("a" to 1, "b" to 2)
    val m = pairs.toMap(linkedMapOf<String, Int>())
    println(m)
    println(pairs.toMap(mutableMapOf<String, Int>()).sortedText())
    println(pairs.toMap(HashMap<String, Int>()).sortedText())

    val dest = linkedMapOf(1 to "start")
    val r = words.associateTo(dest) { it.length to it }
    println("$r ${r === dest}")
    val dest2 = mutableMapOf(9 to "kept")
    println(words.associateByTo(dest2) { it.length }.sortedText())
}
