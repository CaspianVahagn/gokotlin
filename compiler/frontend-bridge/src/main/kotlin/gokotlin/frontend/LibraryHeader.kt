package gokotlin.frontend

import org.jetbrains.kotlin.KtFakeSourceElementKind
import org.jetbrains.kotlin.KtLightSourceElement
import org.jetbrains.kotlin.KtNodeTypes
import org.jetbrains.kotlin.KtRealSourceElementKind
import org.jetbrains.kotlin.com.intellij.lang.LighterASTNode
import org.jetbrains.kotlin.com.intellij.psi.TokenType
import org.jetbrains.kotlin.com.intellij.util.diff.FlyweightCapableTreeStructure
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.descriptors.Visibilities
import org.jetbrains.kotlin.fir.FirElement
import org.jetbrains.kotlin.fir.FirSession
import org.jetbrains.kotlin.fir.backend.FirMetadataSource
import org.jetbrains.kotlin.fir.declarations.DirectDeclarationsAccess
import org.jetbrains.kotlin.fir.declarations.FirAnonymousInitializer
import org.jetbrains.kotlin.fir.declarations.FirBackingField
import org.jetbrains.kotlin.fir.declarations.FirCallableDeclaration
import org.jetbrains.kotlin.fir.declarations.FirClassLikeDeclaration
import org.jetbrains.kotlin.fir.declarations.FirConstructor
import org.jetbrains.kotlin.fir.declarations.FirDeclaration
import org.jetbrains.kotlin.fir.declarations.FirEnumEntry
import org.jetbrains.kotlin.fir.declarations.FirField
import org.jetbrains.kotlin.fir.declarations.FirFile
import org.jetbrains.kotlin.fir.declarations.FirFunction
import org.jetbrains.kotlin.fir.declarations.FirMemberDeclaration
import org.jetbrains.kotlin.fir.declarations.FirNamedFunction
import org.jetbrains.kotlin.fir.declarations.FirProperty
import org.jetbrains.kotlin.fir.declarations.FirPropertyAccessor
import org.jetbrains.kotlin.fir.declarations.FirRegularClass
import org.jetbrains.kotlin.fir.declarations.FirTypeAlias
import org.jetbrains.kotlin.fir.declarations.FirTypeParameter
import org.jetbrains.kotlin.fir.declarations.FirTypeParameterRef
import org.jetbrains.kotlin.fir.declarations.FirValueParameter
import org.jetbrains.kotlin.fir.declarations.utils.isCompanion
import org.jetbrains.kotlin.fir.declarations.utils.isConst
import org.jetbrains.kotlin.fir.declarations.utils.isInline
import org.jetbrains.kotlin.fir.declarations.utils.isSealed
import org.jetbrains.kotlin.fir.declarations.utils.modality
import org.jetbrains.kotlin.fir.declarations.utils.visibility
import org.jetbrains.kotlin.fir.expressions.FirAnnotation
import org.jetbrains.kotlin.fir.expressions.FirAnonymousObjectExpression
import org.jetbrains.kotlin.fir.expressions.FirCollectionLiteral
import org.jetbrains.kotlin.fir.expressions.FirExpression
import org.jetbrains.kotlin.fir.expressions.FirGetClassCall
import org.jetbrains.kotlin.fir.expressions.FirLiteralExpression
import org.jetbrains.kotlin.fir.expressions.FirQualifiedAccessExpression
import org.jetbrains.kotlin.fir.expressions.FirResolvedQualifier
import org.jetbrains.kotlin.fir.expressions.FirVarargArgumentsExpression
import org.jetbrains.kotlin.fir.references.FirResolvedNamedReference
import org.jetbrains.kotlin.fir.references.toResolvedCallableSymbol
import org.jetbrains.kotlin.fir.resolve.toSymbol
import org.jetbrains.kotlin.fir.scopes.impl.typeAliasConstructorInfo
import org.jetbrains.kotlin.fir.symbols.FirBasedSymbol
import org.jetbrains.kotlin.fir.symbols.SymbolInternals
import org.jetbrains.kotlin.fir.symbols.impl.FirCallableSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirConstructorSymbol
import org.jetbrains.kotlin.fir.symbols.impl.FirEnumEntrySymbol
import org.jetbrains.kotlin.fir.types.ConeCapturedType
import org.jetbrains.kotlin.fir.types.ConeClassLikeType
import org.jetbrains.kotlin.fir.types.ConeDefinitelyNotNullType
import org.jetbrains.kotlin.fir.types.ConeFlexibleType
import org.jetbrains.kotlin.fir.types.ConeIntersectionType
import org.jetbrains.kotlin.fir.types.ConeKotlinType
import org.jetbrains.kotlin.fir.types.ConeKotlinTypeProjection
import org.jetbrains.kotlin.fir.types.ConeTypeParameterType
import org.jetbrains.kotlin.fir.types.ConeTypeProjection
import org.jetbrains.kotlin.fir.types.FirResolvedTypeRef
import org.jetbrains.kotlin.fir.types.abbreviatedType
import org.jetbrains.kotlin.fir.types.classId
import org.jetbrains.kotlin.fir.types.coneType
import org.jetbrains.kotlin.fir.types.contextParameterNumberForFunctionType
import org.jetbrains.kotlin.fir.types.customAnnotations
import org.jetbrains.kotlin.fir.types.functionTypeKind
import org.jetbrains.kotlin.fir.types.isAny
import org.jetbrains.kotlin.fir.types.isExtensionFunctionType
import org.jetbrains.kotlin.fir.types.isMarkedNullable
import org.jetbrains.kotlin.fir.unwrapFakeOverrides
import org.jetbrains.kotlin.fir.visitors.FirVisitorVoid
import org.jetbrains.kotlin.builtins.functions.FunctionTypeKind
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrMetadataSourceOwner
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.name.ClassIdBasedLocality
import org.jetbrains.kotlin.name.FqName
import org.jetbrains.kotlin.name.StandardClassIds
import org.jetbrains.kotlin.types.ConstantValueKind
import org.jetbrains.kotlin.fir.types.ProjectionKind
import org.jetbrains.kotlin.util.getChildren
import java.util.Collections
import java.util.IdentityHashMap

/**
 * P-198b (ADR-0045, amendments "Amended for P-198" and "Amended in P-198b"): the header of a gokotlin library, the `.kt` form that a program's frontend analyses in place of the library's sources.
 * One [HeaderFile] per library source, in the order of the sources. The Kotlin part is decided by the library's FIR (what is kept, which bodies, which types are written out);
 * the Go names of the declarations come from the library's backend run, after the frontend: [HeaderFile.text] asks for them per IR declaration.
 */
class LibraryHeader internal constructor(val files: List<HeaderFile>)

/** The header of the library source [source] (its path as the frontend names it). */
class HeaderFile internal constructor(val source: String, private val pieces: List<Any>) {
    /**
     * The text of the header. [names] gives the Go names of an IR declaration of the library, as `role=Name` strings in a fixed order (the backend's naming, ADR-0045
     * amendment "Amended in P-198b"); a declaration that has none gets no `@GoHeaderNames`. [effects] (P-693) are the strings of the file's `@GoHeaderEffects`, which is left out without any.
     */
    fun text(names: (IrDeclaration) -> List<String>, effects: List<String> = emptyList()): String = buildString {
        for ((i, p) in pieces.withIndex()) when (p) {
            is String -> {
                append(p)
                // the first piece is what the writer puts in front of the source ([HeaderWriter]'s prolog), which ends with `@file:...GoHeader`
                if (i == 0 && effects.isNotEmpty()) append("@file:gokotlin.internal.GoHeaderEffects(").append(effects.joinToString(", ") { HeaderWriter.quote(it) }).append(")\n")
            }
            is HeaderSlot -> {
                val all = p.parts.flatMap { (prefix, d) -> names(d).map { prefix + it } }
                if (all.isNotEmpty()) append("@gokotlin.internal.GoHeaderNames(").append(all.joinToString(", ") { HeaderWriter.quote(it) }).append(") ")
            }
        }
    }

    /** The IR declarations whose names the header records, in text order (tests). */
    val declarations: List<IrDeclaration> get() = pieces.filterIsInstance<HeaderSlot>().flatMap { s -> s.parts.map { it.second } }
}

/** Where a `@GoHeaderNames` goes: the IR declarations whose Go names it lists, each with a role prefix (`copy.` for the generated `copy` of a data class). */
internal class HeaderSlot(val parts: List<Pair<String, IrDeclaration>>)

/**
 * Writes the [LibraryHeader] in two steps. [draft] runs on the FIR of the library's files after a successful resolve and before fir2ir (which drops the FIR bodies): it
 * decides what is kept (the Q1 table of docs/research/2026-12-p198-header-spike.md) and cuts the source text along the light-tree nodes that the FIR declarations point to;
 * nothing is chosen by scanning text. [finish] runs after fir2ir and ties each declaration of the header to the IR declaration that fir2ir made of it ([FirMetadataSource]).
 *
 * What is kept: every declaration that is not `private` (public, protected, `internal` with its modifier, so that a program still gets ADR-0045 #5's error), in a kept container;
 * every direct subclass of a sealed class of the library; and every `private` declaration that kept text names (a default argument, an `inline` body, a signature, a supertype,
 * an annotation argument), transitively; and the private companion of a class that can have subclasses, which start it (P-880). Bodies are dropped except `inline` ones and the initialisers of `const val`; a member of an interface that had a body keeps
 * `{ kotlin.TODO() }` (it stays a default method), an accessor that had a body keeps `= kotlin.TODO()` / `{}` (it stays an accessor: the property is read through methods,
 * not as a field). A type that the dropped body or initialiser decided is written out ([TypeText]), with its type-alias abbreviation and type annotations. Imports stay,
 * except one that names only declarations the header drops (a file's own private declaration).
 */
@OptIn(DirectDeclarationsAccess::class, SymbolInternals::class)
internal object HeaderWriter {
    /** The suppressions the cut shapes need: bodyless functions, uninitialised properties. */
    val SUPPRESSED = listOf(
        "NON_ABSTRACT_FUNCTION_WITH_NO_BODY", "NON_MEMBER_FUNCTION_NO_BODY", "MUST_BE_INITIALIZED", "MUST_BE_INITIALIZED_OR_BE_ABSTRACT",
        "MUST_BE_INITIALIZED_OR_FINAL_OR_ABSTRACT", "MUST_BE_INITIALIZED_OR_BE_FINAL", "UNREACHABLE_CODE", "NOTHING_TO_INLINE", "UNUSED_PARAMETER",
    )

    class Draft(val files: List<DraftFile>, val problems: List<Problem>)

    class DraftFile(val path: String, val text: String, val edits: List<Edit>)

    /** Replace [start, end) of the text by [text]; a slot ([slot] non-null) inserts the `@GoHeaderNames` of those FIR declarations. */
    class Edit(val start: Int, val end: Int, val text: String, val slot: List<Pair<String, FirDeclaration>>? = null, val order: Int = 0)

    /** A declaration the header cannot write (a type Kotlin source cannot spell): an error of the header at [offset] of [path]. */
    class Problem(val path: String, val text: String, val offset: Int, val message: String)

    /** Kotlin source of the character [c] as a character literal. */
    fun charLiteral(c: Char): String = when (c) {
        '\\' -> "'\\\\'"; '\'' -> "'\\''"; '\n' -> "'\\n'"; '\r' -> "'\\r'"; '\t' -> "'\\t'"; '\b' -> "'\\b'"
        else -> if (c < ' ' || c.isSurrogate()) "'\\u%04x'".format(c.code) else "'$c'"
    }

    /** Kotlin source of the string [s] as a string literal. */
    fun quote(s: String): String = buildString {
        append('"')
        for (c in s) when (c) {
            '\\' -> append("\\\\"); '"' -> append("\\\""); '$' -> append("\\$")
            '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t"); '\b' -> append("\\b")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }

    // ------------------------------------------------------------ step 1: FIR

    fun draft(files: List<FirFile>): Draft {
        val index = Index()
        for (f in files) for (d in f.declarations) index.add(d, null, f)
        val keep = Keep(index)
        keep.run()
        val problems = ArrayList<Problem>()
        // an import of a declaration that the header drops (a file's own private declaration) would not resolve in the header; one that also names a kept declaration
        // (an overload) or names anything outside the header files stays
        val keptNames = HashSet<FqName>()
        val droppedNames = HashSet<FqName>()
        for (d in index.parent.keys) fqName(d)?.let { if (d in keep.kept) keptNames += it else droppedNames += it }
        val unresolved = droppedNames - keptNames
        val out = files.mapNotNull { f -> FileCut(f, index, keep, problems, unresolved).cut() }
        return Draft(out, problems)
    }

    /** The member-level declarations of the header files: their container (a class, an enum entry with a body; null at the top level) and file, the members of a container. */
    private class Index {
        val parent = IdentityHashMap<FirDeclaration, FirDeclaration?>()
        val file = IdentityHashMap<FirDeclaration, FirFile>()
        val members = IdentityHashMap<FirDeclaration, MutableList<FirDeclaration>>()
        /** The direct subclasses of each sealed class of the header files, in declaration order. */
        val inheritors = IdentityHashMap<FirRegularClass, MutableList<FirRegularClass>>()
        private val classes = ArrayList<FirRegularClass>()

        fun add(d: FirDeclaration, owner: FirDeclaration?, f: FirFile) {
            parent[d] = owner
            file[d] = f
            if (owner != null) members.getOrPut(owner) { ArrayList() } += d
            when (d) {
                is FirRegularClass -> { classes += d; val _ = members.getOrPut(d) { ArrayList() }; for (m in d.declarations) add(m, d, f) }
                is FirEnumEntry -> (d.initializer as? FirAnonymousObjectExpression)?.anonymousObject?.let { o ->
                    val _ = members.getOrPut(d) { ArrayList() }
                    for (m in o.declarations) if (m !is FirConstructor) add(m, d, f)
                }
                else -> {}
            }
        }

        fun sealedEdges(session: (FirDeclaration) -> FirSession) {
            for (c in classes) for (t in c.superTypeRefs) {
                val s = (t.coneType as? ConeClassLikeType)?.lookupTag?.toSymbol(session(c))?.fir as? FirRegularClass ?: continue
                if (s.isSealed && s in parent) inheritors.getOrPut(s) { ArrayList() } += c
            }
        }
    }

    /** The name an import can give [d]: of a class or type alias, or of a callable (a member's is its class's name and its own). */
    private fun fqName(d: FirDeclaration): FqName? = when (d) {
        is FirClassLikeDeclaration -> d.symbol.classId.asSingleFqName()
        is FirCallableDeclaration -> d.symbol.callableId?.asSingleFqName()
        else -> null
    }

    /** True when [d] has text of its own in the source (not a declaration that the frontend generates). */
    fun real(d: FirDeclaration): Boolean {
        val k = d.source?.kind ?: return false
        return k is KtRealSourceElementKind || (d is FirProperty && k == KtFakeSourceElementKind.PropertyFromParameter)
    }

    private fun isPrivate(d: FirDeclaration): Boolean =
        (d as? FirMemberDeclaration)?.visibility.let { it == Visibilities.Private || it == Visibilities.PrivateToThis || it == Visibilities.Local }

    /** True when an `inline` body of [d] (a function, or an accessor of an inline property) is kept. */
    private fun keepsBody(d: FirDeclaration, property: FirProperty? = null): Boolean = when (d) {
        is FirNamedFunction -> d.isInline
        is FirPropertyAccessor -> d.isInline || property?.isInline == true
        else -> false
    }

    /** The set of kept declarations: the visible ones and the sealed subclasses, then what their kept text names ([refs]), to a fixpoint (each declaration is queued once). */
    private class Keep(val index: Index) {
        val kept: MutableSet<FirDeclaration> = Collections.newSetFromMap(IdentityHashMap())
        private val queue = ArrayDeque<FirDeclaration>()
        /** P-880: the private companions that are kept only because a subclass starts them, so without their members. */
        private val startedOnly: MutableSet<FirDeclaration> = Collections.newSetFromMap(IdentityHashMap())

        fun run() {
            index.sealedEdges { it.moduleData.session }
            // the result is a fixpoint and does not depend on the order in which declarations are queued
            for ((d, owner) in index.parent) if (owner == null && !isPrivate(d) && real(d)) keep(d)
            while (queue.isNotEmpty()) {
                val d = queue.removeFirst()
                val session = d.moduleData.session
                refs(d, session) { sym -> target(sym)?.let(::keep) }
            }
        }

        fun keep(d: FirDeclaration) {
            if (!kept.add(d) && !startedOnly.remove(d)) return
            index.parent[d]?.let(::keep)
            queue += d
            for (m in index.members[d].orEmpty()) if (byDefault(m)) keep(m) else if (d is FirRegularClass && m is FirRegularClass) keepStart(d, m)
            if (d is FirRegularClass) for (s in index.inheritors[d].orEmpty()) keep(s)
        }

        /**
         * P-880: the first use of a subclass starts the companion [comp] of [c], also a private one: the header has to record its Go names. P-884: so does a constructor call of the program, in front of
         * its arguments. P-886: and a read of an entry of an enum.
         */
        private fun keepStart(c: FirRegularClass, comp: FirRegularClass) {
            if (!comp.isCompanion || c.classKind != ClassKind.CLASS && c.classKind != ClassKind.ENUM_CLASS) return
            if (c.classKind == ClassKind.CLASS && c.modality == Modality.FINAL && index.members[c].orEmpty().none { it is FirConstructor && it.valueParameters.isNotEmpty() && !isPrivate(it) }) return
            if (comp.superTypeRefs.any { !it.coneType.isAny }) keep(comp) // what it overrides belongs to it
            else if (kept.add(comp)) { startedOnly += comp; queue += comp }
        }

        /** A member that a kept container keeps without being named: not private (an enum entry and the primary constructor always), with text of its own. */
        private fun byDefault(m: FirDeclaration): Boolean = when {
            m is FirAnonymousInitializer || m is FirField -> false
            m is FirEnumEntry -> real(m)
            m is FirConstructor && m.isPrimary -> true
            else -> real(m) && !isPrivate(m)
        }

        /** The declaration of the header files behind [sym] (the declared member of a fake override, the property of an accessor or a backing field), null for any other. */
        private fun target(sym: FirBasedSymbol<*>): FirDeclaration? {
            val s = if (sym is FirCallableSymbol<*>) sym.unwrapFakeOverrides() else sym
            val d = when (val fir = s.fir) {
                is FirPropertyAccessor -> fir.propertySymbol.fir
                is FirBackingField -> fir.propertySymbol.fir
                is FirValueParameter -> null
                else -> fir
            } ?: return null
            return d.takeIf { it in index.parent }
        }
    }

    /**
     * Every symbol that the kept text of [d] names, to [out]: its annotations, type parameters, receiver, context parameters, parameters (with their defaults), result
     * type (written or inferred), supertypes and the arguments of the supertype call, `by` delegates of a class, the arguments of an enum entry, the initialiser of a `const val`
     * and every kept `inline` body. Members are declarations of their own. A constructor call through a type alias names the alias too.
     */
    private fun refs(d: FirDeclaration, session: FirSession, out: (FirBasedSymbol<*>) -> Unit) {
        val v = Refs(session, out)
        fun typeParams(list: List<FirTypeParameterRef>) { for (t in list) (t as? FirTypeParameter)?.let { tp -> tp.annotations.forEach(v::visit); tp.bounds.forEach(v::visit) } }
        fun function(f: FirFunction, body: Boolean) {
            f.annotations.forEach(v::visit)
            typeParams(f.typeParameters)
            f.receiverParameter?.let { r -> r.annotations.forEach(v::visit); v.visit(r.typeRef) }
            f.contextParameters.forEach(v::visit)
            for (p in f.valueParameters) { p.annotations.forEach(v::visit); v.visit(p.returnTypeRef); p.defaultValue?.let(v::visit) }
            v.visit(f.returnTypeRef)
            if (f is FirConstructor) f.delegatedConstructor?.let(v::visit)
            if (body) f.body?.let(v::visit)
        }
        when (d) {
            is FirNamedFunction -> function(d, keepsBody(d))
            is FirConstructor -> function(d, false)
            is FirProperty -> {
                d.annotations.forEach(v::visit)
                d.backingField?.annotations?.forEach(v::visit)
                typeParams(d.typeParameters)
                d.receiverParameter?.let { r -> r.annotations.forEach(v::visit); v.visit(r.typeRef) }
                d.contextParameters.forEach(v::visit)
                v.visit(d.returnTypeRef)
                if (d.isConst) d.initializer?.let(v::visit)
                for (a in listOfNotNull(d.getter, d.setter)) if (real(a)) function(a, keepsBody(a, d))
            }
            is FirRegularClass -> {
                d.annotations.forEach(v::visit)
                typeParams(d.typeParameters)
                d.superTypeRefs.forEach(v::visit)
                d.contextParameters.forEach(v::visit)
                for (m in d.declarations) if (m is FirField) m.initializer?.let(v::visit) // `: I by impl`
            }
            is FirEnumEntry -> {
                d.annotations.forEach(v::visit)
                when (val i = d.initializer) {
                    is FirAnonymousObjectExpression -> for (c in i.anonymousObject.declarations) if (c is FirConstructor) c.delegatedConstructor?.let(v::visit)
                    null -> {}
                    else -> v.visit(i)
                }
            }
            is FirTypeAlias -> { d.annotations.forEach(v::visit); typeParams(d.typeParameters); v.visit(d.expandedTypeRef) }
            else -> {}
        }
    }

    /** Collects the symbols that FIR resolved in an element: references (calls, reads, callable references, constructor calls), qualifiers and every class of a type. */
    private class Refs(val session: FirSession, val out: (FirBasedSymbol<*>) -> Unit) : FirVisitorVoid() {
        fun visit(e: FirElement) = e.accept(this)

        override fun visitElement(element: FirElement) {
            when (element) {
                is FirResolvedNamedReference -> symbol(element.resolvedSymbol)
                is FirResolvedQualifier -> element.qualifierSymbol?.let(::symbol)
                is FirResolvedTypeRef -> type(element.coneType)
                else -> {}
            }
            element.acceptChildren(this)
        }

        private fun symbol(s: FirBasedSymbol<*>) {
            out(s)
            if (s is FirConstructorSymbol) s.typeAliasConstructorInfo?.let { info -> out(info.typeAliasSymbol); out(info.originalConstructor.symbol) }
        }

        fun type(t: ConeKotlinType) {
            when (t) {
                is ConeClassLikeType -> {
                    t.lookupTag.toSymbol(session)?.let(out)
                    for (a in t.typeArguments) (a as? ConeKotlinTypeProjection)?.type?.let(::type)
                }
                is ConeDefinitelyNotNullType -> type(t.original)
                is ConeFlexibleType -> { type(t.lowerBound); type(t.upperBound) }
                is ConeIntersectionType -> t.intersectedTypes.forEach(::type)
                else -> {}
            }
            t.abbreviatedType?.let(::type)
            for (a in t.customAnnotations) a.accept(this)
        }
    }

    /** The edits of one header file. */
    private class FileCut(val file: FirFile, val index: Index, val keep: Keep, val problems: MutableList<Problem>, val unresolved: Set<FqName>) {
        private val source = file.source as? KtLightSourceElement
        private val tree: FlyweightCapableTreeStructure<LighterASTNode>? = source?.treeStructure
        private val text: String = tree?.let { it.toString(it.root).toString() } ?: ""
        private val path = file.sourceFile?.path ?: file.name
        private val session = file.moduleData.session
        private val edits = ArrayList<Edit>()
        private var order = 0

        fun cut(): DraftFile? {
            if (tree == null) { problems += Problem(path, text, 0, "the header of this file cannot be written: the frontend kept no syntax tree of it"); return null }
            prolog()
            for (i in file.imports) if (!i.isAllUnder && i.importedFqName in unresolved) node(i)?.let(::remove)
            for (d in file.declarations) declaration(d)
            val sorted = edits.sortedWith(compareBy<Edit>({ it.start }, { it.end }, { it.order }))
            // the cuts never overlap (a removed declaration is not cut further); a second cut inside a first would lose or repeat text
            var reach = 0
            for (e in sorted) {
                if (e.start < reach) { problems += Problem(path, text, e.start, "internal error of the library header: two cuts overlap at offset ${e.start}"); return null }
                reach = maxOf(reach, e.end)
            }
            return DraftFile(path, text, sorted)
        }

        private fun edit(start: Int, end: Int, replacement: String, slot: List<Pair<String, FirDeclaration>>? = null) { edits += Edit(start, end, replacement, slot, order++) }

        private fun problem(d: FirDeclaration, message: String) { problems += Problem(path, text, d.source?.startOffset ?: 0, message) }

        // ---- light tree

        private fun node(d: FirElement): LighterASTNode? = (d.source as? KtLightSourceElement)?.lighterASTNode
        private fun kids(n: LighterASTNode): List<LighterASTNode> = n.getChildren(tree!!)
        private fun trivia(n: LighterASTNode) = n.tokenType == TokenType.WHITE_SPACE || n.tokenType in KtTokens.COMMENTS

        /** Where the declaration [n] starts after its KDoc: the slot of its `@GoHeaderNames`. */
        private fun declStart(n: LighterASTNode): Int = kids(n).firstOrNull { !trivia(it) }?.startOffset ?: n.startOffset

        /** The start of the white space right before [kids][i] (comments stay), or its own start. */
        private fun before(kids: List<LighterASTNode>, i: Int): Int {
            var j = i
            while (j > 0 && kids[j - 1].tokenType == TokenType.WHITE_SPACE) j--
            return kids[j].startOffset
        }

        /** [start, end) widened to whole lines when nothing else is on them (a removed declaration leaves no blank line). */
        private fun lines(start: Int, end: Int): Pair<Int, Int> {
            var s = start
            while (s > 0 && (text[s - 1] == ' ' || text[s - 1] == '\t')) s--
            var e = end
            while (e < text.length && (text[e] == ' ' || text[e] == '\t' || text[e] == '\r')) e++
            return if ((s == 0 || text[s - 1] == '\n') && (e == text.length || text[e] == '\n')) s to minOf(e + 1, text.length) else start to end
        }

        private fun remove(n: LighterASTNode) { val (s, e) = lines(n.startOffset, n.endOffset); edit(s, e, "") }

        // ---- the file

        /** The marker and the suppressions; an existing `@file:Suppress` gets them added (the annotation is not repeatable). */
        private fun prolog() {
            val names = SUPPRESSED.joinToString(", ") { quote(it) }
            val suppress = file.annotations.firstOrNull { it.annotationTypeRef.coneType.classId == StandardClassIds.Annotations.Suppress && it.source?.kind is KtRealSourceElementKind }
            val args = suppress?.let(::node)?.let { n -> kids(n).firstOrNull { it.tokenType == KtNodeTypes.VALUE_ARGUMENT_LIST } }
            val head = StringBuilder("// gokt library header of ${path.substringAfterLast('/')} (ADR-0045, P-198b): generated by the compiler, do not edit\n")
            if (args != null) edit(args.startOffset + 1, args.startOffset + 1, "$names, ") else head.append("@file:Suppress($names)\n")
            head.append("@file:gokotlin.internal.GoHeader\n")
            edit(0, 0, head.toString())
        }

        /** A declaration of the file or of a kept container: removed, or kept and cut. */
        private fun declaration(d: FirDeclaration, owner: FirDeclaration? = null) {
            if (!real(d)) return
            val n = node(d) ?: return
            if (d !in keep.kept) {
                // the primary constructor and the properties it declares are part of the class header
                if (d is FirConstructor && d.isPrimary || d is FirProperty && d.source?.kind == KtFakeSourceElementKind.PropertyFromParameter) return
                remove(n)
                return
            }
            val inInterface = (owner as? FirRegularClass)?.classKind == ClassKind.INTERFACE
            when (d) {
                is FirRegularClass -> {
                    val primary = d.declarations.firstOrNull { it is FirConstructor && it.isPrimary }
                    edit(declStart(n), declStart(n), "", listOf("" to d) + listOfNotNull(primary?.let { "" to it }))
                    for (m in d.declarations) declaration(m, d)
                }
                is FirEnumEntry -> {
                    edit(declStart(n), declStart(n), "", listOf("" to d))
                    (d.initializer as? FirAnonymousObjectExpression)?.anonymousObject?.let { o -> for (m in o.declarations) if (m !is FirConstructor) declaration(m, d) }
                }
                is FirNamedFunction -> function(d, n, inInterface)
                is FirProperty -> property(d, n)
                is FirConstructor -> if (!d.isPrimary) {
                    edit(declStart(n), declStart(n), "", listOf("" to d))
                    val k = kids(n)
                    val i = k.indexOfFirst { it.tokenType == KtNodeTypes.BLOCK }
                    if (i >= 0) edit(before(k, i), k[i].endOffset, "")
                }
                is FirAnonymousInitializer -> remove(n)
                else -> {}
            }
        }

        private fun function(f: FirNamedFunction, n: LighterASTNode, inInterface: Boolean) {
            edit(declStart(n), declStart(n), "", listOf("" to f))
            if (keepsBody(f)) return
            val k = kids(n)
            val eq = k.indexOfFirst { it.tokenType == KtTokens.EQ }
            val block = k.indexOfFirst { it.tokenType == KtNodeTypes.BLOCK }
            val body = if (eq >= 0) eq else block
            if (body < 0) return
            if (eq >= 0) {
                val params = k.indexOfFirst { it.tokenType == KtNodeTypes.VALUE_PARAMETER_LIST }
                val typed = params >= 0 && k.drop(params + 1).takeWhile { it.tokenType != KtTokens.EQ }.any { it.tokenType == KtNodeTypes.TYPE_REFERENCE }
                if (!typed && params >= 0) typeText(f, f.returnTypeRef.coneType)?.let { edit(k[params].endOffset, k[params].endOffset, ": $it") }
            }
            // an interface member with a body is a default method: it keeps one
            edit(before(k, body), n.endOffset, if (inInterface) " { kotlin.TODO() }" else "")
        }

        private fun property(p: FirProperty, n: LighterASTNode) {
            edit(declStart(n), declStart(n), "", listOf("" to p))
            if (p.source?.kind == KtFakeSourceElementKind.PropertyFromParameter) return
            val k = kids(n)
            val name = k.indexOfFirst { it.tokenType == KtTokens.IDENTIFIER }
            val typed = name >= 0 && k.drop(name + 1).takeWhile { it.tokenType != KtTokens.EQ && it.tokenType != KtNodeTypes.PROPERTY_DELEGATE && it.tokenType != KtNodeTypes.PROPERTY_ACCESSOR }
                .any { it.tokenType == KtNodeTypes.TYPE_REFERENCE }
            var stripped = false
            if (!p.isConst) {
                val eq = k.indexOfFirst { it.tokenType == KtTokens.EQ }
                if (eq >= 0) {
                    val init = (eq + 1 until k.size).firstOrNull { !trivia(k[it]) }
                    if (init != null) { edit(before(k, eq), k[init].endOffset, ""); stripped = true }
                }
                val delegate = k.indexOfFirst { it.tokenType == KtNodeTypes.PROPERTY_DELEGATE }
                if (delegate >= 0) {
                    // a delegated property is read through its accessors (Go methods or functions, not a field): the delegate gives way to accessors with stub bodies,
                    // and a written accessor without a body (`private set`) gets one
                    val getter = p.getter?.takeIf(::real)?.let(::node)
                    val setter = p.setter?.takeIf(::real)?.let(::node)
                    val added = (if (getter == null) " get() = kotlin.TODO()" else "") + (if (p.isVar && setter == null) " set(value) {}" else "")
                    edit(before(k, delegate), k[delegate].endOffset, added)
                    getter?.let { edit(it.endOffset, it.endOffset, "() = kotlin.TODO()") }
                    setter?.let { edit(it.endOffset, it.endOffset, "(value) {}") }
                    stripped = true
                }
            }
            for (a in listOfNotNull(p.getter, p.setter)) {
                if (!real(a) || keepsBody(a, p)) continue
                val an = node(a) ?: continue
                val ak = kids(an)
                val body = ak.indexOfFirst { it.tokenType == KtTokens.EQ || it.tokenType == KtNodeTypes.BLOCK }
                if (body < 0) continue
                // an accessor that had a body stays one: the property is read through accessor methods in Go, not as a field (ADR-0030 #7)
                edit(before(ak, body), an.endOffset, if (a.isGetter) " = kotlin.TODO()" else " {}")
                if (a.isGetter) stripped = true
            }
            if (stripped && !typed && name >= 0) typeText(p, p.returnTypeRef.coneType)?.let { edit(k[name].endOffset, k[name].endOffset, ": $it") }
        }

        /**
         * P-483 (Q905): the names of the classes and type aliases that are found before a package where [d] is written: the top-level ones of its package
         * and the ones nested in the classes around it.
         */
        private fun shadowing(d: FirDeclaration): Set<String> {
            val names = HashSet<String>()
            fun add(x: FirDeclaration) { (x as? FirClassLikeDeclaration)?.symbol?.classId?.shortClassName?.asString()?.let(names::add) }
            for ((x, owner) in index.parent) if (owner == null && index.file[x]?.packageDirective?.packageFqName == file.packageDirective.packageFqName) add(x)
            var c: FirDeclaration? = d
            while (c != null) {
                index.members[c]?.forEach(::add)
                c = index.parent[c]
            }
            return names
        }

        /** [t] as Kotlin source, or null with a problem at [d] when the source cannot spell it. */
        private fun typeText(d: FirDeclaration, t: ConeKotlinType): String? =
            try { TypeText(session, shadowing(d)).render(t) } catch (e: Unspellable) { problem(d, "the library header cannot write the inferred type of this declaration (${e.message}): write its type"); null }
    }

    /** A type or annotation that Kotlin source cannot spell. */
    class Unspellable(message: String) : RuntimeException(message)

    /**
     * Renders a resolved type as Kotlin source, fully qualified: a type-alias abbreviation as the alias (with its arguments), the type annotations (`@GoNamedType(...)`)
     * written out, function types in arrow form (`suspend`, contexts, receiver), `T & Any`; an intersection, a captured, a flexible or an error type and a local or anonymous
     * class throw [Unspellable].
     */
    @OptIn(ClassIdBasedLocality::class) // a local class and every class nested in one have no name that a header could write
    class TypeText(private val session: FirSession, private val shadowing: Set<String> = emptySet()) {
        private val dropped = setOf("kotlin.ExtensionFunctionType", "kotlin.ParameterName", "kotlin.ContextFunctionTypeParams")

        fun render(t: ConeKotlinType): String {
            val abbreviation = t.abbreviatedType
            val shown = abbreviation ?: t
            val annotations = shown.customAnnotations.filter { it.annotationTypeRef.coneType.classId?.asFqNameString() !in dropped }.joinToString("") { annotation(it) + " " }
            val core = when (shown) {
                is ConeClassLikeType -> classLike(shown)
                is ConeTypeParameterType -> shown.lookupTag.name.asString() + if (shown.isMarkedNullable) "?" else ""
                is ConeDefinitelyNotNullType -> render(shown.original).removeSuffix("?") + " & Any"
                is ConeFlexibleType -> throw Unspellable("a platform type")
                is ConeIntersectionType -> throw Unspellable("an intersection of ${shown.intersectedTypes.size} types")
                is ConeCapturedType -> throw Unspellable("a captured type")
                else -> throw Unspellable("a type of kind ${shown::class.simpleName}")
            }
            return annotations + core
        }

        private fun classLike(t: ConeClassLikeType): String {
            val id = t.lookupTag.classId
            if (id.isLocal) throw Unspellable("the local or anonymous class ${id.shortClassName}")
            val q = if (t.isMarkedNullable) "?" else ""
            val kind = t.functionTypeKind(session, expandTypeAliases = false)
            val args = t.typeArguments
            if (kind != null && !kind.isReflectType && args.isNotEmpty() && args.all { it.kind != ProjectionKind.STAR }) {
                val all = args.map { render((it as ConeKotlinTypeProjection).type) }
                val contexts = t.contextParameterNumberForFunctionType // P-810: the first arguments of the function class
                val types = all.drop(contexts)
                val ext = t.isExtensionFunctionType && types.size >= 2
                val receiver = if (ext) types[0].let { r -> if (r.contains("->") || r.startsWith("@")) "($r)." else "$r." } else ""
                val params = types.subList(if (ext) 1 else 0, types.size - 1)
                val prefix = if (kind == FunctionTypeKind.SuspendFunction) "suspend " else ""
                val context = if (contexts > 0) "context(${all.take(contexts).joinToString(", ")}) " else ""
                val arrow = "$prefix$context$receiver(${params.joinToString(", ")}) -> ${types.last()}"
                return if (q.isNotEmpty()) "($arrow)?" else arrow
            }
            val root = id.packageFqName.pathSegments().firstOrNull()?.asString()
            if (root != null && root in shadowing) throw Unspellable("`${id.asSingleFqName().asString()}`: a class named `$root` hides the package `$root` there")
            val name = id.asSingleFqName().asString()
            val ta = if (args.isEmpty()) "" else args.joinToString(", ", "<", ">") { projection(it) }
            return name + ta + q
        }

        private fun projection(p: ConeTypeProjection): String = when (p.kind) {
            ProjectionKind.STAR -> "*"
            ProjectionKind.IN -> "in " + render((p as ConeKotlinTypeProjection).type)
            ProjectionKind.OUT -> "out " + render((p as ConeKotlinTypeProjection).type)
            ProjectionKind.INVARIANT -> render((p as ConeKotlinTypeProjection).type)
        }

        /** `@fq.Name(arg = value, ...)` from the resolved arguments. */
        fun annotation(a: FirAnnotation): String {
            val id = a.annotationTypeRef.coneType.classId ?: throw Unspellable("an annotation of an unresolved class")
            val args = a.argumentMapping.mapping.entries.joinToString(", ") { (name, value) -> "${name.asString()} = ${value(value)}" }
            return "@" + id.asSingleFqName().asString() + if (args.isEmpty()) "" else "($args)"
        }

        private fun value(e: FirExpression): String = when (e) {
            is FirLiteralExpression -> literal(e)
            is FirVarargArgumentsExpression -> e.arguments.joinToString(", ", "[", "]") { value(it) }
            is FirCollectionLiteral -> e.argumentList.arguments.joinToString(", ", "[", "]") { value(it) }
            is FirGetClassCall -> (e.argument as? FirResolvedQualifier)?.qualifierSymbol?.classId?.let { it.asSingleFqName().asString() + "::class" } ?: throw Unspellable("a class literal")
            is FirAnnotation -> annotation(e).removePrefix("@")
            is FirQualifiedAccessExpression -> (e.calleeReference.toResolvedCallableSymbol() as? FirEnumEntrySymbol)?.callableId?.asSingleFqName()?.asString()
                ?: throw Unspellable("an annotation argument that is not a literal")
            else -> throw Unspellable("an annotation argument that is not a literal")
        }

        private fun literal(e: FirLiteralExpression): String {
            val v = e.value
            return when (e.kind) {
                ConstantValueKind.String -> quote(v as String)
                ConstantValueKind.Char -> charLiteral(v as Char)
                ConstantValueKind.Boolean -> v.toString()
                ConstantValueKind.Null -> "null"
                ConstantValueKind.Long -> "${v}L"
                ConstantValueKind.Float -> (v as Float).let { if (it.isFinite()) "${it}f" else throw Unspellable("a non-finite Float") }
                ConstantValueKind.Double -> (v as Double).let { if (it.isFinite()) it.toString() else throw Unspellable("a non-finite Double") }
                ConstantValueKind.Int, ConstantValueKind.Short, ConstantValueKind.Byte, ConstantValueKind.IntegerLiteral -> v.toString()
                ConstantValueKind.UnsignedInt, ConstantValueKind.UnsignedShort, ConstantValueKind.UnsignedByte, ConstantValueKind.UnsignedIntegerLiteral -> "${v}u"
                ConstantValueKind.UnsignedLong -> "${v}uL"
                else -> throw Unspellable("a literal of kind ${e.kind}")
            }
        }
    }

    // ------------------------------------------------------------ step 2: IR

    /**
     * The header with the IR declaration of every slot: fir2ir's [FirMetadataSource] links a class, function, constructor and property to its FIR declaration; an enum entry
     * is found by name in its enum class. The members that fir2ir generates for a class (`copy`, `equals`, `toString`, `hashCode` of a data class, `entries`, `valueOf`, `values`
     * of an enum class) have no text: their names go into the class's slot, prefixed with their Kotlin name (`copy.method=Copy`).
     */
    fun finish(draft: Draft, userIrFiles: List<IrFile>): LibraryHeader {
        val irOf = IdentityHashMap<FirDeclaration, IrDeclaration>()
        fun visit(d: IrDeclaration) {
            val fir = ((d as? IrMetadataSourceOwner)?.metadata as? FirMetadataSource)?.fir
            if (fir != null) irOf.putIfAbsent(fir, d)
            when (d) {
                is IrClass -> {
                    val entries = (fir as? FirRegularClass)?.declarations?.filterIsInstance<FirEnumEntry>()?.associateBy { it.name }.orEmpty()
                    for (m in d.declarations) {
                        if (m is IrEnumEntry) entries[m.name]?.let { irOf.putIfAbsent(it, m) }
                        visit(m)
                    }
                }
                is IrEnumEntry -> d.correspondingClass?.let(::visit)
                else -> {}
            }
        }
        for (f in userIrFiles) for (d in f.declarations) visit(d)
        val generated = setOf(IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER, IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER, IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER)
        val files = draft.files.map { f ->
            val pieces = ArrayList<Any>()
            var at = 0
            for (e in f.edits) {
                if (e.start > at) pieces += f.text.substring(at, e.start)
                if (e.slot != null) {
                    val parts = ArrayList<Pair<String, IrDeclaration>>()
                    for ((prefix, fir) in e.slot) {
                        val ir = irOf[fir] ?: continue
                        parts += prefix to ir
                        if (ir is IrClass) for (m in ir.declarations) if (m.origin in generated) (m as? IrDeclarationWithName)?.let { parts += "${it.name.asString()}." to m }
                    }
                    pieces += HeaderSlot(parts)
                } else if (e.text.isNotEmpty()) pieces += e.text
                at = maxOf(at, e.end)
            }
            if (at < f.text.length) pieces += f.text.substring(at)
            HeaderFile(f.path, pieces)
        }
        return LibraryHeader(files)
    }
}
