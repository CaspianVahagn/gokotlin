package gokotlin.backend.codegen

import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.impl.makeTypeProjection
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * P-696 (ADR-0003, addendum P-662): the members whose Go signature has `struct{}` where Kotlin has no result, because a class or interface fills in `Unit` for a type
 * parameter: `Exec() struct{}` of `class C : Cmd<Unit>`, whose `Cmd[struct{}]` asks for it, and `On(f func() struct{})` of `override fun on(f: () -> Unit)` for `fun on(f: () -> T)`.
 *
 * Go has one method of a name per type, so all declarations that override one another are one group (also through a fake override: a member that `C : B(), Cmd<Unit>`
 * inherits from `B` implements `Cmd`). A group with a result that is a type parameter in one declaration and `Unit` in another gives each `Unit` one the result `struct{}`
 * ([results]); calls of them stay the same, Go drops a result that nobody reads. A function type with a type parameter as its result gets
 * [TypeMapper.unitResult] in the types of the overrides, which is rewritten in the IR here, so it has to run before any signature is made. The arrays, lists
 * and other values with such functions (P-784, P-789) have their types from the lowerings on, where the types of what is read from them follow.
 *
 * An override whose interface is never used as a type ([gokotlin.backend.lower.InterfaceUses]) keeps Kotlin's types for the functions in an array, a list or another type: `[]func()`.
 */
class UnitMembers private constructor(val results: List<IrSimpleFunction>, /** The parameters whose type is rewritten. */ val parameters: List<IrValueParameter>) {
    companion object {
        /** Rewrites the types that are [wanted]: all of them before code generation, those that hold functions for [gokotlin.backend.lower.ArrayVariables]. A type that has its result already stays. */
        fun apply(files: Collection<IrFile>, /** The interfaces that are never used as a type. */ unused: Set<IrClass>, wanted: (IrType) -> Boolean = { true }): UnitMembers {
            val members = ArrayList<IrSimpleFunction>()
            for (file in files) file.acceptVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitClass(declaration: IrClass) {
                    for (d in declaration.declarations) {
                        if (d is IrSimpleFunction) members += d
                        if (d is org.jetbrains.kotlin.ir.declarations.IrProperty) members += listOfNotNull(d.getter, d.setter)
                    }
                    super.visitClass(declaration)
                }
            })
            // the groups: union-find over the override edges, in the order of the files
            val parent = java.util.IdentityHashMap<IrSimpleFunction, IrSimpleFunction>()
            fun find(f: IrSimpleFunction): IrSimpleFunction {
                var at = f
                while (true) at = parent[at]?.takeIf { it !== at } ?: return at
            }
            val all = LinkedHashSet<IrSimpleFunction>()
            fun add(f: IrSimpleFunction) {
                if (!all.add(f)) return
                for (o in f.overriddenSymbols) {
                    add(o.owner)
                    val a = find(f)
                    val b = find(o.owner)
                    if (a !== b) parent[a] = b
                }
            }
            for (m in members) if (m.overriddenSymbols.isNotEmpty()) add(m)

            val generic = all.filter { isResultParameter(it.returnType) }.mapTo(HashSet(), ::find)
            val results = all.filter { it.returnType.isUnit() && find(it) in generic }

            // the function types: each override against every declaration that it overrides, computed before any type changes
            val changes = ArrayList<() -> Unit>()
            val parameters = ArrayList<IrValueParameter>()
            for (m in all) {
                val declared = overridden(m)
                if (declared.isEmpty()) continue
                for ((i, p) in m.parameters.withIndex()) {
                    val type = declared.fold(p.type) { t, d -> d.parameters.getOrNull(i)?.type?.let { marked(it, t, inside(m, d, unused)) } ?: t }
                    if (type === p.type || !wanted(type)) continue
                    parameters += p
                    changes += { p.type = type }
                    val element = p.varargElementType ?: continue
                    val of = declared.fold(element) { t, d -> d.parameters.getOrNull(i)?.varargElementType?.takeIf { inside(m, d, unused) }?.let { marked(it, t, true) } ?: t }
                    if (of !== element) changes += { p.varargElementType = of }
                }
                val result = declared.fold(m.returnType) { t, d -> marked(d.returnType, t, inside(m, d, unused)) }
                if (result !== m.returnType && wanted(result)) {
                    changes += { m.returnType = result }
                    // the field of `override val f: () -> Unit` is what its getter returns
                    val property = m.correspondingPropertySymbol?.owner?.takeIf { it.getter === m }
                    property?.backingField?.let { field -> changes += { field.type = result } }
                    // and what the setter of a `var` that overrides a `val` stores into it
                    property?.setter?.takeIf { it.overriddenSymbols.isEmpty() && it.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && property.backingField != null }
                        ?.parameters?.lastOrNull()?.let { value -> changes += { value.type = result } }
                }
            }
            changes.forEach { it() }
            return UnitMembers(results, parameters)
        }

        /** True when the functions inside the types of [m] have the result that [d], which it overrides, asks for. Between interfaces they always have: Go's `interface` holds the members of both. */
        private fun inside(m: IrSimpleFunction, d: IrSimpleFunction, unused: Set<IrClass>): Boolean = d.parent !in unused || (m.parent as? IrClass)?.kind == ClassKind.INTERFACE

        private fun overridden(f: IrSimpleFunction): List<IrSimpleFunction> {
            val seen = LinkedHashSet<IrSimpleFunction>()
            fun walk(g: IrSimpleFunction) { for (o in g.overriddenSymbols) if (seen.add(o.owner)) walk(o.owner) }
            walk(f)
            return seen.toList()
        }

        private fun isResultParameter(type: IrType): Boolean = TypeMapper.isTypeParam(type) && !type.isMarkedNullable()

        /** [actual] with [TypeMapper.unitResult] for each `Unit` result of a function type where [declared] has a type parameter; [actual] itself when there is none. Not [inside]: only of a function type itself. */
        private fun marked(declared: IrType, actual: IrType, inside: Boolean): IrType {
            val d = declared as? IrSimpleType ?: return actual
            val a = actual as? IrSimpleType ?: return actual
            if (d.arguments.size != a.arguments.size || a.arguments.isEmpty()) return actual
            val result = if (FuncTypes.isFunctionType(a) && FuncTypes.isFunctionType(d)) a.arguments.lastIndex else -1
            var changed = false
            val args = a.arguments.mapIndexed { i, x ->
                val at = (x as? IrTypeProjection)?.type ?: return@mapIndexed x
                val dt = (d.arguments[i] as? IrTypeProjection)?.type ?: return@mapIndexed x
                val t = if (i == result && at.isUnit() && isResultParameter(dt)) TypeMapper.unitResult else if (inside) marked(dt, at, true) else at
                if (t === at) x else makeTypeProjection(t, x.variance).also { changed = true }
            }
            return if (changed) IrSimpleTypeImpl(a.classifier, a.nullability, args, a.annotations) else actual
        }
    }
}
