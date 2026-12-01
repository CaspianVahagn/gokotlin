@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY")

package kotlin

public interface CharSequence

public class String : CharSequence, Comparable<String> {
    public operator fun plus(other: Any?): String
    public override fun compareTo(other: String): Int
}
