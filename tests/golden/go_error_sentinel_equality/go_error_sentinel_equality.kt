import go.io.eof
import go.io.errUnexpectedEOF
import go.io.fs.errNotExist
import go.strconv.atoi
import go.strings

// P-388 (Q776): `e.err` is the Go error itself, a sentinel such as `eof` is a `GoError?`; `==` of the two is Go's `==` of the errors (identity,
// as Go code compares sentinels), never the wrapper against the raw error. `errors.Is` stays the explicit `` `is`(e, eof) ``.

fun caught(f: () -> Unit): GoError {
    try {
        f()
    } catch (e: GoError) {
        return e
    }
    error("no Go error")
}

fun kind(err: Any): String = when (err) {
    eof -> "eof"
    errUnexpectedEOF -> "unexpected eof"
    errNotExist -> "not exist"
    else -> "other"
}

fun main() {
    val atEnd = caught { strings.newReader("").readByte() }
    val notANumber = caught { atoi("x") }
    val missing = caught { throw errNotExist!! }

    // the Go error of the exception against a sentinel, both ways round, `!=`, `equals`
    println(atEnd.err == eof)
    println(eof == atEnd.err)
    println(atEnd.err != eof)
    println(atEnd.err == errUnexpectedEOF)
    println(notANumber.err == eof)
    println(notANumber.err != eof)
    println(atEnd.err.equals(eof))
    println(eof!!.equals(atEnd.err))

    // a sentinel of another package (`io/fs`), and the `when` subject
    println(missing.err == errNotExist)
    println(atEnd.err == errNotExist)
    println(kind(atEnd.err) + " / " + kind(notANumber.err) + " / " + kind(missing.err))
    when (atEnd.err) {
        eof -> println("when: eof")
        else -> println("when: other")
    }

    // a nullable GoError
    val maybe: GoError? = if (atEnd.message.isNotEmpty()) atEnd else null
    val none: GoError? = if (atEnd.message.isEmpty()) atEnd else null
    println(maybe?.err == eof)
    println(none?.err == eof)
    println(maybe == eof)
    println(none == eof)

    // the wrappers among themselves and the raw errors among themselves (unchanged)
    println(atEnd == eof)
    println(atEnd.err == atEnd)
    println(atEnd.err == caught { strings.newReader("").readByte() }.err)
    println(atEnd.err == notANumber.err)

    // in a list: `contains`, `in`, `indexOf`
    val sentinels = listOf<Any?>(errUnexpectedEOF, eof)
    println(sentinels.contains(atEnd.err))
    println(atEnd.err in sentinels)
    println(notANumber.err in sentinels)
    println(sentinels.indexOf(atEnd.err))
    println(listOf<Any?>(atEnd.err).contains(eof))

    // a Kotlin exception is no Go error: unchanged
    val kotlinError: Any = IllegalStateException("io: EOF")
    println(kotlinError == eof)
    println(eof == kotlinError)
    println(atEnd.err == kotlinError)
}
