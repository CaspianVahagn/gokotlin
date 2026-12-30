package gokotlin.backend.codegen

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.kotlinFqName

/**
 * The members of library classes that a class of the user's code may override, and their Go methods (S3-12 for `kotlin.Any`, S3-11 for
 * `kotlin.Comparable`, S3-19 for `kotlin.collections.Iterator` and `Iterable`). Nothing else from the library is overridden: a Kotlin `toString`
 * is `String()` (`fmt.Stringer`), `hashCode` is `HashCode()`, `equals` is `Equals(any) bool` (the method of [gokotlin.rt.Equaler]), `compareTo`
 * is `CompareTo(T) int`, `next` / `hasNext` / `iterator` are `Next()` / `HasNext()` / `Iterator()` (the interfaces of rt/iterator.go).
 */
object StdlibMembers {
    private val ANY_NAMES = mapOf("toString" to "String", "hashCode" to "HashCode", "equals" to "Equals")

    /** The members of `kotlin.collections.Iterator` (S3-19) and their Go methods of the rt interface `rt.Iterator`. */
    private val ITERATOR_NAMES = mapOf("hasNext" to "HasNext", "next" to "Next")

    /** The name of the member `close` of `kotlin.AutoCloseable` and `kotlin.Closeable` (S4-04). */
    private const val CLOSE_NAME = "close"

    /** True for an override of `kotlin.AutoCloseable.close` or `kotlin.Closeable.close`, directly or through a superclass (S4-04): the Go method `Close()`. */
    fun overridesCloseable(f: IrSimpleFunction): Boolean = f.name.asString() == CLOSE_NAME && f.overriddenSymbols.any { o -> isLibraryCloseableMember(o.owner) || overridesCloseable(o.owner) }

    private fun isLibraryCloseableMember(f: IrSimpleFunction): Boolean =
        f.name.asString() == CLOSE_NAME && (ownerIs(f.parent, "kotlin.AutoCloseable") || ownerIs(f.parent, "kotlin.Closeable"))

    /** The Go method of a call of `close()` on a receiver of the library type `AutoCloseable` / `Closeable` (S4-04), or null for any other function. */
    fun libraryCloseableName(f: IrSimpleFunction): String? = if (isLibraryCloseableMember(f)) "Close" else null

    /**
     * P-697: the Go method of [f], a `close` or `compare` that an interface or abstract class of the program only inherits from `AutoCloseable`, `Closeable` or
     * `Comparator` (`g.close()` of `interface G : AutoCloseable`): the method of the rt interface that its Go interface embeds. Null for anything else.
     */
    fun inheritedRtName(f: IrSimpleFunction): String? =
        if (!f.isFakeOverride) null else f.overriddenSymbols.firstNotNullOfOrNull { o -> libraryCloseableName(o.owner) ?: libraryComparatorName(o.owner) ?: inheritedRtName(o.owner) }

    /** True for an override of `kotlin.Comparator.compare` (P-129), directly or through a superclass: the Go method `Compare(a, b)` of `rt.Comparator`. */
    fun overridesComparator(f: IrSimpleFunction): Boolean = f.name.asString() == "compare" && f.overriddenSymbols.any { o -> ownerIs(o.owner.parent, "kotlin.Comparator") || overridesComparator(o.owner) }

    /** The Go method of a call of `compare` on a receiver of the library type `Comparator` (P-129), or null for any other function. */
    fun libraryComparatorName(f: IrSimpleFunction): String? = if (f.name.asString() == "compare" && ownerIs(f.parent, "kotlin.Comparator")) "Compare" else null

    /** True for `f` or an override of it that is a member of `kotlin.Any` (`toString`, `hashCode`, `equals`), directly or through a superclass. */
    fun overridesAny(f: IrSimpleFunction): Boolean = f.name.asString() in ANY_NAMES && f.overriddenSymbols.any { o -> ownerIs(o.owner.parent, "kotlin.Any") || overridesAny(o.owner) }

    /** True for an override of `kotlin.Comparable.compareTo`, directly or through a superclass. */
    fun overridesComparable(f: IrSimpleFunction): Boolean = f.name.asString() == "compareTo" && f.overriddenSymbols.any { o -> ownerIs(o.owner.parent, "kotlin.Comparable") || overridesComparable(o.owner) }

    /**
     * True for an override of `kotlin.collections.Iterator.hasNext` / `next` or of `Iterable.iterator` (S3-19), directly or through a superclass: the
     * Go methods are `HasNext()`, `Next()`, `Iterator()` (the default naming of an exported member, so no name is negotiated).
     */
    fun overridesIterator(f: IrSimpleFunction): Boolean = f.overriddenSymbols.any { o -> isLibraryIteratorMember(o.owner) || overridesIterator(o.owner) }

    private fun isLibraryIteratorMember(f: IrSimpleFunction): Boolean =
        (ownerIs(f.parent, "kotlin.collections.Iterator") && f.name.asString() in ITERATOR_NAMES) ||
            (ownerIs(f.parent, "kotlin.collections.Iterable") && f.name.asString() == "iterator")

    /**
     * The Go method of a call of `kotlin.collections.Iterator.hasNext` / `next` on a receiver of the library type (S3-19): `it.hasNext()` is
     * `it.HasNext()`, on the Go interface `rt.Iterator`. Null for any other function.
     */
    fun libraryIteratorName(f: IrSimpleFunction): String? = when {
        ownerIs(f.parent, "kotlin.collections.Iterator") -> ITERATOR_NAMES[f.name.asString()]
        ownerIs(f.parent, "kotlin.collections.Iterable") && f.name.asString() == "iterator" -> "Iterator" // an Iterable value is the rt interface (Q124)
        else -> null
    }

    /**
     * P-497: the class `Iterable` when [f] is `Iterable.iterator()`, also as `List`, `Set` and `Collection` of the stdlib inherit it: of a receiver that is a Go slice or map, which has no
     * such method. Null for any other function.
     */
    fun iterableOfIterator(f: IrSimpleFunction): IrClass? {
        if (f.name.asString() != "iterator" || (f.parent as? IrClass)?.kotlinFqName?.asString()?.startsWith("kotlin.collections.") != true) return null
        // P-499: `MutableList.iterator()` is declared with a Go form of its own (a cursor that can remove)
        if (!f.isFakeOverride && f.annotations.isNotEmpty()) return null
        (f.parent as IrClass).let { c -> if (ownerIs(c, "kotlin.collections.Iterable")) return c }
        return f.overriddenSymbols.firstNotNullOfOrNull { iterableOfIterator(it.owner) }
    }

    /**
     * P-209: the Go method of [f], a fake override of `Iterable.iterator` or `Iterator.hasNext` / `next` that no class of the program implements on the way
     * (`squares.iterator()` of `interface Squares : Iterable<Sq>`, whose Go interface embeds `rt.Iterable`): the method of the rt interface. Null for anything else.
     */
    fun inheritedIteratorName(f: IrSimpleFunction): String? =
        if (!f.isFakeOverride) null else f.overriddenSymbols.firstNotNullOfOrNull { o -> libraryIteratorName(o.owner) ?: inheritedIteratorName(o.owner) }

    /** True for an override of the getter of `kotlin.Throwable.message` or `cause` (S4-01): the Go method `Message()` / `Cause()` of `rt.Throwable`. */
    fun overridesThrowable(f: IrSimpleFunction): Boolean =
        f.correspondingPropertySymbol?.owner?.name?.asString().let { it == "message" || it == "cause" } &&
            f.overriddenSymbols.any { o -> ownerIs(o.owner.parent, "kotlin.Throwable") || overridesThrowable(o.owner) }

    /** The Go name of a member of a user class that overrides a member of `kotlin.Any`; null for any other function. */
    fun anyGoName(f: IrSimpleFunction): String? = if (overridesAny(f)) ANY_NAMES[f.name.asString()] else null

    /** True when [f] is `kotlin.Any`'s own member, which a class of the user's code inherits (a call of it is S3-12). */
    fun isAnyMember(f: IrSimpleFunction): Boolean = ownerIs(f.parent, "kotlin.Any")

    /** P-811: true when [f] is the `equals`, `hashCode` or `toString` that `kotlin.Comparable` has from `Any`: a `Comparable<T>` is Go's `any` too. */
    fun isAnyMemberOfComparable(f: IrSimpleFunction): Boolean = ownerIs(f.parent, "kotlin.Comparable") && overridesAny(f)

    /** True when [f] is a library member that the codegen knows: an `Any` override, the `Comparable` one, or `message` / `cause` of `Throwable`. */
    fun overridesKnown(f: IrSimpleFunction): Boolean = overridesAny(f) || overridesComparable(f) || overridesThrowable(f) || overridesIterator(f) || overridesCloseable(f) || overridesComparator(f)

    private fun ownerIs(parent: Any?, fqName: String): Boolean = (parent as? IrClass)?.kotlinFqName?.asString() == fqName
}
