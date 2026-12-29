package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.util.primaryConstructor
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/**
 * Data classes as keys of a `Map` / `Set` (P-18, Q11, ADR-0024). A Go map compares its keys with `==`, a class is a pointer (identity), so a data class
 * key is stored as its *key struct*, the value struct of the fields of its primary constructor (`PKey{X: 1, Y: 2}`), which Go compares by value:
 *
 * ```go
 * m := map[PKey]string{NewP(1, 2).AsKey(): "a"}   // a Kotlin `Map<P, String>`
 * m[p.AsKey()]                                    // m[p]
 * for k := range m { k := k.AsValue() ... }       // for (k in m.keys): a data class instance again
 * ```
 *
 * Only a data class whose equality Go's `==` reproduces is a key: [problem] says why another is not. This object is pure IR analysis (no Go names), so
 * the scan that runs before the naming can use it.
 */
object MapKeys {
    private const val COLLECTIONS = "kotlin.collections."
    private val SETS = setOf("Set", "MutableSet")
    private val MAPS = setOf("Map", "MutableMap")

    /** The method of a data class that makes its key (`p.AsKey()`) and the method of the key that makes the instance again (`k.AsValue()`). */
    const val TO_KEY = "AsKey"
    const val FROM_KEY = "AsValue"

    /** The key type argument of a non-null `Set` / `MutableSet` / `Map` / `MutableMap`, or null for any other type. */
    fun keyArgument(type: IrType): IrType? {
        if (type !is IrSimpleType || type.isMarkedNullable()) return null
        val fq = type.classFqName?.asString() ?: return null
        if (!fq.startsWith(COLLECTIONS)) return null
        val name = fq.removePrefix(COLLECTIONS)
        if (name !in SETS && name !in MAPS) return null
        return (type.arguments.firstOrNull() as? IrTypeProjection)?.type
    }

    /** The data class that is the key of the (non-null) `Set` / `Map` type [collection], when it can be one ([problem] is null), else null. */
    fun keyClass(collection: IrType): IrClass? = keyArgument(collection)?.let(::dataKey)

    /**
     * The `Pair` / `Triple` type [key] when it can be a key: non-null, every component a simple key (Int, String, Char, Boolean, enum, value class). Its key is
     * `rt.PairKey` / `rt.TripleKey`, a generic struct of the components (P-18).
     */
    fun tupleKey(key: IrType): IrSimpleType? {
        if (key !is IrSimpleType || key.isMarkedNullable()) return null
        val fq = key.classFqName?.asString()
        if (fq != "kotlin.Pair" && fq != "kotlin.Triple") return null
        return key.takeIf { k -> k.arguments.all { a -> (a as? IrTypeProjection)?.type?.let(::simpleKey) == true } }
    }

    /** True for a type whose Go value compares like Kotlin's `equals` and is no pointer: a key primitive, an enum, a value class over a key primitive. */
    private fun simpleKey(t: IrType): Boolean {
        if (t.isMarkedNullable()) return false
        if (TypeMapper.isKeyPrimitive(t)) return true
        val c = (t as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        if (c.kind == ClassKind.ENUM_CLASS) return true
        return TypeMapper.isValueKey(c)
    }

    /** The key type of the `Set` / `Map` type [collection] (nullable or not) when it is stored as a key struct (a data class or a `Pair` / `Triple`), else null. */
    fun keyedType(collection: IrType): IrType? {
        val c = if (collection.isMarkedNullable()) collection.makeNotNull() else collection
        val key = keyArgument(c) ?: return null
        return key.takeIf { dataKey(it) != null || tupleKey(it) != null }
    }

    /** The data class of the non-null type [key] when it can be a key, else null. */
    fun dataKey(key: IrType): IrClass? {
        if (key !is IrSimpleType || key.isMarkedNullable()) return null
        val c = key.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        return c.takeIf { isDataClass(it) && problem(it) == null }
    }

    private fun isDataClass(c: IrClass): Boolean = c.isData && c.kind == ClassKind.CLASS && !c.kotlinFqName.asString().startsWith("kotlin.") && !GoStub.isStubClass(c)

    /** Why the data class [c] cannot be a key, or null when it can (its key struct has the fields of the primary constructor, each a Go type that compares like Kotlin). */
    fun problem(c: IrClass): String? = problem(c, HashSet())

    private fun problem(c: IrClass, visiting: MutableSet<IrClass>): String? {
        if (!isDataClass(c)) return "it is not a data class"
        if (c.typeParameters.isNotEmpty()) return "it is generic"
        if (c.isInner) return "it is an inner class"
        if (!visiting.add(c)) return null
        val ctor = c.primaryConstructor ?: return "it has no primary constructor"
        if (c.declarations.any { it is IrSimpleFunction && !it.isFakeOverride && it.origin != IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER && (it.name.asString() == "equals" || it.name.asString() == "hashCode") }) {
            return "it declares its own equals or hashCode, which a Go map cannot call"
        }
        // the instance read back from a key is made again by the constructor: nothing may be in the body that the constructor would do or hold
        if (c.declarations.any { it is IrAnonymousInitializer || (it is IrSimpleFunction && it.origin == gokotlin.backend.GoktOrigins.INIT_BLOCK) }) return "it has an init block (the instance read back from a key is made by its constructor)"
        val params = ctor.parameters.map { it.name }.toSet()
        for (p in c.declarations.filterIsInstance<IrProperty>()) {
            if (p.isFakeOverride || p.backingField == null) continue
            if (p.name !in params) return "its property ${p.name} has state that is not a constructor property (equals ignores it, the instance read back from a key would lose it)"
        }
        for (p in c.declarations.filterIsInstance<IrProperty>()) {
            val f = p.backingField ?: continue
            if (p.isFakeOverride) continue
            fieldProblem(f.type, visiting)?.let { return "its property ${p.name} is $it" }
        }
        return null
    }

    /** Why a field of the type [t] is no part of a key, or null. */
    private fun fieldProblem(t: IrType, visiting: MutableSet<IrClass>): String? {
        if (t.isMarkedNullable()) return "nullable (a nullable field is a Go pointer, which Go compares by address)"
        val fq = (t as? IrSimpleType)?.classFqName?.asString()
        if (fq == "kotlin.Float" || fq == "kotlin.Double") return "a ${fq.removePrefix("kotlin.")} (Go's == and Kotlin's equals differ for NaN and -0.0)"
        if (TypeMapper.isKeyPrimitive(t)) return null
        val c = (t as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return "${TypeMapper.typeText(t)}, which has no value equality in Go"
        if (c.kind == ClassKind.ENUM_CLASS) return null
        if (c.isValue) return if (TypeMapper.isValueKey(c)) null else "a value class over a type that is not a key type, or with its own equals"
        if (isDataClass(c)) return problem(c, visiting)?.let { "a data class that cannot be a key: $it" }
        return "${TypeMapper.typeText(t)}, which has no value equality in Go (a List, Set, Map or another class compares by identity or structure)"
    }

    /**
     * The data classes of [files] that are the key of a `Set` / `Map` type somewhere (any expression, variable, parameter, result or field), in the order met, then [demanded]
     * (P-198d, library mode), with the data classes their key structs hold.
     */
    fun scan(files: List<IrFile>, demanded: Collection<IrClass> = emptyList()): Set<IrClass> {
        val found = LinkedHashSet<IrClass>()
        fun type(t: IrType) {
            if (t !is IrSimpleType) return
            keyClass(t)?.let { found += it }
            for (a in t.arguments) (a as? IrTypeProjection)?.let { type(it.type) }
        }
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitExpression(expression: IrExpression) { type(expression.type); super.visitExpression(expression) }
            override fun visitTypeOperator(expression: org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall) { type(expression.typeOperand); super.visitTypeOperator(expression) }
            override fun visitFunction(declaration: org.jetbrains.kotlin.ir.declarations.IrFunction) { type(declaration.returnType); super.visitFunction(declaration) }
            override fun visitValueParameter(declaration: org.jetbrains.kotlin.ir.declarations.IrValueParameter) { type(declaration.type); super.visitValueParameter(declaration) }
            override fun visitVariable(declaration: org.jetbrains.kotlin.ir.declarations.IrVariable) { type(declaration.type); super.visitVariable(declaration) }
            override fun visitField(declaration: org.jetbrains.kotlin.ir.declarations.IrField) { type(declaration.type); super.visitField(declaration) }
        }, null)
        // P-198d: a library-mode compile adds the classes that a program uses as keys (its [gokotlin.backend.LibraryDemand]), after the ones met here
        found += demanded
        // the key struct of a class has the key structs of the data classes in its fields
        val all = LinkedHashSet<IrClass>()
        fun add(c: IrClass) {
            if (!all.add(c)) return
            for (p in c.declarations.filterIsInstance<IrProperty>()) (p.backingField?.type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner?.takeIf { isDataClass(it) && problem(it) == null }?.let(::add)
        }
        found.forEach(::add)
        return all
    }

    /** The collection functions whose argument `$1` is a key (`m[k]`, `k in s`, `s.add(k)` ...): the key is converted to the key struct before it is used. */
    val KEY_OPERATIONS: Set<String> = setOf("contains", "add", "remove", "containsKey", "put", "set", "get", "getOrDefault", "getValue", "getOrZero")

    /**
     * Every other member that reaches a `Set` / `Map` of data class keys with an intrinsic must be known to work with the key struct; these are (the
     * rest is reported, never wrong Go): the key operations above, the sizes, the views and the literals.
     */
    val KNOWN_OPERATIONS: Set<String> = KEY_OPERATIONS + setOf(
        "<get-size>", "isEmpty", "clear", "<get-keys>", "<get-values>", "<get-entries>", "setOf", "mutableSetOf", "emptySet", "mapOf", "mutableMapOf", "emptyMap", "mapEntry",
        "hashSetOf", "hashMapOf", "HashSet", "HashMap",
        "withIndex", // P-821: of the view that makes the values, `rt.SetIterableBy`
    )
}
