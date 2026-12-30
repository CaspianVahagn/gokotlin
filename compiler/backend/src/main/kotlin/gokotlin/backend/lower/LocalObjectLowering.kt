package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.codegen.AnonymousObjects
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrFileEntry
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrFunction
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
import org.jetbrains.kotlin.ir.expressions.IrInlinedFunctionBlock
import org.jetbrains.kotlin.ir.expressions.IrReturnableBlock
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.name.Name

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
 * The object of an inline function of another file (a library's, the stdlib's) is a copy in this file whose offsets are those of the other one: `//line` of the
 * lifted class would name a place of this file that has nothing to do with it, or one past its end (P-732). Its code points at the call of the inline function, as
 * all code of an inlined body does ([ReturnableBlocks], which no longer sees the class); what a lambda of the call site puts into it keeps its own lines.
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
            var site: IrReturnableBlock? = null // the outermost inlined call around
            var foreign = false // in the code of an inline function of another file
            file.transformChildren(object : IrElementTransformerVoid() {
                override fun visitBlock(expression: IrBlock): IrExpression {
                    val literal = ObjectLiteral.of(expression) ?: run {
                        val outerSite = site
                        val outerForeign = foreign
                        if (expression is IrReturnableBlock && site == null) site = expression
                        // the body of an inline function, or a lambda, written in this file or in another one
                        if (expression is IrInlinedFunctionBlock) foreign = expression.inlinedFunctionFileEntry !== file.fileEntry
                        return super.visitBlock(expression).also { site = outerSite; foreign = outerForeign }
                    }
                    val c = literal.cls
                    val call = if (inDefault) CapturedValues.pass(c, literal.call, CapturedValues.values(c)) else literal.call
                    default(false) { c.transformChildren(this, null) }
                    site?.takeIf { foreign }?.let { relocate(c, file.fileEntry, it.startOffset, it.endOffset) }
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
            CapturedTemporaries.settle(lifted)
            if (lifted.isEmpty()) continue
            LocalObjectTypeParameters(file, lifted).add()
        }
    }

    /** Gives [e] and everything in it the offsets of the call ([start], [end]), except the lambdas written in [own], the file of the call. */
    private fun relocate(e: IrElement, own: IrFileEntry, start: Int, end: Int) {
        if (e is IrInlinedFunctionBlock && e.inlinedFunctionSymbol == null && e.inlinedFunctionFileEntry === own) return
        e.startOffset = start
        e.endOffset = end
        e.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = relocate(element, own, start, end)
        }, null)
    }
}

/**
 * P-550: a temporary of the inliner that an object captures (`xs` of an inline `fun <T> of(xs: List<T>) = object ...`) is a variable of the function: the passes that move
 * or drop a temporary count the reads in the function, and the object is not in it any more. One that only names a parameter or a `val` (`xs` of `of(ys)`) is that one.
 */
internal object CapturedTemporaries {
    private val ORIGINS = setOf(IrDeclarationOrigin.IR_TEMPORARY_VARIABLE, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER, IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_EXTENSION_RECEIVER)

    fun settle(objects: Collection<IrClass>) {
        for (c in objects) c.transformChildren(object : IrElementTransformerVoid() {
            override fun visitGetValue(expression: IrGetValue): IrExpression {
                val named = named(expression.symbol.owner)
                return if (named === expression.symbol.owner) expression else IrGetValueImpl(expression.startOffset, expression.endOffset, expression.type, named.symbol, expression.origin)
            }
        }, null)
        for (c in objects) for (d in AnonymousObjects.analyze(c).captures) if (d is IrVariable && d.origin in ORIGINS) d.origin = IrDeclarationOrigin.DEFINED
    }

    /** P-845: the same for the objects that [body], a part of [owner], makes, after a lowering has given them temporaries of its own. */
    fun settle(owner: IrFunction, body: List<IrStatement>) {
        name(owner, body)
        settle(AnonymousObjects.madeIn(body))
    }

    /** P-840: the temporaries of a loop over a map that the objects of [body] capture have names, the numbers (`_t1`) are those of one function: the map, and the last value of a key. */
    fun name(owner: IrFunction, body: List<IrStatement>) {
        for (c in AnonymousObjects.madeIn(body)) for (d in AnonymousObjects.analyze(c).captures) if (d is IrVariable && d.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) {
            d.name = freeName(owner, body, if (d.isVar) "last" else "source")
            d.origin = IrDeclarationOrigin.DEFINED
        }
    }

    /** The declaration whose value the temporary [d] of the inliner holds under another name, or [d] itself. */
    private fun named(d: IrValueDeclaration): IrValueDeclaration {
        if (d !is IrVariable || d.isVar || d.origin !in ORIGINS) return d
        val source = (d.initializer as? IrGetValue)?.symbol?.owner ?: return d
        val same = source.type == d.type && (source is IrValueParameter && source.kind == IrParameterKind.Regular || source is IrVariable && !source.isVar)
        if (!same) return d
        val named = named(source)
        // the value of an expression (`tmp0`) gets the name of the parameter
        if (named is IrVariable && named.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && d.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) named.name = d.name
        return named
    }
}

/** [base], or `base_1`, `base_2` ..., as the name of a new variable of [owner], a part of which is [body]. */
internal fun freeName(owner: IrFunction, body: List<IrStatement>, base: String): Name {
    val taken = HashSet<String>()
    val names = object : IrVisitorVoid() {
        override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
        override fun visitVariable(declaration: IrVariable) { taken += declaration.name.asString(); super.visitVariable(declaration) }
        override fun visitValueParameter(declaration: IrValueParameter) { taken += declaration.name.asString(); super.visitValueParameter(declaration) }
        override fun visitGetValue(expression: IrGetValue) { taken += expression.symbol.owner.name.asString() }
    }
    owner.parameters.forEach { taken += it.name.asString() }
    owner.body?.acceptChildren(names, null)
    for (st in body) st.accept(names, null) // the initializer of a property has no body yet
    var name = base
    var n = 1
    while (name in taken) name = "${base}_${n++}"
    return Name.identifier(name)
}
