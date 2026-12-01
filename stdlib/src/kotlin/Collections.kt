package kotlin.collections

public interface Iterator<out T>
public interface MutableIterator<out T> : Iterator<T>
public interface ListIterator<out T> : Iterator<T>
public interface MutableListIterator<T> : ListIterator<T>, MutableIterator<T>
public interface Iterable<out T>
public interface MutableIterable<out T> : Iterable<T>
public interface Collection<out E> : Iterable<E>
public interface MutableCollection<E> : Collection<E>, MutableIterable<E>
public interface List<out E> : Collection<E>
public interface MutableList<E> : List<E>, MutableCollection<E>
public interface Set<out E> : Collection<E>
public interface MutableSet<E> : Set<E>, MutableCollection<E>
public interface Map<K, out V> { public interface Entry<out K, out V> }
public interface MutableMap<K, V> : Map<K, V> { public interface MutableEntry<K, V> : Map.Entry<K, V> }

public abstract class BooleanIterator
public abstract class CharIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Char
}
public abstract class ByteIterator
public abstract class ShortIterator
public abstract class IntIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Int
}
public abstract class LongIterator {
    public abstract operator fun hasNext(): Boolean
    public abstract operator fun next(): Long
}
public abstract class FloatIterator
public abstract class DoubleIterator
