package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.builders.declarations.IrValueParameterBuilder
import org.jetbrains.kotlin.ir.builders.declarations.buildValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildConstructor
import org.jetbrains.kotlin.ir.expressions.impl.IrDelegatingConstructorCallImpl
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationContainer
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrConstKind
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrReturnImpl
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.util.deepCopyWithSymbols
import org.jetbrains.kotlin.name.Name

/**
 * `@GoOverloads` (P-38, ADR-0030 #9): a function whose last parameters have defaults is exported with its full signature only, a Go consumer has no default arguments. The
 * annotation asks for one variant per trailing-default prefix: `fun parseUser(s: String, strict: Boolean = false, limit: Int = 10)` is `ParseUser(s, strict, limit)`, and the
 * functions `ParseUser2(s, strict)` and `ParseUser1(s)`, named after the Go name of the function and the number of Go parameters of the variant (an extension receiver counts).
 *
 * Each variant is an ordinary function that this pass adds right after the function, calling it without the arguments it leaves out: `fun parseUser1(s: String): Int = parseUser(s)`.
 * The call has the empty slots of a call that omits an argument, which [DefaultArgsLowering] (the next pass) fills with the default expressions: a variant evaluates them exactly
 * like a Kotlin call does, in the same order, with the same temporaries. The variant has the visibility of the function, copies its `@Throws` (it has the `(T, error)` wrapper
 * too) and the `@GoName` with the number appended to the name; the names go through the naming pass like any other, so a variant that meets a name of another declaration is
 * the clash of ADR-0030 #3 (an error in export mode).
 *
 * Only a public top-level function or a public method of a final class gets variants. A private or internal one is a warning (variants are exported only with the function),
 * and what cannot have them is an error: a member of an interface, an open or abstract class, an override, a generic, `suspend` or `inline` function. A constructor of a public final class gets secondary constructors (P-81).
 */
class GoOverloadsLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) {
            val seen = HashSet<IrDeclaration>()
            val at = Report(file, ctx)
            fun visit(container: IrDeclarationContainer, owner: IrClass?) {
                for (d in container.declarations.toList()) {
                    if (!seen.add(d)) continue
                    when (d) {
                        is IrClass -> visit(d, d)
                        is IrSimpleFunction -> if (hasAnnotation(d, OVERLOADS)) variants(d, container, owner, at, ctx)
                        is IrConstructor -> if (hasAnnotation(d, OVERLOADS)) constructorVariants(d, container as IrClass, at, ctx)
                        else -> {}
                    }
                }
            }
            visit(file, null)
        }
    }

    private class Report(val file: IrFile, val ctx: GoktContext) {
        fun at(d: IrDeclaration, message: String, warning: Boolean) {
            val fe = file.fileEntry
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(d.startOffset) + 1, fe.getColumnNumber(d.startOffset) + 1, message, warning))
        }
        fun error(d: IrDeclaration, message: String) = at(d, message, false)
        fun warn(d: IrDeclaration, message: String) = at(d, message, true)
    }

    private fun hasAnnotation(d: IrDeclaration, fq: String): Boolean = d.annotations.any { it.type.classFqName?.asString() == fq }

    /** Why [f] cannot have variants, or null. */
    private fun problem(f: IrSimpleFunction, owner: IrClass?): String? = when {
        owner != null && owner.kind == ClassKind.INTERFACE -> "a member of an interface (the implementers would need the variants too)"
        f.overriddenSymbols.isNotEmpty() -> "an override"
        owner != null && f.modality == Modality.ABSTRACT -> "an abstract member"
        owner != null && (owner.modality != Modality.FINAL || f.modality != Modality.FINAL) -> "a member of an open or abstract class"
        owner != null && (owner.kind != ClassKind.CLASS || owner.isCompanion || owner.isValue || owner.isInner) -> "a member of an object, companion, enum or value class"
        f.isSuspend -> "a suspend function (P-42)"
        f.typeParameters.isNotEmpty() -> "a generic function"
        f.isInline -> "an inline function"
        else -> null
    }

    private fun variants(f: IrSimpleFunction, container: IrDeclarationContainer, owner: IrClass?, at: Report, ctx: GoktContext) {
        val name = f.name.asString()
        problem(f, owner)?.let { at.error(f, "@GoOverloads on `$name` is not supported: it is $it"); return }
        if (f.visibility != DescriptorVisibilities.PUBLIC || (owner != null && owner.visibility != DescriptorVisibilities.PUBLIC)) {
            at.warn(f, "@GoOverloads on `$name` has no effect: the variants are exported only when the function is (public)"); return
        }
        val regular = f.parameters.filter { it.kind == IrParameterKind.Regular }
        val trailing = regular.takeLastWhile { it.defaultValue != null }.size
        if (trailing == 0) { at.warn(f, "@GoOverloads on `$name` has no effect: it has no default parameter at the end of its parameter list"); return }
        val goName = (gokotlin.backend.codegen.GoStub.annotation(f)?.let { gokotlin.backend.codegen.GoStub.argument(it, "name") } as? String)?.takeIf { it.isNotEmpty() }
        val index = container.declarations.indexOf(f)
        // `p` parameters of the function in Go (the extension receiver is the first one), a variant leaves out the last `omit` regular parameters
        val goParams = f.parameters.count { it.kind == IrParameterKind.Regular || it.kind == IrParameterKind.ExtensionReceiver }
        var next = index + 1
        for (omit in 1..trailing) {
            val kept = goParams - omit
            val variant = ctx.irBuiltIns.irFactory.buildFun {
                this.name = Name.identifier((goName ?: name) + kept)
                origin = GoktOrigins.GO_OVERLOAD
                visibility = f.visibility
                modality = Modality.FINAL
                returnType = f.returnType
                startOffset = f.startOffset
                endOffset = f.endOffset
            }
            variant.parent = container as org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
            val keep = f.parameters.filter { it.kind != IrParameterKind.Regular }.size + regular.size - omit
            val copies = f.parameters.take(keep).map { p ->
                // `addValueParameter` makes every parameter a regular one: the receivers keep their kind
                val builder = IrValueParameterBuilder().also {
                    it.name = p.name
                    it.type = p.type
                    it.kind = p.kind
                    it.varargElementType = p.varargElementType
                    it.startOffset = p.startOffset
                    it.endOffset = p.endOffset
                    it.origin = IrDeclarationOrigin.DEFINED
                }
                ctx.irBuiltIns.irFactory.buildValueParameter(builder, variant).also { variant.parameters += it }
            }
            // what the variant carries over: the wrapper of `@Throws`, and the Go name with the count appended
            for (a in f.annotations) when (a.type.classFqName?.asString()) {
                THROWS -> variant.annotations += a.deepCopyWithSymbols(variant)
                GO_NAME -> if (goName != null) variant.annotations += (a.deepCopyWithSymbols(variant)).also { copy ->
                    val nameIndex = copy.symbol.owner.parameters.indexOfFirst { it.name.asString() == "name" }
                    copy.arguments[nameIndex] = IrConstImpl(a.startOffset, a.endOffset, ctx.irBuiltIns.stringType, IrConstKind.String, goName + kept)
                }
            }
            val call = IrCallImpl(f.startOffset, f.endOffset, f.returnType, f.symbol, 0, null, null)
            for ((i, p) in copies.withIndex()) call.arguments[i] = IrGetValueImpl(f.startOffset, f.endOffset, p.type, p.symbol, null)
            val body = ctx.irBuiltIns.irFactory.createBlockBody(f.startOffset, f.endOffset)
            body.statements += if (f.returnType.isUnit() || f.returnType.isNothing()) call else IrReturnImpl(f.startOffset, f.endOffset, ctx.irBuiltIns.nothingType, variant.symbol, call)
            variant.body = body
            container.declarations.add(next++, variant)
        }
    }

    /**
     * The variants of a constructor (P-81): `class Config(val name: String, val port: Int = 80)` with `@GoOverloads` on the (primary) constructor gets the secondary
     * constructor `constructor(name: String) : this(name)`, whose delegating call has the empty slot that [DefaultArgsLowering] fills like a call's. The variant is named
     * `New<Class><Go parameter count>` (`NewConfig1`) by the naming pass, which finds it by its origin [GoktOrigins.GO_OVERLOAD]; `@GoName` on the constructor names the
     * full one and the variants derive from it.
     */
    private fun constructorVariants(f: IrConstructor, c: IrClass, at: Report, ctx: GoktContext) {
        val name = c.name.asString()
        val why = when {
            c.kind != ClassKind.CLASS || c.isCompanion || c.isValue || c.isInner -> "a constructor of an object, companion, enum, interface, inner or value class"
            c.modality != Modality.FINAL -> "a constructor of an open or abstract class"
            c.typeParameters.isNotEmpty() -> "a constructor of a generic class"
            else -> null
        }
        if (why != null) { at.error(f, "@GoOverloads on a constructor of `$name` is not supported: it is $why"); return }
        if (f.visibility != DescriptorVisibilities.PUBLIC || c.visibility != DescriptorVisibilities.PUBLIC) {
            at.warn(f, "@GoOverloads on a constructor of `$name` has no effect: the variants are exported only when the constructor is (public)"); return
        }
        val regular = f.parameters.filter { it.kind == IrParameterKind.Regular }
        val trailing = regular.takeLastWhile { it.defaultValue != null }.size
        if (trailing == 0) { at.warn(f, "@GoOverloads on a constructor of `$name` has no effect: it has no default parameter at the end of its parameter list"); return }
        var next = c.declarations.indexOf(f) + 1
        for (omit in 1..trailing) {
            val variant = ctx.irBuiltIns.irFactory.buildConstructor {
                origin = GoktOrigins.GO_OVERLOAD
                visibility = f.visibility
                returnType = f.returnType
                isPrimary = false
                startOffset = f.startOffset
                endOffset = f.endOffset
            }
            variant.parent = c
            val copies = regular.take(regular.size - omit).map { p ->
                val builder = IrValueParameterBuilder().also {
                    it.name = p.name
                    it.type = p.type
                    it.kind = IrParameterKind.Regular
                    it.varargElementType = p.varargElementType
                    it.startOffset = p.startOffset
                    it.endOffset = p.endOffset
                    it.origin = IrDeclarationOrigin.DEFINED
                }
                ctx.irBuiltIns.irFactory.buildValueParameter(builder, variant).also { variant.parameters += it }
            }
            for (a in f.annotations) if (a.type.classFqName?.asString() == THROWS) variant.annotations += a.deepCopyWithSymbols(variant)
            val call = IrDelegatingConstructorCallImpl(f.startOffset, f.endOffset, ctx.irBuiltIns.unitType, f.symbol, 0, null)
            for ((i, p) in copies.withIndex()) call.arguments[i] = IrGetValueImpl(f.startOffset, f.endOffset, p.type, p.symbol, null)
            val body = ctx.irBuiltIns.irFactory.createBlockBody(f.startOffset, f.endOffset)
            body.statements += call
            variant.body = body
            c.declarations.add(next++, variant)
        }
    }

    private companion object {
        const val OVERLOADS = "gokotlin.GoOverloads"
        const val THROWS = "kotlin.Throws"
        const val GO_NAME = "gokotlin.GoName"
    }
}
