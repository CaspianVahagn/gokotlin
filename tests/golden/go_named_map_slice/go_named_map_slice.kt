import go.net.http.Header
import go.net.http.newRequest
import go.net.url.Values
import go.sort.StringSlice

// P-158 (GK-019): a defined Go map type is made empty by its constructor, `make(T)` (a nil map would panic on the first write);
// a defined slice type gets the empty `T{}`. Methods on the value keep working, and the value goes where Go expects the type.
fun main() {
    val h = Header()
    h.set("content-type", "text/plain")
    h.add("X-Count", "1")
    h.add("X-Count", "2")
    println(h.get("Content-Type"))
    println(h.values("X-Count").joinToString(","))

    val copy = h.clone()
    copy.del("X-Count")
    println("${h.get("X-Count")} / '${copy.get("X-Count")}'")

    val req = newRequest("GET", "http://example.com/", null)!!
    req.header = Header()
    req.header.set("Accept", "application/json")
    println(req.header.get("Accept"))

    val q = Values()
    q.set("b", "2")
    q.add("a", "1")
    println(q.encode())
    println(q.has("a"))

    val s = StringSlice()
    println(s.len())
}
