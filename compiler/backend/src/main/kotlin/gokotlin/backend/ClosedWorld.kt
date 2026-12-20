package gokotlin.backend

import gokotlin.backend.codegen.AnonymousObjects
import gokotlin.goast.BasicLit
import gokotlin.goast.Binary
import gokotlin.goast.Call
import gokotlin.goast.CompositeLit
import gokotlin.goast.Conversion
import gokotlin.goast.FuncLit
import gokotlin.goast.GoExpr
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.Index
import gokotlin.goast.KeyValue
import gokotlin.goast.Paren
import gokotlin.goast.Selector
import gokotlin.goast.Slice
import gokotlin.goast.Star
import gokotlin.goast.TypeAssert
import gokotlin.goast.TypeExpr
import gokotlin.goast.Unary
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-401 (ADR-0057, kind (b)): the closed world of a `gokt build --prod` compile. Computed once per compile from the lowered IR of the program's files (main sources, and
 * the tests and fixtures of a test build: they are files of the same compile), never from a cache or a source scan.
 *
 * Every Kotlin interface and open / abstract / sealed class is a Go interface (ADR-0002). For each such class `C` of the program the closed world knows its
 * implementations: every class below `C` that can have instances (a concrete class, an object, a companion, an enum class or entry, an anonymous object, a value
 * class), plus the func type of a `fun interface` that a lambda is SAM-converted to (it is a value of the interface and of its superinterfaces). An abstract
 * class, a sealed class and an interface have no instances of their own. When `C` has exactly one implementation `K` and `K` can be named as a Go type
 * ([Verdict.Closed]), a call on a receiver of static type `C` may be a call on `*K` ([gokotlin.backend.codegen.ClassCodegen]).
 *
 * Never closed ([Verdict.Open], with the reason), the type keeps every interface call:
 * 1. a Go type or Go interface of a binding stub: it is not declared in the compile's files, so it is never a candidate;
 * 2. (dropped, owner 2026-12-20, Q1030) a Go interface among the supertypes keeps nothing open: a value of a Kotlin interface carries its marker method, so only a
 *    class of the program (or hand-written Go of the module, the one stated hazard Q990) is one, whatever Go interface it also is;
 * 3. / 4. an export build (`gokt export`, `--export-check`) and library mode (P-198d) make no closed world at all (the driver);
 * 5. a generic class or interface;
 * 6. a type of a library: declared in a library header or a library file of the compile ([libraryFiles]), never a candidate (owner decision 2 of P-401).
 * Besides: a subtype of `Throwable` (the rt exceptions and `GoError` take part in its values); an inner class; a class declared in, or implemented in, a file with
 * `@file:GoBuild` ([constrainedFiles]: each selection of the build sees other implementations, ADR-0042).
 *
 * [Verdict.Closed] needs a nameable `K`: a final, non-generic, non-inner, non-value class or a non-companion object, declared at the top of a main source (not a test
 * source, not a fixture: a call in main code must not name a type of a `_test.go` file), not anonymous. `C` with one implementation that is none of those
 * is [Verdict.Open] too (no direct call: the implementation has no Go type to assert to).
 *
 * The emission rules (the package of `K`, the arguments, the nil receiver) are those of [gokotlin.backend.codegen.ClassCodegen.call]; the sites that took or missed
 * the direct call are counted in [stats].
 */
class ClosedWorld private constructor(private val verdicts: Map<IrClass, Verdict>, private val order: List<IrClass>, val selection: Boolean) {
    /** What the closed world decided for a class of the program. */
    sealed interface Verdict {
        /** Calls on the class may be direct calls on [implementation]. */
        class Closed(val implementation: IrClass) : Verdict
        /** The class keeps its interface calls, for [reason]. */
        class Open(val reason: Reason) : Verdict
    }

    /** Why a class of the program keeps its interface calls ([Verdict.Open]). */
    enum class Reason(val text: String) {
        GENERIC("generic"),
        THROWABLE("a subtype of Throwable"),
        INNER("an inner class"),
        CONSTRAINED("declared or implemented in a @file:GoBuild file"),
        NO_IMPLEMENTATION("no implementation in the program"),
        SEVERAL_IMPLEMENTATIONS("several implementations"),
        SAM_CONVERSION("a lambda is SAM-converted to it or to a fun interface below it"),
        NOT_NAMEABLE("its one implementation has no Go type a call can assert to"),
    }

    /** The decision for [c]; null for a class that is no Go interface of the program (a final class, a class of a library or of a binding stub). */
    fun verdict(c: IrClass): Verdict? = verdicts[c]

    /** The one implementation of [c] that a call on a receiver of static type [c] may call directly, or null. */
    fun implementation(c: IrClass): IrClass? = (verdicts[c] as? Verdict.Closed)?.implementation

    /** The closed classes in file order (deterministic: the order of the files and of their declarations). */
    val closed: List<IrClass> get() = order.filter { verdicts[it] is Verdict.Closed }

    /** Why a call on a closed class stayed an interface call. */
    enum class Skip(val text: String) {
        IMPORT_EDGE("the implementation is in a third package (a new import could close a cycle)"),
        ARGUMENTS("an argument is evaluated with an effect or a possible panic before the call (the nil receiver must panic after them)"),
        GO_METHOD("the member is a Go method of a binding stub"),
        GROUP_SELECTION("an unexported implementation of another package in a compile of several @GoBuild selections"),
    }

    /** The call sites that became direct calls, and those that a closed class did not make direct, by [Skip]. Sites are counted once (a file may be generated twice, P-245). */
    class Stats {
        private val directSites: MutableSet<IrCall> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
        private val skippedSites = java.util.IdentityHashMap<IrCall, Skip>() // lookups and counts only

        val direct: Int get() = directSites.size
        fun skipped(reason: Skip): Int = skippedSites.values.count { it == reason }

        internal fun direct(c: IrCall) { directSites += c; skippedSites.remove(c) }
        internal fun skip(c: IrCall, reason: Skip) { if (c !in directSites) skippedSites[c] = reason }

        /** One line for `GOKT_VERBOSE=1`: `N direct calls; M stay interface calls (k: reason, ...)`. */
        fun summary(): String {
            val skips = Skip.entries.mapNotNull { r -> skipped(r).takeIf { it > 0 }?.let { "$it ${r.name.lowercase().replace('_', ' ')}" } }
            return "$direct direct call" + (if (direct == 1) "" else "s") + if (skips.isEmpty()) "" else "; skipped: " + skips.joinToString(", ")
        }

        operator fun plus(o: Stats): Stats = Stats().also { s -> s.directSites += directSites; s.directSites += o.directSites; s.skippedSites.putAll(skippedSites); s.skippedSites.putAll(o.skippedSites) }
    }

    val stats = Stats()

    /** P-401: the exported alias of each unexported implementation, by class (assigned by [assignAliases]); the ones a call of another package used are [usedAliases]. */
    private val aliases = HashMap<IrClass, String>() // lookups only
    val usedAliases = LinkedHashSet<IrClass>()

    /**
     * Gives every closed implementation with an unexported Go name [goName] an exported alias name that no package-level name of the build takes ([taken]):
     * `blockReaderImpl` -> `BlockReaderImpl_`. Assigned for all of them in file order before any file is generated, so the name does not depend on which call
     * needed it first. The alias is declared (`type BlockReaderImpl_ = blockReaderImpl`) only when a call of another package names it ([usedAliases]).
     */
    fun assignAliases(goName: (IrClass) -> String?, taken: Set<String>) {
        val assigned = HashSet<String>()
        for (c in closed) {
            val k = implementation(c) ?: continue
            if (k in aliases) continue
            val name = goName(k) ?: continue
            if (name.firstOrNull()?.isLowerCase() != true) continue
            var alias = name.replaceFirstChar { it.uppercaseChar() } + "_"
            while (alias in taken || alias in assigned) alias += "_"
            assigned += alias
            aliases[k] = alias
        }
    }

    /** The exported alias of the unexported implementation [k], or null when it has none. */
    fun alias(k: IrClass): String? = aliases[k]

    companion object {
        /**
         * The closed world of [files] (the lowered IR of one compile). [libraryFiles]: files of libraries compiled with the program (`fileEntry.name`), whose types
         * are never closed (rule 6). [testFiles] / [fixtureFiles]: implementations declared there are counted but never called directly from main code.
         * [constrainedFiles]: the files with `@file:GoBuild` of the build (all selections). [selection]: this compile is one of several selections (no exported aliases).
         */
        fun compute(
            files: List<IrFile>, libraryFiles: Set<String> = emptySet(), testFiles: Set<String> = emptySet(), fixtureFiles: Set<String> = emptySet(),
            constrainedFiles: Set<String> = emptySet(), selection: Boolean = false,
        ): ClosedWorld {
            val classes = ArrayList<IrClass>()
            val samTargets = LinkedHashSet<IrClass>()
            val program = files.filter { it.fileEntry.name !in libraryFiles }
            // a file with a `@Test` function is a test file although nobody said so (as IrToGo decides it)
            val tests = testFiles + program.filter { f -> f.declarations.any { it.origin == GoktOrigins.TEST_ENTRY || it.origin == GoktOrigins.TEST_IGNORED } }.map { it.fileEntry.name }
            for (f in program) f.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { element.acceptChildrenVoid(this) }
                override fun visitClass(declaration: IrClass) { classes += declaration; super.visitClass(declaration) }
                override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                    if (expression.operator == IrTypeOperator.SAM_CONVERSION) classOf(expression.typeOperand)?.let { samTargets += it }
                    super.visitTypeOperator(expression)
                }
            })
            val programClasses: Set<IrClass> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrClass, Boolean>()).apply { addAll(classes) }
            // every class with instances, under each of its supertypes (itself included)
            val implementations = HashMap<IrClass, MutableList<IrClass>>() // lookups only; the lists keep file order
            val constrainedBelow = HashSet<IrClass>() // lookups only: supertypes of an implementation in a @GoBuild file
            for (c in classes) {
                if (!hasInstances(c)) continue
                val constrained = c.fileOrNull?.fileEntry?.name in constrainedFiles
                for (s in supertypes(c, includeSelf = true)) {
                    implementations.getOrPut(s) { ArrayList() } += c
                    if (constrained) constrainedBelow += s
                }
            }
            val samBelow = HashSet<IrClass>() // lookups only
            for (f in samTargets) samBelow += supertypes(f, includeSelf = true)
            val verdicts = HashMap<IrClass, Verdict>()
            val order = ArrayList<IrClass>()
            for (c in classes) {
                if (!isGoInterface(c)) continue
                order += c
                verdicts[c] = decide(c, implementations[c].orEmpty(), c in samBelow, c in constrainedBelow || c.fileOrNull?.fileEntry?.name in constrainedFiles, programClasses, tests, fixtureFiles, constrainedFiles)
            }
            return ClosedWorld(verdicts, order, selection)
        }

        private fun decide(
            c: IrClass, impls: List<IrClass>, sam: Boolean, constrained: Boolean, program: Set<IrClass>, testFiles: Set<String>, fixtureFiles: Set<String>, constrainedFiles: Set<String>,
        ): Verdict {
            fun open(r: Reason) = Verdict.Open(r)
            if (c.typeParameters.isNotEmpty()) return open(Reason.GENERIC)
            if (c.isInner) return open(Reason.INNER)
            val supers = supertypes(c, includeSelf = false)
            if (supers.any { it.kotlinFqName.asString() == "kotlin.Throwable" || TypeMapper.exceptionName(it) != null }) return open(Reason.THROWABLE)
            if (constrained) return open(Reason.CONSTRAINED)
            if (sam) return open(Reason.SAM_CONVERSION)
            val k = when (impls.size) {
                0 -> return open(Reason.NO_IMPLEMENTATION)
                1 -> impls[0]
                else -> return open(Reason.SEVERAL_IMPLEMENTATIONS)
            }
            if (k !in program || !nameable(k, testFiles, fixtureFiles, constrainedFiles)) return open(Reason.NOT_NAMEABLE)
            return Verdict.Closed(k)
        }

        /** A Go interface of the program (ADR-0002): a Kotlin interface, or an open / abstract / sealed class. */
        private fun isGoInterface(c: IrClass): Boolean = c.kind == ClassKind.INTERFACE || TypeMapper.isOpenClass(c)

        /** A class whose instances can be values of its supertypes (the interfaces have none of their own, nor do abstract and sealed classes). */
        private fun hasInstances(c: IrClass): Boolean = when (c.kind) {
            ClassKind.INTERFACE, ClassKind.ANNOTATION_CLASS -> false
            ClassKind.CLASS -> c.modality != Modality.ABSTRACT && c.modality != Modality.SEALED
            ClassKind.OBJECT, ClassKind.ENUM_CLASS, ClassKind.ENUM_ENTRY -> true
        }

        /**
         * A Go type that a call of a main source can assert to: a final class (not generic, inner, value or anonymous) or an object (not a companion), declared in a
         * main source at the top of its file or nested in classes only (not local), and not in a `@file:GoBuild` file.
         */
        private fun nameable(k: IrClass, testFiles: Set<String>, fixtureFiles: Set<String>, constrainedFiles: Set<String>): Boolean {
            val ok = when (k.kind) {
                ClassKind.CLASS -> k.modality == Modality.FINAL && !k.isInner && !k.isValue && !k.isExpect
                ClassKind.OBJECT -> !k.isCompanion
                else -> false
            }
            if (!ok || k.typeParameters.isNotEmpty() || k.name.isSpecial || AnonymousObjects.isAnonymous(k)) return false
            var p = k.parent
            while (p is IrClass) { if (p.typeParameters.isNotEmpty()) return false; p = p.parent }
            if (p !is IrFile) return false
            val file = p.fileEntry.name
            return file !in testFiles && file !in fixtureFiles && file !in constrainedFiles
        }

        private fun classOf(t: IrType): IrClass? = (t as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner

        /** The supertypes of [c], transitively, in a deterministic order ([includeSelf]: [c] first). */
        internal fun supertypes(c: IrClass, includeSelf: Boolean): List<IrClass> {
            val seen = LinkedHashSet<IrClass>()
            fun walk(x: IrClass) { for (t in x.superTypes) classOf(t)?.let { if (seen.add(it)) walk(it) } }
            if (includeSelf) seen += c
            walk(c)
            return seen.toList()
        }

        /**
         * True when evaluating the Go argument [e] has no effect and cannot panic other than as a nil dereference: then it does not matter when the receiver of a
         * direct call (`x.(*K)`, whose order against the calls of the arguments Go leaves open) is checked, where the interface call checked it after the arguments
         * (a nil receiver is the same NullPointerException either way). A call, a receive, an index or slice (bounds), a type assertion, `/`, `%`, shifts and `==` / `!=` (an
         * interface compare of an uncomparable type panics) are not inert; nor is a conversion to an array or a pointer (a slice that is too short panics).
         */
        fun inert(e: GoExpr): Boolean = when (e) {
            is Ident, is BasicLit, is TypeExpr, is FuncLit -> true
            is Selector -> inert(e.x)
            is Paren -> inert(e.x)
            is Star -> inert(e.x)
            is Unary -> e.op != "<-" && inert(e.x)
            is Binary -> e.op !in PANICKY_BINARY && inert(e.l) && inert(e.r)
            is Conversion -> e.type !is GoType.Pointer && e.type !is GoType.Array && inert(e.x)
            is CompositeLit -> e.elts.all(::inert)
            is KeyValue -> inert(e.key) && inert(e.value)
            is Call, is Index, is Slice, is TypeAssert -> false
        }

        private val PANICKY_BINARY = setOf("/", "%", "<<", ">>", "==", "!=")
    }
}
