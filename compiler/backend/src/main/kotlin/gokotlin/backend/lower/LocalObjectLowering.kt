package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.AnonymousObjects
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid

/**
 * Anonymous objects (S3-17): `object : Shape { ... }` in a function body is `IrBlock(OBJECT_LITERAL) { CLASS; CONSTRUCTOR_CALL }`. Go has no
 * methods on function-local types, so the class is lifted to the declarations of its file (a package-level struct with its methods), and the
 * block is replaced by its constructor call. The class is renamed after the declaration it is in (`makeObj1` for an object in `fun make`,
 * `makeObj2` for the second one there) and marked with [gokotlin.backend.GoktOrigins.ANONYMOUS_OBJECT]. Its captured values stay IR references to the
 * enclosing function: [gokotlin.backend.codegen.AnonymousObjects] finds them and the codegen passes them to the constructor.
 *
 * The type parameters around it that the object uses are type parameters of the lifted class too ([LocalObjectTypeParameters], P-550).
 *
 * The object of a default argument gets its captured values as arguments ([CapturedValues], P-581): the constructor call is copied to the calls of the function.
 *
 * Objects inside the members of an object are lifted first (their names come from the member), so the order of the file's declarations is
 * the source order of the objects' outermost blocks, nested ones before their enclosing object.
 */
class LocalObjectLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) {
            InlinedObjectTypes(file, ctx).name()
            val lifted = ArrayList<IrClass>()
            val names = ObjectNames(file)
            var inDefault = false // in the default value of a parameter, which DefaultArgsLowering copies to the calls
            fun <T> default(value: Boolean, body: () -> T): T { val saved = inDefault; inDefault = value; try { return body() } finally { inDefault = saved } }
            file.transformChildren(object : IrElementTransformerVoid() {
                override fun visitBlock(expression: IrBlock): IrExpression {
                    val literal = ObjectLiteral.of(expression) ?: return super.visitBlock(expression)
                    val c = literal.cls
                    val call = if (inDefault) CapturedValues.pass(c, literal.call, CapturedValues.values(c)) else literal.call
                    default(false) { c.transformChildren(this, null) }
                    names.name(c)
                    lifted += c
                    return call
                }

                override fun visitSimpleFunction(declaration: IrSimpleFunction): IrStatement = names.inside(declaration) { super.visitSimpleFunction(declaration) }

                override fun visitProperty(declaration: IrProperty): IrStatement = names.inside(declaration) { super.visitProperty(declaration) }

                override fun visitValueParameter(declaration: IrValueParameter): IrStatement = default(true) { super.visitValueParameter(declaration) }

                override fun visitClass(declaration: IrClass): IrStatement = default(false) { super.visitClass(declaration) }
            }, null)
            for (c in lifted) {
                c.parent = file
                file.declarations += c
            }
            // P-550: a temporary of the inliner that an object captures (`xs` of an inline `fun <T> of(xs: List<T>) = object ...`) is a variable of the function: the passes that move
            // or drop a temporary count the reads in the function, and the object is not in it any more
            // One that only names a parameter or a `val` (`xs` of `of(ys)`) is that one.
            for (c in lifted) c.transformChildren(object : IrElementTransformerVoid() {
                override fun visitGetValue(expression: IrGetValue): IrExpression {
                    val named = named(expression.symbol.owner)
                    return if (named === expression.symbol.owner) expression else IrGetValueImpl(expression.startOffset, expression.endOffset, expression.type, named.symbol, expression.origin)
                }
            }, null)
            for (c in lifted) for (d in AnonymousObjects.analyze(c).captures) if (d is IrVariable && d.origin in TEMPORARIES) d.origin = IrDeclarationOrigin.DEFINED
            if (lifted.isEmpty()) continue
            LocalObjectTypeParameters(file, lifted).add()
        }
    }

    /** The declaration whose value the temporary [d] of the inliner holds under another name, or [d] itself. */
    private fun named(d: IrValueDeclaration): IrValueDeclaration {
        if (d !is IrVariable || d.isVar || d.origin !in TEMPORARIES) return d
        val source = (d.initializer as? IrGetValue)?.symbol?.owner ?: return d
        val same = source.type == d.type && (source is IrValueParameter && source.kind == IrParameterKind.Regular || source is IrVariable && !source.isVar)
        if (!same) return d
        val named = named(source)
        // the value of an expression (`tmp0`) gets the name of the parameter
        if (named is IrVariable && named.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && d.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) named.name = d.name
        return named
    }

    private companion object {
        val TEMPORARIES = setOf(IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER)
    }
}
