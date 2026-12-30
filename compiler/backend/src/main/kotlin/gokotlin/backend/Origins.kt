package gokotlin.backend

import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOriginImpl
import org.jetbrains.kotlin.ir.expressions.IrStatementOriginImpl

/**
 * gokotlin-specific IR origins: markers that lowerings leave for [IrToGo] where the IR has no node of its own.
 * They never leak outside the backend, nothing interprets them as Kotlin semantics.
 */
object GoktOrigins {
    /** `IrWhen` whose branch conditions are all `subject == constant` (S1-03): printed as a Go `switch subject { case ...: }`. */
    val SWITCH = IrStatementOriginImpl("GOKT_SWITCH")

    /** `IrWhen` whose branch conditions are all `subject is T` (S1-03 skeleton): printed as a Go type switch. */
    val TYPE_SWITCH = IrStatementOriginImpl("GOKT_TYPE_SWITCH")

    /**
     * `IrWhileLoop` that is a counting loop (S1-04). Shape, produced by `ForLoopsLowering`:
     * the induction variable `VAR i = first` directly before the loop, `condition` = `i <cmp> bound`, and the last statement of
     * the body is `i = <step constant>` with origin [RANGE_STEP] (positive: `i += s`, negative: `i -= s`). In Go it is
     * `for i := first; i <cmp> bound; i++ { body }`; the step statement is the loop's post statement, so `continue` still steps.
     */
    val RANGE_FOR = IrStatementOriginImpl("GOKT_RANGE_FOR")

    /**
     * [RANGE_FOR] whose end is a constant within one step of the limit of the loop type (Q44), so `i += s` could wrap and the plain
     * `i <= b` never ends. The `condition` is the test of the *first* element, the body ends with the test of the *next* element (an
     * assignment of origin [RANGE_NEXT] whose value is that test, evaluated before the step) followed by the [RANGE_STEP]. In Go:
     * `for i, _t1 := first, first <= b; _t1; i, _t1 = i+s, i <= b-s { body }` (`continue` still reaches the post statement).
     */
    val RANGE_FOR_GUARDED = IrStatementOriginImpl("GOKT_RANGE_FOR_GUARDED")
    val RANGE_NEXT = IrStatementOriginImpl("GOKT_RANGE_NEXT")
    val RANGE_STEP = IrStatementOriginImpl("GOKT_RANGE_STEP")

    /** P-714: the `toInt()` / `toLong()` that `MixedRangeLowering` puts around an operand of a range of two integer types: a plain Go conversion, read again where its operand is. */
    val RANGE_CONVERSION = IrStatementOriginImpl("GOKT_RANGE_CONVERSION")

    /** `IrDoWhileLoop` whose test was moved into the body as `if (!cond) break`; no `continue` leaves it (that would skip the test, Q42). */
    val DO_WHILE = IrStatementOriginImpl("GOKT_DO_WHILE")

    /**
     * `IrDoWhileLoop` with a `continue` whose test reads no variable of the body and needs no statements: the loop keeps its condition and is
     * printed as `for _t1 := true; _t1; _t1 = cond { body }`, where `continue` reaches the test (Q42).
     */
    val DO_WHILE_FOR = IrStatementOriginImpl("GOKT_DO_WHILE_FOR")

    /**
     * `IrDoWhileLoop` with a `continue` whose test needs the variables of the body or statements: the body is `[IrBlock(origin DO_WHILE_BODY)
     * with the statements of the Kotlin body, the statements of the test, if (!cond) break]`. A `continue` is `goto next` to a label before the
     * test (Q42); the statements that follow the first `continue` are a Go block, so that no variable comes into scope between the `goto` and its label.
     */
    val DO_WHILE_GOTO = IrStatementOriginImpl("GOKT_DO_WHILE_GOTO")
    val DO_WHILE_BODY = IrStatementOriginImpl("GOKT_DO_WHILE_BODY")

    /**
     * Initializer of a top-level property that needs statements (S1-09): `IrBlock` whose only statement is a local-function-shaped
     * `IrSimpleFunction` (no parameters, returns the property type). Printed as `func() T { ... }()`.
     */
    val INIT_FUNC = IrStatementOriginImpl("GOKT_INIT_FUNC")

    /**
     * The function in an [INIT_FUNC] or [ENTRY_ARGS] block. It is no function of the program: its one result is the Go value of the property, so neither
     * [gokotlin.backend.PairResults] nor [gokotlin.backend.OptResults] gives it several (P-855).
     */
    val INITIALIZER = IrDeclarationOriginImpl("GOKT_INITIALIZER")

    /**
     * P-323: the initializer of an enum entry without a body whose arguments are no constants (`A(listOf("x").joinToString("+"))`, `A(next())`): `IrBlock` whose only
     * statement is a function `<entry-A>` without parameters, lowered like the initializer of a top-level property: the statements that evaluate the arguments, then
     * `return` of the constructor call. ClassCodegen reads it ([gokotlin.backend.codegen.entryCall]); it is never printed as such.
     */
    val ENTRY_ARGS = IrStatementOriginImpl("GOKT_ENTRY_ARGS")

    /**
     * `IrBlock` that starts the block of a `select { }` (P-232), made by the expression lowering: the statements that the arguments of the cases need (temporaries of
     * an `if`, an elvis, an inlined `.milliseconds`), in source order. The Go `select` evaluates the channels and values of its cases when it is reached, so IrToGo
     * prints these statements before it.
     */
    val SELECT_ARGS = IrStatementOriginImpl("GOKT_SELECT_ARGS")

    /**
     * `IrBlock` made by `ReturnableBlocks` (P-450): the statements of an inlined body that ends its function, with the function's own `return`s for its early ones. The
     * expression lowering puts them in the scope around the block unless a name they declare is declared elsewhere in the function too (then the block keeps its braces).
     */
    val TAIL_BODY = IrStatementOriginImpl("GOKT_TAIL_BODY")

    /**
     * `if (away) throw e` that starts every `catch` around a `yield` (P-505, `SequenceScopeLowering`): an exception of the consumer of the sequence is not for this `catch`.
     * IrToGo writes it once, before the type switch of the handler, as a `panic` of the recovered value itself.
     */
    val CONSUMER_PANIC = IrStatementOriginImpl("GOKT_CONSUMER_PANIC")

    /** `IrBlock` made by `IntrinsicLowering` (S2-06): temporaries for the arguments of an intrinsic call, then the call as its value. Flattened by the expression lowering. */
    val INTRINSIC_ARGS = IrStatementOriginImpl("GOKT_INTRINSIC_ARGS")

    /**
     * `IrWhileLoop` that is a Go `range` loop (S2-03), produced by `ForLoopsLowering`: `condition` is the collection, the body starts with the
     * loop variables (`IrVariable` with origin `FOR_LOOP_VARIABLE`, no initializer), then the user's statements.
     * [RANGE_VALUE] has one variable, the element (`for _, x := range xs`, a map's values, a string's code points);
     * [RANGE_KEY] one, the key (`for k := range m`, the elements of a set); [RANGE_PAIR] two, key and value (`for i, x := range xs`, `for k, v := range m`).
     */
    val RANGE_VALUE = IrStatementOriginImpl("GOKT_RANGE_VALUE")
    val RANGE_KEY = IrStatementOriginImpl("GOKT_RANGE_KEY")
    val RANGE_PAIR = IrStatementOriginImpl("GOKT_RANGE_PAIR")

    /**
     * The class of an anonymous object `object : Iface { ... }` (S3-17), set by `LocalObjectLowering`, which moves the class to the file's
     * declarations (named after the declaration it is in, `makeObj1`) and leaves its constructor call where the object was.
     */
    val ANONYMOUS_OBJECT = IrDeclarationOriginImpl("GOKT_ANONYMOUS_OBJECT")

    /** A constructor parameter of an anonymous object that takes a value that the object captures (P-580, P-581): the members of the object read it, as a field of its struct. */
    val CAPTURED_VALUE = IrDeclarationOriginImpl("GOKT_CAPTURED_VALUE")

    /** A context parameter (`context(l: Log)`), which `ContextParameterLowering` makes an ordinary parameter (P-810). */
    val CONTEXT_PARAMETER = IrDeclarationOriginImpl("GOKT_CONTEXT_PARAMETER")

    /**
     * An `init { }` block of a companion object or of an enum entry body made a function (P-21): the block stays in its class in declaration order, next to
     * the property initialisers, and the lowerings, which handle function bodies, see its statements. ClassCodegen prints its statements where the block was.
     */
    val INIT_BLOCK = IrDeclarationOriginImpl("GOKT_INIT_BLOCK")

    /**
     * `IrBlock` made by `GoMultiResultLowering` (S5-07) for `val (a, b) = f()` of a Go function with several results: the statements are an optional
     * variable that holds the `error` (the first, named `_t<n>`), the temporary that holds the call, and the component variables. Printed as `a, b := f()`.
     */
    val GO_MULTI = IrStatementOriginImpl("GOKT_GO_MULTI")

    /**
     * P-366: `IrBlock` made by `GoMultiResultLowering` for `val (a, b) = if (c) f() else g()` (also `when`, `var`) whose branches are calls of functions with pair
     * results (P-349), tuple literals and, for a nullable pair, `null`. The statements are as the expression lowering left them: an optional variable for the null
     * test (the `ok` flag or the niche, `_t<n>`, no initializer), the result temporary of the `when` (a `var` without initializer), the `when` (every store into
     * the temporary is a branch's value), the copies of the temporary, the test of an elvis that jumps, and the component variables. Printed as
     * `var a, b int; if c { a, b = F() } else { a, b = G() }`: the components are declared first and each store assigns them; the temporary is not printed.
     */
    val GO_MULTI_BRANCHES = IrStatementOriginImpl("GOKT_GO_MULTI_BRANCHES")

    /**
     * The `func TestX(t *testing.T)` that [gokotlin.backend.lower.TestLowering] makes for a `kotlin.test` `@Test` function (P-45, ADR-0031): a top-level function of the
     * file with one parameter (`t`, its type is replaced by `*testing.T` when printed) whose body creates the instance of the test class, runs the `@BeforeTest`
     * functions, the test and, in a `finally`, the `@AfterTest` functions. IrToGo adds `defer rt.TestRecover(t)` first.
     */
    val TEST_ENTRY = IrDeclarationOriginImpl("GOKT_TEST_ENTRY")

    /** A [TEST_ENTRY] of an `@Ignore` test: the body is empty and IrToGo prints `t.Skip("ignored")`. */
    val TEST_IGNORED = IrDeclarationOriginImpl("GOKT_TEST_IGNORED")

    /**
     * A variant that [gokotlin.backend.lower.GoOverloadsLowering] made for a `@GoOverloads` function (P-38): a function of the same parent, named after the function and the
     * number of its parameters (`parseUser1`), whose body calls the function without the arguments it leaves out. The naming pass tells a clash with it from the others.
     */
    val GO_OVERLOAD = IrDeclarationOriginImpl("GOKT_GO_OVERLOAD")

    /**
     * The exported function that evaluates a default argument in the package of its function (P-230), made by [gokotlin.backend.lower.DefaultArgsLowering] when a call from
     * another Kotlin package omits an argument whose default names a declaration that Go does not export (a `private` or `protected` one): `GreetDefaultGreeting()`,
     * `Cart_addDefaultQty(c)`. A top-level function of the file of the function, placed after its top-level declaration; its parameters are the parameters of the function
     * that the default reads. The naming pass gives it the last say on a clash and lists it as `// internal` for `gokt api-dump`.
     */
    val DEFAULT_ARGUMENT = IrDeclarationOriginImpl("GOKT_DEFAULT_ARGUMENT")

    /**
     * The exported function that calls a `private` declaration for the body of an `internal inline` function that was copied to another Kotlin package (P-826), made by
     * [gokotlin.backend.lower.InlineAccessLowering]: `MakeForInline()`, `Counter_stepForInline(c, by)`. Named and listed like a [DEFAULT_ARGUMENT].
     */
    val INLINE_ACCESS = IrDeclarationOriginImpl("GOKT_INLINE_ACCESS")

    /** True for a function that the compiler exports only because the Go of another package of the project calls it: it yields its name to every declaration of the source, without a warning. */
    fun isPackageHelper(d: IrDeclaration?): Boolean = d?.origin == DEFAULT_ARGUMENT || d?.origin == INLINE_ACCESS
}
