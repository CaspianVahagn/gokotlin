@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY")

package kotlin

// Every member here is bodyless: the backend emits the matching Go operator/conversion (see stdlib/README.md).

public class Boolean private constructor() : Comparable<Boolean> {
    public operator fun not(): Boolean
    public infix fun and(other: Boolean): Boolean
    public infix fun or(other: Boolean): Boolean
    public infix fun xor(other: Boolean): Boolean
    public override fun compareTo(other: Boolean): Int
}

public class Char private constructor() : Comparable<Char> {
    public override fun compareTo(other: Char): Int
}

public class Byte private constructor() : Number(), Comparable<Byte> {
    public operator fun plus(other: Byte): Byte
    public operator fun minus(other: Byte): Byte
    public operator fun times(other: Byte): Byte
    public operator fun div(other: Byte): Byte
    public operator fun rem(other: Byte): Byte
    public operator fun unaryMinus(): Byte
    public operator fun inc(): Byte
    public operator fun dec(): Byte
    public override fun toInt(): Int
    public override fun toLong(): Long
    public override fun toDouble(): Double
    public override fun compareTo(other: Byte): Int
}

public class Short private constructor() : Number(), Comparable<Short> {
    public operator fun plus(other: Short): Short
    public operator fun minus(other: Short): Short
    public operator fun times(other: Short): Short
    public operator fun div(other: Short): Short
    public operator fun rem(other: Short): Short
    public operator fun unaryMinus(): Short
    public operator fun inc(): Short
    public operator fun dec(): Short
    public override fun toInt(): Int
    public override fun toLong(): Long
    public override fun toDouble(): Double
    public override fun compareTo(other: Short): Int
}

public class Int private constructor() : Number(), Comparable<Int> {
    public operator fun plus(other: Int): Int
    public operator fun minus(other: Int): Int
    public operator fun times(other: Int): Int
    public operator fun div(other: Int): Int
    public operator fun rem(other: Int): Int
    public operator fun unaryMinus(): Int
    public operator fun inc(): Int
    public operator fun dec(): Int
    public infix fun and(other: Int): Int
    public infix fun or(other: Int): Int
    public infix fun xor(other: Int): Int
    public infix fun shl(other: Int): Int
    public infix fun shr(other: Int): Int
    public override fun toInt(): Int
    public override fun toLong(): Long
    public override fun toDouble(): Double
    public override fun compareTo(other: Int): Int
}

public class Long private constructor() : Number(), Comparable<Long> {
    public operator fun plus(other: Long): Long
    public operator fun minus(other: Long): Long
    public operator fun times(other: Long): Long
    public operator fun div(other: Long): Long
    public operator fun rem(other: Long): Long
    public operator fun unaryMinus(): Long
    public operator fun inc(): Long
    public operator fun dec(): Long
    public infix fun and(other: Long): Long
    public infix fun or(other: Long): Long
    public infix fun xor(other: Long): Long
    public infix fun shl(other: Int): Long
    public infix fun shr(other: Int): Long
    public override fun toInt(): Int
    public override fun toLong(): Long
    public override fun toDouble(): Double
    public override fun compareTo(other: Long): Int
}

public class Float private constructor() : Number(), Comparable<Float> {
    public operator fun plus(other: Float): Float
    public operator fun minus(other: Float): Float
    public operator fun times(other: Float): Float
    public operator fun div(other: Float): Float
    public operator fun rem(other: Float): Float
    public operator fun unaryMinus(): Float
    public operator fun inc(): Float
    public operator fun dec(): Float
    public override fun toInt(): Int
    public override fun toLong(): Long
    public override fun toDouble(): Double
    public override fun compareTo(other: Float): Int
}

public class Double private constructor() : Number(), Comparable<Double> {
    public operator fun plus(other: Double): Double
    public operator fun minus(other: Double): Double
    public operator fun times(other: Double): Double
    public operator fun div(other: Double): Double
    public operator fun rem(other: Double): Double
    public operator fun unaryMinus(): Double
    public operator fun inc(): Double
    public operator fun dec(): Double
    public override fun toInt(): Int
    public override fun toLong(): Long
    public override fun toDouble(): Double
    public override fun compareTo(other: Double): Int
}
