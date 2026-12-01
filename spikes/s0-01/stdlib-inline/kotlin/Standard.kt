package kotlin

public interface Function0<out R> : Function<R> {
    public operator fun invoke(): R
}

// Stdlib-side inline function: its body must reach the IR inliner when user code calls it.
public inline fun <R> run(block: () -> R): R = block()
