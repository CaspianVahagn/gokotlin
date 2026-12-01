package gokotlin.backend.codegen

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.util.kotlinFqName

/**
 * The members of library classes that a class of the user's code may override, and their Go methods (S3-12 for `kotlin.Any`, S3-11 for
 * `kotlin.Comparable`). Nothing else from the library is overridden: a Kotlin `toString` is `String()` (`fmt.Stringer`), `hashCode` is
 * `HashCode()`, `equals` is `Equals(any) bool` (the method of [gokotlin.rt.Equaler]), `compareTo` is `CompareTo(T) int`.
 */
object StdlibMembers {
    private val ANY_NAMES = mapOf("toString" to "String", "hashCode" to "HashCode", "equals" to "Equals")

    /** True for `f` or an override of it that is a member of `kotlin.Any` (`toString`, `hashCode`, `equals`), directly or through a superclass. */
    fun overridesAny(f: IrSimpleFunction): Boolean = f.name.asString() in ANY_NAMES && f.overriddenSymbols.any { o -> ownerIs(o.owner.parent, "kotlin.Any") || overridesAny(o.owner) }

    /** True for an override of `kotlin.Comparable.compareTo`, directly or through a superclass. */
    fun overridesComparable(f: IrSimpleFunction): Boolean = f.name.asString() == "compareTo" && f.overriddenSymbols.any { o -> ownerIs(o.owner.parent, "kotlin.Comparable") || overridesComparable(o.owner) }

    /** True for an override of the getter of `kotlin.Throwable.message` or `cause` (S4-01): the Go method `Message()` / `Cause()` of `rt.Throwable`. */
    fun overridesThrowable(f: IrSimpleFunction): Boolean =
        f.correspondingPropertySymbol?.owner?.name?.asString().let { it == "message" || it == "cause" } &&
            f.overriddenSymbols.any { o -> ownerIs(o.owner.parent, "kotlin.Throwable") || overridesThrowable(o.owner) }

    /** The Go name of a member of a user class that overrides a member of `kotlin.Any`; null for any other function. */
    fun anyGoName(f: IrSimpleFunction): String? = if (overridesAny(f)) ANY_NAMES[f.name.asString()] else null

    /** True when [f] is `kotlin.Any`'s own member, which a class of the user's code inherits (a call of it is S3-12). */
    fun isAnyMember(f: IrSimpleFunction): Boolean = ownerIs(f.parent, "kotlin.Any")

    /** True when [f] is a library member that the codegen knows: an `Any` override, the `Comparable` one, or `message` / `cause` of `Throwable`. */
    fun overridesKnown(f: IrSimpleFunction): Boolean = overridesAny(f) || overridesComparable(f) || overridesThrowable(f)

    private fun ownerIs(parent: Any?, fqName: String): Boolean = (parent as? IrClass)?.kotlinFqName?.asString() == fqName
}
