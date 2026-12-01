@file:Suppress("NON_ABSTRACT_FUNCTION_WITH_NO_BODY")

package kotlin

public open class Any {
    public open operator fun equals(other: Any?): Boolean
    public open fun hashCode(): Int
    public open fun toString(): String
}
