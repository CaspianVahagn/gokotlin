import go.net.http.*

fun main() {
    // P-19 (Q156): the packages that the API of an imported package names are bound one level deep: `Request.url` is a `*url.URL` whose members are known,
    // although the program imports only net/http (`net/url` is named in its signatures)
    val req = newRequest("GET", "http://example.com/a/b?x=1&y=2", null)!!
    val u = req.url!!
    println(u.path)
    println(u.rawQuery)
    println(u.host)
    println(u.query().get("y"))
    println(u.string())
}
