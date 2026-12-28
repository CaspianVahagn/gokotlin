package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.TypeMapper
import gokotlin.backend.VariantDemand
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeAlias
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.expressions.IrDeclarationReference
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.typeOrNull
import org.jetbrains.kotlin.ir.visitors.IrTypeVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid

/**
 * P-784: finds the generic interfaces of the program that nothing uses as a type ([GoktContext.unusedInterfaces]). `class Log : Hooks<Unit>` has to be a Go `Hooks[struct{}]` only where a `Log`
 * becomes a `Hooks<Unit>`; when that cannot happen, its `override fun named(fs: Array<() -> Unit>)` keeps the `[]func()` that Kotlin's type says ([gokotlin.backend.codegen.UnitMembers]), so an
 * array that exists can be given to it and passed on.
 *
 * An interface counts as used, which is always right, unless all of this is known:
 * - it is declared in a file of a program with a `main` ([GoktContext.programFiles]): a library or an exported package may be used by code that is not here;
 * - its type is nowhere in the IR but in the supertypes of classes ([IrTypeVisitorVoid] visits every type, the inferred ones too), and no call or reference names a member of it. The receiver
 *   parameters of members do not count: only a body reads them;
 * - it has no member with a body and no default value for a parameter with functions that return a type parameter: both run with the interface as the receiver;
 * - it does not redeclare a member of another interface with `Unit` for the type parameter, which gives the Go interface that member twice;
 * - each interface below it is unused as well, and each class below it is final without a subclass (an enum whose entries have bodies is not), neither an anonymous object nor one that delegates (`by`).
 *
 * It is the first pass, because inlining and smart casts hide uses. The decision is one for each interface and compile: main and test sources, every class below it, a dev and a `--prod` build. With
 * `@file:GoBuild` files what one selection uses counts in all ([VariantDemand.usedInterfaces]).
 */
class InterfaceUses : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val files = module.files.filter { it.fileEntry.name in ctx.programFiles }
        if (files.isEmpty()) return
        val scan = Scan()
        for (f in files) { scan.file = f; f.acceptChildrenVoid(scan) }
        val interfaces = scan.classes.filter { it.kind == ClassKind.INTERFACE }
        val superclasses = scan.classes.flatMapTo(HashSet()) { c -> c.superTypes.mapNotNull(::classOf).filter { it.kind != ClassKind.INTERFACE } }
        for (c in scan.classes) if (if (c.kind == ClassKind.INTERFACE) runs(c) else TypeMapper.isOpenClass(c) || c in superclasses || c.name.isSpecial || c.declarations.any(::delegates)) scan.used += c
        interfaces.filterTo(scan.used) { VariantDemand.name(it) in ctx.variantDemand?.usedInterfaces.orEmpty() }
        // what is used is used as each of its supertypes
        val todo = ArrayDeque(scan.used)
        while (todo.isNotEmpty()) for (s in todo.removeFirst().superTypes.mapNotNull(::classOf)) if (scan.used.add(s)) todo += s
        ctx.unusedInterfaces += interfaces.filter { it.typeParameters.isNotEmpty() && it !in scan.used }
        ctx.usedInterfaces += interfaces.filter { it in scan.used }.map(VariantDemand::name)
        ctx.interfaceUses.putAll(scan.places)
    }

    private fun classOf(t: IrType): IrClass? = t.classOrNull?.takeIf { it.isBound }?.owner

    private fun members(c: IrClass): List<IrSimpleFunction> = c.declarations.flatMap { d -> if (d is IrProperty) listOfNotNull(d.getter, d.setter) else listOfNotNull(d as? IrSimpleFunction) }.filter { !it.isFakeOverride }

    private fun runs(c: IrClass): Boolean = members(c).any { f -> f.modality != Modality.ABSTRACT || f.parameters.any { it.defaultValue != null && TypeMapper.hasFunctionOfTypeParam(it.type) } || fills(f) }

    private fun fills(f: IrSimpleFunction): Boolean = f.overriddenSymbols.any { o -> types(o.owner).zip(types(f)).any { (d, a) -> TypeMapper.hasFunctionOfTypeParam(d) && !TypeMapper.hasFunctionOfTypeParam(a) } }

    private fun types(f: IrSimpleFunction): List<IrType> = f.parameters.map { it.type } + f.returnType

    private fun delegates(d: org.jetbrains.kotlin.ir.declarations.IrDeclaration): Boolean = d.origin == IrDeclarationOrigin.DELEGATE || d.origin == IrDeclarationOrigin.DELEGATED_MEMBER

    private class Scan : IrTypeVisitorVoid() {
        lateinit var file: IrFile
        val classes = ArrayList<IrClass>()

        /** The interfaces that are a type somewhere. */
        val used = HashSet<IrClass>()

        /** The first use of each interface, for a message. Lookups only. */
        val places = HashMap<IrClass, String>()

        override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

        override fun visitType(container: IrElement, type: IrType) { type.classOrNull?.takeIf { it.isBound }?.owner?.let { use(it, container) } }

        private fun use(c: IrClass, at: IrElement) {
            if (c.kind == ClassKind.INTERFACE && used.add(c) && at.startOffset >= 0) places[c] = "${file.fileEntry.name.substringAfterLast('/')}:${file.fileEntry.getLineNumber(at.startOffset) + 1}"
        }

        /** The supertypes of a class are no use, their type arguments are. */
        override fun visitClass(declaration: IrClass) {
            classes += declaration
            for (s in declaration.superTypes) for (a in (s as? IrSimpleType)?.arguments.orEmpty()) a.typeOrNull?.let { visitTypeRecursively(declaration, it) }
            visitElement(declaration)
        }

        /** What is written with the alias has the type that it stands for. */
        override fun visitTypeAlias(declaration: IrTypeAlias) {}

        override fun visitValueParameter(declaration: IrValueParameter) { if (declaration.kind != IrParameterKind.DispatchReceiver) super.visitValueParameter(declaration) }

        override fun visitMemberAccess(expression: IrMemberAccessExpression<*>) {
            reference(expression)
            super.visitMemberAccess(expression)
        }

        private fun reference(e: IrDeclarationReference) { if (e.symbol.isBound) ((e.symbol.owner as? org.jetbrains.kotlin.ir.declarations.IrDeclaration)?.parent as? IrClass)?.let { use(it, e) } }
    }
}
