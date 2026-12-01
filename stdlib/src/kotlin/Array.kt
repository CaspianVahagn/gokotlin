@file:Suppress("UNCHECKED_CAST", "CAST_NEVER_SUCCEEDS")

package kotlin

public class Array<T> private constructor()
public class BooleanArray private constructor()
public class CharArray private constructor()
public class ByteArray private constructor()
public class ShortArray private constructor()
public class IntArray private constructor()
public class LongArray private constructor()
public class FloatArray private constructor()
public class DoubleArray private constructor()

public fun <T> arrayOf(vararg elements: T): Array<T> = elements as Array<T>
public fun <T> arrayOfNulls(size: Int): Array<T?> = null as Array<T?>
