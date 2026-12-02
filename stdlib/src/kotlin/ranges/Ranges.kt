@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT", "MUST_BE_INITIALIZED", "VIRTUAL_MEMBER_HIDDEN")

package kotlin.ranges

// Range and progression types exist only so the frontend can type-check `a..b`, `until`, `downTo`, `step`, `reversed`,
// `x in a..b` and `for (i in ...)`. No Go type is generated for them: ForLoopsLowering turns every `for` over such an
// expression into a counting Go loop and RangeContainsLowering turns `in` into comparisons. A range used as a value
// (`val r = 1..5`) is reported as unsupported by the backend.

public open class IntProgression protected constructor() : Iterable<Int> {
    public val first: Int
    public val last: Int
    public val step: Int
    public operator fun iterator(): IntIterator
}

public class IntRange private constructor() : IntProgression() {
    public operator fun contains(value: Int): Boolean
}

public open class LongProgression protected constructor() : Iterable<Long> {
    public val first: Long
    public val last: Long
    public val step: Long
    public operator fun iterator(): LongIterator
}

public class LongRange private constructor() : LongProgression() {
    public operator fun contains(value: Long): Boolean
}

public open class CharProgression protected constructor() : Iterable<Char> {
    public val first: Char
    public val last: Char
    public val step: Int
    public operator fun iterator(): CharIterator
}

public class CharRange private constructor() : CharProgression() {
    public operator fun contains(value: Char): Boolean
}

public infix fun Int.until(to: Int): IntRange
public infix fun Long.until(to: Long): LongRange
public infix fun Char.until(to: Char): CharRange

public infix fun Int.downTo(to: Int): IntProgression
public infix fun Long.downTo(to: Long): LongProgression
public infix fun Char.downTo(to: Char): CharProgression

public infix fun IntProgression.step(step: Int): IntProgression
public infix fun LongProgression.step(step: Long): LongProgression
public infix fun CharProgression.step(step: Int): CharProgression

public fun IntProgression.reversed(): IntProgression
public fun LongProgression.reversed(): LongProgression
public fun CharProgression.reversed(): CharProgression
