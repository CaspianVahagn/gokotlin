package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.codegen.AnonymousObjects
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.builders.declarations.IrValueParameterBuilder
import org.jetbrains.kotlin.ir.builders.declarations.buildValueParameter
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrCallableReference
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrFieldAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.impl.IrSimpleTypeImpl
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.util.AbstractTypeRemapper
import org.jetbrains.kotlin.ir.util.isInlineParameter
import org.jetbrains.kotlin.ir.util.remapTypes
import org.jetbrains.kotlin.ir.util.substitute
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.name.Name

/** The parts of an anonymous object: `IrBlock(OBJECT_LITERAL) { CLASS; CONSTRUCTOR_CALL }`. */
internal class ObjectLiteral(val cls: IrClass, val call: IrConstructorCall) {
    companion object {
        fun of(e: IrBlock): ObjectLiteral? {
            val c = e.statements.firstOrNull() as? IrClass
            val call = e.statements.lastOrNull() as? IrConstructorCall
            return if (e.origin != IrStatementOrigin.OBJECT_LITERAL || c == null || call == null || e.statements.size != 2) null else ObjectLiteral(c, call)
        }
    }
}

/**
 * P-580, P-581: the values that an anonymous object captures as arguments of its constructor call. The members of an object read the values of the function around it, and the code
 * generator passes them where the object is made ([AnonymousObjects]). That needs the constructor call to stay in the scope of these values. Where it moves (the copy of a default
 * argument at a call, the body of an inlined lambda) the values are constructor parameters of the object instead, of the origin [GoktOrigins.CAPTURED_VALUE], and the call
 * names them, so every pass that copies the call takes them along. The Go is the same: a field for each, set from the last parameters of the constructor.
 */
internal object CapturedValues {
    /** What [c] captures that has a value to pass: all but a `var`, which is shared with the function around the object, and a local function; not what it has as a parameter already. */
    fun values(c: IrClass): List<IrValueDeclaration> = AnonymousObjects.analyze(c).captures.filterIsInstance<IrValueDeclaration>().filter { !AnonymousObjects.isShared(it) && !AnonymousObjects.isPassed(it, c) }

    /** P-845: the entries of a map that [c] captures. */
    fun entries(c: IrClass): List<IrValueDeclaration> = AnonymousObjects.analyze(c).captures.filterIsInstance<IrValueDeclaration>().filter { it.type.classFqName?.asString() == "kotlin.collections.Map.Entry" }

    /** The constructor call [call] of the object [c] with [values] as arguments; the members of [c], and those of the objects they make, read the new parameters. */
    fun pass(c: IrClass, call: IrConstructorCall, values: List<IrValueDeclaration>): IrConstructorCall {
        if (values.isEmpty()) return call
        val ctor = call.symbol.owner
        val parameters = HashMap<IrValueDeclaration, IrValueParameter>() // lookups only
        val passed = call.arguments.toList()
        for (d in values) {
            val builder = IrValueParameterBuilder().also {
                it.name = Name.identifier(name(d))
                it.type = d.type
                it.kind = IrParameterKind.Regular
                it.startOffset = d.startOffset
                it.endOffset = d.endOffset
                it.origin = GoktOrigins.CAPTURED_VALUE
            }
            parameters[d] = ctor.factory.buildValueParameter(builder, ctor).also { ctor.parameters += it }
        }
        val reads = object : IrElementTransformerVoid() {
            override fun visitGetValue(expression: IrGetValue): IrExpression {
                val p = parameters[expression.symbol.owner] ?: return expression
                return IrGetValueImpl(expression.startOffset, expression.endOffset, expression.type, p.symbol, expression.origin)
            }
        }
        for (k in AnonymousObjects.madeIn(listOf(c)) + c) k.transformChildren(reads, null)
        return withArguments(call, passed + values.map { IrGetValueImpl(call.startOffset, call.endOffset, it.type, it.symbol, null) })
    }

    /** P-845: undoes [pass] for [parameters], whose arguments are variables: the members of [c] and the objects they make read the variables themselves. */
    fun takeBack(c: IrClass, call: IrConstructorCall, parameters: List<IrValueParameter>): IrConstructorCall {
        val ctor = call.symbol.owner
        val variables = parameters.associateWith { (call.arguments[it.indexInParameters] as IrGetValue).symbol } // lookups only
        val kept = ctor.parameters.filter { it !in variables }
        val arguments = kept.map { call.arguments[it.indexInParameters] }
        ctor.parameters = kept
        val reads = object : IrElementTransformerVoid() {
            override fun visitGetValue(expression: IrGetValue): IrExpression {
                val v = variables[expression.symbol.owner] ?: return expression
                return IrGetValueImpl(expression.startOffset, expression.endOffset, expression.type, v, expression.origin)
            }
        }
        for (k in AnonymousObjects.madeIn(listOf(c)) + c) k.transformChildren(reads, null)
        return withArguments(call, arguments)
    }

    private fun withArguments(call: IrConstructorCall, arguments: List<IrExpression?>): IrConstructorCall {
        val made = IrConstructorCallImpl(call.startOffset, call.endOffset, call.type, call.symbol, call.typeArguments.size, call.constructorTypeArgumentsCount, call.origin)
        for ((i, t) in call.typeArguments.withIndex()) made.typeArguments[i] = t
        for ((i, a) in arguments.withIndex()) made.arguments[i] = a
        return made
    }

    private fun name(d: IrValueDeclaration): String = when {
        d is IrValueParameter && d.kind == IrParameterKind.DispatchReceiver -> "outer"
        d.name.asString().startsWith("<") -> "receiver"
        else -> d.name.asString()
    }
}

/**
 * P-580: an anonymous object in a lambda of an inline call whose type Kotlin infers into the types around the lambda (`List(2) { i -> object : P { ... } }` is a
 * `List<<anonymous>>`). The inliner copies the lambda with the class in it, once for each place where the function calls it, and the types around still name the class of the
 * lambda. No type outside of an inline function names an object in it: Kotlin gives its result the supertype. Before the inliner runs:
 *
 * 1. The types name the supertype of the object where nothing reads a member of its own through them ([widen]): `List(2) { ... }` makes the `[]P` that the function returns.
 * 2. Else (`List(2) { i -> object { val sq = i * i } }.sumOf { it.sq }`) the class goes to the file, as a local class does ([LocalClassLowering]): one class, whose captured
 *    values the copies pass to its constructor ([CapturedValues]).
 * 3. An object whose body depends on the copy (it shares a `var` with the function, calls a local function or an inlined lambda parameter, uses a reified type parameter, or reads
 *    an entry of a map that may change meanwhile: [EntryArguments], P-845)
 *    stays in its lambda; [InlinedObjectTypes] names the copy.
 *
 * An object that reads a parameter of the lambda gets its captured values as arguments in every case ([passElements]).
 */
class InlinedObjectLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) if (UserCode.isUser(file)) lower(file)
    }

    private class Found(val literal: ObjectLiteral, val unit: IrElement, val block: IrBlock)

    private fun lower(file: IrFile) {
        val found = ArrayList<Found>()
        val inlined = HashSet<IrElement>() // the functions of the inlined lambdas; lookups only
        file.acceptChildren(object : IrVisitorVoid() {
            private var unit: IrElement? = null // the innermost lambda or function around the object that the inliner copies

            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)

            private fun inUnit(e: IrElement, body: () -> Unit) { val saved = unit; unit = e; try { body() } finally { unit = saved } }

            override fun visitSimpleFunction(declaration: IrSimpleFunction): Unit = if (declaration.isInline) inUnit(declaration) { super.visitSimpleFunction(declaration) } else super.visitSimpleFunction(declaration)

            override fun visitCall(expression: IrCall) {
                val callee = expression.symbol.takeIf { it.isBound }?.owner
                if (callee?.isInline != true) return super.visitCall(expression)
                for ((i, a) in expression.arguments.withIndex()) {
                    if (a is IrFunctionExpression && callee.parameters.getOrNull(i)?.isInlineParameter() == true) { inlined += a.function; inUnit(a) { a.accept(this, null) } } else a?.accept(this, null)
                }
            }

            override fun visitBlock(expression: IrBlock) {
                val u = unit
                val literal = ObjectLiteral.of(expression)
                if (u != null && literal != null) found += Found(literal, u, expression)
                super.visitBlock(expression)
            }
        }, null)
        if (found.isEmpty()) return
        for (f in leaking(file, found)) widen(file, f)
        val lifted = LinkedHashMap<IrClass, IrConstructorCall>()
        for (f in leaking(file, found)) {
            val c = f.literal.cls
            if (movable(c) && !readsLiveEntry(c)) lifted[c] = CapturedValues.pass(c, f.literal.call, CapturedValues.values(c))
        }
        for (f in found) if (f.literal.cls !in lifted) passElements(f, inlined)
        if (lifted.isEmpty()) return
        val names = ObjectNames(file)
        file.transformChildren(object : IrElementTransformerVoid() {
            override fun visitBlock(expression: IrBlock): IrExpression {
                val c = ObjectLiteral.of(expression)?.cls
                val call = lifted[c] ?: return super.visitBlock(expression)
                c!!.transformChildren(this, null)
                names.name(c)
                call.transformChildren(this, null)
                return call
            }

            override fun visitSimpleFunction(declaration: IrSimpleFunction): IrStatement = names.inside(declaration) { super.visitSimpleFunction(declaration) }

            override fun visitProperty(declaration: IrProperty): IrStatement = names.inside(declaration) { super.visitProperty(declaration) }
        }, null)
        for (c in lifted.keys) {
            c.parent = file
            file.declarations += c
        }
        LocalObjectTypeParameters(file, lifted.keys.toList()).add()
    }

    /**
     * The object [f] that stays in its lambda and reads a parameter of an inlined one (`it`) gets its captured values as arguments: the inliner puts the variable of a loop in the
     * place of the parameter, which the object would share as it does any `var`.
     */
    private fun passElements(f: Found, inlined: Set<IrElement>) {
        val c = f.literal.cls
        val values = CapturedValues.values(c).filter { !(it is IrValueParameter && (it.parent as? IrFunction)?.isInline == true && it.isInlineParameter()) }
        if (values.any { it is IrValueParameter && it.parent in inlined }) f.block.statements[1] = CapturedValues.pass(c, f.literal.call, values)
    }

    /** The objects of [found] that a type outside of their lambda names; the inliner copies a class with every type in the lambda. */
    private fun leaking(file: IrFile, found: List<Found>): List<Found> {
        if (found.isEmpty()) return found
        val classes = found.map { it.literal.cls }.toSet()
        val everywhere = named(file, classes)
        val inUnit = HashMap<IrElement, Map<IrClass, Int>>() // lookups only
        return found.filter { f -> everywhere[f.literal.cls] != inUnit.getOrPut(f.unit) { named(f.unit, classes) }[f.literal.cls] }
    }

    /**
     * Makes the types around the object [f] name its supertype; false when that is not possible: the object has several supertypes or none, or a member that is not the
     * supertype's (or has a narrower type there) is used through a type outside of the object.
     */
    private fun widen(file: IrFile, f: Found): Boolean {
        val c = f.literal.cls
        val receiver = c.thisReceiver?.type as? IrSimpleType ?: return false
        val supertype = c.superTypes.singleOrNull() as? IrSimpleType ?: return false
        val owner = supertype.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        if (owner.parent is org.jetbrains.kotlin.ir.declarations.IrFunction || supertype.classFqName?.asString() == "kotlin.Any") return false
        val arguments = owner.typeParameters.zip(supertype.arguments).mapNotNull { (tp, a) -> (a as? IrTypeProjection)?.let { tp.symbol to it.type } }.toMap()
        if (arguments.size != owner.typeParameters.size) return false
        fun inherited(m: IrSimpleFunction): IrSimpleFunction? = m.overriddenSymbols.firstOrNull { it.owner.parent === owner }?.owner?.takeIf { m.typeParameters.isEmpty() && it.returnType.substitute(arguments) == m.returnType }
        val calls = ArrayList<Pair<IrCall, IrSimpleFunction>>()
        var own = false
        file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (element !== c) element.acceptChildren(this, null) }
            override fun visitCall(expression: IrCall) {
                val m = expression.symbol.takeIf { it.isBound }?.owner
                if (m?.parent === c) inherited(m)?.let { calls += expression to it } ?: run { own = true }
                super.visitCall(expression)
            }
            override fun visitCallableReference(expression: IrCallableReference<*>) {
                if ((expression.symbol.takeIf { it.isBound }?.owner as? IrDeclaration)?.parent === c) own = true
                super.visitCallableReference(expression)
            }
            override fun visitFieldAccess(expression: IrFieldAccessExpression) { if (expression.symbol.owner.parent === c) own = true; super.visitFieldAccess(expression) }
        }, null)
        if (own) return false
        for ((call, m) in calls) call.symbol = m.symbol
        // the types of the object itself stay: it is not in the tree while the types of the file are renamed
        var literal: IrBlock? = null
        val gap = IrConstImpl.constNull(c.startOffset, c.endOffset, supertype.makeNullable())
        file.transformChildren(object : IrElementTransformerVoid() {
            override fun visitBlock(expression: IrBlock): IrExpression = if (expression.statements.firstOrNull() === c) { literal = expression; gap } else super.visitBlock(expression)
        }, null)
        file.remapTypes(object : AbstractTypeRemapper() {
            override fun remapTypeOrNull(type: IrType): IrType? {
                if (type !is IrSimpleType) return null
                val own = remapTypeArguments(type.arguments)?.let { IrSimpleTypeImpl(type.classifier, type.nullability, it, type.annotations) }
                if (type.classifier != c.symbol) return own
                val wide = supertype.substitute(bindTypeParameters(receiver, own ?: type).mapKeys { it.key.symbol })
                return if (type.isMarkedNullable()) wide.makeNullable() else wide
            }
        })
        file.transformChildren(object : IrElementTransformerVoid() {
            override fun visitConst(expression: IrConst): IrExpression = if (expression === gap) literal!! else expression
        }, null)
        return true
    }

    /** How often the types in [e] name each of [classes]. */
    private fun named(e: IrElement, classes: Set<IrClass>): Map<IrClass, Int> {
        val out = HashMap<IrClass, Int>() // lookups only
        val counter = object : AbstractTypeRemapper() {
            override fun remapTypeOrNull(type: IrType): IrType? { count(type); return null }
            private fun count(type: IrType) {
                if (type !is IrSimpleType) return
                type.classOrNull?.takeIf { it.isBound }?.owner?.takeIf { it in classes }?.let { out.merge(it, 1, Int::plus) }
                for (a in type.arguments) if (a is IrTypeProjection) count(a.type)
            }
        }
        e.remapTypes(counter)
        return out
    }

    /** P-845: True when the function or lambda of an entry that [c] captures may write a map: each copy of the object reads the map of its own loop. */
    private fun readsLiveEntry(c: IrClass): Boolean = CapturedValues.entries(c).any { d -> (d.parent as? IrFunction)?.let { MapWrites(null).writesWalked(it) } == true }

    /** True when [c] is the same class in every copy of the lambda. */
    private fun movable(c: IrClass): Boolean {
        val captures = AnonymousObjects.analyze(c).captures
        if (captures.any { it !is IrValueDeclaration || AnonymousObjects.isShared(it) || it is IrValueParameter && (it.parent as? IrFunction)?.isInline == true && it.isInlineParameter() }) return false
        var reified = false
        c.remapTypes(object : AbstractTypeRemapper() {
            override fun remapTypeOrNull(type: IrType): IrType? {
                if ((((type as? IrSimpleType)?.classifier as? IrTypeParameterSymbol)?.owner)?.isReified == true) reified = true
                return null
            }
        })
        return !reified
    }
}

/** The names of the lifted anonymous objects of [file]: `makeObj1` for the first one in `fun make`, `makeObj2` for the second one there. */
internal class ObjectNames(file: IrFile) {
    private val taken = HashSet<String>() // lookups only
    private val counters = HashMap<String, Int>() // lookups only
    private val enclosing = ArrayList<String>() // the named declarations around the object, innermost last

    init { for (d in file.declarations) if (d is IrClass && AnonymousObjects.isAnonymous(d)) taken += d.name.asString() }

    /** Marks [c] as an anonymous object and gives it its name. */
    fun name(c: IrClass) {
        // capitalised like a source class (`Counter`): the constructor of an unexported class is `newCounter`, as for any other (S3-01)
        val base = (enclosing.lastOrNull() ?: "object").replaceFirstChar { it.uppercaseChar() }
        var n: String
        do n = base + "Obj" + counters.merge(base, 1, Int::plus) while (n in taken)
        c.name = Name.identifier(n)
        c.origin = GoktOrigins.ANONYMOUS_OBJECT
    }

    /** A name of the source (`<anonymous>` of a lambda, `<init>`) does not name the object; the object gets the nearest one that does. */
    fun <T> inside(d: IrDeclaration, body: () -> T): T {
        val name = (d as? IrSimpleFunction)?.name ?: (d as? IrProperty)?.name
        val real = name != null && !name.asString().startsWith("<")
        if (real) enclosing += name.asString()
        try { return body() } finally { if (real) enclosing.removeAt(enclosing.lastIndex) }
    }
}
