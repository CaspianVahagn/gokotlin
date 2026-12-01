@file:Suppress("NON_MEMBER_FUNCTION_NO_BODY")

package kotlin

public class Pair<out A, out B> private constructor()

/** Only meaningful as an element of `mapOf(...)` / `mutableMapOf(...)` (the entry `a: b`); a Pair value is S2-08. */
public infix fun <A, B> A.to(that: B): Pair<A, B>
