@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY")

package kotlin

public class Boolean private constructor() : Comparable<Boolean> {
    public override fun compareTo(other: Boolean): Int
}

public class Char private constructor() : Comparable<Char> {
    public override fun compareTo(other: Char): Int
}

public class Byte private constructor() : Number(), Comparable<Byte> {
    public override fun toInt(): Int
    public override fun compareTo(other: Byte): Int
}

public class Short private constructor() : Number(), Comparable<Short> {
    public override fun toInt(): Int
    public override fun compareTo(other: Short): Int
}

public class Int private constructor() : Number(), Comparable<Int> {
    public override fun toInt(): Int
    public override fun compareTo(other: Int): Int
}

public class Long private constructor() : Number(), Comparable<Long> {
    public override fun toInt(): Int
    public override fun compareTo(other: Long): Int
}

public class Float private constructor() : Number(), Comparable<Float> {
    public override fun toInt(): Int
    public override fun compareTo(other: Float): Int
}

public class Double private constructor() : Number(), Comparable<Double> {
    public override fun toInt(): Int
    public override fun compareTo(other: Double): Int
}
