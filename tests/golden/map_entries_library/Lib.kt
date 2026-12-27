// P-767: the entries of a map in the API of a library: the inferred type of a result and a property, a `Collection` of entries
package lib

fun entriesOf(m: Map<Int, String>) = m.entries
fun held(m: Map<Int, String>): Collection<Map.Entry<Int, String>> = m.entries
class Holder(m: Map<Int, String>) { val es = m.entries }
fun <K, V> size(es: Collection<Map.Entry<K, V>>): Int = es.size
