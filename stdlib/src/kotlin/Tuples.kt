@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED")

package kotlin

import gokotlin.internal.GoIntrinsic

// Pair and Triple (S2-08, ADR-0007): the Go structs `rt.Pair[A, B]` and `rt.Triple[A, B, C]` of rt/tuples.go, used through a pointer. They are
// declared here as plain classes (not `data`, whose synthesised members would have no Go form) with the members of a data class as intrinsics.
// `copy` is an extension below; `toString` / `equals` / `hashCode` are the methods of the Go structs (`rt.ToString`, `rt.Equals`).

public class Pair<out A, out B> @GoIntrinsic("&`github.com/gokotlin/gokotlin/rt`.Pair[\$T0, \$T1]{First: \$0, Second: \$1}") public constructor(first: A, second: B) {
    @get:GoIntrinsic("\$0.First")
    public val first: A

    @get:GoIntrinsic("\$0.Second")
    public val second: B

    @GoIntrinsic("\$0.First")
    public operator fun component1(): A

    @GoIntrinsic("\$0.Second")
    public operator fun component2(): B

    @GoIntrinsic("\$0.String()")
    public override fun toString(): String
}

public class Triple<out A, out B, out C> @GoIntrinsic("&`github.com/gokotlin/gokotlin/rt`.Triple[\$T0, \$T1, \$T2]{First: \$0, Second: \$1, Third: \$2}") public constructor(first: A, second: B, third: C) {
    @get:GoIntrinsic("\$0.First")
    public val first: A

    @get:GoIntrinsic("\$0.Second")
    public val second: B

    @get:GoIntrinsic("\$0.Third")
    public val third: C

    @GoIntrinsic("\$0.First")
    public operator fun component1(): A

    @GoIntrinsic("\$0.Second")
    public operator fun component2(): B

    @GoIntrinsic("\$0.Third")
    public operator fun component3(): C

    @GoIntrinsic("\$0.String()")
    public override fun toString(): String
}

/** `a to b`: the Pair `(a, b)`. Inside `mapOf(...)` it is read as the entry `a: b` without a Pair (S2-03). */
@GoIntrinsic("&`github.com/gokotlin/gokotlin/rt`.Pair[\$T0, \$T1]{First: \$0, Second: \$1}")
public infix fun <A, B> A.to(that: B): Pair<A, B>

public inline fun <reified A, reified B> Pair<A, B>.copy(first: A = this.first, second: B = this.second): Pair<A, B> = Pair(first, second)

public inline fun <reified A, reified B, reified C> Triple<A, B, C>.copy(first: A = this.first, second: B = this.second, third: C = this.third): Triple<A, B, C> = Triple(first, second, third)

public inline fun <reified T> Pair<T, T>.toList(): List<T> = listOf(first, second)

public inline fun <reified T> Triple<T, T, T>.toList(): List<T> = listOf(first, second, third)
