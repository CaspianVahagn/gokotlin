package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.ir.IrStatement

/**
 * Anonymous objects (S3-17): `object : Shape { ... }` in a function body is `IrBlock(OBJECT_LITERAL) { CLASS; CONSTRUCTOR_CALL }`. Go has no
 * methods on function-local types, so the class is lifted to the declarations of its file (a package-level struct with its methods), and the
 * block is replaced by its constructor call. The class is renamed after the declaration it is in (`makeObj1` for an object in `fun make`,
 * `makeObj2` for the second one there) and marked with [GoktOrigins.ANONYMOUS_OBJECT]. Its captured values stay IR references to the
 * enclosing function: [gokotlin.backend.codegen.AnonymousObjects] finds them and the codegen passes them to the constructor.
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
        }
    }
}
