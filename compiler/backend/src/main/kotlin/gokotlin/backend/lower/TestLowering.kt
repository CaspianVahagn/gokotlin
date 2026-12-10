package gokotlin.backend.lower

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostic
import gokotlin.backend.GoktLowering
import gokotlin.backend.GoktOrigins
import gokotlin.backend.codegen.GoNameRules
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.ir.builders.declarations.addValueParameter
import org.jetbrains.kotlin.ir.builders.declarations.buildFun
import org.jetbrains.kotlin.ir.builders.declarations.buildVariable
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrConstructor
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
import org.jetbrains.kotlin.ir.util.defaultType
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
 * The hooks are the `@BeforeTest` / `@AfterTest` functions of the class (own members only), or of the file for a top-level test. A test of an `@Ignore`d class
 * or an `@Ignore`d function has an empty body ([GoktOrigins.TEST_IGNORED]), IrToGo prints `t.Skip`. The failure of an assertion is a panic that the
 * `defer rt.TestRecover(t)` of IrToGo turns into `t.Fatalf`; nothing here knows about it.
 *
 * The name is `Test<Function>` (top-level) or `Test<Class>_<function>`, made a Go identifier like any other name; [gokotlin.backend.codegen.GoNaming] numbers
 * a clash (`TestX_2`). A test must have no parameters, no type parameters, and not be `suspend` (write `= runBlocking { ... }`); its class must have a constructor
 * without parameters. Otherwise it is a diagnostic.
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
                is IrClass -> {
                    val own = Hooks(d.declarations.filterIsInstance<IrSimpleFunction>())
                    for (m in d.declarations.filterIsInstance<IrSimpleFunction>()) if (isTest(m) && !m.isFakeOverride) entries += entry(m, d, own, file, ctx) ?: continue
                }
                else -> {}
            }
            for (e in entries) file.declarations += e
        }
    }

    /** The `@BeforeTest` and `@AfterTest` functions among [candidates], in declaration order. */
    private class Hooks(candidates: List<IrSimpleFunction>) {
        val before = candidates.filter { !it.isFakeOverride && it.hasAnnotation(BEFORE) }
        val after = candidates.filter { !it.isFakeOverride && it.hasAnnotation(AFTER) }
    }

    private fun isTest(f: IrSimpleFunction) = f.hasAnnotation(TEST)

    private fun entry(test: IrSimpleFunction, owner: IrClass?, hooks: Hooks, file: IrFile, ctx: GoktContext): IrSimpleFunction? {
        fun bad(what: String): IrSimpleFunction? {
            val fe = file.fileEntry
            ctx.diagnostics.report(GoktDiagnostic(fe.name, fe.getLineNumber(test.startOffset) + 1, fe.getColumnNumber(test.startOffset) + 1, "unsupported: $what"))
            return null
        }
        val label = if (owner == null) "test function ${test.name}" else "test ${owner.name}.${test.name}"
        if (test.parameters.any { it.kind == IrParameterKind.Regular || it.kind == IrParameterKind.ExtensionReceiver } || test.typeParameters.isNotEmpty()) return bad("$label has parameters (a `@Test` function takes none)")
        if (test.isSuspend) return bad("$label is `suspend` (write `= runBlocking { ... }`, ADR-0029 has no virtual time for `runTest`)")
        for (h in hooks.before + hooks.after) if (h.parameters.any { it.kind == IrParameterKind.Regular } || h.isSuspend) return bad("the `@BeforeTest` / `@AfterTest` function ${h.name} must take no parameters and not be `suspend`")
        val ignored = test.hasAnnotation(IGNORE) || owner?.hasAnnotation(IGNORE) == true
        var ctor: IrConstructor? = null
        if (owner != null && !ignored) {
            if (owner.kind != ClassKind.OBJECT) {
                if (owner.kind != ClassKind.CLASS || owner.typeParameters.isNotEmpty()) return bad("$label: the class of a test must be a plain class or an object")
                ctor = owner.declarations.filterIsInstance<IrConstructor>().firstOrNull { c -> c.parameters.none { it.kind == IrParameterKind.Regular } }
                    ?: return bad("$label: the class ${owner.name} needs a constructor without parameters (one instance is made per test)")
            }
        }

        val at = test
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
        // the `*testing.T`, replaced when the function is printed: here an `Any` that nothing reads
        fn.addValueParameter { name = Name.identifier("t"); type = b.anyType; startOffset = at.startOffset; endOffset = at.endOffset }
        val body = b.irFactory.createBlockBody(at.startOffset, at.endOffset)
        fn.body = body
        if (ignored) return fn

        fun call(f: IrSimpleFunction, receiver: () -> IrExpression?): IrExpression {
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
        run += call(test, receiver)
        if (hooks.after.isEmpty()) {
            body.statements += run
        } else {
            val tryBlock = IrBlockImpl(at.startOffset, at.endOffset, b.unitType, null, run)
            val finallyBlock = IrBlockImpl(at.startOffset, at.endOffset, b.unitType, null, hooks.after.map { call(it, receiver) })
            val t = IrTryImpl(at.startOffset, at.endOffset, b.unitType, tryBlock, emptyList(), finallyBlock)
            body.statements += t
        }
        return fn
    }

    private fun upper(s: String) = s.replaceFirstChar { it.uppercaseChar() }

    companion object {
        private val TEST = FqName("kotlin.test.Test")
        private val BEFORE = FqName("kotlin.test.BeforeTest")
        private val AFTER = FqName("kotlin.test.AfterTest")
        private val IGNORE = FqName("kotlin.test.Ignore")

        /** True when [file] has a `@Test` function that [TestLowering] turns into a Go test (top level, or a member of a top-level class), before the lowering ran: the file is a `_test.go` file. */
        fun hasTests(file: IrFile): Boolean = file.declarations.any { d ->
            (d is IrSimpleFunction && d.hasAnnotation(TEST)) || (d is IrClass && d.declarations.any { m -> m is IrSimpleFunction && !m.isFakeOverride && m.hasAnnotation(TEST) })
        }
    }
}
