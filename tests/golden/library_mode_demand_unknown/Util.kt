package lib.util

data class Tag(val name: String)

// the library's own use of Tag as a set element: its key struct is made without a demand
fun distinctCount(tags: List<Tag>): Int {
    val seen = mutableSetOf<Tag>()
    for (t in tags) seen.add(t)
    return seen.size
}
