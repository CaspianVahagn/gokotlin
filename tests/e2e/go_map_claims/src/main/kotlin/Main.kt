import go.example.com.claims.*

// P-316 (RW-01): golang-jwt's `MapClaims` (`type MapClaims map[string]any` with methods) read, written and walked like a map, in place on the Go map.

fun keysOf(c: MapClaims): String {
    val seen = ArrayList<String>()
    for ((k, v) in c) {
        seen.add(k + "=" + v)
    }
    return seen.sorted().joinToString(",")
}

fun bump(c: MapClaims): Int {
    c["n"] = 100
    return 1
}

fun rename(s: Scopes): String {
    s[0] = "renamed"
    return "done"
}

// P-322: a Kotlin class that implements the Go interface
class FixedClaims(val sub: String) : Claims {
    override fun getSubject(): String = sub
}

fun claimKind(c: Claims?): String = when (c) {
    is MapClaims -> "map(" + c.size + ")"
    is FixedClaims -> "fixed(" + c.sub + ")"
    null -> "none"
    else -> "other"
}

fun main() {
    val c = MapClaims()
    c["user_id"] = 1L
    c["sub"] = "alice"
    c["admin"] = true
    c["n"] = 7
    // Kotlin's order: the entry is read before the call that changes it
    println(listOf(c["n"], bump(c)))
    c["n"] = 7
    val v: Any? = c["user_id"]
    println(v)
    println(v is Long)
    println("sub" in c)
    println(c["missing"] == null)
    println(c.getSubject())
    println(subject(c))
    println(describe(c))

    c.remove("admin")
    println(c.size)
    println(keysOf(c))

    // a Go function that writes into the map: Kotlin sees it, the map is the same
    stamp(c, 1700000000L)
    println(c["iat"])

    // the claims of a token are the Go interface: Go holds the same map, a later write is seen through the token
    val t = newWithClaims(c)
    c["sub"] = "bob"
    println(subject(t.claims!!))

    // P-322: `token.claims as MapClaims` is Go's `t.Claims.(claims.MapClaims)`, the same map: a write through it is seen in `c`
    val mc = t.claims as MapClaims
    println(mc["sub"])
    mc["role"] = "reader"
    println(c["role"])
    println((t.claims as? MapClaims)?.size)
    println(t.claims is MapClaims)
    val held = t.claims
    if (held is MapClaims) println(held.getSubject() + " " + held["n"])
    // claims of another type: `as?` is null, `is` false, `as` the ClassCastException; a token without claims: `as` is the NullPointerException
    val fixed = newWithClaims(FixedClaims("carol"))
    println(fixed.claims as? MapClaims)
    println(claimKind(fixed.claims) + " " + claimKind(t.claims) + " " + claimKind(newWithClaims(null).claims))
    try {
        println((fixed.claims as MapClaims).size)
    } catch (e: ClassCastException) {
        println("caught: " + e.message)
    }
    try {
        println((newWithClaims(null).claims as MapClaims).size)
    } catch (e: NullPointerException) {
        println("caught: " + e.message)
    }

    // a value made by Go; a lambda that writes into the captured map
    val parsed = parse("a=1;b=x")
    val put = { k: String -> parsed[k] = k.length }
    put("zz")
    println(describe(parsed))
    var count = 0
    for (k in parsed.keys) {
        if (k.length == 1) count++
    }
    println(count)

    // a claim of the wrong type: the Go method's error is thrown
    c["sub"] = 42
    try {
        c.getSubject()
    } catch (e: GoError) {
        println("caught: " + e.message)
    }

    // a null value is Go's nil, a key that is there; a map that a call returns is indexed in place
    c["sub"] = null
    println("" + ("sub" in c) + " " + (c["sub"] == null))
    println(parse("k=v")["k"])
    for ((k, x) in parse("only=1")) {
        println(k + " " + x)
    }

    // a map of plain values: a missing key is null, `?:` gives the default
    val counts = Counts()
    for (w in "a b a c a".split(" ")) {
        counts[w] = (counts[w] ?: 0) + 1
    }
    val a: Int? = counts["a"]
    println("" + a + " " + counts["z"] + " " + (counts["z"] ?: -1) + " " + counts.total())
    println(counts.values.sorted())

    // a defined slice type: index, size, range, its method, back to Go
    val scopes = parseScopes("read write admin")
    println(scopes.size)
    println(scopes[1])
    println(listOf(scopes[0], rename(scopes), scopes[0]))
    scopes[0] = "read"
    scopes[2] = "audit"
    println(scopes.has("admin") || !scopes.has("audit"))
    val upper = ArrayList<String>()
    for (s in scopes) {
        upper.add(s.uppercase())
    }
    println(upper)
    println(joinScopes(scopes))
}
