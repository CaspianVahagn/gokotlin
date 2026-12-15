import go.fmt.sprintln

// P-320 (RW-15): a list spread into a Go `...any` is copied once. `toTypedArray()` copies the list and the widening to `[]any` copies it again; the second copy is enough
// (`rt.WidenList[any](ids)...`). A list that already is a `[]any` keeps the copy of `toTypedArray()` (Q765).

inline fun show(vararg args: Any?): String = sprintln(*args)

fun main() {
    val ids: List<Long> = listOf(1L, 2L, 3L)
    print(sprintln(*ids.toTypedArray()))
    // through the vararg of an inline function, as gokt-realword's `queryAll(ctx, sql, *ids.toTypedArray())`
    print(show(*ids.toTypedArray()))
    val words: List<Any?> = listOf("a", null, 3)
    print(sprintln(*words.toTypedArray()))
    val empty: List<Long> = emptyList()
    print(sprintln(*empty.toTypedArray()))
    // an array is no copy: it is widened as it is
    val arr = arrayOf(4, 5)
    print(sprintln(*arr))
    // the copy is a new list: changing the source afterwards changes nothing
    val more = mutableListOf(7L, 8L)
    val text = sprintln(*more.toTypedArray())
    more.add(9L)
    print(text)
}
