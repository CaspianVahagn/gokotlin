package gokotlin.frontend

import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.KtSourceElement
import org.jetbrains.kotlin.diagnostics.KtDiagnostic
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters1
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters2
import org.jetbrains.kotlin.diagnostics.KtDiagnosticWithParameters3
import org.jetbrains.kotlin.diagnostics.Severity as KSeverity
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.getStringArgument
import org.jetbrains.kotlin.fir.declarations.toAnnotationClassIdSafe
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirFunctionCall
import org.jetbrains.kotlin.fir.resolve.typeParameterSymbol
import org.jetbrains.kotlin.fir.types.ConeReceiverInfo
import org.jetbrains.kotlin.fir.types.resolvedType
import org.jetbrains.kotlin.fir.types.ConeIntegerLiteralType
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.resolve.fullyExpandedType
import org.jetbrains.kotlin.fir.resolve.providers.symbolProvider
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.name.CallableId
import org.jetbrains.kotlin.name.ClassId
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.fir.analysis.diagnostics.FirErrors
import org.jetbrains.kotlin.fir.analysis.getSourceForImportSegment
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirImport
import org.jetbrains.kotlin.fir.expressions.FirAnonymousFunctionExpression
import org.jetbrains.kotlin.fir.expressions.FirCallableReferenceAccess
import org.jetbrains.kotlin.fir.expressions.FirPropertyAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirResolvedQualifier
import org.jetbrains.kotlin.fir.symbols.impl.FirTypeAliasSymbol
import org.jetbrains.kotlin.fir.references.FirNamedReference
import org.jetbrains.kotlin.fir.references.isError
import org.jetbrains.kotlin.fir.types.ConeClassLikeType
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeTypeParameterType
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.FirUserTypeRef
import org.jetbrains.kotlin.fir.types.hasError
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.name.Name
import org.jetbrains.kotlin.name.render
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-199: the messages of the import-related errors, decided on the diagnostic's factory and typed parameters and on the FIR tree of the file (its imports with their
 * segments' source ranges, the receivers of qualified accesses, the qualifiers of a type), never on the source text or on Kotlin's rendered message. Before P-199 the
 * driver did this with regexes over the source line of a diagnostic and over its message; the rules and their messages are the same:
 *
 * - P-60: an unbound Go package. `import go.compress.nosuch.newReader as r`, a qualified `go.nosuch.f()` or a type `go.nosuch.T` whose package the binder did not bind
 *   leaves the frontend with an error at the `go` of the name (`UNRESOLVED_IMPORT` / `UNRESOLVED_REFERENCE` `'go'`, or `FUNCTION_CALL_EXPECTED` `'go'` when `go` is
 *   the `go { }` of package `kotlin`): the message names the Go path instead (`the Go package of 'go.nosuch.f' is not bound: ...`, same position). The name is the
 *   import's name, the qualifiers of the type, or the chain of `.name` accesses on the `go` up to the first call. The other errors at a name of that chain (`No value
 *   passed for parameter 'block'` of `go`, `Unresolved reference 'nosuch' on receiver of type 'Unit'`) are its consequences and dropped.
 * - P-165: `import go.hash` (also with an alias) names a Go package that has no qualifier (P-295, ADR-0051: since then only a package with types only, or one whose
 *   qualifier would clash; `import go.crypto.sha256` resolves): `PACKAGE_CANNOT_BE_IMPORTED` gets the two forms that work, and the
 *   `UNRESOLVED_REFERENCE` of each use of the imported name in the file is dropped (a receiver-less access, the first name of a type; not `x.sha256`).
 * - P-148 / P-162: `Unresolved reference 'GoTags'.` without receiver (or an unresolved import of that name) gets the import of the gokotlin library package, or of the
 *   Go binding, that declares it ([LibraryNames.packagesOf], [LibraryNames.goPackagesOf]).
 * - P-180: an unresolved last name of an import directive that a default-imported package declares (`import gokotlin.concurrent.Chan`) says that it needs no import
 *   (with an alias: the import that works).
 * - P-187: `Unresolved reference 'withCancel' on receiver of type 'Context'.` gets the import of the library package that declares `withCancel` as an extension of
 *   `Context` ([LibraryNames.extensionPackagesOf]).
 * - P-240 (GK-061): `Unresolved reference 'FileHeader' on receiver of type 'File'.` of a bound Go type (a class of a `go.*` package) whose member has that Go name
 *   (`@GoName(name = "FileHeader")`, the class or one of its supertypes) names the Kotlin member: `(the embedded Go field FileHeader is 'fileHeader')`.
 * - P-441 (MQ-011): `Unresolved reference 'closeResult' on receiver of type 'Conn'.` of a bound Go type gets the import of the extension function that the stub of the type,
 *   or of one of its supertypes, declares (`import go.net.closeResult`).
 * - P-240 (GK-071): an unresolved `onTimeout` in the block of `select` (or on a `SelectScope`) names the Go timeout case `onAfter(d) { }`.
 * - P-295 (ADR-0051): `json.Decoder` (a type, or its constructor `json.Decoder()`) after `import go.encoding.json`: the package qualifier has the package's functions,
 *   variables and constants only; when the Go package declares the type, the hint is its import (`import go.encoding.json.Decoder`).
 * - P-643 (GG-015): an unresolved name that the stub of a Go package leaves out (`import go.a.b.rename`, a name of a package imported with `.*` or as a qualifier, a member
 *   of a bound type) says so with the reason ([GoOmissions]).
 * - P-801: `contextOf<Log>()` and `context(log) { }` say that context parameters are not supported.
 *
 * Fail-safe: an unexpected tree or an exception while reading it leaves the diagnostics that need the tree as Kotlin reports them.
 */
internal object ImportDiagnostics {
    private const val GO = "go"
    private val INTEGERS = setOf(ClassId.fromString("kotlin/Int"), ClassId.fromString("kotlin/Long"))
    private val ARITHMETIC = setOf("plus", "minus", "times", "div", "rem")
    private val GO_NAME = ClassId.topLevel(FqName("gokotlin.GoName"))
    private val SELECT = CallableId(FqName("kotlin"), Name.identifier("select"))
    private val SELECT_SCOPE = ClassId.topLevel(FqName("kotlin.SelectScope"))

    private const val UNBOUND = "is not bound: no package of the standard library or of a module in go.mod is a prefix of this name (a misspelled package, or a module that go.mod does not require)"

    /** [diagnostics] (all of [file]; null: a file without FIR, such as a binding stub) without the consequences dropped here, each with its new message (null: Kotlin's). */
    fun rewrite(file: FirFile?, diagnostics: List<KtDiagnostic>, goModules: () -> List<String> = { emptyList() }): List<Pair<KtDiagnostic, String?>> {
        val tree = file?.let { f -> runCatching { Tree(f) }.getOrNull() }
        val messages: MutableMap<KtDiagnostic, String> = IdentityHashMap()
        val dropped: MutableSet<KtDiagnostic> = Collections.newSetFromMap(IdentityHashMap())
        if (tree != null) {
            for (d in diagnostics) {
                unboundGoName(d, tree)?.let { go ->
                    // P-451: a module of go.mod spelled differently is the better explanation than the general one
                    val meant = GoModuleHint.of(go.name.split('.').map { it.removeSurrounding("`") }, goModules())
                    messages[d] = "the Go package of '${go.name}' " + if (meant != null) "is not bound: $meant" else UNBOUND
                    dropped += diagnostics.filter { it !== d && rangeOf(it) in go.links }
                }
                // P-295: two Go package qualifiers with the same name (`import go.math.rand`, `import go.crypto.rand`): the conflict says which alias helps, the ambiguous uses go
                conflictingQualifier(d, tree, file)?.let { (import, name) ->
                    messages[d] = "${d.renderMessage()} (two Go packages are named $name: import one with an alias, import $import as <name>)"
                    val uses = tree.leading[name].orEmpty() + tree.selected[name].orEmpty()
                    dropped += diagnostics.filter { it !== d && it.factory != FirErrors.CONFLICTING_IMPORT && rangeOf(it) in uses }
                }
                goPackageAsQualifier(d, tree)?.let { (import, name) ->
                    messages[d] = "Go packages are imported with .* or by member: import $import.* or import $import.<member>"
                    val uses = tree.leading[name].orEmpty()
                    dropped += diagnostics.filter { it.factory == FirErrors.UNRESOLVED_REFERENCE && parameters(it).firstOrNull() == name && rangeOf(it) in uses }
                }
            }
        }
        val session = file?.let { f -> runCatching { f.moduleData.session }.getOrNull() }
        return diagnostics.filter { it !in dropped }.map { d -> d to (messages[d] ?: (tree?.let { goModuleHint(d, it, goModules) } ?: hint(d, tree, session))?.let { "${d.renderMessage()} ($it)" }) }
    }

    /** A Go name whose `go` failed: [name] as the source spells it (backticks only where Kotlin needs them), [links] the source ranges of its names. */
    private class GoName(val name: String, val links: List<Pair<Int, Int>>)

    /** What the rules read from the FIR of one file. */
    private class Tree(file: FirFile) {
        val imports: List<FirImport> = file.imports

        /** The names of the file that start with `go`, by the source range of that `go`: the imports, the outermost qualified accesses, the user types. */
        val goNames = HashMap<Pair<Int, Int>, GoName>()

        /** The source ranges of the names that start an unresolved access without explicit receiver or a user type (`sha256.new()`, `sha256.Digest`), by name. */
        val leading = HashMap<String, HashSet<Pair<Int, Int>>>()

        /** P-240 (GK-071): the source ranges of the calls of `kotlin.select` (with their block). */
        val selects = ArrayList<Pair<Int, Int>>()

        /** P-801: the source ranges of the unresolved name `context` of calls with a lambda (`context(log) { }`). */
        val contextBlocks = HashSet<Pair<Int, Int>>()

        /** P-295: the source ranges of the names selected on an unresolved receiver-less name (`intn` of `rand.intn(1)`), by that name. */
        val selected = HashMap<String, HashSet<Pair<Int, Int>>>()

        /** P-295: the source ranges of the names after a Go package qualifier (`Decoder` of `json.Decoder`) or after the whole name of a Go package, with its Kotlin package (`go.encoding.json`). */
        val afterQualifier = HashMap<Pair<Int, Int>, FqName>()

        /** P-645: the receiver and argument type of each failed `plus`, `minus`, `times`, `div` or `rem` with one argument, by the source range of its operator. */
        val operands = HashMap<Pair<Int, Int>, Pair<Set<ClassId>, ClassId>>()

        init {
            for (i in imports) {
                val segments = i.importedFqName?.pathSegments() ?: continue
                if (segments.size < 2 || segments[0].asString() != GO) continue
                val first = rangeOf(i.getSourceForImportSegment(segments.size - 1)) ?: continue
                goNames[first] = GoName(render(segments), listOf(first))
            }
            file.accept(Walker())
        }

        private inner class Walker : FirVisitorVoid() {
            override fun visitElement(element: FirElement) {
                when (element) {
                    is FirQualifiedAccessExpression -> access(element)
                    is FirUserTypeRef -> userType(element)
                    // the type as written, which an error type keeps (`acceptChildren` does not visit it)
                    is FirResolvedTypeRef -> element.delegatedTypeRef?.accept(this)
                    else -> {}
                }
                element.acceptChildren(this)
            }

            private fun access(e: FirQualifiedAccessExpression) {
                if (e is FirFunctionCall && ((e.calleeReference as? FirResolvedNamedReference)?.resolvedSymbol as? FirCallableSymbol<*>)?.callableId == SELECT) {
                    rangeOf(e.source)?.let { selects += it }
                }
                if (e is FirFunctionCall && e.calleeReference.isError()) operands(e)
                if (e is FirFunctionCall && e.calleeReference.isError() && e.calleeReference.name.asString() == "context" && e.argumentList.arguments.lastOrNull() is FirAnonymousFunctionExpression) {
                    rangeOf(e.calleeReference.source)?.let { contextBlocks += it }
                }
                if (e.explicitReceiver == null && e.calleeReference.isError()) {
                    val name = (e.calleeReference as? FirNamedReference)?.name?.asString()
                    val at = rangeOf(e.calleeReference.source)
                    if (name != null && at != null) leading.getOrPut(name) { HashSet() } += at
                }
                val inner = e.explicitReceiver as? FirQualifiedAccessExpression
                if (inner != null && inner.explicitReceiver == null && inner.calleeReference.isError()) {
                    val name = (inner.calleeReference as? FirNamedReference)?.name?.asString()
                    val at = rangeOf(e.calleeReference.source)
                    if (name != null && at != null) selected.getOrPut(name) { HashSet() } += at
                }
                // P-295: `json.Encoder(..)` whose receiver is the qualifier of a Go package (a typealias of a `go.*` package)
                val qualifier = e.explicitReceiver as? FirResolvedQualifier
                val aliasId = (qualifier?.qualifierSymbol as? FirTypeAliasSymbol)?.classId
                if (aliasId != null && e.calleeReference.isError() && aliasId.packageFqName.pathSegments().firstOrNull()?.asString() == GO) {
                    rangeOf(e.calleeReference.source)?.let { afterQualifier[it] = aliasId.asSingleFqName() }
                }
                if (qualifier != null && qualifier.relativeClassFqName == null && e.calleeReference.isError() && qualifier.packageFqName.pathSegments().firstOrNull()?.asString() == GO) {
                    rangeOf(e.calleeReference.source)?.let { afterQualifier[it] = qualifier.packageFqName }
                }
                // visited from the outside in: the first chain seen for a `go` is the longest
                val chain = chain(e) ?: return
                if (chain.size < 2) return
                val links = chain.map { rangeOf(it.calleeReference.source) ?: return }
                goNames.putIfAbsent(links[0], GoName(render(chain.map { (it.calleeReference as FirNamedReference).name }), links))
            }

            private fun operands(e: FirFunctionCall) {
                val name = e.calleeReference.name.asString()
                if (name !in ARITHMETIC) return
                val at = rangeOf(e.calleeReference.source) ?: return
                // an integer literal of a failed call has no type of its own yet: it may be an `Int` or a `Long`
                val receiver = if (e.explicitReceiver?.resolvedType is ConeIntegerLiteralType) INTEGERS else setOfNotNull(classOf(e.explicitReceiver))
                operands[at] = receiver to (classOf(e.argumentList.arguments.singleOrNull()) ?: return)
            }

            private fun classOf(e: FirExpression?): ClassId? = (e?.resolvedType as? ConeClassLikeType)?.lookupTag?.classId

            private fun userType(t: FirUserTypeRef) {
                val parts = t.qualifier
                parts.firstOrNull()?.let { p -> rangeOf(p.source)?.let { leading.getOrPut(p.name.asString()) { HashSet() } += it } }
                // P-295: `json.Decoder` with `json` the import of a `go.*` name (the qualifier of a Go package, if it is one, is decided with the session)
                if (parts.size >= 2) {
                    val first = parts[0].name
                    val import = imports.firstOrNull { i -> !i.isAllUnder && i.importedFqName?.pathSegments()?.firstOrNull()?.asString() == GO && (i.aliasName ?: i.importedFqName?.shortName()) == first }
                    val fq = import?.importedFqName
                    if (fq != null) rangeOf(parts[1].source)?.let { afterQualifier[it] = fq }
                }
                if (parts.size < 2 || parts[0].name.asString() != GO) return
                val first = rangeOf(parts[0].source) ?: return
                goNames.putIfAbsent(first, GoName(render(parts.map { it.name }), listOf(first)))
            }
        }

        /**
         * The accesses `go`, `go.a`, ..., [e] when [e] is a chain of `.name` selectors on a receiver-less `go`: each receiver a property access (a call ends the chain:
         * `go.a.f().g` is `go.a.f`), no safe call, operator, index or callable reference; null otherwise.
         */
        private fun chain(e: FirQualifiedAccessExpression): List<FirQualifiedAccessExpression>? {
            val ref = e.calleeReference as? FirNamedReference ?: return null
            val receiver = e.explicitReceiver
            if (receiver == null) return if (e is FirPropertyAccessExpression && ref.name.asString() == GO) listOf(e) else null
            if (e is FirCallableReferenceAccess) return null
            val src = e.source ?: return null
            if (src.kind != KtRealSourceElementKind || src.elementType != KtNodeTypes.DOT_QUALIFIED_EXPRESSION) return null
            if (ref.source?.elementType != KtNodeTypes.REFERENCE_EXPRESSION) return null
            val inner = receiver as? FirPropertyAccessExpression ?: return null
            return chain(inner)?.plus(e)
        }
    }

    /** P-60: the Go name of [d] when it is the error of a failed `go` that starts an import, a qualified access or a type of the file. */
    private fun unboundGoName(d: KtDiagnostic, tree: Tree): GoName? {
        if (d.severity != KSeverity.ERROR) return null
        if (d.factory != FirErrors.UNRESOLVED_IMPORT && d.factory != FirErrors.UNRESOLVED_REFERENCE && d.factory != FirErrors.FUNCTION_CALL_EXPECTED) return null
        if (parameters(d).firstOrNull() != GO) return null
        return tree.goNames[rangeOf(d)]
    }

    /** P-165: the Go package [d] reports as imported (rendered) and the name the file uses for it (the alias or the last name), or null. */
    private fun goPackageAsQualifier(d: KtDiagnostic, tree: Tree): Pair<String, String>? {
        if (d.severity != KSeverity.ERROR || d.factory != FirErrors.PACKAGE_CANNOT_BE_IMPORTED) return null
        val import = importOf(d, tree) ?: return null
        if (import.isAllUnder) return null
        val fq = import.importedFqName ?: return null
        val segments = fq.pathSegments()
        if (segments.size < 2 || segments[0].asString() != GO) return null
        return render(segments) to (import.aliasName ?: fq.shortName()).asString()
    }

    /** P-295: the Go package qualifier import (rendered) that [d] reports as conflicting, and its name; null when [d] is no such conflict. */
    private fun conflictingQualifier(d: KtDiagnostic, tree: Tree, file: FirFile?): Pair<String, String>? {
        if (d.severity != KSeverity.ERROR || d.factory != FirErrors.CONFLICTING_IMPORT) return null
        val import = importOf(d, tree) ?: return null
        val fq = import.importedFqName ?: return null
        if (import.isAllUnder || import.aliasName != null || fq.pathSegments().firstOrNull()?.asString() != GO) return null
        val session = file?.moduleData?.session ?: return null
        if (session.symbolProvider.getClassLikeSymbolByClassId(ClassId(fq, Name.identifier("package"))) == null) return null
        return render(fq.pathSegments()) to fq.shortName().asString()
    }

    /** P-451 (NG-011): the hint for an unresolved name of an import directive below `go` whose module `go.mod` requires under another Kotlin package ([GoModuleHint]). */
    private fun goModuleHint(d: KtDiagnostic, tree: Tree, goModules: () -> List<String>): String? {
        if (d.severity != KSeverity.ERROR || d.factory != FirErrors.UNRESOLVED_IMPORT && d.factory != FirErrors.UNRESOLVED_REFERENCE) return null
        val names = importOf(d, tree)?.importedFqName?.pathSegments()?.map { it.asString() } ?: return null
        if (names.firstOrNull() != GO) return null
        return GoModuleHint.of(names, goModules())
    }

    /** The hint of an unresolved reference or import (P-148, P-162, P-180, P-187, P-240, P-643), without parentheses, or null. */
    private fun hint(d: KtDiagnostic, tree: Tree?, session: FirSession?): String? {
        if (d.severity != KSeverity.ERROR) return null
        val params = parameters(d)
        if (d.factory == FirErrors.NONE_APPLICABLE) return runCatching { operatorImport(d, params.firstOrNull(), tree, session) }.getOrNull()
        val name = params.firstOrNull() as? String ?: return null
        return when (d.factory) {
            FirErrors.UNRESOLVED_REFERENCE -> {
                if (!(params.getOrNull(1) as? String).isNullOrBlank()) return null // `for operator '+'`
                val qualified = tree?.afterQualifier?.get(rangeOf(d))
                if (qualified != null && session != null) runCatching { qualifierType(session, qualified, name) }.getOrNull()?.let { return it }
                if (qualified != null && session != null) return runCatching { GoOmissions.inPackage(session, qualified, name) }.getOrNull()
                // the message names the receiver only when its type has no error (`FirDiagnosticRenderers.FOR_OPTIONAL_RECEIVER`)
                val receiver = (params.getOrNull(2) as? ConeReceiverInfo)?.type?.takeIf { !it.hasError() }
                if (receiver != null) {
                    val classId = (receiver as? ConeClassLikeType)?.lookupTag?.classId ?: return null
                    val cls = classId.shortClassName.asString()
                    imports(LibraryNames.extensionPackagesOf(name, cls), name)
                        ?: session?.let { s -> runCatching { goMember(s, classId, name) }.getOrNull() }
                        ?: session?.let { s -> runCatching { goExtension(s, classId, name) }.getOrNull() }
                        ?: session?.let { s -> runCatching { omittedMember(s, receiver, name) }.getOrNull() }
                        ?: if (classId == SELECT_SCOPE) selectCase(name) else null
                } else {
                    omittedOfStarImport(tree, session, name) ?: libraryImport(name) ?: contextFunction(d, tree, name) ?: if (tree != null && insideSelect(d, tree)) selectCase(name) else null
                }
            }
            FirErrors.UNRESOLVED_IMPORT -> (tree?.let { defaultImported(d, name, it) }) ?: omittedImport(d, tree, session, name) ?: libraryImport(name)
            else -> null
        }
    }

    /**
     * P-318 (RW-08), P-645 (GG-017): `50 * Millisecond` with `import go.time.Millisecond` only, or `2.0 * v` without the import of the program's `operator fun Double.times(v: V)`.
     * Every candidate of the failed call is an operator of a number: the one for this value is declared in the package of the value's type (a Go package brings the
     * operators of its named number types), and a member import of the value or the type does not bring it in. No hint when that package declares none.
     */
    @OptIn(SymbolInternals::class)
    private fun operatorImport(d: KtDiagnostic, candidates: Any?, tree: Tree?, session: FirSession?): String? {
        val symbols = (candidates as? Collection<*>)?.takeIf { it.isNotEmpty() } ?: return null
        val name = symbols.map { s ->
            val id = ((s as? Pair<*, *>)?.first as? FirCallableSymbol<*>)?.callableId ?: return null
            if (id.classId?.packageFqName?.asString() != "kotlin") return null
            id.callableName
        }.distinct().singleOrNull() ?: return null
        val (receiver, argument) = tree?.operands?.get(rangeOf(d)) ?: return null
        val pkg = argument.packageFqName
        val declared = session?.symbolProvider?.getTopLevelFunctionSymbols(pkg, name)?.any { f ->
            receiverClass(f.fir) in receiver && (f.fir.valueParameters.singleOrNull()?.returnTypeRef?.coneType as? ConeClassLikeType)?.lookupTag?.classId == argument
        } == true
        if (!declared) return null
        val import = "import ${render(pkg.pathSegments() + name)}"
        return if (pkg.pathSegments().firstOrNull()?.asString() != GO) "the operator for ${argument.shortClassName.asString()} is declared in package ${pkg.asString()}: $import"
        else "a number times a value of a named Go integer type (`50 * Millisecond`) needs the operator of the Go package too: `$import` (the package of the constant), or `import ${render(pkg.pathSegments())}.*`"
    }

    /**
     * P-240 (GK-061): the hint for the Go name [name] used on the bound Go type [classId] (a class of a `go.*` package): the member of the class, or of one of its
     * supertypes, whose `@GoName(name = ...)` is [name], by its Kotlin name. A field through which other members are promoted (`via`) is the embedded one.
     */
    @OptIn(DirectDeclarationsAccess::class, SymbolInternals::class)
    private fun goMember(session: FirSession, classId: ClassId, name: String): String? {
        if (classId.packageFqName.pathSegments().firstOrNull()?.asString() != GO) return null
        val seen = HashSet<ClassId>()
        val queue = ArrayDeque(listOf(classId))
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!seen.add(id) || id.packageFqName.pathSegments().firstOrNull()?.asString() != GO) continue
            val cls = session.symbolProvider.getClassLikeSymbolByClassId(id)?.fir as? FirRegularClass ?: continue
            for (member in cls.declarations) {
                if (goName(member, session, "name") != name) continue
                return when (member) {
                    is FirProperty -> {
                        val embedded = cls.declarations.any { goName(it, session, "via") == name }
                        "the ${if (embedded) "embedded " else ""}Go field $name is '${member.name.render()}'"
                    }
                    is FirNamedFunction -> "the Go method $name is '${member.name.render()}()'"
                    else -> null
                }
            }
            for (t in cls.superTypeRefs) (t.coneType as? ConeClassLikeType)?.lookupTag?.classId?.let(queue::add)
        }
        return null
    }

    /**
     * P-441 (MQ-011): the import of [name], an extension function that the stub of a bound Go type declares for it (`closeResult`, the `Result` twin of a method of a Go
     * interface, or `use`): in the package of the receiver [classId], else in the package of a supertype.
     */
    @OptIn(SymbolInternals::class)
    private fun goExtension(session: FirSession, classId: ClassId, name: String): String? {
        val seen = HashSet<ClassId>()
        val queue = ArrayDeque(listOf(classId))
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!seen.add(id)) continue
            val cls = session.symbolProvider.getClassLikeSymbolByClassId(id)?.fir as? FirRegularClass ?: continue
            if (id.packageFqName.pathSegments().firstOrNull()?.asString() == GO) {
                val found = session.symbolProvider.getTopLevelFunctionSymbols(id.packageFqName, Name.identifier(name)).any { f -> receiverClass(f.fir) == id }
                if (found) return "an extension function of its Go package: import ${render(id.packageFqName.pathSegments() + Name.identifier(name))}"
            }
            for (t in cls.superTypeRefs) (t.coneType as? ConeClassLikeType)?.lookupTag?.classId?.let(queue::add)
        }
        return null
    }

    /** P-643: the hint for the unresolved last name [name] of an import directive that names a declaration of a Go package. */
    private fun omittedImport(d: KtDiagnostic, tree: Tree?, session: FirSession?, name: String): String? {
        if (tree == null || session == null) return null
        val fq = importOf(d, tree)?.takeIf { !it.isAllUnder }?.importedFqName ?: return null
        return if (fq.shortName().asString() == name) runCatching { GoOmissions.inPackage(session, fq.parent(), name) }.getOrNull() else null
    }

    /** P-643: the hint for the unresolved [name] without receiver of a file that imports a Go package with `.*`. */
    private fun omittedOfStarImport(tree: Tree?, session: FirSession?, name: String): String? {
        if (tree == null || session == null) return null
        return runCatching { tree.imports.firstNotNullOfOrNull { i -> i.importedFqName?.takeIf { i.isAllUnder }?.let { GoOmissions.inPackage(session, it, name) } } }.getOrNull()
    }

    /** P-643: the hint for the unresolved member [name] of a bound Go type, or of one of its supertypes. */
    @OptIn(SymbolInternals::class)
    private fun omittedMember(session: FirSession, receiver: ConeKotlinType, name: String): String? {
        val seen = HashSet<ClassId>()
        val queue = ArrayDeque(listOfNotNull((receiver.fullyExpandedType(session) as? ConeClassLikeType)?.lookupTag?.classId))
        while (queue.isNotEmpty()) {
            val id = queue.removeFirst()
            if (!seen.add(id) || id.packageFqName.pathSegments().firstOrNull()?.asString() != GO) continue
            val cls = session.symbolProvider.getClassLikeSymbolByClassId(id)?.fir as? FirRegularClass ?: continue
            GoOmissions.inClass(cls, name)?.let { return it }
            for (t in cls.superTypeRefs) (t.coneType as? ConeClassLikeType)?.lookupTag?.classId?.let(queue::add)
        }
        return null
    }

    /** The class of the extension receiver of [f], for a type parameter (`GoRes.use`) the class of its first bound. */
    @OptIn(SymbolInternals::class)
    private fun receiverClass(f: FirNamedFunction): ClassId? = when (val t = f.receiverParameter?.typeRef?.coneType) {
        is ConeClassLikeType -> t.lookupTag.classId
        is ConeTypeParameterType -> (t.lookupTag.typeParameterSymbol.fir.bounds.firstOrNull()?.coneType as? ConeClassLikeType)?.lookupTag?.classId
        else -> null
    }

    /** The argument [argument] of the `@gokotlin.GoName` of [d] (a member of a binding stub), or null. */
    private fun goName(d: FirDeclaration, session: FirSession, argument: String): String? =
        d.annotations.firstOrNull { it.toAnnotationClassIdSafe(session) == GO_NAME }?.getStringArgument(Name.identifier(argument))?.takeIf { it.isNotEmpty() }

    /**
     * P-295 (ADR-0051): the hint for the type [name] written after the qualifier of the Go package [pkg] (`json.Decoder`): the qualifier's object exists
     * (`` go.encoding.json.`package` ``) and the package declares [name] as a type; null otherwise.
     */
    private fun qualifierType(session: FirSession, pkg: FqName, name: String): String? {
        val provider = session.symbolProvider
        if (provider.getClassLikeSymbolByClassId(ClassId(pkg, Name.identifier("package"))) == null) return null
        if (provider.getClassLikeSymbolByClassId(ClassId(pkg, Name.identifier(name))) == null) return null
        return "a Go package qualifier has the package's functions, variables and constants; a type is imported by name: import ${render(pkg.pathSegments())}.${Name.identifier(name).render()}"
    }

    /** P-240 (GK-071): the Go `select` has no `onTimeout` (the kotlinx name): its timeout is the case `onAfter(d) { }` of `case <-time.After(d)`. */
    private fun selectCase(name: String): String? {
        if (name != "onTimeout") return null
        val import = imports(LibraryNames.extensionPackagesOf("onAfter", SELECT_SCOPE.shortClassName.asString()), "onAfter")
        return "use onAfter(d) { }, the Go time.After case" + (import?.let { ": $it" } ?: "")
    }

    /** P-801: `contextOf<Log>()` and `context(log) { }` of Kotlin's stdlib, which gokotlin does not have ([ContextParameters]). */
    private fun contextFunction(d: KtDiagnostic, tree: Tree?, name: String): String? = when {
        name == "contextOf" -> "context parameters are not supported: pass the value as an ordinary parameter and use it by name"
        name == "context" && tree != null && rangeOf(d) in tree.contextBlocks -> "context parameters are not supported: pass the value to the functions that need it, or use with(value) { } for its members"
        else -> null
    }

    /** True when [d] is reported inside a call of `kotlin.select`. */
    private fun insideSelect(d: KtDiagnostic, tree: Tree): Boolean {
        val (start, end) = rangeOf(d)
        return tree.selects.any { (s, e) -> s <= start && end <= e }
    }

    private fun libraryImport(name: String): String? = imports(LibraryNames.packagesOf(name).ifEmpty { LibraryNames.goPackagesOf(name) }, name)

    private fun imports(packages: List<String>, name: String): String? = if (packages.isEmpty()) null else packages.joinToString(" or ") { "import $it.$name" }

    /**
     * P-180: the hint for an unresolved import of [name] when [name] is the last name of the import (not a package segment before it: `import gokotlin.nosuch.Chan`)
     * and a default-imported package declares it.
     */
    private fun defaultImported(d: KtDiagnostic, name: String, tree: Tree): String? {
        val pkg = LibraryNames.defaultImportPackageOf(name) ?: return null
        val import = importOf(d, tree) ?: return null
        if (import.isAllUnder) return null
        val fq = import.importedFqName ?: return null
        if (fq.pathSegments().size < 2 || fq.shortName().asString() != name) return null
        if (rangeOf(import.getSourceForImportSegment(0)) != rangeOf(d)) return null
        val alias = import.aliasName
        return "$name is in package $pkg, which every file imports: " + if (alias != null) "import $pkg.$name as ${alias.render()}" else "no import needed"
    }

    /** The import directive of the file that holds [d]. */
    private fun importOf(d: KtDiagnostic, tree: Tree): FirImport? {
        val (start, end) = rangeOf(d)
        return tree.imports.firstOrNull { i -> val s = i.source; s != null && s.startOffset <= start && end <= s.endOffset }
    }

    /** The source range Kotlin reports [d] at (the one its line and column are computed from). */
    private fun rangeOf(d: KtDiagnostic): Pair<Int, Int> = d.firstRange.let { it.startOffset to it.endOffset }

    private fun rangeOf(s: KtSourceElement?): Pair<Int, Int>? = s?.let { it.startOffset to it.endOffset }

    private fun render(names: List<Name>): String = names.joinToString(".") { it.render() }

    private fun parameters(d: KtDiagnostic): List<Any?> = when (d) {
        is KtDiagnosticWithParameters1<*> -> listOf(d.a)
        is KtDiagnosticWithParameters2<*, *> -> listOf(d.a, d.b)
        is KtDiagnosticWithParameters3<*, *, *> -> listOf(d.a, d.b, d.c)
        else -> emptyList()
    }
}
