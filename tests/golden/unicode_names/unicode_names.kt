// P-518 (ADR-0061): the names of Kotlin 2.5's kotlin.text.unicode. A CodePoint is a Char here and an index is a byte index, so this prints
// nothing that depends on the unit of an index; the expected output is that of Java's code point functions.
@file:OptIn(ExperimentalUnicodeApi::class)

import kotlin.text.unicode.*

fun codes(s: String) {
    val out = mutableListOf<Int>()
    s.forEachCodePoint { out.add(it.code) }
    println("$out ${s.codePointCount()} ${s.asCodePointSequence().map { it.code }.toList()}")
}

// forward and backward by code points
fun walk(s: String) {
    var i = 0
    while (i < s.length) {
        val next = s.offsetByCodePoints(i, 1)
        print("${s.codePointAt(i).code}:${s.codePointCount(i, next)} ")
        i = next
    }
    println()
    while (i > 0) {
        print("${s.codePointBefore(i).code} ")
        i = s.offsetByCodePoints(i, -1)
    }
    println(s.codePointCount(s.offsetByCodePoints(0, s.codePointCount())))
}

fun edit(s: String) {
    val sb = StringBuilder()
    sb.appendCodePoint(CodePoint(0x1F600)).appendCodePoint('a'.toCodePoint())
    sb.insertCodePointAt(0, 0xE9.toCodePoint())
    sb.append(s)
    println(sb.toString())
    sb.setCodePointAt(0, CodePoint(0x4E16))
    sb.deleteCodePointAt(sb.toString().offsetByCodePoints(0, 1))
    println(sb.toString())
}

fun cases(c: CodePoint) {
    println("${c.lowercaseCodePoint().code} ${c.uppercaseCodePoint().code}")
}

fun failures(s: String) {
    try {
        println(CodePoint(0x110000).code)
    } catch (e: IllegalArgumentException) {
        println("code point")
    }
    try {
        println(s.offsetByCodePoints(0, 100))
    } catch (e: IndexOutOfBoundsException) {
        println("offset")
    }
    try {
        println(s.codePointBefore(0).code)
    } catch (e: IndexOutOfBoundsException) {
        println("before")
    }
    try {
        println(s.codePointCount(0, 100))
    } catch (e: IndexOutOfBoundsException) {
        println("count")
    }
}

// gokotlin only: an index inside a character, and broken UTF-8 (`substring` counts bytes): U+FFFD, one code point per broken byte
fun broken() {
    println("${"\u00e9".codePointAt(1).code} ${"\u00e9".codePointBefore(1).code}")
    val s = "x\u00e9".substring(0, 2)
    codes(s)
    walk(s)
}

fun main() {
    for (s in listOf("", "abc", "\u00e9", "e\u0301", "\uD83C\uDDE9\uD83C\uDDEA", "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66")) {
        codes(s)
        walk(s)
    }
    edit("x\uD83D\uDE00y")
    cases(CodePoint('A'.code))
    cases(CodePoint(0xE9))
    cases(CodePoint(0x10400))
    for (c in CodePoint('a'.code)..CodePoint('c'.code)) print(c)
    println()
    failures("ab")
    broken()
}
