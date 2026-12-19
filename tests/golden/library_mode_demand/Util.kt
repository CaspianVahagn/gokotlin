package lib.util

data class Tag(val name: String)

// the library's own use of Tag as a set element: its key struct is made without a demand
fun distinctCount(tags: List<Tag>): Int {
    val seen = mutableSetOf<Tag>()
    for (t in tags) seen.add(t)
    return seen.size
}

// P-198d: a program may hand a Doc to Go (`json.Unmarshal(data, doc)`), which can leave `items` nil; library mode assumes it does
class Doc(val items: List<String>)

fun firstOrNone(d: Doc): String {
    var held: List<String>? = d.items
    return if (held == null) "none" else held.firstOrNull() ?: "empty"
}

// P-198d: a program may pass `::describeBytes` to Go as a func value, which Go can call with nil; library mode assumes it does
fun describeBytes(b: ByteArray): String {
    var last: ByteArray? = b
    return if (last == null) "null" else "size " + last.size
}
