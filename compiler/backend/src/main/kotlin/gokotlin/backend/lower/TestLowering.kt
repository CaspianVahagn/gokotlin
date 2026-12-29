package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.codegen.GoNameRules
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrModuleFragment
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.expressions.IrExpression
import org.jetbrains.kotlin.ir.expressions.IrStatementContainer
import org.jetbrains.kotlin.ir.expressions.impl.IrBlockImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstructorCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.fromSymbolOwner
import org.jetbrains.kotlin.ir.expressions.impl.IrGetObjectValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrGetValueImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrTryImpl
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.render
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.util.hasAnnotation
import org.jetbrains.kotlin.ir.IrStatement
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name

/**
 * `kotlin.test` (P-45, ADR-0031): every function annotated `@Test` becomes a package-level function `TestX` of origin [GoktOrigins.TEST_ENTRY] in the file
 * that holds it, which IrToGo prints as `func TestX(t *testing.T)` (and which, because the file now has one, is a `_test.go` file). Its body is what a test
 * run is:
 *
 * ```
 * val subject = FooTest()            // a member of a class: a fresh instance per test (decision 4); an object is used as it is
 * try { before(); test() } finally { after() }   // only the hooks that exist; `after` also runs when `before` or the test threw
 * ```
 *
 * A test that declares `t: T` (`go.testing.T`, P-284, ADR-0031 amendment) is called with the wrapper's own `t`: `test(t)`. The wrapper's parameter is always
 * called `t`; the test function keeps the name the user gave it (`fun x(tt: T)` is `func X(tt *testing.T)`, called as `X(t)`), so nothing is bound twice.
 *
 * P-711: as JUnit, the tests of a class are its own and the inherited ones of superclasses and interfaces ([classTests]; an override runs only when it has the annotation too),
 * run on an instance of the class with its hooks (`TestSubT_own`). An abstract class and an interface have no test of their own: their subclasses run them.
 *
 * The hooks are the `@BeforeTest` / `@AfterTest` functions of the class and its supertypes ([classHooks]), or of the file for a top-level test. A test of an `@Ignore`d class
 * or an `@Ignore`d function has an empty body ([GoktOrigins.TEST_IGNORED]), IrToGo prints `t.Skip`. The failure of an assertion is a panic that the
 * `defer rt.TestRecover(t)` of IrToGo turns into `t.Fatalf`; nothing here knows about it.
 *
 * The name is `Test<Function>` (top-level) or `Test<Class>_<function>`, made a Go identifier like any other name; [gokotlin.backend.codegen.GoNaming] numbers
 * a clash (`TestX_2`). A test must have no parameters other than one `t: T` (not nullable, no default value; `B` and `F` are not tests), no extension receiver,
 * no context parameters, no type parameters, and not be `suspend` (write `= runBlocking { ... }`); its class must have a constructor without parameters.
 * Otherwise it is a diagnostic.
 *
 * Runs right before the expression pass: its bodies are plain statements and calls.
 */
class TestLowering : GoktLowering {
    override fun lower(module: IrModuleFragment, ctx: GoktContext) {
        for (file in module.files) {
            val entries = ArrayList<IrSimpleFunction>()
            val hooks = Hooks(file.declarations.filterIsInstance<IrSimpleFunction>())
            for (d in file.declarations.toList()) when (d) {
                is IrSimpleFunction -> if (isTest(d)) entries += entry(d, null, hooks, file, ctx) ?: continue
                is IrClass -> if (!isAbstract(d)) {
                    val own = classHooks(d)
                    for (m in classTests(d)) entries += entry(m, d, own, file, ctx) ?: continue
                }
                else -> {}
            }
            for (e in entries) file.declarations += e
        }
    }

    /** The `@BeforeTest` and `@AfterTest` functions among [candidates], in this order. */
    private class Hooks(candidates: List<IrSimpleFunction>, lastFirst: List<IrSimpleFunction> = candidates) {
        val before = candidates.filter { it.hook(BEFORE) }
        val after = lastFirst.filter { it.hook(AFTER) }

        private fun IrSimpleFunction.hook(annotation: FqName) = (resolveFakeOverride() ?: this).hasAnnotation(annotation)
    }

    /**
     * P-703 (Q331): the hooks of the class [c] with the inherited ones, in the order of JUnit 5: `@BeforeTest` of a superclass, then of an interface, then its own; `@AfterTest` the
     * other way round; in one class in declaration order. A hook that a subclass overrides is the override, which only runs when it has the annotation too.
     */
    private fun classHooks(c: IrClass): Hooks {
        val members = c.declarations.filterIsInstance<IrSimpleFunction>()
        if (members.none { it.isFakeOverride }) return Hooks(members)
        val byLevel = byLevel(c, members)
        return Hooks(byLevel.flatten(), byLevel.asReversed().flatten())
    }

    /** The [members] of [c] by the class or interface that declares them: a superclass, then an interface, then [c]; in one of them in declaration order. */
    private fun byLevel(c: IrClass, members: List<IrSimpleFunction>): List<List<IrSimpleFunction>> {
        val levels = LinkedHashSet<IrClass>()
        fun level(x: IrClass) {
            val (interfaces, classes) = x.superTypes.mapNotNull { it.classOrNull?.owner }.partition { it.kind == ClassKind.INTERFACE }
            (classes + interfaces).forEach(::level)
            levels += x
        }
        level(c)
        return levels.map { l ->
            members.filter { (it.resolveFakeOverride() ?: it).parent === l }.sortedBy { f -> l.declarations.indexOf(f.resolveFakeOverride() ?: f) }
        }
    }

    /** P-711: the test functions of the class [c], the inherited ones first. */
    private fun classTests(c: IrClass): List<IrSimpleFunction> {
        val members = c.declarations.filterIsInstance<IrSimpleFunction>()
        if (!inheritsTests(c)) return members.filter { !it.isFakeOverride && isTest(it) }
        val tests = members.filter { m -> (if (m.isFakeOverride) m.resolveFakeOverride() else m)?.let(::isTest) == true }
        return byLevel(c, tests).flatten()
    }

    private fun isTest(f: IrSimpleFunction) = f.hasAnnotation(TEST)

    private fun entry(test: IrSimpleFunction, owner: IrClass?, hooks: Hooks, file: IrFile, ctx: GoktContext): IrSimpleFunction? {
        // P-711: an inherited test is written in the file of [owner], at its class: its own position may be in another file
        val at: IrDeclaration = if (owner != null && test.isFakeOverride) owner else test
        fun bad(what: String, offset: Int = at.startOffset): IrSimpleFunction? {
            val fe = file.fileEntry
            val here = if (at === test) offset else at.startOffset
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(here) + 1, fe.getColumnNumber(here) + 1, "unsupported: $what"))
            return null
        }
        val label = if (owner == null) "test function ${test.name}" else "test ${owner.name}.${test.name}"
        // P-284: no parameter, or exactly one of type `go.testing.T` (the Go test's `*testing.T`, ADR-0031 amendment)
        val params = test.parameters.filter { it.kind != IrParameterKind.DispatchReceiver }
        if (test.typeParameters.isNotEmpty()) return bad("$label has type parameters (a `@Test` function takes none)")
        val shape = "a `@Test` function takes no parameter or one `t: T` of `go.testing`, the Go test's `*testing.T`"
        if (params.any { it.kind == IrParameterKind.ExtensionReceiver }) return bad("$label has an extension receiver ($shape)")
        if (params.any { it.origin == GoktOrigins.CONTEXT_PARAMETER }) return bad("$label has context parameters ($shape)")
        if (params.size > 1) return bad("$label has ${params.size} parameters ($shape)", params[1].startOffset)
        val tParam = params.singleOrNull()
        if (tParam != null) {
            val fqName = tParam.type.classFqName
            val goTest = if (fqName == TESTING_B || fqName == TESTING_F) "; benchmarks and fuzz tests are not supported" else ""
            if (!isTestingT(tParam.type)) return bad("$label: the parameter ${tParam.name} has type ${gokotlin.backend.TypeMapper.typeText(tParam.type)} ($shape$goTest)", tParam.startOffset)
            if (tParam.defaultValue != null) return bad("$label: the parameter ${tParam.name} has a default value (the Go test passes its `*testing.T`)", tParam.startOffset)
        }
        if (test.isSuspend) return bad("$label is `suspend` (write `= runBlocking { ... }`, there is no virtual time for `runTest`)")
        for (h in hooks.before + hooks.after) if (h.parameters.any { it.kind == IrParameterKind.Regular } || h.isSuspend) return bad("the `@BeforeTest` / `@AfterTest` function ${h.name} must take no parameters (a hook gets no `t`) and not be `suspend`")
        val ignored = (test.resolveFakeOverride() ?: test).hasAnnotation(IGNORE) || owner?.hasAnnotation(IGNORE) == true
        var ctor: IrConstructor? = null
        if (owner != null && !ignored) {
            if (owner.kind != ClassKind.OBJECT) {
                if (owner.kind != ClassKind.CLASS || owner.typeParameters.isNotEmpty()) return bad("$label: the class of a test must be a plain class or an object")
                ctor = owner.declarations.filterIsInstance<IrConstructor>().firstOrNull { c -> c.parameters.none { it.kind == IrParameterKind.Regular } }
                    ?: return bad("$label: the class ${owner.name} needs a constructor without parameters (one instance is made per test)")
            }
        }

        val b = ctx.irBuiltIns
        val goName = GoNameRules.sanitize(if (owner == null) "Test" + upper(test.name.asString()) else "Test" + upper(owner.name.asString()) + "_" + test.name.asString())
        val fn = b.irFactory.buildFun {
            name = Name.identifier(goName)
            origin = if (ignored) GoktOrigins.TEST_IGNORED else GoktOrigins.TEST_ENTRY
            visibility = DescriptorVisibilities.PUBLIC
            returnType = b.unitType
            startOffset = at.startOffset
            endOffset = at.endOffset
        }
        fn.parent = file
        // the `*testing.T`, whose Go type IrToGo prints: the test's `t: T` when it has one (passed on to it), else an `Any` that nothing reads
        val t = fn.addValueParameter { name = Name.identifier("t"); type = tParam?.type ?: b.anyType; startOffset = at.startOffset; endOffset = at.endOffset }
        val body = b.irFactory.createBlockBody(at.startOffset, at.endOffset)
        fn.body = body
        if (ignored) return fn

        fun call(f: IrSimpleFunction, receiver: () -> IrExpression?): IrCallImpl {
            val c = IrCallImpl(at.startOffset, at.endOffset, f.returnType, f.symbol, 0, null, null)
            if (f.dispatchReceiverParameter != null) c.arguments[0] = receiver()
            return c
        }
        var subject: IrVariable? = null
        val receiver: () -> IrExpression? = when {
            owner == null -> { { null } }
            owner.kind == ClassKind.OBJECT -> { { IrGetObjectValueImpl(at.startOffset, at.endOffset, owner.defaultType, owner.symbol) } }
            else -> {
                val v = buildVariable(fn, at.startOffset, at.endOffset, IrDeclarationOrigin.DEFINED, Name.identifier("subject"), owner.defaultType, isVar = false)
                v.initializer = IrConstructorCallImpl.fromSymbolOwner(at.startOffset, at.endOffset, owner.defaultType, ctor!!.symbol)
                subject = v
                body.statements += v
                ({ IrGetValueImpl(at.startOffset, at.endOffset, v.symbol) })
            }
        }
        val run = ArrayList<IrStatement>()
        for (h in hooks.before) run += call(h, receiver)
        run += call(test, receiver).also { c -> if (tParam != null) c.arguments[tParam.indexInParameters] = IrGetValueImpl(at.startOffset, at.endOffset, t.symbol) }
        if (hooks.after.isEmpty()) {
            body.statements += run
        } else {
            val tryBlock = IrBlockImpl(at.startOffset, at.endOffset, b.unitType, null, run)
            val finallyBlock = IrBlockImpl(at.startOffset, at.endOffset, b.unitType, null, hooks.after.map { call(it, receiver) })
            body.statements += IrTryImpl(at.startOffset, at.endOffset, b.unitType, tryBlock, emptyList(), finallyBlock)
        }
        return fn
    }

    private fun upper(s: String) = s.replaceFirstChar { it.uppercaseChar() }

    companion object {
        private val TEST = FqName("kotlin.test.Test")
        private val BEFORE = FqName("kotlin.test.BeforeTest")
        private val AFTER = FqName("kotlin.test.AfterTest")
        private val IGNORE = FqName("kotlin.test.Ignore")
        private val TESTING_T = FqName("go.testing.T")
        private val TESTING_B = FqName("go.testing.B")
        private val TESTING_F = FqName("go.testing.F")

        /** `go.testing.T`, not nullable: the bound Go struct whose values are `*testing.T` (P-284). `B` and `F` (benchmarks, fuzz tests) are not test functions. */
        fun isTestingT(type: IrType): Boolean = !type.isMarkedNullable() && type.classFqName == TESTING_T

        /** True when [file] has a `@Test` function that [TestLowering] turns into a Go test (top level, or of a class, also a nested one), before the lowering ran: the file is a `_test.go` file. */
        fun hasTests(file: IrFile): Boolean = file.declarations.any { d -> (d is IrSimpleFunction && d.hasAnnotation(TEST)) || (d is IrClass && hasTests(d)) }

        private fun hasTests(c: IrClass): Boolean = c.declarations.any { m ->
            when (m) {
                is IrSimpleFunction -> if (!m.isFakeOverride) m.hasAnnotation(TEST) else !isAbstract(c) && inheritsTests(c) && m.resolveFakeOverride()?.hasAnnotation(TEST) == true
                is IrClass -> hasTests(m)
                else -> false
            }
        }

        private fun isAbstract(c: IrClass) = c.kind == ClassKind.INTERFACE || c.modality == Modality.ABSTRACT || c.modality == Modality.SEALED

        /** JUnit runs no private class; a local class or an anonymous object is one too, also after it was lifted to the file ([LocalClassLowering] makes it private). */
        private fun inheritsTests(c: IrClass) = c.visibility != DescriptorVisibilities.PRIVATE && c.visibility != DescriptorVisibilities.LOCAL
    }
}
