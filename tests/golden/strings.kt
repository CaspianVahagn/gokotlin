fun main() {
    val s = "  Hello, World  "
    println(s.trim())
    println(s.trimStart() + "|")
    println("|" + s.trimEnd())
    println("HeLLo".uppercase() + " " + "HeLLo".lowercase())
    for (part in "a,b,,c".split(",")) {
        println("[" + part + "]")
    }
    for (line in "x\ny".lines()) {
        println("<" + line + ">")
    }
    println("hello".startsWith("he"))
    println("hello".endsWith("lo"))
    println("hello".contains("ell"))
    println("hello".contains('z'))
    println("a-b-c".replace("-", "+"))
    println("hello".substring(1, 3))
    println("hello".substring(2))
    println("hello".indexOf("ll"))
    println("hello".indexOf('z'))
    println("ab".repeat(3))
    println("".isEmpty())
    println("  ".isBlank())
    println("x".isBlank())
    println("[" + "7".padStart(3, '0') + "]")
    println("[" + "7".padEnd(3) + "]")
    println("hello".length)
    println("abc".reversed())
    println("hello".first())
    println("hello".last())
    println("42".toInt() + 1)
    println("-7".toLong())
    println("2.5".toDouble() * 2.0)
}
