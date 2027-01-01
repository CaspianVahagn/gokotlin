package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.HeaderDeclarations
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.ir.declarations.IrAnonymousInitializer
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrField
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrBlock
import org.jetbrains.kotlin.ir.expressions.IrBlockBody
import org.jetbrains.kotlin.ir.expressions.IrBody
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrContainerExpression
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrDoWhileLoop
import org.jetbrains.kotlin.ir.expressions.IrEnumConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrExpressionBody
import org.jetbrains.kotlin.ir.expressions.IrFunctionExpression
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrGetObjectValue
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrMemberAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrSetField
import org.jetbrains.kotlin.ir.expressions.IrSpreadElement
import org.jetbrains.kotlin.ir.expressions.IrStatementOrigin
import org.jetbrains.kotlin.ir.expressions.IrStringConcatenation
import org.jetbrains.kotlin.ir.expressions.IrTry
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.expressions.IrVararg
import org.jetbrains.kotlin.ir.expressions.IrWhen
import org.jetbrains.kotlin.ir.expressions.IrWhileLoop
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.symbols.IrValueSymbol
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.visitors.IrElementTransformerVoid
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid

/** `E.values()` and `E.entries`. */
private fun isEntries(f: IrSimpleFunction): Boolean = f.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && f.name.asString().let { it == "values" || it == "<get-entries>" }

/** P-886: the companion that the call [e] of `values()` or `entries` starts, when the program can tell. */
internal fun listedEntries(e: IrExpression): IrClass? = (e as? IrCall)?.symbol?.owner?.takeIf(::isEntries)?.let { noticedCompanion(it.parent as IrClass) }

/**
 * P-886: the first read of an entry (`E.A`, `E.entries`, `E.values()`) starts the enum class: on the JVM its entries are made and then its companion. In Go an entry is a constant that starts nothing, so
 * the trigger of the companion, which it has as a statement (`eClassInit.Run(initECompanion)`, [gokotlin.backend.codegen.ClassCodegen.objectStatement]), goes in front of the read, where the program can tell
 * ([NoticedStarts]; no other enum gets one). `valueOf` and the constructor of a value class start the companion themselves ([companionStartedIn]): as on the JVM after the arguments.
 *
 * A read whose class has started for certain gets none: every value of the type `E` comes from a class that has started, so a parameter, a receiver or a local of that type is enough, and so is a read
 * that has run before it. The trigger stands in front of the whole statement when nothing in front of the read can be seen (`println(E.A)`, `for (e in E.entries)`); else the read, or the branch or
 * condition around it, becomes the block `{ E; E.A }`, which [ExpressionToStatementLowering] puts in order.
 *
 * Kotlin compiles two reads without one: `E.A.name` is a constant, and a `when` over an `E?` compares the numbers of the entries, which a null does not reach ([tableEntries]).
 *
 * Runs before every pass that moves or copies an expression: the inliners write an entry where the parameter is read.
 */
class EntryStarts : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        val notices = NoticedStarts()
        var any = false
        for (file in module.files) file.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitClass(declaration: IrClass) {
                super.visitClass(declaration)
                if (declaration.kind != ClassKind.ENUM_CLASS && !declaration.isValue || inLibraryPackage(declaration)) return
                val comp = declaration.declarations.firstOrNull { it is IrClass && it.isCompanion } as IrClass? ?: return
                if (!HeaderDeclarations.inHeader(comp)) comp.startIsNoticed = notices.of(comp)
                if (noticedCompanion(declaration) != null) any = true
            }
        }, null)
        if (!any) return
        val rewriter = Rewriter(CalleeAnswers())
        for (file in module.files) {
            rewriter.reports = Reports(file, ctx)
            file.transformChildren(rewriter, null)
            rewriter.reports.tables(::noticedCompanion)
        }
    }

    /** The two places where a companion starts at another time than on the JVM: a warning each. */
    private class Reports(private val file: IrFile, private val ctx: GoktContext) {
        /** The enums that the `when`s of a class, or of the functions of the file, read from a table, each with its first `when`. */
        private val tables = LinkedHashMap<IrDeclarationParent, LinkedHashMap<IrClass, IrElement>>()
        private val entries = HashSet<Pair<IrClass, IrClass>>() // lookups only

        fun table(owner: IrClass?, enum: IrClass, at: IrElement) { tables.getOrPut(owner ?: file) { LinkedHashMap() }.putIfAbsent(enum, at) }

        /** The JVM keeps the tables of a class in one class of its own, which starts every enum among them at the first `when` that reads one. */
        fun tables(companion: (IrClass) -> IrClass?) {
            for ((owner, enums) in tables) for ((enum, at) in enums) if (enums.size > 1 && companion(enum) != null) {
                val other = enums.keys.first { it !== enum }.name.asString()
                warn(at, "the companion of the enum class `${enum.name}` runs code, and the JVM starts it at the first `when` of ${if (owner is IrClass) "`${owner.name}`" else "this file"} over any enum, also one over `$other`; " +
                    "here it starts at the first use of `${enum.name}`. Where the order matters, move this `when` into a member of `${enum.name}`")
            }
        }

        /** P-886, Q89: the entries of [enum] are made at program start, and with them [started]. */
        fun atProgramStart(enum: IrClass, started: IrClass, at: IrElement) {
            if (entries.add(enum to started)) warn(at, "the companion of `${started.name}` runs code, and it starts here at program start, when the entries of `${enum.name}` are made (the JVM makes them at the first use of `${enum.name}`). " +
                "Where the order matters, read `${started.name}` in a function or a getter of `${enum.name}`")
        }

        private fun warn(at: IrElement, message: String) {
            val fe = file.fileEntry
            val offset = at.startOffset.coerceAtLeast(0)
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(offset) + 1, fe.getColumnNumber(offset) + 1, message, warning = true))
        }
    }

    /** A place where triggers can stand in front of everything that is evaluated from there on, until something is evaluated that could tell ([open]). */
    private class Slot {
        var open = true
        val triggers = ArrayList<IrGetObjectValue>()
    }

    private class Rewriter(private val answers: CalleeAnswers) : IrElementTransformerVoid() {
        private val companions = HashMap<IrClass, java.util.Optional<IrClass>>() // lookups only
        private var inside: IrClass? = null
        lateinit var reports: Reports
        /** The enum whose entries are being made by the code being visited: at program start. */
        private var making: IrClass? = null
        /** The companions that have started when the code being visited runs. */
        private var started: Set<IrClass> = emptySet()
        private var slot: Slot? = null
        private var effects: Lazy<Effects>? = null
        /** The entries of the `when`s that Kotlin compiles to a table. Lookups only. */
        private val inTable: MutableSet<IrExpression> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        private fun companion(c: IrClass?): IrClass? = c?.let { companions.getOrPut(it) { java.util.Optional.ofNullable(noticedCompanion(it)) }.orElse(null) }

        /** The companion that has started when there is a value of the type [t]. */
        private fun behind(t: IrType): IrClass? = if (t.isMarkedNullable()) null else companion(t.classOrNull?.takeIf { it.isBound }?.owner)

        private fun behind(v: IrValueDeclaration): IrClass? = if (v is IrVariable && v.isLateinit) null else behind(v.type)

        // ------------------------------------------------------------ declarations

        override fun visitClass(declaration: IrClass): IrStatement {
            val outer = Triple(inside, started, slot)
            val (around, maker) = effects to making
            // a class that stands in a function, or an object expression, is made after what runs there before it
            val local = declaration.parent.let { it !is IrClass && it !is org.jetbrains.kotlin.ir.declarations.IrPackageFragment && it !is IrEnumEntry }
            inside = declaration
            slot = null
            effects = null
            val enum = if (declaration.kind == ClassKind.ENUM_ENTRY) declaration.superTypes.firstNotNullOfOrNull { it.classOrNull?.owner?.takeIf { c -> c.kind == ClassKind.ENUM_CLASS } } else if (declaration.isCompanion) declaration.parent as? IrClass else declaration
            val base = (if (local) started else emptySet()) + setOfNotNull(companion(enum))
            started = base
            making = enum?.takeIf { it.kind == ClassKind.ENUM_CLASS && !declaration.isCompanion } ?: maker.takeIf { local }
            // the initialisers run one after the other, whatever the constructor; the functions run later
            for (i in declaration.declarations.indices) {
                val d = declaration.declarations[i]
                if (d is IrAnonymousInitializer) { declaration.declarations[i] = d.transform(this, null) as IrDeclaration; continue }
                val after = started
                if (d is IrProperty) {
                    d.backingField?.let { it.transform(this, null) }
                    val made = started
                    started = base
                    d.getter?.transform(this, null)
                    d.setter?.transform(this, null)
                    started = made
                    continue
                }
                started = base
                declaration.declarations[i] = d.transform(this, null) as IrDeclaration
                started = after
            }
            inside = outer.first; started = outer.second; slot = outer.third
            effects = around
            making = maker
            return declaration
        }

        override fun visitFunction(declaration: IrFunction): IrStatement {
            val (before, place) = started to slot
            val maker = making
            if (declaration !is IrConstructor) making = null
            slot = null
            within(declaration) {
                // what is given to the function exists before it runs; a default is evaluated after the arguments in front of it
                for (p in declaration.parameters) {
                    p.defaultValue?.let { it.expression = fresh(it.expression) }
                    behind(p)?.let { started = started + it }
                }
                declaration.body = declaration.body?.transform(this, null)
            }
            started = before
            slot = place
            making = maker
            return declaration
        }

        override fun visitField(declaration: IrField): IrStatement = within(declaration) { super.visitField(declaration) as IrField; declaration }

        override fun visitProperty(declaration: IrProperty): IrStatement { // of a file
            val before = started
            super.visitProperty(declaration)
            started = before
            return declaration
        }

        override fun visitEnumEntry(declaration: IrEnumEntry): IrStatement = within(declaration) { super.visitEnumEntry(declaration) }

        override fun visitAnonymousInitializer(declaration: IrAnonymousInitializer): IrStatement = within(declaration) { super.visitAnonymousInitializer(declaration) }

        private inline fun <T> within(root: IrElement, visit: () -> T): T {
            val around = effects
            if (around == null) effects = lazy { Effects(root, answers) }
            try { return visit() } finally { effects = around }
        }

        // ------------------------------------------------------------ places

        override fun visitBlockBody(body: IrBlockBody): IrBody { statements(body.statements, constructor = body.statements.any { it is IrDelegatingConstructorCall }); return body }

        override fun visitExpressionBody(body: IrExpressionBody): IrBody { body.expression = fresh(body.expression); return body }

        /** [e] is evaluated on its own: triggers can stand in front of it. */
        private fun fresh(e: IrExpression): IrExpression {
            // the call itself has to stand where it is
            if (e is IrDelegatingConstructorCall || e is IrEnumConstructorCall) return e.transform(this, null)
            val outer = slot
            val own = Slot()
            slot = own
            val x = e.transform(this, null)
            slot = outer
            return if (own.triggers.isEmpty()) x else IrBlockImpl(x.startOffset, x.endOffset, x.type, null, own.triggers + x)
        }

        private fun statements(list: MutableList<IrStatement>, constructor: Boolean = false) {
            val outer = slot
            val out = ArrayList<IrStatement>(list.size)
            for (s in list) {
                if (constructor && s is IrDelegatingConstructorCall) { slot = null; out += s.transform(this, null) as IrStatement; continue }
                if (isTrigger(s)) { out += s; continue }
                val own = Slot()
                slot = own
                val x = s.transform(this, null) as IrStatement
                out += own.triggers
                out += x
            }
            slot = outer
            if (out.size == list.size) for (i in out.indices) list[i] = out[i] else { list.clear(); list.addAll(out) }
        }

        /** The companion [s] on a line of its own: it starts there already. */
        private fun isTrigger(s: IrStatement): Boolean {
            val e = if (s is IrTypeOperatorCall && s.operator == IrTypeOperator.IMPLICIT_COERCION_TO_UNIT) s.argument else s
            val comp = (e as? IrGetObjectValue)?.symbol?.owner?.takeIf { it.isCompanion } ?: return false
            companion(comp.parent as? IrClass)?.let { started = started + it }
            return true
        }

        /** The class of [comp] is used at [e]: what has to stand in its place. */
        private fun used(comp: IrClass, e: IrExpression): IrExpression {
            if (comp in started) return e
            started = started + comp
            making?.let { reports.atProgramStart(it, comp.parent as IrClass, e) }
            val trigger = IrGetObjectValueImpl(e.startOffset, e.endOffset, comp.defaultType, comp.symbol)
            slot?.takeIf { it.open }?.let { it.triggers += trigger; return e }
            return IrBlockImpl(e.startOffset, e.endOffset, e.type, null, listOf(trigger, e))
        }

        /** [e] is evaluated before what comes next: a trigger there may not go in front of it, unless nobody can tell. */
        private fun evaluated(e: IrStatement?) {
            val s = slot ?: return
            if (!s.open || e == null || e is IrFunctionExpression) return
            if (e is IrVariable) return evaluated(e.initializer)
            if (effects?.value?.of(e) != 0) s.open = false
        }

        // ------------------------------------------------------------ expressions

        override fun visitExpression(expression: IrExpression): IrExpression {
            val e = super.visitExpression(expression)
            if (expression !is IrConst) behind(expression.type)?.let { started = started + it }
            return e
        }

        override fun visitGetEnumValue(expression: IrGetEnumValue): IrExpression {
            val comp = companion(expression.symbol.owner.parent as? IrClass) ?: return expression
            return if (expression in inTable) expression else used(comp, expression)
        }

        override fun visitGetObjectValue(expression: IrGetObjectValue): IrExpression {
            val comp = expression.symbol.owner.takeIf { it.isCompanion } ?: return expression
            if (companion(comp.parent as? IrClass) == null) return expression
            return used(comp, expression).also { expression.startedBefore = true }
        }

        override fun visitFunctionExpression(expression: IrFunctionExpression): IrExpression { expression.function.transform(this, null); return expression }

        override fun visitMemberAccess(expression: IrMemberAccessExpression<*>): IrExpression {
            val f = expression.symbol.owner
            val args = expression.arguments
            // a local of the type holds a value
            for (a in args) ((if (a is IrTypeOperatorCall && a.operator == IrTypeOperator.IMPLICIT_CAST) a.argument else a) as? IrGetValue)?.let { v -> behind(a!!.type)?.takeIf { (v.symbol.owner as? IrVariable)?.isLateinit != true }?.let { started = started + it } }
            if (expression is IrCall && f is IrSimpleFunction) {
                if (f.name.asString() == "<get-name>" && args.singleOrNull() is IrGetEnumValue) return expression // a constant for Kotlin
                if (isEntries(f)) return companion(f.parent as? IrClass)?.let { used(it, expression) } ?: expression
            }
            val closed = expression is IrDelegatingConstructorCall || expression is IrEnumConstructorCall
            // `new` starts the class of the object before the arguments ([ConstructorStarts])
            if (expression is IrConstructorCall) slot?.let { s -> if (((f as? IrDeclaration)?.parent as? IrClass)?.let(::startedCompanion) != null) s.open = false }
            for (i in args.indices) {
                val a = args[i] ?: continue
                if (i == 0 && expression is IrCall && a is IrGetObjectValue && a.symbol.owner === (f as? IrDeclaration)?.parent) { args[0] = receiver(a, args.drop(1)); continue }
                args[i] = if (closed) fresh(a) else a.transform(this, null)
                evaluated(a)
            }
            if (f is IrFunction) companionStartedIn(f)?.let { c ->
                if (c !in started) making?.let { reports.atProgramStart(it, c.parent as IrClass, expression) }
                started = started + c
            }
            behind(expression.type)?.let { started = started + it }
            return expression
        }

        /** The receiver [e] of a member of a companion, whose Go function starts the class after the arguments [others]: the trigger stands before them where the program can tell. */
        private fun receiver(e: IrGetObjectValue, others: List<IrExpression?>): IrExpression {
            val comp = companion(e.symbol.owner.parent as? IrClass) ?: return e.also { evaluated(it) }
            val seen = others.any { it != null && it !is IrFunctionExpression && (effects?.value?.of(it) != 0 || readsEntry(it)) }
            if (comp !in started && seen) return used(comp, e)
            slot?.open = false
            return e
        }

        /** [e] reads an entry that may start another class. */
        private fun readsEntry(e: IrExpression): Boolean {
            var found = false
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitGetEnumValue(expression: IrGetEnumValue) { if (companion(expression.symbol.owner.parent as? IrClass) != null) found = true }
            }, null)
            return found
        }

        override fun visitStringConcatenation(expression: IrStringConcatenation): IrExpression {
            for ((i, a) in expression.arguments.withIndex()) {
                expression.arguments[i] = a.transform(this, null)
                evaluated(a)
                // the text of a part is made before the next one is evaluated
                if (!TextChange.isFixed(a.type, answers)) slot?.open = false
            }
            return expression
        }

        override fun visitVararg(expression: IrVararg): IrExpression {
            for ((i, a) in expression.elements.withIndex()) {
                expression.elements[i] = a.transform(this, null) as org.jetbrains.kotlin.ir.expressions.IrVarargElement
                evaluated(if (a is IrSpreadElement) a.expression else a as IrExpression)
            }
            return expression
        }

        override fun visitSetField(expression: IrSetField): IrExpression {
            expression.receiver = expression.receiver?.transform(this, null)
            evaluated(expression.receiver)
            expression.value = expression.value.transform(this, null)
            return expression
        }

        override fun visitContainerExpression(expression: IrContainerExpression): IrExpression {
            if (expression.origin == null) {
                statements(expression.statements)
                behind(expression.type)?.let { started = started + it }
                return expression
            }
            // a block that a pass knows by its form: nothing may come in between
            val subject = expression.statements.firstOrNull() as? IrVariable
            if (expression.origin == IrStatementOrigin.WHEN && expression.statements.size == 2 && subject != null) (expression.statements[1] as? IrWhen)?.let { w ->
                tableEntries(subject, w)?.let { inTable += it; reports.table(inside, subject.type.classOrNull!!.owner, expression) }
            }
            for ((i, s) in expression.statements.withIndex()) {
                // what the program wrote behind the variable of a `for`
                val own = expression.origin == IrStatementOrigin.FOR_LOOP_INNER_WHILE && s is IrExpression
                expression.statements[i] = if (own) fresh(s) else s.transform(this, null) as IrStatement
                evaluated(s)
            }
            behind(expression.type)?.let { started = started + it }
            return expression
        }

        override fun visitVariable(declaration: IrVariable): IrStatement {
            declaration.initializer = declaration.initializer?.let { if (slot?.open == true) it.transform(this, null) else fresh(it) }
            return declaration
        }

        override fun visitWhen(expression: IrWhen): IrExpression {
            val before = started
            var first: Set<IrClass>? = null
            var conditions = before
            for (b in expression.branches) {
                started = conditions
                b.condition = if (first == null) b.condition.transform(this, null) else fresh(b.condition)
                if (first == null) { first = started; slot?.open = false }
                conditions = started
                // the entry of a table: the subject is no null here
                entryOf(b.condition)?.takeIf { it in inTable }?.let { e -> companion((e as IrGetEnumValue).symbol.owner.parent as? IrClass)?.let { started = started + it } }
                b.result = fresh(b.result)
            }
            started = first ?: before
            behind(expression.type)?.let { started = started + it }
            return expression
        }

        override fun visitWhileLoop(loop: IrWhileLoop): IrExpression {
            val outer = slot
            slot = null
            loop.condition = fresh(loop.condition)
            val after = started
            loop.body = loop.body?.let(::body)
            started = after
            slot = outer?.also { it.open = false }
            return loop
        }

        private fun body(e: IrExpression): IrExpression = if (e is IrBlock && e.origin == IrStatementOrigin.FOR_LOOP_INNER_WHILE) e.transform(this, null) else fresh(e)

        override fun visitDoWhileLoop(loop: IrDoWhileLoop): IrExpression {
            val (outer, before) = slot to started
            slot = null
            loop.body = loop.body?.let(::body)
            started = before // a `continue` may come first
            loop.condition = fresh(loop.condition)
            started = before
            slot = outer?.also { it.open = false }
            return loop
        }

        override fun visitTry(aTry: IrTry): IrExpression {
            val (outer, before) = slot to started
            slot = null
            aTry.tryResult = fresh(aTry.tryResult)
            for (c in aTry.catches) { started = before; c.result = fresh(c.result) }
            started = before
            aTry.finallyExpression = aTry.finallyExpression?.let(::fresh)
            started = before
            behind(aTry.type)?.let { started = started + it }
            slot = outer?.also { it.open = false }
            return aTry
        }

        // ------------------------------------------------------------ `when` over an enum

        /**
         * The entries in the conditions of `when ([subject]) { .. }` over an `E?` that Kotlin compares by their numbers, in a table that it reads for a subject that is no null: none of them starts the
         * class. Only when every condition is an entry, `null` or a type test (a guard may be anything); `in xs` or the value of a variable makes all of them ordinary comparisons. (Probes of Kotlin 2.5.0.)
         */
        private fun tableEntries(subject: IrVariable, w: IrWhen): List<IrExpression>? {
            if (subject.type.classOrNull?.owner?.kind != ClassKind.ENUM_CLASS) return null
            val entries = ArrayList<IrExpression>()
            fun known(c: IrExpression): Boolean = when {
                c is IrConst || c is IrTypeOperatorCall -> true
                c is IrWhen && c.origin == IrStatementOrigin.ANDAND -> known(c.branches[0].condition)
                c is IrWhen && c.origin == IrStatementOrigin.OROR -> known(c.branches[0].condition) && known(c.branches[1].result)
                c is IrCall && c.origin == IrStatementOrigin.EQEQ && c.arguments.size == 2 && isRead(c.arguments[0], subject.symbol) -> c.arguments[1].let { v -> if (v is IrGetEnumValue) entries.add(v) else v is IrConst }
                else -> false
            }
            return if (w.branches.all { known(it.condition) }) entries else null
        }

        private fun isRead(e: IrExpression?, v: IrValueSymbol): Boolean = e is IrGetValue && e.symbol == v || e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && isRead(e.argument, v)

        private fun entryOf(c: IrExpression): IrExpression? = when {
            c is IrWhen && c.origin == IrStatementOrigin.ANDAND -> entryOf(c.branches[0].condition)
            c is IrWhen && c.origin == IrStatementOrigin.OROR -> entryOf(c.branches[0].condition)?.takeIf { entryOf(c.branches[1].result) != null }
            c is IrCall && c.origin == IrStatementOrigin.EQEQ -> c.arguments.getOrNull(1) as? IrGetEnumValue
            else -> null
        }
    }
}
