// P-301: trimIndent / trimMargin / replaceIndent / prependIndent with Kotlin's semantics. A constant receiver is folded to the Go string constant, a receiver
// with templates trims at run time.
fun show(s: String) = println("[" + s + "]")

fun trim(s: String) = s.trimIndent()

fun main() {
    // constant raw strings: blank first and last line are dropped, the common indent goes
    show("""
        hello
          world
        """.trimIndent())

    // a blank line in the middle stays empty
    show("""
        a

        b
        """.trimIndent())

    // mixed indentation: the smallest indent of the non-blank lines
    show("""
            deep
        shallow
              deeper
""".trimIndent())

    // tabs count as one character each
    show("\n\t\tx\n\t\t\ty\n".trimIndent())

    // no blank first or last line: nothing dropped
    show("  a\n  b".trimIndent())

    // a multi-dollar raw JSON with templates: trimmed at run time
    val name = readName()
    show($$"""
        {
          "$schema": "x",
          "title": "$${name}"
        }
        """.trimIndent())

    // a receiver that is not a constant
    show(trim("  a\n   b"))

    // trimMargin: default and custom prefix, a line without the prefix is kept
    show("""
        |one
        |  two
        three
        """.trimMargin())
    show("""
        #a
        #b
        """.trimMargin("#"))
    show($$"""
        |x=$${name}
        |y
        """.trimMargin())

    // replaceIndent and prependIndent
    show("  a\n    b".replaceIndent("- "))
    show("a\n\nb".prependIndent("> "))

    // a blank margin prefix is an IllegalArgumentException
    try {
        show("x".trimMargin(" "))
    } catch (e: IllegalArgumentException) {
        println("IAE: " + e.message)
    }
}

fun readName(): String = "Ada"
