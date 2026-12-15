import go.example.com.claims.*

// P-315 (RW-03, ADR-0048 amendment P-315): a Kotlin class that implements a Go interface returns null where Go means "the claim is not there": the
// methods of `(*NumericDate, error)` are `NumericDate` for a call through the interface (checked) and may be declared `NumericDate?` by an implementation.

class UserClaims(private val exp: Long?, private val iss: String) : Claims {
    override fun getExpirationTime(): NumericDate? = if (exp == null) null else newNumericDate(exp)
    override fun getNotBefore(): NumericDate? = null
    override fun getIssuer(): String = iss
    // listed in gokt.yaml (bind.nonNull): Pair<NumericDate, NumericDate> for a call, each value nullable here
    override fun getWindow(): Pair<NumericDate?, NumericDate?> = Pair(getNotBefore(), getExpirationTime())
}

// narrowed to non-null: what an implementation had to write before, still valid
class Strict(private val exp: Long) : Claims {
    override fun getExpirationTime(): NumericDate = newNumericDate(exp)
    override fun getNotBefore(): NumericDate = newNumericDate(0)
    override fun getIssuer(): String = "strict"
    override fun getWindow(): Pair<NumericDate, NumericDate> = Pair(getNotBefore(), getExpirationTime())
}

// a thrown exception is the error that Go gets, the value nil
class Broken : Claims {
    override fun getExpirationTime(): NumericDate? = throw IllegalStateException("no clock")
    override fun getNotBefore(): NumericDate? = null
    override fun getIssuer(): String = ""
    override fun getWindow(): Pair<NumericDate?, NumericDate?> = Pair(null, null)
}

fun check(v: Validator, c: Claims): String =
    try {
        v.validate(c)
        "valid"
    } catch (e: GoError) {
        "invalid: " + e.message
    }

fun main() {
    val v = Validator()
    v.now = 100
    val noExp = UserClaims(null, "me")
    println(describe(noExp))
    println(check(v, noExp))
    v.requireExp = true
    println(check(v, noExp))
    v.requireExp = false
    println(describe(UserClaims(50, "me")))
    println(check(v, UserClaims(50, "me")))
    println(check(v, UserClaims(500, "me")))
    println(describe(Strict(500)))
    println(check(v, Strict(500)))
    println(describe(Broken()))
    println(check(v, Broken()))

    // Kotlin's calls: the class says NumericDate?, the interface NumericDate (a nil is a NullPointerException naming the Go method)
    println(noExp.getExpirationTime()?.unix ?: -1)
    val asClaims: Claims = UserClaims(42, "me")
    println(asClaims.getExpirationTime().unix)
    val (from, to) = Strict(7).getWindow()
    println("" + from.unix + ".." + to.unix)
    val none: Claims = noExp
    try {
        println(none.getExpirationTime().unix)
    } catch (e: NullPointerException) {
        println("NPE: " + e.message)
    }
    try {
        val (a, b) = none.getWindow()
        println("" + a.unix + b.unix)
    } catch (e: NullPointerException) {
        println("NPE: " + e.message)
    }

    // Go's implementation through the interface: a nil there is the same NullPointerException
    val registered = Registered()
    registered.issuer = "go"
    println(describe(registered))
    println(check(v, registered))
    val goClaims: Claims = registered
    try {
        println(goClaims.getExpirationTime().unix)
    } catch (e: NullPointerException) {
        println("NPE: " + e.message)
    }
}
