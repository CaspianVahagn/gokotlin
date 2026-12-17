package gokotlin.driver

import gokotlin.backend.GoktContext
import gokotlin.backend.GoktDiagnostics
import gokotlin.backend.IrToGo
import gokotlin.backend.Phases
import gokotlin.frontend.FrontendBridge
import gokotlin.frontend.FrontendOptions
import gokotlin.frontend.FrontendResult
import gokotlin.goast.Assign
import gokotlin.goast.Binary
import gokotlin.goast.Block
import gokotlin.goast.Call
import gokotlin.goast.Conversion
import gokotlin.goast.Defer
import gokotlin.goast.ExprStmt
import gokotlin.goast.FuncLit
import gokotlin.goast.GoExpr
import gokotlin.goast.Return
import gokotlin.goast.Unary
import gokotlin.goast.ConstDecl
import gokotlin.goast.ConstGroup
import gokotlin.goast.VarDecl
import gokotlin.goast.VarStmt
import gokotlin.goast.For
import gokotlin.goast.ForRange
import gokotlin.goast.FuncDecl
import gokotlin.goast.GoFile
import gokotlin.goast.GoStmt
import gokotlin.goast.If
import gokotlin.goast.Labeled
import gokotlin.goast.Switch
import gokotlin.goast.TypeSwitch
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

/** S0-07: the generated Go AST (not its text) maps every function and every statement of a function body to Kotlin. */
class LineCoverageTest {
    private val repo: Path = Path.of("../..").toAbsolutePath().normalize() // test working dir is compiler/driver

    /** The Go bindings of the cases that call Go (S5-07): the real `gokt-bind` over the standard library, cached below `build/`. */
    private val bindings = NativeStubs(repo.resolve("build/test-bindings")) // P-260: the native gokt binds

    private fun generate(kt: Path): List<GoFile> {
        val stubs = bindings.stubsFor(kt.fileName.toString().removeSuffix(".kt"), listOf(kt))
        val fe = FrontendBridge.analyze(listOf(kt), FrontendOptions(root = repo, stubSources = stubs))
        check(fe is FrontendResult.Success) { fe.diagnostics.joinToString { it.render() } }
        val diagnostics = GoktDiagnostics()
        Phases.run(fe.irModule, GoktContext(fe.irBuiltIns, diagnostics))
        val files = IrToGo(diagnostics).generate(fe.userFiles)
        check(!diagnostics.hasErrors) { diagnostics.all.joinToString { it.render() } }
        return files
    }

    private fun children(s: GoStmt): List<GoStmt> = when (s) {
        is Block -> s.stmts
        is If -> listOfNotNull(s.init) + s.then + listOfNotNull(s.els)
        is For -> listOfNotNull(s.init, s.post) + s.body
        is ForRange -> listOf(s.body)
        is Switch -> listOfNotNull(s.init) + s.cases.flatMap { it.body }
        is TypeSwitch -> listOfNotNull(s.init) + s.cases.flatMap { it.body }
        is Labeled -> listOf(s.stmt)
        else -> emptyList()
    }

    /** The func literals directly inside the expressions of [s]. */
    private fun literals(s: GoStmt): List<FuncLit> {
        val out = ArrayList<FuncLit>()
        fun expr(e: GoExpr?) {
            when (e) {
                is FuncLit -> out += e
                is Call -> { expr(e.fn); e.args.forEach(::expr) }
                is Binary -> { expr(e.l); expr(e.r) }
                is Unary -> expr(e.x)
                is Conversion -> expr(e.x)
                else -> {}
            }
        }
        when (s) {
            is Assign -> s.rhs.forEach(::expr)
            is ExprStmt -> expr(s.expr)
            is Defer -> expr(s.call)
            is Return -> s.results.forEach(::expr)
            is VarStmt -> expr(s.init)
            is If -> expr(s.cond)
            else -> {}
        }
        return out
    }

    private fun walk(s: GoStmt, file: String, missing: MutableList<String>, owner: String = "initializer") {
        if (s.pos == null) missing += "$file: $owner: ${s::class.simpleName} has no pos: $s"
        children(s).forEach { walk(it, file, missing, owner) }
        literals(s).forEach { lit -> lit.body.stmts.forEach { walk(it, file, missing, owner) } } // lambdas and local functions are statements of their own
    }

    private fun check(f: FuncDecl, file: String, missing: MutableList<String>) {
        if (f.pos == null) missing += "$file: func ${f.name} has no pos"
        f.body.stmts.forEach { walk(it, file, missing, f.name) }
    }

    @Test
    fun `every function and statement of the committed cases carries a source position`() {
        val missing = ArrayList<String>()
        var statements = 0
        for (kt in listOf("tests/golden/hello/hello.kt", "tests/golden/fib/fib.kt", "tests/debug/fib/fib.kt", "tests/debug/panic/panic.kt",
            "tests/golden/expr_if/expr_if.kt", "tests/golden/expr_when/expr_when.kt", "tests/golden/expr_order/expr_order.kt", "tests/golden/primitives/primitives.kt", "tests/golden/int_overflow/int_overflow.kt",
            "tests/golden/when_basic/when_basic.kt", "tests/golden/when_subjectless/when_subjectless.kt", "tests/golden/loops/loops.kt", "tests/golden/loops_labels/loops_labels.kt",
            "tests/golden/loops_bounds_once/loops_bounds_once.kt", "tests/golden/unused_locals/unused_locals.kt",
            "tests/golden/local_fun/local_fun.kt", "tests/golden/lambdas/lambdas.kt", "tests/golden/lambdas_refs/lambdas_refs.kt", "tests/golden/trailing_lambda/trailing_lambda.kt", "tests/golden/closure_capture/closure_capture.kt",
            "tests/golden/labeled_return/labeled_return.kt", "tests/golden/labeled_return_nested/labeled_return_nested.kt",
            "tests/golden/defaults_regression/defaults_regression.kt", "tests/golden/args/args.kt", "tests/golden/args_order/args_order.kt", "tests/golden/toplevel_props/toplevel_props.kt", "tests/golden/templates/templates.kt",
            "tests/golden/inline/inline.kt", "tests/golden/inline_nonlocal_return/inline_nonlocal_return.kt", "tests/golden/loops_repeat/loops_repeat.kt", "tests/golden/scope_fns/scope_fns.kt", "tests/golden/scope_fns_nested/scope_fns_nested.kt", "tests/golden/inline_noinline/inline_noinline.kt",
            "tests/golden/intrinsic/intrinsic.kt", "tests/golden/intrinsic_template/intrinsic_template.kt", "tests/golden/collections_core/collections_core.kt", "tests/golden/collections_alias/collections_alias.kt",
            "tests/golden/collections_map_set/collections_map_set.kt", "tests/golden/collections_iter/collections_iter.kt",
            "tests/golden/collection_transforms/collection_transforms.kt", "tests/golden/collection_chain/collection_chain.kt", "tests/golden/collection_groupby/collection_groupby.kt",
            "tests/golden/collection_aggregates/collection_aggregates.kt", "tests/golden/collection_search/collection_search.kt", "tests/golden/collection_empty/collection_empty.kt", "tests/golden/collection_sumof/collection_sumof.kt",
            "tests/golden/strings/strings.kt", "tests/golden/strings_utf8/strings_utf8.kt", "tests/golden/string_builder/string_builder.kt",
            "tests/golden/math/math.kt", "tests/golden/math_special/math_special.kt",
            "tests/golden/classes_basic/classes_basic.kt", "tests/golden/classes_ctor/classes_ctor.kt", "tests/golden/classes_naming/classes_naming.kt", "tests/golden/scope_fns_class/scope_fns_class.kt",
            "tests/golden/interfaces/interfaces.kt", "tests/golden/interfaces_props/interfaces_props.kt", "tests/golden/enums/enums.kt", "tests/golden/objects/objects.kt", "tests/golden/objects_anonymous/objects_anonymous.kt", "tests/golden/objects_anonymous_capture/objects_anonymous_capture.kt", "tests/golden/iterators/iterators.kt", "tests/golden/inheritance/inheritance.kt", "tests/golden/inheritance_members/inheritance_members.kt", "tests/golden/nullability/nullability.kt", "tests/golden/nullability_npe/nullability_npe.kt",
            "tests/golden/casts/casts.kt", "tests/golden/casts_cce/casts_cce.kt", "tests/golden/casts_any_local/casts_any_local.kt", "tests/golden/inline_reified/inline_reified.kt",
            "tests/golden/extensions/extensions.kt", "tests/golden/extensions_members/extensions_members.kt", "tests/golden/pairs/pairs.kt", "tests/golden/destructuring/destructuring.kt", "tests/golden/pair_transforms/pair_transforms.kt", "tests/golden/equality/equality.kt", "tests/golden/sealed/sealed.kt", "tests/golden/sealed_open/sealed_open.kt",
            "tests/golden/operators/operators.kt", "tests/golden/generics/generics.kt", "tests/golden/generics_more/generics_more.kt", "tests/golden/generics_sealed/generics_sealed.kt", "tests/golden/generics_open/generics_open.kt", "tests/golden/generics_stdlib/generics_stdlib.kt",
            "tests/golden/exceptions_basic/exceptions_basic.kt", "tests/golden/exceptions_more/exceptions_more.kt", "tests/golden/try_catch/try_catch.kt", "tests/golden/try_catch_more/try_catch_more.kt", "tests/golden/throw_uncaught/throw_uncaught.kt", "tests/golden/data_class/data_class.kt", "tests/golden/value_class/value_class.kt", "tests/golden/dsl_builder/dsl_builder.kt", "tests/golden/delegation/delegation.kt",
            "tests/golden/preconditions/preconditions.kt", "tests/golden/precondition_panic/precondition_panic.kt", "tests/golden/todo_nothing/todo_nothing.kt", "tests/golden/delegation_top/delegation_top.kt", "tests/golden/pairs_variance/pairs_variance.kt", "tests/golden/runtime_panics/runtime_panics.kt", "tests/golden/value_class_require/value_class_require.kt", "tests/golden/value_class_multi_field/value_class_multi_field.kt", "tests/golden/value_class_multi_field_uses/value_class_multi_field_uses.kt", "tests/golden/value_class_multi_field_nullable/value_class_multi_field_nullable.kt", "tests/golden/value_class_multi_field_nullable_members/value_class_multi_field_nullable_members.kt", "tests/golden/pair_results/pair_results.kt", "tests/golden/pair_results_call_sites/pair_results_call_sites.kt", "tests/golden/delegation_retry/delegation_retry.kt", "tests/golden/use/use.kt", "tests/golden/inline_discard/inline_discard.kt", "tests/golden/try_stdlib/try_stdlib.kt", "tests/golden/defer/defer.kt", "tests/golden/ptr_deref/ptr_deref.kt", "tests/golden/go_block/go_block.kt", "tests/golden/chan_basic/chan_basic.kt", "tests/golden/chan_select/chan_select.kt", "tests/golden/result/result.kt", "tests/golden/stacktrace/stacktrace.kt",
            "tests/golden/go_errors/go_errors.kt", "tests/golden/go_tuples/go_tuples.kt", "tests/golden/go_deref/go_deref.kt", "tests/golden/go_bytes_string/go_bytes_string.kt",
            "tests/golden/go_iface_writer/go_iface_writer.kt", "tests/golden/go_iface_error/go_iface_error.kt", "tests/golden/gotag/gotag.kt")) {
            for (file in generate(repo.resolve(kt))) {
                for (d in file.decls.filterIsInstance<FuncDecl>()) {
                    check(d, kt, missing)
                    statements += d.body.stmts.size
                }
                // package-level variables and constants (S1-09), and the statements of a function literal that initialises one
                for (d in file.decls) {
                    when (d) {
                        is VarDecl -> {
                            if (d.pos == null) missing += "$kt: var ${d.name} has no pos"
                            literals(VarStmt(d.name, d.type, d.init)).forEach { lit -> lit.body.stmts.forEach { walk(it, kt, missing) } }
                        }
                        is ConstDecl -> if (d.pos == null) missing += "$kt: const ${d.name} has no pos"
                        is ConstGroup -> if (d.pos == null) missing += "$kt: const group of ${d.specs.first().name} has no pos"
                        else -> {}
                    }
                }
            }
        }
        assertTrue(statements > 10, "walked suspiciously few statements: $statements")
        assertTrue(missing.isEmpty(), missing.joinToString("\n"))
    }

    @Test
    fun `printed output maps every Go line back to the Kotlin line of its statement`(@TempDir dir: Path) {
        // bidirectional check on text (P-298: the path is relative to the Go file, out/m.go -> ../m.kt): following //line directives (and +1 per line) reproduces the Kotlin lines of the statements
        val src = dir.resolve("m.kt")
        Files.writeString(src, "private fun f(n: Int): Int {\n    val a = n + 1\n\n    return a * 2\n}\n")
        val r = Driver.compile(listOf(src), dir.resolve("out"), dir)
        assertTrue(r.ok, r.diagnostics.toString())
        val go = Files.readAllLines(dir.resolve("out/m.go"))
        var kt = -1
        val mapped = ArrayList<Pair<String, Int>>()
        for (line in go) {
            val m = Regex("^//line \\.\\./m\\.kt:(\\d+):\\d+$").matchEntire(line)
            if (m != null) { kt = m.groupValues[1].toInt() - 1; continue }
            if (kt >= 0) kt++
            mapped += line.trim() to kt
        }
        assertTrue(("func f(n int) int {" to 1) in mapped, mapped.toString())
        assertTrue(("a := n + 1" to 2) in mapped, mapped.toString())
        assertTrue(("return a * 2" to 4) in mapped, mapped.toString())
    }
}
