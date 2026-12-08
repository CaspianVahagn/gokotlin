package api

import core.Account
import core.ParseError
import core.Shelf
import core.firstOf
import core.parseUser
import core.verify

// Kotlin code of another package calls the wrappers and throws the same exception again: a `try` here catches the exception of `core`
fun sumOf(a: String, b: String): Int = parseUser(a) + parseUser(b)

fun safeSum(a: String, b: String): String =
    try {
        sumOf(a, b).toString()
    } catch (e: ParseError) {
        "error at ${e.position}: ${e.message}"
    }

fun check(n: Int): String =
    try {
        verify(n)
        "ok"
    } catch (e: IllegalStateException) {
        "failed: ${e.message}"
    }

fun drain(account: Account): Int {
    val left = account.withdraw(account.balance)
    account.close()
    return left
}

fun overdraw(account: Account): Int = account.withdraw(account.balance + 1)

// P-139: the wrappers of a generic function and of a member of a generic class, called from another Kotlin package
fun firstName(names: List<String>): String =
    try {
        firstOf(names)
    } catch (e: ParseError) {
        "error at ${e.position}: ${e.message}"
    }

fun shelved(shelf: Shelf<Int>, i: Int): Int = shelf.at(i) + firstOf(shelf.items)
