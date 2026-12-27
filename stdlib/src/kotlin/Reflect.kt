package kotlin.reflect

public interface KCallable<out R>
public interface KClass<T : Any> {
    /** P-302 (D19): the simple name, a Go string constant; `String`, not `String?` (the compiler rejects an anonymous object, whose name Kotlin gives as null). */
    public val simpleName: String
}
public interface KType
public interface KFunction<out R> : KCallable<R>, kotlin.Function<R>
public interface KProperty<out V> : KCallable<V>
public interface KMutableProperty<V> : KProperty<V>
public interface KProperty0<out V> : KProperty<V>, () -> V {
    /** `p::name.get()` (P-725): the call of the reference. */
    public fun get(): V
}
public interface KProperty1<T, out V> : KProperty<V>, (T) -> V {
    /** `Person::name.get(p)` (P-725): the call of the reference. */
    public fun get(receiver: T): V
}
public interface KProperty2<D, E, out V> : KProperty<V>, (D, E) -> V
public interface KMutableProperty0<V> : KProperty0<V>, KMutableProperty<V>
public interface KMutableProperty1<T, V> : KProperty1<T, V>, KMutableProperty<V>
public interface KMutableProperty2<D, E, V> : KProperty2<D, E, V>, KMutableProperty<V>
