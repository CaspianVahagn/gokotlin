package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.GoStub
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrRichFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrRichPropertyReference
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrFunctionReferenceImpl
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.transformChildrenVoid

/**
 * P-295 (ADR-0051): a Go package as a qualifier. `import go.crypto.sha256` names the typealias `go.crypto.sha256` of the binding stubs, whose object
 * `` go.crypto.sha256.`package` `` (`@GoName(recv = "package")`) repeats the package's functions, variables and constants; `sha256.new()` is a call of the object's
 * member `new` on the object. This pass makes it the call of the top-level declaration of the same name in the same stub file (`go.crypto.sha256.new()`), so that
 * everything after it sees exactly the call that `import go.crypto.sha256.new` gives: Go `sha256.New()`, no object, no extra declaration.
 *
 * - a call of a function, a getter or a setter of the object whose receiver is the object itself (the qualifier) is the call of its top-level twin with the same
 *   arguments and type arguments (the object's member and the twin are the same text in the same file, so their parameters are the same);
 * - a callable reference `sha256::new` (bound to the object) is the reference of the twin, unbound;
 * - any other use of the object is a diagnostic: the object as a value (`val p = sha256`, an argument, `with(sha256) { }`, `sha256::class`), a member called through
 *   something that is not the qualifier, a declaration of the object's type (`fun f(p: sha256)`), a member of `Any` (`sha256.toString()`). Go has no package value.
 *
 * Runs first: no later pass and no codegen ever meets the object.
 */
class GoPackageQualifierLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) file.transformChildrenVoid(Rewriter(file, ctx))
    }

    companion object {
        /** True for the `package` object of a binding stub (P-295). */
        fun isPackageObject(c: IrClass?): Boolean = c != null && c.kind == ClassKind.OBJECT && c.isExternal && GoStub.of(c)?.recv == "package"

        /** The Go import path of the package object [c]. */
        fun pathOf(c: IrClass): String = GoStub.of(c)?.pkg ?: c.name.asString()
    }

    private class Rewriter(private val file: IrFile, private val ctx: GoktContext) : IrElementTransformerVoid() {
        override fun visitCall(expression: IrCall): IrExpression {
            val callee = expression.symbol.owner
            val obj = callee.parent as? IrClass
            if (!isPackageObject(obj)) return super.visitCall(expression)
            obj!!
            val receiverIndex = callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
            val receiver = if (receiverIndex >= 0) expression.arguments[receiverIndex] else null
            if (receiver !is IrGetObjectValue || receiver.symbol.owner != obj) {
                // the object reached through something other than the qualifier (`with(sha256) { new() }`); where that value is made is reported too
                report(expression, "'${callee.name}' of the Go package ${pathOf(obj)} called through a value; call it on the package qualifier (${qualifier(obj)}.${callee.name}())")
                return super.visitCall(expression)
            }
            val twin = twinOf(callee) ?: run {
                // a member of `Any` (`sha256.toString()`); the stub repeats every function, variable and constant, so nothing else lacks a twin
                report(expression, "'${callee.name}' on the Go package ${pathOf(obj)}: a package qualifier is not a value, it has only the package's functions, variables and constants")
                return expression
            }
            val call = IrCallImpl(expression.startOffset, expression.endOffset, expression.type, twin.symbol, twin.typeParameters.size, expression.origin, null)
            for (i in 0 until twin.typeParameters.size) call.typeArguments[i] = expression.typeArguments.getOrNull(i)
            var j = 0
            for (i in callee.parameters.indices) {
                if (i == receiverIndex) continue
                call.arguments[j++] = expression.arguments[i]?.transform(this, null)
            }
            return call
        }

        override fun visitGetObjectValue(expression: IrGetObjectValue): IrExpression {
            val obj = expression.symbol.owner
            if (isPackageObject(obj)) report(expression, "the Go package ${pathOf(obj)} used as a value (a package qualifier only names its members: ${qualifier(obj)}.<member>)")
            return super.visitGetObjectValue(expression)
        }

        override fun visitFunctionReference(expression: IrFunctionReference): IrExpression {
            val callee = expression.symbol.owner
            val obj = callee.parent as? IrClass
            if (!isPackageObject(obj) || callee !is IrSimpleFunction) return super.visitFunctionReference(expression)
            obj!!
            val receiverIndex = callee.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
            val receiver = if (receiverIndex >= 0) expression.arguments[receiverIndex] else null
            val twin = twinOf(callee)
            if (receiver !is IrGetObjectValue || twin == null) {
                report(expression, "a reference to '${callee.name}' of the Go package ${pathOf(obj)} through the package qualifier; import it by name (import ${twinName(callee)}) and write ::${callee.name}")
                return expression
            }
            val ref = IrFunctionReferenceImpl(
                expression.startOffset, expression.endOffset, expression.type, twin.symbol, twin.typeParameters.size, twin.symbol, expression.origin,
            )
            for (i in 0 until twin.typeParameters.size) ref.typeArguments[i] = expression.typeArguments.getOrNull(i)
            var j = 0
            for (i in callee.parameters.indices) {
                if (i == receiverIndex) continue
                ref.arguments[j++] = expression.arguments[i]?.transform(this, null)
            }
            return ref
        }

        override fun visitRichFunctionReference(expression: IrRichFunctionReference): IrExpression {
            val target = expression.reflectionTargetSymbol?.owner
            val obj = target?.parent as? IrClass
            if (target != null && isPackageObject(obj)) {
                report(expression, "a reference to '${target.name}' of the Go package ${pathOf(obj!!)} through the package qualifier; import it by name (import ${twinName(target)}) and write ::${target.name}")
                return expression
            }
            return super.visitRichFunctionReference(expression)
        }

        override fun visitPropertyReference(expression: IrPropertyReference): IrExpression {
            val obj = expression.symbol.owner.parent as? IrClass
            if (isPackageObject(obj)) {
                report(expression, "a reference to '${expression.symbol.owner.name}' of the Go package ${pathOf(obj!!)} through the package qualifier; import it by name")
                return expression
            }
            return super.visitPropertyReference(expression)
        }

        override fun visitRichPropertyReference(expression: IrRichPropertyReference): IrExpression {
            val obj = (expression.reflectionTargetSymbol?.owner as? IrDeclaration)?.parent as? IrClass
            if (isPackageObject(obj)) {
                report(expression, "a reference to a property of the Go package ${pathOf(obj!!)} through the package qualifier; import it by name")
                return expression
            }
            return super.visitRichPropertyReference(expression)
        }

        override fun visitClassReference(expression: IrClassReference): IrExpression {
            val obj = expression.symbol.owner as? IrClass
            if (isPackageObject(obj)) {
                report(expression, "the Go package ${pathOf(obj!!)} used as a value (${qualifier(obj)}::class): a package qualifier only names its members")
                return expression
            }
            return super.visitClassReference(expression)
        }

        // the object itself (in its stub file) is not looked at: its members' receiver is of its type
        override fun visitClass(declaration: IrClass): IrStatement = if (isPackageObject(declaration)) declaration else super.visitClass(declaration)

        // a declaration of the object's type: there is no Go type for it. Not a variable with an initializer or a lambda's parameter or result: the object value that
        // flows there is reported where it is made (`val p = sha256`, `with(sha256) { }`)
        override fun visitVariable(declaration: IrVariable): IrStatement {
            if (declaration.initializer == null) typed(declaration, declaration.type)
            return super.visitVariable(declaration)
        }

        override fun visitValueParameter(declaration: IrValueParameter): IrStatement {
            if ((declaration.parent as? IrFunction)?.origin != IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA) typed(declaration, declaration.type)
            return super.visitValueParameter(declaration)
        }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            if (declaration.origin != IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA) typed(declaration, declaration.returnType)
            return super.visitFunction(declaration)
        }

        override fun visitField(declaration: IrField): IrStatement {
            typed(declaration, declaration.type)
            return super.visitField(declaration)
        }

        private fun typed(at: IrElement, type: IrType) {
            val obj = mentionsPackageObject(type) ?: return
            report(at, "a declaration of the type of the Go package ${pathOf(obj)}: a package qualifier is not a value and has no type")
        }

        /** The package object that [type] is or has as a type argument, or null. */
        private fun mentionsPackageObject(type: IrType): IrClass? {
            val t = type as? IrSimpleType ?: return null
            val c = t.classOrNull?.owner
            if (isPackageObject(c)) return c
            for (a in t.arguments) (a as? IrTypeProjection)?.type?.let { mentionsPackageObject(it) }?.let { return it }
            return null
        }

        /** The top-level declaration of the stub file that the member [member] of the package object repeats: same name, no receiver, same parameters; null when there is none. */
        private fun twinOf(member: IrSimpleFunction): IrSimpleFunction? {
            val obj = member.parent as? IrClass ?: return null
            val stubFile = obj.parent as? IrFile ?: return null
            val property = member.correspondingPropertySymbol?.owner
            if (property != null) {
                val twin = stubFile.declarations.filterIsInstance<IrProperty>().singleOrNull { it.name == property.name } ?: return null
                return when (member) {
                    property.getter -> twin.getter
                    property.setter -> twin.setter
                    else -> null
                }
            }
            if (member.isFakeOverride) return null
            val params = member.parameters.filter { it.kind != IrParameterKind.DispatchReceiver }
            return stubFile.declarations.filterIsInstance<IrSimpleFunction>().singleOrNull { f ->
                f.name == member.name && f.parameters.none { it.kind == IrParameterKind.ExtensionReceiver || it.kind == IrParameterKind.DispatchReceiver } &&
                    f.parameters.size == params.size && f.typeParameters.size == member.typeParameters.size
            }
        }

        /** `go.crypto.sha256.new`, for a message. */
        private fun twinName(member: IrFunction): String {
            val obj = member.parent as? IrClass
            val pkg = (obj?.parent as? IrFile)?.packageFqName?.asString() ?: return member.name.asString()
            return "$pkg.${(member as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.name ?: member.name}"
        }

        /** The qualifier name of the package object [obj] (the last name of its Kotlin package). */
        private fun qualifier(obj: IrClass): String = (obj.parent as? IrFile)?.packageFqName?.shortName()?.asString() ?: obj.name.asString()

        private fun report(at: IrElement, message: String) {
            val fe = file.fileEntry
            val line = if (at.startOffset >= 0) fe.getLineNumber(at.startOffset) + 1 else 0
            val col = if (at.startOffset >= 0) fe.getColumnNumber(at.startOffset) + 1 else 0
            ctx.diagnostics.report(GoktDiagnostic(fe.name, line, col, "unsupported: $message"))
        }
    }
}
