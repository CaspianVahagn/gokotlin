package gokotlin.frontend

import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.diagnostics.impl.BaseDiagnosticsCollector
import org.jetbrains.kotlin.diagnostics.DiagnosticReporter
import org.jetbrains.kotlin.diagnostics.KtDiagnosticFactoryToRendererMap
import org.jetbrains.kotlin.diagnostics.KtDiagnosticsContainer
import org.jetbrains.kotlin.diagnostics.SourceElementPositioningStrategies
import org.jetbrains.kotlin.diagnostics.impl.PendingDiagnosticsReporterImpl
import org.jetbrains.kotlin.diagnostics.rendering.BaseDiagnosticRendererFactory
import org.jetbrains.kotlin.diagnostics.rendering.CommonRenderers
import org.jetbrains.kotlin.diagnostics.reportOn
import org.jetbrains.kotlin.diagnostics.warning0
import org.jetbrains.kotlin.diagnostics.warning1
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.analysis.checkers.MppCheckerKind
import org.jetbrains.kotlin.fir.analysis.checkers.context.CheckerContext
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.DeclarationCheckersDiagnosticComponent
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirBasicDeclarationChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirContextParametersDeclarationChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirFunctionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirNamedFunctionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirPropertyChecker
import org.jetbrains.kotlin.fir.analysis.checkers.declaration.FirTailrecFunctionChecker
import org.jetbrains.kotlin.fir.analysis.checkers.expression.ExpressionCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.expression.ExpressionCheckersDiagnosticComponent
import org.jetbrains.kotlin.fir.analysis.checkers.expression.FirAnnotationChecker
import org.jetbrains.kotlin.fir.analysis.checkers.type.FirContextualFunctionTypeChecker
import org.jetbrains.kotlin.fir.analysis.checkers.type.FirResolvedTypeRefChecker
import org.jetbrains.kotlin.fir.analysis.checkers.type.TypeCheckers
import org.jetbrains.kotlin.fir.analysis.checkers.type.TypeCheckersDiagnosticComponent
import org.jetbrains.kotlin.fir.analysis.collectors.CliDiagnosticsCollector
import org.jetbrains.kotlin.fir.analysis.collectors.DiagnosticCollectorComponents
import org.jetbrains.kotlin.fir.analysis.collectors.components.ReportCommitterDiagnosticComponent
import org.jetbrains.kotlin.fir.analysis.getChild
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.constructors
import org.jetbrains.kotlin.fir.declarations.isFullValueClass
import org.jetbrains.kotlin.fir.declarations.processAllDeclarations
import org.jetbrains.kotlin.fir.declarations.toAnnotationClassId
import org.jetbrains.kotlin.fir.declarations.utils.isOverride
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.references.toResolvedPropertySymbol
import org.jetbrains.kotlin.fir.resolve.ScopeSession
import org.jetbrains.kotlin.fir.resolve.getContainingClassSymbol
import org.jetbrains.kotlin.fir.resolve.toRegularClassSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirNamedFunctionSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirPropertyAccessorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirRegularClassSymbol
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.util.OperatorNameConventions
import org.jetbrains.kotlin.util.getChildren

/**
 * P-514: the checkers that gokotlin adds to the frontend's own ones, for the user's files. They are Kotlin checkers in every respect (`@Suppress` works, the place is the
 * one of the declaration) and run before fir2ir, which drops the bodies.
 * - [FirTailrecFunctionChecker] is Kotlin's. From 2.5 on it is only in the IDE's set, because Kotlin's backends report the same from their IR (`TailrecCheckerLowering`),
 *   which gokotlin does not run. Without it an `open tailrec fun` compiles.
 * - [FirContextParametersDeclarationChecker] and [FirContextualFunctionTypeChecker] are Kotlin's too (P-810). They belong to the platform checkers, which run after fir2ir and see no bodies: there
 *   `context(l: Log) val z = 1` in a function would be accepted and its context forgotten.
 * - [ReadByName]: `val (b, a) = p` of a value class reads the properties `b` and `a` since 2.5, no longer `component1()` and `component2()`.
 * - [TypedEquals]: `fun equals(other: Id)` of a value class `Id` decided `==` until 2.4 and does not since 2.5.
 * - [JvmAnnotations]: `@JvmInline`, `@JvmStatic`, `@JvmField`, `@JvmOverloads` and `@JvmName` do nothing here (owner, 2026-12-29: gokotlin is a dialect, not a target for JVM code).
 * - [IntWidth] (P-794): code that needs the overflow of a 32-bit `Int`.
 * - [TailrecAllocations] (P-817): a tail call whose argument is a new value on the heap in each round.
 */
internal object UserCheckers : DeclarationCheckers() {
    override val basicDeclarationCheckers: Set<FirBasicDeclarationChecker> = setOf(FirContextParametersDeclarationChecker)
    override val functionCheckers: Set<FirFunctionChecker> = setOf(FirTailrecFunctionChecker)
    override val propertyCheckers: Set<FirPropertyChecker> = setOf(ReadByName)
    override val namedFunctionCheckers: Set<FirNamedFunctionChecker> = setOf(TypedEquals)

    fun run(session: FirSession, scopeSession: ScopeSession, files: List<FirFile>, into: BaseDiagnosticsCollector) {
        val rounds = object : DeclarationCheckers() { override val namedFunctionCheckers: Set<FirNamedFunctionChecker> = setOf(TailrecAllocations(files.toSet())) }
        val collector = CliDiagnosticsCollector(session, scopeSession) { reporter ->
            DiagnosticCollectorComponents(arrayOf(DeclarationCheckersDiagnosticComponent(session, reporter, this), ExpressionCheckersDiagnosticComponent(session, reporter, JvmAnnotations), ExpressionCheckersDiagnosticComponent(session, reporter, IntWidth), TypeCheckersDiagnosticComponent(session, reporter, ContextualTypes), DeclarationCheckersDiagnosticComponent(session, reporter, rounds)), ReportCommitterDiagnosticComponent(session, reporter))
        }
        val reporter = PendingDiagnosticsReporterImpl(into)
        for (f in files) collector.collectDiagnostics(f, reporter)
    }

    /**
     * The first name of a `( )` destructuring that is a constructor property of the value class at another position: the program reads another property than the same
     * line did before Kotlin 2.5. `(val b, val a)` says that the names are meant, `[b, a]` reads by position; both are silent.
     */
    private object ReadByName : FirPropertyChecker(MppCheckerKind.Common) {
        context(context: CheckerContext, reporter: DiagnosticReporter)
        override fun check(declaration: FirProperty) {
            val entry = declaration.source?.takeIf { it.elementType == KtNodeTypes.DESTRUCTURING_DECLARATION_ENTRY } ?: return
            val read = declaration.initializer as? FirPropertyAccessExpression ?: return
            if (read.source?.kind != KtFakeSourceElementKind.DesugaredNameBasedDestructuring || entry.getChild(KtTokens.VAL_VAR, depth = 1) != null) return
            val property = read.calleeReference.toResolvedPropertySymbol() ?: return
            val owner = (property.getContainingClassSymbol() as? FirRegularClassSymbol)?.takeIf { it.isFullValueClass } ?: return
            val properties = owner.constructors(context.session).firstOrNull { it.isPrimary }?.valueParameterSymbols?.map { it.name.asString() } ?: return
            val names = entriesAround(entry)
            fun moved(i: Int) = properties.indexOf(names[i].second).let { it >= 0 && it != i }
            val first = names.indices.firstOrNull(::moved) ?: return
            if (names[first].first != entry.startOffset) return
            val written = names.map { it.second }
            val name = written[first]
            val keyword = if (declaration.isVar) "var" else "val"
            val byPosition = written.indices.all { i -> hasComponent(owner, i + 1, context.session) }
            reporter.reportOn(
                entry, GoktWarnings.VALUE_CLASS_READ_BY_NAME,
                "(${written.joinToString()}) reads the properties of '${owner.name.asString()}' by name, and '$name' is number ${properties.indexOf(name) + 1} of them, not ${first + 1}. " +
                    (if (byPosition) "Write [${written.joinToString()}] to read by position, or " else "Write ") + "(${written.joinToString { "$keyword $it" }}) to read by name without this warning",
            )
        }

        /** The entries of the destructuring that [entry] belongs to, in order: the place and the name of each. */
        private fun entriesAround(entry: KtSourceElement): List<Pair<Int, String>> {
            val tree = entry.treeStructure
            val declaration = tree.getParent(entry.lighterASTNode) ?: return emptyList()
            return declaration.getChildren(tree).filter { it.tokenType == KtNodeTypes.DESTRUCTURING_DECLARATION_ENTRY }
                .map { e -> e.startOffset to (e.getChildren(tree).firstOrNull { it.tokenType == KtTokens.IDENTIFIER }?.toString()?.removeSurrounding("`") ?: "_") }
        }

        private fun hasComponent(c: FirRegularClassSymbol, n: Int, session: FirSession): Boolean {
            var found = false
            c.processAllDeclarations(session) { if (it is FirNamedFunctionSymbol && it.name.asString() == "component$n") found = true }
            return found
        }
    }

    private object TypedEquals : FirNamedFunctionChecker(MppCheckerKind.Common) {
        context(context: CheckerContext, reporter: DiagnosticReporter)
        override fun check(declaration: FirNamedFunction) {
            if (declaration.name != OperatorNameConventions.EQUALS || declaration.receiverParameter != null) return
            val owner = (declaration.symbol.getContainingClassSymbol() as? FirRegularClassSymbol)?.takeIf { it.isFullValueClass } ?: return
            if (declaration.valueParameters.singleOrNull()?.returnTypeRef?.coneType?.toRegularClassSymbol(context.session) != owner) return
            var overrides = false
            owner.processAllDeclarations(context.session) { if (it is FirNamedFunctionSymbol && it.name == OperatorNameConventions.EQUALS && it.isOverride) overrides = true }
            if (!overrides) reporter.reportOn(declaration.source, GoktWarnings.TYPED_EQUALS_NOT_USED)
        }
    }
}

/** P-810: the function types with context parameters. */
private object ContextualTypes : TypeCheckers() {
    override val resolvedTypeRefCheckers: Set<FirResolvedTypeRefChecker> = setOf(FirContextualFunctionTypeChecker)
}

/** P-514: the annotations of `kotlin.jvm` that the stdlib declares. They resolve, and the warning says that they have no effect. */
private object JvmAnnotations : ExpressionCheckers() {
    override val annotationCheckers: Set<FirAnnotationChecker> = setOf(NoEffect)

    /** What to do about each; an annotation that is not in this map gives no warning. */
    private val ADVICE = mapOf(
        "JvmInline" to "A 'value class' is a Go value without it; remove the annotation",
        "JvmStatic" to "Go has no static members; remove the annotation",
        "JvmField" to "The compiler decides where a property is a Go field; remove the annotation",
        "JvmOverloads" to "Remove it, or write '@GoOverloads' for Go code that leaves arguments out",
        "JvmName" to "Remove it, or write '@GoName' to choose the name in Go",
    ).mapKeys { ClassId(FqName("kotlin.jvm"), Name.identifier(it.key)) }

    private object NoEffect : FirAnnotationChecker(MppCheckerKind.Common) {
        context(context: CheckerContext, reporter: DiagnosticReporter)
        override fun check(expression: FirAnnotation) {
            val id = expression.toAnnotationClassId(context.session) ?: return
            val advice = ADVICE[id] ?: return
            // `@GoName` stands on a declaration, not on a file or an accessor
            val elsewhere = expression.useSiteTarget != null || context.containingDeclarations.lastOrNull() is FirPropertyAccessorSymbol
            val text = if (id.shortClassName.asString() == "JvmName" && elsewhere) "Remove the annotation" else advice
            reporter.reportOn(expression.source, GoktWarnings.JVM_ANNOTATION_WITHOUT_EFFECT, "'@${id.shortClassName.asString()}' has no effect in gokotlin: there is no JVM. $text")
        }
    }
}

/** P-514: the warnings of [UserCheckers]. */
internal object GoktWarnings : KtDiagnosticsContainer() {
    val VALUE_CLASS_READ_BY_NAME by warning1<PsiElement, String>()
    val JVM_ANNOTATION_WITHOUT_EFFECT by warning1<PsiElement, String>()
    val INT_HAS_64_BITS by warning1<PsiElement, String>()
    val TAILREC_ALLOCATES by warning1<PsiElement, String>()
    val TYPED_EQUALS_NOT_USED by warning0<PsiElement>(SourceElementPositioningStrategies.DECLARATION_NAME)

    override fun getRendererFactory(): BaseDiagnosticRendererFactory = Messages

    private object Messages : BaseDiagnosticRendererFactory() {
        override val MAP: KtDiagnosticFactoryToRendererMap by KtDiagnosticFactoryToRendererMap("gokotlin") { map ->
            map.put(VALUE_CLASS_READ_BY_NAME, "{0}", CommonRenderers.STRING)
            map.put(JVM_ANNOTATION_WITHOUT_EFFECT, "{0}", CommonRenderers.STRING)
            map.put(INT_HAS_64_BITS, "{0}", CommonRenderers.STRING)
            map.put(TAILREC_ALLOCATES, "{0}", CommonRenderers.STRING)
            map.put(TYPED_EQUALS_NOT_USED, "'==' does not call this function: it compares the properties of the value class. Override 'equals(other: Any?)' and 'hashCode()' to decide which values are equal")
        }
    }
}
