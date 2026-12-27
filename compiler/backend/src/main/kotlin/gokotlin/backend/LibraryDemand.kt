package gokotlin.backend

import java.util.SortedSet
import java.util.TreeSet

/**
 * P-198c / P-198d (ADR-0045 B'): the program-only helpers one program needs from one library. The program's compile computes it from the header declarations it
 * uses (P-198c); the library's compile in library mode generates exactly these helpers and no others (P-198d). Keys are the library's Go names as its header
 * records them (P-198b, `@GoHeaderNames`), qualified by the Kotlin package: `"lib.Point"`; a method is `<Type>_<Method>` (`"lib.Cart_Add"`: one member of one class).
 * Sorted sets, so the demand and everything keyed by it are deterministic.
 */
data class LibraryDemand(
    /** data classes used as a `Map` / `Set` key (P-18, ADR-0024): the key struct; the header role `type`. */
    val keyStructs: SortedSet<String> = TreeSet(),
    /** classes used through a star projection (ADR-0021): the erased interface; the header role `type` of the class. */
    val erasedInterfaces: SortedSet<String> = TreeSet(),
    /** `::f` of a library `inline fun`: the Go function of the reference; the header role `func` (`"lib.Twice"`), for a method `"<pkg>.<Type>_<Method>"`. */
    val inlineReferences: SortedSet<String> = TreeSet(),
    /**
     * defaults that need a P-230 helper at the program's call sites: `"<pkg>.<func Go name>.<parameter Kotlin name>"` (`"lib.Label.mark"`), the function named by its
     * role `func` or, for a constructor, `new` (`"lib.NewCart.qty"`); a method's is `"<pkg>.<Type>_<Method>.<parameter>"` (`"lib.Cart_Add.qty"`).
     */
    val defaultHelpers: SortedSet<String> = TreeSet(),
    /** P-654: classes whose lazy companion the program reads as a value or a statement (`take(L)`): the exported function that starts it; the header role `type` of the class. */
    val companionStarts: SortedSet<String> = TreeSet(),
) {
    val isEmpty: Boolean get() = keyStructs.isEmpty() && erasedInterfaces.isEmpty() && inlineReferences.isEmpty() && defaultHelpers.isEmpty() && companionStarts.isEmpty()

    /** The demand of two programs (or of a program and its tests) together. */
    operator fun plus(o: LibraryDemand) = LibraryDemand(
        TreeSet(keyStructs + o.keyStructs), TreeSet(erasedInterfaces + o.erasedInterfaces),
        TreeSet(inlineReferences + o.inlineReferences), TreeSet(defaultHelpers + o.defaultHelpers),
        TreeSet(companionStarts + o.companionStarts),
    )
}
