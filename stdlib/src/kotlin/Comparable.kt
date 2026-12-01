package kotlin

public interface Comparable<in T> {
    public operator fun compareTo(other: T): Int
}
