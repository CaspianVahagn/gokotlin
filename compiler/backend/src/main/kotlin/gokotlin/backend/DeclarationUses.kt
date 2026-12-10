package gokotlin.backend

import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationBase
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty
import org.jetbrains.kotlin.ir.declarations.IrOverridableDeclaration
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeAlias
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrClassReference
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrGetField
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrPropertyReference
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * The IR walk that [LibraryBoundary] (P-145) and [TestBoundary] (P-159) share (P-171): every place where a file names another declaration, passed to [use] with the offset of the use. A call, a
 * constructor call (an annotation's too), a property access, a callable reference, an `object`, an enum entry, a class literal, an `is` / `as` check, and the classes of a type: a supertype, a bound of a
 * type parameter, a type argument of a call, the declared type of a variable, a parameter, a field, a function or a type alias, with their type arguments (`List<Hidden>`). A fake override (a member
 * that a class inherits without writing it) is no use: it is not in the source, and its signature names what the inherited member names.
 *
 * With [annotations] the annotations of declarations are walked as well (`@Marker(Mode.FAST, Hidden::class)`): Kotlin checks the visibility of what they name, but they leave nothing in the Go output,
 * so a check of Go visibility (the test boundary) leaves them out. An annotation on an expression is not in the IR.
 */
internal abstract class DeclarationUses(private val annotations: Boolean) : IrVisitorVoid() {
    /** [d] is used at [offset] (negative: no source position); a fake override is resolved to the member it stands for, a field to its property. */
    protected abstract fun use(offset: Int, d: IrDeclaration)

    private fun resolved(offset: Int, declaration: IrDeclaration) {
        val d = if (declaration is IrOverridableDeclaration<*> && declaration.isFakeOverride) (declaration as? IrSimpleFunction)?.resolveFakeOverride() ?: declaration else declaration
        use(offset, d)
    }

    override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)

    override fun visitDeclaration(declaration: IrDeclarationBase) {
        if (annotations) for (a in declaration.annotations) a.acceptVoid(this)
        super.visitDeclaration(declaration)
    }

    override fun visitCall(expression: IrCall) { access(expression); super.visitCall(expression) }
    override fun visitConstructorCall(expression: IrConstructorCall) { access(expression); super.visitConstructorCall(expression) }
    override fun visitDelegatingConstructorCall(expression: IrDelegatingConstructorCall) { access(expression); super.visitDelegatingConstructorCall(expression) }
    override fun visitEnumConstructorCall(expression: IrEnumConstructorCall) { access(expression); super.visitEnumConstructorCall(expression) }
    override fun visitFunctionReference(expression: IrFunctionReference) { access(expression); super.visitFunctionReference(expression) }
    override fun visitPropertyReference(expression: IrPropertyReference) { access(expression); super.visitPropertyReference(expression) }
    override fun visitGetObjectValue(expression: IrGetObjectValue) { resolved(expression.startOffset, expression.symbol.owner); super.visitGetObjectValue(expression) }
    override fun visitGetEnumValue(expression: IrGetEnumValue) { resolved(expression.startOffset, expression.symbol.owner); super.visitGetEnumValue(expression) }
    override fun visitGetField(expression: IrGetField) { field(expression.startOffset, expression.symbol.owner.correspondingPropertySymbol?.owner); super.visitGetField(expression) }
    override fun visitSetField(expression: IrSetField) { field(expression.startOffset, expression.symbol.owner.correspondingPropertySymbol?.owner); super.visitSetField(expression) }
    override fun visitClassReference(expression: IrClassReference) { type(expression.startOffset, expression.classType); super.visitClassReference(expression) }
    override fun visitTypeOperator(expression: IrTypeOperatorCall) { type(expression.startOffset, expression.typeOperand); super.visitTypeOperator(expression) }

    override fun visitClass(declaration: IrClass) {
        for (t in declaration.superTypes) type(declaration.startOffset, t)
        super.visitClass(declaration)
    }

    override fun visitSimpleFunction(declaration: IrSimpleFunction) {
        if (declaration.isFakeOverride) return
        if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.returnType)
        super.visitSimpleFunction(declaration)
    }

    override fun visitProperty(declaration: IrProperty) {
        if (declaration.isFakeOverride) return
        super.visitProperty(declaration)
    }

    override fun visitTypeParameter(declaration: IrTypeParameter) {
        if (declaration.startOffset >= 0) for (t in declaration.superTypes) type(declaration.startOffset, t)
        super.visitTypeParameter(declaration)
    }

    override fun visitValueParameter(declaration: IrValueParameter) {
        if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.type)
        super.visitValueParameter(declaration)
    }

    override fun visitVariable(declaration: IrVariable) {
        if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.type)
        super.visitVariable(declaration)
    }

    override fun visitLocalDelegatedProperty(declaration: IrLocalDelegatedProperty) {
        if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.type)
        super.visitLocalDelegatedProperty(declaration)
    }

    override fun visitField(declaration: IrField) {
        if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.type)
        super.visitField(declaration)
    }

    override fun visitTypeAlias(declaration: IrTypeAlias) {
        if (declaration.startOffset >= 0) type(declaration.startOffset, declaration.expandedType)
        super.visitTypeAlias(declaration)
    }

    /** The callee of a call or reference and its type arguments (`listOf<Hidden>()`). */
    private fun access(e: IrMemberAccessExpression<*>) {
        resolved(e.startOffset, e.symbol.owner as IrDeclaration)
        for (t in e.typeArguments) if (t != null) type(e.startOffset, t)
    }

    private fun field(offset: Int, property: IrProperty?) { if (property != null) resolved(offset, property) }

    /** The classes that [t] names, its type arguments included (`List<Hidden>`, `Map<String, Array<Hidden>>`). */
    private fun type(offset: Int, t: IrType) {
        t.classOrNull?.owner?.let { resolved(offset, it) }
        for (a in (t as? IrSimpleType)?.arguments.orEmpty()) (a as? IrTypeProjection)?.type?.let { type(offset, it) }
    }
}
