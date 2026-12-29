package gokotlin.backend

import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.kotlinFqName

/**
 * P-483 (Q584): what the files of a later selection of a program with `@file:GoBuild` files need from the files that an earlier selection writes: the key
 * struct of a data class, the erased interface of a generic class, the helper of a default argument (P-230). Collected by a compile of each later
 * selection that writes nothing; names, because every compile has its own IR.
 */
class VariantDemand {
    val keyClasses: MutableSet<String> = java.util.TreeSet()
    val erasedClasses: MutableSet<String> = java.util.TreeSet()
    val defaults: MutableSet<String> = java.util.TreeSet()

    /** P-507: the functions ([function]) that may write to their `vararg` array or keep it: a call `f(*xs)` in a file that every selection has copies the array. */
    val varargWrites: MutableSet<String> = java.util.TreeSet()

    /** P-654: the classes whose lazy companion a file of another Go package starts ([gokotlin.backend.codegen.GoNaming.companionStart]). */
    val companionStarts: MutableSet<String> = java.util.TreeSet()

    /** P-693: what the `toString`, `equals`, `hashCode` and `compareTo` of the classes do ([gokotlin.backend.lower.MemberEffects.records]): a class of one selection may stand behind a type of every other. */
    val memberEffects: MutableSet<String> = java.util.TreeSet()

    /** P-712: the classes whose `equals` does something for null, or is true for it, and their supertypes ([gokotlin.backend.lower.NullEqualsLowering]). */
    val nullEquals: MutableSet<String> = java.util.TreeSet()

    /** P-710: the functions that catch an exception of an `emit` that they run ([gokotlin.backend.lower.CheckedEmitLowering]). */
    val catchingFunctions: MutableSet<String> = java.util.TreeSet()

    /** P-784: the interfaces that are used as a type ([gokotlin.backend.lower.InterfaceUses]): the signature of an override in a file that every selection has depends on it. */
    val usedInterfaces: MutableSet<String> = java.util.TreeSet()

    /** P-826: the private functions ([function]) that an inlined body in a file of another Go package calls ([gokotlin.backend.lower.InlineAccessLowering]). */
    val inlineAccess: MutableSet<String> = java.util.TreeSet()

    val isEmpty: Boolean get() = inlineAccess.isEmpty() && usedInterfaces.isEmpty() && keyClasses.isEmpty() && erasedClasses.isEmpty() && defaults.isEmpty() && varargWrites.isEmpty() && companionStarts.isEmpty() && memberEffects.isEmpty() && nullEquals.isEmpty() && catchingFunctions.isEmpty()

    companion object {
        fun name(c: IrClass): String = c.kotlinFqName.asString()

        /** The parameter [i] of [f], told apart from the overloads of [f] by the parameter types. */
        fun default(f: IrFunction, i: Int): String = function(f) + "#" + i

        /** The name of [f] and its parameter types, which tell its overloads apart. */
        fun function(f: IrFunction): String = f.kotlinFqName.asString() + f.parameters.joinToString(",", "(", ")") { it.type.classFqName?.asString() ?: "?" }

        /** The declarations of [files] and of their classes. */
        fun declarations(files: List<IrFile>): Sequence<IrDeclaration> = files.asSequence().flatMap { f -> f.declarations.toList().asSequence() }.flatMap(::nested)

        private fun nested(d: IrDeclaration): Sequence<IrDeclaration> =
            if (d is IrClass) sequenceOf<IrDeclaration>(d) + d.declarations.toList().asSequence().flatMap(::nested) else sequenceOf(d)
    }
}
