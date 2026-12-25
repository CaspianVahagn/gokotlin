package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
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
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.name.Name

/**
 * Anonymous objects (S3-17): `object : Shape { ... }` in a function body is `IrBlock(OBJECT_LITERAL) { CLASS; CONSTRUCTOR_CALL }`. Go has no
 * methods on function-local types, so the class is lifted to the declarations of its file (a package-level struct with its methods), and the
 * block is replaced by its constructor call. The class is renamed after the declaration it is in (`makeObj1` for an object in `fun make`,
 * `makeObj2` for the second one there) and marked with [GoktOrigins.ANONYMOUS_OBJECT]. Its captured values stay IR references to the
 * enclosing function: [gokotlin.backend.codegen.AnonymousObjects] finds them and the codegen passes them to the constructor.
 *
 * The type parameters around it that the object uses are type parameters of the lifted class too ([LocalObjectTypeParameters], P-550).
 *
 * Objects inside the members of an object are lifted first (their names come from the member), so the order of the file's declarations is
 * the source order of the objects' outermost blocks, nested ones before their enclosing object.
 */
class LocalObjectLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) {
            val lifted = ArrayList<IrClass>()
            val counters = HashMap<String, Int>() // lookups only, never iterated
            val enclosing = ArrayList<String>() // the named declarations around the block, innermost last
            file.transformChildren(object : IrElementTransformerVoid() {
                override fun visitBlock(expression: IrBlock): IrExpression {
                    val c = expression.statements.firstOrNull() as? IrClass
                    val call = expression.statements.lastOrNull() as? IrConstructorCall
                    if (expression.origin != IrStatementOrigin.OBJECT_LITERAL || c == null || call == null || expression.statements.size != 2) return super.visitBlock(expression)
                    c.transformChildren(this, null)
                    // capitalised like a source class (`Counter`): the constructor of an unexported class is `newCounter`, as for any other (S3-01)
                    val base = (enclosing.lastOrNull() ?: "object").replaceFirstChar { it.uppercaseChar() }
                    c.name = Name.identifier(base + "Obj" + counters.merge(base, 1, Int::plus))
                    c.origin = GoktOrigins.ANONYMOUS_OBJECT
                    lifted += c
                    return call
                }

                override fun visitSimpleFunction(declaration: IrSimpleFunction): IrStatement = named(declaration.name.asString()) { super.visitSimpleFunction(declaration) }

                override fun visitProperty(declaration: IrProperty): IrStatement = named(declaration.name.asString()) { super.visitProperty(declaration) }

                /** A name of the source (`<anonymous>` of a lambda, `<init>`) does not name the object; the object gets the nearest one that does. */
                private fun named(name: String, body: () -> IrStatement): IrStatement {
                    val real = !name.startsWith("<")
                    if (real) enclosing += name
                    try { return body() } finally { if (real) enclosing.removeAt(enclosing.lastIndex) }
                }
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
            if (lifted.isNotEmpty()) LocalObjectTypeParameters(file, lifted).add()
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
