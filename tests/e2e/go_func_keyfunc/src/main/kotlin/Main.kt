import go.errors.`is`
import go.example.com.keyfunc.*

// P-314 (RW-02): a Kotlin lambda as a named Go func type with the results (any, error), golang-jwt's `Keyfunc`. The lambda returns the key (Go gets
// `(key, nil)`); an exception that it throws is the error that Go gets (a GoError's Go error, a Kotlin exception as it is), which the parser wraps.

class NoKey(kid: String) : Exception("no key for $kid")

fun verify(token: String, keyFunc: Keyfunc?): String =
    try {
        val t = parse(token, keyFunc)
        "valid=" + t.valid
    } catch (e: GoError) {
        "rejected: " + e.message + " unverifiable=" + `is`(e, errTokenUnverifiable) + " signature=" + `is`(e, errSignatureInvalid) + " unknownKid=" + `is`(e, errUnknownKid)
    }

fun main() {
    val secret = "s3cret".encodeToByteArray()
    val token = sign("k1", "alice", secret)

    // jwt.ParseWithClaims: the Keyfunc before the variadic options is written in the parentheses
    val claims = Claims()
    val t = parseWithClaims(token, claims, { tok -> if (tok.kid == "k1") secret else throw errUnknownKid!! }, withStrict())
    println("valid=" + t.valid + " sub=" + claims.sub)

    // a tampered payload keeps the signature of the old one: rejected
    val parts = token.split(".")
    val tampered = parts[0] + ".mallory." + parts[2]
    println(verify(tampered) { _ -> secret })

    // the Keyfunc as the last parameter takes a trailing lambda; the Kotlin lambda throws a GoError, Go sees its error wrapped
    println(verify(token) { tok -> if (tok.kid == "k2") secret else throw errUnknownKid!! })
    // a Kotlin exception: Go wraps it, the caller sees the GoError around it
    println(verify(token) { tok -> throw NoKey(tok.kid) })
    // a null key is Go's nil, also a null ByteArray? read from a variable
    println(verify(token) { _ -> null })
    val missing: ByteArray? = if (token.isEmpty()) secret else null
    println(verify(token) { _ -> missing })
    // a key of the wrong type
    println(verify(token) { _ -> "s3cret" })
    // a null Keyfunc is nil
    println(verify(token, null))

    // Go's Keyfunc goes back to Go as it is, also through a val; Kotlin calls it as a function that returns the key or throws
    println(verify(token, staticKey(secret)))
    val rejecting = rejecting("revoked")
    println(verify(token, rejecting))
    // directly into the Go parameter: Go's value itself (P-304), also through a val that only goes to Go
    println(parse(token, staticKey(secret)).valid)
    val revoked = rejecting("revoked")
    try {
        parse(token, revoked)
    } catch (e: GoError) {
        println("direct: " + e.message)
    }
    val static = staticKey(secret)
    println((static(t) as ByteArray).decodeToString())
    try {
        rejecting("no")(t)
    } catch (e: GoError) {
        println("called: " + e.message)
    }

    // a function value of the alias goes through the wrapper
    val byKid: Keyfunc = { tok -> mapOf("k1" to secret)[tok.kid] ?: throw NoKey(tok.kid) }
    println(verify(token, byKid))
    println(verify(sign("k9", "bob", secret), byKid))

    // a field of the type: a lambda written into it, Go's value copied from one parser to another, and read back by Kotlin
    val p = newParser()
    p.keyFunc = { _ -> secret }
    val c2 = Claims()
    println("field valid=" + p.parseWithClaims(token, c2).valid + " sub=" + c2.sub)
    val q = newParser(withStrict())
    q.keyFunc = staticKey("other".encodeToByteArray())
    p.keyFunc = q.keyFunc
    try {
        p.parseWithClaims(token, Claims())
    } catch (e: GoError) {
        println("copied: " + e.message)
    }
    val read = q.keyFunc!!
    println((read(t) as ByteArray).decodeToString())
}
