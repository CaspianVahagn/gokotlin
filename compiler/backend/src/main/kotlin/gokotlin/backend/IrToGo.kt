package gokotlin.backend

import gokotlin.backend.codegen.StartOrder
import gokotlin.backend.codegen.StdlibBounds
import gokotlin.backend.codegen.UnitMembers
import gokotlin.backend.codegen.UnusedLocals
import gokotlin.backend.codegen.AnonymousObjects
import gokotlin.backend.lower.QUIET_START_ROLE
import gokotlin.backend.lower.startIsNoticed
import gokotlin.backend.lower.boundsAtCall
import gokotlin.backend.lower.InlinedPointers
import gokotlin.backend.lower.PointerEscapes
import gokotlin.backend.codegen.BaseReads
import gokotlin.backend.codegen.EmptyVarargs
import gokotlin.backend.codegen.FixedArrays
import gokotlin.backend.codegen.TaggedBytes
import gokotlin.backend.codegen.GoNilReads
import gokotlin.backend.codegen.GoClassCast
import gokotlin.backend.codegen.GuaranteedCasts
import gokotlin.backend.codegen.ElementEquality
import gokotlin.backend.codegen.EqualsArgument
import gokotlin.backend.codegen.GeneratedEquals
import gokotlin.backend.codegen.GoScalar
import gokotlin.backend.codegen.HashWidth
import gokotlin.backend.codegen.NullableHash
import gokotlin.backend.codegen.isGeneratedMember
import gokotlin.backend.codegen.GoMethodSets
import gokotlin.backend.codegen.TestedClasses
import gokotlin.backend.codegen.WidenedClasses
import gokotlin.backend.codegen.TailLoop
import gokotlin.backend.codegen.callOf
import gokotlin.backend.codegen.receiverAs
import gokotlin.backend.codegen.supertypeAs
import gokotlin.backend.codegen.InterfaceSites
import gokotlin.backend.codegen.ErasedClasses
import gokotlin.backend.codegen.VarargWrites
import gokotlin.backend.codegen.GoThrows
import gokotlin.backend.codegen.GoTidy
import gokotlin.backend.codegen.OptReads
import gokotlin.backend.codegen.TryShapes
import gokotlin.backend.codegen.FuncTypes
import gokotlin.backend.codegen.ConstantKeys
import gokotlin.backend.codegen.ClassCodegen
import gokotlin.backend.codegen.ClassHost
import gokotlin.backend.codegen.Expansion
import gokotlin.backend.codegen.QualifiedName
import gokotlin.backend.codegen.GoArgs
import gokotlin.backend.codegen.GoCalls
import gokotlin.backend.codegen.GoNaming
import gokotlin.backend.codegen.PackageMap
import gokotlin.backend.codegen.GoSliceValues
import gokotlin.backend.codegen.GoStub
import gokotlin.backend.codegen.GoImplements
import gokotlin.backend.codegen.IntrinsicCodegen
import gokotlin.backend.codegen.IntrinsicException
import gokotlin.backend.codegen.IntrinsicHoles
import gokotlin.backend.codegen.IntrinsicSpec
import gokotlin.backend.codegen.GoNameRules
import gokotlin.backend.codegen.HashedCollections
import gokotlin.backend.codegen.MapKeys
import gokotlin.backend.codegen.MutableLists
import gokotlin.backend.codegen.OwnedMaps
import gokotlin.backend.codegen.ZeroValues
import gokotlin.backend.lower.cannotComplete
import gokotlin.backend.lower.neverChanges
import gokotlin.backend.lower.NullEqualsLowering
import gokotlin.backend.lower.WiderClassArguments
import gokotlin.backend.lower.comparesValue
import gokotlin.backend.lower.runsForNull
import gokotlin.backend.lower.boxedInPlace
import gokotlin.backend.lower.isAddressed
import gokotlin.backend.lower.isGoValue
import gokotlin.backend.lower.isLateinitRead
import gokotlin.backend.lower.isPlainRead
import gokotlin.backend.lower.isTailCall
import gokotlin.backend.lower.CollectionBounds
import gokotlin.backend.lower.HoistedNames
import gokotlin.backend.lower.SelectCalls
import gokotlin.backend.lower.SequenceScopeLowering
import gokotlin.backend.codegen.GoTyping
import gokotlin.backend.codegen.Labels
import gokotlin.backend.codegen.OpResult
import gokotlin.backend.codegen.Operand
import gokotlin.backend.codegen.Operators
import gokotlin.backend.codegen.Templates
import gokotlin.backend.codegen.ShiftedConstants
import gokotlin.backend.codegen.StdlibMembers
import gokotlin.backend.codegen.LocalClassUses
import gokotlin.frontend.spelling
import gokotlin.goast.*
import org.jetbrains.kotlin.ir.IrElement
import org.jetbrains.kotlin.ir.declarations.IrLocalDelegatedProperty
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.expressions.IrCatch
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrTypeAlias
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.symbols.IrTypeParameterSymbol
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrDeclarationParent
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.util.isNullable
import org.jetbrains.kotlin.ir.util.resolveFakeOverride
import org.jetbrains.kotlin.ir.util.constructors
import org.jetbrains.kotlin.ir.util.defaultType
import org.jetbrains.kotlin.ir.util.substitute
import gokotlin.backend.codegen.Generics
import org.jetbrains.kotlin.ir.types.classifierOrNull
import org.jetbrains.kotlin.ir.expressions.*
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.isUnit
import org.jetbrains.kotlin.ir.types.typeWith
import org.jetbrains.kotlin.ir.expressions.impl.IrCallImpl
import org.jetbrains.kotlin.ir.expressions.impl.IrConstImpl
import org.jetbrains.kotlin.types.Variance
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.types.isNothing
import org.jetbrains.kotlin.ir.types.makeNotNull
import org.jetbrains.kotlin.ir.types.makeNullable
import org.jetbrains.kotlin.ir.symbols.IrClassSymbol
import org.jetbrains.kotlin.ir.expressions.impl.IrTypeOperatorCallImpl
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.isSubtypeOfClass
import org.jetbrains.kotlin.ir.util.parentClassOrNull
import org.jetbrains.kotlin.ir.util.fqNameWhenAvailable
import org.jetbrains.kotlin.ir.util.kotlinFqName
import org.jetbrains.kotlin.ir.declarations.IrPackageFragment
import org.jetbrains.kotlin.ir.util.parentAsClass
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.visitors.acceptVoid

/**
 * IR -> Go AST for the S0-05 subset: top-level functions, locals, arithmetic and comparisons, `if` / `while` as
 * statements, calls, literals. Everything else produces an "unsupported: ..." [GoktDiagnostic] and generation
 * continues, so one run lists every problem.
 *
 * Package: without [packages] all user files go into one Go package, [packageName] (`main` by default). With [packages] (`gokt build`, S8-02) each Kotlin
 * package is a Go package of its own: [GoNaming] names each package separately, a reference to a declaration of another package is `qualifier.Name` with the import
 * of that package added to the file, and `internal` is exported.
 *
 * Test files (P-45): a file with a `@Test` function (see [gokotlin.backend.lower.TestLowering]) is a test file, and so is every file whose `fileEntry.name` is in
 * [testFiles] (the sources of `src/test/kotlin`): its [GoFile] has `test = true`, the driver names it `<name>_test.go`.
 *
 * [exportCheck] (P-37, ADR-0030 #3): the naming pass reports as errors an exported overload (`Show_Int`, `Show_String`) and an exported name that only got free by a number (`Counter_2`).
 * `gokt export`, `api-dump` and `api-check` switch it on (P-43, P-44), as does `gokt build --export-check`; a normal build keeps the mangling without an error.
 */
/** A `@GoEmbed` property (P-117): where it is, its [patterns] as written, and whether the value is a `string`, `bytes` or an `fs`. */
class EmbedUse(val kotlinPackage: String, val file: String, val line: Int, val col: Int, val patterns: List<String>, val kind: String)

/** True for a file, not one of [testFiles], with a top-level `fun main`: the project is a program. */
fun hasMain(file: IrFile, testFiles: Set<String>): Boolean =
    file.fileEntry.name !in testFiles && file.declarations.any { it is IrSimpleFunction && it.name.asString() == "main" && it.correspondingPropertySymbol == null }

/** The annotation of the embedded files (`stdlib/src/gokotlin/GoEmbed.kt`). */
const val EMBED_ANNOTATION = "gokotlin.GoEmbed"

class IrToGo(
    private val diagnostics: GoktDiagnostics,
    private val packageName: String = "main",
    private val packages: PackageMap? = null,
    private val testFiles: Set<String> = emptySet(),
    private val exportCheck: Boolean = false,
    /** The KDoc of the declarations and the written form of the constants (P-247). */
    private val sourceForms: gokotlin.frontend.SourceForms = gokotlin.frontend.SourceForms.NONE,
    /**
     * P-198d (ADR-0045 B'): a library compiled alone (the one of the compile's [GoktContext], resolved by the lowerings): the naming is that of library mode and the
     * helpers of its demand are made on top of what the files themselves need.
     */
    private val library: LibraryMode? = null,
    /**
     * P-401 (ADR-0057): the closed world of a `gokt build --prod` compile ([ClosedWorld.compute] over the lowered IR of the same files): a call on a receiver whose class has
     * one implementation is a direct call of it. Null in a dev build, an export build and library mode, whose Go does not depend on the whole program.
     */
    private val closedWorld: ClosedWorld? = null,
    /** P-483: what the other selections of a program with `@file:GoBuild` files need from the files written by this compile. */
    private val variantDemand: VariantDemand? = null,
    /** P-704: [GoktContext.nullEquals]. */
    private val nullEquals: Set<IrClass> = emptySet(),
    /** P-784: [GoktContext.unusedInterfaces]. */
    private val unusedInterfaces: Set<IrClass> = emptySet(),
    /** P-784: [GoktContext.interfaceUses]. */
    private val interfaceUses: Map<IrClass, String> = emptyMap(),
    /** P-296: the sources of `src/testFixtures/kotlin`, which only a test build has ([SourceLayer]). */
    private val fixtureFiles: Set<String> = emptySet(),
) {
    /** Q56: a declaration that got `Foo_2` because `Foo` was taken is reported as a warning at its position (the build goes on). */
    private fun reportRenames(names: GoNaming, users: Set<IrFile>) {
        // in source order: the files as given, the offset in the file (the naming pass finds the members after the package level)
        val order = users.withIndex().associate { (i, f) -> f to i }
        for (p in names.problems.sortedWith(compareBy({ order[it.decl.fileOrNull] ?: Int.MAX_VALUE }, { it.offset }))) {
            val file = p.decl.fileOrNull?.takeIf { it in users } ?: continue
            val entry = file.fileEntry
            diagnostics.report(GoktDiagnostic(entry.name, entry.getLineNumber(p.offset) + 1, entry.getColumnNumber(p.offset) + 1, p.message, warning = p.warning))
        }
        for (r in names.renames) {
            if (r.reported) continue
            val file = r.decl.fileOrNull?.takeIf { it in users } ?: continue
            val entry = file.fileEntry
            val line = entry.getLineNumber(r.decl.startOffset) + 1
            val col = entry.getColumnNumber(r.decl.startOffset) + 1
            // P-163 (ADR-0047): the warning names who kept the name and how to choose another one
            val what = r.what.ifEmpty { "`${(r.decl as? IrDeclarationWithName)?.name}`" }
            val rule = if (r.toEarlier) "a name of the tests gives way to one of the code they test" else "on a clash a type keeps its name, then a property, then a function"
            val taken = if (r.holder != null) "`${r.wanted}` is taken by ${r.holder} ($rule)" else "`${r.wanted}` is taken by another declaration"
            // P-240 (GK-060): a private function has an unexported (lower case) Go name, which no exported name takes
            val orPrivate = if (couldBePrivate(r)) " or make it private" else ""
            diagnostics.report(GoktDiagnostic(entry.name, line, col, "$what is `${r.actual}` in Go: $taken; choose its Go name with @GoName(\"...\")$orPrivate", warning = true))
        }
    }

    /** True when the renamed [r] is a function of the source that is not private (a top-level function or a final member, not an accessor or an override) and wanted an exported name. */
    private fun couldBePrivate(r: GoNaming.Rename): Boolean {
        val f = r.decl as? IrSimpleFunction ?: return false
        if (f.correspondingPropertySymbol != null || f.overriddenSymbols.isNotEmpty() || f.origin != IrDeclarationOrigin.DEFINED) return false
        if (f.visibility == DescriptorVisibilities.PRIVATE) return false
        // a member: a final one of a class (an open, abstract or interface member is there to be overridden)
        val owner = f.parent
        if (owner !is IrFile && (owner !is IrClass || owner.kind == ClassKind.INTERFACE || f.modality != Modality.FINAL)) return false
        return r.wanted.firstOrNull()?.isUpperCase() == true
    }

    /** True for a test file: one of [testFiles] or one with a generated `TestX` function. */
    private fun isTestFile(file: IrFile): Boolean =
        file.fileEntry.name in testFiles || file.declarations.any { it.origin == GoktOrigins.TEST_ENTRY || it.origin == GoktOrigins.TEST_IGNORED }

    /** True for a file, not of the tests, with a top-level `fun main`. */
    private fun hasMain(file: IrFile): Boolean = !isTestFile(file) && hasMain(file, testFiles)

    /** The `@GoEmbed` declarations of the program in file order (P-117, ADR-0041), known after [generate]: the driver resolves the patterns against the resources directory and copies the files next to the Go file. */
    val embeds: List<EmbedUse> get() = embedUses
    private val embedUses = ArrayList<EmbedUse>()

    /** What `gokt api-dump` marks `// internal` / `// protected` (P-43), known after [generate]. */
    var apiMarks: List<GoNaming.ApiMark> = emptyList()
        private set

    /** P-198b: the naming of the last [generate], for [headerNames]. */
    private var naming: GoNaming? = null

    /** P-198b: the classes of the last [generate] that have the erased interface `XAny` (ADR-0021). */
    private var erasedClasses: Set<IrClass> = emptySet()

    /** P-198c: the Go nil reads of the last [generate], for the `gofilled` role of [headerNames]. */
    private var goNilReads: GoNilReads? = null

    /** P-507: the `vararg` arrays that the functions of the last [generate] write to or keep, for the `writes` role of [headerNames] and [neededVarargWrites]. */
    private var varargWrites: VarargWrites? = null

    /** P-507: what [VariantDemand.varargWrites] holds of this selection, known after [generate]. */
    fun neededVarargWrites(): Set<String> = varargWrites?.demand().orEmpty()

    /** P-510: the type parameters of the generic declarations of the last [generate] that need a nullable argument, for the `nullable` role of [headerNames]. */
    private var nullableParameters: Map<org.jetbrains.kotlin.ir.declarations.IrDeclaration, List<String>> = emptyMap()

    /** P-755: the type parameters of the generic declarations of the last [generate] that are used as a key, for the `keys` role of [headerNames]. */
    private var keyParameters: Map<org.jetbrains.kotlin.ir.declarations.IrDeclaration, List<String>> = emptyMap()

    /** P-198c: the fixed-size arrays of the last [generate] (ADR-0056), for the `array` role of [headerNames]. */
    private var fixedArrays: FixedArrays? = null

    /** P-781: the classes that the files of this [generate] test for with their type arguments. */
    private var testedClasses = TestedClasses(emptyList()) { false }

    /**
     * P-198b (ADR-0045, amendment "Amended in P-198b": the header format): the Go names of the declaration [d] that a library header records, known after [generate]:
     * [GoNaming.headerNames], `erased=XAny` for a class with the erased interface, `default.<parameter>=<helper>` for a parameter whose default argument has a helper
     * function (P-230, [defaultHelpers] of the compile's [GoktContext]). P-198c: `gofilled=X` for a class whose instances Go may fill ([GoNilReads.isFilled]: the library's code
     * gives one to Go, or it has struct tags), which a program reads as Go values; `array=<n>` for a property whose Go type is an array of n elements
     * ([FixedArrays], ADR-0056), which a program reads through an inlined body of the library. P-507: `writes=xs` for a function or constructor whose body writes to its
     * `vararg` array or keeps it ([VarargWrites]), to which a program gives a copy; `quiet=xs`
     * (P-521) for one whose body runs nothing that may write such an array. P-510: `nullable=A,B` for the type parameters of a generic class or function that need a nullable
     * argument ([TypeMapper.nullableUses]): the use may be in a body, which the header does not have. P-654: `start=StartXCompanion` for a companion that another
     * package starts ([companionStarts]). P-775: `casts=T` for the type parameters whose values the bodies cast to their collection bound ([boundCasts]).
     */
    fun headerNames(d: org.jetbrains.kotlin.ir.declarations.IrDeclaration, defaultHelpers: Map<org.jetbrains.kotlin.ir.declarations.IrValueParameter, IrSimpleFunction>, boundCasts: Map<org.jetbrains.kotlin.ir.declarations.IrDeclaration, List<String>> = emptyMap()): List<String> {
        val names = naming ?: return emptyList()
        val out = ArrayList(names.headerNames(d))
        if (d is IrClass && d in erasedClasses && names.hasType(d)) names.headerNames(d).firstOrNull { it.startsWith("type=") }?.let { out += "erased=" + it.removePrefix("type=") + TypeMapper.ERASED_SUFFIX }
        if (d is IrClass && d in startedCompanions) names.companionStart(d)?.let { out += "${GoNaming.START}=$it" }
        // P-886: a companion of an enum class or a value class whose start nobody can tell
        if (d is IrClass && d.startIsNoticed == false) out.firstOrNull { it.startsWith("clinit=") }?.let { out += "$QUIET_START_ROLE=" + it.removePrefix("clinit=") }
        if (d is org.jetbrains.kotlin.ir.declarations.IrProperty) d.backingField?.let { fixedArrays?.field(it) }?.let { out += "array=${it.size}" }
        if (d is IrClass && goNilReads?.isFilled(d) == true && names.hasType(d)) names.headerNames(d).firstOrNull { it.startsWith("type=") }?.let { out += "gofilled=" + it.removePrefix("type=") }
        if (d is IrFunction && names.headerNames(d).isNotEmpty()) varargWrites?.writtenParameter(d)?.let { out += "${VarargWrites.ROLE}=$it" }
        if (d is IrFunction && names.headerNames(d).isNotEmpty()) varargWrites?.quietParameter(d)?.let { out += "${VarargWrites.QUIET_ROLE}=$it" }
        if (out.isNotEmpty()) nullableParameters[d]?.let { out += "${TypeMapper.NULLABLE_ROLE}=${it.joinToString(",")}" }
        if (out.isNotEmpty()) keyParameters[d]?.let { out += "${TypeMapper.KEYS_ROLE}=${it.joinToString(",")}" }
        if (out.isNotEmpty()) boundCasts[d]?.let { out += "${CollectionBounds.CASTS_ROLE}=${it.joinToString(",")}" }
        if (d is org.jetbrains.kotlin.ir.declarations.IrFunction) for (p in d.parameters) defaultHelpers[p]?.let { h ->
            names.headerNames(h).firstOrNull { it.startsWith("func=") }?.let { out += "default.${p.name.asString()}=" + it.removePrefix("func=") }
        }
        return out
    }

    /**
     * P-198c (ADR-0045 B'): what the program of the last [generate] needs from the library headers it was compiled against ([LibraryDemand], [HeaderDemand]), by the
     * Kotlin package of the header declarations (a package belongs to one library); null for a compile without headers.
     */
    var demand: java.util.SortedMap<String, LibraryDemand>? = null
        private set

    /**
     * One [GoFile] per user [IrFile], in the given order.
     *
     * [header] (P-198c, ADR-0045 B'): the library headers the program is compiled against. Their declarations are reachable like those of [userFiles] (calls, types,
     * classes to extend, `inline` bodies already inlined by the lowerings), but they get no Go, and every Go name of them is the one the header records ([GoNaming]
     * takes it from there, [defaultHelpers] are the P-230 helpers the lowerings made, by parameter). [demand] is set; a helper the program needs and the header does
     * not name is an error.
     */
    /** P-483: what this compile's files need of the classes and defaults of the program ([VariantDemand]). */
    val needed = VariantDemand()

    fun generate(userFiles: List<IrFile>, header: HeaderDeclarations? = null, defaultHelpers: Map<IrValueParameter, IrSimpleFunction> = emptyMap()): List<GoFile> {
        val users = userFiles.toSet()
        // P-198c: the files whose declarations the program's code may reach as the program's own (the userFiles gates); Go is generated for [userFiles] only
        val reachable: Set<IrFile> = if (header == null) users else LinkedHashSet(userFiles + header.files)
        // P-198c: what the source compile (ADR-0045 A) scans for the names of Go packages: the library's files are the header's
        val project = if (header == null) userFiles else userFiles + header.files
        // P-198d: in library mode the demand adds the helpers that the program's files would have asked for (resolved by DefaultArgsLowering)
        val demanded = library?.let { it.resolved ?: run { diagnostics.report(GoktDiagnostic(null, 0, 0, "internal error: the library demand was not resolved before code generation")); return emptyList() } }
        if (library != null && diagnostics.hasErrors) return emptyList()
        // P-483: and what the files of other selections of a program need from these ones
        val otherSelections = variantDemand?.takeIf { !it.isEmpty }
        fun classesNamed(names: Set<String>): List<IrClass> = if (names.isEmpty()) emptyList() else VariantDemand.declarations(userFiles).filterIsInstance<IrClass>().filter { VariantDemand.name(it) in names }.toList()
        val keyClasses = MapKeys.scan(userFiles, demanded?.keyClasses.orEmpty() + classesNamed(otherSelections?.keyClasses.orEmpty()))
        // P-138: a chain's last local was named after the `val` that holds it (ExpressionToStatementLowering); a boxed list cannot be that `val` (a `*[]T` is dereferenced to the slice), so it keeps its own name
        // P-771: nor can one with another Go type (a `*Sq` for a `Shape?`, a `[]*Sq` for a `List<Shape>`): the `val` converts it, as it does any other value
        val lists = MutableLists(userFiles)
        TypeMapper.withIdentityNames { HoistedNames.restoreUnless(userFiles) { r, v -> isOneLocal(r, v, lists) } }
        for (c in demanded?.startedCompanions.orEmpty()) startedCompanions += c
        for (c in classesNamed(otherSelections?.companionStarts.orEmpty())) c.declarations.firstOrNull { it is IrClass && it.isCompanion }?.let { startedCompanions += it as IrClass }
        val layers = SourceLayers(userFiles.filter { isTestFile(it) }.toSet(), userFiles.filter { !isTestFile(it) && it.fileEntry.name in fixtureFiles }.toSet())
        starts = StartOrder.of(userFiles, layers, onePackage = packages == null, closedWorld, diagnostics)
        val names = GoNaming(userFiles, packages, ::goQualifiers, keyLayers(keyClasses, layers, userFiles), layers, exportCheck, libraryMode = library != null, header = header, defaultHelpers = defaultHelpers, startFunctions = starts.named)
        if (library != null) {
            library.verify(names, diagnostics)
            if (diagnostics.hasErrors) return emptyList()
        }
        val referenced = referencedInline(userFiles) + demanded?.inlineFunctions.orEmpty().map { it.symbol }
        naming = names
        reportRenames(names, users)
        apiMarks = names.apiMarks()
        // the mapping of a class type needs the Go name of the class
        val ownEquals = lazy { TypeMapper.ownEqualsClasses(userFiles) + header?.files.orEmpty().flatMap(TypeMapper::recordedOwnEquals) }
        return TypeMapper.withClassNames(names::type, names::typeParam, names::keyType, ownEquals) {
            val erased = LinkedHashSet(ErasedClasses.scan(userFiles)).apply { addAll(demanded?.erasedClasses.orEmpty()); addAll(classesNamed(otherSelections?.erasedClasses.orEmpty())) }
            erasedClasses = erased
            needed.keyClasses += keyClasses.map(VariantDemand::name)
            needed.erasedClasses += erased.map(VariantDemand::name)
            val varargs = VarargWrites(userFiles, header, openWorld = library != null || exportCheck || userFiles.none(::hasMain), otherSelections = otherSelections?.varargWrites.orEmpty(), variants = variantDemand != null)
            varargWrites = varargs
            for (p in defaultHelpers.keys) (p.parent as? IrFunction)?.let { needed.defaults += VariantDemand.default(it, it.parameters.indexOf(p)) }
            if (header != null) {
                val scan = HeaderDemand.scan(userFiles, header, keyClasses, erased, defaultHelpers)
                demand = scan.demand
                for (m in scan.missing) diagnostics.report(m)
                if (scan.missing.isNotEmpty()) return@withClassNames emptyList()
            }
            // P-198c: the header classes whose instances the library's code gives to Go (`gofilled`)
            // P-412 (Q903): a project without a top-level `fun main` (tests do not count) is a library: Go code calls its exported functions
            val exportedApi = library == null && userFiles.none(::hasMain)
            val goNil = GoNilReads(project, libraryMode = library != null, headerFilled = header?.declarations.orEmpty().filterIsInstance<IrClass>().filter { header!!.name(it, "gofilled") != null }, exportedApi = exportedApi)
            goNilReads = goNil
            // P-380 (ADR-0056): the private / internal `val` tables of constant size that are Go arrays, decided once for the module (the tests included)
            // P-198c: the library's tables that an inlined body of the library reads (`array=<n>`)
            val headerTables = header?.declarations.orEmpty().mapNotNull { d ->
                val field = (d as? org.jetbrains.kotlin.ir.declarations.IrProperty)?.backingField ?: return@mapNotNull null
                header!!.name(d, "array")?.toIntOrNull()?.let { field to it }
            }.toMap()
            val fixed = FixedArrays.scan(userFiles, names::lazyCompanion, diagnostics, headerTables)
            fixedArrays = fixed
            nullableParameters = TypeMapper.nullableParameters(userFiles)
            keyParameters = TypeMapper.keyParameters(userFiles)
            // P-781: a library's own tests are in its header's bodies only, and those of its users are not here
            testedClasses = TestedClasses(userFiles) { c -> library != null || header != null && c.fileOrNull in header.files }
            // P-387 (Q888): the open classes whose private property is reached through another instance
            val baseReads = BaseReads.scan(userFiles)
            closedWorld?.assignAliases(names::type, names.packageLevelNames)
            unmadeObjects = AnonymousObjects.unmade(userFiles, referenced)
            orderedTables = LinkedJson(userFiles.filterTo(HashSet(), ::hasOrderedTable), header?.declarations.orEmpty().any(::hasOrderedTable), layers)
            // P-696: before any signature is made
            val unitMembers = UnitMembers.apply(reachable, unusedInterfaces)
            val files = userFiles.map { file -> generateFile(file, names) { FileGen(file, reachable, names, referenced, lists, erased, keyClasses, goNil, fixed, baseReads, varargs).also { it.unitResults += unitMembers.results } } }
            if (header != null && headerStarts.isNotEmpty()) {
                val byPackage = java.util.TreeMap(demand!!)
                for ((pkg, d) in HeaderDemand.starts(headerStarts, header)) byPackage[pkg] = byPackage[pkg]?.let { it + d } ?: d
                demand = byPackage
            }
            companionStarts(userFiles, closedWorldAliases(userFiles, files, names), names)
        }
    }

    /** P-879: the top-level properties that a Go `init()` sets; known before the names. */
    private var starts: StartOrder = StartOrder.EMPTY

    /** P-654: the lazy companions of the files that another Go package starts (`StartLCompanion`): known when all files are generated, lookups only. */
    private val startedCompanions = HashSet<IrClass>()

    /** P-654: the lazy companions of the library headers that the program starts, in the order found. */
    private val headerStarts = LinkedHashSet<IrClass>()

    /**
     * P-654: `func StartLCompanion() { lClassInit.Run(initLCompanion) }` after `initLCompanion` for each companion of [startedCompanions]: a use of the class in another Go package
     * (`take(L)`, `L` on its own line) runs the initialisers through it, as the `rt.ClassInit` is unexported. A companion that only its own package starts has none.
     */
    private fun companionStarts(userFiles: List<IrFile>, files: List<GoFile>, names: GoNaming): List<GoFile> {
        if (startedCompanions.isEmpty()) return files
        val marks = ArrayList<GoNaming.ApiMark>()
        val out = userFiles.zip(files).map { (file, go) ->
            val decls = ArrayList<GoDecl>(go.decls)
            for (c in file.declarations.filterIsInstance<IrClass>()) for (comp in c.declarations.filterIsInstance<IrClass>()) {
                if (comp !in startedCompanions) continue
                val name = names.companionStart(comp) ?: continue
                val run = names.companionInitFunc(comp) ?: continue
                val at = decls.indexOfFirst { it is FuncDecl && it.recv == null && it.name == run }
                if (at < 0) continue
                val pos = decls[at].pos
                val call = ExprStmt(Call(Selector(Ident(names.companionInitVar(comp) ?: continue), "Run", pos), listOf(Ident(run)), pos = pos), pos)
                decls.add(at + 1, FuncDecl(null, name, body = Block(listOf(call), pos), pos = pos, doc = listOf("$name initialises the companion object of ${c.name} on its first use from another package.")))
                marks += GoNaming.ApiMark("internal", file.packageFqName.asString(), name)
            }
            go.copy(decls = decls)
        }
        apiMarks = (apiMarks + marks).sortedWith(compareBy({ it.kotlinPackage }, { it.name }, { it.mark }))
        return out
    }

    /** P-550: the anonymous objects of inline functions that leave no Go function ([AnonymousObjects.unmade]); set once per run, lookups only. */
    private var unmadeObjects: Set<IrClass> = emptySet()

    /**
     * P-401: `type BlockReaderImpl_ = blockReaderImpl` after the type of each unexported closed-world implementation that a direct call of another Go package names
     * ([ClosedWorld.usedAliases]), in the Go file of the class; the files are generated in order, so the alias is added once all of them are.
     */
    private fun closedWorldAliases(userFiles: List<IrFile>, files: List<GoFile>, names: GoNaming): List<GoFile> {
        val world = closedWorld ?: return files
        if (world.usedAliases.isEmpty()) return files
        val out = files.toMutableList()
        for (k in world.usedAliases) {
            val i = userFiles.indexOf(k.fileOrNull ?: continue).takeIf { it >= 0 } ?: continue
            val goName = names.type(k) ?: continue
            val alias = world.alias(k) ?: continue
            val entry = userFiles[i].fileEntry
            val at = if (k.startOffset < 0) null else SourcePos(entry.name, entry.getLineNumber(k.startOffset) + 1, entry.getColumnNumber(k.startOffset) + 1)
            val decl = TypeDecl(alias, type = GoType.Named(null, goName), alias = true, pos = at,
                doc = listOf("$alias names $goName for the direct calls of other packages in a closed-world build (gokt build --prod, ADR-0057)."))
            val decls = out[i].decls.toMutableList()
            val after = decls.indexOfFirst { it is TypeDecl && it.name == goName }
            if (after >= 0) decls.add(after + 1, decl) else decls.add(decl)
            out[i] = out[i].copy(decls = decls)
        }
        return out
    }

    /**
     * P-245: the Go of [file], with the locals that [GoNaming] escaped only to be safe ([GoNaming.softLocals]: `bytes_` for a parameter `bytes`, as the file might import
     * `bytes`) called as in Kotlin wherever the Go function that declares them names nothing of that name. The file is generated once with the escaped names; when a
     * Go top-level declaration has such a local and does not use its Kotlin name, the file is generated again with that name kept. Of the second result, the Go of a
     * Kotlin top-level declaration (a unit) is taken when each of its Go declarations is the first one with only those names changed ([ScopeNames.renamedOnly], a
     * renaming that merges no two names: Go resolves every name as before); a unit that differs otherwise keeps its first version (and its locals their escaped
     * names). The diagnostics, imports and `@GoEmbed` uses are those of the first generation.
     */
    private fun generateFile(file: IrFile, names: GoNaming, gen: () -> FileGen): GoFile {
        val diagnosticsBefore = diagnostics.all.size
        val first = gen()
        val result = first.generate()
        // a file with an error is not built: there is nothing to make readable
        if (diagnostics.all.drop(diagnosticsBefore).any { !it.warning }) return result
        val units = first.units(result.decls)
        val unitIndex = java.util.IdentityHashMap<IrDeclaration, Int>().also { m -> file.declarations.forEachIndexed { i, d -> m[d] = i } }
        val used = java.util.IdentityHashMap<GoDecl, Set<String>>() // lookups only
        fun usedIn(d: GoDecl): Set<String> = used.getOrPut(d) { ScopeNames.of(listOf(d)) }
        val kept = LinkedHashMap<IrDeclaration, Kept>()
        for (d in names.softLocals) {
            val soft = names.softName(d) ?: continue
            val unit = unitOf(d, file, unitIndex) ?: continue
            val escaped = names.local(d)
            // Go scopes a local to its function: what counts is the Go top-level declarations of the unit that name the local
            if (escaped == soft || units[unit].any { g -> escaped in usedIn(g) && soft in usedIn(g) }) continue
            kept[d] = Kept(unit, escaped, soft)
        }
        if (kept.isEmpty()) return result
        for ((d, k) in kept) names.renameLocal(d, k.soft)
        val diagnosticsMark = diagnostics.all.size
        val embedsMark = embedUses.size
        val second = gen()
        val again = second.generate()
        // the diagnostics and the @GoEmbed uses are those of the first generation
        for (d in diagnostics.all.drop(diagnosticsMark)) diagnostics.withdraw(d)
        while (embedUses.size > embedsMark) embedUses.removeAt(embedUses.size - 1)
        val units2 = second.units(again.decls)
        val decls = ArrayList<GoDecl>()
        for (i in units.indices) {
            val renamed = kept.values.filter { it.unit == i }.associate { it.escaped to it.soft }
            val same = renamed.isNotEmpty() && units2.size == units.size && units2[i].size == units[i].size && units[i].indices.all { j -> ScopeNames.renamedOnly(listOf(units[i][j]), listOf(units2[i][j]), renamed) }
            if (same) { decls += units2[i]; continue }
            decls += units[i]
            for ((d, k) in kept) if (k.unit == i) names.renameLocal(d, k.escaped)
        }
        return result.copy(decls = decls)
    }

    /** A local of [generateFile] that keeps its Kotlin name [soft] instead of [escaped] if its top-level declaration (the [unit]-th of the file) allows. */
    private class Kept(val unit: Int, val escaped: String, val soft: String)

    /** The index in [file]'s declarations of the top-level declaration that holds [d]; null when its parents do not lead there. */
    private fun unitOf(d: IrDeclaration, file: IrFile, index: java.util.IdentityHashMap<IrDeclaration, Int>): Int? {
        var x: IrDeclaration = d
        repeat(1000) {
            val p = runCatching { x.parent }.getOrNull() ?: return null
            if (p === file) return index[x]
            x = p as? IrDeclaration ?: return null
        }
        return null
    }

    /** The first layer that uses each of the [keyClasses] as a key (P-809): the key struct that only a test needs takes no name from the main code. */
    private fun keyLayers(keyClasses: Set<IrClass>, layers: SourceLayers, userFiles: List<IrFile>): Map<IrClass, SourceLayer> {
        val out = keyClasses.associateWithTo(HashMap()) { SourceLayer.MAIN } // lookups only
        if (keyClasses.isEmpty()) return out
        // of a class that a layer does not have as a key, the next one may be the first
        for ((layer, next) in layers.present.zipWithNext()) for (c in keyClasses - MapKeys.scan(layers.upTo(layer, userFiles))) out[c] = next
        return out
    }

    /**
     * The local qualifiers of the Go packages that the program names (a call, a constructor or a type of a binding stub): a local of the program is not called like
     * one of them, it would hide the import (`val json = 1` next to `json.Marshal`, Q161).
     */
    private fun goQualifiers(files: List<IrFile>): Set<String> {
        val found = java.util.TreeSet<String>()
        fun type(t: org.jetbrains.kotlin.ir.types.IrType) {
            val simple = t as? org.jetbrains.kotlin.ir.types.IrSimpleType ?: return
            (simple.classifier.owner as? org.jetbrains.kotlin.ir.declarations.IrClass)?.let { c -> GoStub.of(c)?.takeIf { it.pkg.isNotEmpty() }?.let { found += it.pkgName.ifEmpty { ImportRegistry.defaultName(it.pkg) } } }
            for (a in simple.arguments) (a as? org.jetbrains.kotlin.ir.types.IrTypeProjection)?.let { type(it.type) }
        }
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) {
                GoStub.packageOf(expression.symbol.owner)?.let { found += GoStub.packageNameOf(expression.symbol.owner) ?: ImportRegistry.defaultName(it) }
                super.visitCall(expression)
            }
            override fun visitConstructorCall(expression: org.jetbrains.kotlin.ir.expressions.IrConstructorCall) {
                GoStub.packageOf(expression.symbol.owner)?.let { found += GoStub.packageNameOf(expression.symbol.owner) ?: ImportRegistry.defaultName(it) }
                super.visitConstructorCall(expression)
            }
            override fun visitVariable(declaration: org.jetbrains.kotlin.ir.declarations.IrVariable) { type(declaration.type); super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: org.jetbrains.kotlin.ir.declarations.IrValueParameter) { type(declaration.type); super.visitValueParameter(declaration) }
        }, null)
        return found
    }

    /**
     * Inline functions that some call or `::f` still names after the inliner ran (S2-01): only those get a Go function. A user
     * `inline fun` whose every call was inlined leaves no helper behind.
     */
    private fun referencedInline(files: List<IrFile>): Set<IrSymbol> {
        val found = HashSet<IrSymbol>()
        for (f in files) f.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitCall(expression: IrCall) { if (expression.symbol.owner.isInline) found += expression.symbol; super.visitCall(expression) }
            override fun visitFunctionReference(expression: IrFunctionReference) { found += expression.symbol; super.visitFunctionReference(expression) }
        }, null)
        return found
    }

    /**
     * P-506: a program with a `LinkedHashMap`, a `LinkedHashSet` or another map or set of rt imports what makes them JSON, in its files with `encoding/json`. P-809: when only tests or fixtures
     * have such a table, the main file with `encoding/json` stays as it is and the file with the table has the import. [tables]: the files with one; [inHeader]: a library header has one.
     */
    private class LinkedJson(private val tables: Set<IrFile>, private val inHeader: Boolean, private val layers: SourceLayers) {
        private val withJson = HashSet<SourceLayer>()

        private fun upTo(layer: SourceLayer): Boolean = inHeader || tables.any { layers.of(it) <= layer }

        /** Asked for the files in their order, the main sources first. */
        fun neededIn(file: IrFile, json: Boolean): Boolean {
            val layer = layers.of(file)
            if (json) withJson += layer
            return json && upTo(layer) || file in tables && withJson.any { !upTo(it) }
        }
    }
    private var orderedTables = LinkedJson(emptySet(), false, SourceLayers())

    private fun hasOrderedTable(e: IrElement): Boolean {
        var found = false
        fun scan(t: IrType) { if (TypeMapper.isHashed(t)) found = true else (t as? IrSimpleType)?.arguments?.forEach { a -> (a as? IrTypeProjection)?.type?.let(::scan) } }
        e.accept(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitField(declaration: org.jetbrains.kotlin.ir.declarations.IrField) { scan(declaration.type); super.visitField(declaration) }
            override fun visitExpression(expression: IrExpression) { scan(expression.type); super.visitExpression(expression) }
        }, null)
        return found
    }

    /**
     * P-771: true when the Go variable of the local [source] can be the one of [v], a `val` that copies it: their Go types are the same. Reads of [v] are of its own Kotlin type, so
     * a `*Sq` cannot be a `Shape?` (`x == null` of a typed nil, `x is Ci` of no interface), nor a `[]*Sq` a `List<Shape>`. A `MutableList` that nothing shares is the slice.
     */
    private fun sameLocalType(source: IrVariable, v: IrVariable, lists: MutableLists): Boolean {
        if (source.type == v.type) return true
        fun type(l: IrVariable): GoType? = TypeMapper.map(l.type).let { if (lists.isPrivate(l.symbol) && it is GoType.Pointer) it.elem else it }
        return type(source)?.let { it == type(v) } == true
    }

    /** P-138: a `val` [v] that copies the hoisted local [source] can be that local; a `MutableList` that is shared (`*[]T`) is dereferenced for its copy. */
    private fun isOneLocal(source: IrVariable, v: IrVariable, lists: MutableLists): Boolean =
        (!TypeMapper.isMutableList(source.type) || lists.isPrivate(source.symbol)) && sameLocalType(source, v, lists)

    private companion object {
        val INCDEC = setOf(IrStatementOrigin.PREFIX_INCR, IrStatementOrigin.PREFIX_DECR, IrStatementOrigin.POSTFIX_INCR, IrStatementOrigin.POSTFIX_DECR)
        val NEGATED_COMPARISON: Map<String, String> = linkedMapOf("<" to ">=", "<=" to ">", ">" to "<=", ">=" to "<")
        val COMPOUND: Map<IrStatementOrigin, String> = linkedMapOf(
            IrStatementOrigin.PLUSEQ to "+", IrStatementOrigin.MINUSEQ to "-", IrStatementOrigin.MULTEQ to "*",
            IrStatementOrigin.DIVEQ to "/", IrStatementOrigin.PERCEQ to "%",
        )
    }

    private inner class FileGen(private val file: IrFile, private val userFiles: Set<IrFile>, private val names: GoNaming, private val referencedInline: Set<IrSymbol>, private val lists: MutableLists, erased: Set<IrClass>, keys: Set<IrClass>, private val goNil: GoNilReads, private val fixed: FixedArrays, baseReads: Set<IrClass>, private val varargs: VarargWrites) : ClassHost {
        /** P-240 (GK-069): the local classes of this file reported as unsupported, and the diagnostics of uses of a local class reported before the class itself. */
        private val reportedLocalClasses = HashSet<LocalClassUses.Key>()
        private val localClassUses = HashMap<LocalClassUses.Key, MutableList<GoktDiagnostic>>() // lookups only
        private val imports = ImportRegistry(names.packageNamesFor(file))
        private val classes = ClassCodegen(this, names).also { it.referencedInline = referencedInline; it.erasedClasses = erased; it.keyClasses = keys; it.baseReadClasses = baseReads; it.closedWorld = closedWorld }
        private val goCalls = GoCalls(this)
        private val generics = Generics(this, names)
        private var currentFn: IrFunction? = null // the function whose Go body is being generated (a lambda inside a function: the lambda)
        /** Innermost last: the loops and Go `switch`es a plain `break` could mean (a plain `continue` means the innermost loop). */
        private var breakables = ArrayList<IrElement>()
        private var labels = Labels()
        /** The `select` (its call) that a `return@onReceive` of the case lambda being generated leaves, P-31; a lookup only. */
        private val caseTargets = java.util.IdentityHashMap<IrFunction, IrElement>()
        /** The `try` closures that the code being generated is inside of, innermost last (S4-02); empty in the body of a function or lambda itself. */
        private var tryFrames = ArrayList<TryFrame>()
        /** The Go variable that holds the deferred blocks of the function being generated, when one of its `defer`s is in a try block (Q151). */
        private var deferList: String? = null
        /** Set by [discarded] when a statement was left out on purpose: a pure value that nothing reads. */
        private var dropped = false
        /** Variables read and local functions called or referenced anywhere in the current top-level function (lambdas included); what Go sees used is [UnusedLocals]' question. */
        private var reads: Set<IrSymbol> = emptySet()
        /** P-328 (MK-12): how often each symbol of [reads] is read (by the rules of [readsOf]); lookups only. */
        private var readCounts: Map<IrSymbol, Int> = emptyMap()
        /** P-328 (MK-12): the reads of [readCounts] that went with statements that produced no Go ([lostReads]); lookups only. */
        private val lostReadCounts = HashMap<IrSymbol, Int>()
        /** P-328: the reads counted into [lostReadCounts] (identity), so a read is counted once however many statements without Go contain it. */
        private val lostReadNodes: MutableSet<IrGetValue> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())
        /** The Go name of the iterator of a `for` over a user class (S3-11), see [userIteratorLoop]: a lookup only, never iterated. */
        private val loopIterators = HashMap<IrSymbol, String>()
        /** The induction variable of a counting loop, declared by its `for` header instead of a statement of its own. */
        private var inductionVar: IrVariable? = null
        /** True when this file has a `@GoEmbed` String or ByteArray: it imports `embed` for its side effect. */
        private var embedBlank = false
        /** P-246: which `try` needs no closure called at once (ADR-0006 amendment). */
        private val shapes = TryShapes(classes::isMember, names::hasAccessorMethods, names::local)
        /** P-246: the Go value of an IR expression made before the expression is generated (the value `_t1` of the Go call of an error check); a lookup only. */
        private val presets = java.util.IdentityHashMap<IrExpression, GoExpr>()
        /** P-246: the tail `try` of each function asked about ([TryShapes.tail]); a lookup only, never iterated. */
        private val tails = java.util.IdentityHashMap<IrFunction, java.util.Optional<TryShapes.Tail>>()
        /** P-246: the name of the result of a function whose declaration names it ([bodySignature]); a lookup only. */
        private val namedResults = java.util.IdentityHashMap<IrFunction, String>()
        /** P-246: the result temporary of the tail `try` being generated: a store into it in the body is the function's `return` of the value. */
        private var storeReturns: IrSymbol? = null

        fun generate(): GoFile = TypeMapper.withGoQualifier(imports::use) { names.inFile(file, { imports.use(it.importPath, it.name) }) { generateFile() } }

        /** Where the Go of each declaration of the file starts in the declarations of the [GoFile] (P-245), set by [generate]. */
        private val unitStarts = ArrayList<Int>()

        /** The declarations of [decls] (those of the [GoFile] this generated) per declaration of the file, in order. */
        fun units(decls: List<GoDecl>): List<List<GoDecl>> = unitStarts.indices.map { i -> decls.subList(unitStarts[i], unitStarts.getOrElse(i + 1) { decls.size }) }

        private fun generateFile(): GoFile {
            val decls = ArrayList<GoDecl>()
            for (d in file.declarations) {
                unitStarts += decls.size
                when (d) {
                    // a body-less function is an intrinsic (S2-06, nothing to emit) or reported where it is called
                    is IrSimpleFunction -> if (d.body != null && (!d.isInline || d.symbol in referencedInline)) function(d)?.let { decls += it; throwsWrapper(d)?.let { w -> decls += w } }
                    is IrProperty -> property(d, decls)
                    is IrClass -> if (d !in unmadeObjects) { embedInClass(d); classes.declare(d, decls) }
                    // a `typealias` is plain substitution (P-129, Q287): the IR types are already expanded, the Go has no declaration for it
                    is IrTypeAlias -> {}
                    else -> unsupported(d, "declaration ${d.javaClass.simpleName.removePrefix("Ir").removeSuffix("Impl")}")
                }
            }
            // P-348: the box of an `rt.Opt[X]` read goes where the use reads the Opt itself (before the imports: a rewrite may drop the last use of rt)
            if (optPtrs.isNotEmpty()) OptReads.decls(decls, optPtrs, imports.use(Templates.RT), optWrappers, splitOptReads, optBoxes).let { decls.clear(); decls.addAll(it) }
            // a Go package that a type was mapped to and nothing wrote (S5-07) is not imported
            val tidy = GoTidy.decls(UnusedLocals.decls(decls, imports.use(Templates.RT)), imports.use(Templates.RT)) // before the imports as well: it may drop the last use of rt
            val named = imports.toImports(Qualifiers.used(tidy))
            // `@file:GoBlankImport("path")`: `import _ "path"` for the side effects of the package's `init` (ADR-0013)
            // a String or ByteArray `//go:embed` needs `import _ "embed"`
            val embedImport = if (embedBlank && named.none { it.path == "embed" }) listOf(GoImport("embed", "_")) else emptyList()
            val jsonImport = if (orderedTables.neededIn(file, named.any { it.path == "encoding/json" })) listOf(GoImport(LINKED_JSON, "_")) else emptyList()
            // P-712: a class whose `equals` does something for null switches the comparisons of rt
            val nullEqualsImport = if (nullEquals.isNotEmpty() && file.declarations.any { it is IrClass && it !in unmadeObjects && NullEqualsLowering.ownEquals(it)?.runsForNull == true }) listOf(GoImport(NULL_EQUALS, "_")) else emptyList()
            val blank = embedImport + jsonImport + nullEqualsImport + file.annotations.filter { it.type.classFqName?.asString() == "gokotlin.GoBlankImport" }
                .mapNotNull { a -> ((a.arguments.getOrNull(0) as? org.jetbrains.kotlin.ir.expressions.IrConst)?.value as? String) ?: run { unsupported(a, "@GoBlankImport needs a string literal"); null } }
                .distinct().filter { p -> named.none { it.path == p } && jsonImport.none { it.path == p } }.map { GoImport(it, "_") }
            val all = (named + blank).sortedWith(compareBy<GoImport>({ if (Imports.isStd(it.path)) 0 else 1 }, { it.path }))
            val isTest = isTestFile(file)
            // `@file:GoBuild("expr")` (P-126, ADR-0042): `//go:build expr` before the package clause
            val build = file.annotations.filter { it.type.classFqName?.asString() == "gokotlin.GoBuild" }.mapNotNull { a ->
                val expr = (a.arguments.getOrNull(0) as? org.jetbrains.kotlin.ir.expressions.IrConst)?.value as? String
                when {
                    expr == null -> { problem(a, "@GoBuild needs a string literal"); null }
                    else -> BuildConstraint.problem(expr)?.let { problem(a, "@GoBuild(\"$expr\"): $it"); null } ?: expr.trim()
                }
            }.let { if (it.size > 1) { problem(file.annotations.first { a -> a.type.classFqName?.asString() == "gokotlin.GoBuild" }, "@GoBuild twice on one file (combine the expressions with &&)"); null } else it.singleOrNull() }
            return GoFile(packages?.of(file.packageFqName.asString())?.name ?: packageName, all, tidy, SourcePos(file.fileEntry.name, 1, 1), test = isTest, buildConstraint = build,
                comments = sourceForms.comments(file.fileEntry.name).map { GoComment(it.text, it.target, it.owner) })
        }

        // ------------------------------------------------------------ positions and diagnostics

        override fun importPkg(path: String, packageName: String?): String = imports.use(path, packageName)

        // P-247: a getter that is a Go function or method has the KDoc of its property
        override fun doc(d: IrDeclaration): List<String> =
            sourceForms.doc(d).ifEmpty { (d as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.takeIf { it.getter === d }?.let(sourceForms::doc).orEmpty() }

        override fun valueRead(at: IrElement, d: IrValueDeclaration): GoExpr? = local(at, d)?.let { goErrorRead(d, Ident(it, pos(at))) }

        override fun preset(e: IrExpression): GoExpr? = presets[e]

        /**
         * P-304: the locals that hold a func value that Go made as Go's value, with the Go call that made it (`GoCalls.goFuncLocalsOf`), of the functions generated so far: merged,
         * not replaced, so that a body generated inside another one (a member of a local class) leaves the outer function's locals in place. A lookup by symbol only.
         */
        private var goFuncLocals: Map<IrSymbol, IrCall> = emptyMap()

        override fun goFuncLocal(d: IrValueDeclaration): IrCall? = goFuncLocals[d.symbol]

        // ------------------------------------------------------------ P-287: a lambda written in the signature of the Go func type it is passed as

        /** The parameters of the lambdas of [goFuncLit] that Go passes as an `error`: Kotlin reads each as the `GoError?` `rt.WrapError(err)`. A lookup by identity only. */
        private val goErrorParams: MutableSet<IrValueDeclaration> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** The lambdas of [goFuncLit] whose Go result is an `error`: `return v` is `return rt.ErrorOf(v)`. A lookup by identity only. */
        private val goErrorResults: MutableSet<IrFunction> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** P-314: the lambdas of [goFuncLit] whose Go results are `(T, error)` and whose Kotlin result is the `T`: `return v` is `return v, nil`. A lookup by identity only. */
        private val goThrownResults: MutableSet<IrFunction> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** The read [x] of [d]: `rt.WrapError(x)` for a parameter of [goErrorParams] (a Go `error` that Kotlin sees as `GoError?`), else [x]. */
        private fun goErrorRead(d: IrValueDeclaration, x: GoExpr): GoExpr =
            if (d in goErrorParams) Call(Selector(Ident(imports.use(Templates.RT)), "WrapError"), listOf(x), pos = x.pos) else x

        /** The Go `error` of the Kotlin `GoError?` [x]: `nil` stays `nil`, `rt.WrapError(e)` is `e` again (the error that Go gave, as for a Go argument), else `rt.ErrorOf(x)`. */
        private fun goErrorOf(x: GoExpr): GoExpr {
            if (x is Ident && x.name == "nil") return x
            wrappedError(x)?.let { return it }
            return Call(Selector(Ident(imports.use(Templates.RT)), "ErrorOf"), listOf(x), pos = x.pos)
        }

        /** The `e` of `rt.WrapError(e)`, or null. */
        private fun wrappedError(x: GoExpr): GoExpr? {
            val c = x as? Call ?: return null
            val sel = c.fn as? Selector ?: return null
            if (sel.sel != "WrapError" || c.args.size != 1 || (sel.x as? Ident)?.name != imports.use(Templates.RT)) return null
            return c.args.single()
        }

        override fun goFuncLit(f: IrSimpleFunction, params: List<String>, result: String): FuncLit? {
            val body = f.body as? IrBlockBody ?: run { unsupported(f, "lambda without a block body"); return null }
            val sig = signature(f)
            val regular = f.parameters.filter { it.kind == IrParameterKind.Regular }
            if (sig.params.size != params.size || regular.size != params.size) { unsupported(f, "a lambda whose parameters do not match the Go function type"); return null }
            val error = GoType.Named(null, "error")
            regular.forEachIndexed { i, p -> if (params[i] == "error") goErrorParams += p }
            val errorResult = result == "error"
            if (errorResult) goErrorResults += f
            // P-314: `(T, error)` of a named func type (`jwt.Keyfunc`): the lambda returns the `T`, the error is the exception it throws
            val thrown = result == "thrown"
            val value = if (thrown) sig.results.singleOrNull() ?: run { unsupported(f, "a lambda without a result for a Go function type with the results (T, error)"); return null } else null
            if (thrown) goThrownResults += f
            val block = functionBody0(f, body)
            val goParams = sig.params.mapIndexed { i, p -> if (params[i] == "error") p.copy(type = error) else p }
            if (value != null) {
                if (body.statements.all { shapes.safeStatement(it, f) }) return FuncLit(Signature(goParams, listOf(Param(null, value.type), Param(null, error)), sig.variadic), block, pos(f))
                // an exception that the body throws is the error, a GoError its Go error (`defer rt.CaughtValue(&err)`); the value result stays the zero value then and is named `_`
                val taken = ScopeNames.of(listOf(block)) + goParams.mapNotNull { it.name }
                val name = generateSequence(0) { it + 1 }.map { if (it == 0) "err" else "err_$it" }.first { it !in taken && it !in names.packageNamesFor(file) }
                val p = pos(f)
                val caught = Defer(Call(Selector(Ident(imports.use(Templates.RT)), "CaughtValue", p), listOf(Unary("&", Ident(name, p), p)), pos = p), p)
                return FuncLit(Signature(goParams, listOf(Param("_", value.type), Param(name, error)), sig.variadic), block.copy(stmts = listOf(caught) + block.stmts), p)
            }
            if (!errorResult) return FuncLit(Signature(goParams, sig.results, sig.variadic), block, pos(f))
            // an exception that the body throws is the error that Go gets (S5-08's rule): `defer rt.Caught(&result)`; a body that cannot throw needs none
            if (body.statements.all { shapes.safeStatement(it, f) }) return FuncLit(Signature(goParams, listOf(Param(null, error)), sig.variadic), block, pos(f))
            val taken = ScopeNames.of(listOf(block)) + goParams.mapNotNull { it.name }
            val name = generateSequence(0) { it + 1 }.map { if (it == 0) "result" else "result_$it" }.first { it !in taken && it !in names.packageNamesFor(file) }
            val p = pos(f)
            val caught = Defer(Call(Selector(Ident(imports.use(Templates.RT)), "Caught", p), listOf(Unary("&", Ident(name, p), p)), pos = p), p)
            return FuncLit(Signature(goParams, listOf(Param(name, error)), sig.variadic), block.copy(stmts = listOf(caught) + block.stmts), p)
        }

        override fun localFunctionRead(at: IrElement, f: IrSimpleFunction): GoExpr? = local(at, f)?.let { Ident(it, pos(at)) }

        override fun pos(e: IrElement): SourcePos? {
            if (e.startOffset < 0) return null
            val fe = file.fileEntry
            return SourcePos(fe.name, fe.getLineNumber(e.startOffset) + 1, fe.getColumnNumber(e.startOffset) + 1)
        }

        override fun unsupported(e: IrElement, what: String) = problem(e, "unsupported: $what")

        override fun warn(e: IrElement, what: String) {
            val p = pos(e)
            diagnostics.report(GoktDiagnostic(file.fileEntry.name, p?.line ?: 0, p?.col ?: 0, what, warning = true))
        }

        override fun problem(e: IrElement, what: String) = problem(e, what, null)

        /** [reason]: [what] without the call that it names, see [GoktDiagnostic.reasonInCall]. */
        private fun problem(e: IrElement, what: String, reason: String?) {
            val p = pos(generatedFrom(e) ?: e)
            val d = GoktDiagnostic(file.fileEntry.name, p?.line ?: 0, p?.col ?: 0, what).also { it.reasonInCall = reason }
            // P-240 (GK-069): a use of a local class that is reported already is no problem of its own
            val locals = LocalClassUses.mentioned(e)
            if (locals.any { it in reportedLocalClasses }) { diagnostics.suppress(); return }
            diagnostics.report(d)
            for (k in locals) localClassUses.getOrPut(k) { ArrayList() } += d
        }

        /** P-811: the property that [e], a call in the generated `equals`, `hashCode` or `toString` of a data or value class, reads: such a call has the position of the class. Null for any other element. */
        private fun generatedFrom(e: IrElement): IrProperty? {
            val fn = currentFn as? IrSimpleFunction ?: return null
            if (e !is IrCall || listOf("equals", "hashCode", "toString").none { isGeneratedMember(fn, it) }) return null
            return e.arguments.firstNotNullOfOrNull { (it as? IrGetField)?.symbol?.owner?.correspondingPropertySymbol?.owner }?.takeIf { it.startOffset >= 0 }
        }

        /**
         * A local class (S3-17) that is still in its function captures something (LocalClassLowering lifts the others to the file, P-317): it is reported at its declaration,
         * with what it captures; the uses reported before it are its consequences and taken back, later ones are not reported ([problem]).
         */
        private fun localClass(c: IrClass) {
            unsupported(c, gokotlin.backend.lower.LocalClasses.message(c))
            val k = LocalClassUses.key(c)
            if (reportedLocalClasses.add(k)) localClassUses.remove(k)?.forEach { diagnostics.withdraw(it) }
        }

        /** A name safe to put in the Go AST. [GoNaming] already escaped everything it knows; what is left (compiler-made special names) is reported. */
        private fun ident(e: IrElement, name: String): String? =
            if (name.split('.').all { GoNames.isValidIdentifier(it) && it !in GoNames.KEYWORDS }) name
            // `<get-x>` of a declaration that was already reported (a local delegated property) says nothing more
            else { if (name.startsWith("<get-") && diagnostics.reports > 0) diagnostics.suppress() else unsupported(e, "name '$name' is not a valid Go identifier"); null }

        /** The parameter `<set-?>` of a setter that the compiler makes (also the one of `class D(g: Gen) : Gen by g`, P-480): `v`, `v_` next to a receiver of that name. */
        private fun setterValue(p: IrValueParameter): String =
            if (((p.parent as? IrFunction)?.parent as? IrClass)?.let { names.receiver(it) } == "v") "v_" else "v"

        private fun local(e: IrElement, d: IrDeclaration): String? = (d as? IrValueParameter)?.takeIf { it.name.asString() == "<set-?>" }?.let(::setterValue) ?: (d as? IrVariable)?.let { loopIterators[it.symbol] } ?: ident(e, names.local(d))
        private fun topLevel(e: IrElement, f: IrSimpleFunction): String? = names.top(f)?.let { ident(e, it) } ?: run { unsupported(e, "function ${f.name} has no Go name"); null }

        override fun goType(e: IrElement, t: IrType): GoType? =
            TypeMapper.map(t)?.also { if (TypeMapper.usesRt(it)) imports.use(Templates.RT) } // `rt.Exception`, `rt.Lazy`, `rt.Pair` ... need the import of rt
                ?: if (TypeMapper.isNothing(t)) GoType.Struct() else run {
                    if (FuncTypes.isSuspendReference(t)) unsuspendedReference(e, "")
                    else unsupported(e, TypeMapper.keyProblem(t) ?: TypeMapper.genericProblem(t) ?: noGoType(t))
                    null
                }

        /** Why the type [t] has no Go type, with a way out where there is one. */
        private fun noGoType(t: IrType): String {
            val type = "type `${TypeMapper.typeText(t)}`"
            fun hasRange(x: IrType): Boolean = (x as? IrSimpleType)?.classFqName?.asString().orEmpty().let { it.startsWith("kotlin.ranges.") && (it.endsWith("Range") || it.endsWith("Progression")) } ||
                (x as? IrSimpleType)?.arguments.orEmpty().any { a -> (a as? IrTypeProjection)?.type?.let(::hasRange) == true }
            fun hasNothing(x: IrType): Boolean = TypeMapper.isNothing(x) || (x as? IrSimpleType)?.arguments.orEmpty().any { a -> (a as? IrTypeProjection)?.type?.let(::hasNothing) == true }
            return when {
                t.isMarkedNullable() && TypeMapper.fqName(t.makeNotNull()) == "kotlin.Unit" ->
                    "a value of type `Unit?` (write an `if`: `if (x != null) f(x) else g()` for `x?.let { f(it) } ?: g()`; `isSuccess` or `exceptionOrNull()` of a `Result<Unit>` for `getOrNull()`)"
                TypeMapper.fqName(t.makeNotNull()) == "kotlin.CharSequence" -> "$type (the only text type here is `String`: write `String`)"
                hasRange(t) -> "$type: a range is no Go value here. Keep its two bounds, or make a list of it (`(a..b).toList()`)"
                // P-832, P-849: a list, a set, a sequence and a function of `Nothing` have one; this is for any other type with it
                hasNothing(t) -> "$type has no Go type: `Nothing` has no value. Give the type of the elements: `mapNotNull<Int, String> { null }`, `emptyList<String>()`"
                else -> "$type has no Go type"
            }
        }

        // ------------------------------------------------------------ declarations

        /**
         * A top-level property is a package-level Go `var` (`const val` of a literal: a Go `const`), its default accessors vanish
         * (reads and writes are the variable), a custom accessor is the function `getX` / `setX`. Go orders package-level
         * initialisation by dependency, not by text (docs/dialect.md); the exported/unexported naming is S1-10.
         */
        private fun property(p: IrProperty, decls: MutableList<GoDecl>) {
            // `val x by lazy` (S3-24): the backing field holds the Lazy, a package variable of the property's name; its getter reads the value (DelegationLowering)
            if (p.isDelegated && p.backingField?.let { TypeMapper.isLazy(it.type) } != true) {
                unsupported(p, "delegated property ${p.name} by something other than lazy (only `by lazy`)"); return
            }
            // an extension property has no backing field: its accessors are functions with the receiver first (S3-10)
            p.backingField?.let { backingVariable(p, it, decls) }
            for (accessor in listOfNotNull(p.getter, p.setter)) {
                if (accessor.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) function(accessor)?.let { decls += it }
            }
        }

        private fun backingVariable(p: IrProperty, field: org.jetbrains.kotlin.ir.declarations.IrField, decls: MutableList<GoDecl>) {
            val name = names.property(p)?.let { ident(p, it) } ?: return
            val type = declType(p, field) ?: return
            // a top-level `lateinit var`, or that of a companion, is the holder `rt.Lateinit[T]`: its reads and writes check and mark it (P-21, Q193, P-701)
            if (p.isLateinit && field.initializer == null) { decls += VarDecl(name, lateinitType(type), pos = pos(p), doc = doc(p)); return }
            embedAnnotation(p)?.let { embedVariable(p, it, field, name, type, decls); return }
            val initExpr = field.initializer?.expression ?: run { unsupported(p, "property ${p.name} without an initializer"); return }
            // P-380 (ADR-0056): `val t = BooleanArray(256)` of a fixed-size table is the zero value, `var t [256]bool`
            if (fixed.isZeroValue(initExpr)) { decls += VarDecl(name, type, pos = pos(p), doc = doc(p)); return }
            // P-348: `var cached: Segment? = null` is the zero `rt.Opt[Segment]`
            if (optDecl(field) && initExpr is IrConst && initExpr.value == null) { decls += VarDecl(name, type, pos = pos(p), doc = doc(p)); return }
            val folded = if (initExpr is IrBlock && initExpr.origin == GoktOrigins.INIT_FUNC) initFunc(initExpr) else {
                // P-543: the literals in it are read as those of a function (`_ = x` only behind a local that nothing reads)
                reads = readsOf(field.initializer!!)
                exprInto(initExpr, field)
            }
            if (folded == null) return
            if (starts.setsInInit(p)) { setInInit(p, name, type, folded, decls); return }
            // P-247: a `const val` as written (`1 << 10`), when Go gives that the value of the constant
            val source = if (p.isConst && initExpr is IrConst) constSource(p, initExpr) else null
            val init = source ?: folded
            // P-217: a property is declared at its type by the rule of a local; a constant as written has its type unless it is Go's default (a reference to an
            // untyped `Int` constant does not make a `Long` one `int64`)
            // P-765: a `var` with a value that has a Go type of its own is declared at its type, as a local; a `val` keeps the short form, which its readers know of ([ownTypeProperty])
            val own = hasOwnGoType(initExpr, init, field.type) && !(ownTypeProperty(p) && (!p.isVar || init is FuncLit))
            val natural = !(p.isConst && initExpr is IrConst && initExpr.value is Double && GoConstants.isTyped(initExpr)) && !needsDeclaredType(field.type, p.isVar, goValueType(initExpr)) && !own && (TypeMapper.fqName(field.type) in TypeMapper.CONST_DEFAULTS || (source == null && GoTyping.isTyped(init)))
            val goType = if (natural) null else type
            // P-479: -0.0, an Infinity and a NaN are calls in Go, so the `const val` of one is a variable
            decls += if (p.isConst && initExpr is IrConst && (initExpr.value !is Number || GoConstants.of(initExpr) != null)) ConstDecl(name, init, type = goType, pos = pos(p), doc = doc(p))
            else VarDecl(name, goType, init, pos(p), doc = doc(p))
        }

        override fun setsInInit(p: IrProperty): Boolean = starts.setsInInit(p)

        /**
         * P-879: `var F func(int) int` and `func init() { F = .. }`, for a property whose initialiser Go does not take in the declaration ([StartOrder]). Where the order of the file is not the one in
         * which the variables get their values, `func initF()` instead, and behind the last of them the `init()` that calls all of these.
         */
        override fun setInInit(p: IrProperty, name: String, type: GoType, value: GoExpr, decls: MutableList<GoDecl>) {
            val at = pos(p)
            fun function(called: String, body: List<GoStmt>) = FuncDecl(null, called, body = Block(body, at), pos = at)
            decls += VarDecl(name, type, pos = at, doc = doc(p))
            val set = Assign(listOf(Ident(name, at)), "=", listOf(value), at)
            decls += function(if (starts.isOrdered(p)) names.startFunction(p) ?: return else "init", listOf(set))
            starts.callsBehind(p)?.let { all -> decls += function("init", all.map { ExprStmt(Call(Ident(names.startFunction(it) ?: return, at), emptyList(), pos = at), at) }) }
        }

        /**
         * P-247: the initializer of the integer `const val` [p] as written ([gokotlin.frontend.ConstForm]: `1 << 10`, `0x7f`, `KIB << 10`), or null when Go would not give it the
         * value [folded] that Kotlin gives the constant. Go evaluates a constant expression exactly; the form is evaluated the same way here, each step within 64 bits,
         * and must come out at the folded value (a 64-bit wrap or a shift by 64 or more, which the dialect folds like Go's run-time arithmetic, does not). A reference is to another integer `const val` of the
         * program that is a Go constant: of an `Int` constant (untyped in Go) from any one, of a `Long` constant (`int64`) from a `Long` one.
         */
        private fun constSource(p: IrProperty, folded: IrConst): GoExpr? {
            val form = sourceForms.constForm(p) ?: return null
            val expected = (folded.value as? Number)?.toLong()?.let(java.math.BigInteger::valueOf) ?: return null
            val own = TypeMapper.fqName(p.backingField?.type ?: return null)
            val min = java.math.BigInteger.valueOf(Long.MIN_VALUE)
            val max = java.math.BigInteger.valueOf(Long.MAX_VALUE)
            fun refValue(t: IrProperty): java.math.BigInteger? {
                val kind = TypeMapper.fqName(t.backingField?.type ?: return null)
                val allowed = when (own) { "kotlin.Int" -> kind == "kotlin.Int"; "kotlin.Long" -> kind == "kotlin.Int" || kind == "kotlin.Long"; else -> false }
                if (!allowed || !t.isConst || (t.parent !is IrFile && (t.parent as? IrClass)?.isCompanion != true)) return null
                return ((t.backingField?.initializer?.expression as? IrConst)?.value as? Number)?.toLong()?.let(java.math.BigInteger::valueOf)
            }
            fun eval(f: gokotlin.frontend.ConstForm): java.math.BigInteger? {
                val v = when (f) {
                    is gokotlin.frontend.ConstForm.Literal -> f.value
                    is gokotlin.frontend.ConstForm.Ref -> refValue(f.property)
                    is gokotlin.frontend.ConstForm.Unary -> eval(f.x)?.let { x -> when (f.op) { "-" -> x.negate(); "+" -> x; "^" -> x.not(); else -> null } }
                    is gokotlin.frontend.ConstForm.Binary -> {
                        val l = eval(f.l) ?: return null
                        val r = eval(f.r) ?: return null
                        when (f.op) {
                            "+" -> l.add(r); "-" -> l.subtract(r); "*" -> l.multiply(r)
                            "/" -> if (r.signum() == 0) null else l.divide(r) // Go truncates toward zero, as BigInteger does
                            "%" -> if (r.signum() == 0) null else l.rem(r)
                            "&" -> l.and(r); "|" -> l.or(r); "^" -> l.xor(r)
                            "<<" -> if (r.signum() < 0 || r > java.math.BigInteger.valueOf(64)) null else l.shiftLeft(r.toInt())
                            ">>" -> if (r.signum() < 0) null else if (r > java.math.BigInteger.valueOf(64)) (if (l.signum() < 0) java.math.BigInteger.ONE.negate() else java.math.BigInteger.ZERO) else l.shiftRight(r.toInt())
                            else -> null
                        }
                    }
                }
                return v?.takeIf { it >= min && it <= max }
            }
            if (eval(form) != expected) return null
            fun expr(f: gokotlin.frontend.ConstForm): GoExpr? = when (f) {
                is gokotlin.frontend.ConstForm.Literal -> BasicLit(LitKind.INT, f.text)
                is gokotlin.frontend.ConstForm.Ref -> names.property(f.property)?.let { QualifiedName.expr(it) }
                is gokotlin.frontend.ConstForm.Unary -> expr(f.x)?.let { Unary(f.op, it) }
                is gokotlin.frontend.ConstForm.Binary -> expr(f.l)?.let { l -> expr(f.r)?.let { r -> Binary(f.op, l, r) } }
            }
            return expr(form)
        }

        /** `@GoEmbed` is for a top-level property: the Go directive has no place on a field. */
        private fun embedInClass(c: IrClass) {
            for (m in c.declarations) when (m) {
                is IrProperty -> if (embedAnnotation(m) != null) problem(m, "@GoEmbed is for a top-level property, '${m.name}' is a member of ${c.name}")
                is IrClass -> embedInClass(m)
                else -> {}
            }
        }

        private fun embedAnnotation(p: IrProperty): org.jetbrains.kotlin.ir.expressions.IrConstructorCall? =
            p.annotations.firstOrNull { it.type.classFqName?.asString() == EMBED_ANNOTATION }

        /**
         * P-117, ADR-0041: `@GoEmbed("a.txt", "dir") val x: String = embedded()` is `//go:embed a.txt dir` on `var x string`. The initializer is only the placeholder `embedded()` that Kotlin needs
         * (a `val` has to be initialized), no Go is written for it. The driver finds the files ([embeds]); problems of the declaration are reported here, those of the patterns by the driver.
         */
        private fun embedVariable(p: IrProperty, ann: org.jetbrains.kotlin.ir.expressions.IrConstructorCall, field: org.jetbrains.kotlin.ir.declarations.IrField, name: String, type: GoType, decls: MutableList<GoDecl>) {
            val fq = TypeMapper.fqName(field.type)
            val kind = when {
                field.type.isMarkedNullable() -> null
                fq == "kotlin.String" -> "string"
                fq == "kotlin.ByteArray" -> "bytes"
                fq == "go.embed.FS" -> "fs"
                else -> null
            }
            if (kind == null) { problem(p, "@GoEmbed needs a property of type String, ByteArray or go.embed.FS (not null), '${p.name}' has type ${TypeMapper.typeText(field.type)}"); return }
            if (p.isVar || p.isConst || p.isLateinit || p.isDelegated || p.getter?.origin?.let { it != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR } == true) {
                problem(p, "@GoEmbed needs a plain top-level 'val' without 'by', 'lateinit', 'const' or an accessor"); return
            }
            val call = field.initializer?.expression as? org.jetbrains.kotlin.ir.expressions.IrCall
            if (call?.symbol?.owner?.kotlinFqName?.asString() != "gokotlin.embedded") { problem(p, "the initializer of a @GoEmbed property is 'embedded()' (the file is the value, there is nothing to compute)"); return }
            val patterns = ((ann.arguments.getOrNull(0) as? IrVararg)?.elements ?: emptyList()).map { (it as? org.jetbrains.kotlin.ir.expressions.IrConst)?.value as? String ?: run { problem(ann, "@GoEmbed needs string literals as patterns"); return } }
            if (patterns.isEmpty()) { problem(ann, "@GoEmbed needs at least one pattern"); return }
            if (kind != "fs" && patterns.size > 1) { problem(ann, "@GoEmbed of a ${if (kind == "string") "String" else "ByteArray"} embeds one file, ${patterns.size} patterns need go.embed.FS"); return }
            embedBlank = embedBlank || kind != "fs"
            val at = pos(p)
            embedUses += EmbedUse(file.packageFqName.asString(), file.fileEntry.name, at?.line ?: 0, at?.col ?: 0, patterns, kind)
            val directive = listOf("go:embed " + patterns.joinToString(" ") { embedQuote(it) })
            when (kind) {
                "string" -> decls += VarDecl(name, type, null, at, directive, doc(p))
                // Kotlin's ByteArray is `[]int8` and an FS is passed as a pointer: the file variable has Go's type, the property is a view of it (the same memory)
                "bytes" -> {
                    val raw = "_embed_$name"
                    decls += VarDecl(raw, GoType.Slice(GoType.Named(null, "byte")), null, at, directive)
                    decls += VarDecl(name, null, Call(Selector(Ident(imports.use(Templates.RT), at), "Int8s", at), listOf(Ident(raw, at)), pos = at), at, doc = doc(p))
                }
                else -> {
                    val raw = "_embed_$name"
                    decls += VarDecl(raw, (type as? GoType.Pointer)?.elem ?: type, null, at, directive)
                    decls += VarDecl(name, null, Unary("&", Ident(raw, at), at), at, doc = doc(p))
                }
            }
        }

        /** Go's pattern syntax: a pattern with a space is quoted. */
        private fun embedQuote(p: String): String = if (p.any { it == ' ' || it == '"' || it == '`' || it == '\\' }) BasicLit.quote(p) else p

        /** `rt.Lateinit[T]`: the Go type of a `lateinit var` of the Go type [t] that is top-level, local or a companion's (P-21, Q193, P-701). */
        private fun lateinitType(t: GoType): GoType = GoType.Named(imports.use(Templates.RT), "Lateinit", listOf(t))

        /** `x.Get("x")` / `x.Set(v)` / `x.IsSet()`: a method of the holder [holder] of a `lateinit var` that is not a class member; an object has the pointer to it (P-858). */
        private fun lateinitCall(holder: GoExpr, method: String, args: List<GoExpr>, p: SourcePos?): GoExpr =
            Call(Selector(if (holder is Star) holder.x else holder, method, p), args, pos = p)


        /** `func() T { statements; return v }()`: the initializer of a property that needs statements (see [GoktOrigins.INIT_FUNC]). */
        private fun initFunc(b: IrBlock): GoExpr? {
            val f = b.statements.singleOrNull() as? IrSimpleFunction ?: run { unsupported(b, "malformed property initializer"); return null }
            reads = readsOf(f.body ?: return null)
            localNames = localNamesOf(f, f.body!!)
            sharedLocalNames = sharedNamesOf(f, f.body!!)
            madeNames.clear()
            splitLookups = splitLookupsOf(f.body!!)
            goFuncLocals = goFuncLocals + goCalls.goFuncLocalsOf(f.body!!)
            tryCopies = tryCopiesOf(f, f.body!!)
            if (TypeMapper.isUnit(f.returnType)) unitResults += f // P-875: `val b = println("x")`
            return funcLit(f)?.let { Call(it, emptyList(), pos = pos(b)) }
        }

        private fun function(f: IrSimpleFunction): FuncDecl? {
            // a `@Throws` function: this is the unexported panicking body, the exported name is its wrapper (P-39)
            val name = names.throwsBody(f)?.let { ident(f, it) } ?: topLevel(f, f)
            val body = f.body
            if (f.parameters.any { it.kind == IrParameterKind.ExtensionReceiver && (it.type as? IrSimpleType)?.classifier?.owner.let { c -> c is IrClass && c.isCompanion } }) {
                unsupported(f, "extension function ${f.name} on a companion object"); return null
            }
            if (f.dispatchReceiverParameter != null) {
                unsupported(f, "function shape of ${f.name} (a member function outside of a class of the user's code)"); return null
            }
            val tps = if (f.typeParameters.isEmpty()) emptyList() else generics.typeParams(f, f) ?: return null
            // `suspend fun main()` is the plain `func main()` whose body runs in `rt.RunMain` (ADR-0029, P-27)
            if (name == "main" && f.parent is IrFile && f.parameters.isNotEmpty() && !isProgramEntry(f, name) && (packages == null || packages.of(file.packageFqName.asString()).name == "main")) {
                unsupported(f, "main with parameters other than `args: Array<String>` (Go's main has none; read the arguments with `args: Array<String>` or `go.os.args`)"); return null
            }
            // P-61: `fun main(args: Array<String>)` is `func main()` whose first statement is `args := os.Args[1:]`
            if (body !is IrBlockBody) { unsupported(f, "function ${f.name} without a block body"); return null }
            val sig = if (name != null && isProgramEntry(f, name)) Signature() else bodySignature(f, signature(f))
            // P-256 (Q609): `fun main() = runBlocking { ... }` whose block ends in a value that is not `Unit` (a `Job`, `Any`): Kotlin infers that type for `main`, Go's `main` has no result
            if (name != null && isProgramEntry(f, name) && !TypeMapper.isNoResult(f.returnType)) droppedResults += f
            reads = readsOf(body)
            localNames = localNamesOf(f, body)
            sharedLocalNames = sharedNamesOf(f, body)
            madeNames.clear()
            splitLookups = splitLookupsOf(body)
            goFuncLocals = goFuncLocals + goCalls.goFuncLocalsOf(body)
            tryCopies = tryCopiesOf(f, body)
            if (f.origin == GoktOrigins.TEST_ENTRY || f.origin == GoktOrigins.TEST_IGNORED) return name?.let { testFunction(f, it, body) }
            val block = functionBody0(f, body)
            if (name == null) return null
            // a `@Throws` function has its KDoc on the exported wrapper ([throwsWrapper])
            val doc = if (names.throwsBody(f) != null) emptyList() else doc(f)
            return FuncDecl(null, name, tparams = tps, sig = sig, body = if (isProgramEntry(f, name)) withUncaughtHandler(f, block, programArgs(f)) else block, pos = pos(f), doc = doc)
        }

        /** `func ParseUser(s string) (int, error)` of a `@Throws` function: the body under `rt.Try` (P-39); null for any other function. */
        private fun throwsWrapper(f: IrSimpleFunction): FuncDecl? {
            val body = names.throwsBody(f) ?: return null
            val name = names.top(f)?.let { ident(f, it) } ?: return null
            val sig = signature(f)
            val at = pos(f)
            val tps = if (f.typeParameters.isEmpty()) emptyList() else generics.typeParams(f, f) ?: return null
            return FuncDecl(null, name, tparams = tps, sig = GoThrows.signature(sig), body = GoThrows.wrapperBody(imports.use(Templates.RT), Ident(body, at), sig, at, f.isSuspend, tps.map { GoType.Named(null, it.name) }), pos = at, doc = doc(f))
        }

        /**
         * `func TestX(t *testing.T) { defer rt.TestRecover(t); ... }` (P-45, ADR-0031): the function that `TestLowering` made for a `@Test`. The recover turns the
         * `AssertionError` of an assertion (or any exception) into `t.Fatalf`; an `@Ignore`d test is `t.Skip("ignored")`. The statements carry the `//line` of the test function.
         */
        private fun testFunction(f: IrSimpleFunction, name: String, body: IrBlockBody): FuncDecl? {
            val at = pos(f)
            val param = f.parameters.singleOrNull { it.kind == IrParameterKind.Regular } ?: run { unsupported(f, "malformed test function ${f.name}"); return null }
            val t = local(param, param) ?: return null
            val sig = Signature(listOf(Param(t, GoType.Pointer(GoType.Named(imports.use("testing"), "T")))))
            val stmts = ArrayList<GoStmt>()
            if (f.origin == GoktOrigins.TEST_IGNORED) {
                stmts += ExprStmt(Call(Selector(Ident(t, at), "Skip", at), listOf(BasicLit.string("ignored", at)), pos = at), at)
            } else {
                stmts += Defer(Call(Selector(Ident(imports.use(Templates.RT)), "TestRecover"), listOf(Ident(t, at)), pos = at), at)
                stmts += functionBody0(f, body).stmts
            }
            return FuncDecl(null, name, sig = sig, body = Block(stmts, at), pos = at)
        }

        /** The `main` of the program: the top-level function without parameters that [GoNaming] left called `main`. */
        private fun isProgramEntry(f: IrSimpleFunction, goName: String): Boolean = goName == "main" && f.parent is IrFile && (f.parameters.isEmpty() || isArgsParameter(f)) && (packages == null || packages.of(file.packageFqName.asString()).name == "main")

        /**
         * `defer rt.Uncaught()` first in `main` (S4-02): an exception that nothing caught is reported as Kotlin does (`Exception in thread "main" ...`)
         * with exit status 2. It belongs to the function, so its `//line` is that of the declaration.
         */
        private fun withUncaughtHandler(f: IrSimpleFunction, body: Block, args: List<GoStmt> = emptyList()): Block {
            val rt = Ident(imports.use(Templates.RT))
            val at = pos(f)
            val uncaught = Defer(Call(Selector(rt, "Uncaught"), pos = at), at)
            if (!f.isSuspend) return body.copy(stmts = listOf<GoStmt>(uncaught) + args + body.stmts)
            // `suspend fun main`: the body is the root coroutine, called with the context of the root scope
            val root = FuncLit(Signature(listOf(Param(GoNameRules.CTX, TypeMapper.contextType()))), body, at)
            return Block(listOf(uncaught) + args + ExprStmt(Call(Selector(rt, "RunMain"), listOf(root), pos = at), at), at)
        }

        /** `main` with exactly one parameter of type `Array<String>`: the program arguments (P-61). */
        private fun isArgsParameter(f: IrSimpleFunction): Boolean {
            val regular = f.parameters.filter { it.kind == IrParameterKind.Regular }
            return regular.size == f.parameters.size && regular.size == 1 && regular[0].origin != GoktOrigins.CONTEXT_PARAMETER && regular[0].varargElementType == null && TypeMapper.describe(regular[0].type) == "kotlin.Array" && (regular[0].type as? IrSimpleType)?.arguments?.singleOrNull()?.let { a -> (a as? IrTypeProjection)?.type?.let { TypeMapper.describe(it) } } == "kotlin.String"
        }

        /** `args := os.Args[1:]` for a `main(args)` that reads its parameter; nothing when it is unused (Go rejects an unused variable). */
        private fun programArgs(f: IrSimpleFunction): List<GoStmt> {
            val p = f.parameters.singleOrNull() ?: return emptyList()
            if (p.symbol !in reads) return emptyList()
            val at = pos(f)
            val os = imports.use("os")
            return listOf(Assign(listOf(Ident(local(p, p) ?: p.name.asString(), at)), ":=", listOf(Slice(Selector(Ident(os, at), "Args", at), lo = BasicLit.int(1L, at), pos = at)), at))
        }

        /** The Go signature of [f] without its receiver; [results] replaces the result list (a constructor returns the new object). */
        override fun signature(f: IrFunction, results: List<Param>?): Signature {
            // the extension receiver is the first Go parameter (S3-10); a dispatch receiver is the method's receiver, not a parameter
            // (P-580: the captured values of an anonymous object are ClassCodegen's, with those that are no parameters)
            val regular = f.parameters.filter { (it.kind == IrParameterKind.Regular || it.kind == IrParameterKind.ExtensionReceiver) && !AnonymousObjects.isPassed(it) }
            // a Go variadic is the last parameter; `vararg x: T` is `x ...T` (the body sees the slice `[]T`). P-428: a `vararg` that is not the last parameter is the plain
            // slice parameter `x []T` in its place ([declType] of its array type), the call passes the slice ([callArgs])
            val variadic = regular.lastOrNull()?.varargElementType != null
            val params = regular.map { p ->
                // `{ _, y -> }`: the IR names the unused parameter `<anonymous parameter 0>` or `<unused var>`
                val n = if (p.name.asString().let { it.startsWith("<anonymous parameter") || it == "<unused var>" }) "_" else local(p, p) ?: "_"
                val elem = p.varargElementType
                // P-348: a `Segment?` parameter is `rt.Opt[Segment]` ([declType])
                Param(n, (if (elem != null && p === regular.last()) goType(p, elem) else if (TypeMapper.isNoResult(p.type)) GoType.Struct() else declType(p, p)) ?: GoType.Any())
            }
            // P-349: a `Pair` / `Triple` result of a function whose root declares one is the Go results of its components ([PairResults])
            // P-374: an `X?` result of a value class with several properties is `(X, bool)` ([OptResults])
            val out = results ?: if (f in unitResults) listOf(Param(null, GoType.Struct())) else if (TypeMapper.isNoResult(f.returnType)) emptyList() else pairResultParams(f) ?: optResultParams(f) ?: listOf(Param(null, declType(f, f) ?: GoType.Any()))
            // a suspend function, method or lambda has the context first (ADR-0029, P-27); it is the `ctx` that calls inside the body pass on
            if (f is IrSimpleFunction && f.isSuspend) {
                if (f.isOperator) unsupported(f, "suspend operator function ${f.name} (a suspend `operator` has no Go form: the `for`, `in`, indexing and delegate conventions call it without a context; make it a plain `suspend fun`)")
                return Signature(listOf(Param(GoNameRules.CTX, TypeMapper.contextType())) + params, out, variadic)
            }
            return Signature(params, out, variadic)
        }

        override val unusedInterfaces: Set<IrClass> get() = this@IrToGo.unusedInterfaces

        override fun givesUnit(f: IrFunction): Boolean = f in unitResults

        override fun optResultParams(f: IrFunction, value: IrType?): List<Param>? {
            if (!OptResults.of(f)) return null
            return listOf(Param(null, goType(f, value ?: f.returnType.makeNotNull()) ?: return null), Param(null, GoType.Named(null, "bool")))
        }

        override fun pairResultParams(f: IrFunction, components: List<IrType>?): List<Param>? {
            val shape = PairResults.of(f) ?: return null
            val types = components ?: PairResults.componentTypes(f as IrSimpleFunction) ?: run { unsupported(f, "the Pair / Triple result of ${f.name}: the types of its components as the class sees them are not known"); return null }
            return pairGoTypes(f, types)?.map { Param(null, it) }?.let { if (shape.ok) it + Param(null, GoType.Named(null, "bool")) else it }
        }

        /** P-349: the Go types of the components [types] of a pair, as the type arguments of `rt.Pair[A, B]` are ([TypeMapper.typeArgument]: `Unit` is `struct{}`). */
        private fun pairGoTypes(at: IrElement, types: List<IrType>): List<GoType>? =
            types.map { t -> TypeMapper.typeArgument(t)?.also { if (TypeMapper.usesRt(it)) imports.use(Templates.RT) } ?: goType(at, t) ?: return null }

        override fun varargEntry(f: IrFunction, always: Boolean): List<GoStmt> {
            val out = ArrayList<GoStmt>()
            // P-346 (Q799): a parameter that Go may hand over as nil (a lambda or referenced function as a Go func value, a method of a Go interface)
            for (p in f.parameters) if (goNil.needsEntry(f, p)) {
                val name = local(p, p) ?: continue
                val type = goType(p, p.type) ?: continue
                out += nilToEmpty(name, type, pos(p))
            }
            // P-428: a vararg that is not the last parameter is a Go slice parameter; a Kotlin caller passes a non-nil one, but a spread of a nil vararg (`row(*xs)`
            // in a function called without arguments, whose own vararg it leaves nil) and a Go caller of an exported function can pass nil, so the same rule holds
            val p = f.parameters.firstOrNull { it.kind == IrParameterKind.Regular && it.varargElementType != null } ?: return out
            if (!always && !EmptyVarargs.mayShowNil(f, p)) return out
            val name = local(p, p) ?: return out
            val elem = goType(p, p.varargElementType!!) ?: return out
            out += nilToEmpty(name, GoType.Slice(elem), pos(p))
            return out
        }

        /** `if name == nil { name = T{} }`: the empty slice or map of the slice or map type [type] for a nil one (P-325, P-346; an empty slice does not allocate). */
        private fun nilToEmpty(name: String, type: GoType, at: SourcePos?): GoStmt {
            val set = Assign(listOf(Ident(name, at)), "=", listOf(CompositeLit(type, emptyList(), at)), at)
            return If(cond = Binary("==", Ident(name, at), Ident("nil", at), at), then = Block(listOf(set), at), pos = at)
        }

        /**
         * P-475, P-481 (Q1185): `other = rt.Unbox[int](other)`, the first statement of an `equals` that the program writes: `rt.Equals` calls it with what a list or a type
         * parameter holds, which is a box for a nullable value (`*int` for an `Int?`, `*Id` for an `Id?` of a value class), and `other is Int` means the value. One
         * statement per type that the body tests [other] for and that has a box, so the `equals` of a class that only knows its own class has none; `rt.Erase` where
         * the argument goes anywhere else. The generated `equals` reads the box itself ([generatedEquals]).
         */
        private fun equalsEntry(f: IrFunction): List<GoStmt> {
            val c = f.parent as? IrClass ?: return emptyList()
            if (f !is IrSimpleFunction || f.name.asString() != "equals" || !StdlibMembers.overridesAny(f) || isGeneratedMember(f, "equals")) return emptyList()
            val param = f.parameters.singleOrNull { it.kind == IrParameterKind.Regular && TypeMapper.isAny(it.type) }?.takeIf { it.symbol in reads } ?: return emptyList()
            val uses = EqualsArgument.of(f, param)
            // the own type of a value class first: every read of `other` means it
            val types = LinkedHashSet<GoType>()
            if (c.isValue) f.dispatchReceiverParameter?.type?.let { TypeMapper.map(it) }?.let { types += it }
            uses.types.filter { t -> TypeMapper.userClass(t)?.isValue == true || !uses.escapes && TypeMapper.boxedElem(t.makeNullable()) != null }.mapNotNullTo(types) { TypeMapper.map(it) }
            val p = pos(f)
            val name = Ident(local(param, param) ?: return emptyList(), p)
            fun set(helper: String, targs: List<GoType>) = Assign(listOf(name), "=", listOf(Call(Selector(Ident(imports.use(Templates.RT), p), helper, p), listOf(name), targs = targs, pos = p)), p)
            return (if (uses.escapes) listOf(set("Erase", emptyList())) else emptyList()) + types.map { set("Unbox", listOf(it)) }
        }

        /** The statements of [f]'s body in a function context of their own: breakables, loop labels (Go labels are per function) and `return` target. */
        private fun functionBody0(f: IrFunction, body: IrBlockBody): Block = enter(f) {
            tailLoop(f)?.let { return@enter tailLoopBody(f, body, it) }
            functionStatements(f, body, null)
        }

        /** The loop of a `tailrec` function (P-807), asked once per function. */
        private fun tailLoop(f: IrFunction): TailLoop? = tailLoops.getOrPut(f) { java.util.Optional.ofNullable(TailLoop.of(f)) }.orElse(null)
        private val tailLoops = java.util.IdentityHashMap<IrFunction, java.util.Optional<TailLoop>>() // lookups only

        private fun tailLoopBody(f: IrFunction, body: IrBlockBody, loop: TailLoop): Block {
            val p = pos(f)
            val stmts = within(loop.target) { functionStatements(f, body, loop) }.stmts
            val params = f.parameters.filter { it.kind != IrParameterKind.DispatchReceiver }.mapNotNull { d -> local(d, d)?.let { d to it } }
            val end = if (hasNoResult(f) && f !in unitResults) Return(emptyList(), p) else null
            return Block(loop.loop(stmts, params, ::freshTemp, end, if (labels.isUsed(loop.target)) labels.nameFor(loop.target) else null, p), p)
        }

        /** Writes [e] into [out] as a round of the loop of the function being generated: false, and nothing written, when it is no tail call of it (P-807, [TailLoop]). */
        private fun tailJump(e: IrExpression, out: MutableList<GoStmt>): Boolean {
            val c = callOf(e) ?: return false
            val f = currentFn as? IrSimpleFunction ?: return false
            val loop = tailLoop(f)?.takeIf { c in it.calls } ?: return false
            val p = pos(c)
            val args = callArgs(c, f, p) ?: return true
            val targets = ArrayList<GoExpr>()
            val values = ArrayList<GoExpr>()
            var next = firstValueArg(f)
            for ((i, d) in f.parameters.withIndex()) {
                if (d.kind == IrParameterKind.DispatchReceiver) continue
                // `main(args)` that never reads them has no variable for them ([programArgs])
                val unread = d.symbol !in reads && names.top(f)?.let { isProgramEntry(f, it) } == true
                targets += Ident(if (unread) "_" else local(d, d) ?: return true, p)
                val elem = d.varargElementType?.takeIf { i == f.parameters.lastIndex && !args.ellipsis }
                values += if (elem == null) args.args[next++] else args.args.drop(next).let { if (it.isEmpty()) Ident("nil", p) else CompositeLit(GoType.Slice(goType(d, elem) ?: return true), it, p) }
            }
            out += loop.jump(targets, values, p)
            jump(loop.next(c), isBreak = false, out)
            return true
        }

        /** The statements of [f]'s body, which are those of one round when it is a [loop]. */
        private fun functionStatements(f: IrFunction, body: IrBlockBody, loop: TailLoop?): Block {
            for (c in TailLoop.refused(f, loop)) {
                val other = f is IrSimpleFunction && !TailLoop.sameTypes(f, c)
                warn(c, "this tail call of ${f.name} ${if (other) "has other type arguments than the function, so it " else ""}is no loop in Go: each call takes stack, and a depth of some million ends the program" +
                    if (other) "; call it with the type parameters of ${f.name} themselves, or write a loop" else "; write a loop if it can get that deep")
            }
            generatedEquals(f, body)?.let { return it }
            val stmts = ArrayList<GoStmt>()
            if (loop != null) loop.entry(varargEntry(f), equalsEntry(f)) else stmts += varargEntry(f) + equalsEntry(f)
            if (defersInTry(body)) {
                // Q151: a `defer` in a try block would run when the try closure exits; the function keeps its deferred blocks in a list and runs them at its end
                val list = freshTemp()
                val p = pos(f)
                deferList = list
                stmts += VarStmt(list, GoType.Slice(GoType.Func(Signature())), null, p)
                stmts += Defer(Call(Selector(Ident(imports.use(Templates.RT)), "RunDeferred"), listOf(Unary("&", Ident(list, p), p)), pos = p), p)
            }
            // P-246: a `try` that ends the body is deferred by the function itself; the statements around it that it replaces are not generated
            val tail = tailOf(f, body)?.takeIf { !it.named || namedResults.containsKey(f) }
            for ((i, s) in body.statements.withIndex()) {
                if (tail != null && i >= tail.from) break
                statement(s, stmts)
            }
            tail?.let { tailTry(f, it, stmts) }
            if (!hasNoResult(f)) {
                // the body ends in a call of a function that returns `Nothing`, also in the last branch of a `switch` / `if` / `select` (P-256, Q613): Go does not know that it never comes back
                endNothingCalls(stmts)
                terminate(stmts)
                // the body of the tail `try` cannot complete (Kotlin checked that), but Go has to see it as well
                if (tail != null && !TryShapes.terminating(stmts.lastOrNull())) stmts += unreachable(pos(tail.t))
                // P-849: `{ it }` over a `List<Nothing>`: a read of a value of the type `Nothing` ends a path for Kotlin, and Go has no statement for it
                if (hasNothingValue(f, body) && !TryShapes.terminating(stmts.lastOrNull())) stmts += unreachable(pos(f))
            } else if (f in unitResults) {
                if (!TryShapes.terminating(stmts.lastOrNull())) stmts += Return(listOf(unitValue(pos(f))), pos(f))
            } else if (loop == null) dropTrailingReturn(stmts) // falling off the end is the bare `return` (Q255)
            return Block(stmts, pos(f))
        }

        /**
         * P-256 (Q613): the Go statements of the calls of functions that return `Nothing` (`fail(..)`, a helper that throws): Go sees an expression statement,
         * which is no terminating statement. A lookup by identity only ([endNothingCalls]), never iterated.
         */
        private val nothingCalls: MutableSet<GoStmt> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /**
         * P-256 (Q613): makes the end of a function with a result a terminating statement for Go where Kotlin knows that it cannot complete because a path ends in a call
         * of a `Nothing` function: `panic(rt.Unreachable())` follows that call when it is the last statement of [stmts] or ends the last statement list of an `if` / `else`,
         * a `switch` or type switch with `default`, a `select` or a block that is the last statement (`fun kind(x: Int): String = when (x) { 1 -> "one"; else -> fail("bad") }`).
         * A statement that Go already sees as terminating is left as it is.
         */
        private fun endNothingCalls(stmts: MutableList<GoStmt>) {
            val last = stmts.lastOrNull() ?: return
            if (TryShapes.terminating(last)) return
            if (last in nothingCalls) { stmts += unreachable(last.pos); return }
            endedByNothingCalls(last)?.let { stmts[stmts.lastIndex] = it }
        }

        /** [s] with [endNothingCalls] applied to each of its statement lists that end it; null when [s] has none (a `for`, an `if` without `else`, a `switch` without `default`). */
        private fun endedByNothingCalls(s: GoStmt): GoStmt? = when (s) {
            is Block -> s.copy(stmts = endedList(s.stmts))
            is If -> s.els?.let { e -> s.copy(then = s.then.copy(stmts = endedList(s.then.stmts)), els = endedByNothingCalls(e) ?: e) }
            is Switch -> if (s.cases.none { it.exprs == null }) null else s.copy(cases = s.cases.map { it.copy(body = endedList(it.body)) })
            // a type switch without `default` gets one from [terminate]
            is TypeSwitch -> s.copy(cases = s.cases.map { it.copy(body = endedList(it.body)) })
            is Select -> s.copy(cases = s.cases.map { it.copy(body = endedList(it.body)) })
            is Labeled -> endedByNothingCalls(s.stmt)?.let { s.copy(stmt = it) }
            else -> null
        }

        private fun endedList(stmts: List<GoStmt>): List<GoStmt> = ArrayList(stmts).also(::endNothingCalls)

        /** P-256 (Q609): the program's `main` with a result type that Kotlin inferred from its expression body; its value is evaluated and dropped. A lookup by identity only. */
        private val droppedResults: MutableSet<IrFunction> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /**
         * P-662: the lambdas without a value that are written where a `() -> T` with `T = Unit` is expected ([funcWiden]): their Go func has the result `struct{}`, each `return` is
         * `return struct{}{}`. P-696: and the members of [UnitMembers]. A lookup by identity only.
         */
        val unitResults: MutableSet<IrFunction> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** `struct{}{}`, the value `Unit` (D9). */
        private fun unitValue(p: SourcePos?): GoExpr = CompositeLit(GoType.Struct(), emptyList(), p)

        /** True when the Go function of [f] has no result: [f] returns `Unit` or `Nothing`, or it is a `main` whose value is dropped ([droppedResults]). */
        private fun hasNoResult(f: IrFunction): Boolean = TypeMapper.isNoResult(f.returnType) || f in droppedResults

        /** `panic(rt.Unreachable())`: the end of code that Kotlin knows cannot complete and Go does not. */
        private fun unreachable(at: SourcePos?): GoStmt =
            ExprStmt(Call(Ident("panic"), listOf(Call(Selector(Ident(imports.use(Templates.RT)), "Unreachable"), emptyList(), pos = at)), pos = at), at)

        /** P-246: the tail `try` of [f] ([TryShapes.tail]), asked once per function. */
        private fun tailOf(f: IrFunction, body: IrBlockBody): TryShapes.Tail? =
            tails.getOrPut(f) { java.util.Optional.ofNullable(shapes.tail(f, body, hasResult = !hasNoResult(f))) }.orElse(null)

        /**
         * P-246: the signature of the Go function of [f]'s body: the result is named when the tail `try` of the body has a catch handler that sets it
         * (`func Parse(s string) (result int)`). The name is `result`, or `result_1` ... when the function (lambdas included) or the package has one.
         */
        override fun bodySignature(f: IrFunction, sig: Signature): Signature {
            val body = f.body as? IrBlockBody ?: return sig
            val tail = tailOf(f, body) ?: return sig
            if (!tail.named || sig.results.size != 1 || sig.results[0].name != null) return sig
            val name = namedResults.getOrPut(f) { resultName(f) }
            return sig.copy(results = listOf(sig.results[0].copy(name = name)))
        }

        /** `result` unless a local of the outermost function around [f] or a package-level declaration has that name (then `result_1`, ...). */
        private fun resultName(f: IrFunction): String {
            val top = generateSequence(f.parent) { (it as? IrDeclaration)?.parent }.filterIsInstance<IrFunction>().lastOrNull() ?: f
            val taken = (top.body?.let { localNamesOf(top, it) } ?: emptySet()) + (f.body?.let { localNamesOf(f, it) } ?: emptySet())
            var n = "result"
            var i = 0
            while (n in taken || n in names.packageNamesFor(file) || GoNameRules.needsEscape(n) || n in GoNameRules.IMPORT_QUALIFIERS) n = "result_" + ++i
            return n
        }

        /**
         * P-246 (ADR-0006 amendment): the `try` [tail] that ends [f]'s body, without a closure. The `finally` block and the catch handler are deferred by
         * the function itself, in the order the closure deferred them (S4-02: the handler runs first); the body follows them directly, so its `return` is the
         * function's. A `return` in a catch sets the named result and leaves the handler ([TryFrame] without a flag); a store of the `try`'s value into its
         * temporary is the `return` of the value in the body ([storeReturns]) and an assignment of the named result in a catch.
         *
         * P-248: the statements of the blocks around the `try` ([TryShapes.Tail.blocks], an inlined `use`) come first; a tail `try` at the end of the body
         * ([TryShapes.Tail.inner]) is deferred the same way after this one's handlers, so its handlers run first, as its closure's did.
         */
        private fun tailTry(f: IrFunction, tail: TryShapes.Tail, out: MutableList<GoStmt>) {
            val t = tail.t
            val p = pos(t)
            val rt = Ident(imports.use(Templates.RT))
            val name = namedResults[f]
            // Kotlin's scope of a block ends with it, Go's block is the function's: a name that another local of the function has keeps a block of its own
            val prefix = tail.blocks.flatMap { it.statements.dropLast(1) }
            val level = if (prefix.all(::unshared)) out else ArrayList()
            for (s in prefix) statement(s, level)
            t.finallyExpression?.let { level += deferFinally(t, p) }
            if (t.catches.isNotEmpty()) {
                // P-744: `val r = try ..; return r` with a narrower `r` (an `Int` returned as `Int?`, a `Result<Int>` as a `Result<Any?>`): the catch assigns the named
                // result, so its values are converted to the function's type, as the `return` of the body converts its own
                if (name != null) tail.result?.takeIf { TypeMapper.map(it.type) != TypeMapper.map(f.returnType) }?.let { it.type = f.returnType }
                // P-348: the temporary is the named result, so it has the result's form (`rt.Opt[X]` or not)
                if (name != null) tail.result?.let { loopIterators[it.symbol] = name; optAliases[it] = TypeMapper.optReturn(f); TypeMapper.optOverride(f)?.let { u -> optOverrides[it] = u } }
                tryFrames += TryFrame(breakables.size, listOf(EscapeKey.RETURN), null, true, name, true)
                val handler = try { catchHandler(t, rt) } finally { tryFrames.removeAt(tryFrames.size - 1) }
                level += Defer(Call(FuncLit(Signature(), Block(listOf(handler ?: return), p), p), pos = p), p)
            }
            val saved = storeReturns
            storeReturns = tail.result?.symbol
            val statements = (t.tryResult as? IrContainerExpression)?.statements ?: listOf(t.tryResult)
            val inner = tail.inner
            val body = ArrayList<GoStmt>()
            try {
                if (inner == null) body += block(t.tryResult).stmts
                else {
                    for (s in statements.subList(0, inner.from)) statement(s, body)
                    tailTry(f, inner, body)
                }
            } finally { storeReturns = saved }
            val declared = statements.filter { it is IrVariable || it is IrSimpleFunction }
            if (declared.all(::unshared)) level += body else level += Block(body, pos(t.tryResult))
            if (tail.result != null) dropElseAfterReturn(level)
            if (level !== out) out += Block(level, p)
        }

        /** P-246: true when no other local of the function has the Go name of the declaration [d] (a statement that declares nothing is unshared). */
        private fun unshared(d: org.jetbrains.kotlin.ir.IrStatement): Boolean {
            if (d !is IrVariable && d !is IrSimpleFunction) return true
            return (local(d, d as IrDeclaration) ?: return false) !in sharedLocalNames
        }

        /**
         * After [tailTry]: the stores of the `try` value per branch became `return`s, so a last `if a { return x } else if b { return y } else { return z }`
         * has an `else` after a jump (P-243 drops those where the IR has the `return`). The final `else` block follows the chain when every `then` ends in a
         * jump, no `if` of the chain has an init statement and the block declares nothing (its statements then mean the same in the block around).
         */
        private fun dropElseAfterReturn(out: MutableList<GoStmt>) {
            val ifs = ArrayList<If>()
            var s: GoStmt? = out.lastOrNull()
            while (s is If) {
                if (s.init != null || !TryShapes.terminating(s.then.stmts.lastOrNull())) return
                ifs += s
                s = s.els
            }
            val rest = s as? Block ?: return
            if (ifs.isEmpty() || rest.stmts.any { it is VarStmt || it is Labeled || (it is Assign && it.op == ":=") }) return
            out.removeAt(out.size - 1)
            for (i in ifs) out += i.copy(els = null)
            out += rest.stmts
        }

        /** True when [body] has a `defer { }` inside a `try` (not inside a lambda or local class, which are functions of their own). */
        private fun defersInTry(body: IrBlockBody): Boolean {
            var found = false
            body.accept(object : IrVisitorVoid() {
                var inTry = 0
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitTry(aTry: IrTry) { inTry++; super.visitTry(aTry); inTry-- }
                override fun visitCall(expression: IrCall) {
                    if (inTry > 0 && kotlinFunction(expression) == "defer") found = true
                    super.visitCall(expression)
                }
                override fun visitFunction(declaration: IrFunction) {}
                override fun visitFunctionExpression(expression: IrFunctionExpression) {}
                override fun visitClass(declaration: IrClass) {}
            }, null)
            return found
        }

        /**
         * Go needs a terminating statement at the end of a function with results. A type switch that ends the body (an exhaustive `when` over a
         * sealed type whose branches all return) has no default, so it gets `default: panic(rt.Unreachable())` (S3-07): the frontend checked that
         * no subtype is missing. A `when` that stores its value and is followed by the `return` needs none.
         */
        private fun terminate(stmts: MutableList<GoStmt>) {
            val last = stmts.lastOrNull() as? TypeSwitch ?: return
            if (last.cases.any { it.types == null }) return
            val at = last.pos // the panic has no Kotlin origin of its own: it is the end of the `when`
            val unreachable = Call(Ident("panic"), listOf(Call(Selector(Ident(imports.use(Templates.RT)), "Unreachable"), emptyList(), pos = at)), pos = at)
            stmts[stmts.lastIndex] = last.copy(cases = last.cases + TypeCase(null, listOf(ExprStmt(unreachable, at))))
        }

        private inline fun <T> enter(f: IrFunction, block: () -> T): T {
            val saved = Triple(currentFn, breakables, labels)
            val savedFrames = tryFrames
            val savedDefers = deferList
            deferList = null
            val savedInduction = inductionVar
            val savedTemp = tempNumber
            currentFn = f
            breakables = ArrayList()
            labels = Labels(saved.third.takeIf { saved.first != null })
            tryFrames = ArrayList() // a lambda is a function of its own: the closures of the function around it are not between a jump and its target
            inductionVar = null
            // a lambda goes on from the enclosing function's numbers: its temporaries must not shadow a narrowed value that it reads (S3-08)
            tempNumber = maxOf(tempNumber, highestTemp(f))
            try {
                return block()
            } finally {
                currentFn = saved.first; breakables = saved.second; labels = saved.third; tryFrames = savedFrames; deferList = savedDefers; inductionVar = savedInduction; tempNumber = savedTemp
            }
        }

        /** The largest `<n>` of a `_t<n>` that [f] declares (the lowerings name their temporaries so): new temporaries of the function go above it. */
        private fun highestTemp(f: IrFunction): Int {
            var max = 0
            f.body?.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) {
                    TEMPORARY.matchEntire(declaration.name.asString())?.let { max = maxOf(max, it.groupValues[1].toInt()) }
                    super.visitVariable(declaration)
                }
            }, null)
            return max
        }

        private val TEMPORARY = Regex("_t([0-9]+)")

        /** The last `_t<n>` handed out in the current function (see [highestTemp]). */
        private var tempNumber = 0
        private fun freshTemp(): String = "_t${++tempNumber}"

        override fun companionStart(comp: IrClass, at: IrElement): String? {
            if (!HeaderDeclarations.inHeader(comp)) {
                startedCompanions += comp
                (comp.parent as? IrClass)?.let { needed.companionStarts += VariantDemand.name(it) }
                return names.companionStart(comp)
            }
            val first = headerStarts.add(comp)
            names.companionStart(comp)?.let { return it }
            if (first) problem(at, "the library header records no function that starts the companion object of `${(comp.parent as? IrClass)?.name}` (role `${GoNaming.START}`), which the program needs: the library's compile must generate the program's demand")
            return null
        }

        override fun packageProperty(p: IrProperty, decls: MutableList<GoDecl>) {
            val field = p.backingField
            if (field == null) { unsupported(p, "companion property ${p.name} without a backing field"); return }
            backingVariable(p, field, decls)
        }

        // ClassHost: the body of a member is a top-level body like a function's (its own `reads`)
        override fun functionBody(f: IrFunction, body: IrBlockBody): Block = inFunction(f, body) { functionBody0(f, body) }

        override fun <T> inFunction(f: IrFunction, body: IrElement, block: () -> T): T {
            reads = readsOf(body)
            localNames = localNamesOf(f, body)
            sharedLocalNames = sharedNamesOf(f, body)
            madeNames.clear()
            splitLookups = splitLookupsOf(body)
            goFuncLocals = goFuncLocals + goCalls.goFuncLocalsOf(body)
            tryCopies = tryCopiesOf(f, body)
            return enter(f, block)
        }

        /** The Go names of the locals and parameters of the current top-level function (lambdas included): a name that the generator makes up must not be one of them. */
        private var localNames: Set<String> = emptySet()

        private fun localNamesOf(f: IrFunction, body: IrElement): Set<String> {
            val found = HashSet<String>()
            f.parameters.forEach { found += names.local(it) }
            body.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) { found += names.local(declaration); super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: IrValueParameter) { found += names.local(declaration); super.visitValueParameter(declaration) }
            }, null)
            return found
        }

        /**
         * P-246: the Go names that more than one local of the current top-level function has (lambdas included; Go keeps them apart by their blocks). A
         * declaration whose name is not one of them may move into the block around its own without meeting another declaration of its name.
         */
        private var sharedLocalNames: Set<String> = emptySet()

        private fun sharedNamesOf(f: IrFunction, body: IrElement): Set<String> {
            val seen = HashSet<String>()
            val shared = HashSet<String>()
            fun add(n: String) { if (!seen.add(n)) shared += n }
            f.parameters.forEach { add(names.local(it)) }
            body.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) { add(names.local(declaration)); super.visitVariable(declaration) }
                override fun visitValueParameter(declaration: IrValueParameter) { add(names.local(declaration)); super.visitValueParameter(declaration) }
                override fun visitSimpleFunction(declaration: IrSimpleFunction) { add(names.local(declaration)); super.visitSimpleFunction(declaration) }
            }, null)
            return shared
        }

        /** P-246: true when no other local of the current top-level function has the Go name of [v] (see [sharedLocalNames]). */
        private fun uniqueLocal(v: IrVariable): Boolean = (local(v, v) ?: return false) !in sharedLocalNames

        /** [base] unless the function has a local of that name or the package a declaration of it (`ok`, then `ok_1`): for the presence flag of `v, ok := m[k]`. */
        private fun freeName(base: String): String {
            var n = base
            var i = 0
            while (n in localNames || n in madeNames || n in names.packageNamesFor(file) || GoNameRules.needsEscape(n) || n in GoNameRules.IMPORT_QUALIFIERS) n = base + "_" + ++i
            return n
        }

        /** Names that [freeName] handed out for a whole function (the flags of [splitLookups]): no other made-up name of the function may take them. */
        private val madeNames = HashSet<String>()

        /**
         * P-248: the `val n` of `var _t; try { _t = f() } catch ... { _t = v }; val n = _t` where the `try` is an error check (TryShapes.errorCheck): `_t` is
         * printed as `n` (`n, err := f()`, `n = v` in the catch) and the declaration of `n` prints nothing. Only when `n` is read, has the type of `_t`, is the
         * only reader of `_t` and its Go name is no other local's (declared where `_t` was, before the `try`, it must not hide a name the `try` reads). A lookup only.
         */
        private var tryCopies: Set<IrSymbol> = emptySet()

        private fun tryCopiesOf(f: IrFunction, body: IrElement): Set<IrSymbol> {
            val candidates = ArrayList<Triple<IrVariable, IrVariable, String>>()
            val tempReads = HashMap<IrSymbol, Int>() // lookups only
            val fns = ArrayList<IrFunction>().apply { add(f) }
            fun scan(st: List<org.jetbrains.kotlin.ir.IrStatement>) {
                for (i in 0 until st.size - 2) {
                    val tmp = st[i] as? IrVariable ?: continue
                    val t = st[i + 1] as? IrTry ?: continue
                    val v = st[i + 2] as? IrVariable ?: continue
                    if (tmp.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || !tmp.isVar || tmp.isLateinit || tmp.initializer != null) continue
                    if ((v.initializer as? IrGetValue)?.symbol != tmp.symbol || v.origin != IrDeclarationOrigin.DEFINED || v.isLateinit || v.type != tmp.type) continue
                    if (v.symbol !in reads || lists.isPrivate(v.symbol) || lists.isPrivate(tmp.symbol)) continue
                    val name = names.local(v)
                    if (name in sharedLocalNames || shapes.errorCheck(t, fns.last()) == null) continue
                    candidates += Triple(tmp, v, name)
                }
            }
            body.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitBlockBody(body: IrBlockBody) { scan(body.statements); super.visitBlockBody(body) }
                override fun visitContainerExpression(expression: IrContainerExpression) { scan(expression.statements); super.visitContainerExpression(expression) }
                override fun visitGetValue(expression: IrGetValue) { tempReads.merge(expression.symbol, 1, Int::plus); super.visitGetValue(expression) }
                override fun visitFunction(declaration: IrFunction) { fns += declaration; super.visitFunction(declaration); fns.removeAt(fns.size - 1) }
            }, null)
            val found = HashSet<IrSymbol>()
            for ((tmp, v, name) in candidates) {
                if (tempReads[tmp.symbol] != 1) continue
                loopIterators[tmp.symbol] = name
                loopIterators[v.symbol] = name
                found += v.symbol
            }
            return found
        }

        // ------------------------------------------------------------ map lookups as comma-ok (P-244)

        /**
         * P-244: a local `val v = m[k]` of a `Map<K, V>` whose `V?` is a box (`rt.Lookup`, which allocates the box) and whose every read is a null test (`v == null`,
         * `v != null`) or the smart cast to `V` after one: the Go comma-ok `v, ok := m[k]`, the tests read `ok`, the smart casts read `v` itself (the zero value
         * where Kotlin has null, never read there). The temporary of `m[k] ?: d`, `m[k]?.let { }` has this shape. Any other read (the `V?` itself passed on,
         * stored, returned, compared with a value) keeps `rt.Lookup`. [value] / [flag] are `_` when nothing reads them.
         */
        private var splitLookups: Map<IrSymbol, SplitLookup> = emptyMap()

        /** The call [e] when it is `m[k]` (`Map.get`) that the intrinsic makes `rt.Lookup(m, k)`: a Go map whose values are the `V` of the box that the call returns. */
        private fun lookupCall(e: IrExpression?): IrCall? {
            val c = e as? IrCall ?: return null
            val callee = c.symbol.owner
            if (callee.name.asString() != "get" || c.arguments.size != 2 || c.arguments.any { it == null }) return null
            if ((callee.parent as? IrClass)?.kotlinFqName?.asString().let { it != "kotlin.collections.Map" && it != "kotlin.collections.MutableMap" }) return null
            val m = c.arguments[0]!!.type
            if (!isMapOrSet(m) || TypeMapper.isOpt(c.type) || !TypeMapper.isBoxed(c.type) || ownBox(c, callee, c.type)) return null
            val box = TypeMapper.map(c.type) as? GoType.Pointer ?: return null
            val map = TypeMapper.map(m) as? GoType.Map ?: return null
            return c.takeIf { map.value == box.elem }
        }

        /** True when [c] is `x == null` / `x != null` (in either order) of the read [x]. */
        private fun nullTestOf(c: IrCall): IrGetValue? {
            val kind = Builtins.classify(c.symbol.owner, c.arguments.size) as? CalleeKind.Operator ?: return null
            if (kind.unary || (kind.op != "==" && kind.op != "!=") || c.arguments.size != 2) return null
            val (a, b) = c.arguments
            return when {
                a is IrGetValue && b is IrConst && b.value == null -> a
                b is IrGetValue && a is IrConst && a.value == null -> b
                else -> null
            }
        }

        /**
         * P-374: the call [e] when it is the call of a function with the results `(X, bool)` ([OptResults]) whose `X?` the local [v] holds: `b, ok := f()` takes
         * its results as P-244 takes a map lookup's (the tests read `ok`, the smart casts `b`).
         */
        private fun optResultsCall(v: IrVariable, e: IrExpression?): IrCall? {
            val c = e as? IrCall ?: return null
            val callee = c.symbol.owner
            if (!TypeMapper.isValueOpt(v.type) || !OptResults.of(callee) || goCalls.handles(callee)) return null
            return c.takeIf { TypeMapper.map(it.type.makeNotNull()) == TypeMapper.map(v.type.makeNotNull()) }
        }

        private fun splitLookupsOf(body: IrElement): Map<IrSymbol, SplitLookup> {
            val candidates = LinkedHashMap<IrSymbol, IrVariable>()
            val optCandidates = HashSet<IrSymbol>() // lookups only
            body.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) {
                    if (!declaration.isVar && !declaration.isLateinit && declaration.origin != IrDeclarationOrigin.FOR_LOOP_VARIABLE && declaration.origin != IrDeclarationOrigin.FOR_LOOP_ITERATOR &&
                        TypeMapper.map(declaration.type) == declaration.initializer?.type?.let { TypeMapper.map(it) }) {
                        if (lookupCall(declaration.initializer) != null) candidates[declaration.symbol] = declaration
                        else if (optResultsCall(declaration, declaration.initializer) != null) { candidates[declaration.symbol] = declaration; optCandidates += declaration.symbol }
                    }
                    super.visitVariable(declaration)
                }
            }, null)
            if (candidates.isEmpty()) return emptyMap()
            val values = HashSet<IrSymbol>()
            val tests = HashSet<IrSymbol>()
            val other = HashSet<IrSymbol>()
            val inClass = HashSet<IrSymbol>() // P-374: results locals that keep their Opt (a read in a local class or an object expression, see below)
            body.acceptChildren(object : IrVisitorVoid() {
                // P-374: a read inside a local class or an object expression is a field of its struct (S3-17), not the Go local
                private var classes = 0
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitClass(declaration: org.jetbrains.kotlin.ir.declarations.IrClass) { classes++; try { super.visitClass(declaration) } finally { classes-- } }
                // an anonymous object lifted out of the function (LocalObjectLowering) reads its captures where it is made (S3-17): a field of its struct, not the Go local
                override fun visitConstructorCall(expression: IrConstructorCall) {
                    names.captured(expression).forEach { d ->
                        (d as? IrValueDeclaration)?.symbol?.takeIf { it in optCandidates }?.let { inClass += it }
                    }
                    super.visitConstructorCall(expression)
                }
                override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                    val arg = expression.argument
                    val v = (arg as? IrGetValue)?.symbol?.let { candidates[it] }
                    if (v != null && expression.operator == IrTypeOperator.IMPLICIT_CAST && (TypeMapper.map(v.type) as? GoType.Pointer)?.elem == TypeMapper.map(expression.typeOperand) && TypeMapper.map(expression.typeOperand) != null) {
                        if (classes > 0 && v.symbol in optCandidates) inClass += v.symbol else values += v.symbol
                        return
                    }
                    // P-737: `x is X` of such a local is the null test, `ok`
                    if (v != null && v.symbol in optCandidates && classes == 0 && isFinalNullTest(expression)) { tests += v.symbol; return }
                    super.visitTypeOperator(expression)
                }
                override fun visitCall(expression: IrCall) {
                    val read = nullTestOf(expression)
                    if (read != null && read.symbol in candidates) { if (classes > 0 && read.symbol in optCandidates) inClass += read.symbol else tests += read.symbol; return }
                    super.visitCall(expression)
                }
                override fun visitGetValue(expression: IrGetValue) {
                    if (expression.symbol !in candidates) return
                    if (classes > 0 && expression.symbol in optCandidates) { inClass += expression.symbol; return }
                    // P-374: the read that the IR typed as the non-null `X` (after a null test) is the value too
                    if (expression.symbol in optCandidates && !expression.type.isMarkedNullable()) {
                        // another non-null type on the read (`Any`, an interface) has no form of its own here: the local keeps its Opt
                        if ((TypeMapper.map(candidates[expression.symbol]!!.type) as? GoType.Pointer)?.elem == TypeMapper.map(expression.type)) values += expression.symbol else inClass += expression.symbol
                        return
                    }
                    other += expression.symbol
                }
                override fun visitSetValue(expression: IrSetValue) { other += expression.symbol; super.visitSetValue(expression) }
            }, null)
            val out = HashMap<IrSymbol, SplitLookup>() // lookups only
            for ((symbol, v) in candidates) {
                // P-374: any other read of the results of a call is their `X?`, `rt.MakeOpt(b, ok)` ([splitOptRead]); not inside a local class ([inClass])
                if (symbol in optCandidates) {
                    if (symbol in inClass || (symbol !in other && symbol !in values && symbol !in tests)) continue
                    val both = symbol in other
                    val flag = if (both || symbol in tests) freeName("ok").also { madeNames += it } else null
                    out[symbol] = SplitLookup(if (both || symbol in values) names.local(v) else null, flag, results = true)
                    continue
                }
                if (symbol in other || (symbol !in values && symbol !in tests)) continue
                val flag = if (symbol in tests) freeName("ok").also { madeNames += it } else null
                out[symbol] = SplitLookup(if (symbol in values) names.local(v) else null, flag)
            }
            return out
        }

        // ------------------------------------------------------------ rt-free lookups (P-18, Q67)

        /** True for the Go-map collections whose `containsKey` / `contains` / `getOrDefault` is an index expression: `Map`, `MutableMap`, `Set`, `MutableSet` (not nullable). */
        private fun isMapOrSet(t: IrType): Boolean = !TypeMapper.isHashed(t) && TypeMapper.fqName(t)?.let { fq -> fq.startsWith("kotlin.collections.") && fq.removePrefix("kotlin.collections.") in setOf("Map", "MutableMap", "Set", "MutableSet") } == true

        /** The call [e] when it is `m.containsKey(k)` or `s.contains(k)` (`k in s`) of a Go map or set, else null. */
        private fun presenceCall(e: IrExpression): IrCall? {
            val c = e as? IrCall ?: return null
            val name = c.symbol.owner.name.asString()
            if ((name != "containsKey" && name != "contains") || c.arguments.size != 2) return null
            if ((c.symbol.owner.parent as? IrClass)?.kotlinFqName?.asString()?.startsWith("kotlin.collections.") != true) return null
            return c.takeIf { isMapOrSet(it.arguments[0]?.type ?: return null) && it.arguments[1] != null }
        }

        /** `m[k]` of a presence call, the key converted to its key struct for a map of data class keys (P-18). */
        private fun presenceIndex(c: IrCall): GoExpr? {
            val m = expr(c.arguments[0]!!) ?: return null
            val k = expr(c.arguments[1]!!)?.let { k -> keyedCollection(c.arguments[0]!!.type)?.let { asKey(k, pos(c), it) } ?: k } ?: return null
            return Index(m, listOf(k), pos(c))
        }

        /** P-244: `m[k] != null` (true) / `m[k] == null` (false), also negated, of a lookup that would be `rt.Lookup` ([lookupCall]); null for anything else. */
        private fun lookupNullTest(c: IrExpression): Pair<IrCall, Boolean>? {
            negatedOperand(c)?.let { inner -> return lookupNullTest(inner)?.let { (get, present) -> get to !present } }
            val call = c as? IrCall ?: return null
            val kind = Builtins.classify(call.symbol.owner, call.arguments.size) as? CalleeKind.Operator ?: return null
            if (kind.unary || (kind.op != "==" && kind.op != "!=") || call.arguments.size != 2) return null
            val (a, b) = call.arguments
            val tested = when {
                b is IrConst && b.value == null -> a
                a is IrConst && a.value == null -> b
                else -> null
            }
            return lookupCall(tested)?.let { it to (kind.op == "!=") }
        }

        /** `!x` of Kotlin's Boolean: its operand, or null. */
        private fun negatedOperand(e: IrExpression): IrExpression? {
            val c = e as? IrCall ?: return null
            return c.arguments.singleOrNull()?.takeIf { c.symbol.owner.name.asString() == "not" && (c.symbol.owner.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.Boolean" }
        }

        /** True when [e] is a constant or a read of a variable: evaluating it later (or not at all) changes nothing. */
        private fun stableOperand(e: IrExpression): Boolean = e is IrConst || (e is IrGetValue && e.symbol.owner.let { it is IrVariable || it is IrValueParameter })


        /** `if (!first) s += ""`: one branch without an `else`, a test of reads, constants and operators, and a body of nothing but appends of an empty string (which [assignment] drops, then the `if`). */
        private fun dropsAsEmptyAppend(w: IrWhen): Boolean {
            val b = w.branches.singleOrNull()?.takeIf { it !is IrElseBranch } ?: return false
            fun testOnly(e: IrExpression): Boolean = when (e) {
                is IrGetValue, is IrConst -> true
                is IrCall -> Builtins.classify(e.symbol.owner, e.arguments.size) is CalleeKind.Operator && e.arguments.all { it != null && testOnly(it) }
                else -> false
            }
            // P-469: and `sb.append("")`, which [intrinsicStatement] drops
            fun emptyAppend(st: org.jetbrains.kotlin.ir.IrStatement): Boolean {
                if (st is IrSetValue) return (st.value as? IrCall)?.let { c -> c.symbol.owner.name.asString() == "plus" && (c.arguments.lastOrNull() as? IrConst)?.value == "" } == true
                val c = (st as? IrTypeOperatorCall)?.argument ?: st
                return c is IrCall && c.symbol.owner.kotlinFqName.asString() == "kotlin.text.StringBuilder.append" && (c.arguments.lastOrNull() as? IrConst)?.value == ""
            }
            val body = b.result
            val stmts = if (body is IrContainerExpression) body.statements else listOf(body)
            return testOnly(b.condition) && stmts.isNotEmpty() && stmts.all { emptyAppend(it) }
        }

        /** The values that the function being generated assigns somewhere (a parameter a lowering reassigns, such as `tailrec`'s); filled by [readsOf]. */
        private val assignedValues = HashSet<IrSymbol>()

        /** The fields that the function being generated sets (a constructor, an `init` block); filled by [readsOf]. */
        private val assignedFields = HashSet<IrSymbol>()

        /** P-362: the locals whose read a folded type test inside a type switch took (see [readVisitor]): the switch may read them all the same; filled by [readsOf]. */
        private val switchedValues = HashSet<IrSymbol>()

        /** The body of the function or initializer being generated, literals included: what [readsOf] was asked for last. */
        private var root: IrElement? = null

        private fun readsOf(body: IrElement): Set<IrSymbol> {
            root = body
            assignedValues.clear()
            assignedFields.clear()
            switchedValues.clear()
            val counts = HashMap<IrSymbol, Int>()
            body.acceptChildren(readVisitor(counts, assignments = true), null)
            readCounts = counts
            lostReadCounts.clear()
            lostReadNodes.clear()
            return counts.keys
        }

        /**
         * The visitor of [readsOf]: counts the reads that Go sees into [counts] (the reads that the generated Go folds away are no reads), [onRead] gets each read of a value;
         * with [assignments] it fills [assignedValues] and [assignedFields] as well.
         */
        private fun readVisitor(counts: HashMap<IrSymbol, Int>, assignments: Boolean, onRead: (IrGetValue) -> Unit = {}): IrVisitorVoid {
            fun found(s: IrSymbol) { counts[s] = (counts[s] ?: 0) + 1 }
            return object : IrVisitorVoid() {
                /** The type switches around the node being visited (P-362). */
                var switches = 0
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitGetValue(expression: IrGetValue) { found(expression.symbol); onRead(expression) }
                override fun visitSetValue(expression: IrSetValue) { if (assignments) assignedValues += expression.symbol; super.visitSetValue(expression) }
                override fun visitSetField(expression: IrSetField) { if (assignments) assignedFields += expression.symbol; super.visitSetField(expression) }
                // the read of a local under a type test that the static types decide is folded away (S3-21): Go sees no use, so `_ = x` follows its declaration
                override fun visitTypeOperator(expression: IrTypeOperatorCall) {
                    val arg = expression.argument
                    if (arg is IrGetValue && isPlainRead(arg) && (staticAnswer(expression) != null || byteArrayTestFolds(expression))) {
                        // P-362: a temporary of an inlined argument whose only read this was is evaluated for its effects alone (see [variable]); not a type switch's subject
                        if (assignments && switches > 0) switchedValues += arg.symbol
                        return
                    }
                    super.visitTypeOperator(expression)
                }
                override fun visitCall(expression: IrCall) {
                    // P-302: `x::class.simpleName` is a constant: Go sees no use of `x`, so `_ = x` follows its declaration
                    if (expression.symbol.owner.name.asString() == "<get-simpleName>" && (expression.arguments.getOrNull(0) as? IrGetClass)?.argument is IrGetValue) return
                    // P-807: a round of the loop does not name the function
                    if (expression.isTailCall != true || tailLoop(expression.symbol.owner)?.calls?.contains(expression) != true) found(expression.symbol)
                    // P-667: `a == null` of a local whose Go type has no nil is `false`, so `_ = a` follows its declaration (see [variable])
                    nullTestOperand(expression)?.let { if (isPlainRead(it) && neverNil(it)) return }
                    if (unitFold(expression)) return // P-662
                    super.visitCall(expression)
                }
                // P-138 (Q215): the test of an `if` that only appends the empty string is dropped (the separator of `joinToString("")`): its reads are no uses in Go
                override fun visitWhen(expression: IrWhen) {
                    // P-505: `if (away) panic(_t1)`: the handler passes on the recovered value, the exception itself is not read
                    if (expression.origin == GoktOrigins.CONSUMER_PANIC) { expression.branches.forEach { it.condition.accept(this, null) }; return }
                    if (!dropsAsEmptyAppend(expression)) {
                        // P-362: a type switch reads its subject in every case, whatever the static types say (its tests are no folded reads, see [typeSwitchStmt])
                        if (expression.origin != GoktOrigins.TYPE_SWITCH) return super.visitWhen(expression)
                        switches++
                        try { super.visitWhen(expression) } finally { switches-- }
                        return
                    }
                    expression.branches.forEach { it.result.accept(this, null) }
                }
                override fun visitFunctionReference(expression: IrFunctionReference) { found(expression.symbol); super.visitFunctionReference(expression) }
                // an anonymous object is made where it is read: the values it captures are read there (S3-17)
                override fun visitConstructorCall(expression: IrConstructorCall) {
                    names.captured(expression).forEach { found((it as? IrValueDeclaration)?.symbol ?: (it as IrSimpleFunction).symbol) }
                    super.visitConstructorCall(expression)
                }
            }
        }

        /**
         * P-328 (MK-12): the statement [e] produced no Go (a value without effect, `h.data` of an inlined argument whose every use a constant argument folded away), so
         * the reads in it are gone ([lostReadCounts]): a local of the function all of whose reads (by [readCounts]) went that way would be "declared and not used" in
         * Go. Such a local is used by `_ = h` (`_, _ = a, b`) in the place of the statement that lost its last read, which keeps nothing else of the statement. A
         * parameter needs no use; a value that Go reads in another shape than a plain variable (a captured value of an anonymous object, a `lateinit` holder) is left alone.
         */
        private fun lostReads(e: IrExpression, out: MutableList<GoStmt>) {
            // the reads of [e] that no other statement without Go counted already (the operand of an implicit cast is a statement of its own first)
            val fresh = HashMap<IrSymbol, Int>()
            val firstRead = LinkedHashMap<IrSymbol, IrGetValue>()
            e.accept(readVisitor(HashMap(), assignments = false) { g ->
                if (lostReadNodes.add(g)) { fresh[g.symbol] = (fresh[g.symbol] ?: 0) + 1; firstRead.putIfAbsent(g.symbol, g) }
            }, null)
            if (firstRead.isEmpty()) return
            val declared = HashSet<IrSymbol>() // lookups only
            e.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitVariable(declaration: IrVariable) { declared += declaration.symbol; super.visitVariable(declaration) }
            }, null)
            val p = pos(e)
            val used = ArrayList<GoExpr>()
            for ((symbol, read) in firstRead) {
                val v = symbol.owner as? IrVariable ?: continue
                if (symbol in declared || v.isLateinit) continue
                val lost = (lostReadCounts[symbol] ?: 0) + (fresh[symbol] ?: 0)
                lostReadCounts[symbol] = lost
                if (lost != readCounts[symbol]) continue
                // a list that stays a slice ([lists]) is no MutableList value here: its variable itself
                val go = (if (lists.isPrivate(read.symbol)) local(read, v)?.let { Ident(it) } else expr(read) as? Ident) ?: continue
                if (go.name != "_" && used.none { (it as Ident).name == go.name }) used += Ident(go.name, p)
            }
            if (used.isNotEmpty()) out += Assign(used.map { Ident("_", p) }, "=", used, p)
        }

        // ------------------------------------------------------------ local functions, lambdas, function values (S1-07 / S1-08)

        /**
         * A lambda, local function or anonymous function as a Go func literal. Captured variables are captured by reference natively
         * (Go closures), nothing is boxed. A `return@label` is a plain `return` of the literal it targets (see [ret]).
         */
        private fun funcLit(f: IrSimpleFunction): FuncLit? {
            if (f.typeParameters.isNotEmpty()) { unsupported(f, "generic lambda or local function (a Go function literal cannot have type parameters, declare a top-level function)"); return null }
            // a receiver is a parameter of the Go function (`func(this *Html)`, S3-15), behind the contexts of the lambda (`func(l *Log, this *Html)`, P-810)
            val body = f.body as? IrBlockBody ?: run { unsupported(f, "local function ${f.name} without a block body"); return null }
            return FuncLit(bodySignature(f, signature(f)), functionBody0(f, body), pos(f))
        }

        /** `name := func(...) {...}`; a function that calls itself is declared first (`var name func(...)`), then assigned. */
        private fun localFunction(f: IrSimpleFunction, out: MutableList<GoStmt>) {
            val name = local(f, f) ?: return
            val lit = funcLit(f) ?: return
            val p = pos(f)
            if (callsItself(f)) {
                out += VarStmt(name, GoType.Func(lit.sig), null, p)
                out += Assign(listOf(Ident(name)), "=", listOf(lit), p)
            } else {
                out += Assign(listOf(Ident(name)), ":=", listOf(lit), p)
            }
        }

        /**
         * True when [f] has a parameter of the type `Nothing`, or its [body] itself, not a function in it, a variable (the element of a `List<Nothing>` in a loop) or a read of one.
         * The declaration counts because the lowerings drop a read whose value nothing takes.
         */
        private fun hasNothingValue(f: IrFunction, body: IrBlockBody): Boolean {
            var found = f.parameters.any { TypeMapper.isNothing(it.type) }
            body.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitGetValue(expression: IrGetValue) { if (TypeMapper.isNothing(expression.type)) found = true }
                override fun visitVariable(declaration: IrVariable) { if (TypeMapper.isNothing(declaration.type)) found = true else super.visitVariable(declaration) }
                override fun visitFunction(declaration: IrFunction) {}
                override fun visitFunctionExpression(expression: IrFunctionExpression) {}
                override fun visitClass(declaration: IrClass) {}
            }, null)
            return found
        }

        private fun callsItself(f: IrSimpleFunction): Boolean {
            var found = false
            f.body?.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitCall(expression: IrCall) { if (expression.symbol == f.symbol && tailLoop(f)?.calls?.contains(expression) != true) found = true else super.visitCall(expression) }
                override fun visitFunctionReference(expression: IrFunctionReference) { if (expression.symbol == f.symbol) found = true else super.visitFunctionReference(expression) }
            }, null)
            return found
        }

        /**
         * `::f` that needs adapting (result coerced to Unit, defaults, vararg) arrives as `{ fun adapter(p0) = f(p0); ::adapter }`:
         * the adapter alone is the func literal (its body already calls the target).
         */
        private fun adaptedReference(b: IrBlock): GoExpr? {
            val adapter = b.statements.firstOrNull() as? IrSimpleFunction
            if (adapter == null || b.statements.size != 2) { unsupported(b, "this callable reference has no Go translation"); return null }
            if (adapter.isSuspend) { unsuspendedReference(b, ""); return null }
            // a bound receiver is captured by BoundReferenceLowering, the literal here would have it as a parameter
            if ((b.statements[1] as? IrFunctionReference)?.arguments?.any { it != null } != false) { unsupported(b, "callable reference with a bound receiver that needs an adapter (call it in a lambda)"); return null }
            return funcLit(adapter)
        }

        private fun unsuspendedReference(at: IrElement, name: String) =
            unsupported(at, "callable reference to a suspend function${if (name.isEmpty()) "" else " ($name)"} (a suspend function value is `func(ctx, ...)`; call it in a suspend lambda instead: `{ f(it) }`)")

        /**
         * `::f` of a top-level or local function is the Go function value itself; bound and member references are S3. A generic function is instantiated, `Id[int]` (P-462),
         * unless [inferred] says that Go infers the type arguments from the place where the value goes ([goInfers]): `Id`.
         */
        private fun functionReference(e: IrFunctionReference, inferred: Boolean = false): GoExpr? {
            val target = e.symbol.owner as? IrSimpleFunction
            if (target?.isSuspend == true || FuncTypes.isSuspendReference(e.type)) { unsuspendedReference(e, target?.name?.asString() ?: "a suspend function"); return null }
            if (target != null && classes.isMember(target)) return classes.memberReference(e, target)
            val ok = target != null && e.arguments.all { it == null } && when (Builtins.classify(target, 0)) {
                CalleeKind.UserFunction -> target.fileOrNull in userFiles
                CalleeKind.LocalFunction -> true
                else -> false
            }
            if (target != null && !ok) goFunctionReference(e, target)?.let { return it }
            // every reference that is no Go function is a lambda by now (BoundReferenceLowering, P-661)
            if (!ok) { unsupported(e, "callable reference to ${e.symbol.owner.name} (write a lambda that calls it)"); return null }
            // P-661: a function of a companion object is one of the package too (`V::of` is `V_Of`)
            val packageLevel = target.parent is IrFile || (target.parent as? IrClass)?.isCompanion == true
            if (!packageLevel) classes.capturedRead(e, target)?.let { return it }
            // `::parse` of a `@Throws` function is its body in the Go package of the function; another package would get the wrapper, whose type is another one (P-39)
            names.throwsBody(target)?.let { body ->
                if (!names.inCurrentPackage(target)) { unsupported(e, "callable reference to the @Throws function ${target.name} of another package (its Go function returns an error: call it in a lambda, `{ ${target.name}(it) }`)"); return null }
                // P-363: a body with pair results gets the adapter that makes the pair of the function type (as for any function, [optAdapter])
                return functionValue(e, target, QualifiedName.expr(body, pos(e)), inferred)
            }
            return (if (packageLevel) topLevel(e, target) else local(e, target))?.let { functionValue(e, target, QualifiedName.expr(it, pos(e)), inferred) }
        }

        /** P-644 (GG-003): `::sqrt`, `Char::isLetter`: a function of the stdlib that is one Go function of the same type is that function, `math.Sqrt`. */
        private fun goFunctionReference(e: IrFunctionReference, target: IrSimpleFunction): GoExpr? {
            if (e.arguments.any { it != null }) return null
            val (path, name) = Builtins.goFunction(target) ?: return null
            val p = pos(e)
            return Selector(Ident(imports.use(path), p), name, p)
        }

        /** The value [fn] of the referenced function [target], adapted ([optAdapter]) and, when it is generic, with its type arguments (see [functionReference]). */
        private fun functionValue(e: IrFunctionReference, target: IrSimpleFunction, fn: GoExpr, inferred: Boolean): GoExpr? {
            if (target.typeParameters.isEmpty()) return optAdapter(target, fn, e)
            val targs = target.typeParameters.indices.map { i -> e.typeArguments.getOrNull(i) ?: run { unsupported(e, "callable reference to the generic function ${target.name} without its type arguments"); return null } }
            for ((i, tp) in target.typeParameters.withIndex()) {
                TypeMapper.argumentProblem(tp, targs[i])?.let { unsupported(e, it); return null }
            }
            val types = targs.map { t -> TypeMapper.typeArgument(t) ?: run { unsupported(e, TypeMapper.keyProblem(t) ?: TypeMapper.genericProblem(t) ?: "type argument ${TypeMapper.typeText(t)}"); return null } }
            if (types.any { TypeMapper.usesRt(it) }) imports.use(Templates.RT)
            val instance = Index(fn, types.map { TypeExpr(it, fn.pos) }, fn.pos)
            return optAdapter(target, instance, e)?.let { if (it === instance && inferred) fn else it }
        }

        /**
         * P-348: the function value [fn] of [target] as the Go func type of its Kotlin function type, whose `Segment?` parameters and result are the box `*Segment`
         * (a type argument of `FunctionN`): a function with `rt.Opt[Segment]` in its signature gets an adapter, `func(s *Segment) int { return describe(rt.OptBox(s)) }`,
         * `func(xs []Segment, k int) *Segment { return Find(xs, k).Ptr() }`. Any other function value is [fn] itself. A method expression ([receiver] its type,
         * an unbound `Finder::find`) takes the receiver first: `func(r Finder, p0 int) *Segment { return Finder.Find(r, p0).Ptr() }`.
         */
        override fun optAdapter(target: IrFunction, fn: GoExpr, at: IrElement, receiver: GoType?): GoExpr? = declaredAdapter(optDeclaration(target), fn, at, receiver)

        /** True when the reference [r] to [target] is a func literal that adapts it ([optAdapter]), so another Go func at every place where it is written (P-644). */
        private fun hasOptAdapter(target: IrFunction, r: IrFunctionReference): Boolean = optDeclaration(target).let { adapts(it, functionValueParameters(it), referenceSubstitution(r, it)) }

        private fun functionValueParameters(target: IrFunction) = target.parameters.filter { it.kind == IrParameterKind.Regular || it.kind == IrParameterKind.ExtensionReceiver }

        /** See [declaredAdapter]: an `rt.Opt` or a pair in the Go signature of [target], or its last `vararg`, is something else in the Go type of the function type. */
        private fun adapts(target: IrFunction, params: List<IrValueParameter>, subst: Map<IrTypeParameterSymbol, IrType>): Boolean {
            fun leavesOpt(t: IrType): Boolean = subst.isNotEmpty() && TypeMapper.isOpt(t) && !TypeMapper.isOpt(t.substitute(subst))
            return params.lastOrNull()?.varargElementType != null || params.any { TypeMapper.optParam(it) || leavesOpt(it.type) || TypeMapper.optOverride(it) != null } ||
                TypeMapper.optReturn(target) || leavesOpt(target.returnType) || TypeMapper.optOverride(target) != null || pairResults(target) != null
        }

        /** P-349: a function with pair results is called by an adapter that makes the pair of the function type (`rt.MakePair(f(p0))`). */
        private fun pairResults(target: IrFunction): PairResults.Shape? = PairResults.of(target)?.takeIf { target is IrSimpleFunction && !goCalls.handles(target) }

        private fun declaredAdapter(target: IrFunction, fn: GoExpr, at: IrElement, receiver: GoType?): GoExpr? {
            val params = functionValueParameters(target)
            // P-462: the function type of a reference to a generic function has the types of its instantiation, where a `T?` is a box or a nil and not the `rt.Opt[T]` of the function
            // P-480 (Q1184): so has a reference to a member of a generic class, by the type arguments of its receiver (`Box(1)::opt`, `Box<Int>::opt`)
            val subst = (at as? IrFunctionReference)?.let { r -> referenceSubstitution(r, target) } ?: emptyMap()
            fun inst(t: IrType): IrType = if (subst.isEmpty()) t else t.substitute(subst)
            fun leavesOpt(t: IrType): Boolean = subst.isNotEmpty() && TypeMapper.isOpt(t) && !TypeMapper.isOpt(inst(t))
            fun fromFunctionType(prm: IrValueParameter, x: GoExpr): GoExpr {
                val u = TypeMapper.optOverride(prm)
                val wrap = when {
                    u != null -> if (TypeMapper.hasNil(inst(u))) "OptNil" else "OptBox" // P-487
                    TypeMapper.optParam(prm) -> "OptBox"
                    leavesOpt(prm.type) -> if (TypeMapper.hasNil(inst(TypeMapper.optBase(prm.type)))) "OptNil" else "OptBox"
                    else -> return x
                }
                return Call(Selector(Ident(imports.use(Templates.RT), x.pos), wrap, x.pos), listOf(x), pos = x.pos)
            }
            val pairs = pairResults(target)
            val override = TypeMapper.optOverride(target)
            // P-509: the function type of a reference to a function with a last `vararg` takes the array (`(Array<out String>) -> Int`), the function is a Go variadic:
            // `func(p0 []string) int { return Count(p0...) }` (the array itself, as in Kotlin)
            val variadic = params.lastOrNull()?.varargElementType != null
            if (!adapts(target, params, subst)) return fn
            val p = pos(at)
            val rt = imports.use(Templates.RT)
            val goParams = listOfNotNull(receiver?.let { Param("r", it) }) +
                params.mapIndexed { i, prm -> Param("p$i", (if (prm.varargElementType != null) GoType.Slice(goType(prm, inst(prm.varargElementType!!)) ?: return null) else goType(prm, inst(prm.type))) ?: return null) }
            val args = listOfNotNull(receiver?.let { Ident("r", p) }) +
                params.mapIndexed { i, prm -> fromFunctionType(prm, Ident("p$i", p)) }
            // P-349 / P-364 (Q863): Kotlin evaluates the receiver of a bound reference once, when the reference is made; the adapter calls the Go method value made then
            // (`func(m func(string) (Node, int)) func(string) *rt.Pair[Node, int] { ... }(make().Open)`) unless the receiver is a value that cannot change
            val once = fn is Selector && receiver == null && !stableBoundReceiver(at)
            val call = Call(if (once) Ident("m", p) else fn, args, ellipsis = variadic, pos = p)
            val noResult = TypeMapper.isNoResult(target.returnType)
            val result: GoExpr = when {
                // P-374: the results `(X, bool)` as the box of the function type (`rt.MakeOpt(f(p0)).Ptr()`)
                OptResults.of(target) && !goCalls.handles(target) -> Call(Selector(Call(Selector(Ident(rt, p), "MakeOpt", p), listOf(call), pos = p), "Ptr", p), pos = p)
                override != null -> Call(Selector(call, if (TypeMapper.hasNil(inst(override))) "Value" else "Ptr", p), pos = p) // P-487
                TypeMapper.optReturn(target) -> Call(Selector(call, "Ptr", p), pos = p)
                leavesOpt(target.returnType) -> Call(Selector(call, if (TypeMapper.hasNil(inst(TypeMapper.optBase(target.returnType)))) "Value" else "Ptr", p), pos = p)
                pairs != null -> pairAdapterValue(at, pairs, call, inst(target.returnType)) ?: return null
                else -> call
            }
            val sig = Signature(goParams, if (noResult) emptyList() else listOf(Param(null, goType(at, inst(target.returnType)) ?: return null)))
            val adapter = FuncLit(sig, Block(listOf(if (noResult) ExprStmt(call, p) else Return(listOf(result), p)), p), p)
            if (!once) return adapter
            val method = signature(target).let { sig0 ->
                if (subst.isEmpty()) return@let sig0.copy(params = sig0.params.map { prm -> prm.copy(name = null) })
                // the method value of `Box[int]`: its type parameters are the type arguments, a `T?` is `rt.Opt[int]`
                fun declared(t: IrType, own: GoType, u: IrType?): GoType? = if (u != null) TypeMapper.optOf(inst(u)) else if (leavesOpt(t)) TypeMapper.typeArgument(inst(TypeMapper.optBase(t)))?.let { GoType.Named(rt, "Opt", listOf(it)) } else if (inst(t) == t) own else goType(at, inst(t))
                val ps = sig0.params.mapIndexed { i, prm -> prm.copy(name = null, type = params.getOrNull(i)?.let { declared(it.type, prm.type, TypeMapper.optOverride(it)) ?: return null } ?: prm.type) }
                sig0.copy(params = ps, results = sig0.results.map { it.copy(type = declared(target.returnType, it.type, override) ?: return null) })
            }
            return Call(FuncLit(Signature(listOf(Param("m", GoType.Func(method))), listOf(Param(null, GoType.Func(sig)))), Block(listOf(Return(listOf(adapter), p)), p), p), listOf(fn), pos = p)
        }

        /** The type arguments that the reference [r] to [target] fixes: those of a generic function or constructor, and those of the class as its receiver has it (P-480). */
        private fun referenceSubstitution(r: IrFunctionReference, target: IrFunction): Map<IrTypeParameterSymbol, IrType> {
            val map = HashMap<IrTypeParameterSymbol, IrType>()
            val own = if (target is IrConstructor) (target.parent as? IrClass)?.typeParameters.orEmpty() else target.typeParameters
            for ((i, tp) in own.withIndex()) r.typeArguments.getOrNull(i)?.let { map[tp.symbol] = it }
            val owner = target.parent as? IrClass
            val dispatch = target.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
            if (owner == null || owner.typeParameters.isEmpty() || dispatch < 0) return map
            val receiver = r.arguments.getOrNull(dispatch)?.type ?: ((r.type as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type ?: return map
            val sup = generics.supertypeOf(receiver, owner) as? IrSimpleType ?: return map
            for ((i, tp) in owner.typeParameters.withIndex()) (sup.arguments.getOrNull(i) as? IrTypeProjection)?.type?.let { map[tp.symbol] = it }
            return map
        }

        /** P-349: true when the bound receiver of the reference [at] is a value that a later read gives again: a parameter, a `val`, `this`, an object. */
        private fun stableBoundReceiver(at: IrElement): Boolean {
            val ref = at as? IrFunctionReference ?: return true
            val target = ref.symbol.owner
            val i = target.parameters.indexOfFirst { it.kind == IrParameterKind.DispatchReceiver }
            val bound = ref.arguments.getOrNull(i) ?: return true
            return when (bound) {
                is IrGetValue -> (bound.symbol.owner as? IrVariable)?.isVar != true
                is IrGetObjectValue, is IrConst -> true
                else -> false
            }
        }

        /** P-349: the pair of the Go results [call] of a function of the form [shape], whose Kotlin result type is [type] (`rt.MakePair[A, B](call)`, see [pairValue]). */
        private fun pairAdapterValue(at: IrElement, shape: PairResults.Shape, call: GoExpr, type: IrType): GoExpr? {
            val p = pos(at)
            val types = (type as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return null } ?: return null
            val base = if (shape.arity == 2) "MakePair" else "MakeTriple"
            val name = if (!shape.nullable) base else if (shape.ok) base + "Ok" else base + "Nil" + (shape.niche + 1)
            return Call(Selector(Ident(imports.use(Templates.RT), p), name, p), listOf(call), targs = pairGoTypes(at, types) ?: return null, pos = p)
        }

        // ------------------------------------------------------------ statements

        private fun block(body: IrElement): Block {
            val out = ArrayList<GoStmt>()
            if (body is IrContainerExpression) body.statements.forEach { statement(it, out) } else statement(body, out)
            return Block(out, pos(body))
        }

        /**
         * Every statement either produces Go code, is one of the no-ops below, or is reported: a statement that vanishes without a
         * diagnostic would be silently wrong Go (the bug behind `println(f())` with an omitted default argument).
         */
        override fun statement(e: IrElement, out: MutableList<GoStmt>) {
            val reported = diagnostics.reports
            val emitted = out.size
            val lastBefore = out.lastOrNull()
            val outer = dropped
            dropped = false
            statement0(e, out)
            val produced = out.size != emitted
            // P-328: no Go at all, not even a rewrite of the statement before (a switch subject folded into the `switch` replaces its declaration: one went, one came)
            val nothing = !produced && out.lastOrNull() === lastBefore
            presized(out)
            val left = dropped
            dropped = outer
            if (!produced && diagnostics.reports == reported) {
                if (!isNoOp(e) && !left) unsupported(e, "${describe(e)} in this place has no Go translation")
                else if (nothing && e is IrExpression) lostReads(e, out) // P-328 (MK-12)
            }
        }

        /**
         * `result := []T{}` followed by `result = slices.Grow(result, n)` (the stdlib's `ensureCapacity` right after a fresh private list, Q73) is the
         * preallocation `result := make([]T, 0, n)`: one statement, the result never grows while it is filled.
         */
        private fun presized(out: MutableList<GoStmt>) {
            if (out.size < 2) return
            val grow = out[out.size - 1] as? Assign ?: return
            val decl = out[out.size - 2] as? Assign ?: return
            val name = (decl.lhs.singleOrNull() as? Ident)?.name ?: return
            val lit = decl.rhs.singleOrNull() as? CompositeLit ?: return
            val sliceType = lit.type as? GoType.Slice ?: return
            if (decl.op != ":=" || lit.elts.isNotEmpty()) return
            val call = grow.rhs.singleOrNull() as? Call ?: return
            val fn = call.fn as? Selector ?: return
            if (grow.op != "=" || (grow.lhs.singleOrNull() as? Ident)?.name != name || fn.sel != "Grow" || (fn.x as? Ident)?.name != imports.use("slices")) return
            if (call.args.size != 2 || (call.args[0] as? Ident)?.name != name) return
            out.removeLast()
            out[out.size - 1] = Assign(listOf(Ident(name, decl.lhs[0].pos)), ":=", listOf(Call(Ident("make"), listOf(TypeExpr(sliceType), BasicLit.int(0), call.args[1]), pos = decl.pos)), decl.pos)
        }

        private fun isNoOp(e: IrElement): Boolean = when (e) {
            is IrConst -> true
            is IrGetValue -> isPlainRead(e)
            is IrGetObjectValue -> TypeMapper.isUnit(e.type)
            is IrVariable -> e.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE || e.symbol in loopIterators // printed by the loop header, or an alias of another temporary
            is IrTypeOperatorCall -> isOperandOnly(e) // its operand is a statement of its own
            is IrCall -> Builtins.classify(e.symbol.owner, e.arguments.size) is CalleeKind.PropertyRead // reading a variable has no effect
            else -> false
        }

        /** Whether [e] as a statement is its operand alone: a cast that needs no check, a type test (P-833), which cannot fail, or a lambda as a `Comparator` that nothing calls (P-849). */
        private fun isOperandOnly(e: IrTypeOperatorCall) = when (e.operator) {
            IrTypeOperator.IMPLICIT_COERCION_TO_UNIT, IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF, IrTypeOperator.SAM_CONVERSION -> true
            else -> false
        }

        private fun statement0(e: IrElement, out: MutableList<GoStmt>) {
            val p = pos(e)
            when (e) {
                is IrVariable -> variable(e, out)
                is IrSimpleFunction -> localFunction(e, out)
                is IrSetValue -> {
                    val targets = pairTargets[e.symbol]
                    if (e.symbol == storeReturns) returnOf(currentFn!!, e.value, e, out) else if (targets != null) pairAssign(e, targets, out) else setValue(e)?.let { out += it }
                }
                is IrReturn -> ret(e, out)
                is IrThrow -> throwStatement(e)?.let { out += it }
                is IrTry -> tryStatement(e, out)
                // P-505: the test of a `catch` around a `yield` is in the handler ([consumerPanic])
                is IrWhen -> if (e.origin == GoktOrigins.CONSUMER_PANIC) dropped = true else whenStmt(e)?.let { out += foldSwitchSubject(it, e, out) }
                is IrWhileLoop -> (when (e.origin) {
                    GoktOrigins.RANGE_FOR, GoktOrigins.RANGE_FOR_GUARDED -> rangeFor(e)
                    GoktOrigins.RANGE_VALUE, GoktOrigins.RANGE_KEY, GoktOrigins.RANGE_PAIR -> rangeOver(e)
                    else -> whileLoop(e)
                })?.let { out += it }
                is IrDoWhileLoop -> doWhileLoop(e)?.let { out += it }
                is IrBreak -> jump(e, isBreak = true, out)
                is IrContinue -> jump(e, isBreak = false, out)
                is IrTypeOperatorCall ->
                    // a smart cast whose value is discarded (`requireNotNull(x)` as a statement, Q137) only has its operand to evaluate
                    if (isOperandOnly(e)) statement(e.argument, out)
                    // a cast whose value is discarded still throws (P-157: `force<T>(x)` as a statement): the value is assigned to the blank identifier
                    else if (e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.SAFE_CAST) expr(e)?.let { out += Assign(listOf(Ident("_", pos(e))), "=", listOf(it), pos(e)) }
                    else unsupported(e, typeOperatorProblem(e))
                is IrBlock -> when (e.origin) {
                    null -> out += block(e)
                    GoktOrigins.GO_MULTI -> goMulti(e, out)
                    GoktOrigins.GO_MULTI_BRANCHES -> pairBranches(e, out)
                    IrStatementOrigin.OBJECT_LITERAL -> unsupported(e, "an anonymous object in this place")
                    else -> unsupported(e, "this block of statements has no Go translation")
                }
                is IrSetField -> setField(e)?.let { out += it }
                is IrCall -> if (!tailJump(e, out)) {
                    // P-131 (Q440): a Go function whose `error` is a value (`rows.err()`, an `Err()` accessor) used to throw it; as a statement its result is dropped
                    if (goCalls.handles(e.symbol.owner) && e.type.isMarkedNullable() && e.type.classFqName?.asString() == "kotlin.GoError") {
                        warn(e, "result of `${e.symbol.owner.name.asString()}()` is discarded: it returns the Go error as a value, it no longer throws; check it (`${e.symbol.owner.name.asString()}()?.let { throw it }`)")
                    }
                    callStatement(e)?.let { out += it; if ((it is ExprStmt || it is Assign) && TypeMapper.isNothing(e.type)) nothingCalls += it } // P-832: `_ = e[0]` of a `List<Nothing>` throws; not a `select`, whose cases end
                }
                // `Broken()` as a statement (P-130, Q217): the constructor may run code, `_ = NewBroken()` (the Go call, kept for its effect)
                // `x.toString()` of a nullable value is the template `"$x"` (P-462)
                is IrConstructorCall, is IrStringConcatenation -> expr(e)?.let { v -> discarded(v, pos(e))?.let { out += it } }
                is IrConst -> { /* a value without effect: nothing to emit */ }
                is IrGetValue -> if (isLateinitRead(e)) expr(e)?.let { out += ExprStmt(it, p) } // P-666: `s` alone throws while the `lateinit` local is not set
                // P-644: a function value that nobody reads: making it runs nothing but the bound receiver of a reference (`make()::norm` in front of a `throw`)
                is IrFunctionExpression -> dropped = true
                is IrFunctionReference -> { e.arguments.forEach { a -> if (a != null) statement(a, out) }; dropped = true }
                // P-294: `Unit` as a statement (what a store into a `Unit` local is after UnitLocalsLowering, `if (c) u = Unit`): nothing to emit
                is IrGetObjectValue -> classes.objectStatement(e)?.let { out += it } ?: run { dropped = true }
                // P-830: a value that nothing takes: `Op.A` of `(if (c) Op.A else Op.B).let { 5 }`
                is IrClassReference -> dropped = true
                is IrGetEnumValue, is IrGetField, is IrGetClass, is IrVararg -> expr(e)?.let { v -> discarded(v, p)?.let { out += it } }
                is IrClass -> localClass(e)
                is IrLocalDelegatedProperty -> unsupported(e, "a local delegated property (`val x by ...` inside a function). For `by lazy` write `val x = lazy { ... }` and read `x.value`")
                else -> unsupported(e, "${describe(e)} as a statement has no Go translation")
            }
        }

        /**
         * `val (a, b) = f()` of a Go function with several results (S5-07, [gokotlin.backend.lower.GoMultiResultLowering]): `a, b := f()`; an `error` of the function is
         * the last variable and thrown by the statement after it. A component that the destructuring does not declare is `_`, one that is never read is used by `_ = a`.
         */
        private fun goMulti(b: IrBlock, out: MutableList<GoStmt>) {
            val variables = b.statements.filterIsInstance<IrVariable>()
            val tmp = variables.firstOrNull { it.initializer is IrCall } ?: run { unsupported(b, "malformed destructuring of a Go call"); return }
            (tmp.initializer as IrCall).let { c -> PairResults.of(c.symbol.owner)?.takeIf { !goCalls.handles(c.symbol.owner) }?.let { pairMulti(b, tmp, c, it, out); return } }
            val errorVar = variables.firstOrNull { it.initializer == null }
            val components = variables.filter { it !== tmp && it !== errorVar }
            val multi = goCalls.multiValue(tmp.initializer as IrCall) ?: run { unsupported(b, "destructuring of a Go call"); return }
            val named = components.associateBy { it.initializer.let { init -> (init as? IrCall)?.symbol?.owner?.name?.asString()?.removePrefix("component")?.toIntOrNull() } }
            val lhs = ArrayList<String>()
            for (k in 1..multi.values) lhs += named[k]?.let { local(it, it) } ?: "_"
            val errorName = if (multi.error) errorVar?.let { local(it, it) } ?: run { unsupported(b, "destructuring of a Go call that can fail"); return } else null
            errorName?.let { lhs += it }
            val p = pos(tmp)
            out += Assign(lhs.map { Ident(it, p) }, ":=", listOf(multi.call), p)
            errorName?.let { out += goCalls.check(it, tmp) }
            goCalls.checkNonNull(multi, lhs, tmp)?.let { out += it }
            // P-346 (Q799): a nil slice or map value of a non-null type, where a read of the variable may show it as null
            for (v in components) if (goNil.needsLocal(v)) {
                val name = local(v, v) ?: continue
                out += nilToEmpty(name, goType(v, v.type) ?: continue, pos(v))
            }
        }

        /**
         * P-349: `val (a, b) = f()` of a Kotlin function with pair results ([gokotlin.backend.lower.GoMultiResultLowering]): `a, b := f()`, `_` for a component that is
         * not declared and for the `ok` flag that nothing tests. With the elvis of a nullable result, `val (n, s) = f() ?: continue` is `n, s := f(); if n == nil {
         * continue }` (the niche) or `a, b, _t1 := f(); if !_t1 { continue }` (the flag); the group's first variable is the one the test reads when no component is it.
         */
        private fun pairMulti(b: IrBlock, tmp: IrVariable, call: IrCall, shape: PairResults.Shape, out: MutableList<GoStmt>) {
            val variables = b.statements.filterIsInstance<IrVariable>()
            val extra = variables.firstOrNull { it.initializer == null }
            val check = b.statements.filterIsInstance<IrWhen>().firstOrNull()
            val components = variables.filter { it !== tmp && it !== extra && (it.initializer as? IrCall)?.symbol?.owner?.name?.asString()?.startsWith("component") == true }
            val named = components.associateBy { (it.initializer as IrCall).symbol.owner.name.asString().removePrefix("component").toInt() }
            val lhs = ArrayList<String>()
            for (k in 1..shape.arity) lhs += named[k]?.let { local(it, it) ?: return } ?: if (check != null && !shape.ok && shape.niche == k - 1) extra?.let { local(it, it) ?: return } ?: run { unsupported(b, "malformed destructuring of a nullable pair result"); return } else "_"
            if (shape.ok) lhs += if (check != null) extra?.let { local(it, it) ?: return } ?: run { unsupported(b, "malformed destructuring of a nullable pair result"); return } else "_"
            val p = pos(tmp)
            out += Assign(lhs.map { Ident(it, p) }, ":=", listOf(rawPairCall(call) ?: return), p)
            if (check != null) {
                val at = pos(check)
                val cond = if (shape.ok) Unary("!", Ident(lhs.last(), at), at) else Binary("==", Ident(lhs[shape.niche], at), Ident("nil", at), at)
                out += If(cond = cond, then = block(check.branches.single().result), pos = at)
            }
        }

        /** P-366: the result temporaries of [pairBranches] being generated; lookups only, never iterated. */
        private val pairTargets = HashMap<IrSymbol, PairTargets>()

        /**
         * P-366: `val (a, b) = if (c) f() else g()` ([GoktOrigins.GO_MULTI_BRANCHES], [gokotlin.backend.lower.GoMultiResultLowering]): the components are declared
         * first (`var a, b int`, runs of one Go type together), the `when` assigns them in each branch ([pairAssign]), then the test of an elvis that jumps
         * (`if !_t1 { continue }`, `if n == nil { continue }`). The result temporary, its copies and the components' reads of the pair are not printed.
         */
        private fun pairBranches(b: IrBlock, out: MutableList<GoStmt>) {
            val whens = b.statements.filterIsInstance<IrWhen>()
            val w = whens.firstOrNull()
            val at = w?.let { b.statements.indexOf(it) } ?: -1
            val tmp = b.statements.getOrNull(at - 1) as? IrVariable
            val form = tmp?.let { PairResults.formOf(it.type) }
            if (w == null || tmp == null || form == null) { unsupported(b, "malformed destructuring of an if / when with pair results"); return }
            val extra = (b.statements.getOrNull(at - 2) as? IrVariable)?.takeIf { it.initializer == null }
            val check = whens.getOrNull(1)
            val components = b.statements.drop(at + 1).filterIsInstance<IrVariable>().filter { (it.initializer as? IrCall)?.symbol?.owner?.name?.asString()?.startsWith("component") == true }
            val named = components.associateBy { (it.initializer as IrCall).symbol.owner.name.asString().removePrefix("component").toInt() }
            val first = components.firstOrNull() ?: run { unsupported(b, "malformed destructuring of an if / when with pair results"); return }
            val types = ((first.initializer as IrCall).arguments[0]?.type as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: run { unsupported(b, "a Pair with a projection"); return } } ?: return
            val goTypes = pairGoTypes(b, types) ?: return
            val p = pos(b)
            val lhs = ArrayList<String>()
            for (k in 1..form.arity) lhs += named[k]?.let { local(it, it) ?: return } ?: if (check != null && !form.ok && form.niche == k - 1) extra?.let { local(it, it) ?: return } ?: run { unsupported(b, "malformed destructuring of a nullable pair"); return } else "_"
            val flag = if (form.ok && check != null) extra?.let { local(it, it) ?: return } ?: run { unsupported(b, "malformed destructuring of a nullable pair"); return } else null
            // the declarations: the components of one Go type in one `var`, in the order of their first component, then the flag
            val byType = LinkedHashMap<GoType, MutableList<String>>()
            for (k in 0 until form.arity) if (lhs[k] != "_") byType.getOrPut(goTypes[k]) { ArrayList() } += lhs[k]
            for ((type, names) in byType) out += VarStmt(names[0], type, null, p, more = names.drop(1))
            flag?.let { out += VarStmt(it, GoType.Named(null, "bool"), null, p) }
            pairTargets[tmp.symbol] = PairTargets(lhs, flag, form, types)
            try { statement(w, out) } finally { pairTargets.remove(tmp.symbol) }
            if (check != null) {
                val cp = pos(check)
                val cond = if (form.ok) Unary("!", Ident(flag!!, cp), cp) else Binary("==", Ident(lhs[form.niche], cp), Ident("nil", cp), cp)
                out += If(cond = cond, then = block(check.branches.single().result), pos = cp)
            }
        }

        /**
         * P-366: a branch's store [e] into the result temporary of [pairBranches]: `a, b = F()` (a call with pair results; its `ok` flag is the destructuring's, or
         * `_`, and `_t1 = true` follows when the call has none), `a, b = x, y` of a tuple literal (`, true` for the flag), `a, b = nil, 0` / `a, b, _t1 = "", 0, false`
         * of `null`. The values are evaluated as the pair's were, left to right, each once.
         */
        private fun pairAssign(e: IrSetValue, t: PairTargets, out: MutableList<GoStmt>) {
            val p = pos(e)
            var v = e.value
            while (v is IrTypeOperatorCall && v.operator == IrTypeOperator.IMPLICIT_CAST) v = v.argument
            val targets = t.lhs.map { Ident(it, p) }
            val flag = t.flag?.let { Ident(it, p) }
            if (v is IrConst && v.value == null) {
                val nulls = if (t.form.ok) t.types.map { ty -> zeroLiteral(ty, pairGoTypes(e, listOf(ty))?.single() ?: return, p) } + Ident("false", p)
                    else t.types.mapIndexed { i, ty -> if (i == t.form.niche) Ident("nil", p) else zeroLiteral(ty, pairGoTypes(e, listOf(ty))?.single() ?: return, p) }
                out += Assign(targets + listOfNotNull(flag), "=", nulls, p)
                return
            }
            tupleLiteralArguments(v, t.form.arity)?.let { args ->
                val values = args.mapIndexed { i, a -> exprAs(a, t.types[i]) ?: return }
                out += Assign(targets + listOfNotNull(flag), "=", values + listOfNotNull(flag?.let { Ident("true", p) }), p)
                return
            }
            val call = v as? IrCall
            val shape = call?.let { c -> PairResults.of(c.symbol.owner)?.takeIf { !goCalls.handles(c.symbol.owner) } }
            if (call == null || shape == null) { unsupported(e, "a branch of a destructured if / when that is no call with pair results, tuple literal or null"); return }
            val results = if (shape.ok) targets + (flag ?: Ident("_", p)) else targets
            out += Assign(results, "=", listOf(rawPairCall(call) ?: return), p)
            if (flag != null && !shape.ok) out += Assign(listOf(flag), "=", listOf(Ident("true", p)), p)
        }

        /**
         * `val <iterator> = xs.iterator()` of a `for` over a class of the user's code (S3-11): a compiler temporary, so `_t<n> := xs.Iterator()`, and the
         * loop that follows (`while <iterator>.hasNext()`, a plain `for` in Go, see [whileLoop]) reads it under that name.
         */
        private fun userIterator(v: IrVariable, out: MutableList<GoStmt>) {
            // an iterator that is a read of a value that never changes (a `val`, a parameter) is that value: no copy (the iterator is taken once)
            (v.initializer as? IrGetValue)?.let { read ->
                val owner = read.symbol.owner
                if (owner is IrValueParameter || (owner is IrVariable && !owner.isVar)) {
                    loopIterators[v.symbol] = local(read, owner) ?: return
                    return
                }
            }
            val name = freshTemp()
            loopIterators[v.symbol] = name // P-862: also for one that is reported, or the reads of it would report the name of the variable
            val init = expr(v.initializer ?: run { unsupported(v, "for loop without an iterator"); return }) ?: return
            out += Assign(listOf(Ident(name, pos(v))), ":=", listOf(init), pos(v))
        }

        /** `x = v`; `x++` / `x--` / `x += v` when the IR is exactly the desugared form of those (readability, same meaning). */
        private fun setValue(e: IrSetValue): GoStmt? {
            val v = (if (lists.isPrivate(e.symbol)) listValue(e.value) else inferredReference(e.value, (e.symbol.owner as? IrVariable)?.type) ?: exprInto(e.value, e.symbol.owner)) ?: return null
            val target = classes.capturedRead(e, e.symbol.owner) ?: Ident(local(e, e.symbol.owner) ?: return null)
            if ((e.symbol.owner as? IrVariable)?.isLateinit == true) return ExprStmt(lateinitCall(target, "Set", listOf(v), pos(e)), pos(e))
            return assignment(target, e.origin, e.value, v, pos(e)) { (it as? IrGetValue)?.symbol == e.symbol }
        }

        /** [isSelf]: tells whether an IR expression reads the assigned variable or field (the `x` of `x = x + 1`). */
        private fun assignment(target: GoExpr, origin: IrStatementOrigin?, rhs: IrExpression, v: GoExpr, p: SourcePos?, isSelf: (IrExpression?) -> Boolean): GoStmt? {
            // `s += ""` and `s = s + ""` (a constant empty operand of a string concatenation is dropped, so the value is `s` itself): `s = s` has no effect and `go vet` rejects it
            if (sameTarget(v, target)) { dropped = true; return null }
            if (origin in INCDEC && rhs is IrCall && isSelf(rhs.arguments[0]) && v is Binary && sameTarget(v.l, target) && v.r is BasicLit) {
                return IncDec(target, inc = v.op == "+", pos = p)
            }
            if (origin in COMPOUND && v is Binary && sameTarget(v.l, target) && v.op == COMPOUND.getValue(origin!!)) {
                return Assign(listOf(target), v.op + "=", listOf(v.r), p)
            }
            return Assign(listOf(target), "=", listOf(v), p)
        }

        /** The same variable or field path, ignoring positions. */
        private fun sameTarget(a: GoExpr, b: GoExpr): Boolean = when {
            a is Ident && b is Ident -> a.name == b.name
            a is Star && b is Star -> sameTarget(a.x, b.x)
            a is Selector && b is Selector -> a.sel == b.sel && sameTarget(a.x, b.x)
            // P-387: `other.counterBase()` of a private property of an open class on another instance returns the same struct pointer each time
            a is Call && b is Call -> classes.isBaseCall(a) && classes.isBaseCall(b) && sameTarget(a.fn, b.fn)
            else -> false
        }

        /** A call in statement position: the write of a package variable, an array store, or a plain call. */
        private fun callStatement(c: IrCall): GoStmt? {
            val p = pos(c)
            // the write of a field or variable of a Go binding stub (S5-07)
            c.symbol.owner.takeIf { goCalls.handles(it) && it.correspondingPropertySymbol?.owner?.setter === it }?.let { return goCalls.write(c, it) }
            GoStub.ofFunction(c.symbol.owner)?.takeIf(GoSliceValues::isAdd)?.let { return goCalls.append(c, c.symbol.owner, it) } // P-799: `b = append(b, x)`
            if (classes.isMember(c.symbol.owner)) classes.defaultSetter(c)?.let { (prop, target) ->
                val value = c.arguments.last() ?: run { unsupported(c, "property write without a value"); return null }
                // the declared type of a property of a generic class mentions its type parameters: the instantiated one decides how the value is stored
                val setter = optDeclaration(c.symbol.owner)
                val subst = substitution(c, setter)
                val declared = setter.parameters.last().type
                val v = argAs(value, declared, subst)?.let { if (TypeMapper.optParam(setter.parameters.last()) && prop.backingField?.let(TypeMapper::optField) != false) intoOpt(it, declared) else it }
                    // P-419: into the `[]byte` field of a tagged class, the `[]byte` view of the ByteArray
                    ?.let { if (classes.taggedBytes.isProperty(prop)) goCalls.bytesOf(it, it.pos) else it } ?: return null
                return assignment(target, c.origin, value, v, p) { a -> classes.readsSame(a, c) }
            }
            // `defer { … }` / `go { … }` (S5-05): the Go statement that calls the lambda's body as a func literal
            when (kotlinFunction(c)) {
                "defer" -> return lambdaStatement(c, "defer", p) { call, at -> Defer(call, at) }
                "go" -> return lambdaStatement(c, "go", p) { call, at -> Go(call, at) }
                "send" -> return sendStatement(c, p)
                "select" -> return selectStatement(c, p)
            }
            when (val kind = Builtins.classify(c.symbol.owner, c.arguments.size)) {
                is CalleeKind.PropertyWrite -> {
                    val value = c.arguments.last() ?: run { unsupported(c, "property write without a value"); return null }
                    // P-259: converted to the property's type (`cached = id` of a top-level `var cached: String?` stores `rt.Ptr(id)`)
                    // P-487: the variable of a companion's property that overrides a `T?` has the property's own type
                    val prm = c.symbol.owner.parameters.last()
                    val v = exprInto(value, kind.property.backingField?.takeIf { TypeMapper.optOverride(prm) != null } ?: prm) ?: return null
                    classes.lazyCompanionWrite(kind.property, v, c)?.let { return it }
                    val n = propertyName(c, kind.property) ?: return null
                    if (TypeMapper.isPackageLateinit(kind.property)) return ExprStmt(lateinitCall(QualifiedName.expr(n), "Set", listOf(v), p), p)
                    return assignment(QualifiedName.expr(n), c.origin, value, v, p) { a -> (a as? IrCall)?.let { Builtins.classify(it.symbol.owner, it.arguments.size) } == CalleeKind.PropertyRead(kind.property) }
                }
                is CalleeKind.GoIntrinsic -> if (kind.spec.isStatement) return intrinsicStatement(c, c.symbol.owner, kind.spec, p)
                is CalleeKind.ArrayOp -> if (kind.op == "set") {
                    val args = c.arguments
                    val target = Index(expr(args[0] ?: return null) ?: return null, listOf(expr(args[1] ?: return null) ?: return null), p)
                    // an element of `Array<String?>` is the box of the value: `slots[0] = "x"` stores `rt.Ptr("x")` (P-10)
                    val elem = ((args[0]?.type as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type
                    val value = args[2] ?: return null
                    return Assign(listOf(target), "=", listOf((if (elem != null) exprAs(value, elem) else expr(value)) ?: return null), p)
                }
                else -> {}
            }
            return expr(c)?.let { discarded(it, p) }
        }

        /**
         * A Go call (or a receive) is a statement. Anything else is a value that Kotlin discarded (`x.size`, `Holder().name.length`) and that `go vet` rejects
         * as an expression statement (Q195): dropped when evaluating it can neither have an effect nor panic, else `_ = expr`.
         */
        private fun discarded(e: GoExpr, p: SourcePos?): GoStmt? {
            // P-349: the pair of a call whose value nobody reads is not made: the call alone (Go drops its results)
            if (e in pairWrappers) return discarded((e as Call).args.single(), p)
            // P-374: nor the `X?` of a call with the results `(X, bool)` (the box `rt.MakeOpt(f()).Ptr()` of the read)
            if (e in optPtrs) ((e as Call).fn as Selector).x.takeIf { it in optWrappers }?.let { return discarded((it as Call).args.single(), p) }
            // P-487: nor the value or box of an `rt.Opt` that nobody reads (`s.next()` as a statement): the call alone
            optValues[e]?.let { (o, _) -> return discarded(o, p) }
            // P-160: the non-null check of a Go result that nobody reads (`open(path)` as a statement) has nothing to protect: the call alone
            if (e is Call && e.args.size == 2 && (e.fn as? Selector)?.let { it.sel == "NonNil" && (it.x as? Ident)?.name == imports.use(Templates.RT) } == true) return discarded(e.args[0], p)
            // P-291 (X8): the `fResult` twin of a Go call whose Result nobody reads (`rows.closeResult()` as a statement) is the call with its results dropped,
            // `_ = rows.Close()`: rt.ResultErr / rt.ResultOf only wrap the results, they run nothing of their own
            droppedResults(e)?.let { (call, n) -> return Assign(List(n) { Ident("_", p) }, "=", listOf(call), p) }
            // P-291: `string(b)` (Q678) converts without an effect and cannot panic: what is left is `b`
            if (e is Conversion && (e.type as? GoType.Named)?.let { it.pkg == null && it.name == "string" } == true) return discarded(e.x, p)
            // P-403: nor the malformed-UTF-8 scan of a text nobody reads (`string(rt.ValidUTF8(b))` of a Go call's bytes): the inner expression alone
            // P-421: a template's `string(x)` (`toGoString()`, `decodeToString(from, to)`) is a call to the builtin, not a Conversion node; and the
            // `rt.Bytes(x)` view under it converts no memory: nor these, the inner expression alone
            if (e is Call && e.targs.isEmpty() && e.args.size == 1 && (e.fn as? Ident)?.name == "string") return discarded(e.args[0], p)
            if (e is Call && e.targs.isEmpty() && e.args.size == 1 && (e.fn as? Selector)?.let { (it.sel == "ValidUTF8" || it.sel == "Bytes") && (it.x as? Ident)?.name == imports.use(Templates.RT) } == true) return discarded(e.args[0], p)
            // P-776: nor the window that a `transform` does not read (`chunked(2) { 5 }`), `go vet` rejects a `slices.Clone` whose result is not used
            if (e is Call && (e.fn as? Selector)?.let { it.sel == "Clone" && (it.x as? Ident)?.name == imports.use("slices") } == true) {
                val source = e.args.singleOrNull()
                if (source != null && (GoTidy.pure(source) || source is Slice && GoTidy.pure(source.x) && listOfNotNull(source.lo, source.hi).all { GoTidy.pure(it) })) { dropped = true; return null }
            }
            val isCall = e is Call && (e.fn as? Ident)?.name !in VALUE_BUILTINS && e.fn !is TypeExpr
            // P-240: `go vet` (unusedresult) rejects a `String()` / `Error()` method call whose result is not used: `_ = b.String()`
            val stringMethod = e is Call && e.args.isEmpty() && (e.fn as? Selector)?.sel.let { it == "String" || it == "Error" }
            if ((isCall && !stringMethod) || (e is Unary && e.op == "<-")) return ExprStmt(e, p)
            if (GoTidy.pure(e)) { dropped = true; return null }
            return Assign(listOf(Ident("_", p)), "=", listOf(e), p)
        }

        /**
         * P-291: the Go call inside the `fResult` wrapper [e] (`rt.ResultErr(f.Close())`, `rt.ResultOf(f())` ...) and the number of its results, or null when [e] is
         * no such wrapper. The wrappers build the Result from the results and run nothing else, so dropping the Result is dropping the results.
         */
        private fun droppedResults(e: GoExpr): Pair<Call, Int>? {
            val c = e as? Call ?: return null
            val fn = c.fn as? Selector ?: return null
            if ((fn.x as? Ident)?.name != imports.use(Templates.RT) || c.targs.isNotEmpty()) return null
            val inner = c.args.singleOrNull() as? Call ?: return null
            val n = RESULT_WRAPPERS[fn.sel] ?: return null
            // P-341: `rt.ResultOf(rt.EOFLater(r.Read(buf)))` only filters the results as well: `_, _ = r.Read(buf)`
            val read = inner.takeIf { inner.targs.isEmpty() && (inner.fn as? Selector)?.let { it.sel == "EOFLater" && (it.x as? Ident)?.name == imports.use(Templates.RT) } == true }
            return ((read?.args?.singleOrNull() as? Call) ?: inner) to n
        }

        /** `field = v`: inside a custom accessor of a top-level property the package variable of the property, in a class the field of the receiver. */
        private fun setField(e: IrSetField): GoStmt? {
            // P-380 (ADR-0056): the store of a fixed-size table's zero value: the struct is allocated zeroed
            if (fixedZeroStore(e)) { dropped = true; return null }
            if (isInstanceField(e.symbol.owner)) {
                val target = classes.fieldTarget(e) ?: return null
                val v = exprInto(e.value, e.symbol.owner) ?: return null
                return assignment(target, e.origin, e.value, v, pos(e)) { false }
            }
            val name = packageVariable(e, e.symbol.owner) ?: return null
            // P-259: the value converted to the variable's type, as for a field of a class (`cached = id` of a `String?` variable is `cached = rt.Ptr(id)`)
            return Assign(listOf(Ident(name)), "=", listOf(exprInto(e.value, e.symbol.owner) ?: return null), pos(e))
        }

        /** A field of a class instance (a member property); the backing field of a companion object's property is a package variable (S3-03). */
        private fun isInstanceField(f: org.jetbrains.kotlin.ir.declarations.IrField): Boolean = (f.parent as? IrClass)?.let { !it.isCompanion } == true

        private fun packageVariable(e: IrElement, f: org.jetbrains.kotlin.ir.declarations.IrField): String? {
            if (f.parent !is IrFile && (f.parent as? IrClass)?.isCompanion != true) { unsupported(e, "field access of ${f.name} outside of its class"); return null }
            val property = f.correspondingPropertySymbol?.owner ?: run { unsupported(e, "field ${f.name} without a property"); return null }
            // the field of a lazy companion's property is its unexported variable, the exported name is the accessor (P-09, Q92)
            (f.parent as? IrClass)?.takeIf { it.isCompanion && names.lazyCompanion(it) && !property.isConst && !property.isDelegated }?.let { return names.companionValue(property)?.let { v -> ident(e, v) } ?: run { unsupported(e, "property ${property.name} has no Go variable"); null } }
            return propertyName(e, property)
        }

        /**
         * P-832: no Go statement of [out] after the one that declares [name] has the name. So it is with the list of `val u = xs.mapNotNull { null }` or `xs.map { error("m") }`
         * that nothing reads: no element is ever added, and it is the `append` that uses such a list for Go otherwise.
         */
        private fun declaredOnly(name: String, out: List<GoStmt>): Boolean {
            val at = out.indexOfLast { (it is Assign && it.op == ":=" && it.lhs.any { l -> (l as? Ident)?.name == name }) || (it is VarStmt && it.name == name) }
            if (at < 0) return false
            var named = false
            for (s in out.subList(at + 1, out.size)) GoTidy.names(s, onName = { if (it == name) named = true })
            return !named
        }

        private fun propertyName(e: IrElement, p: IrProperty): String? =
            names.property(p)?.let { ident(e, it) } ?: run { unsupported(e, "property ${p.name} has no Go name"); null }

        private fun variable(v: IrVariable, out: MutableList<GoStmt>) {
            if (v.origin == IrDeclarationOrigin.FOR_LOOP_VARIABLE) { inductionVar = v; return } // printed by the loop's header
            if (v.symbol in tryCopies) return // P-248: the `try` above declared it (`n, err := f()`)
            if (v.origin == IrDeclarationOrigin.FOR_LOOP_ITERATOR) { userIterator(v, out); return } // `for x in obj` over a user class (S3-11)
            // `val (a, b) = <inlined call>` copies the temporary that holds the call's result into the `<destruct>` temporary: the second one is the first (S2-08)
            val source = (v.initializer as? IrGetValue)?.symbol?.owner as? IrVariable
            if (v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && !v.isVar && source != null && source.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && optLocal(source) == optLocal(v) &&
                sameLocalType(source, v, lists)) {
                loopIterators[v.symbol] = local(source, source) ?: return
                aliasOwnType(v, source)
                return
            }
            // P-138: `val titles = xs.filter { }.map { }` copies the hoisted local `titles` of the chain (ExpressionToStatementLowering): the same Go variable, nothing to declare
            if (v.origin == IrDeclarationOrigin.DEFINED && !v.isVar && source != null && source.origin == IrDeclarationOrigin.DEFINED && source.name == v.name && source !== v && optLocal(source) == optLocal(v) &&
                isOneLocal(source, v, lists)) {
                val same = local(source, source) ?: return
                loopIterators[v.symbol] = same
                aliasOwnType(v, source)
                if (v.symbol !in reads && declaredOnly(same, out)) out += Assign(listOf(Ident("_")), "=", listOf(Ident(same)), pos(v))
                return
            }
            val name = local(v, v) ?: return
            // P-380 (ADR-0056): the temporary of a fixed-size table's initialiser is the zero array, `var _t1 [256]bool`; a compiler temporary that only
            // indexes a table points to it, `_t1 := &p.trig` (`_t1[i]` and `len(_t1)` as on the array, no copy)
            if (fixed.declared(v) != null) { out += VarStmt(name, declType(v, v) ?: return, null, pos(v)); return }
            if (fixed.alias(v) != null) { out += Assign(listOf(Ident(name)), ":=", listOf(Unary("&", expr(v.initializer ?: return) ?: return, pos(v))), pos(v)); return }
            // P-304: a local that holds a func value that Go made and goes only back to Go: Go's value itself, `opt := optlib.WithHost("h1")`
            goFuncLocals[v.symbol]?.let { producer ->
                out += Assign(listOf(Ident(name)), ":=", listOf(goCalls.goFuncValue(producer) ?: return), pos(v))
                return
            }
            // a local `lateinit var` is the holder `rt.Lateinit[T]` (P-21, Q193)
            if (v.isLateinit) {
                out += VarStmt(name, lateinitType(goType(v, v.type) ?: return), null, pos(v))
                return
            }
            // P-244: `val v = m[k]` read only by null tests and smart casts: `v, ok := m[k]`
            splitLookups[v.symbol]?.let { split ->
                // P-374: `b, ok := f()` of a function with the results `(X, bool)`, both always named (`b, _ := f()`)
                val results = optResultsCall(v, v.initializer)
                val index = results?.let { rawPairCall(it) ?: return } ?: presenceIndex(v.initializer as IrCall) ?: return
                val p = pos(v)
                val lhs = listOf(Ident(split.value?.let { name } ?: "_", p)) + (split.flag?.let { Ident(it, p) } ?: results?.let { Ident("_", p) }).let(::listOfNotNull)
                out += Assign(lhs, ":=", listOf(index), p)
                return
            }
            // `val has = m.containsKey(k)`: `_, has := m[k]`; `val x = m.getOrDefault(k, d)` of a stable `d`: `x, ok := m[k]` and `if !ok { x = d }`, no `rt` (Q67)
            if (lookupVariable(v, name, out)) return
            // P-289: `var v = zeroValue<T>()` is Go's `var v T` (a Go struct and any other initializer go the general way, which reports a rejected type)
            ZeroValues.call(v.initializer)?.let { z ->
                val t = z.typeArguments.singleOrNull()
                if (t != null && ZeroValues.classify(t) == ZeroValues.Zero.Declared && TypeMapper.map(v.type) == TypeMapper.map(t)) {
                    out += VarStmt(name, goType(v, v.type) ?: return, null, pos(v))
                    return
                }
            }
            val private = lists.isPrivate(v.symbol)
            val type = (if (private) (TypeMapper.map(v.type) as? GoType.Pointer)?.elem else null) ?: declType(v, v) ?: return
            // P-348: `var cur: Segment? = null` is the zero `rt.Opt[Segment]`
            val zeroOpt = optLocal(v) && v.initializer.let { it is IrConst && it.value == null }
            val init = v.initializer?.takeIf { !zeroOpt }?.let { (if (private) listValue(it) else exprInto(it, v)) ?: return }
            val p = pos(v)
            // P-362 (Q862): a temporary of an inlined argument whose only read a folded type test took (`x is T` decided by the static types) has no Go local:
            // its initializer is evaluated for its effects (a call as a statement, a pure value dropped), once, as Kotlin does
            // P-666: so has one that nothing reads any more (`f() ?: "a"` as a statement, whose `if` had no effect)
            if (!private && v.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && v.symbol !in reads && v.symbol !in switchedValues && init != null) {
                // a pure initializer goes with its reads: the locals it reads need the `_ = x` that a dropped statement gets (P-328)
                discarded(init, p)?.let { out += it } ?: v.initializer?.let { lostReads(it, out) }
                return
            }
            // P-328 (MK-05): a local that shadows a parameter in the function's outermost Go block (`var n = n`) and may be the parameter's variable (GoNaming.shadowedParameter)
            // is the parameter from here on: `n = n * 2`, nothing for the copy itself; with another Go type it is a variable of its own name (`n_1 := ...`)
            names.shadowedParameter(v)?.let { prm ->
                val prmName = local(prm, prm) ?: return
                if (init != null && !private && !lists.isPrivate(prm.symbol) && declType(prm, prm) == type) {
                    loopIterators[v.symbol] = prmName
                    if ((init as? Ident)?.name != prmName) out += Assign(listOf(Ident(prmName, p)), "=", listOf(init), p)
                    return
                }
            }
            // P-369: `val t = x as? T` (rt.AsOrNil[T] of a class or interface) is the type assertion of the site, `t, _ := x.(T)`: Go keeps a cache per assertion site,
            // which the dictionary of a generic helper cannot have
            if (init is Call && !private && !zeroOpt && siteAssertable(v.initializer) && init.args.size == 1 && init.targs.size == 1 && init.targs[0] == type && (init.fn as? Selector)?.sel == "AsOrNil" &&
                ((init.fn as Selector).x as? Ident)?.name == imports.use(Templates.RT) && init.targs[0] != GoType.Any()) {
                // P-392: an operand that is no Go interface (`(3 as Any) as? Circle`) is asserted as `any(3)` ([assertOperand])
                val operand = assertOperand((v.initializer as IrTypeOperatorCall).argument, init.args[0])
                out += Assign(listOf(Ident(name, p), Ident("_", p)), ":=", listOf(TypeAssert(operand, type, p)), p)
                return
            }
            // P-377: `val b = x is I`, `val i = x as I`, `val i = x as? I` of an interface `I` (also the temporaries of ExpressionToStatementLowering.hoistSites)
            // declare the variable by the assertion of the site, which Go caches: `_, b := x.(I)`, `i, ok := x.(I)` and `if !ok { rt.CastFail(x, "I") }`
            val test = v.initializer as? IrTypeOperatorCall
            if (init != null && !private && !zeroOpt && test != null && siteCandidate(test) && siteDeclaration(test, init, name, type, p, out)) {
                return
            }
            // `x := init` keeps the Kotlin type when Go types the initializer the same way: a typed operand, or a constant of a default type
            // P-765: `c := rt.ComparatorFunc[int](...)` stays short and is remembered ([ownTyped]); a `var` is declared at its type, a later `c = ByName()` is another Go type
            val own = init != null && !private && v.initializer?.let { hasOwnGoType(it, init, v.type) } == true
            val natural = init != null && !needsDeclaredType(v.type, v.isVar, v.initializer?.let(::goValueType)) && !(own && v.isVar && init !is FuncLit) && (TypeMapper.fqName(v.type) in TypeMapper.CONST_DEFAULTS || GoTyping.isTyped(init))
            out += when {
                init == null -> VarStmt(name, type, null, p)
                natural -> { if (own) ownTyped += v.symbol; Assign(listOf(Ident(name)), ":=", listOf(init), p) }
                else -> VarStmt(name, type, init, p)
            }
        }

        /**
         * P-392 (Q925): the Kotlin type whose Go type the Go of the initializer [e] has, for [needsDeclaredType]: through an upcast to `Any` that is the value itself
         * ([anyUpcastValue]) the type of the value, so `val k = n as Any` of an `Int` is `var k any = n`, not the `int` of `k := n` (on which `k as? Circle` cannot assert).
         */
        private fun goValueType(e: IrExpression): IrType = (goUpcastValue(e) ?: anyUpcastValue(e) ?: (e as? IrTypeOperatorCall)?.takeIf { it in staticUpcasts }?.argument ?: e).type

        /** P-765: the locals declared by a value with a Go type of its own ([hasOwnGoType]): `c := rt.ComparatorFunc[int](...)`, `it := NewUp(2)`. Lookups only. */
        private val ownTyped = HashSet<org.jetbrains.kotlin.ir.symbols.IrValueSymbol>()

        /**
         * P-765: true when the Go value [g] of [e], which goes where the Kotlin type [declared] is expected, has another Go type than [declared]: Go accepts it there, but infers its
         * own type from it (`NewKey(c)` is a `*Key[rt.ComparatorFunc[int]]`, no `*Key[rt.Comparator[int]]`; `c := ...`).
         * - [declared] is an interface in Go ([TypeMapper.isGoInterface]) and the value a class of the program or of rt, another interface (`rt.IllegalStateException` as an
         *   `rt.Exception`), a func type (`rt.ComparatorFunc[int]`, `checkFunc`), the view `rt.SliceIterable[int](xs)`, not one that a call of rt made the interface;
         * - a `func` literal where the type has a name (`iter.Seq[int]`), a `chan int` for a `<-chan int`;
         * - P-767: a list of entries where a `Collection` of them is an `rt.EntrySet`, an entry set where a `List` is declared;
         * - a read of a local in [ownTyped] or of a property in [ownTypeProperty].
         */
        override fun hasOwnGoType(e: IrExpression, g: GoExpr, declared: IrType): Boolean {
            if (g is Paren) return hasOwnGoType(e, g.x, declared)
            if (TypeMapper.isTypeParam(declared) || TypeMapper.isBoxed(declared) || !GoTyping.isTyped(g)) return false
            val go = TypeMapper.map(declared) ?: return false
            if (g is FuncLit) return go !is GoType.Func
            val read = plainValue(e)
            if (g is Ident && (read as? IrGetValue)?.symbol in ownTyped) return true
            if ((g is Ident || g is Selector) && variableRead(read)?.let { ownTypeProperty(it) } == true) return true
            val own = goValueType(e)
            if (go is GoType.Chan) return (TypeMapper.map(own) as? GoType.Chan)?.let { it.dir != go.dir } == true
            if (TypeMapper.isSliceType(go)) return TypeMapper.isEntrySetType(go) != (TypeMapper.isEntrySetType(TypeMapper.map(own)) && (g as? Call)?.targs.isNullOrEmpty())
            if (!TypeMapper.isGoInterface(declared)) return false
            if (TypeMapper.isIterable(declared) && TypeMapper.isEntrySetType(TypeMapper.map(own))) return true // P-767: `rt.Entries(m)` has the method `Iterator` itself
            if (g is Conversion) return g.type != go && !(TypeMapper.isGoAny(declared) && g.type is GoType.Any)
            val rtCall = ((g as? Call)?.fn as? Selector)?.takeIf { (it.x as? Ident)?.name == imports.use(Templates.RT) }?.sel
            if (rtCall == "SliceIterable") return true
            if (TypeMapper.isIterable(declared) && rtCall != null) return false // `rt.PtrIterable`, `rt.SetIterable`, `rt.WidenIterable`: the interface
            if (TypeMapper.isGoAny(declared) && convertsToGoAny(own) || typeParamToIface(own, declared) || nilRefToIface(own, declared) || boxToIface(own, declared)) return false
            return TypeMapper.map(own) != go
        }

        /** The property whose package variable [e] reads (top level, or of a companion that is not lazy), or null. */
        private fun variableRead(e: IrExpression): IrProperty? {
            val p = (e as? IrGetField)?.symbol?.owner?.correspondingPropertySymbol?.owner
                ?: (e as? IrCall)?.symbol?.owner?.takeIf { it.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && it.correspondingPropertySymbol?.owner?.getter === it }?.correspondingPropertySymbol?.owner
            return p?.takeIf { !it.isLateinit && !it.isDelegated && (it.parent as? IrClass)?.isCompanion != false }
        }

        /**
         * P-765: true when the package variable of [p] may have the Go type of its value, not that of its Kotlin type (`var ById = rt.ComparatorFunc[int](...)`): told from the
         * declaration alone, its file may be generated later or be a library's, whose header has no value (true then). A type argument too many is right as well, a missing one is
         * not: [backingVariable] writes the type of a variable that this says false for.
         */
        private fun ownTypeProperty(p: IrProperty, seen: MutableSet<IrProperty> = HashSet()): Boolean {
            if (!seen.add(p) || starts.setsInInit(p)) return false
            val type = p.backingField?.type ?: p.getter?.returnType ?: return false
            if (TypeMapper.isTypeParam(type)) return false
            if (TypeMapper.isSequence(type)) return true
            if (p.isVar) return false
            if (!TypeMapper.isGoInterface(type) && !TypeMapper.isChan(type)) return false
            val value = plainValue(p.backingField?.initializer?.expression ?: return HeaderDeclarations.inHeader(p))
            if (value is IrTypeOperatorCall && value.operator == IrTypeOperator.SAM_CONVERSION) return true
            variableRead(value)?.takeIf { TypeMapper.map(value.type) == TypeMapper.map(type) }?.let { return ownTypeProperty(it, seen) }
            // P-217: an interface of the program, an `Any`: the type is written
            if (needsDeclaredType(type, false, goValueType(value))) return false
            return TypeMapper.map(goValueType(value)) != TypeMapper.map(type)
        }

        /** The local [v] that is the Go variable of [source] has the Go type of that one ([ownTyped]). */
        private fun aliasOwnType(v: IrVariable, source: IrVariable) {
            if (source.symbol in ownTyped) ownTyped += v.symbol
        }

        /** [e] without implicit casts and the blocks around its value (what the inliner leaves of `run { c }`). */
        private fun plainValue(e: IrExpression): IrExpression {
            var x = uncast(e)
            while (x is IrContainerExpression) x = uncast(x.statements.lastOrNull() as? IrExpression ?: return x)
            return x
        }

        /**
         * Whether a variable of the Kotlin type [declared] (a local or a top-level property, [isVar] for a `var`) with an initializer of the Kotlin type [initType] is declared at
         * its own Go type although Go types the initializer: `x := init` / `var X = init` would give the variable the Go type of the initializer.
         * - an interface that the initializer's class only implements: `var g Greeter = b` (a later `g = other`, a type assertion `g.(*B)` need the interface);
         * - P-211: a `var v: Iterable<Shape> = listOf(...)` is an `rt.Iterable[Shape]`, not the `rt.SliceIterable` of its first value: a later `v = bag` assigns another one
         *   (P-213: the same for a `var v: Iterator<Shape> = ListIt(...)`, a later `v = SqIt(3)` is the view `rt.WidenIterator`); a `val` keeps the short form;
         * - an `Any` / `Any?` / `Comparable<*>` (Go's `any`) whose initializer has another Go type: `val any: Any = B(1)` is `var any_ any = NewB(1)`, `var n: Any = count`
         *   is `var n any = count` (P-217 for a top-level property, P-227 for a local), so that `any is B` / `n is String` is a type assertion on an interface and a later
         *   `n = "t"` compiles; an initializer that Go types as `any` already keeps the short form, also after its conversion ([convertsToGoAny]: `c := rt.AnyOrNil(n)`).
         * P-217: the same rule for a top-level property (`var Kept rt.Iterable[int] = ...`) as for a local.
         */
        private fun needsDeclaredType(declared: IrType, isVar: Boolean, initType: IrType?): Boolean {
            if (initType == null) return false
            val upcast = TypeMapper.isInterface(declared) && TypeMapper.classOf(initType) != TypeMapper.classOf(declared) ||
                isVar && (TypeMapper.isIterable(declared) || TypeMapper.isIterator(declared)) && TypeMapper.map(initType) != TypeMapper.map(declared)
            val toAny = TypeMapper.isAny(declared) && !TypeMapper.isAny(initType) && (TypeMapper.userClass(initType) != null || TypeMapper.isException(initType))
            val toGoAny = TypeMapper.isGoAny(declared) && TypeMapper.map(initType) != TypeMapper.map(declared) && !convertsToGoAny(initType)
            return upcast || toAny || toGoAny
        }

        /**
         * P-377: [g], the Go of a [InterfaceSites.candidate], when it is the inlined rt helper of an interface: `rt.Is[I](x)` / `!rt.Is[I](x)` / `rt.As[I](x, "I")` /
         * `rt.AsOrNil[I](x)`. The operand [RtAssertion.x] is the Go value that the helper asserts on; [RtAssertion.to] the text of a failed `as`. Null for any other Go
         * (a folded test, a smart cast, a `View` helper), which stays as it is.
         */
        private fun rtAssertion(g: GoExpr): RtAssertion? {
            val not = (g as? Unary)?.takeIf { it.op == "!" }
            val negated = not != null
            val call = (not?.x ?: g) as? Call ?: return null
            val fn = call.fn as? Selector ?: return null
            if ((fn.x as? Ident)?.name != imports.use(Templates.RT) || call.targs.size != 1 || call.targs[0] == GoType.Any()) return null
            return when {
                fn.sel == "Is" && call.args.size == 1 -> RtAssertion(RtAssertion.Kind.IS, negated, call.args[0], call.targs[0], null)
                negated -> null
                fn.sel == "AsOrNil" && call.args.size == 1 -> RtAssertion(RtAssertion.Kind.AS_OR_NIL, false, call.args[0], call.targs[0], null)
                fn.sel == "As" && call.args.size == 2 -> RtAssertion(RtAssertion.Kind.AS, false, call.args[0], call.targs[0], call.args[1])
                else -> null
            }
        }

        /**
         * P-377: the declaration of the variable [name] of the Go type [type] whose initializer is the candidate [e] ([InterfaceSites]) generated as [g], by the
         * assertion of the site: `_, b := x.(I)` (`_, _t1 := x.(I)` and `b := !_t1` for `!is`), `i, _ := x.(I)`, and for `as` `i, _t1 := x.(I)` followed by
         * `if !_t1 { rt.CastFail(x, "I") }`, the exception of `rt.As`; an operand that Go cannot read twice without effect is in a temporary first. False when
         * [g] is no rt helper of an interface or the variable has another Go type: nothing was written.
         */
        private fun siteDeclaration(e: IrTypeOperatorCall, g: GoExpr, name: String, type: GoType, p: SourcePos?, out: MutableList<GoStmt>): Boolean {
            val a = rtAssertion(g)?.let { RtAssertion(it.kind, it.negated, assertOperand(e.argument, it.x), it.target, it.to) } ?: return false
            if (a.negated != (e.operator == IrTypeOperator.NOT_INSTANCEOF)) return false
            when (a.kind) {
                RtAssertion.Kind.IS -> {
                    if (type != BOOL) return false
                    if (!a.negated) { out += Assign(listOf(Ident("_", p), Ident(name, p)), ":=", listOf(TypeAssert(a.x, a.target, p)), p); return true }
                    val ok = freshTemp()
                    out += Assign(listOf(Ident("_", p), Ident(ok, p)), ":=", listOf(TypeAssert(a.x, a.target, p)), p)
                    out += Assign(listOf(Ident(name, p)), ":=", listOf(Unary("!", Ident(ok, p), p)), p)
                }
                RtAssertion.Kind.AS_OR_NIL -> {
                    if (type != a.target) return false
                    out += Assign(listOf(Ident(name, p), Ident("_", p)), ":=", listOf(TypeAssert(a.x, a.target, p)), p)
                }
                RtAssertion.Kind.AS -> {
                    if (type != a.target) return false
                    var x = a.x
                    // P-813: `val s = s as I`: the exception is about the outer `s`, which the declaration hides
                    if (!rereadable(x) || generateSequence(x) { (it as? Selector)?.x }.last().let { it is Ident && it.name == name }) {
                        val tmp = freshTemp()
                        out += Assign(listOf(Ident(tmp, p)), ":=", listOf(x), p)
                        x = Ident(tmp, p)
                    }
                    val ok = freshTemp()
                    out += Assign(listOf(Ident(name, p), Ident(ok, p)), ":=", listOf(TypeAssert(x, a.target, p)), p)
                    val fail = Call(Selector(Ident(imports.use(Templates.RT), p), "CastFail", p), listOf(x, a.to!!), pos = p)
                    out += If(cond = Unary("!", Ident(ok, p), p), then = Block(listOf(ExprStmt(fail, p)), p), pos = p)
                }
            }
            return true
        }

        /** P-377: a Go value that reads the same twice in a row without an effect: a name, or a field of one (`h.Any`, `p.Last`). */
        private fun rereadable(x: GoExpr): Boolean = x is Ident || (x is Selector && rereadable(x.x))

        /**
         * P-369: true when [e] is `x as? T` whose operand is an `Any` or an interface of the program that the class or interface `T` of the program implements, so that Go
         * accepts the assertion `x.(T)` on the operand itself (it rejects one that cannot succeed, and one on a value that is not an interface).
         */
        private fun siteAssertable(e: IrExpression?): Boolean {
            val c = e as? IrTypeOperatorCall ?: return false
            if (c.operator != IrTypeOperator.SAFE_CAST) return false
            val operand = c.argument.type
            val target = TypeMapper.userClass(c.typeOperand.makeNotNull()) ?: return false
            if (TypeMapper.isGoAny(operand) && TypeMapper.isAny(operand.makeNotNull())) return true
            val from = TypeMapper.userClass(operand.makeNotNull()) ?: return false
            return TypeMapper.isInterface(operand) && isSubclass(target, from) && !fixesArgument(operand, c.typeOperand)
        }

        /**
         * Whether [exprAs] converts a value of the Kotlin type [t] that goes to Go's `any` by a call that Go already types `any`: a box `Int?` (`rt.AnyOrNil`), a value of
         * a type parameter that may be a box or a typed nil (`rt.Erase`, also an `rt.Opt`), a nullable class reference or collection pointer (`rt.IfaceOrNil[any]`), a
         * nullable list, array, map or set (`rt.SliceOrNil`, `rt.MapOrNil`, P-343).
         */
        private fun convertsToGoAny(t: IrType): Boolean =
            TypeMapper.isBoxed(t) || TypeMapper.isOpt(t) || erasesOperand(t) || t.isMarkedNullable() && TypeMapper.map(t) is GoType.Pointer || nilCollectionAny(t) != null || isTypedNil(t)

        /** True when [e] reads a local whose Go name is [name]. */
        private fun readsName(e: IrExpression, name: String): Boolean {
            var found = false
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitGetValue(expression: IrGetValue) { if ((loopIterators[expression.symbol] ?: names.local(expression.symbol.owner)) == name) found = true }
            }, null)
            return found
        }

        /** The statements of [v] when its initializer is a presence test or a `getOrDefault` that has a statement form (Q67); false when it has none. */
        private fun lookupVariable(v: IrVariable, name: String, out: MutableList<GoStmt>): Boolean {
            val init = v.initializer ?: return false
            val p = pos(v)
            // the variable keeps the type of the lookup: Boolean for a test, the type of the value for getOrDefault (a wider declared type needs the general form)
            if (TypeMapper.map(v.type) != TypeMapper.map(init.type)) return false
            presenceCall(init)?.let { test ->
                val index = presenceIndex(test) ?: return true
                out += Assign(listOf(Ident("_", p), Ident(name, p)), ":=", listOf(index), p)
                return true
            }
            val c = init as? IrCall ?: return false
            if (c.symbol.owner.name.asString() != "getOrDefault" || c.arguments.size != 3 || (c.symbol.owner.parent as? IrClass)?.kotlinFqName?.asString()?.startsWith("kotlin.collections.") != true) return false
            val (m, key, default) = Triple(c.arguments[0] ?: return false, c.arguments[1] ?: return false, c.arguments[2] ?: return false)
            if (!isMapOrSet(m.type) || !stableOperand(default) || TypeMapper.isOpt(init.type) || TypeMapper.isBoxed(init.type) || TypeMapper.isMutableList(init.type)) return false
            // P-813: `val k = m.getOrDefault(x, k)`: the default is read after the declaration, which hides it
            if (readsName(default, name)) return false
            val mapExpr = expr(m) ?: return true
            val k = expr(key)?.let { k -> keyedCollection(m.type)?.let { asKey(k, p, it) } ?: k } ?: return true
            val d = exprAs(default, init.type) ?: return true
            val flag = Ident(freeName("ok"), p)
            out += Assign(listOf(Ident(name, p), flag), ":=", listOf(Index(mapExpr, listOf(k), p)), p)
            out += If(cond = Unary("!", flag, p), then = Block(listOf(Assign(listOf(Ident(name, p)), "=", listOf(d), p)), p), pos = p)
            return true
        }

        /**
         * `return`, also `return@label` of a lambda: the target is the function whose Go body is being generated, so it is a
         * plain Go `return`. A non-local return from an inline lambda is inside the function it returns from after inlining (S2-01).
         * Inside a `try` closure (S4-02) the value goes into the result temporary of the `try`, a flag says "return", and the closure returns;
         * the code after the closure returns for real ([tryStatement]).
         */
        private fun ret(r: IrReturn, out: MutableList<GoStmt>) {
            val v = r.value
            val target = r.returnTargetSymbol.owner as? IrFunction
            // `return@onReceive`: ends the case, which is `break` of the (labelled) Go `select` (P-31)
            caseTargets[target]?.let { select -> selectExit(r, select, out); return }
            if (target == null || target !== currentFn) {
                unsupported(r, "return from an enclosing function inside a lambda (an inline lambda is inlined; this one is not)")
                out += Return(emptyList(), pos(r))
                return
            }
            if (target is IrConstructor) {
                constructorReturn(r, out)
                return
            }
            if (tailJump(v, out)) return
            // P-113: the member that is the Go method with several results returns them as they are
            if (target is IrSimpleFunction && GoImplements.stubMethod(target)?.let { GoImplements.directMulti(target, it) } == true) { multiReturn(r, target, out); return }
            returnOf(target, v, r, out)
        }

        /** The `return` of [v] from [target] (the function being generated) at the place of [at]. */
        private fun returnOf(target: IrFunction, v: IrExpression, at: IrElement, out: MutableList<GoStmt>) {
            // P-349: the function has the Go results of a pair's components
            if (target is IrSimpleFunction) PairResults.of(target)?.let { pairReturn(target, it, v, at, out); return }
            // P-374: the function has the results `(X, bool)` of an `X?`
            if (OptResults.of(target)) { optReturn(target, v, at, out); return }
            // `return f()` of a function that returns Unit: the call still runs (as a statement), then a bare `return`
            if (hasNoResult(target) && !v.isUnitValue()) statement(v, out)
            // `fun fail(): Nothing = throw ...`: the statement ends the function, a `return` after it would be dead code
            if (TypeMapper.isNothing(target.returnType) && cannotComplete(v)) return
            // P-294: `return Unit` of a function with a result (`fun f(): Any = run { }`, a `Unit` local read) returns the value `struct{}{}`
            val value = if (hasNoResult(target)) null else inferredReference(v, (target as? IrSimpleFunction)?.returnType?.takeIf { TypeMapper.optOverride(target) == null }) ?: exprInto(v, target) ?: return
            // P-806: the hash of a data class or value class is Kotlin's 32-bit number
            if (value != null && isGeneratedMember(target, "hashCode") && HashWidth.isWide(v)) {
                val p = pos(at)
                returnValue(at, Conversion(GoType.Named(null, "int"), Conversion(GoType.Named(null, "int32"), value, p), p), out)
                return
            }
            // P-314: a lambda in the signature of a Go func type `(T, error)` returns the value and a nil error (it has no `try`, so no closure is between: GoCalls.directLambda)
            if (value != null && target in goThrownResults) { out += Return(listOf(value, Ident("nil", pos(at))), pos(at)); return }
            // P-287: a lambda in the signature of a Go func type returns the Go `error` of its `GoError?`
            returnValue(at, if (value != null && target in goErrorResults) goErrorOf(value) else value, out)
        }

        /**
         * P-113: `return Pair(a, b)` of a [GoImplements.directMulti] member is `return a, b`; any other `Pair`-valued expression is unpacked through a temporary
         * (`_t1 := f(); return _t1.First, _t1.Second`).
         */
        private fun multiReturn(r: IrReturn, target: IrSimpleFunction, out: MutableList<GoStmt>) {
            val p = pos(r)
            val types = (target.returnType as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: run { unsupported(r, "a Pair result with a projection"); return } } ?: return
            var v = r.value
            while (v is IrTypeOperatorCall && v.operator == IrTypeOperator.IMPLICIT_CAST) v = v.argument
            // `a to b` is `Pair(a, b)`
            val args = ((v as? IrConstructorCall)?.takeIf { it.type.classFqName?.asString().let { n -> n == "kotlin.Pair" || n == "kotlin.Triple" } && it.arguments.size == types.size }
                ?: (v as? IrCall)?.takeIf { types.size == 2 && it.arguments.size == 2 && it.symbol.owner.kotlinFqName.asString() == "kotlin.to" })?.arguments
            if (args != null && args.all { it != null }) {
                val values = args.mapIndexed { i, a -> exprAs(a!!, types[i]) ?: return }
                out += Return(values, p)
                return
            }
            val value = exprAs(r.value, target.returnType) ?: return
            // a variable that holds the pair already (the result temporary of an `if`) is unpacked as it is
            val tmp = (value as? Ident)?.name ?: freshTemp().also { out += Assign(listOf(Ident(it, p)), ":=", listOf(value), p) }
            out += Return(types.indices.map { Selector(Ident(tmp, p), listOf("First", "Second", "Third")[it], p) }, p)
        }

        /**
         * P-349: `return v` of [target], a function with pair results ([PairResults]) of the form [shape]. Outside of a `try` closure: `return Pair(a, b)` / `a to b` /
         * `Triple(...)` is `return a, b` (`return a, b, true` with the `ok` flag), `return null` the null form (`return nil, 0` with the niche, `return 0, "", false`
         * with the flag), and `return g()` of a function with the same Go results `return g()`. Anything else, and every return inside a `try` closure (whose
         * result temporary holds the pair), is the pair, which [returnValue] unpacks ([pairUnpack]).
         */
        private fun pairReturn(target: IrSimpleFunction, shape: PairResults.Shape, v: IrExpression, at: IrElement, out: MutableList<GoStmt>) {
            val p = pos(at)
            val types = PairResults.componentTypes(target) ?: run { unsupported(at, "the Pair / Triple result of ${target.name}: the types of its components are not known"); return }
            var e = v
            while (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST) e = e.argument
            if (tryFrames.isEmpty()) {
                tupleLiteralArguments(e, shape.arity)?.let { args ->
                    val values = args.mapIndexed { i, a -> exprAs(a, types[i]) ?: return }
                    out += Return(values + listOfNotNull(if (shape.ok) Ident("true", p) else null), p)
                    return
                }
                if (e is IrConst && e.value == null) { out += Return(pairNullResults(at, shape, types) ?: return, p); return }
                if (e is IrCall && samePairResults(e, target, shape, types)) { out += Return(listOf(rawPairCall(e) ?: return), p); return }
            }
            val value = exprInto(v, target) ?: return
            // outside of a `try` closure the pair is unpacked here, where its own type tells whether it can be null
            if (tryFrames.isEmpty()) pairUnpack(target, shape, value, at, out, nullable = v.type.isMarkedNullable()) else returnValue(at, value, out)
        }

        /**
         * P-374: `return v` of [target], a function with the results `(X, bool)` ([OptResults]). Outside of a `try` closure: `return null` is `return X{}, false`, a
         * value of the non-null `X` `return v, true`, `return g()` of a function with the same results `return g()`. Anything else, and every return inside a `try`
         * closure (whose result temporary holds the `rt.Opt[X]`), is the Opt, which [returnValue] unpacks ([optUnpack]).
         */
        private fun optReturn(target: IrFunction, v: IrExpression, at: IrElement, out: MutableList<GoStmt>) {
            val p = pos(at)
            var e = v
            while (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST) e = e.argument
            if (tryFrames.isEmpty()) {
                val valueType = target.returnType.makeNotNull()
                if (e is IrConst && e.value == null) { out += Return(listOf(CompositeLit(goType(at, valueType) ?: return, pos = p), Ident("false", p)), p); return }
                if (e is IrCall && sameOptResults(e, target)) { out += Return(listOf(rawPairCall(e) ?: return), p); return }
                // `return error("..")`, `return TODO()`: the statement ends the function
                if (v.type.isNothing()) { statement(v, out); return }
                if (!v.type.isMarkedNullable()) { out += Return(listOf(exprAs(v, valueType) ?: return, Ident("true", p)), p); return }
            }
            val value = exprInto(v, target) ?: return
            if (tryFrames.isEmpty()) optUnpack(value, at, out) else returnValue(at, value, out)
        }

        /** P-374: true when the call [c] has the Go results `(X, bool)` that [target] returns: `return g()` passes them on. */
        private fun sameOptResults(c: IrCall, target: IrFunction): Boolean {
            val callee = c.symbol.owner
            if (goCalls.handles(callee) || !OptResults.of(callee)) return false
            return TypeMapper.map(c.type.makeNotNull()).let { it != null && it == TypeMapper.map(target.returnType.makeNotNull()) }
        }

        /** P-374: `return o.Values()` of the `rt.Opt[X]` [value] that a function with the results `(X, bool)` returns. */
        private fun optUnpack(value: GoExpr, at: IrElement, out: MutableList<GoStmt>) {
            val p = pos(at)
            // the Opt of a call with these results (`rt.MakeOpt(g())`, a `T?` read where `T = X`): the call's results themselves
            val o = (value as? Call)?.takeIf { it in optWrappers }?.args?.single()
            // the Opt of a local that holds the results `b, ok`: `return b, ok`
            (value as? Call)?.takeIf { it in splitOptReads }?.let { out += Return(it.args, p); return }
            out += Return(listOf(o ?: Call(Selector(value, "Values", p), pos = p)), p)
        }

        /** P-349: the arguments of `Pair(a, b)`, `a to b` or `Triple(a, b, c)` of [arity] components, or null for any other expression. */
        private fun tupleLiteralArguments(e: IrExpression, arity: Int): List<IrExpression>? {
            if (!TypeMapper.isTuple(e.type)) return null
            val args = when {
                e is IrConstructorCall -> e.arguments.toList()
                e is IrCall && e.symbol.owner.kotlinFqName.asString() == "kotlin.to" -> e.arguments.toList()
                else -> return null
            }
            if (args.size != arity || args.any { it == null }) return null
            return args.map { it!! }
        }

        /**
         * P-349: true when the call [c] has the Go results that [target] returns ([types], of the form [shape]): `return g()` passes them on. A call of a non-null
         * result passes on as the values of a niche form (its niche is never nil); the `ok` forms and the niches must be the same.
         */
        private fun samePairResults(c: IrCall, target: IrSimpleFunction, shape: PairResults.Shape, types: List<IrType>): Boolean {
            val callee = c.symbol.owner
            if (goCalls.handles(callee)) return false
            val cs = PairResults.of(callee) ?: return false
            if (cs.arity != shape.arity || cs.ok != shape.ok || (cs.nullable && !shape.nullable) || (cs.nullable && !cs.ok && cs.niche != shape.niche)) return false
            val callTypes = (c.type as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return false } ?: return false
            val mine = pairGoTypesOrNull(types) ?: return false
            return pairGoTypesOrNull(callTypes) == mine
        }

        /** [pairGoTypes] without diagnostics or imports, for a comparison ([TypeMapper.typeArgument] reports nothing). */
        private fun pairGoTypesOrNull(types: List<IrType>): List<GoType>? = types.map { TypeMapper.typeArgument(it) ?: return null }

        /**
         * P-349: the Go results of the null of a nullable pair result of the form [shape] with the component types [types]: the niche `nil` and the zero values of the
         * others, or every zero value and `false` for the `ok` flag.
         */
        private fun pairNullResults(at: IrElement, shape: PairResults.Shape, types: List<IrType>): List<GoExpr>? {
            val p = pos(at)
            val go = pairGoTypes(at, types) ?: return null
            val zeros = go.mapIndexed { i, g -> if (i == shape.niche) Ident("nil", p) else zeroLiteral(types[i], g, p) }
            return zeros + listOfNotNull(if (shape.ok) Ident("false", p) else null)
        }

        /** P-349: Go's zero value of the Go type [g] of the Kotlin type [t] as a literal where one is plain (`nil`, `0`, `""`, `false`), else `*new(T)`. */
        private fun zeroLiteral(t: IrType, g: GoType, p: SourcePos?): GoExpr {
            if (g is GoType.Pointer || TypeMapper.isSliceType(g) || g is GoType.Map || g is GoType.Func || g is GoType.Chan || g is GoType.Any || g is GoType.Interface) return Ident("nil", p)
            if (g is GoType.Struct) return CompositeLit(g, pos = p)
            if (g is GoType.Named && g.pkg == null) when (g.name) {
                "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "float32", "float64", "rune", "byte" -> return BasicLit.int(0L, p)
                "string" -> return BasicLit.string("", p)
                "bool" -> return Ident("false", p)
            }
            // an interface or open class of the program, an exception: a Go interface, nil is its zero value; an enum is its ordinal
            val c = (t as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner
            if (c != null && c.kind == ClassKind.ENUM_CLASS && TypeMapper.isEnum(t)) return BasicLit.int(0L, p)
            if (c != null && !c.isValue && (c.kind == ClassKind.INTERFACE || TypeMapper.isOpenClass(c) || TypeMapper.isException(t))) return Ident("nil", p)
            return Star(Call(Ident("new", p), listOf(TypeExpr(g, p)), pos = p), p)
        }

        /**
         * P-349: `return v` of the pair [value] from [fn], a function with pair results of the form [shape]: its components, `_t1 := v; return _t1.First, _t1.Second`
         * (a variable is read as it is), with `, true` for the `ok` flag; a nullable result tests the pair first (`if _t1 == nil { return nil, 0 }`).
         */
        private fun pairUnpack(fn: IrSimpleFunction, shape: PairResults.Shape, value: GoExpr, at: IrElement, out: MutableList<GoStmt>, nullable: Boolean = fn.returnType.isMarkedNullable()) {
            val p = pos(at)
            val flag = listOfNotNull(if (shape.ok) Ident("true", p) else null)
            // a tuple literal (the widened copy `&rt.Pair[any, string]{First: rt.AnyOrNil(p.First), Second: p.Second}`): its fields, in their order, are the results
            literalFields(value, shape.arity)?.let { out += Return(it + flag, p); return }
            val tmp = (value as? Ident)?.name ?: freshTemp().also { out += Assign(listOf(Ident(it, p)), ":=", listOf(value), p) }
            if (nullable && shape.nullable) {
                val types = PairResults.componentTypes(fn) ?: run { unsupported(at, "the Pair / Triple result of ${fn.name}: the types of its components are not known"); return }
                val nulls = pairNullResults(at, shape, types) ?: return
                out += If(cond = Binary("==", Ident(tmp, p), Ident("nil", p), p), then = Block(listOf(Return(nulls, p)), p), pos = p)
            }
            out += Return(List(shape.arity) { Selector(Ident(tmp, p), TUPLE_FIELDS[it], p) } + flag, p)
        }

        /** P-349: the values of `&rt.Pair[A, B]{First: a, Second: b}` (or a Triple's) when [g] is that literal with every field, in order; else null. */
        private fun literalFields(g: GoExpr, arity: Int): List<GoExpr>? {
            val lit = (g as? Unary)?.takeIf { it.op == "&" }?.x as? CompositeLit ?: return null
            val type = lit.type as? GoType.Named ?: return null
            if (type.pkg == null || type.name != (if (arity == 2) "Pair" else "Triple") || lit.elts.size != arity) return null
            return lit.elts.mapIndexed { i, e -> (e as? KeyValue)?.takeIf { (it.key as? Ident)?.name == TUPLE_FIELDS[i] }?.value ?: return null }
        }

        /** A `return` in a constructor: the constructor function returns the new object, an `init` function nothing; inside a `try` closure the closure is left first. */
        private fun constructorReturn(at: IrElement, out: MutableList<GoStmt>) {
            val frame = tryFrames.lastOrNull()
            if (frame != null) { leaveTry(frame, EscapeKey.RETURN, at, out); return }
            out += Return(classes.constructorResult(currentFn as IrConstructor), pos(at))
        }

        /** A `return` of [value] (null: nothing) at the place of [at]: a Go `return`, or the exit of the `try` closure that it is inside of. */
        private fun returnValue(at: IrElement, value: GoExpr?, out: MutableList<GoStmt>) {
            val p = pos(at)
            val frame = tryFrames.lastOrNull()
            if (frame == null) {
                // P-349: the pair that a function with pair results returns is its components
                val fn = currentFn as? IrSimpleFunction
                val shape = fn?.let { PairResults.of(it) }
                if (value != null && shape != null && fn !in goThrownResults && fn !in goErrorResults) { pairUnpack(fn, shape, value, at, out); return }
                // P-374: so is the `rt.Opt[X]` of a function with the results `(X, bool)`
                if (value != null && fn != null && OptResults.of(fn) && fn !in goThrownResults && fn !in goErrorResults) { optUnpack(value, at, out); return }
                out += Return(listOfNotNull(value ?: if (currentFn in unitResults) unitValue(p) else null), p); return
            }
            val result = frame.result
            if (value != null && result != null) out += Assign(listOf(Ident(result, p)), "=", listOf(value), p)
            leaveTry(frame, EscapeKey.RETURN, at, out)
        }

        /** `break _sel<n>` for a `return@case` at [at] that leaves [select] (a closure of a `try` between them is left first, S4-02). */
        private fun selectExit(at: IrElement, select: IrElement, out: MutableList<GoStmt>) {
            val index = breakables.indexOfFirst { it === select }
            val frame = tryFrames.lastOrNull()
            if (frame != null && index in 0 until frame.base) { leaveTry(frame, EscapeKey(EscapeKey.SELECT, select), at, out); return }
            out += Break(labels.selectFor(select), pos(at))
        }

        private fun IrExpression.isUnitValue(): Boolean =
            this is IrGetObjectValue && TypeMapper.isUnit(type)

        // ------------------------------------------------------------ loops, jumps, switches (S1-03, S1-04)

        private fun whileLoop(w: IrWhileLoop): GoStmt? {
            val cond = expr(w.condition)
            val body = loopBody(w, w.body)
            // `while (true)` (also what lowered loop conditions become) is Go's bare `for {}`
            return cond?.let { labeled(w, For(cond = if (w.condition.isTrueConst()) null else it, body = body, pos = pos(w))) }
        }

        /**
         * `do { body; if (!cond) break } while (true)`: the expression lowering moved the test into the body. With a `continue` in the body (Q42)
         * either the loop kept its condition, `for _t1 := true; _t1; _t1 = cond { body }`, or the body is `[body, test statements, if !cond { break }]`
         * with a label before the test that `continue` jumps to ([doWhileGoto]).
         */
        private fun doWhileLoop(w: IrDoWhileLoop): GoStmt? {
            when (w.origin) {
                GoktOrigins.DO_WHILE_FOR -> {
                    val first = freshTemp()
                    val cond = expr(w.condition)
                    val body = loopBody(w, w.body)
                    if (cond == null) return null
                    val p = pos(w)
                    val init = Assign(listOf(Ident(first, p)), ":=", listOf(Ident("true", p)), p)
                    val post = Assign(listOf(Ident(first, p)), "=", listOf(cond), p)
                    return labeled(w, For(init, Ident(first, p), post, body, p))
                }
                GoktOrigins.DO_WHILE_GOTO -> return doWhileGoto(w)
            }
            if (!w.condition.isTrueConst()) { unsupported(w, "do-while condition that was not lowered"); return null }
            return labeled(w, For(body = loopBody(w, w.body), pos = pos(w)))
        }

        /**
         * The body of a do-while loop whose `continue` jumps to a label before the test: `for { body; next: test; if !cond { break } }`. Go rejects a
         * `goto` that jumps over a declaration into its scope, so the statements from the first one that holds a `continue` on are a block of their own when
         * they declare something (the test cannot read those: Kotlin requires a variable to be assigned on every path to the test).
         */
        private fun doWhileGoto(w: IrDoWhileLoop): GoStmt? {
            val parts = (w.body as? IrContainerExpression)?.statements
            val inner = parts?.firstOrNull() as? IrContainerExpression
            if (inner == null || inner.origin != GoktOrigins.DO_WHILE_BODY) { unsupported(w, "do-while loop with a continue without its body"); return null }
            val body = ArrayList<GoStmt>()
            var firstJump = -1
            within(w) {
                for (s in inner.statements) {
                    val start = body.size
                    statement(s, body)
                    if (firstJump < 0 && labels.continueUsed(w)) firstJump = start
                }
            }
            if (firstJump >= 0 && body.drop(firstJump).any { declares(it) }) {
                val rest = body.drop(firstJump)
                while (body.size > firstJump) body.removeAt(body.size - 1)
                body += Block(rest, rest.first().pos)
            }
            val test = ArrayList<GoStmt>()
            within(w) { parts.drop(1).forEach { statement(it, test) } }
            if (test.isNotEmpty() && labels.continueUsed(w)) test[0] = Labeled(labels.continueFor(w), test[0], test[0].pos)
            return labeled(w, For(body = Block(body + test, pos(w.body ?: w)), pos = pos(w)))
        }

        private fun declares(s: GoStmt): Boolean = s is VarStmt || (s is Assign && s.op == ":=") || s is Labeled && declares(s.stmt)

        /** `for i := first; i <cmp> bound; i++ { body }`; see [GoktOrigins.RANGE_FOR] for the IR shape. */
        private fun rangeFor(w: IrWhileLoop): GoStmt? {
            val v = inductionVar ?: run { unsupported(w, "counting loop without its induction variable"); return null }
            inductionVar = null
            val name = local(v, v) ?: return null
            val type = goType(v, v.type) ?: return null
            val first = v.initializer?.let { expr(it) } ?: return null
            val natural = TypeMapper.fqName(v.type) in TypeMapper.CONST_DEFAULTS || GoTyping.isTyped(first)
            val init = Assign(listOf(Ident(name)), ":=", listOf(if (natural) first else Conversion(type, first, pos(v))), pos(v))
            val cond = expr(w.condition) ?: return null
            val stmts = (w.body as? IrContainerExpression)?.statements ?: emptyList()
            val stepStmt = stmts.lastOrNull() as? IrSetValue
            if (stepStmt == null || stepStmt.origin != GoktOrigins.RANGE_STEP) { unsupported(w, "counting loop without its step"); return null }
            val step = ((stepStmt.value as? IrConst)?.value as? Number)?.toLong() ?: return null
            val guarded = w.origin == GoktOrigins.RANGE_FOR_GUARDED
            val out = ArrayList<GoStmt>()
            if (guarded) {
                // Q44: `for i, more := first, first <= b; more; i, more = i+s, i <= b-s`, the test of the next element is made before the step
                val more = freshTemp()
                val nextStmt = stmts[stmts.size - 2] as? IrSetValue
                if (nextStmt == null || nextStmt.origin != GoktOrigins.RANGE_NEXT) { unsupported(w, "guarded counting loop without its next test"); return null }
                val next = expr(nextStmt.value) ?: return null
                val stepped = Binary(if (step > 0) "+" else "-", Ident(name), BasicLit.int(kotlin.math.abs(step), pos(w)), pos(w))
                within(w) { stmts.dropLast(2).forEach { statement(it, out) } }
                val header = Assign(listOf(Ident(name), Ident(more)), ":=", listOf(init.rhs[0], constantTest(w.condition) ?: cond), pos(v))
                val post = Assign(listOf(Ident(name), Ident(more)), "=", listOf(stepped, next), pos(w))
                return labeled(w, For(header, Ident(more), post, Block(out, pos(w.body ?: w)), pos(w)))
            }
            val post: GoStmt = when (step) {
                1L -> IncDec(Ident(name), inc = true, pos = pos(w))
                -1L -> IncDec(Ident(name), inc = false, pos = pos(w))
                else -> Assign(listOf(Ident(name)), if (step > 0) "+=" else "-=", listOf(BasicLit.int(kotlin.math.abs(step), pos(w))), pos(w))
            }
            within(w) { stmts.dropLast(1).forEach { statement(it, out) } }
            return labeled(w, For(init, cond, post, Block(out, pos(w.body ?: w)), pos(w)))
        }

        /** The first test of a guarded counting loop when both sides are integer constants (`a <= b` of constants is `true`, not the expression), else null. */
        private fun constantTest(cond: IrExpression): GoExpr? {
            val call = cond as? IrCall ?: return null
            if (call.arguments.size != 2) return null
            val a = GoConstants.of(call.arguments[0])?.int ?: return null
            val b = GoConstants.of(call.arguments[1])?.int ?: return null
            val name = call.symbol.owner.name.asString()
            val result = when {
                name.contains("OrEqual") && name.startsWith("less", true) -> a <= b
                name.contains("OrEqual") -> a >= b
                name.startsWith("less", true) -> a < b
                name.startsWith("greater", true) -> a > b
                else -> return null
            }
            return Ident(result.toString(), pos(cond))
        }

        /** `for _, x := range xs { body }` and its variants, see [GoktOrigins.RANGE_VALUE]. */
        private fun rangeOver(w: IrWhileLoop): GoStmt? {
            val body = w.body as? IrContainerExpression ?: run { unsupported(w, "range loop without a body"); return null }
            val count = if (w.origin == GoktOrigins.RANGE_PAIR) 2 else 1
            val vars = body.statements.take(count).map { it as? IrVariable ?: run { unsupported(w, "range loop without its variables"); return null } }
            // P-443: a Go slice whose elements Kotlin holds in another form (`[]Opt` of structs) is walked itself, each turn converts its element: `for _, _t1 := range s.Opts { o := &_t1`
            val slice = if (w.origin == GoktOrigins.RANGE_VALUE || w.origin == GoktOrigins.RANGE_PAIR) goCalls.sliceRange(w.condition, vars.last().type) else null
            val coll0 = slice?.first ?: (if (TypeMapper.isMutableList(w.condition.type)) listValue(w.condition) else expr(w.condition)) ?: return null
            // an rt.HashSet / rt.HashMap is walked through its iterator (P-25, ADR-0043)
            val coll = if (TypeMapper.isHashed(w.condition.type) || TypeMapper.isLinkedView(w.condition.type)) Call(Selector(coll0, "All", pos(w)), pos = pos(w)) else coll0
            // a loop variable that nothing reads must not be declared (Go rejects it): `_`
            fun name(v: IrVariable): GoExpr? = if (v.symbol in reads) local(v, v)?.let { Ident(it, pos(v)) } else Ident("_", pos(v))
            val names = vars.map { name(it) ?: return null }
            var key: GoExpr? = if (w.origin == GoktOrigins.RANGE_VALUE) Ident("_", pos(w)) else names[0]
            var value: GoExpr? = if (w.origin == GoktOrigins.RANGE_VALUE) names[0] else if (w.origin == GoktOrigins.RANGE_PAIR) names[1] else null
            fun GoExpr?.isBlank() = (this as? Ident)?.name == "_"
            if (value.isBlank()) value = null
            if (value == null && key.isBlank()) key = null // nothing used: `for range xs`
            val out = ArrayList<GoStmt>()
            if (slice != null && value != null) {
                val raw = Ident(freshTemp(), pos(w))
                out += Assign(listOf(value), ":=", listOf(slice.second(raw) ?: return null), value.pos)
                value = raw
            }
            // P-140: a channel of a struct by value (`Ticker.C`) hands out the struct: `for _t1 := range ch { t := &_t1 ...`, the pointer that Kotlin holds (as in a `select` case, P-137)
            if (TypeMapper.isValChan(w.condition.type) && key is Ident && !key.isBlank()) {
                val raw = Ident(freshTemp(), pos(w))
                out += Assign(listOf(key), ":=", listOf(Unary("&", raw, pos(w))), pos(w))
                key = raw
            }
            // the keys of a Set / Map of data class keys are key structs: the variable of the loop is the instance again (P-18, ADR-0024)
            if (w.origin != GoktOrigins.RANGE_VALUE && keyedCollection(w.condition.type) != null && key is Ident && !key.isBlank())
                out += Assign(listOf(key), ":=", listOf(Call(Selector(key, MapKeys.FROM_KEY, key.pos), pos = key.pos)), key.pos)
            within(w) { body.statements.drop(count).forEach { statement(it, out) } }
            val loop = ForRange(key = key, value = value, x = coll, body = Block(out, pos(w.body ?: w)), pos = pos(w))
            return labeled(w, loop)
        }

        private fun loopBody(w: IrLoop, body: IrExpression?): Block = within(w) { body?.let { block(it) } ?: Block(emptyList()) }

        /** Runs [f] with [target] (a loop or a `when` printed as `switch`) as the innermost thing a plain `break` would leave. */
        private inline fun <T> within(target: IrElement, f: () -> T): T {
            breakables += target
            try { return f() } finally { breakables.removeAt(breakables.size - 1) }
        }

        /** Wraps [loop] in its Go label when some jump named it while the body was generated. */
        private fun labeled(w: IrLoop, loop: GoStmt): GoStmt = if (labels.isUsed(w)) Labeled(labels.nameFor(w), loop, loop.pos) else loop

        /**
         * `break` / `continue`. Plain when the target is what Go would pick anyway (the innermost `for` / `switch` for `break`, the
         * innermost `for` for `continue`); otherwise the target loop gets a label.
         */
        private fun jump(e: IrBreakContinue, isBreak: Boolean, out: MutableList<GoStmt>) {
            val target = e.loop
            val at = breakables.indexOfFirst { it === target }
            val frame = tryFrames.lastOrNull()
            if (frame != null && at in 0 until frame.base) { // the loop is outside of the closure that the jump is in: leave the closure, jump after it (S4-02)
                leaveTry(frame, EscapeKey(if (isBreak) EscapeKey.BREAK else EscapeKey.CONTINUE, target), e, out)
                return
            }
            jump(e, isBreak)?.let { out += it }
        }

        private fun jump(e: IrBreakContinue, isBreak: Boolean): GoStmt? {
            val p = pos(e)
            val target = e.loop
            if (breakables.none { it === target }) { unsupported(e, "${if (isBreak) "break" else "continue"} outside of its loop"); return null }
            if (!isBreak && target.origin == GoktOrigins.DO_WHILE_GOTO) return Goto(labels.continueFor(target), p) // the test of the loop is after its label (Q42)
            val innermost = if (isBreak) breakables.last() else breakables.last { it is IrLoop }
            val label = if (innermost === target) null else labels.nameFor(target)
            return if (isBreak) Break(label, p) else Continue(label, p)
        }

        /** The negation of [c] when it is a plain `==` / `!=` (floats stay as they are: `!(a < b)` is not `a >= b`), or `!x` of a call or name; null otherwise. */
        private fun negated(c: GoExpr): GoExpr? = when {
            c is Binary && c.op == "==" -> Binary("!=", c.l, c.r, c.pos)
            c is Binary && c.op == "!=" -> Binary("==", c.l, c.r, c.pos)
            c is Unary && c.op == "!" -> c.x
            c is Ident || c is Call || c is Selector -> Unary("!", c, c.pos)
            else -> null
        }

        /** True for `x == null` / `x != null` (an equality call with a null literal operand). */
        private fun nullComparison(e: IrExpression): Boolean {
            val c = e as? IrCall ?: return false
            if (c.symbol.owner.name.asString() != "EQEQ" && c.symbol.owner.name.asString() != "EQEQEQ") return false
            return c.arguments.any { (it as? IrConst)?.value == null && it is IrConst }
        }

        /** `when` in statement position: a `switch`, a type switch, or an if / else-if / else chain. */
        private fun whenStmt(w: IrWhen): GoStmt? {
            when (w.origin) {
                GoktOrigins.SWITCH -> return switchStmt(w)
                GoktOrigins.TYPE_SWITCH -> return typeSwitchStmt(w)
                IrStatementOrigin.IF, IrStatementOrigin.WHEN, null -> {}
                else -> { unsupported(w, "this `when` has no Go translation"); return null }
            }
            fun chain(i: Int): GoStmt? {
                if (i >= w.branches.size) return null
                val b = w.branches[i]
                if (b is IrElseBranch || b.condition.isTrueConst()) return block(b.result)
                // `if (a is T)` narrows `a` (S3-08): one test with or without an else, or a conjunction without an else (one `if` per conjunct)
                val parts = ArrayList<IrExpression>().also { conjuncts(b.condition, it) }
                if (parts.any { narrowingTest(it) != null }) {
                    if (parts.size == 1) return guarded(parts, 0, b.result, pos(b)) { chain(i + 1) }
                    if (i == w.branches.lastIndex) return guarded(parts, 0, b.result, pos(b)) { null }
                    // P-370: a conjunction with an else (or an else-if): one `if t, ok := x.(T); ok && ... { } else { }`, the else is not duplicated per conjunct
                    guardedElse(parts, b.result, pos(b)) { chain(i + 1) }?.let { return it }
                } else if (parts.any { siteTest(it) }) {
                    // P-377: `if (x is I && ...)`, `if (x !is I)` of an interface `I` that narrows nothing: the assertion is the `if`'s statement, `if _, ok := x.(I); ok && ...`
                    if (parts.size == 1) return guarded(parts, 0, b.result, pos(b)) { chain(i + 1) }
                    guardedElse(parts, b.result, pos(b), whole = b.condition) { chain(i + 1) }?.let { return it }
                }
                // P-244: `if (m[k] != null)` / `if (m[k] == null)` of a map of values: `if _, ok := m[k]; ok {` / `!ok`, no box
                lookupNullTest(b.condition)?.let { (get, present) ->
                    val index = presenceIndex(get) ?: return null
                    val flag = Ident(freeName("ok"), pos(b))
                    val init = Assign(listOf(Ident("_", pos(b)), flag), ":=", listOf(index), pos(b))
                    val then = block(b.result)
                    val els = chain(i + 1)
                    return If(init = init, cond = if (present) flag else Unary("!", flag, pos(b)), then = then, els = els as? Block ?: els as? If, pos = pos(b))
                }
                // `if (k in m)` / `if (!m.containsKey(k))`: `if _, ok := m[k]; ok {`, no `rt` (Q67)
                val negatedTest = negatedOperand(b.condition)
                presenceCall(negatedTest ?: b.condition)?.let { test ->
                    val index = presenceIndex(test) ?: return null
                    val flag = Ident(freeName("ok"), pos(b))
                    val init = Assign(listOf(Ident("_", pos(b)), flag), ":=", listOf(index), pos(b))
                    val then = block(b.result)
                    val els = chain(i + 1)
                    return If(init = init, cond = if (negatedTest != null) Unary("!", flag, pos(b)) else flag, then = then, els = els as? Block ?: els as? If, pos = pos(b))
                }
                val cond = expr(b.condition)
                // P-400: `x == null` of a non-null primitive (a reified helper instantiated with a number) folded to `false`, with no else: the branch is dead, nothing to emit
                if (cond is Ident && cond.name == "false" && i + 1 >= w.branches.size && nullComparison(b.condition)) {
                    if (i == 0) dropped = true
                    return null
                }
                val then = assuming(b.condition, true) { block(b.result) }
                val els = assuming(b.condition, false) { chain(i + 1) }
                // `if x == nil { } else { f() }` (the safe call of a Unit member): the branch without a statement is dropped, `if x != nil { f() }`
                if (cond != null && then.stmts.isEmpty() && els is Block && els.stmts.isNotEmpty()) {
                    // `if i >= n { } else { f() }` is `if i < n { f() }`; not for floats, where NaN makes the two differ
                    val turned = if (cond is Binary && cond.op in NEGATED_COMPARISON && readsNoFloat(b.condition)) Binary(NEGATED_COMPARISON.getValue(cond.op), cond.l, cond.r, cond.pos) else negated(cond)
                    turned?.let { return If(cond = it, then = els, pos = pos(b)) }
                }
                // `if i > 0 { }` with nothing in it and no else (the separator of `joinToString("")` was an empty string): the test has no effect, nothing to emit
                if (cond != null && then.stmts.isEmpty() && els == null && GoTidy.pure(cond)) { if (i == 0) dropped = true; return null }
                return cond?.let { If(cond = it, then = then, els = els as? Block ?: els as? If, pos = pos(b)) }
            }
            return chain(0)
        }

        /**
         * `_t1 := f(); switch _t1 { ... }` is `switch f() { ... }` (Q46): the temporary of a `when` subject that only the case tests read is the tag.
         * The declaration is the last statement already in [out], or the one before a result variable that the lowering put between them.
         */
        private fun foldSwitchSubject(stmt: GoStmt, w: IrWhen, out: MutableList<GoStmt>): GoStmt {
            val tag = (stmt as? Switch)?.tag as? Ident ?: return stmt
            val k = (out.size - 1 downTo maxOf(0, out.size - 2)).firstOrNull { i -> ((out[i] as? Assign)?.lhs?.singleOrNull() as? Ident)?.name == tag.name && (out[i] as Assign).op == ":=" } ?: return stmt
            if (k == out.size - 2 && out.last() !is VarStmt) return stmt
            val decl = out[k] as Assign
            val init = decl.rhs.singleOrNull() ?: return stmt
            if (init is BasicLit || !tag.name.startsWith("_t")) return stmt
            val subject = w.branches.firstNotNullOfOrNull { b -> b.takeIf { it !is IrElseBranch }?.let { equalities(it.condition, ArrayList()) } } as? IrGetValue ?: return stmt
            val v = subject.symbol.owner as? IrVariable ?: return stmt
            if (v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE || w.branches.any { readsSymbol(it.result, subject.symbol) }) return stmt
            out.removeAt(k)
            dropped = true // the statement count is unchanged: one went, one came
            return stmt.copy(tag = init)
        }

        private fun readsSymbol(e: IrElement, symbol: IrSymbol): Boolean {
            var found = false
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == symbol) found = true }
            }, null)
            return found
        }

        /** P-351: true when [e] assigns [symbol] somewhere, lambdas, local functions and local classes included. */
        private fun assignsSymbol(e: IrElement, symbol: IrSymbol): Boolean {
            var found = false
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
                override fun visitSetValue(expression: IrSetValue) { if (expression.symbol == symbol) found = true else super.visitSetValue(expression) }
            }, null)
            return found
        }

        /**
         * The `is` tests of local values that are narrowed in the branch they guard (S3-08): the Go name of the value and its type. The key is the symbol of the
         * local or parameter, or the [PropertySubject] of a stable property (P-378, [narrowKey]).
         */
        private val narrowed = HashMap<Any, Narrowing>() // lookups only, never iterated

        /** The conjuncts of `a && b && ...` (the IR `when` of origin ANDAND), in source order. */
        private fun conjuncts(c: IrExpression, out: MutableList<IrExpression>) {
            if (c is IrWhen && c.origin == IrStatementOrigin.ANDAND && c.branches.isNotEmpty()) {
                conjuncts(c.branches[0].condition, out)
                conjuncts(c.branches[0].result, out)
            } else out += c
        }

        /**
         * The key of [narrowed] for the subject [arg] of a type test that narrows it: the symbol of a local `val` or regular parameter, or (P-378) the
         * [PropertySubject] of a stable property read ([stableProperty]); null for any other operand, which no test narrows.
         */
        private fun narrowKey(arg: IrExpression): Any? {
            if (arg is IrGetValue) {
                val v = arg.symbol.owner
                return arg.symbol.takeIf { (v is IrValueParameter && v.kind == IrParameterKind.Regular) || (v is IrVariable && v.neverChanges) }
            }
            return stableProperty(arg)
        }

        /**
         * P-378 (Q881): [e] as the [PropertySubject] it reads when it is a read that Kotlin smart-casts like a local: a `val` property of a final class or a final
         * `val` (no custom getter, not `lateinit`, not delegated; a field that Go reads as such, `h.Last`) read from a receiver that cannot change, a local `val`, a
         * parameter or `this`. Its value is then the same at every read in the branch, and Kotlin smart-casts exactly those reads ([typeOperator] reads the narrowed
         * value only for an implicit cast of such a read). Null otherwise: a `var`, an open or interface property, a getter, a read of another expression.
         */
        private fun stableProperty(e: IrExpression): PropertySubject? {
            val receiver: IrExpression
            val property: IrSymbol
            when (e) {
                is IrCall -> {
                    if (e.arguments.size != 1) return null
                    val f = e.symbol.owner.let { if (it.isFakeOverride) it.resolveFakeOverride() ?: return null else it }
                    val prop = f.correspondingPropertySymbol?.owner ?: return null
                    if (prop.getter !== f || f.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR || prop.isVar || prop.isLateinit || prop.isDelegated || prop.backingField == null) return null
                    val owner = f.parent as? IrClass ?: return null
                    if (owner.isExternal || owner.isValue || (prop.modality != Modality.FINAL && owner.modality != Modality.FINAL) || owner.kind != ClassKind.CLASS) return null
                    receiver = e.arguments[0] ?: return null
                    property = prop.symbol
                }
                is IrGetField -> {
                    val field = e.symbol.owner
                    if (!field.isFinal || field.isStatic || (field.parent as? IrClass)?.let { it.isValue || it.isExternal } != false) return null
                    if (field.correspondingPropertySymbol?.owner?.let { it.isVar || it.isLateinit || it.isDelegated } == true) return null
                    receiver = e.receiver ?: return null
                    property = field.correspondingPropertySymbol ?: field.symbol
                }
                else -> return null
            }
            if (!stableSubjectType(e.type)) return null
            val r = (receiver as? IrGetValue)?.symbol ?: return null
            val v = r.owner
            if (!(v is IrValueParameter || (v is IrVariable && v.neverChanges))) return null
            return PropertySubject(r, property)
        }

        /** P-378: the type of a property subject that Go holds as an interface value a type assertion takes: `Any` or an interface of Go, not a type parameter or a box. */
        private fun stableSubjectType(t: IrType): Boolean =
            !TypeMapper.isTypeParam(t) && !TypeMapper.isOpt(t) && !TypeMapper.isBoxed(t) && !TypeMapper.isIterable(t) && (TypeMapper.isGoAny(t) || TypeMapper.isInterface(t))

        /** An `is` / `as`-free type test (`x is T`) of a local `val` or parameter (P-378: or of a stable property, [stableProperty]), which narrows it; null for anything else. */
        private fun narrowingTest(c: IrExpression): IrTypeOperatorCall? {
            val t = c as? IrTypeOperatorCall ?: return null
            if (t.operator != IrTypeOperator.INSTANCEOF) return null
            if (narrowKey(t.argument) == null) return null
            // P-184: a primitive or a box is no interface value, so no Go assertion narrows it (its test is `rt.Is` of [castOperand] in [typeOperator])
            return t.takeIf { valueOperand(it.argument) == null && operatorTarget(it) != null }
        }

        /** P-377: [c] is `x is I` / `x !is I` of an interface `I` ([InterfaceSites.candidate]) that may be the assertion of an `if`'s statement ([siteCondition]). */
        private fun siteTest(c: IrExpression): Boolean = c is IrTypeOperatorCall && InterfaceSites.isTest(c) && c !in guaranteedCasts && siteCandidate(c)

        /**
         * P-377: [e] is a [InterfaceSites.candidate] whose assertion `x.(I)` Go accepts; P-384: between interfaces that are not subtype and supertype only when their Go
         * method sets have no method of the same name with another signature ([InterfaceSites.goAssertable], `go vet`'s impossible type assertion).
         */
        private fun siteCandidate(e: IrTypeOperatorCall): Boolean = InterfaceSites.candidate(e) && InterfaceSites.goAssertable(e, methodSets) && !fixesArgument(e.argument.type, e.typeOperand)

        /** P-781: what Go takes of the variance of a class of the program. */
        private val widened by lazy { WidenedClasses(testedClasses, names::method, names::typeParam, classes::inlineOnly) { it in classes.baseReadClasses } }

        private val methodSets by lazy { GoMethodSets(names::hasType, names::method, names::marker) { f -> signature(f) } }

        /**
         * P-785: true when the class [target] has another type argument than the generic class or interface of the program [operand], whose Go interface names it in a method: an `IntCell : Cell<Int>`
         * of a `Cell<Any>`, a `*IntCell` that is no `Cell[any]` for Go. No such object is behind the value ([classWidens] refuses it), so a test is false and a cast fails, as it does on `any(x)`:
         * Go does not compile the assertion on the value itself.
         */
        private fun fixesArgument(operand: IrType, target: IrType): Boolean {
            if (!TypeMapper.isInterface(operand)) return false
            val c = ProgramGenerics.instantiated(operand) ?: return false
            return ProgramGenerics.differingArguments(target, operand).any { widened.inSignatures(c, it) }
        }

        /** True when Go, and `go vet`, take the assertion of a value of the type [operand] to a [target]. */
        private fun assertable(operand: IrType, target: IrType): Boolean = InterfaceSites.assertable(operand, target, methodSets) && !fixesArgument(operand, target)

        /**
         * P-386 (Q886): [g], the Go of [arg], as the operand of the assertion to [target] of a narrowing form (the narrowing `if`, the smart cast): `any(g)` when
         * `go vet` would or might reject `g.(T)` as an impossible type assertion ([InterfaceSites.assertable]: two interfaces whose Go methods of the same name differ,
         * or a pair it cannot decide), else [g]. The answer is Go's either way (false where no Go type implements both), the test stays at run time, never a constant.
         * An operand that is already `rt.Unview` of it is an `any`.
         */
        private fun vetOperand(arg: IrExpression, target: IrType, g: GoExpr): GoExpr =
            if (unviews(arg, target)) g else if (assertable(arg.type, target)) assertOperand(arg, g) else Conversion(GoType.Any(), g, g.pos)

        /**
         * P-377: the Go of the test [c] ([siteTest]) as the statement of an `if` and the condition it gives: `_, _t1 := x.(I)` and `_t1` (`!_t1` for `!is`). The
         * statement is null when the Go of [c] is no rt helper of an interface ([rtAssertion]); the condition is then that Go. Null after a diagnostic.
         */
        private fun siteCondition(c: IrTypeOperatorCall, p: SourcePos?): Pair<GoStmt?, GoExpr>? {
            val g = expr(c) ?: return null
            val a = rtAssertion(g)?.takeIf { it.kind == RtAssertion.Kind.IS } ?: return null to g
            val ok = freshTemp()
            val init = Assign(listOf(Ident("_", p), Ident(ok, p)), ":=", listOf(TypeAssert(assertOperand(c.argument, a.x), a.target, p)), p)
            return init to (if (a.negated) Unary("!", Ident(ok, p), p) else Ident(ok, p))
        }

        /**
         * `if cs[i] && ... { result } else els`, where cs[i] is a test of a local (S3-08): `if _t1, _t2 := a.(*Circle); _t2 { ... }`, and the
         * body reads the narrowed value as `_t1` (`_` when it never does). A conjunct that is not a test is a nested `if`; P-377: one that is a test of an interface
         * that narrows nothing ([siteTest]) is the assertion of its `if`, `if _, _t1 := x.(I); _t1 { ... }`.
         */
        private fun guarded(cs: List<IrExpression>, i: Int, result: IrExpression, p: SourcePos?, els: () -> GoStmt?): GoStmt? {
            val c = cs[i]
            val test = narrowingTest(c)
            val then: Block
            if (test == null) {
                val site = if (siteTest(c)) siteCondition(c as IrTypeOperatorCall, p) ?: return null else null
                val cond = site?.second ?: expr(c) ?: return null
                then = if (i + 1 == cs.size) block(result) else Block(listOfNotNull(guarded(cs, i + 1, result, p) { null }), p)
                return If(init = site?.first, cond = cond, then = then, els = els(), pos = pos(c))
            }
            val local = narrowKey(test.argument)!!
            val goType = operatorTarget(test) ?: return null
            val x = expr(test.argument)?.let { unview(test.argument, anyOf(test.argument, it, test.typeOperand), test.typeOperand) } ?: return null
            val n = Narrowing(freshTemp(), goType)
            val ok = freshTemp()
            val previous = narrowed.put(local, n)
            then = if (i + 1 == cs.size) block(result) else Block(listOfNotNull(guarded(cs, i + 1, result, p) { null }), p)
            if (previous == null) narrowed.remove(local) else narrowed[local] = previous
            val value = if (n.used) n.name else "_"
            val assertion = narrowingAssertion(test, x, goType, p)
            return If(
                init = Assign(listOf(Ident(value, p), Ident(ok, p)), ":=", listOf(assertion), p),
                cond = Ident(ok, p), then = then, els = els(), pos = pos(test),
            )
        }

        /**
         * P-370: `if (a is T && cs...) { result } else els`, where one conjunct is a test of a local ([narrowingTest]): `if _t1, _t2 := a.(*T); _t2 && ... { result } else els`.
         * The assertion of a local `val` or parameter has no effect and cannot panic (comma-ok), so it may stand before the conjuncts that come first; the conjuncts after it,
         * and the result, read the narrowed value as `_t1`. The `&&` chain stays one condition, so the else side is generated once. Null when [cs] has no such test.
         * P-378: the same for a stable property (`h.last`, [stableProperty]): its read has no effect either.
         * P-377: without a narrowing test, the first test of an interface ([siteTest]) is the assertion (`if _, _t1 := x.(I); _t1 && ...`), the first conjunct
         * whatever its operand, a later one when its operand is a subject that cannot change ([narrowKey]); [whole], the condition, gives the branches its null facts.
         */
        private fun guardedElse(cs: List<IrExpression>, result: IrExpression, p: SourcePos?, whole: IrExpression? = null, els: () -> GoStmt?): GoStmt? {
            val narrowing = cs.indexOfFirst { narrowingTest(it) != null }
            if (narrowing < 0) {
                val k = cs.indices.firstOrNull { j -> siteTest(cs[j]) && (j == 0 || narrowKey((cs[j] as IrTypeOperatorCall).argument) != null) } ?: return null
                val site = siteCondition(cs[k] as IrTypeOperatorCall, p) ?: return null
                val before = cs.subList(0, k).map { expr(it) ?: return null }
                val after = cs.subList(k + 1, cs.size).map { expr(it) ?: return null }
                val cond = (before + listOf(site.second) + after).reduce { l, r -> Binary("&&", l, r, p) }
                val then = if (whole != null) assuming(whole, true) { block(result) } else block(result)
                val elsStmt = if (whole != null) assuming(whole, false) { els() } else els()
                return If(init = site.first, cond = cond, then = then, els = elsStmt as? Block ?: elsStmt as? If, pos = pos(cs[k]))
            }
            val k = narrowing
            val test = narrowingTest(cs[k])!!
            val local = narrowKey(test.argument)!!
            val goType = operatorTarget(test) ?: return null
            val x = expr(test.argument)?.let { unview(test.argument, anyOf(test.argument, it, test.typeOperand), test.typeOperand) } ?: return null
            val n = Narrowing(freshTemp(), goType)
            val ok = freshTemp()
            val before = cs.subList(0, k).map { expr(it) ?: return null }
            val previous = narrowed.put(local, n)
            val after: List<GoExpr>
            val then: Block
            try {
                after = cs.subList(k + 1, cs.size).map { expr(it) ?: return null }
                then = block(result)
            } finally {
                if (previous == null) narrowed.remove(local) else narrowed[local] = previous
            }
            val cond = (before + listOf<GoExpr>(Ident(ok, p)) + after).reduce { l, r -> Binary("&&", l, r, p) }
            val value = if (n.used) n.name else "_"
            val assertion = narrowingAssertion(test, x, goType, p)
            return If(init = Assign(listOf(Ident(value, p), Ident(ok, p)), ":=", listOf(assertion), p), cond = cond, then = then, els = els(), pos = pos(test))
        }

        /**
         * P-208: [g], the operand [arg] of a type test or cast to [target], as the object it stands for when [arg] is an `Iterable` and [target] a class or interface of the
         * program: a class that implements `Iterable<Sq>` used as an `Iterable<Shape>` is the view `rt.WidenIterable`, so `shapes is Bag` and the smart cast after
         * `v = bag` assert on `rt.Unview(v)`. Every other operand as it is.
         */
        private fun unview(arg: IrExpression, g: GoExpr, target: IrType): GoExpr = if (unviews(arg, target)) unviewCall(g) else g

        /**
         * P-235: [g], the operand of a Go type assertion or type switch on ByteArray, as `rt.Unbytes(g)`: a Go `[]byte` in the `any` (a ByteArray given to Go, or what Go
         * put there) is the `[]int8` view. The run-time tests and casts of rt (`rt.Is`, `rt.As`, ...) do the same themselves.
         */
        private fun unbytesCall(g: GoExpr): GoExpr = Call(Selector(Ident(imports.use(Templates.RT)), "Unbytes"), listOf(g), pos = g.pos)

        private fun unviews(arg: IrExpression, target: IrType): Boolean = TypeMapper.isIterable(arg.type) && (TypeMapper.userClass(target.makeNotNull()) != null || collectionCastTarget(target))

        private fun unviewCall(g: GoExpr): GoExpr = Call(Selector(Ident(imports.use(Templates.RT)), "Unview"), listOf(g), pos = g.pos)

        /**
         * P-211: [g], the subject [arg] of a type switch, as a Go interface value: Kotlin smart casts a subject to a final class (`if (s is Sq) when (s) { is Circle -> }`,
         * the subject temporary is a `*Sq`), and Go switches on interfaces only. A value of a final class is `any(x)` (the dynamic type is its own, so each case is
         * Kotlin's answer), a nullable one `rt.IfaceOrNil[any](x)` (null is no instance: a typed nil pointer in an `any` would match `case *Sq`), a box its value or nil
         * (`rt.AnyOrNil`, Q103). An interface, `Any` and a type parameter (already an `any`, [anyOf]) as they are.
         */
        private fun switchOperand(arg: IrExpression, g: GoExpr): GoExpr {
            val t = arg.type
            if (TypeMapper.isInterface(t) || TypeMapper.isGoAny(t) || TypeMapper.isTypeParam(t) || TypeMapper.isOpt(t) || TypeMapper.isErased(t)) return g
            val rt = { Ident(imports.use(Templates.RT)) }
            return when {
                TypeMapper.isBoxed(t) -> Call(Selector(rt(), "AnyOrNil"), listOf(g), pos = g.pos)
                // P-235: a ByteArray subject (`when (n) { null -> ...; is ByteArray -> ... }`) is the `any` of it, the nil interface for a null `ByteArray?`
                holdsBytes(t) -> bytesToAny(g, t, g.pos) ?: g
                isTypedNil(t) -> nilOrAny(g, t)
                t.isMarkedNullable() && TypeMapper.map(t) is GoType.Pointer -> Call(Selector(rt(), "IfaceOrNil"), listOf(g), targs = listOf(GoType.Any()), pos = g.pos)
                (TypeMapper.userClass(t) != null || TypeMapper.isIdentityStdlib(t)) && TypeMapper.map(t) is GoType.Pointer -> Conversion(GoType.Any(), g, g.pos)
                // P-742: `when (s: String) { is Comparable<*> -> }`, an enum or value class subject: Go switches on interfaces only
                !t.isMarkedNullable() && (TypeMapper.isPrimitive(t) || TypeMapper.isEnum(t) || TypeMapper.userClass(t)?.isValue == true) -> Conversion(GoType.Any(), g, g.pos)
                else -> g
            }
        }

        /**
         * A value of a type parameter type as the `any` that Go asserts on; every other value as it is. A `T?` of a generic declaration is its `Any()` (null or the value,
         * a box unwrapped). P-218 (Q565): a `T` that may be instantiated with a nullable type or a box ([erasesOperand]) is `rt.Erase(t)`: `any(t)` of a `T = Circle?` holding
         * null is the typed nil `(*Circle)(nil)`, which `case *Circle:` matches, and of a `T = Int?` the box `*int`, which `case int:` misses; `rt.Erase` is nil for any nil and
         * the value of a box, the `Any?` that Kotlin tests. A [target] that is itself a type parameter (an unchecked `t as R`) is asserted on `any(t)`: its Go type argument is
         * the box or the typed pointer.
         */
        private fun anyOf(e: IrExpression, g: GoExpr, target: IrType?): GoExpr = when {
            TypeMapper.isOpt(e.type) -> Call(Selector(g, "Any", g.pos), pos = g.pos)
            !TypeMapper.isTypeParam(e.type) -> g
            erasesOperand(e.type) && (target == null || !TypeMapper.isTypeParam(target)) -> eraseCall(g)
            else -> Conversion(GoType.Any(), g, g.pos)
        }

        /** True for `(() -> Unit)?`, the nil Go func whose `any` is not the nil interface (P-462). */
        private fun isNullableFunction(t: IrType): Boolean = t.isMarkedNullable() && FuncTypes.isFunctionType(t)

        /**
         * P-512: a nullable type whose Go value is a typed nil for null that is no pointer: a function, a `Sequence` or a `Flow` (Go funcs) or a `Chan`. In an `any` it
         * would be != nil, so it goes there through [nilOrAny].
         */
        private fun isTypedNil(t: IrType): Boolean = t.isMarkedNullable() && (FuncTypes.isFunctionType(t) || TypeMapper.isChan(t) || TypeMapper.isSequence(t) || TypeMapper.fqName(t.makeNotNull()) == "kotlinx.coroutines.flow.Flow")

        /** The `any` of [g], a value of a type of [isTypedNil], the nil interface for null: `rt.IfaceOrNil[any](ch)` of a channel, `rt.FuncOrNil(f)` of a func. */
        private fun nilOrAny(g: GoExpr, t: IrType): GoExpr =
            if (TypeMapper.isChan(t)) Call(Selector(Ident(imports.use(Templates.RT)), "IfaceOrNil"), listOf(g), targs = listOf(GoType.Named(null, "any")), pos = g.pos) else funcOrNil(g)

        /** The text of the function value [g] of [e] (P-462, Q1181): `rt.ToString(f)`, `rt.ToString(rt.FuncOrNil(f))` of a nullable one. */
        private fun functionText(e: IrExpression, g: GoExpr): GoExpr =
            Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(if (isNullableFunction(e.type)) funcOrNil(g) else g), pos = pos(e))

        private fun funcOrNil(g: GoExpr): GoExpr = Call(Selector(Ident(imports.use(Templates.RT)), "FuncOrNil"), listOf(g), pos = g.pos)

        /** [e] when it is `::f` of a generic function (also under an implicit cast), else null. */
        private fun genericReference(e: IrExpression): IrFunctionReference? {
            var x = e
            while (x is IrTypeOperatorCall && x.operator == IrTypeOperator.IMPLICIT_CAST) x = x.argument
            return (x as? IrFunctionReference)?.takeIf { r -> r.symbol.owner.typeParameters.isNotEmpty() && r.arguments.all { it == null } }
        }

        /**
         * P-462: `Id` for the reference [e] to a generic function at a place of the function type [to] from which Go infers its type arguments (a result, an assignment to a
         * variable, an element of a slice literal, an argument that [goInfers]). Null for any other expression, and where [to] is another Go func type: the general form
         * names them (`Id[int]`), which is right everywhere.
         */
        private fun inferredReference(e: IrExpression, to: IrType?): GoExpr? {
            val ref = genericReference(e) ?: return null
            if (to == null || !FuncTypes.isPlainFunctionType(to) || TypeMapper.map(to).let { it == null || it != TypeMapper.map(ref.type) }) return null
            return functionReference(ref, inferred = true)
        }

        /**
         * P-462: whether Go infers the type arguments of the generic function that the argument [a] of the call [c] references, from the type [declared] of the parameter [index]
         * of [callee]: a function type without type parameters of the call (`fun ap(f: (Int) -> Int)`), or one whose parameter types another argument gives (`xs` in
         * `fun <T, R> mp(xs: List<T>, f: (T) -> R)`), from which the result follows.
         */
        private fun goInfers(a: IrExpression, declared: IrType, c: IrFunctionAccessExpression, callee: IrFunction, index: Int): Boolean {
            val target = (genericReference(a) ?: return false).symbol.owner
            if (declared !is IrSimpleType || !FuncTypes.isPlainFunctionType(declared)) return false
            val open = (if (callee is IrConstructor) callee.parentAsClass.typeParameters + callee.typeParameters else callee.typeParameters).filter { generics.mentions(declared, it) }
            if (open.isEmpty()) return true
            if (target.typeParameters.any { tp -> target.parameters.none { generics.mentions(it.type, tp) } }) return false
            val inputs = declared.arguments.dropLast(1).mapNotNull { (it as? IrTypeProjection)?.type }
            val subst = substitution(c, callee)
            return open.filter { tp -> inputs.any { generics.mentions(it, tp) } }.all { tp ->
                callee.parameters.withIndex().any { (j, other) ->
                    val x = c.arguments.getOrNull(j)
                    j != index && x != null && generics.mentions(other.type, tp) && !generics.mentionsInFunctionType(other.type, tp) &&
                        (x !is IrConst || TypeMapper.fqName(x.type) in TypeMapper.CONST_DEFAULTS) &&
                        TypeMapper.map(other.type.substitute(subst)).let { it != null && it == TypeMapper.map(x.type) } // an `Int` given to a `T` that is `Any?` says `int`
                }
            }
        }

        private fun eraseCall(g: GoExpr): GoExpr = Call(Selector(Ident(imports.use(Templates.RT)), "Erase"), listOf(g), pos = g.pos)

        /**
         * P-218: true when a value of the type parameter type [t] may be a Go nil pointer (a nullable type argument) or a box (`*int`, also of a `T : Any` instantiated by a
         * `U & Any` of a `U = Int?`), so that `any(t)` is no `Any?` of Kotlin. False when an upper bound, directly or through the bound of a bound, is a non-null class of the
         * program (not a value class): every value is then a non-nil pointer to an instance, and `any(t)` is exact. A `T?` that is the Go type `T` (a declaration that also
         * uses `List<T?>`, [TypeMapper.legacyNullable]) holds null as a typed nil whatever the bound.
         */
        private fun erasesOperand(t: IrType): Boolean {
            val tp = TypeMapper.typeParameter(t) ?: return false
            if (t.isMarkedNullable()) return true
            fun classBounded(p: IrTypeParameter, seen: MutableSet<IrTypeParameter>): Boolean = seen.add(p) && p.superTypes.any { s ->
                if (s.isMarkedNullable()) false
                else TypeMapper.typeParameter(s)?.let { classBounded(it, seen) } ?: (TypeMapper.userClass(s)?.let { it.kind == ClassKind.CLASS && !it.isValue } == true)
            }
            return !classBounded(tp, HashSet())
        }

        /**
         * P-222 (Q569): true when a value of the type parameter type [from] that may be a typed nil or a box ([erasesOperand]) goes where Go has the interface [to] of the
         * program or of a Go package (`Named?`, an open class, an exception, `Iterable`), not `any` (P-219's `rt.Erase`) and not another type parameter (which takes it as
         * it is): Go would put the typed nil `(*Tag)(nil)` of a `T = Tag?` into the interface as a value that is != nil, and the box `*Label` of a value class as the box.
         */
        private fun typeParamToIface(from: IrType, to: IrType): Boolean =
            boundedBy(from, to) || erasesOperand(from) && TypeMapper.isInterface(to) && !TypeMapper.isGoAny(to) && !TypeMapper.isTypeParam(to)

        /** P-570: true for a value of a `T` whose bound is the type parameter `R` ([to], `<R : Reader, T : R>`): Kotlin's subtype, for Go another type (`rt.Widen[R](t)`). */
        private fun boundedBy(from: IrType, to: IrType): Boolean {
            val target = TypeMapper.typeParameter(to)?.takeIf { !TypeMapper.isOpt(to) } ?: return false
            fun bounded(tp: IrTypeParameter): Boolean = tp.superTypes.any { b -> TypeMapper.typeParameter(b)?.let { it === target || bounded(it) } == true }
            return !TypeMapper.isOpt(from) && TypeMapper.typeParameter(from)?.let { it !== target && bounded(it) } == true
        }

        /**
         * P-225 (Q572): true when a nullable class reference [from] (a Go pointer, nil for null; not a collection, which is no interface value itself) goes where Go has
         * the interface [to] of the program or of a Go package (`Named?`, an open class `Shape?`): the nil pointer must become the nil interface (`rt.IfaceOrNil`, S3-05).
         */
        private fun nilRefToIface(from: IrType, to: IrType): Boolean =
            from.isMarkedNullable() && TypeMapper.map(from) is GoType.Pointer && !isCollection(from) && TypeMapper.isInterface(to) && !TypeMapper.isTypeParam(to)

        /**
         * P-226 (Q575): true when a box ([TypeMapper.isBoxed]: a `Label?` of a value class, a `*Label`; also a nullable enum or primitive) goes where Go has the interface
         * [to] of the program or of a Go package (`Named?`), not `any` (`rt.AnyOrNil`) and not a type parameter: the interface must hold the value, whose type has the
         * methods ([boxValueOf]), or be nil for null; the box itself would make `n is Label` false.
         */
        private fun boxToIface(from: IrType, to: IrType): Boolean =
            TypeMapper.isBoxed(from) && TypeMapper.isInterface(to) && !TypeMapper.isGoAny(to) && !TypeMapper.isTypeParam(to)

        /** `rt.BoxValue[I](g)`: the box [g] as the interface [to], its value or the nil interface for null (P-226, [boxToIface]). */
        private fun boxValueOf(g: GoExpr, to: GoType, p: SourcePos?): GoExpr = Call(Selector(Ident(imports.use(Templates.RT)), "BoxValue"), listOf(g), targs = listOf(to), pos = p)

        /** `rt.Widen[I](g)`: [g], a value of a type parameter (or an interface value on its way back to one), as the Go type [to] that Kotlin holds there (P-222). */
        private fun ifaceOf(g: GoExpr, to: GoType, p: SourcePos?): GoExpr = Call(Selector(Ident(imports.use(Templates.RT)), "Widen"), listOf(g), targs = listOf(to), pos = p)

        /** `subject == a || subject == b` -> the subject read and the constants; null for any other condition. */
        private fun equalities(c: IrExpression, consts: MutableList<IrExpression>): IrExpression? {
            if (c is IrWhen && c.origin == IrStatementOrigin.OROR && c.branches.size == 2) {
                val l = equalities(c.branches[0].condition, consts) ?: return null
                equalities(c.branches[1].result, consts) ?: return null
                return l
            }
            if (c !is IrCall || c.arguments.size != 2) return null
            consts += c.arguments[1] ?: return null
            return c.arguments[0]
        }

        private fun switchStmt(w: IrWhen): GoStmt? {
            var tag: GoExpr? = null
            val cases = ArrayList<CaseClause>()
            for (b in w.branches) {
                val body = within(w) { block(b.result).stmts }
                if (b is IrElseBranch || b.condition.isTrueConst()) { cases += CaseClause(null, body); continue }
                val consts = ArrayList<IrExpression>()
                val subject = equalities(b.condition, consts) ?: run { unsupported(b, "switch branch condition"); return null }
                if (tag == null) tag = expr(subject) ?: return null
                cases += CaseClause(consts.map { expr(it) ?: return null }, body)
            }
            return Switch(tag = tag, cases = cases, pos = pos(w))
        }

        /**
         * `switch x := v.(type) { case *Num: ...; case *Add, *Neg: ...; default: ... }` (S3-07, WhenLowering). A branch with one type narrows the
         * subject in its body (its reads are the bound variable, see [typeOperator]); a branch that tests an object (`Nil ->`) has its type as
         * the case, and no narrowing, as Kotlin has none for `==`. The binding is named like the subject when it is a plain variable, and is only
         * declared when a body reads it (Go rejects an unused binding).
         *
         * P-216 (Q562): a branch `is T?` (`is Nothing?`: null only) takes a null subject, so its case lists `nil` (`case *Sq, nil:`) and its body does not narrow
         * through the binding (which has the subject's type there; the reads are the smart cast of P-212). Kotlin takes the first branch that matches, so only
         * the first `is T?` lists `nil` (Go allows one `nil` case), and a type that an earlier case lists is dropped (Go rejects a duplicate case; the later
         * branch never sees that type in Kotlin either); a case left with no type is unreachable and dropped.
         *
         * P-351 (Q820): when a branch assigns the subject (a `var`), the binding is a fresh `_t<n>`: named like the subject, it would shadow the variable in
         * every case, so the assignment would write the binding and the variable keep its old value. That branch does not narrow through the binding either
         * (it would read the value from before the assignment); its smart casts assert on the variable (`v.(int)`), which Kotlin only smart-casts where
         * the value assigned last has the type.
         */
        private fun typeSwitchStmt(w: IrWhen): GoStmt? {
            var subject: GoExpr? = null
            var subjectArg: IrExpression? = null
            var subjectSymbol: IrSymbol? = null
            var typeParamCase: IrType? = null // P-218: a case that is a type parameter keeps the subject `any(t)` ([anyOf])
            var unviewed = false // P-208: a branch tests an `Iterable` subject for a class of the program ([unview])
            var unbytes = false // P-235: a branch tests for ByteArray: the subject is `rt.Unbytes` of it ([unbytesCall])
            var narrows = true
            var admitsNull = false // P-216: the branch being read has an `is T?` test
            val structs = ArrayList<GoType.Named>() // P-105: the Go structs of the branch being read, each is the cases `T` and `*T`
            val targets = ArrayList<IrType>() // P-386: the tested types of every branch, for [InterfaceSites.assertable]
            fun types(c: IrExpression, out: MutableList<GoType>): Boolean {
                if (c is IrWhen && c.origin == IrStatementOrigin.OROR && c.branches.size == 2) return types(c.branches[0].condition, out) && types(c.branches[1].result, out)
                val arg: IrExpression
                val type: IrType
                when {
                    c is IrTypeOperatorCall -> { arg = c.argument; type = c.typeOperand }
                    c is IrCall && c.origin == IrStatementOrigin.EQEQ && c.arguments.size == 2 -> {
                        narrows = false
                        arg = c.arguments[0] ?: return false
                        type = c.arguments[1]?.type ?: return false
                    }
                    else -> return false
                }
                if (subject == null) { subject = expr(arg) ?: return false; subjectArg = arg; subjectSymbol = (arg as? IrGetValue)?.symbol }
                if (c is IrTypeOperatorCall && unviews(arg, type)) unviewed = true
                if (c is IrTypeOperatorCall && isByteArray(type)) unbytes = true
                // P-216: `is T?` is `is T` or null, `is Nothing?` null only
                if (c is IrTypeOperatorCall && type.isMarkedNullable()) { admitsNull = true; if (type.makeNotNull().isNothing()) return true }
                val tested = if (c is IrTypeOperatorCall) type.makeNotNull() else type
                if (c is IrTypeOperatorCall) targets += tested
                // P-322: `is PathError` of a GoError subject (its `err` is the Go value), `is Pointer<*>` of a generic Go type: reported as for an `if`
                if (c is IrTypeOperatorCall && (goErrorProblem(c) != null || genericGoTarget(tested))) { unsupported(c, typeOperatorProblem(c)); return false }
                if (TypeMapper.isTypeParam(tested)) typeParamCase = tested
                val st = if (c is IrTypeOperatorCall) structTarget(tested) else null
                if (st != null) { structs += st; out += st; out += GoType.Pointer(st); return true }
                // P-352: `is Number` is the case of every Go type a number has (`case int8, int16, int, int64, float32, float64:`); a case of several types binds the
                // subject's `any`, which is what a `Number` is, so the branch reads the subject as it is (no narrowing)
                if (c is IrTypeOperatorCall && TypeMapper.isNumber(tested)) { out += TypeMapper.numberGoTypes(); return true }
                // P-743: a target without a Go type is a test that is not supported, not only a type that is not; P-742: so is one whose case would take more than Kotlin's test
                if (c is IrTypeOperatorCall && (TypeMapper.map(tested) == null || !exactCase(arg.type, tested))) { unsupported(c, typeOperatorProblem(c)); return false }
                val t = goType(c, tested) ?: return false
                out += t
                return true
            }
            // the subject and the Go types of every branch first: the binding needs both
            val branchTypes = ArrayList<List<GoType>?>()
            val branchNarrows = ArrayList<Boolean>()
            val branchStructs = ArrayList<GoType.Named?>()
            val listed = HashSet<GoType>() // P-216: the types of the cases so far, and NIL_CASE once a case takes null
            var retyped = false // P-216: a case of several types left with one, whose binding Go would type as that one
            for (b in w.branches) {
                if (b is IrElseBranch || b.condition.isTrueConst()) { branchTypes += null; branchNarrows += false; branchStructs += null; continue }
                val tested = ArrayList<GoType>()
                narrows = true
                admitsNull = false
                structs.clear()
                if (!types(b.condition, tested)) return null
                val one = tested.size - structs.size == 1
                if (admitsNull) tested += NIL_CASE
                val ts = tested.distinct().filter { listed.add(it) }
                if (ts.isEmpty()) { branchTypes.add(emptyList()); branchNarrows += false; branchStructs += null; continue }
                if (!one && ts.size == 1 && ts[0] != NIL_CASE) retyped = true
                branchTypes += ts
                branchNarrows += narrows && one && NIL_CASE !in ts
                branchStructs += if (one && NIL_CASE !in ts) structs.singleOrNull() else null
            }
            val sa = subjectArg ?: return null
            // P-386 (Q886): a case that `go vet` rejects on the subject's interface (`case Counted:` of a `Sized`, whose Go `Size` methods differ) switches on `any(s)`;
            // the binding is then a temporary (named like the subject it would be an `any` in the branches that read the subject as it is)
            val vetAny = !unviewed && !unbytes && targets.any { !assertable(sa.type, it) }
            val x = subject?.let { g -> switchOperand(sa, anyOf(sa, g, typeParamCase)) }
                ?.let { g -> if (unviewed) unviewCall(g) else if (unbytes) unbytesCall(g) else if (vetAny) Conversion(GoType.Any(), g, g.pos) else g } ?: return null
            // P-351 (Q820): the branches that assign the subject variable (also inside a lambda or local function of the branch)
            val assigning = w.branches.map { b -> subjectSymbol?.let { assignsSymbol(b.result, it) } == true }
            val bind = (x as? Ident)?.name?.takeIf { !retyped && assigning.none { it } } ?: freshTemp()
            // P-378: the stable property (`h.last`) whose value the subject temporary of `when (h.last)` holds, smart-cast in the branches like the subject
            val subjectAlias = (subjectSymbol?.owner as? IrVariable)?.takeIf { !it.isVar && it.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE }?.initializer?.let { stableProperty(it) }
            val uses = ArrayList<Narrowing>()
            val cases = ArrayList<TypeCase>()
            for ((i, b) in w.branches.withIndex()) {
                val ts = branchTypes[i]
                if (ts != null && ts.isEmpty()) continue // every type of the branch is an earlier case's: Kotlin never takes it
                val local = subjectSymbol
                val st = branchStructs[i]
                val n = if (ts != null && branchNarrows[i] && local != null && !assigning[i]) (if (st != null) Narrowing(freshTemp(), GoType.Pointer(st)).also { it.struct = st } else Narrowing(bind, ts[0])).also { uses += it } else null
                // P-351: a branch that assigns the subject reads no narrowing (its smart casts assert on the variable, which holds the value assigned last),
                // also none of an enclosing `when` on the same subject
                val scoped = local?.takeIf { n != null || assigning[i] }
                val previous = if (scoped != null) (if (n != null) narrowed.put(scoped, n) else narrowed.remove(scoped)) else null
                // P-378: `when (h.last) { is Text -> h.last.start }`: Kotlin smart-casts the stable property that the subject temporary holds, the binding is its value
                val alias = subjectAlias?.takeIf { n != null }
                val previousAlias = if (alias != null) narrowed.put(alias, n!!) else null
                var body = within(w) { block(b.result).stmts }
                if (alias != null) { if (previousAlias == null) narrowed.remove(alias) else narrowed[alias] = previousAlias }
                if (scoped != null) { if (previous == null) narrowed.remove(scoped) else narrowed[scoped] = previous }
                // the struct of the branch (a value or a pointer in the interface) as the pointer that Kotlin reads (P-105)
                if (n?.struct != null && n.used) body = listOf<GoStmt>(Assign(listOf(Ident(n.name, pos(w))), ":=", listOf(Call(Selector(Ident(imports.use(Templates.RT)), "StructPtr"), listOf(Ident(bind, pos(w))), targs = listOf(n.struct!!), pos = pos(w))), pos(w))) + body
                cases += TypeCase(ts, body)
            }
            val used = uses.any { it.used }
            return TypeSwitch(bind = if (used) bind else null, x = x, cases = cases, pos = pos(w))
        }

        /**
         * P-742 (ADR-0068): false when `case T:` takes values that Kotlin's `is T` does not, and the static type of the subject does not rule them out: `T` is
         * Go's `any` without being `Any` (`Comparable<*>`, an erased generic interface), an array (its slice is that of a list too) or `AutoCloseable` / `Closeable`
         * (Go interfaces that every class with a `close()` satisfies). `ByteArray` is supported (P-235).
         */
        private fun exactCase(subject: IrType, t: IrType): Boolean {
            val fq = TypeMapper.fqName(t) ?: return true
            val wider = TypeMapper.isGoAny(t) && !TypeMapper.isAny(t) || Builtins.isArrayClass(fq) && !isByteArray(t) || fq == "kotlin.AutoCloseable" || fq == "kotlin.Closeable"
            // an array subject is a slice, which Go cannot switch on
            return !wider || !Builtins.isArrayClass(fq) && t.classOrNull?.let { subject.isSubtypeOfClass(it) } == true
        }

        private fun IrExpression.isTrueConst(): Boolean = this is IrConst && value == true

        /** P-216: `nil` in the type list of a type switch case (the predeclared identifier, matched by a nil interface value). */
        private val NIL_CASE = GoType.Named(null, "nil")

        // ------------------------------------------------------------ expressions

        /** Null only after a diagnostic: an expression that cannot be generated is reported here at the latest, never dropped. */
        override fun expr(e: IrExpression): GoExpr? {
            val reported = diagnostics.reports
            val g = expr0(e)
            if (g == null && diagnostics.reports == reported) unsupported(e, "${describe(e)} in this place has no Go translation")
            // P-380 (ADR-0056): a read of a fixed-size table where the array itself is not meant (an argument, a receiver of another function, a `range`) is the slice over it
            if (g != null && !fixed.isRaw(e) && fixed.read(e) != null) return Slice(g, pos = g.pos)
            // P-340 (Q793): a Go slice or map that may be nil, read where it may reach a nullable array or collection: the empty one instead of nil
            if (g != null) goNil.writeThroughNullable(e)?.let { unsupported(e, "a Go map or set that may be nil is given to the nullable `$it`, through which it is written: a write into a nil one would be lost in a new map; keep `$it` non-null") }
            if (g != null && goNil.needs(e)) return Call(Selector(Ident(imports.use(Templates.RT)), if (GoNilReads.isMap(e.type)) "OrEmptyMap" else "OrEmpty"), listOf(g), pos = g.pos)
            // the read of a `T?` variable as a `T` (the else branch of an elvis, after a null check): the value of the `Opt` (Q112)
            if (g != null && e is IrGetValue && TypeMapper.isOpt(e.symbol.owner.type) && !TypeMapper.isOpt(e.type)) return Call(Selector(g, "Value", g.pos), pos = g.pos)
            // P-374: the read of a local that holds the results `b, ok` of a call as the `X?` (not a null test or a smart cast, which read `ok` and `b`): their Opt
            if (g != null && e is IrGetValue && e.type.isMarkedNullable()) splitLookups[e.symbol]?.takeIf { it.results }?.let { return optPtr(splitOptRead(it, g)) }
            // P-487: the read of a parameter that has the `rt.Opt[U]` of the member its function overrides: the Kotlin type `U?`, as the result of a call ([optResult])
            if (g != null && e is IrGetValue) optOverride(e.symbol.owner)?.let { u -> return optOverrideRead(g, u, e.type) }
            // P-348: the read of an `rt.Opt[X]` local, parameter, field or result is the box that a `Segment?` is everywhere else (`o.Ptr()`, [OptReads] takes it back
            // where the use reads the Opt); read as the non-null `X` (a type the IR put on the read) it is the value
            if (g != null && optRead(e)) return if (e.type.isMarkedNullable()) optPtr(g) else Call(Selector(g, "Value", g.pos), pos = g.pos)
            return g
        }

        private fun expr0(e: IrExpression): GoExpr? {
            val p = pos(e)
            return when (e) {
                is IrConst -> const(e)
                is IrStringConcatenation -> stringConcat(e, p)
                is IrGetEnumValue -> if (TypeMapper.isRtEnum(e.type)) Selector(Ident(rtEnumPackage(e.type)), TypeMapper.rtEnumEntryName(e.type, e.symbol.owner.name.asString()), p) else classes.enumValue(e)
                // P-419: the `[]byte` field of a ByteArray property of a tagged class is read as the `[]int8` view ([TaggedBytes])
                is IrGetField -> if (isInstanceField(e.symbol.owner)) classes.fieldTarget(e)?.let { g -> if (classes.taggedBytes.isField(e.symbol.owner)) TaggedBytes.view(g, imports.use(Templates.RT)) else optFieldType(e)?.let { u -> optValue(g, u) } ?: unitRead(e, g) } else packageVariable(e, e.symbol.owner)?.let { QualifiedName.expr(it, p) }
                is IrGetObjectValue -> if (TypeMapper.isUnit(e.type)) CompositeLit(GoType.Struct(), emptyList(), p) else classes.objectValue(e) // `Unit` as a value is `struct{}{}` (D9)
                is IrVararg -> varargValue(e, p)
                is IrGetValue -> if ((e.symbol.owner as? IrVariable)?.isLateinit == true) {
                    (classes.capturedRead(e, e.symbol.owner) ?: local(e, e.symbol.owner)?.let { Ident(it, p) })?.let { lateinitCall(it, "Get", listOf(BasicLit.string(e.symbol.owner.let { d -> (d as IrVariable).name.asString() }, p)), p) }
                } else classes.capturedRead(e, e.symbol.owner) ?: if (e.symbol.owner.let { it is org.jetbrains.kotlin.ir.declarations.IrValueParameter && it.kind == IrParameterKind.DispatchReceiver }) {
                    classes.thisValue(e.symbol.owner as org.jetbrains.kotlin.ir.declarations.IrValueParameter, e) ?: run { unsupported(e, "this of a class that is not generated"); null }
                } else if (lists.isPrivate(e.symbol)) { unsupported(e, "list ${e.symbol.owner.name} used as a MutableList value here (it is a plain slice, not a boxed list; copy it with toList() or pass it as a List)"); null } else local(e, e.symbol.owner)?.let { goErrorRead(e.symbol.owner, Ident(it, p)) }?.let { g -> goFuncLocals[e.symbol]?.let { goCalls.goFuncRead(g, it, e.type, e) } ?: g }?.let { unitRead(e, it) }
                is IrCall -> (presets[e] ?: call(e))?.let { unitRead(e, optResult(e, it)) }
                is IrConstructorCall -> constructorCall(e)
                is IrFunctionExpression -> funcLit(e.function)
                is IrFunctionReference -> functionReference(e)?.let { unitRead(e, it) }
                is IrBlock -> when (e.origin) {
                    IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE -> adaptedReference(e)
                    GoktOrigins.INIT_FUNC -> initFunc(e)
                    IrStatementOrigin.OBJECT_LITERAL -> { unsupported(e, "an anonymous object in this place"); null }
                    else -> { unsupported(e, "${describe(e)} in this place has no Go translation"); null }
                }
                is IrWhen -> logical(e)
                is IrTypeOperatorCall -> typeOperator(e)
                else -> { unsupported(e, "${describe(e)} in this place has no Go translation"); null }
            }
        }

        /**
         * `is`, `!is`, `as`, `as?` and the implicit cast of a smart cast (S3-06, S3-08, ADR-0002). The operand is a Go interface value: `Any`, an
         * interface or an open class of the user's code, or a Go interface. The target is a primitive (`Int`, `String`, ...), `Any`, a class or interface of the
         * user's code, or a non-generic Go class or interface (P-105 [structTarget], P-322 [goTypeTarget]). `x is T` is `rt.Is[T](x)`; `x as T` is `rt.As[T](x, "T")`, which panics with the ClassCastException message (ADR-0005); `x as? T` is
         * `rt.AsOrNil[T](x)`, or `rt.AsPtrOrNil[T](x)` (the box `*T`) for a primitive, or `rt.AsOpt[T](x)` (the `rt.Opt[T]`) for a type parameter `T` (P-177); a smart cast is the assertion `x.(T)`, or the narrowed temporary
         * of an `if` ([guarded]). An implicit cast to the Go type that the operand already has (a null check's smart cast) is the operand itself.
         */
        private fun typeOperator(e: IrTypeOperatorCall): GoExpr? {
            val p = pos(e)
            val arg = e.argument
            // P-344: `x as T` that a dominating `x is T` guarantees ([GuaranteedCasts]) is the smart cast it is: the narrowed temporary, the binding of a type
            // switch or `x.(T)`, not the checked `rt.As[T](x, "T")`
            if (e.operator == IrTypeOperator.CAST && e in guaranteedCasts && smartCastable(e))
                return typeOperator(IrTypeOperatorCallImpl(e.startOffset, e.endOffset, e.type, IrTypeOperator.IMPLICIT_CAST, e.typeOperand, arg))
            // the smart cast of a `T?` of a generic declaration (after a null check) reads the value out of the `Opt` (Q112)
            if (TypeMapper.isOpt(arg.type) && (e.operator == IrTypeOperator.IMPLICIT_CAST || e.operator == IrTypeOperator.CAST)) {
                // P-587: the cast that the inliner leaves of an `S?` to the `T` of the call, `S : T`: for Go another type
                val widened = boundedValue(arg.type, e.typeOperand)
                if (TypeMapper.isOpt(e.typeOperand)) return if (widened) toOpt(arg, TypeMapper.optBase(e.typeOperand)) else expr(arg)
                if (widened && e.operator == IrTypeOperator.IMPLICIT_CAST) return exprAs(arg, e.typeOperand)
                if (TypeMapper.isTypeParam(e.typeOperand)) return expr(arg)?.let { Call(Selector(it, if (e.operator != IrTypeOperator.CAST) "Value" else if (TypeMapper.takesNullable(e.typeOperand)) "Cast" else "Get", p), pos = p) }
            }
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && !TypeMapper.isOpt(e.typeOperand) && boundedValue(arg.type, e.typeOperand)) return exprAs(arg, e.typeOperand)
            // the inliner casts a `T` (or `null`) to the `T?` of the inlined function's result: that is the `Opt` of it
            if (TypeMapper.isOpt(e.typeOperand) && !TypeMapper.isOpt(arg.type) && e.operator == IrTypeOperator.IMPLICIT_CAST) return toOpt(arg, TypeMapper.optBase(e.typeOperand))
            when (e.operator) {
                IrTypeOperator.IMPLICIT_COERCION_TO_UNIT -> return expr(arg)
                IrTypeOperator.SAM_CONVERSION -> return classes.samConversion(e, samValue(e, arg) ?: return null)
                IrTypeOperator.IMPLICIT_CAST, IrTypeOperator.CAST, IrTypeOperator.SAFE_CAST, IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF -> {}
                else -> { unsupported(e, typeOperatorProblem(e)); return null }
            }
            // P-767: after `es = es.filter { }` a `var es: Collection<Map.Entry<K, V>>` is read as the `List` it holds: `[]rt.Entry[K, V](es)`, the same slice, compared as a list
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && entriesOf(arg.type, e.typeOperand)) return Conversion(goType(e, e.typeOperand) ?: return null, expr(arg) ?: return null, p)
            // P-720: a `T` of a stdlib bound, where the bound is expected (`t.iterator()`, `list.sortedWith(t)`): Go takes the `T`, its constraint is that `rt` interface
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && StdlibBounds.isBoundOf(arg.type, e.typeOperand)) return exprAs(arg, e.typeOperand)
            // P-699: the result of an `iterator()` with its own iterator class, which Go declares as `rt.Iterator[E]` ([CovariantIteratorLowering]): `x.(*MyIterator)`
            // P-722: also a stdlib result (`r.Iterator().(rt.ListIterator[int])`)
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.isIterator(arg.type) && (TypeMapper.userClass(e.typeOperand) != null ||
                    arg is IrCall && arg.symbol.owner.name.asString() == "iterator" && StdlibMembers.overridesIterator(arg.symbol.owner) && TypeMapper.isIterator(e.typeOperand))) {
                val x = expr(arg) ?: return null
                // P-723: a variable of a wider element type (`Iterator<Number>` after `v = MyIterator()`) holds the view `rt.WidenIterator`, the class is behind it
                return TypeAssert(if (userIterableWidens(e.typeOperand, arg.type)) unviewCall(x) else x, goType(e, e.typeOperand) ?: return null, p)
            }
            // `return null` of an inlined function: the null constant keeps its own type (`nil`, typed by where it goes)
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && arg.type.classFqName?.asString() == "kotlin.Nothing") return expr(arg)
            // P-244: the smart cast of a map lookup that is `v, ok := m[k]` reads `v`
            // (P-374: of the results `b, ok` only the smart cast to `X` itself; any other cast reads their `X?`, `rt.MakeOpt(b, ok)`)
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && arg is IrGetValue) splitLookups[arg.symbol]?.takeIf { !it.results || smartCastOf(e, arg) }?.value?.let { return Ident(local(arg, arg.symbol.owner) ?: return null, p) }
            // a smart cast inside the branch of an `if (a is T)`: the narrowed temporary (S3-08)
            // (P-378: also of a stable property, `if (h.last is Text)`; Kotlin smart-casts only a read whose value cannot have changed)
            if (e.operator == IrTypeOperator.IMPLICIT_CAST) {
                val key: Any? = if (arg is IrGetValue) arg.symbol else stableProperty(arg)
                key?.let { narrowed[it] }?.takeIf { it.type == TypeMapper.map(e.typeOperand) }?.let { n -> n.used = true; return Ident(n.name, p) }
            }
            // P-409 (Q841): a Go interface test or cast of a value that may hold a GoError also looks into the GoError
            if (InterfaceSites.unwrapsGoError(e)) return goErrorUnwrap(e)
            val from = TypeMapper.map(arg.type)
            val target = TypeMapper.map(e.typeOperand)
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && from != null && from == target) return expr(arg)
            // P-744: the smart cast of a `Result` variable after an assignment (`Result<Double>` of a `var v: Result<Number?>`), or the cast that the inliner leaves of a
            // wider parameter: a new `Result` of the other value type
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && resultWidens(arg.type, e.typeOperand)) return resultWiden(expr(arg) ?: return null, arg.type, e.typeOperand, e, smartCast = true)
            // P-781: the smart cast after an assignment to other type arguments, where WiderClassArguments did not find the use of the declared ones; and a cast that the inliner leaves to a wider type
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && castsArgumentDown(arg.type, e.typeOperand)) { unsupported(e, WiderClassArguments.smartCastProblem(arg.type, e.typeOperand)); return null }
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && classWidens(arg.type, e.typeOperand)) { classProblem(e, arg.type, e.typeOperand); return null }
            // P-784: the smart cast of an array variable to other elements after an assignment: what is read has the cast where WiderClassArguments could move it there
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && arrayWidens(arg.type, e.typeOperand)) { arrayProblem(e, arg.type, e.typeOperand); return null }
            // P-680 (Q1241): `x?.isEmpty()` of an `Array<T>?` casts to `Array<*>` what Kotlin knows is not null: the slice itself, as a nil one is null (P-166)
            // (P-672: and of a receiver that is not nullable, `a.isNullOrEmpty()`)
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.map(arg.type.makeNotNull()) is GoType.Slice && arg.type.classFqName == e.typeOperand.classFqName &&
                Builtins.isArrayClass(arg.type.classFqName!!.asString())) return expr(arg)
            // P-651: the smart cast of a `Chan<T>?` to the `SendChan<T>` / `RecvChan<T>` that a receiver needs (`ch?.trySend(v)`): Go takes a `chan T` where it takes either direction
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && from is GoType.Chan && target is GoType.Chan && from.dir == ChanDir.BOTH && from.elem == target.elem) return expr(arg)
            // P-259: the smart cast of a `MutableList<T>?` (the box `*[]T`) to the read-only `List<T>` that a receiver needs (`m[k]?.distinct()`): the slice in the box,
            // which Kotlin knows is not null there; a cast to `List<T>?` is the slice or nil (ADR-0019). Other element types fall through to the diagnostic below.
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.isMutableListOrNullable(arg.type) && TypeMapper.isSliceViewOrNullable(e.typeOperand) &&
                TypeMapper.map(e.typeOperand.makeNotNull()).let { it != null && it == TypeMapper.map(arg.type.makeNotNull()).let { b -> (b as? GoType.Pointer)?.elem } }) {
                if (!arg.type.isMarkedNullable()) return listValue(arg)
                val box = expr(arg) ?: return null
                return if (e.typeOperand.isMarkedNullable()) Call(Selector(Ident(imports.use(Templates.RT)), "ListOrNil"), listOf(box), pos = p) else Star(box, p)
            }
            // the smart cast of a nullable value type (`if (n != null) n + 1`): the box is read (S3-09)
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && from is GoType.Pointer && from.elem == target && TypeMapper.isBoxed(arg.type)) return Star(expr(arg) ?: return null, p)
            // P-222: the smart cast of an interface or `Any?` value to a type parameter that may be a typed nil or a box ([erasesOperand]: `n = t`, then `n` is a `T`) is
            // `rt.Widen[T](n)`: the value went into the interface as Kotlin holds it ([typeParamToIface], P-219's `rt.Erase`), the nil interface for null and the value
            // of a box, so the way back is the typed nil `(*Tag)(nil)` for nil and the box again for a value, where the assertion `n.(T)` would panic
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.isTypeParam(e.typeOperand) && !TypeMapper.isOpt(e.typeOperand) && erasesOperand(e.typeOperand) &&
                (TypeMapper.isInterface(arg.type) || TypeMapper.isGoAny(arg.type)) && !TypeMapper.isTypeParam(arg.type)) {
                return ifaceOf(expr(arg) ?: return null, target ?: return null, p)
            }
            // P-235: `bytes as Any` (`as Any?`, `as? Any`; also `ptr(bytes)`, a list or map of ByteArrays) is the `[]byte` view that Go reads in an `any` ([bytesToAny]);
            // `n as Any` of a `ByteArray?` that is null is the NullPointerException of `rt.As`
            if ((e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.SAFE_CAST || e.operator == IrTypeOperator.IMPLICIT_CAST) && TypeMapper.isAny(e.typeOperand) && holdsBytes(arg.type)) {
                val v = bytesToAny(expr(arg) ?: return null, arg.type, p) ?: return null
                return if (e.operator == IrTypeOperator.CAST && !e.typeOperand.isMarkedNullable() && arg.type.isMarkedNullable())
                    Call(Selector(Ident(imports.use(Templates.RT)), "As"), listOf(v, BasicLit.string("Any", p)), targs = listOf(GoType.Any()), pos = p) else v
            }
            // P-270: `attr as Any` (`as Any?`, `as? Any`, the implicit cast) of a Go struct whose methods take the value is the struct value, as wherever it becomes an `any`
            // ([structIntoAny]); `n as Any` of a null `Attr?` is the NullPointerException of `rt.As`
            if ((e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.SAFE_CAST || e.operator == IrTypeOperator.IMPLICIT_CAST) && TypeMapper.isAny(e.typeOperand) && sendsStructValue(arg)) {
                val v = structValue(arg, e.typeOperand) ?: return null
                return if (e.operator == IrTypeOperator.CAST && !e.typeOperand.isMarkedNullable() && arg.type.isMarkedNullable())
                    Call(Selector(Ident(imports.use(Templates.RT)), "As"), listOf(v, BasicLit.string("Any", p)), targs = listOf(GoType.Any()), pos = p) else v
            }
            // P-462: a test or cast of a function value to `Any`: the static types decide
            if (e.operator != IrTypeOperator.IMPLICIT_CAST && (FuncTypes.isFunctionType(arg.type) || TypeMapper.isStdlibReference(arg.type)) && TypeMapper.isAny(e.typeOperand)) return functionOperand(e)
            // P-235: a test or cast of a ByteArray to ByteArray or `Any`: the static types decide
            if (e.operator != IrTypeOperator.IMPLICIT_CAST && isByteArray(arg.type) && (isByteArray(e.typeOperand) || TypeMapper.isAny(e.typeOperand))) byteArrayOperand(e)?.let { return it }
            // `x as Any` (or the implicit cast of an interface value to Any) of a value that is not null: the value itself (an `any` holds it)
            if ((e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.IMPLICIT_CAST) && TypeMapper.isAny(e.typeOperand) && !arg.type.isMarkedNullable() && !TypeMapper.isBoxed(arg.type)) {
                // P-218: a `T` that may hold a typed nil or a box ([erasesOperand]) is its `rt.Erase`; `t as Any` is the NullPointerException of `rt.As` for null
                // P-392: an untyped constant keeps its Kotlin type ([typedForAny]: `3L as Any` is `int64(3)`, which the `any` holds)
                if (!erasesOperand(arg.type)) {
                    val value = typedForAny(arg, expr(arg) ?: return null)
                    // P-680: `"s" as Any?` is a value that Kotlin lets you compare with null, which Go allows of an interface only
                    return if (e.operator == IrTypeOperator.CAST && e.typeOperand.isMarkedNullable() && !TypeMapper.isNilable(arg.type)) Conversion(GoType.Any(), value, p) else value
                }
                if (e.operator == IrTypeOperator.IMPLICIT_CAST) return eraseCall(expr(arg) ?: return null)
            }
            // P-447 (NG-009): the smart cast of a nullable reference to `Any` (`addr?.toString()` of a Go interface reads the not-null `addr` as the `Any` that declares toString) is the
            // value itself as well, not the assertion `addr.(any)`, which would lose the methods of its Go type
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.isAny(e.typeOperand) && !e.typeOperand.isMarkedNullable() && arg.type.isMarkedNullable() && TypeMapper.isNilable(arg.type) &&
                !TypeMapper.isBoxed(arg.type) && !TypeMapper.isOpt(arg.type) && !TypeMapper.isTypeParam(arg.type)) return expr(arg)
            if (e.operator != IrTypeOperator.IMPLICIT_CAST && TypeMapper.isErased(e.typeOperand) && !TypeMapper.hasErasedInterface(e.typeOperand)) {
                staticUpcast(e)?.let { return it.expr }
                unsupported(e, typeOperatorProblem(e)); return null
            }
            // `x is Pair<*, *>` (S3-27): Kotlin erases the type arguments of a tuple too, so the test is the class: the marker method of rt (rt/tuples.go)
            if ((e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF) && TypeMapper.isTuple(e.typeOperand)) {
                val rt = Ident(imports.use(Templates.RT))
                val value = expr(arg) ?: return null
                val test = Call(Selector(rt, if (e.typeOperand.classFqName?.asString() == "kotlin.Pair") "IsPair" else "IsTriple"), listOf(value), pos = p)
                val answer = if (e.typeOperand.isMarkedNullable()) Binary("||", Binary("==", value, Ident("nil", p), p), test, p) else test
                return if (e.operator == IrTypeOperator.NOT_INSTANCEOF) Unary("!", answer, p) else answer
            }
            goErrorUpcast(e)?.let { return it }
            // P-540: a Go class tested for or cast to a Go interface: the stubs know the answer
            GoClassCast.of(e)?.let { return goClassCast(e, it) }
            // `x is T` of a value whose static type is a user class: the static types decide the answer, so no run-time test (S3-21, Q110)
            if (e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF) staticTypeTest(e)?.let { return it }
            // P-184 (Q517): an operand of a primitive or `String` type, a box of one, or `null` (a reified cast after inlining): the static types decide
            if (e.operator != IrTypeOperator.IMPLICIT_CAST && !TypeMapper.isTypeParam(e.typeOperand)) valueOperand(arg)?.let { return valueOperandOperator(e, it) }
            // P-737: `as` / `as?` of an operand of a final class that the types decide, and that is refused or wrong as a run-time cast
            if (e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.SAFE_CAST) {
                // P-781: `b as Box<Shape>` of a `Box<Sq>` always succeeds on the JVM, a Go assertion never does
                upcastValue(e)?.takeIf { classWidens(it.type, e.typeOperand) }?.let { classProblem(e, it.type, e.typeOperand); return null }
                if (castsArgumentDown(arg.type, e.typeOperand)) {
                    val (wide, narrow) = typeText(arg.type) to typeText(e.typeOperand)
                    unsupported(e, "a cast of ${article(wide)} to $narrow (Go has no variance: the object has the type arguments of $wide, so the cast would fail; cast what is read from it)")
                    return null
                }
                finalClassCast(e)?.let { return it.expr }
            }
            // P-352: `is Number`, `as Number`, `as? Number` and the smart cast to `Number` of an `Any`, an interface value or a type parameter: the rt tests and casts of rt/number.go
            if (TypeMapper.isNumber(e.typeOperand)) {
                val x = castOperand(arg, expr(arg) ?: return null, e.typeOperand)
                // a cast of a value that Kotlin already types as a `Number` (`(x as Number)` after `x is Number` smart-cast it) cannot fail: the operand
                val proven = TypeMapper.isNumber(arg.type) && (!arg.type.isMarkedNullable() || e.typeOperand.isMarkedNullable() || e.operator == IrTypeOperator.SAFE_CAST)
                return if (e.operator == IrTypeOperator.IMPLICIT_CAST || (proven && (e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.SAFE_CAST))) x else numberCast(e, x)
            }
            // `x as T` / `x as? T` of a non-null operand whose static type is already a subtype of `T` (P-157: a reified `T` substituted by the type of the smart-cast operand): the value, no assertion
            // (P-582: `x as T?`, `x as? T` of a value class or an enum is the box of the value)
            if ((e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.SAFE_CAST) && !arg.type.isMarkedNullable() && from != null) {
                val t = e.typeOperand.makeNotNull()
                if (from == TypeMapper.map(t) && TypeMapper.userClass(arg.type)?.let { operand -> TypeMapper.userClass(t)?.let { isSubclass(operand, it) } } == true) {
                    val x = expr(arg) ?: return null
                    val boxed = (e.operator == IrTypeOperator.SAFE_CAST || e.typeOperand.isMarkedNullable()) && TypeMapper.isBoxed(t.makeNullable())
                    return if (boxed) Call(Selector(Ident(imports.use(Templates.RT)), "Ptr"), listOf(x), pos = p) else x
                }
            }
            // P-778: a `var q: List<Shape>` after `q = squares`, read as a `List<Sq>`: a copy of the narrower elements, `rt.WidenList[*Sq](q)`
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && readsNarrower(e) && TypeMapper.isSliceViewOrNullable(arg.type) && listWidens(arg.type, e.typeOperand) && !elementWidenProblem(listElem(arg.type)!!, listElem(e.typeOperand)!!)) return listWiden(arg, e.typeOperand)
            // P-778: a `var q: Iterable<Int?>` after `q = ints` holds a `rt.SliceIterable[*int]`, which is no list of `Int`
            if (e.operator == IrTypeOperator.IMPLICIT_CAST && readsNarrower(e) && TypeMapper.isIterable(arg.type)) { unsupported(e, typeOperatorProblem(e)); return null }
            // P-334 (MK-19): a cast to `List<E>` takes the slice of a read-only list and the box of a MutableList
            listCast(e)?.let { return it }
            // `x is T?` / `x as T?` (Q96): null passes, anything else is tested or cast as `T`
            if (e.typeOperand.isMarkedNullable() && (e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF || e.operator == IrTypeOperator.CAST)) {
                val plain = IrTypeOperatorCallImpl(e.startOffset, e.endOffset, e.type, e.operator, e.typeOperand.makeNotNull(), arg)
                val goT = operatorTarget(plain) ?: return upcastToAny(e)
                val rt = Ident(imports.use(Templates.RT))
                val x = unview(arg, castOperand(arg, expr(arg) ?: return null, plain.typeOperand), plain.typeOperand)
                // P-322: a Go struct is in an interface as a value or a pointer (P-105): `rt.IsStructOrNil[T]`, `rt.AsStructOrNilCast[T]` take both
                val st = structTarget(plain.typeOperand)
                val cast = when {
                    // P-177: `x as T?` of a type parameter `T` of a generic declaration is a `T?`, an `rt.Opt[T]` (Q112)
                    TypeMapper.isOpt(e.typeOperand) -> "AsOptCast"
                    st != null -> "AsStructOrNilCast"
                    // P-226: a value class is held in an interface as its value (`rt.BoxValue`), so `n as Label?` boxes it again, as for a primitive; P-322: the same
                    // for a named non-struct Go type (`as MapClaims?` is the box `*jwt.MapClaims`)
                    TypeMapper.isPrimitive(plain.typeOperand) || TypeMapper.isValueClass(plain.typeOperand) || TypeMapper.isGoValueClass(plain.typeOperand) -> "AsPtrOrNilCast"
                    else -> "AsOrNilCast"
                }
                val testName = if (st != null) "IsStructOrNil" else "IsOrNil"
                val targ = st ?: goT
                return when (e.operator) {
                    IrTypeOperator.INSTANCEOF -> Call(Selector(rt, testName), listOf(x), targs = listOf(targ), pos = p)
                    IrTypeOperator.NOT_INSTANCEOF -> Unary("!", Call(Selector(rt, testName), listOf(x), targs = listOf(targ), pos = p), p)
                    else -> Call(Selector(rt, cast), listOf(x, BasicLit.string(TypeMapper.describe(plain.typeOperand), p)), targs = listOf(targ), pos = p)
                }
            }
            val goTarget = operatorTarget(e) ?: return upcastToAny(e)
            // P-212 (Q559): the smart cast of a value that may be null to a nullable target (`if (s !is Sq?) return`, then `s` is a `Sq?`) keeps null: a Go type
            // assertion panics on a nil interface, so it is the cast of `as Sq?`, nil for nil (any other value passes, Kotlin checked the type; should an unchecked
            // generic cast have let another type through, it is the ClassCastException that the JVM's checkcast throws, not a silent null)
            val keepsNull = e.operator == IrTypeOperator.IMPLICIT_CAST && e.typeOperand.isMarkedNullable() && (arg.type.isMarkedNullable() || TypeMapper.isTypeParam(arg.type))
            structTarget(e.typeOperand)?.let { st ->
                val sx = castOperand(arg, expr(arg) ?: return null, e.typeOperand)
                val srt = Ident(imports.use(Templates.RT))
                fun call(name: String, vararg args: GoExpr) = Call(Selector(srt, name), args.toList(), targs = listOf(st), pos = p)
                return when (e.operator) {
                    IrTypeOperator.INSTANCEOF -> call("IsStruct", sx)
                    IrTypeOperator.NOT_INSTANCEOF -> Unary("!", call("IsStruct", sx), p)
                    IrTypeOperator.SAFE_CAST -> call("AsStructOrNil", sx)
                    else -> if (keepsNull) call("AsStructOrNil", sx) else call("AsStruct", sx, BasicLit.string(TypeMapper.describe(e.typeOperand), p))
                }
            }
            // the operand of a type parameter type is converted to `any` first: Go asserts only on interface values
            val x = unview(arg, castOperand(arg, expr(arg) ?: return null, e.typeOperand), e.typeOperand)
            val rt by lazy { Ident(imports.use(Templates.RT)) } // only the run-time tests import rt (a smart cast is an assertion)
            // P-369: `rt.Is` / `rt.As` / `rt.AsOrNil` are the plain, inlined Go assertion; a target that is a type parameter or ByteArray also accepts the `[]byte` view of an
            // array in the `any` (P-235): the `View` forms
            val view = if (TypeMapper.isTypeParam(e.typeOperand) || isByteArray(e.typeOperand)) "View" else ""
            return when (e.operator) {
                IrTypeOperator.INSTANCEOF -> Call(Selector(rt, "Is$view"), listOf(x), targs = listOf(goTarget), pos = p)
                IrTypeOperator.NOT_INSTANCEOF -> Unary("!", Call(Selector(rt, "Is$view"), listOf(x), targs = listOf(goTarget), pos = p), p)
                IrTypeOperator.SAFE_CAST ->
                    // P-226: the box of a value class; P-322: of a named non-struct Go type (`as? MapClaims` is a `*jwt.MapClaims`, null when the value is another type)
                    if (TypeMapper.isPrimitive(e.typeOperand) || TypeMapper.isValueClass(e.typeOperand) || TypeMapper.isGoValueClass(e.typeOperand)) Call(Selector(rt, "AsPtrOrNil"), listOf(x), targs = listOf(goTarget), pos = p)
                    // P-177 (GK-048): `x as? T` of a type parameter `T` (the Go copy of an inline reified member of a generic class) is a `T?`, an `rt.Opt[T]` (Q112);
                    // `rt.AsOrNil` would give a `T`, and the zero value instead of null for an `Int` argument
                    else if (TypeMapper.isOpt(e.type)) Call(Selector(rt, "AsOpt"), listOf(x), targs = listOf(goTarget), pos = p)
                    else Call(Selector(rt, "AsOrNil$view"), listOf(x), targs = listOf(goTarget), pos = p)
                // P-582: null passes an unchecked `x as T` whose `T` may be a nullable type, `rt.AsParam`
                IrTypeOperator.CAST -> Call(Selector(rt, if (TypeMapper.takesNullable(e.typeOperand)) "AsParam" else "As$view"), listOf(x, BasicLit.string(TypeMapper.describe(e.typeOperand), p)), targs = listOf(goTarget), pos = p)
                // P-212: `rt.AsOrNilCast[*Sq](s, "Sq")`, nil for nil (a nullable primitive target, `Int?`, is no target of [operatorTarget]); P-226: the smart cast to a
                // nullable value class (`n = l`, then `n` is a `Label?`) boxes the value that the interface holds again, `rt.AsPtrOrNilCast[Label](n, "Label")`
                else -> if (keepsNull && (TypeMapper.isValueClass(e.typeOperand.makeNotNull()) || TypeMapper.isGoValueClass(e.typeOperand)))
                        Call(Selector(rt, "AsPtrOrNilCast"), listOf(x, BasicLit.string(TypeMapper.describe(e.typeOperand.makeNotNull()), p)), targs = listOfNotNull(TypeMapper.map(e.typeOperand.makeNotNull())), pos = p)
                    else if (keepsNull) Call(Selector(rt, "AsOrNilCast"), listOf(x, BasicLit.string(TypeMapper.describe(e.typeOperand.makeNotNull()), p)), targs = listOf(goTarget), pos = p)
                    else TypeAssert(if (isByteArray(e.typeOperand)) unbytesCall(x) else vetOperand(arg, e.typeOperand, x), goTarget, p)
            }
        }

        /**
         * P-680 (Q810): a test or cast to `Any` of an operand that no run-time test takes (a collection, an array): the static types decide, so it is the value as an `any`
         * (nil for null, as an upcast writes it). Anything else is reported.
         */
        private fun upcastToAny(e: IrTypeOperatorCall): GoExpr? {
            val arg = e.argument
            if (!TypeMapper.isAny(e.typeOperand)) {
                finalNullTest(e)?.let { return it.expr }
                staticUpcast(e)?.let { return it.expr }
                unsupported(e, typeOperatorProblem(e)); return null
            }
            if (e.operator == IrTypeOperator.IMPLICIT_CAST) return exprAs(arg, e.typeOperand.makeNullable())
            return operandOfAny(e) { exprAs(arg, e.typeOperand.makeNullable()) }
        }

        /**
         * P-776: the argument of an `as` / `as?` [e] to a supertype of its static type, which always succeeds (`listOf(1) as Iterable<Int>`); null for any other expression.
         */
        private fun upcastValue(e: IrExpression): IrExpression? {
            if (e !is IrTypeOperatorCall || e.operator != IrTypeOperator.CAST && e.operator != IrTypeOperator.SAFE_CAST) return null
            return e.argument.takeIf { isUpcast(it.type.makeNotNull(), e.typeOperand.makeNotNull()) }
        }

        /** True when a value of the Kotlin type [from] is one of [to] by the declarations alone: the class or a supertype of it, the type arguments by their variance. */
        private fun isUpcast(from: IrType, to: IrType): Boolean {
            if (from == to || from == TypeMapper.unitResult && to.isUnit()) return true
            if (from.isMarkedNullable() && !to.isMarkedNullable()) return false
            val target = to.classOrNull?.takeIf { it.isBound }?.owner ?: return false
            if (TypeMapper.isAny(to)) return true
            val own = generics.supertypeOf(from.makeNotNull(), target) as? IrSimpleType ?: return false
            val wanted = (to as? IrSimpleType)?.arguments ?: return false
            return own.arguments.size == wanted.size && wanted.indices.all { i ->
                val w = wanted[i] as? IrTypeProjection ?: return@all true
                val a = (own.arguments[i] as? IrTypeProjection)?.type ?: return@all false
                when (if (w.variance != Variance.INVARIANT) w.variance else target.typeParameters[i].variance) {
                    Variance.OUT_VARIANCE -> isUpcast(a, w.type)
                    Variance.IN_VARIANCE -> isUpcast(w.type, a)
                    else -> a == w.type
                }
            }
        }

        /** The casts that [staticUpcast] wrote as their argument, for [goValueType]; any other cast to a supertype has the Go type of its target. Lookups only. */
        private val staticUpcasts = HashSet<IrTypeOperatorCall>()

        /**
         * P-776: a cast to a supertype that the types decide is the value as a variable of that type ([exprAs]), evaluated once; `null as Iterable<Int>` is the
         * NullPointerException of `x!!`. Null when [e] is no such cast: the caller reports it.
         */
        private fun staticUpcast(e: IrTypeOperatorCall): Decided? {
            val arg = upcastValue(e) ?: return null
            staticUpcasts += e
            val target = e.typeOperand.makeNotNull()
            if (e.operator == IrTypeOperator.SAFE_CAST || e.typeOperand.isMarkedNullable()) return Decided(exprAs(arg, target.makeNullable()))
            if (!arg.type.isMarkedNullable()) return Decided(exprAs(arg, target))
            val value = exprAs(arg, target.makeNullable()) ?: return Decided(null)
            return Decided(Call(Selector(Ident(imports.use(Templates.RT)), notNilHelper(target.makeNullable())), listOf(value), pos = pos(e)))
        }

        /**
         * P-409 (Q841): `is`, `!is`, `as`, `as?` and the smart cast of [e], a Go interface `I` tested on a value that may hold a GoError
         * ([InterfaceSites.unwrapsGoError]): `rt.IsGo[I](x)`, `!rt.IsGo[I](x)`, `rt.AsGo[I](x, "I")` (also the smart cast, which reads the Go error where the test
         * found it, outside of a narrowing `if`), `rt.AsGoOrNil[I](x)`; for `I?` `rt.IsGoOrNil[I](x)`, `rt.AsGoOrNilCast[I](x, "I")`, and the smart cast to `I?`
         * of a value that may be null the latter (nil stays nil). The value is tested first, then the Go error inside a GoError; a failure is the exception of
         * `rt.As` on the value. The narrowing `if` binds `rt.IsGoV` instead ([narrowingAssertion]).
         */
        private fun goErrorUnwrap(e: IrTypeOperatorCall): GoExpr? {
            val p = pos(e)
            val arg = e.argument
            val nullable = e.typeOperand.isMarkedNullable()
            val target = e.typeOperand.makeNotNull()
            val goT = TypeMapper.map(target) ?: run { unsupported(e, typeOperatorProblem(e)); return null }
            val x = castOperand(arg, expr(arg) ?: return null, target)
            val rt = Ident(imports.use(Templates.RT))
            fun test(name: String) = Call(Selector(rt, name), listOf(x), targs = listOf(goT), pos = p)
            fun cast(name: String) = Call(Selector(rt, name), listOf(x, BasicLit.string(TypeMapper.describe(target), p)), targs = listOf(goT), pos = p)
            return when (e.operator) {
                IrTypeOperator.INSTANCEOF -> test(if (nullable) "IsGoOrNil" else "IsGo")
                IrTypeOperator.NOT_INSTANCEOF -> Unary("!", test(if (nullable) "IsGoOrNil" else "IsGo"), p)
                IrTypeOperator.SAFE_CAST -> test("AsGoOrNil")
                IrTypeOperator.CAST -> cast(if (nullable) "AsGoOrNilCast" else "AsGo")
                // the smart cast: to `I?` of a value that may be null keeps null (as [typeOperator]'s keepsNull)
                else -> cast(if (nullable && arg.type.isMarkedNullable()) "AsGoOrNilCast" else "AsGo")
            }
        }

        /**
         * The Go assertion of the narrowing test [test] (`if (x is T)`, [narrowingTest]) on [x], whose comma-ok results the `if` binds: `x.(T)`, `rt.StructOf[T](x)` for
         * a Go struct (P-105), `rt.IsGoV[I](x)` for a Go interface on a value that may hold a GoError (P-409, [InterfaceSites.unwrapsGoError]: the narrowed value is
         * the Go error where the test found it).
         */
        private fun narrowingAssertion(test: IrTypeOperatorCall, x: GoExpr, goType: GoType, p: SourcePos?): GoExpr {
            val st = structTarget(test.typeOperand)
            return when {
                st != null -> Call(Selector(Ident(imports.use(Templates.RT)), "StructOf"), listOf(x), targs = listOf(st), pos = p)
                InterfaceSites.unwrapsGoError(test) -> Call(Selector(Ident(imports.use(Templates.RT)), "IsGoV"), listOf(x), targs = listOf(goType), pos = p)
                else -> TypeAssert(if (isByteArray(test.typeOperand)) unbytesCall(x) else vetOperand(test.argument, test.typeOperand, x), goType, p)
            }
        }

        /**
         * P-352: the run-time `is` / `!is` / `as` / `as?` of [e], whose target is `Number` or `Number?`, on [x], the operand as an `any`: `rt.IsNumber(x)` (`rt.IsNumberOrNil` for
         * `is Number?`), `rt.AsNumber(x)` (the NullPointerException / ClassCastException of `rt.As`), `rt.AsNumberOrNil(x)` for `as?`, `rt.AsNumberOrNilCast(x)` for `as Number?`.
         * A `Number` is an `any` ([TypeMapper.isNumber]), so the result is [x] itself where it passes. A smart cast is never one of these: it is the operand.
         */
        private fun numberCast(e: IrTypeOperatorCall, x: GoExpr): GoExpr {
            val p = pos(e)
            val nullable = e.typeOperand.isMarkedNullable()
            fun rt(name: String) = Call(Selector(Ident(imports.use(Templates.RT)), name), listOf(x), pos = p)
            return when (e.operator) {
                IrTypeOperator.INSTANCEOF -> rt(if (nullable) "IsNumberOrNil" else "IsNumber")
                IrTypeOperator.NOT_INSTANCEOF -> Unary("!", rt(if (nullable) "IsNumberOrNil" else "IsNumber"), p)
                IrTypeOperator.SAFE_CAST -> rt("AsNumberOrNil")
                else -> rt(if (nullable) "AsNumberOrNilCast" else "AsNumber")
            }
        }

        /** P-344: the casts of this file that a dominating `is` test guarantees (identity), computed once per file. */
        private val guaranteedCasts: Set<IrTypeOperatorCall> by lazy { GuaranteedCasts.find(file) }

        /**
         * P-344: whether the guaranteed cast [e] may be generated as a smart cast: an interface value or `Any` (not a type parameter, a primitive or a box) cast to a
         * non-null class or interface of the program (not a value class, an enum or a Go struct), or to a primitive or `String`. These are the shapes whose smart
         * cast is a Go type assertion on the value (or the narrowed temporary); any other cast keeps the checked form.
         */
        private fun smartCastable(e: IrTypeOperatorCall): Boolean {
            val arg = e.argument
            val target = e.typeOperand
            if (arg !is IrGetValue || target.isMarkedNullable() || TypeMapper.isTypeParam(target) || TypeMapper.isOpt(target) || TypeMapper.isErased(target)) return false
            if (valueOperand(arg) != null || TypeMapper.isTypeParam(arg.type) || TypeMapper.isOpt(arg.type) || TypeMapper.isErased(arg.type)) return false
            if (!TypeMapper.isGoAny(arg.type) && !TypeMapper.isInterface(arg.type)) return false
            if (structTarget(target) != null || isByteArray(target) || unviews(arg, target) || holdsBytes(arg.type)) return false
            val cls = TypeMapper.userClass(target)
            val classTarget = cls != null && (cls.kind == ClassKind.CLASS || cls.kind == ClassKind.INTERFACE) && !cls.isValue && cls.typeParameters.isEmpty()
            return classTarget || TypeMapper.isPrimitive(target) || TypeMapper.isNumber(target) // P-352: the smart cast to `Number` is the operand itself
        }

        /** P-235: `x is ByteArray` / `x is Any` (also `!is`, a nullable target) of a `ByteArray`, or `is ByteArray?` of a `ByteArray?`: always true, a constant ([byteArrayOperand]). */
        private fun byteArrayTestFolds(e: IrTypeOperatorCall): Boolean =
            (e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF) && isByteArray(e.argument.type) &&
                (isByteArray(e.typeOperand) || TypeMapper.isAny(e.typeOperand)) && (!e.argument.type.isMarkedNullable() || e.typeOperand.isMarkedNullable())

        /**
         * P-235: `is`, `as`, `as?` of an operand of the static type `ByteArray` / `ByteArray?` to `ByteArray` / `ByteArray?` / `Any` / `Any?` (the casts to `Any` are
         * [bytesToAny]'s): a `ByteArray` is an instance, a `ByteArray?` one when it is not null (`n != nil`; a nil slice is null, P-166). `n as ByteArray` of a null
         * `ByteArray?` is the NullPointerException of `rt.NotNil`. An operand with an effect is evaluated (`rt.Const`), as in [staticTypeTest].
         */
        private fun byteArrayOperand(e: IrTypeOperatorCall): GoExpr? {
            val p = pos(e)
            val arg = e.argument
            val x = expr(arg) ?: return null
            val nullOperand = arg.type.isMarkedNullable()
            val nullTarget = e.typeOperand.isMarkedNullable()
            return when (e.operator) {
                IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF -> {
                    val negated = e.operator == IrTypeOperator.NOT_INSTANCEOF
                    when {
                        !byteArrayTestFolds(e) -> Binary(if (negated) "==" else "!=", x, Ident("nil", p), p)
                        // a read of a local is folded away with the test, as in [staticTypeTest] (see readsOf)
                        arg is IrConst || isPlainRead(arg) -> Ident((!negated).toString(), p)
                        else -> Call(Selector(Ident(imports.use(Templates.RT)), "Const"), listOf(x, Ident((!negated).toString(), p)), pos = p)
                    }
                }
                IrTypeOperator.CAST -> if (nullOperand && !nullTarget) Call(Selector(Ident(imports.use(Templates.RT)), notNilHelper(arg.type)), listOf(x), pos = p) else x
                IrTypeOperator.SAFE_CAST -> x
                else -> null
            }
        }

        /** The operand and target of [e] where the static types say whether the one is the other: see [FinalOperand]. */
        private fun finalOperand(e: IrTypeOperatorCall): FinalOperand? {
            val from = e.argument.type.makeNotNull()
            val to = e.typeOperand.makeNotNull()
            if (TypeMapper.isTypeParam(e.typeOperand) || TypeMapper.isAny(to)) return null
            val operand = TypeMapper.userClass(from)?.takeIf { it.modality == Modality.FINAL }
            if (operand == null && !TypeMapper.isIdentityStdlib(from)) return null
            val target = TypeMapper.userClass(to)
            if (target == null && !TypeMapper.isIdentityStdlib(to)) return null
            val same = if (operand != null) operand == target else TypeMapper.fqName(from) == TypeMapper.fqName(to)
            return FinalOperand(same, same || operand != null && target != null && isSubclass(operand, target))
        }

        /** True where the answer of [e] is that of a comparison of its operand with null ([finalNullTest]). */
        private fun isFinalNullTest(e: IrTypeOperatorCall): Boolean =
            (e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF) && e.argument.type.isMarkedNullable() &&
                finalOperand(e)?.let { it.holds != e.typeOperand.isMarkedNullable() } == true

        /**
         * P-737: `x is F` / `x !is F` of a `x: F?` of a final class is the test for null, `x != nil` (of an interface above `F` too); of a class that `F` is not
         * (`is G?` of a reified `T`), `x == nil`. A constant answer is [staticAnswer]'s. It is reached only where no run-time test is made (a `when` that is a type switch
         * keeps its cases).
         */
        private fun finalNullTest(e: IrTypeOperatorCall): Decided? {
            if (!isFinalNullTest(e)) return null
            val op = if (finalOperand(e)!!.holds == (e.operator == IrTypeOperator.INSTANCEOF)) "!=" else "=="
            (e.argument as? IrGetValue)?.let { splitLookups[it.symbol]?.flag }?.let { ok -> return Decided(Ident(ok, pos(e)).let { if (op == "!=") it else Unary("!", it, pos(e)) }) }
            val x = expr(e.argument) ?: return Decided(null)
            if (TypeMapper.isOpt(e.argument.type)) return Decided(Call(Selector(x, "IsNull", pos(e)), pos = pos(e)).let { if (op == "==") it else Unary("!", it, pos(e)) })
            return Decided(Binary(op, x, Ident("nil", pos(e)), pos(e)))
        }

        /**
         * P-737: `as` / `as?` of an operand of a final class. A class that it is an instance of gives the value (`x!!` for `F? as F`); another class gives null or the
         * ClassCastException. A nullable class reference is never converted to `any` as it is: Go's typed nil is not nil, so `null as G?` would fail and `null as F`
         * would pass. Null (not decided here) for the casts whose run-time form is right.
         */
        private fun finalClassCast(e: IrTypeOperatorCall): Decided? {
            val arg = e.argument
            val nullable = arg.type.isMarkedNullable()
            val target = e.typeOperand.makeNotNull()
            val toAny = TypeMapper.isAny(target)
            val from = arg.type.makeNotNull()
            val program = TypeMapper.userClass(from)?.takeIf { it.modality == Modality.FINAL } != null
            if (!program && !TypeMapper.isIdentityStdlib(from)) return null
            // an exception and an erased generic class are Go interfaces, where null is nil and an assertion says it
            if (TypeMapper.isInterface(from)) return null
            val decided = finalOperand(e)
            if (!toAny && decided == null) return null
            // another instantiation of the same generic class is another Go type, so that the assertion stays, as for another class
            val holds = toAny || decided!!.holds && !(decided.sameClass && TypeMapper.map(from) != TypeMapper.map(target))
            val safe = e.operator == IrTypeOperator.SAFE_CAST
            val wide = if (safe) target.makeNullable() else e.typeOperand
            val p = pos(e)
            if (!nullable) return if (!program && holds && !toAny) Decided(exprAs(arg, wide)) else null
            if (!holds) {
                // `as?` fails the assertion on a typed nil too, which is null; `as` needs the nil interface for null
                if (safe) return null
                val g = expr(arg) ?: return Decided(null)
                val rt = Ident(imports.use(Templates.RT))
                val x = if (TypeMapper.isBoxed(arg.type)) Call(Selector(rt, "AnyOrNil"), listOf(g), pos = p)
                    else Call(Selector(rt, "IfaceOrNil"), listOf(g), targs = listOf(GoType.Any()), pos = p)
                val goT = TypeMapper.map(target) ?: return null
                return Decided(Call(Selector(rt, if (e.typeOperand.isMarkedNullable()) "AsOrNilCast" else "As"),
                    listOf(x, BasicLit.string(TypeMapper.describe(target), p)), targs = listOf(goT), pos = p))
            }
            if (wide.isMarkedNullable()) {
                // `rt.AsOrNil[*F](x)` of a class of the program gives the value, typed nil included
                val reference = program && !toAny && decided!!.sameClass && TypeMapper.map(from) is GoType.Pointer && TypeMapper.userClass(from)?.let { it.kind == ClassKind.CLASS && !it.isValue } == true
                return if (reference) null else Decided(exprAs(arg, wide))
            }
            // `F? as F`, `F? as I`, `F? as Any`: the NullPointerException of `x!!`
            val value = exprAs(arg, if (toAny || !decided!!.sameClass) wide.makeNullable() else arg.type) ?: return Decided(null)
            val rt = Ident(imports.use(Templates.RT))
            if (!toAny && decided!!.sameClass) {
                return Decided(when {
                    TypeMapper.isBoxed(arg.type) -> Call(Selector(rt, "Deref"), listOf(value), pos = p)
                    else -> Call(Selector(rt, notNilHelper(arg.type)), listOf(value), pos = p)
                })
            }
            return Decided(Call(Selector(rt, if (toAny) "NotNil" else "NotNilIface"), listOf(value), pos = p))
        }

        /**
         * `x is T` / `x !is T` whose static operand type is a user class (S3-21, Q110). A subtype of `T` is an instance (the operand is not null), and
         * a final class that is not a subtype of `T` is never one, so the answer is a constant. An operand that is not a constant, an object or an enum
         * entry is evaluated first, as Kotlin does: `rt.Const(x, answer)` (a statement of its own is not possible in an expression). Null when the static
         * types do not decide: the run-time test stays.
         */
        private fun staticTypeTest(e: IrTypeOperatorCall): GoExpr? {
            val answer = staticAnswer(e) ?: return null
            val arg = e.argument
            val p = pos(e)
            if (TypeMapper.isPrimitive(arg.type) && TypeMapper.isPrimitive(e.typeOperand) && !arg.type.isMarkedNullable() && !e.typeOperand.isMarkedNullable() &&
                TypeMapper.fqName(e.typeOperand) != TypeMapper.fqName(arg.type)) {
                warn(e, "the test `${if (e.operator == IrTypeOperator.NOT_INSTANCEOF) "!is" else "is"} ${TypeMapper.typeText(e.typeOperand)}` of a ${TypeMapper.typeText(arg.type)} is always $answer")
            }
            // a read of a local, a parameter, a constant or an object has no effect: the constant alone (a folded read of a local is not a use, see readsOf)
            if (arg is IrConst || isPlainRead(arg) || arg is IrGetObjectValue || arg is IrGetEnumValue) return Ident(answer.toString(), p)
            return Call(Selector(Ident(imports.use(Templates.RT)), "Const"), listOf(expr(arg) ?: return null, Ident(answer.toString(), p)), pos = p)
        }

        /** The answer of an `is` / `!is` that the static types decide (S3-21), or null when the run-time test stays. */
        private fun staticAnswer(e: IrTypeOperatorCall): Boolean? {
            if (e.operator != IrTypeOperator.INSTANCEOF && e.operator != IrTypeOperator.NOT_INSTANCEOF) return null
            // `x is Int` of an `Int`: Kotlin only warns that the test is always true (Q96)
            if (TypeMapper.isPrimitive(e.argument.type) && !e.argument.type.isMarkedNullable() && !e.typeOperand.isMarkedNullable() &&
                (TypeMapper.isAny(e.typeOperand) || TypeMapper.fqName(e.typeOperand) == TypeMapper.fqName(e.argument.type))) return e.operator == IrTypeOperator.INSTANCEOF
            // `isType<Int>("x")`, a reified `x is T` inlined with an operand of an unrelated primitive type (P-129, Q437): never an instance, `false` (staticTypeTest warns)
            if (TypeMapper.isPrimitive(e.argument.type) && TypeMapper.isPrimitive(e.typeOperand) && !e.argument.type.isMarkedNullable() && !e.typeOperand.isMarkedNullable() &&
                TypeMapper.fqName(e.typeOperand) != TypeMapper.fqName(e.argument.type)) return e.operator == IrTypeOperator.NOT_INSTANCEOF
            // P-352: `x is Number` of a primitive: an instance when it is a Byte, Short, Int, Long, Float or Double (`'c' is Number` of a reified `T` inlined with a Char is false)
            if (TypeMapper.isPrimitive(e.argument.type) && TypeMapper.isNumber(e.typeOperand) && !e.typeOperand.isMarkedNullable())
                return (TypeMapper.fqName(e.argument.type) in TypeMapper.NUMBER_CLASSES) != (e.operator == IrTypeOperator.NOT_INSTANCEOF)
            // P-540: a Go class that is (or is not) the Go interface; null is an instance of `I?` only
            GoClassCast.of(e)?.let { c ->
                if (c.unknown || e.argument.type.isMarkedNullable() && e.typeOperand.isMarkedNullable() != c.holds) return null
                return c.holds == (e.operator == IrTypeOperator.INSTANCEOF)
            }
            // P-737: a `F?` of a final class `F` where null does not matter: `is F?` is true, `is G` of an unrelated class false
            finalOperand(e)?.takeIf { e.argument.type.isMarkedNullable() }?.let { f ->
                return if (f.holds == e.typeOperand.isMarkedNullable()) f.holds == (e.operator == IrTypeOperator.INSTANCEOF) else null
            }
            val operand = TypeMapper.userClass(e.argument.type) ?: return null
            if (e.argument.type.isMarkedNullable()) return null
            // the operand is not null: `x is T?` is `x is T`
            val tested = e.typeOperand.makeNotNull()
            val isInstance = if (TypeMapper.isAny(tested)) true else {
                val target = TypeMapper.userClass(tested) ?: return null
                when {
                    isSubclass(operand, target) -> true
                    operand.modality == Modality.FINAL -> false
                    else -> return null
                }
            }
            return if (e.operator == IrTypeOperator.NOT_INSTANCEOF) !isInstance else isInstance
        }

        /**
         * P-540: the test or cast [e] of a Go class to a Go interface ([GoClassCast]). A cast that holds is the value as the interface, `flate.Reader(b)`, or the value alone where the
         * interface is expected ([goUpcastValue]); null keeps its meaning: the nil interface for `as I?` / `as? I`, the NullPointerException of `rt.As` for `as I`. One that does not
         * hold is an error at its place. A test is a constant ([staticAnswer]) or, for a nullable operand, a nil check.
         */
        private fun goClassCast(e: IrTypeOperatorCall, c: GoClassCast): GoExpr? {
            val p = pos(e)
            val arg = e.argument
            val nullArg = arg.type.isMarkedNullable()
            if (e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF) {
                if (c.unknown) { problem(e, "`is ${TypeMapper.typeText(e.typeOperand)}` of a ${TypeMapper.typeText(arg.type)}: ${c.problem}"); return null }
                staticTypeTest(e)?.let { return it }
                // a nullable operand: an instance when it is not null; of an interface that the class is not, only null is an `I?`
                return Binary(if (c.holds == (e.operator == IrTypeOperator.INSTANCEOF)) "!=" else "==", expr(arg) ?: return null, Ident("nil", p), p)
            }
            if (!c.holds) { problem(e, "`${if (e.operator == IrTypeOperator.SAFE_CAST) "as?" else "as"} ${TypeMapper.typeText(e.typeOperand)}` of a ${TypeMapper.typeText(arg.type)}: ${c.problem}"); return null }
            val goT = goType(e, e.typeOperand) ?: return null
            if (nullArg && !e.typeOperand.isMarkedNullable()) {
                // the smart cast after a test: Kotlin knows that the value is there
                if (e.operator == IrTypeOperator.IMPLICIT_CAST) return expr(arg)?.let { Conversion(goT, if (TypeMapper.isBoxed(arg.type)) Star(it, p) else it, p) }
                val x = exprAs(arg, e.typeOperand.makeNullable()) ?: return null
                return if (e.operator == IrTypeOperator.SAFE_CAST) x else Call(Selector(Ident(imports.use(Templates.RT)), "As"), listOf(x, BasicLit.string(TypeMapper.describe(e.typeOperand), p)), targs = listOf(goT), pos = p)
            }
            val x = exprAs(arg, e.typeOperand) ?: return null
            return if (nullArg) x else Conversion(goT, x, p)
        }

        /**
         * P-868: the cast [e] of a value whose static type is a `GoErrorValue` to that type (`x as GoErrorValue`, the receiver of `code?.asGoError()`): Go's assignment to `error`, a box
         * its value, a nil pointer the nil interface. Null for a cast that Kotlin does not decide.
         */
        private fun goErrorUpcast(e: IrTypeOperatorCall): GoExpr? {
            if (!TypeMapper.isGoErrorValue(e.typeOperand) || e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF) return null
            val target = e.typeOperand.classOrNull?.owner ?: return null
            if (e.argument.type.classOrNull?.takeIf { it.isBound }?.owner?.let { isSubclass(it, target) } != true) return null
            val x = exprAs(e.argument, e.typeOperand.makeNullable()) ?: return null
            if (e.operator != IrTypeOperator.CAST || e.typeOperand.isMarkedNullable() || !e.argument.type.isMarkedNullable()) return x
            return Call(Selector(Ident(imports.use(Templates.RT)), "As"), listOf(x, BasicLit.string(TypeMapper.describe(e.typeOperand), pos(e))), targs = listOf(goType(e, e.typeOperand) ?: return null), pos = pos(e))
        }

        /** P-540: the operand of the cast [e] of a Go class to a Go interface that is a plain assignment ([goClassCast]): it is the value itself where the interface is expected. */
        private fun goUpcastValue(e: IrExpression): IrExpression? {
            if (e !is IrTypeOperatorCall || e.operator == IrTypeOperator.INSTANCEOF || e.operator == IrTypeOperator.NOT_INSTANCEOF || e.argument.type.isMarkedNullable()) return null
            return e.argument.takeIf { GoClassCast.of(e)?.holds == true }
        }

        /** True when [c] is [ancestor] or has it among its supertypes, directly or through the supertypes of a supertype (S3-21). */
        private fun isSubclass(c: IrClass, ancestor: IrClass): Boolean =
            c == ancestor || c.superTypes.any { s -> s.classOrNull?.takeIf { it.isBound }?.owner?.let { isSubclass(it, ancestor) } == true }

        /** The [ValueOperand] kind of [arg], or null for any other operand (`Any`, an interface, a class, a type parameter, a `null` that is not the literal). */
        private fun valueOperand(arg: IrExpression): ValueOperand? {
            val t = arg.type
            return when {
                TypeMapper.isPrimitive(t) -> ValueOperand.VALUE
                t.isMarkedNullable() && TypeMapper.isBoxed(t) && TypeMapper.isPrimitive(t.makeNotNull()) -> ValueOperand.BOXED
                arg is IrConst && arg.value == null && t.isMarkedNullable() && t.classFqName?.asString() == "kotlin.Nothing" -> ValueOperand.NULL
                else -> null
            }
        }

        /**
         * P-462 (Q1180), P-512: `is` / `!is` / `as` / `as?` of a function value or a value of [TypeMapper.isStdlibReference] to `Any` or `Any?`. Every such value is an `Any`, so a test asks for null only: `n is Any` is
         * `n != nil`, `n is Any?` true ([staticTypeTest] says how the operand is evaluated). `n as Any?` and `n as? Any` are the value as an `any`, the nil interface for
         * null ([funcOrNil]); `n as Any` of a null one is the NullPointerException of `rt.As`.
         */
        private fun functionOperand(e: IrTypeOperatorCall): GoExpr? {
            val arg = e.argument
            val p = pos(e)
            // P-512: the typed nil of a pointer (`Result?`) as of a func or a channel; an interface (`Job?`) is the nil interface already
            return operandOfAny(e) { g ->
                when {
                    isTypedNil(arg.type) -> nilOrAny(g, arg.type)
                    TypeMapper.map(arg.type) is GoType.Pointer -> Call(Selector(Ident(imports.use(Templates.RT)), "IfaceOrNil"), listOf(g), targs = listOf(GoType.Any()), pos = p)
                    else -> Conversion(GoType.Any(), g, p)
                }
            }
        }

        /** The test or cast to `Any` of [e] whose answer the static types decide; [asAny] is the operand, its Go [GoExpr] given, as an `any` that is nil for null. */
        private fun operandOfAny(e: IrTypeOperatorCall, asAny: (GoExpr) -> GoExpr?): GoExpr? {
            val arg = e.argument
            val p = pos(e)
            val g = expr(arg) ?: return null
            val rt = { name: String -> Selector(Ident(imports.use(Templates.RT)), name) }
            val mayBeNull = arg.type.isMarkedNullable()
            val nullable = e.typeOperand.isMarkedNullable()
            return when (e.operator) {
                IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF -> {
                    val negated = e.operator == IrTypeOperator.NOT_INSTANCEOF
                    if (mayBeNull && !nullable) Binary(if (negated) "==" else "!=", g, Ident("nil", p), p) else Call(rt("Const"), listOf(g, Ident((!negated).toString(), p)), pos = p)
                }
                else -> when {
                    !mayBeNull -> Conversion(GoType.Any(), g, p)
                    nullable || e.operator == IrTypeOperator.SAFE_CAST -> asAny(g)
                    else -> Call(rt("As"), listOf(asAny(g) ?: return null, BasicLit.string("Any", p)), targs = listOf(GoType.Any()), pos = p)
                }
            }
        }

        /** A literal or a constant expression over literals and `const val`s ([GoConstants.of]): untyped in Go unless it names a typed value. */
        private fun isGoConstant(e: IrExpression): Boolean = if (e is IrConst) e.value != null else GoConstants.of(e) != null

        /**
         * P-392 (Q925): [g], the Go of [e], as the value that goes into an `any`: an untyped Go constant of a Kotlin type that Go does not default to (`3L`, `2.5f`, `3u`,
         * also `-3L`) is converted to its Go type (`int64(3)`), so the `any` holds what Kotlin's `Any` does (`is Long` true, `is Int` false); Go's default types
         * ([TypeMapper.CONST_DEFAULTS]: Int, Double, Boolean, String, Char) and typed Go stay as they are.
         */
        private fun typedForAny(e: IrExpression, g: GoExpr): GoExpr {
            val fq = TypeMapper.fqName(e.type) ?: return g
            if (fq in TypeMapper.CONST_DEFAULTS || GoTyping.isTyped(g)) return g
            return TypeMapper.map(e.type)?.let { Conversion(it, g, g.pos) } ?: g
        }

        /**
         * P-392 (Q925): the operand `x` of the upcast [e] that [typeOperator] generates as the Go of `x` itself: `x as Any` (also `as Any?` and the implicit cast, through
         * nested ones) of a non-null value that is no box and no type parameter that [erasesOperand]. The Go type of such an `Any` is that of `x` (an `int`, a `*Point`,
         * an untyped constant), not `any`. Null when [e] is no such upcast.
         */
        private fun anyUpcastValue(e: IrExpression): IrExpression? {
            var a = e
            while (a is IrTypeOperatorCall && (a.operator == IrTypeOperator.CAST || a.operator == IrTypeOperator.IMPLICIT_CAST) && TypeMapper.isAny(a.typeOperand) &&
                !a.argument.type.isMarkedNullable() && !TypeMapper.isBoxed(a.argument.type) && !erasesOperand(a.argument.type)) a = a.argument
            return a.takeIf { it !== e }
        }

        /**
         * P-392 (Q925): [g], the Go of the operand [arg] of a type assertion, as a Go interface value: a constant, or an upcast to `Any` of a value whose Go type is no
         * interface ([anyUpcastValue]: `(3 as Any) as? Circle`, `(n as Any) as? Shape`, `(Point(1, 2) as Any) is Shape`), is `any(g)`, the `any` that `rt.As` / `rt.Is`
         * would get (Go asserts only on an interface: `3.(*Circle)` and `n.(*Circle)` do not compile). Any other operand is [g].
         */
        private fun assertOperand(arg: IrExpression, g: GoExpr): GoExpr {
            val concrete = arg is IrConst || anyUpcastValue(arg)?.type?.let { t -> TypeMapper.isTypeParam(t) || !TypeMapper.isGoAny(t) && !TypeMapper.isInterface(t) } == true
            return if (concrete && !(g is Conversion && g.type == GoType.Any())) Conversion(GoType.Any(), g, g.pos) else g
        }

        /** [g], the Go value of the operand [arg] of a type test or cast, as the `any` that a Go type assertion takes: a box is unwrapped (`rt.AnyOrNil`, nil for null). */
        private fun castOperand(arg: IrExpression, g: GoExpr, target: IrType): GoExpr =
            if (valueOperand(arg) == ValueOperand.BOXED) Call(Selector(Ident(imports.use(Templates.RT)), "AnyOrNil"), listOf(g), pos = g.pos) else anyOf(arg, g, target)

        /**
         * P-184 (Q517): `is`, `as`, `as?` of an operand of kind [kind] (a reified `T` inlined with `"x"`, `n` or `null`; also written directly) to a target that is not a type parameter.
         * A primitive is an instance of `Any` and of its own class only, so the static types decide, as on the JVM: the same type is the value (`as T?` / `as? T` its box `rt.Ptr`),
         * `Any` is the value as an `any`, `null as T?` / `null as? T` and a safe cast that cannot succeed are null, a test is a constant (`rt.Const` keeps an operand with an effect).
         * What must throw stays a run-time assertion on the value as an `any`, which has the message of every other cast: `rt.As` (ClassCastException, NullPointerException for
         * `null as T`) and `rt.AsPtrOrNilCast` / `rt.AsOrNilCast` for `as T?`. A box is tested against nil, `as` / `as?` of a box that can fail assert on `rt.AnyOrNil(x)`.
         * An operand other than a literal is never dropped: a safe cast that cannot succeed is then `rt.AsPtrOrNil` / `rt.AsOrNil`, which evaluates it. A supertype other than
         * `Any` (`Comparable`, `CharSequence`, `Number`) and a target that is no class or interface of the program, primitive or exception stay unsupported.
         */
        private fun valueOperandOperator(e: IrTypeOperatorCall, kind: ValueOperand): GoExpr? {
            val p = pos(e)
            val arg = e.argument
            val target = e.typeOperand.makeNotNull()
            val nullable = e.typeOperand.isMarkedNullable()
            val targetClass = target.classOrNull?.takeIf { it.isBound }?.owner
            val operandClass = arg.type.makeNotNull().classOrNull?.takeIf { it.isBound }?.owner
            val instance = when {
                kind == ValueOperand.NULL -> false
                TypeMapper.isAny(target) -> true
                // P-352: a Byte, Short, Int, Long, Float or Double is a Number
                TypeMapper.isNumber(target) -> TypeMapper.fqName(arg.type.makeNotNull()) in TypeMapper.NUMBER_CLASSES
                targetClass != null && targetClass == operandClass -> true
                else -> false
            }
            // a target that a primitive can be an instance of beyond `Any` and itself (`Comparable<Int>`, `CharSequence`), or one that is no class of the table: as before (S3-08)
            val nameable = TypeMapper.isAny(target) || TypeMapper.isNumber(target) || TypeMapper.isPrimitive(target) || TypeMapper.isException(target) ||
                TypeMapper.userClass(target)?.let { it.kind != ClassKind.ENUM_CLASS && !it.isValue } == true
            if (!nameable || (!instance && targetClass != null && operandClass != null && isSubclass(operandClass, targetClass))) { unsupported(e, typeOperatorProblem(e)); return null }
            val rt by lazy { Ident(imports.use(Templates.RT)) }
            val literal = arg is IrConst
            fun constant(answer: Boolean): GoExpr? =
                if (literal) Ident(answer.toString(), p) else Call(Selector(rt, "Const"), listOf(expr(arg) ?: return null, Ident(answer.toString(), p)), pos = p)
            fun typedNil(t: IrType): GoExpr? = goType(e, t)?.let { Conversion(it, Ident("nil", p), p) }
            when (e.operator) {
                IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF -> {
                    val negated = e.operator == IrTypeOperator.NOT_INSTANCEOF
                    return when (kind) {
                        ValueOperand.VALUE -> constant(instance != negated)
                        ValueOperand.NULL -> constant(nullable != negated)
                        // a box is an instance of its own type when it is not null (`is Int`), of an unrelated `T?` when it is null (`is PingA?`)
                        ValueOperand.BOXED -> when {
                            instance && !nullable -> Binary(if (negated) "==" else "!=", expr(arg) ?: return null, Ident("nil", p), p)
                            !instance && nullable -> Binary(if (negated) "!=" else "==", expr(arg) ?: return null, Ident("nil", p), p)
                            else -> constant(nullable != negated)
                        }
                    }
                }
                IrTypeOperator.CAST, IrTypeOperator.SAFE_CAST -> {}
                else -> { unsupported(e, typeOperatorProblem(e)); return null }
            }
            val safe = e.operator == IrTypeOperator.SAFE_CAST
            val goTarget = goType(e, target) ?: return null
            val boxTarget = TypeMapper.isBoxed(target.makeNullable())
            val to = BasicLit.string(TypeMapper.describe(target), p)
            // `null as T?`, `null as? T`: null of the result type; `null as T`: the NullPointerException of `rt.As`
            if (kind == ValueOperand.NULL) return if (safe || nullable) typedNil(target.makeNullable()) else Call(Selector(rt, "As"), listOf(Ident("nil", p), to), targs = listOf(goTarget), pos = p)
            val x = expr(arg) ?: return null
            // P-392: the value as it goes into an `any` keeps its Kotlin type (`3L as Int` is the ClassCastException of `rt.As[int](int64(3), ...)`, `2.5f as Number` a float32)
            val ax = if (kind == ValueOperand.VALUE) typedForAny(arg, x) else x
            // P-352: `n as Number` (`as? Number`, `as Number?`) of a number is the value as an `any` (a box its value, or nil: null passes `as?` and `as Number?`);
            // of a Char, String, ... (or `as Number` of a null box) the rt cast that fails as Kotlin's does
            if (TypeMapper.isNumber(target)) {
                if (instance && kind == ValueOperand.VALUE) return Conversion(GoType.Any(), ax, p)
                val v = if (kind == ValueOperand.BOXED) Call(Selector(rt, "AnyOrNil"), listOf(x), pos = p) else ax
                if (instance && (safe || nullable)) return v
                return numberCast(e, v)
            }
            if (kind == ValueOperand.VALUE) {
                if (instance) return when {
                    TypeMapper.isAny(target) -> Conversion(GoType.Any(), ax, p)
                    // the box of the value (`rt.Ptr`, see [box]): an untyped constant whose Go default type is not the target's gets the type argument
                    safe || nullable -> Call(Selector(rt, "Ptr"), listOf(x), targs = if (TypeMapper.fqName(target) in TypeMapper.CONST_DEFAULTS || GoTyping.isTyped(x)) emptyList() else listOf(goTarget), pos = p)
                    else -> x
                }
                return when {
                    // `"x" as? Int`: null; the operand is evaluated unless it is a literal
                    safe -> if (literal) typedNil(target.makeNullable()) else Call(Selector(rt, if (boxTarget) "AsPtrOrNil" else "AsOrNil"), listOf(ax), targs = listOf(goTarget), pos = p)
                    // `"x" as Int` / `"x" as Int?`: the ClassCastException of the run-time cast
                    nullable -> Call(Selector(rt, if (boxTarget) "AsPtrOrNilCast" else "AsOrNilCast"), listOf(ax, to), targs = listOf(goTarget), pos = p)
                    else -> Call(Selector(rt, "As"), listOf(ax, to), targs = listOf(goTarget), pos = p)
                }
            }
            // a box: null passes `as?` and `as T?`, `as T` is the NullPointerException of `rt.As`
            val unboxed = Call(Selector(rt, "AnyOrNil"), listOf(x), pos = p)
            if (instance && (safe || nullable)) return if (TypeMapper.isAny(target)) unboxed else x
            return when {
                safe -> Call(Selector(rt, if (boxTarget) "AsPtrOrNil" else "AsOrNil"), listOf(unboxed), targs = listOf(goTarget), pos = p)
                nullable -> Call(Selector(rt, if (boxTarget) "AsPtrOrNilCast" else "AsOrNilCast"), listOf(unboxed, to), targs = listOf(goTarget), pos = p)
                else -> Call(Selector(rt, "As"), listOf(unboxed, to), targs = listOf(goTarget), pos = p)
            }
        }

        /**
         * The Go type that a type test or cast of [e] names, or null when the operator is not supported (reported by [typeOperatorProblem]).
         * The operand is `Any` or a Go interface value (an interface or an open class of the user's code); a `T?` target is not a test of a
         * value yet, and an enum has no interface (its `is` is a comparison, S3-04).
         */
        private fun operatorTarget(e: IrTypeOperatorCall): GoType? {
            val operand = e.argument.type
            // P-157: a cast (not a test or a smart cast) of a value whose static type is a class of the program asserts on it as an `any` (a reified `T` inlined with an unrelated operand type)
            val classOperand = (e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.SAFE_CAST) && (TypeMapper.userClass(operand) != null || TypeMapper.isIdentityStdlib(operand.makeNotNull()))
            // P-184: a primitive, a box of one or `null` cast to (or tested for) a type parameter is asserted on as an `any` ([castOperand]); other targets are [valueOperandOperator]'s
            val valueToTypeParam = e.operator != IrTypeOperator.IMPLICIT_CAST && valueOperand(e.argument) != null && TypeMapper.isTypeParam(e.typeOperand)
            // P-207: an operand whose Go type is `any` is tested like an `Any`'s, whatever Kotlin type it stands for (`Comparable<*>`, the value type of a mixed literal):
            // a box stored there is its value since P-203, so the Go type assertion gives Kotlin's answer
            if (!classOperand && !valueToTypeParam && !TypeMapper.isGoAny(operand) && !TypeMapper.isInterface(operand) && !TypeMapper.isTypeParam(operand) && !TypeMapper.isErased(operand)) return null
            if (e.operator != IrTypeOperator.IMPLICIT_CAST && e.typeOperand.isMarkedNullable()) return null
            val t = e.typeOperand
            // P-322: a Go error is never a Go class as the GoError around it ([goErrorProblem]: its `err` is)
            if (goErrorProblem(e) != null) return null
            val userTarget = TypeMapper.userClass(t)
            // P-235: a ByteArray target sees a Go `[]byte` as the `[]int8` view (`rt.Unbytes` before a Go assertion, [unbytesCall]; rt's tests and casts themselves)
            val ok = structTarget(t) != null || TypeMapper.isPrimitive(t) || TypeMapper.isAny(t) || TypeMapper.isTypeParam(t) || TypeMapper.isException(t) || TypeMapper.isTuple(t) || (userTarget != null && userTarget.kind != ClassKind.ENUM_CLASS) || isByteArray(t) ||
                goTypeTarget(t) || TypeMapper.isIdentityStdlib(t) ||
                (e.operator != IrTypeOperator.INSTANCEOF && e.operator != IrTypeOperator.NOT_INSTANCEOF && collectionCastTarget(t)) ||
                e.operator == IrTypeOperator.IMPLICIT_CAST && TypeMapper.isTypeParam(e.argument.type) && TypeMapper.isArrayDeque(t) // P-775: a `T : ArrayDeque<X>` as its bound
            return if (ok) TypeMapper.map(t)?.also { if (TypeMapper.isException(t)) imports.use(Templates.RT) } else null
        }

        /**
         * P-334 (MK-19): `as`, `as?` and the smart cast after them to a `List` / `Collection` / `MutableList` / `Map` / `MutableMap` / `Set` / `MutableSet` with concrete type
         * arguments (`x as ArrayList<Cell>`, `as HashMap<String, Info>`): the Go type of the instantiation, `[]Cell`, `*[]Cell`, `map[string]*Info`. Kotlin does not check
         * the type arguments; Go's assertion does, so a collection of other element types is a ClassCastException instead of a later one at a use. A test (`x is List<*>`)
         * stays unsupported: a star projection has no Go instantiation. `List` / `Collection` are [listCast]'s.
         */
        private fun collectionCastTarget(t: IrType): Boolean {
            // a nullable target only reaches here as a smart cast (`x?.size` after `x as MutableList<Cell>?`): the same Go type, nil for null (ADR-0019)
            val fq = TypeMapper.fqName(t.makeNotNull()) ?: return false
            if (fq !in COLLECTION_CASTS) return false
            val args = (t as? IrSimpleType)?.arguments ?: return false
            return args.all { it is IrTypeProjection && it.variance == Variance.INVARIANT } && TypeMapper.map(t) != null
        }

        /**
         * P-334 (MK-19): `x as List<E>` / `as? List<E>` / `as List<E>?` (also `Collection<E>`) of an `Any` or an interface value, and the smart cast after it: a
         * read-only list in an `any` is the slice `[]E`, a MutableList the box `*[]E`, so it is the rt cast that takes both (`rt.AsList[E]`, `rt.AsListOrNil[E]`,
         * `rt.AsListOrNilCast[E]`), with the ClassCastException of `rt.As` for anything else. Null for any other cast.
         */
        private fun listCast(e: IrTypeOperatorCall): GoExpr? {
            if (e.operator != IrTypeOperator.CAST && e.operator != IrTypeOperator.SAFE_CAST && e.operator != IrTypeOperator.IMPLICIT_CAST) return null
            val target = e.typeOperand.makeNotNull()
            if (TypeMapper.fqName(target) !in LIST_CASTS) return null
            val arg = e.argument
            val plain = IrTypeOperatorCallImpl(e.startOffset, e.endOffset, e.type, if (e.operator == IrTypeOperator.IMPLICIT_CAST) e.operator else IrTypeOperator.CAST, target, arg)
            val slice = operatorTarget(plain) as? GoType.Slice ?: return null
            val p = pos(e)
            val x = castOperand(arg, expr(arg) ?: return null, target)
            val to = BasicLit.string(TypeMapper.describe(target), p)
            // the smart cast of a value that may be null to `List<E>?` keeps null, as [typeOperator]'s keepsNull
            val nullable = e.typeOperand.isMarkedNullable() && (e.operator == IrTypeOperator.CAST || arg.type.isMarkedNullable() || TypeMapper.isTypeParam(arg.type))
            val (name, args) = when {
                e.operator == IrTypeOperator.SAFE_CAST -> "AsListOrNil" to listOf(x)
                nullable -> "AsListOrNilCast" to listOf(x, to)
                else -> "AsList" to listOf(x, to)
            }
            return Call(Selector(Ident(imports.use(Templates.RT)), name), args, targs = listOf(slice.elem), pos = p)
        }

        /**
         * P-105 (Q446): the Go struct of a binding-stub class that a type test names. Kotlin holds such a class as a pointer, but Go code puts a struct into an interface
         * value by value (`tea.KeyPressMsg`) or as a pointer: a test matches both, the Kotlin side reads a pointer (to the value's copy). Null for any other type.
         */
        /**
         * P-119 (Q470): [e], a Go struct class held as a pointer, as the value that Go code puts into an empty interface (`*p`; `rt.StructValue` for a nullable one, whose null is the
         * nil interface). Null when [e] is not such a struct, or when its type has pointer-receiver methods (Go then sends the pointer: `*Rune` in the P-105 e2e).
         */
        private fun sendsStructValue(e: IrExpression): Boolean = sendsStructValueType(e.type)

        private fun sendsStructValueType(t: IrType): Boolean {
            val c = TypeMapper.goClass(t) ?: return false
            return structTarget(t) != null && c.declarations.none { it is IrSimpleFunction && GoStub.of(it)?.recv == "pointer" }
        }

        /**
         * P-270: true when [e], a Go struct class held as a pointer whose methods take the value ([sendsStructValue]), goes where Go's type is the empty interface
         * ([expected] is `Any`, `Any?` or a named empty interface; not a type parameter): it is the struct value there, as a Go programmer writes it
         * (`slog.Info("m", attr)` gives slog an `slog.Attr`, not the `*slog.Attr` that it prints as `!BADKEY`).
         */
        private fun structIntoAny(e: IrExpression, expected: IrType?): Boolean =
            expected != null && takesStructValue(expected) && sendsStructValue(e)

        /** P-270: [t] is a Go `any`; P-868: or Go's `error`, which holds a struct whose methods take the value as Go code returns it (`x509.HostnameError{...}`). */
        private fun takesStructValue(t: IrType): Boolean = TypeMapper.isGoAny(t) && !TypeMapper.isTypeParam(t) || TypeMapper.isGoErrorValue(t)

        /** P-270: [g], a value of the Go struct class [from] (see [structIntoAny]), as the Go `any` [to] of a function adapter: `*g`, `rt.StructValue[any](g)` when nullable. */
        private fun structToAnyGo(g: GoExpr, from: IrType, to: IrType, p: SourcePos?): GoExpr? {
            if (!takesStructValue(to) || !sendsStructValueType(from)) return null
            if (!from.isMarkedNullable()) return derefStruct(g, p)
            val target = TypeMapper.map(to) ?: return null
            return Call(Selector(Ident(imports.use(Templates.RT)), "StructValue"), listOf(g), targs = listOf(target), pos = p)
        }

        private fun structValue(e: IrExpression, expected: IrType): GoExpr? {
            if (!sendsStructValue(e)) return null
            val x = expr(e) ?: return null
            if (!e.type.isMarkedNullable()) return derefStruct(x, pos(e))
            val target = goType(e, expected) ?: return null
            return Call(Selector(Ident(imports.use(Templates.RT)), "StructValue"), listOf(x), targs = listOf(target), pos = pos(e))
        }

        /** `*x`, the struct that [x] points to; `*rt.Ptr(v)` is `v` (P-270: `slog.Info("m", slog.String("k", "v"))`, the struct that a Go call returned, passed on by value). */
        private fun derefStruct(x: GoExpr, p: SourcePos?): GoExpr {
            val call = x as? Call
            val fn = call?.fn as? Selector
            if (call != null && fn != null && fn.sel == "Ptr" && call.args.size == 1 && !call.ellipsis && call.targs.isEmpty() && (fn.x as? Ident)?.name == imports.use(Templates.RT)) return call.args.single()
            return Star(x, p)
        }

        /**
         * P-322 (Q787): a Go interface ([GoStub.isInterface]: `fs.ReadFileFS`, `jwt.Claims`) or a named non-struct Go type ([TypeMapper.isGoValueClass]: `jwt.MapClaims`,
         * `fstest.MapFS`, `time.Duration`) that a test or cast names: its Go type is what Go's type assertion takes (`x.(jwt.MapClaims)`, `x.(fs.ReadFileFS)`), so the
         * tests and casts are rt's of a class of the program (`rt.Is`, `rt.As`, the box of `as?` for a value type). A generic Go type is not one: Kotlin has no
         * instantiation to test for (`is Pointer<*>`), see [genericGoTarget]. A Go struct is [structTarget]'s.
         */
        private fun goTypeTarget(t: IrType): Boolean {
            val c = TypeMapper.goClass(t) ?: return false
            if (c.typeParameters.isNotEmpty()) return false
            // a defined func type is not one (its `Hook?` has no box, see [TypeMapper.isGoValueClass]): reported as before
            return (GoStub.isInterface(c) || TypeMapper.isGoValueClass(t)) && TypeMapper.map(t.makeNotNull()) is GoType.Named
        }

        /** P-322: true when [t] is the class of a generic Go type (`atomic.Pointer<T>`, a generic interface): no type test or cast names it (see [goTypeTarget]). */
        private fun genericGoTarget(t: IrType): Boolean = TypeMapper.goClass(t)?.typeParameters?.isNotEmpty() == true

        /**
         * P-322: the problem of a test or cast [e] whose operand is a Kotlin exception and whose target a Go class, or null. A Go `error` is the Kotlin exception
         * `GoError` around it, and the Go value is its `err` (`rt.GoError`, `e.Err()`): the exception is never a Go struct or named type, and the Go interfaces it
         * has are rt's, not the error's. So `e is PathError` / `e as PathError` of a `GoError` would always be false / a ClassCastException where the program means
         * the error: it is reported with the form that tests the error, `e.err is PathError` (Go's `err.(*fs.PathError)`). Any other exception (`Exception`,
         * `Throwable`, a class of the program) is never a Go struct or named type either (a Kotlin class cannot extend one); it may implement a Go interface, so that
         * test stays.
         */
        private fun goErrorProblem(e: IrTypeOperatorCall): String? {
            if (e.operator == IrTypeOperator.IMPLICIT_CAST || !TypeMapper.isException(e.argument.type)) return null
            val target = e.typeOperand.makeNotNull()
            val c = TypeMapper.goClass(target) ?: return null
            val goError = TypeMapper.fqName(e.argument.type.makeNotNull()) == "kotlin.GoError"
            if (!goError && GoStub.isInterface(c)) return null
            val op = operatorText(e)
            val name = c.name.asString()
            val operand = TypeMapper.typeText(e.argument.type, variance = true)
            return if (goError) "`$op $name` of a $operand: a GoError is the Kotlin exception around a Go error, never a Go type; test or cast the Go error itself, `e.err $op $name` (Go's type assertion on the error)"
            else "`$op $name` of a $operand: a Kotlin exception is never a Go struct or named type; a Go error caught as GoError is tested through its Go error, `(e as? GoError)?.err $op $name`"
        }

        private fun structTarget(t: IrType): GoType.Named? {
            val c = TypeMapper.goClass(t) ?: return null
            if (GoStub.isInterface(c) || GoStub.isValue(c)) return null
            return (TypeMapper.map(t.makeNotNull()) as? GoType.Pointer)?.elem as? GoType.Named
        }

        private fun typeOperatorProblem(e: IrTypeOperatorCall): String = when (e.operator) {
            IrTypeOperator.SAM_CONVERSION -> "SAM conversion to `${TypeMapper.typeText(e.typeOperand)}`"
            // P-30 (ADR-0029 section 6, Q154): `chan<- T` and `<-chan T` are the same run-time type, a Go type assertion cannot tell the direction
            IrTypeOperator.INSTANCEOF, IrTypeOperator.NOT_INSTANCEOF, IrTypeOperator.CAST, IrTypeOperator.SAFE_CAST ->
                if (TypeMapper.isChan(e.typeOperand)) "`${operatorText(e)} ${TypeMapper.typeText(e.typeOperand, variance = true)}`: a Go channel has no direction at run time, so a channel type cannot be tested for or cast to (use the static types)"
                else typeOperatorMessage(e)
            IrTypeOperator.IMPLICIT_CAST -> typeOperatorMessage(e)
            else -> "this conversion of a type"
        }

        private fun typeOperatorMessage(e: IrTypeOperatorCall): String = goErrorProblem(e) ?: run {
            val test = "`${operatorText(e)} ${TypeMapper.typeText(e.typeOperand, variance = true)}`"
            if (e.operator != IrTypeOperator.IMPLICIT_CAST && genericGoTarget(e.typeOperand.makeNotNull()))
                "$test: a generic Go type cannot be tested for or cast to (Kotlin erases the type arguments, Go's type assertion needs them)"
            else "$test of a value of type `${TypeMapper.typeText(e.argument.type, variance = true)}`: ${typeTestReason(e)}"
        }

        /** `is`, `!is`, `as`, `as?` as the program writes it; a smart cast has no operator. */
        private fun operatorText(e: IrTypeOperatorCall): String = when (e.operator) {
            IrTypeOperator.INSTANCEOF -> "is"
            IrTypeOperator.NOT_INSTANCEOF -> "!is"
            IrTypeOperator.SAFE_CAST -> "as?"
            IrTypeOperator.CAST -> "as"
            else -> "smart cast to"
        }

        /**
         * P-778: true for the smart cast of a variable of the program that is declared as a list, a collection, an `Iterable`, a sequence, a function or a comparator to a narrower one of another Go type, which Kotlin
         * makes after an assignment (`var q: List<Shape> = squares; q = squares`).
         */
        private fun readsNarrower(e: IrTypeOperatorCall): Boolean {
            val v = (e.argument as? IrGetValue)?.symbol?.owner ?: return false
            if (e.operator != IrTypeOperator.IMPLICIT_CAST || v.origin != IrDeclarationOrigin.DEFINED) return false
            if (FuncTypes.isFunctionType(e.argument.type) && FuncTypes.isFunctionType(e.typeOperand) || TypeMapper.isComparator(e.argument.type) && TypeMapper.isComparator(e.typeOperand))
                return TypeMapper.map(e.argument.type.makeNotNull()) != TypeMapper.map(e.typeOperand.makeNotNull())
            val sequence = TypeMapper.isSequence(e.argument.type)
            fun element(t: IrType) = if (!sequence) listElem(t) else if (TypeMapper.isSequence(t)) typeArgOf(t, 0) else null
            val a = element(e.argument.type) ?: return false
            val b = element(e.typeOperand) ?: return false
            return TypeMapper.map(a).let { it != null && it != TypeMapper.map(b) }
        }

        /** P-743 (ADR-0068): why the test or cast [e] is not supported, and what to write instead. */
        private fun typeTestReason(e: IrTypeOperatorCall): String {
            val operand = e.argument.type
            val target = e.typeOperand.makeNotNull()
            val fq = TypeMapper.fqName(target).orEmpty()
            val cast = e.operator == IrTypeOperator.CAST || e.operator == IrTypeOperator.SAFE_CAST
            val sealed = "use a sealed interface for the kinds of value you expect"
            val collection = fq.startsWith("kotlin.collections.") && fq != "kotlin.collections.Map.Entry" || fq == "kotlin.sequences.Sequence" || Builtins.isArrayClass(fq)
            // a final type: its values are no Go interface, which alone Go tests
            val fixed = !TypeMapper.isGoAny(operand) && !TypeMapper.isInterface(operand) && !TypeMapper.isTypeParam(operand) && !TypeMapper.isErased(operand) &&
                !(cast && TypeMapper.userClass(operand) != null)
            if (readsNarrower(e)) return "Kotlin reads the variable as the type of the value it was given last, and the two Go types differ. Read it as the type it is declared with, " +
                "`val ${if (FuncTypes.isFunctionType(operand)) "f" else if (TypeMapper.isComparator(operand)) "c" else "xs"}: ${TypeMapper.typeText(operand, variance = true)} = ${(e.argument as IrGetValue).symbol.owner.name.asString()}`"
            if (fixed) return "a value of this type cannot be tested for or cast to another type at run time. Use it as the type it is declared with"
            if (collection) {
                val name = fq.substringAfterLast('.')
                val noun = when {
                    Builtins.isArrayClass(fq) -> "an array"
                    name.endsWith("Map") -> "a map"
                    name.endsWith("Set") -> "a set"
                    name.endsWith("List") -> "a list"
                    else -> "`$name`"
                }
                return if (cast && noun != "an array" && name != "Sequence" && !name.startsWith("Linked"))
                    "a cast can name a `List`, `Collection`, `Set` or `Map` (also mutable) with type arguments without `*`, `in` or `out`, such as `as List<Int>`. Cast to one of them, or declare the value with the type you need"
                else "$noun has no type of its own at run time in Go. Declare the value with the type you need, or $sealed"
            }
            if (TypeMapper.userClass(target) != null && TypeMapper.isErased(target))
                return "`${TypeMapper.typeText(target).substringBefore('<')}` is generic, and Go cannot test for it with `*`, `in` or `out`. Test for a class that implements it, or declare the value with the type you need"
            if (FuncTypes.isFunctionType(target)) return "a function cannot be told apart by its type at run time. Declare the value with that function type, or wrap it in a class of your own and test for the class"
            val enum = TypeMapper.userClass(target)?.takeIf { it.kind == ClassKind.ENUM_CLASS }
            if (enum != null) {
                val entry = enum.declarations.filterIsInstance<IrEnumEntry>().firstOrNull()?.name?.asString()
                // the value read in an `is Color?` branch of such a `when`
                if (e.operator == IrTypeOperator.IMPLICIT_CAST && e.typeOperand.isMarkedNullable())
                    return "an enum is a plain number in Go, and a value cannot be read as `${TypeMapper.typeText(e.typeOperand, variance = true)}` after this test. Test for `is ${TypeMapper.typeText(target, variance = true)}` and leave `null` to the `else`"
                return "an enum is a plain number in Go, and outside a `when` this test or cast of it is not supported. Test for it in a `when (x)` whose branches are all `is` tests " +
                    "(`is ${TypeMapper.typeText(target, variance = true)} ->`), declare the value as `${TypeMapper.typeText(target, variance = true)}`" + (entry?.let { ", or compare it with an entry (`== ${TypeMapper.typeText(target).substringBefore('<')}.$it`)" } ?: "")
            }
            return when (fq) {
                "kotlin.Pair", "kotlin.Triple", "kotlin.collections.Map.Entry" -> {
                    val name = TypeMapper.typeText(target).substringBefore('<')
                    val why = "`$name` has its type arguments in its Go type, which `*` does not name"
                    val declare = "declare the value with the type you need, or use a data class of your own and test for that"
                    when {
                        fq == "kotlin.collections.Map.Entry" -> "$why. ${declare.replaceFirstChar(Char::uppercase)}"
                        cast -> "$why. Cast with the type arguments (`as $name<${List(if (fq == "kotlin.Pair") 2 else 3) { "Int" }.joinToString()}>`), or declare the value with the type you need"
                        else -> "$why, so its values cannot be read after this test. To only test for it, write `if (x is ${TypeMapper.typeText(target, variance = true)})` or a `when` without a subject. To read the values, $declare"
                    }
                }
                "kotlin.CharSequence" -> "there is no `CharSequence` at run time, the only text type here is `String`. Test for `String`"
                "kotlin.Comparable" -> "`Comparable` is no type at run time in Go. Test for the types you expect, such as `String` or `Int`, or for an interface of your own"
                else -> "`${TypeMapper.typeText(target, variance = true)}` cannot be tested for or cast to at run time. Declare the value with that type, or $sealed"
            }
        }

        /**
         * P-261 (GK-104): the synthetic `else -> noWhenBranchMatchedException()` of a `when` that Kotlin sees as exhaustive only through what an earlier `return`
         * ruled out (`if (s == C) return` before `when (s) { A -> ..; B -> .. }`): [gokotlin.backend.lower.WhenLowering] keeps it (it removes it only when the
         * branches name every entry / subtype), and it is `panic(rt.NewNoWhenBranchMatchedException(nil, nil))`, Kotlin's exception without a message
         * (ADR-0006: a `catch (e: NoWhenBranchMatchedException)` sees it). A `panic` call is a terminating statement, so a `switch` that ends a function with it as its `default` needs nothing more.
         */
        private fun noWhenBranchMatched(p: SourcePos?): GoExpr =
            Call(Ident("panic"), listOf(Call(Selector(Ident(imports.use(Templates.RT)), "NewNoWhenBranchMatchedException"), listOf(Ident("nil"), Ident("nil")), pos = p)), pos = p)

        /**
         * `x!!` (S3-09): the value of a box (`rt.Deref(n)`) or the reference itself (`rt.NotNil(c)`); both panic with `NullPointerException` when
         * there is nothing (a `NullPointerException`, S4-02, Q97).
         */
        private fun notNull(c: IrCall): GoExpr? {
            val arg = c.arguments.singleOrNull() ?: run { unsupported(c, "!! without an operand"); return null }
            val x = expr(arg) ?: return null
            val rt = Ident(imports.use(Templates.RT))
            // P-243: `x!!` of a `val` that a test around it proved non-null (`if (x != null) f(x!!)`, the stdlib's `filterNotNull`): the value, no check
            if (knownNonNull(arg) && !TypeMapper.isOpt(arg.type)) {
                if (TypeMapper.isBoxed(arg.type)) return if (c.type.isMarkedNullable() && isGoValue(c.type)) x else Star(x, pos(c))
                if (TypeMapper.isNilable(arg.type) || TypeMapper.isTypeParam(arg.type) || TypeMapper.isCollection(arg.type)) return x
            }
            return when {
                TypeMapper.isOpt(arg.type) -> Call(Selector(x, "Get", pos(c)), pos = pos(c))
                TypeMapper.isBoxed(arg.type) && c.type.isMarkedNullable() && isGoValue(c.type) -> Call(Selector(rt, "NotNilPtr"), listOf(x), pos = pos(c)) // P-816: the box itself ([asPlace])
                TypeMapper.isBoxed(arg.type) -> Call(Selector(rt, "Deref"), listOf(x), pos = pos(c))
                // P-451: `resp.body!!` of a Go value that the binding declares non-null is checked by its `rt.NonNil` already
                x is Call && (x.fn as? Selector)?.let { it.sel == "NonNil" && (it.x as? Ident)?.name == imports.use(Templates.RT) } == true -> x
                TypeMapper.isNilable(arg.type) || TypeMapper.isTypeParam(arg.type) || TypeMapper.isCollection(arg.type) -> Call(Selector(rt, notNilHelper(arg.type)), listOf(x), pos = pos(c))
                // P-67: the operand is already known to be non-null (smart cast, elvis, null check); the frontend warns, the value is the operand
                !arg.type.isMarkedNullable() -> x
                else -> { unsupported(c, "!! on ${TypeMapper.typeText(arg.type)}"); null }
            }
        }

        /**
         * P-331 (MK-23): the `rt` function of `x!!` (and of `x as ByteArray` of a `ByteArray?`) by the Go type of `x`. A collection or an array is a Go slice, map or
         * pointer (`MutableList<T>` is `*[]T`), whose nil `rt.NotNilSlice` / `rt.NotNilMap` / `rt.NotNilPtr` test with `==`: `rt.NotNil` converts its operand to an
         * `any` for its reflective test, which allocates a copy of a slice header and moves a local map or list to the heap. Everything else (a class reference, an
         * interface, a type parameter) stays `rt.NotNil`. The NullPointerException is the same.
         */
        private fun notNilHelper(type: IrType): String {
            if (!TypeMapper.isNullableCollection(type) && !TypeMapper.isNullableArray(type) && !TypeMapper.isCollection(type)) return notNilClassHelper(type)
            return when (val g = TypeMapper.map(type)) {
                is GoType.Map -> "NotNilMap"
                is GoType.Pointer -> "NotNilPtr"
                else -> if (TypeMapper.isSliceType(g)) "NotNilSlice" else "NotNil"
            }
        }

        /**
         * P-371: the `rt` function of `x!!` of a class reference or a Kotlin interface. A reference to a class (of the program or a Go struct) is a Go pointer,
         * whose typed nil is the nil pointer itself: `rt.NotNilPtr` tests it with `==` where `rt.NotNil` converts it to an `any` and asks `reflect`. A Kotlin
         * interface (or open class) value is the nil interface for null, never a typed nil (a nullable class reference is converted by `rt.IfaceOrNil`), so
         * `rt.NotNilIface` is a compare too. Everything else (a Go interface, `Any?`, an exception, a type parameter) keeps `rt.NotNil`, whose typed-nil rule
         * and unwrapping of an `rt.Opt` it needs. The NullPointerException is the same.
         */
        private fun notNilClassHelper(type: IrType): String {
            if (TypeMapper.isTypeParam(type) || TypeMapper.isException(type)) return "NotNil"
            val isClass = TypeMapper.userClass(type) != null || TypeMapper.goClass(type) != null
            return when (val mapped = TypeMapper.map(type)) {
                is GoType.Pointer -> if (isClass) "NotNilPtr" else "NotNil"
                is GoType.Named -> if (TypeMapper.userClass(type) != null && TypeMapper.isInterface(type) && mapped.name != "any" && !TypeMapper.isErased(type)) "NotNilIface" else "NotNil"
                else -> "NotNil"
            }
        }

        /** `throw e` is `panic(e)`: the exception is a Go value of `rt.Throwable` (ADR-0006), what `catch` and `rt.Uncaught` recover. */
        private fun throwStatement(t: IrThrow): GoStmt? {
            val exception = expr(t.value) ?: return null
            return ExprStmt(Call(Ident("panic"), listOf(exception), pos = pos(t)), pos(t))
        }

        // ------------------------------------------------------------ try / catch / finally (S4-02, spec 05-exceptions.md#try-lowering)

        /**
         * `try { body } catch (e: A) { c1 } catch (e: B) { c2 } finally { f }` is one func literal that is called at once:
         *
         *     func() {
         *         defer func() { f }()                          // finally: runs on every way out, last
         *         defer func() {                                // catch: runs first (deferred calls run last in, first out)
         *             if _t1 := recover(); _t1 != nil {
         *                 switch e := rt.ToThrowable(_t1).(type) {
         *                 case rt.A: c1
         *                 case rt.B: c2
         *                 default: panic(_t1)                   // not caught: the original value goes on, same pointer and stack
         *                 }
         *             }
         *         }()
         *         body
         *     }()
         *
         * `recover()` is called directly by the deferred func literal, which is the only place it works. A panic of a catch body replaces the
         * one in flight (it is a new panic of a deferred call), and one of the `finally` block replaces both. Without a catch there is only
         * the `defer` of the `finally`; without a finally only the one of the catch. The value of a `try` expression is stored by the
         * body and the catches into a temporary (ExpressionToStatementLowering).
         *
         * A `return`, `break` or `continue` in the body or a catch that leaves the closure sets a flag (and the result temporary) and returns
         * from the closure; after the call the flag is tested and the jump is made in the code around ([TryFrame], [leaveTry]). A `try` that
         * cannot complete (its type is Nothing) makes its last jump unconditional, which also ends a function for Go. A jump out of a
         * `finally` block cancels the exception in flight: that deferred func recovers it first and panics again unless it jumped ([cancelingFinally]).
         * It replaces a jump of the body or a catch too (P-848): it sets the flag again, also where it is the last way out, which else needs none.
         * A `return` of a constructor leaves the closure the same way; the code around returns the new object.
         */
        private fun tryStatement(t: IrTry, out: MutableList<GoStmt>) {
            if (errorCheckTry(t, out)) return
            val p = pos(t)
            val rt = Ident(imports.use(Templates.RT))
            val fn = currentFn
            val escapes = escapesOf(listOf(t.tryResult) + t.catches.map { it.result } + listOfNotNull(t.finallyExpression))
            val finallyJumps = t.finallyExpression?.let { escapesOf(listOf(it)).isNotEmpty() } == true
            val keys = escapes.keys.toList()
            // P-848: a way out that the body or a catch took has set its flag before the `finally` runs
            val flagged = finallyJumps && escapesOf(listOf(t.tryResult) + t.catches.map { it.result }).keys.any { it != keys.last() }
            val nothing = t.type.isNothing() || cannotComplete(t)
            var flag: String? = null
            var result: String? = null
            if (keys.size >= 2 || (keys.size == 1 && !nothing)) {
                flag = freshTemp()
                out += VarStmt(flag, GoType.Named(null, if (keys.size == 1) "bool" else "int"), null, p)
            }
            if (EscapeKey.RETURN in keys && fn != null && fn !is IrConstructor && !hasNoResult(fn)) {
                result = freshTemp()
                out += VarStmt(result, declType(fn, fn) ?: return, null, p)
            }
            val frame = TryFrame(breakables.size, keys, flag, keys.size == 1, result, nothing)
            val body = ArrayList<GoStmt>()
            tryFrames += frame
            try {
                t.finallyExpression?.let { f -> body += if (finallyJumps) Defer(Call(FuncLit(Signature(), frame.inFinally(flagged) { cancelingFinally(f, p) }, p), pos = p), p) else deferFinally(t, p) }
                if (t.catches.isNotEmpty()) body += Defer(Call(FuncLit(Signature(), Block(listOf(catchHandler(t, rt) ?: return), p), p), pos = p), p)
                closureBody(t.tryResult, body)
                dropTrailingReturn(body) // the closure ends here anyway
            } finally {
                tryFrames.removeAt(tryFrames.size - 1)
            }
            out += ExprStmt(Call(FuncLit(Signature(), Block(body, p), p), pos = p), p)
            for ((i, key) in keys.withIndex()) {
                val jump = escapes.getValue(key)
                val action = ArrayList<GoStmt>()
                when (key.kind) {
                    EscapeKey.BREAK -> jump(jump as IrBreakContinue, isBreak = true, action)
                    EscapeKey.CONTINUE -> jump(jump as IrBreakContinue, isBreak = false, action)
                    EscapeKey.SELECT -> selectExit(jump, key.loop!!, action)
                    else -> if (fn is IrConstructor) constructorReturn(jump, action) else returnValue(jump, result?.let { Ident(it, pos(jump)) }, action)
                }
                val jp = pos(jump)
                val unconditional = flag == null || (nothing && i == keys.lastIndex)
                out += if (unconditional) action else listOf(If(cond = if (frame.boolFlag) Ident(flag, jp) else Binary("==", Ident(flag, jp), BasicLit.int(i + 1L, jp), jp), then = Block(action, jp), pos = jp))
            }
            // a try that always throws ends no function for Go: nothing follows it
            if (nothing && keys.isEmpty()) out += ExprStmt(Call(Ident("panic"), listOf(Call(Selector(rt, "Unreachable"), emptyList(), pos = p)), pos = p), p)
        }

        /**
         * P-248: the body [e] of a `try` closure (S4-02). A `try` that ends it (also as the last statement of plain blocks, an inlined `use`) and that nothing
         * jumps out of is deferred by the closure itself instead of a closure of its own: its `finally` and catch handler are deferred after the outer ones,
         * so they run first, as the inner closure's did, and nothing of the outer closure runs after its body. Its own body is treated the same way.
         */
        private fun closureBody(e: IrExpression, out: MutableList<GoStmt>) {
            val statements = (e as? IrContainerExpression)?.takeIf { it.origin == null }?.statements
            val blocks = ArrayList<IrBlock>()
            var y: org.jetbrains.kotlin.ir.IrStatement? = statements?.lastOrNull()
            while (y is IrBlock && y.origin == null && y.statements.isNotEmpty()) { blocks += y; y = y.statements.last() }
            val t = y as? IrTry
            if (statements == null || t == null || (t.catches.isEmpty() && t.finallyExpression == null) || shapes.errorCheck(t, currentFn) != null ||
                escapesOf(listOf(t.tryResult) + t.catches.map { it.result } + listOfNotNull(t.finallyExpression)).isNotEmpty()) {
                out += block(e).stmts
                return
            }
            for (s in statements.dropLast(1)) statement(s, out)
            val p = pos(t)
            val rt = Ident(imports.use(Templates.RT))
            // Kotlin's scope of a block ends with it, Go's block is the closure's: a name that another local of the function has keeps a block of its own
            val prefix = blocks.flatMap { it.statements.dropLast(1) }
            val level = if (prefix.all(::unshared)) out else ArrayList()
            for (s in prefix) statement(s, level)
            val nothing = t.type.isNothing() || cannotComplete(t)
            // the frame the inner closure had: nothing jumps out of it
            tryFrames += TryFrame(breakables.size, emptyList(), null, false, null, nothing)
            val body = ArrayList<GoStmt>()
            try {
                t.finallyExpression?.let { level += deferFinally(t, p) }
                if (t.catches.isNotEmpty()) level += Defer(Call(FuncLit(Signature(), Block(listOf(catchHandler(t, rt) ?: return), p), p), pos = p), p)
                closureBody(t.tryResult, body)
            } finally {
                tryFrames.removeAt(tryFrames.size - 1)
            }
            val declared = (t.tryResult as? IrContainerExpression)?.statements.orEmpty()
            if (declared.all(::unshared)) level += body else level += Block(body, pos(t.tryResult))
            if (level !== out) out += Block(level, p)
        }

        /**
         * P-246 (ADR-0006 amendment): the `try` [t] whose body can throw only through the `error` of its Go calls ([TryShapes.errorCheck]) as Go checks that
         * error, without a closure:
         *
         *     n, err := strconv.Atoi(s)              // val n = atoi(s), the statement of the body that holds the call
         *     if err != nil {
         *         e := rt.Catch[rt.Exception](err)   // the exception that rt.Must would have thrown; one that is no Exception is thrown on
         *         <catch>
         *     }
         *     <rest of the body>                     // after the `if` when the catch cannot complete, else in its `else`
         *
         * The statements of the body before the call run first; they and the rest cannot throw. The value of a `try` expression (`var _t1 int` right before) is
         * declared by the call itself (`_t1, err := f()`). A declaration of the body moves into the block around only when no other local of the function has its
         * Go name; otherwise the `if` scopes the call's variables (`if x, err := f(); err != nil { ... } else { ... }`). False when [t] is no error check.
         *
         * P-272: a body with several Go calls checks each call where it is, with a copy of the catch ([checkSite]); a catch that completes puts the rest of the
         * body after a call into the `else` of its check (`if ...; err != nil { <catch> } else if y, err := g(x); err != nil { <catch> } else { ... }`).
         */
        private fun errorCheckTry(t: IrTry, out: MutableList<GoStmt>): Boolean {
            val plan = shapes.errorCheck(t, currentFn) ?: return false
            val st = plan.statements
            val prefix = st.subList(0, plan.sites.first().index)
            // the statements before the call are generated into the block around: their declarations must not meet another of their name there
            if (prefix.any { it is IrVariable && !uniqueLocal(it) }) return false
            // P-272: a later copy of the catch is in the scope of the body's declarations before its call; TryShapes.errorCheck made sure that none of them has
            // the Go name of a local the catch uses (`hides`)
            val c = plan.catch
            val catchType = goType(c, c.catchParameter.type) ?: return true
            val rt = Ident(imports.use(Templates.RT))
            for (s in prefix) statement(s, out)
            val err = freeName("err")
            checkSite(plan, 0, ErrorCatch(c, plan.catchKind, catchType, rt, err, !cannotComplete(c.result)), out)
            // a `try` that cannot complete: Go must see that as well where it ends a function
            if (cannotComplete(t) && !TryShapes.terminating(out.lastOrNull())) out += unreachable(pos(t))
            return true
        }

        /**
         * The check of the Go call of site [i] of [plan] and everything of the body after it (the statements up to the next call, then that call's check), into
         * [out]. The rest after the check follows the `if` when the catch cannot complete and its declarations meet no other of their names in the block around;
         * otherwise it is the `else` of the check.
         */
        private fun checkSite(plan: TryShapes.ErrorCheck, i: Int, k: ErrorCatch, out: MutableList<GoStmt>) {
            val st = plan.statements
            val at = plan.sites[i]
            val next = plan.sites.getOrNull(i + 1)
            val sp = pos(at.call)
            val site = goCalls.errorSite(at.call) ?: return
            val err = k.err
            // the site with the Go value in a variable: `x := _t1` (DECLARE), `x = _t1` (STORE)
            val siteStmt = st[at.index]
            val siteOut = ArrayList<GoStmt>()
            var value: String? = null
            var mergeInto: String? = null
            if (at.kind != TryShapes.SiteKind.CALL) {
                val tmp = freshTemp()
                presets[at.call] = site.value(Ident(tmp, sp)) ?: return
                try { statement(siteStmt, siteOut) } finally { presets.remove(at.call) }
                value = tmp
                val only = siteOut.singleOrNull() as? Assign
                val target = (only?.lhs?.singleOrNull() as? Ident)?.name
                val copies = only != null && target != null && (only.rhs.singleOrNull() as? Ident)?.name == tmp
                val callee = at.call.symbol.owner
                val plainType = callee.typeParameters.isEmpty() && (callee.parent as? IrClass)?.typeParameters.isNullOrEmpty()
                if (copies && at.kind == TryShapes.SiteKind.DECLARE && only.op == ":=" && uniqueLocal(siteStmt as IrVariable)) {
                    value = target; siteOut.clear() // `x, err := f()`: x has the Go type of the value, as `x := rt.Must(f())` gave it
                } else if (copies && at.kind == TryShapes.SiteKind.STORE && only.op == "=" && at.index == 0 && plainType &&
                    (out.lastOrNull() as? VarStmt)?.let { it.name == target && it.more.isEmpty() && it.init == null && it.type == goType(at.call, at.call.type) } == true) {
                    mergeInto = target // `_t1, err := f()` instead of `var _t1 T` and `_t1 = ...`, where `_t1` stays declared in the block around
                }
            }
            val rest = st.subList(at.index + 1, next?.index ?: st.size)
            val restOnly = ArrayList<GoStmt>()
            for (s in rest) statement(s, restOnly)
            if (next != null) checkSite(plan, i + 1, k, restOnly)
            val restDecls = rest.filterIsInstance<IrVariable>()
            // the rest of the body follows the `if` when it does not run after the catch and its declarations meet no other of their names there
            fun flat(restOut: List<GoStmt>, declares: List<IrVariable>) = restOut.isEmpty() || (!k.completes && declares.all { uniqueLocal(it) })
            if (mergeInto != null && flat(restOnly, restDecls)) {
                out.removeAt(out.size - 1)
                value = mergeInto
                siteOut.clear()
            }
            val restOut = siteOut + restOnly
            val isFlat = flat(restOut, restDecls + listOfNotNull((siteStmt as? IrVariable)?.takeIf { siteOut.isNotEmpty() }))
            val catchOut = errorCatch(k.c, k.kind, k.type, k.rt, err, sp) ?: return
            val lhs = when {
                value != null -> listOf(Ident(value, sp), Ident(err, sp))
                site.values == 1 -> listOf(Ident("_", sp), Ident(err, sp))
                else -> listOf(Ident(err, sp))
            }
            val call = Assign(lhs, ":=", listOf(site.call), sp)
            val failed = Binary("!=", Ident(err, sp), Ident("nil", sp), sp)
            // `else { if ... }` where the `if` is the next call's check is `else if ...`
            fun orElse(stmts: List<GoStmt>): GoStmt = (stmts.singleOrNull() as? If)?.takeIf { next != null && rest.isEmpty() } ?: Block(stmts, sp)
            if (catchOut.isEmpty() && restOut.isEmpty() && value == null) {
                // P-291 (X8): `try { c.close() } catch (_: Throwable) { }` drops the error and has nothing else to do: `_ = c.Close()`, not an empty `if`
                out += Assign(lhs.map { Ident("_", sp) }, "=", listOf(site.plain), sp)
            } else if (isFlat && value != null) {
                // `x, err := f()` as a statement of its own declares a new variable (`err` may be one already of this block)
                out += call
                out += If(cond = failed, then = Block(catchOut, sp), pos = sp)
                out += restOut
            } else if (catchOut.isEmpty() && !isFlat) {
                // `catch (e: Throwable) { }`: only the success has something to do
                out += If(init = call, cond = Binary("==", Ident(err, sp), Ident("nil", sp), sp), then = Block(restOut, sp), pos = sp)
            } else {
                out += If(init = call, cond = failed, then = Block(catchOut, sp), els = if (isFlat || restOut.isEmpty()) null else orElse(restOut), pos = sp)
                if (isFlat) out += restOut
            }
        }

        /** The catch of an error check: `e := rt.Catch[rt.Exception](err)` when `e` is read, `rt.Catch[...](err)` alone (it still throws what the clause does not catch), then the catch body. */
        private fun errorCatch(c: IrCatch, kind: String, type: GoType, rt: Ident, err: String, sp: SourcePos?): List<GoStmt>? {
            val out = ArrayList<GoStmt>()
            val caught = Call(Selector(rt, "Catch", sp), listOf(Ident(err, sp)), targs = listOf(type), pos = sp)
            if (c.catchParameter.symbol in reads) out += Assign(listOf(Ident(local(c.catchParameter, c.catchParameter) ?: return null, sp)), ":=", listOf(caught), sp)
            else if (kind != "Throwable") out += ExprStmt(caught, sp)
            out += block(c.result).stmts
            return out
        }

        /**
         * The `finally` block of [t] as a `defer`: the call of a method without arguments on a receiver that stays the same until the block runs
         * ([TryShapes.deferredCall], P-272: a `val`, a parameter, a temporary of the lowering) is `defer c.Unlock()` (P-125); any other block is the deferred
         * func literal.
         */
        private fun deferFinally(t: IrTry, p: SourcePos?): GoStmt {
            val b = block(t.finallyExpression!!)
            // P-291 (X8): a call whose results the block drops (`_ = rows.Close()`, the `fResult` twin or a Go error caught and ignored) is deferred as it is: a
            // deferred call's results are dropped too
            val call = plainCall(b)
            // the arguments of a package function (P-291, `defer os.RemoveAll(dir)`) are names and literals that TryShapes found stable
            if (call != null && call.fn is Selector && call.args.all { it is Ident || it is BasicLit } && shapes.deferredCall(t) != null) return Defer(call, p)
            return Defer(Call(FuncLit(Signature(), b, p), pos = p), p)
        }

        /** The one call that is the block [b] (`x.f(a)`, or `_ = x.f(a)`), when nothing but that call would run at a `defer` of it: its function, receiver and arguments are names, fields and literals. */
        private fun plainCall(b: Block): Call? {
            val call = when (val only = b.stmts.singleOrNull()) {
                is ExprStmt -> only.expr as? Call
                is Assign -> (only.rhs.singleOrNull() as? Call)?.takeIf { only.op == "=" && only.lhs.all { (it as? Ident)?.name == "_" } }
                else -> null
            } ?: return null
            fun plain(e: GoExpr): Boolean = when (e) {
                is Ident, is BasicLit -> true
                is Selector -> plain(e.x)
                is Paren -> plain(e.x)
                is Binary -> plain(e.l) && plain(e.r)
                else -> false
            }
            return call.takeIf { it.targs.isEmpty() && (it.fn is Ident || it.fn is Selector) && plain(it.fn) && it.args.all(::plain) }
        }

        /**
         * A `finally` block with a `return`, `break` or `continue` (Q134): the jump cancels the exception in flight, so the deferred func recovers it first
         * and puts it back when the block ends without jumping. The jump itself is the one of any other way out of the closure (a flag and `return`).
         */
        private fun cancelingFinally(f: IrExpression, p: SourcePos?): Block {
            val stmts = ArrayList<GoStmt>()
            if (cannotComplete(f)) { // it always jumps: nothing to put back
                stmts += ExprStmt(Call(Ident("recover"), pos = p), p)
                stmts += block(f).stmts
                dropTrailingReturn(stmts)
                return Block(stmts, p)
            }
            val recovered = freshTemp()
            stmts += Assign(listOf(Ident(recovered, p)), ":=", listOf(Call(Ident("recover"), pos = p)), p)
            stmts += block(f).stmts
            stmts += If(cond = Binary("!=", Ident(recovered, p), Ident("nil", p), p), then = Block(listOf(ExprStmt(Call(Ident("panic"), listOf(Ident(recovered, p)), pos = p), p)), p), pos = p)
            return Block(stmts, p)
        }

        /** A bare `return` that ends a func literal's body (or the last statement of its deferred func) is what falling off the end does. */
        private fun dropTrailingReturn(stmts: MutableList<GoStmt>) {
            if ((stmts.lastOrNull() as? Return)?.results?.isEmpty() == true) stmts.removeAt(stmts.size - 1)
        }

        /** The body of the deferred func that catches: `if _t := recover(); _t != nil { switch e := rt.ToThrowable(_t).(type) { case rt.A: ...; default: panic(_t) } }`. */
        private fun catchHandler(t: IrTry, rt: Ident): GoStmt? {
            val p = pos(t)
            val recovered = freshTemp()
            // Go declares one binding for the whole switch: the one of the first catch that reads its parameter; another clause that reads its own copies it
            // a clause whose Go type an earlier clause has is unreachable (the first match wins, and Go rejects a duplicate case): it is dropped
            val seen = HashSet<GoType>()
            val kept = ArrayList<IrCatch>()
            for (c in t.catches) if (seen.add(goType(c, c.catchParameter.type) ?: return null)) kept += c
            val bind = kept.firstOrNull { it.catchParameter.symbol in reads }?.let { local(it.catchParameter, it.catchParameter) }
            val cases = ArrayList<TypeCase>()
            for (c in kept) {
                val cp = pos(c)
                val stmts = ArrayList<GoStmt>()
                if (c.catchParameter.symbol in reads) {
                    val name = local(c.catchParameter, c.catchParameter) ?: return null
                    if (name != bind) stmts += Assign(listOf(Ident(name, cp)), ":=", listOf(Ident(bind!!, cp)), cp)
                }
                stmts += block(c.result).stmts
                dropTrailingReturn(stmts) // the type switch is the last thing the deferred func does
                cases += TypeCase(listOf(goType(c, c.catchParameter.type) ?: return null), stmts)
            }
            // `catch (e: Throwable)` catches everything: no clause can be left over
            if (t.catches.none { TypeMapper.exceptionClass(it.catchParameter.type)?.let { c -> TypeMapper.exceptionName(c) } == "Throwable" }) {
                cases += TypeCase(null, listOf(ExprStmt(Call(Ident("panic"), listOf(Ident(recovered, p)), pos = p), p)))
            }
            val subject = Call(Selector(rt, "ToThrowable"), listOf(Ident(recovered, p)), pos = p)
            return If(
                init = Assign(listOf(Ident(recovered, p)), ":=", listOf(Call(Ident("recover"), pos = p)), p),
                cond = Binary("!=", Ident(recovered, p), Ident("nil", p), p),
                then = Block(consumerPanic(t, recovered, p) + TypeSwitch(bind = bind, x = subject, cases = cases, pos = p), p),
                pos = p,
            )
        }

        /**
         * P-505: `if away { panic(_t1) }`, the first statement of the handler of a `try` around a `yield`: an exception of the consumer goes on as the value it is (also the
         * stop of a `Flow`, which is no Throwable). SequenceScopeLowering puts the test into every `catch` ([GoktOrigins.CONSUMER_PANIC]); there it prints nothing.
         */
        private fun consumerPanic(t: IrTry, recovered: String, p: SourcePos?): List<GoStmt> {
            var first: IrElement? = t.catches.first().result
            while (first is IrContainerExpression) first = first.statements.firstOrNull()
            val test = (first as? IrWhen)?.takeIf { it.origin == GoktOrigins.CONSUMER_PANIC }?.branches?.first()?.condition ?: return emptyList()
            return listOf(If(cond = expr(test) ?: return emptyList(), then = Block(listOf(ExprStmt(Call(Ident("panic"), listOf(Ident(recovered, p)), pos = p), p)), p), pos = p))
        }

        /** What leaves a `try` closure: flag (when the `try` has more than one way out) and return from the closure; the code after the call acts on it. */
        private fun leaveTry(frame: TryFrame, key: EscapeKey, at: IrElement, out: MutableList<GoStmt>) {
            val p = pos(at)
            val i = frame.keys.indexOf(key)
            val flag = frame.flag
            if (i >= 0 && flag != null && (frame.flagged || !(frame.nothing && i == frame.keys.lastIndex))) {
                out += Assign(listOf(Ident(flag, p)), "=", listOf(if (frame.boolFlag) Ident("true", p) else BasicLit.int(i + 1L, p)), p)
            }
            out += Return(emptyList(), p)
        }

        /**
         * The `return`s, `break`s and `continue`s in [parts] that leave them: a return of the function being generated, a jump to a loop that is
         * not inside [parts]. The first of each kind and target is the one that the code after the closure repeats. Lambdas and local classes have
         * jumps of their own.
         */
        private fun escapesOf(parts: List<IrElement>): LinkedHashMap<EscapeKey, IrExpression> {
            val found = LinkedHashMap<EscapeKey, IrExpression>()
            val loops = HashSet<IrLoop>()
            val innerCases = HashSet<IrFunction>() // the case lambdas of a `select` inside [parts]: their `return@case` stays inside
            val fn = currentFn
            val visitor = object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitLoop(loop: IrLoop) { loops += loop; super.visitLoop(loop) }
                override fun visitBreak(jump: IrBreak) { if (jump.loop !in loops) found.putIfAbsent(EscapeKey(EscapeKey.BREAK, jump.loop), jump) }
                override fun visitContinue(jump: IrContinue) { if (jump.loop !in loops) found.putIfAbsent(EscapeKey(EscapeKey.CONTINUE, jump.loop), jump) }
                override fun visitReturn(expression: IrReturn) {
                    val target = expression.returnTargetSymbol.owner
                    if (target === fn) found.putIfAbsent(EscapeKey.RETURN, expression)
                    else if (target is IrFunction && target !in innerCases) caseTargets[target]?.let { found.putIfAbsent(EscapeKey(EscapeKey.SELECT, it), expression) }
                    super.visitReturn(expression)
                }
                // the lambdas of a `select` are its cases (P-31): their jumps are jumps of the code around
                override fun visitCall(expression: IrCall) {
                    if (isSelectPart(expression)) {
                        for (a in expression.arguments) {
                            val lambda = a as? IrFunctionExpression
                            if (lambda == null) a?.accept(this, null) else { innerCases += lambda.function; lambda.function.body?.accept(this, null) }
                        }
                    } else super.visitCall(expression)
                }
                override fun visitFunction(declaration: IrFunction) {}
                override fun visitFunctionExpression(expression: IrFunctionExpression) {}
                override fun visitClass(declaration: IrClass) {}
            }
            for (part in parts) part.accept(visitor, null)
            return found
        }

        /** `a && b` / `a || b` are `when` with origin ANDAND / OROR in IR. */
        private fun logical(w: IrWhen): GoExpr? {
            val b0 = w.branches.firstOrNull()
            val p = pos(w)
            return when {
                w.origin == IrStatementOrigin.ANDAND && b0 != null -> bin("&&", b0.condition, b0.result, p, rightWhen = true)
                w.origin == IrStatementOrigin.OROR && b0 != null && w.branches.size == 2 -> bin("||", b0.condition, w.branches[1].result, p, rightWhen = false)
                else -> { unsupported(w, "a `when` or `if` as a value in this place"); null }
            }
        }

        /** [rightWhen]: the right operand is evaluated only when the left one is true (`&&`) or false (`||`); null for an operator that evaluates both. */
        private fun bin(op: String, l: IrExpression, r: IrExpression, p: SourcePos?, rightWhen: Boolean? = null): GoExpr? {
            val gl = expr(l)
            val gr = if (rightWhen == null) expr(r) else assuming(l, rightWhen) { expr(r) }
            return if (gl != null && gr != null) Binary(op, gl, gr, p) else null
        }

        // ------------------------------------------------------------ locals known to be non-null (P-243)

        /**
         * The `val`s and parameters (their symbols) and the final fields read through one of them ([FieldOf]) that a test around the code being generated
         * proved non-null (how many tests did, for nesting); a lookup only.
         */
        private val knownNonNull = HashMap<Any, Int>()

        /** The key of [e] in [knownNonNull]: a stable `val` or parameter, or a final field (that this function does not set) of one; null for anything else. */
        private fun stableKey(e: IrExpression): Any? {
            if (e is IrGetField) {
                val receiver = e.receiver as? IrGetValue ?: return null
                if (!e.symbol.owner.isFinal || e.symbol in assignedFields) return null
                val r = receiver.symbol.owner
                val stableReceiver = (r is IrValueParameter && read(receiver.symbol)) || (r is IrVariable && r.neverChanges)
                return if (stableReceiver) FieldOf(receiver.symbol, e.symbol) else null
            }
            val read = e as? IrGetValue ?: return null
            val owner = read.symbol.owner
            // a `val` is set once before any read, though the lowering may set it in branches (`val v = if (c) a else null`); a parameter is never set in
            // Kotlin, but a lowering may set it (tailrec), so only one that nothing assigns
            val stable = (owner is IrValueParameter && read(read.symbol)) || (owner is IrVariable && owner.neverChanges)
            return if (stable) read.symbol else null
        }

        /** A parameter (or receiver) that the function does not assign. */
        private fun read(p: IrSymbol): Boolean = p !in assignedValues

        /** True when a test around proved [e] non-null (see [knownNonNull]). */
        private fun knownNonNull(e: IrExpression): Boolean = stableKey(e)?.let { it in knownNonNull } == true

        /** Runs [f] knowing what the condition [c] being [truth] says about null (`x != null` true, `x == null` false: `x` is non-null). */
        private inline fun <T> assuming(c: IrExpression, truth: Boolean, f: () -> T): T {
            val facts = ArrayList<Any>().also { nonNullFacts(c, truth, it) }
            for (x in facts) knownNonNull[x] = (knownNonNull[x] ?: 0) + 1
            try {
                return f()
            } finally {
                for (x in facts) { val n = knownNonNull.getValue(x) - 1; if (n == 0) knownNonNull.remove(x) else knownNonNull[x] = n }
            }
        }

        private fun nonNullFacts(c: IrExpression, truth: Boolean, out: MutableList<Any>) {
            if (c is IrWhen && c.branches.isNotEmpty()) {
                val b0 = c.branches[0]
                if (c.origin == IrStatementOrigin.ANDAND && truth) { nonNullFacts(b0.condition, true, out); nonNullFacts(b0.result, true, out) }
                if (c.origin == IrStatementOrigin.OROR && !truth && c.branches.size == 2) { nonNullFacts(b0.condition, false, out); nonNullFacts(c.branches[1].result, false, out) }
                return
            }
            val call = c as? IrCall ?: return
            negatedOperand(call)?.let { nonNullFacts(it, !truth, out); return }
            val kind = Builtins.classify(call.symbol.owner, call.arguments.size) as? CalleeKind.Operator ?: return
            if (kind.unary || (kind.op != "==" && kind.op != "!=") || call.arguments.size != 2) return
            val (a, b) = call.arguments
            val tested = when {
                b is IrConst && b.value == null -> a
                a is IrConst && a.value == null -> b
                else -> null
            } ?: return
            val key = stableKey(tested) ?: return
            if ((kind.op == "!=") == truth) out += key
        }

        private fun const(c: IrConst): GoExpr? {
            val p = pos(c)
            val v = c.value
            // P-07: an unsigned literal is the constant of the signed type of its width (`200u` is the Byte -56): its bits as the unsigned number
            if (v is Number && TypeMapper.fqName(c.type) in Operators.UNSIGNED) {
                return BasicLit(LitKind.INT, c.spelling ?: Operators.unsignedText(v), p)
            }
            if (v is Number) c.spelling?.let { t -> BasicLit(LitKind.INT, t, p).let { return if (v.toLong() < 0) Unary("-", it, p) else it } } // P-542: `0xD8A25E` as written
            return when (v) {
                is String -> if (BasicLit.hasLoneSurrogate(v)) { unsupported(c, "string constant with a lone surrogate (not valid UTF-8; Go strings are UTF-8)"); null } else BasicLit.string(v, p)
                is Boolean -> Ident(v.toString(), p)
                is Int -> number(v.toLong(), p)
                is Long -> number(v, p)
                is Byte -> number(v.toLong(), p)
                is Short -> number(v.toLong(), p)
                is Char -> charLit(c, v, p)
                is Double -> floatLit(c, v, p)
                is Float -> floatLit(c, v.toDouble(), p, v.toString())
                null -> if (TypeMapper.isOpt(c.type)) none(c, TypeMapper.optBase(c.type)) else if (TypeMapper.isTypeParam(c.type)) zero(c, c.type) else if (TypeMapper.isNilable(c.type) || c.type.classFqName?.asString() == "kotlin.Nothing") Ident("nil", p) else { unsupported(c, "null of type ${TypeMapper.typeText(c.type)} (nullable collections and function types have no Go mapping)"); null }
                else -> { unsupported(c, "constant of type ${TypeMapper.typeText(c.type)}"); null }
            }
        }

        private fun floatLit(c: IrConst, v: Double, p: SourcePos?, text: String? = null): GoExpr? =
            // P-479: an Infinity or a NaN (`const val INF = 1.0 / 0.0`) is `math.Inf` / `math.NaN`, as where it is computed in place
            if (v.isNaN() || v.isInfinite()) constant(GoConstants.Const(TypeMapper.fqName(c.type) ?: "kotlin.Double", v), p)
            else if (v == 0.0 && 1 / v < 0) Operators.negativeZero(TypeMapper.fqName(c.type), p, imports) // a Go constant has no sign of zero (S3-25)
            else if (v < 0) Unary("-", BasicLit(LitKind.FLOAT, text?.removePrefix("-") ?: (-v).toString(), p), p)
            else BasicLit(LitKind.FLOAT, text ?: v.toString(), p)


        private fun charLit(c: IrConst, v: Char, p: SourcePos?): GoExpr? {
            val text = when {
                v == '\'' -> "'\\''"
                v == '\\' -> "'\\\\'"
                v == '\n' -> "'\\n'"
                v == '\r' -> "'\\r'"
                v == '\t' -> "'\\t'"
                v.isSurrogate() -> { unsupported(c, "surrogate Char constant (a Go rune is a whole code point)"); return null }
                v.code < 0x20 || v.code == 0x7f -> "'\\x%02x'".format(v.code)
                v.code < 0x7f -> "'$v'"
                else -> "'\\u%04x'".format(v.code)
            }
            return BasicLit(LitKind.CHAR, text, p)
        }

        private fun number(v: Long, p: SourcePos?): GoExpr =
            if (v < 0) Unary("-", BasicLit(LitKind.INT, (if (v == Long.MIN_VALUE) "9223372036854775808" else (-v).toString()), p), p) else BasicLit.int(v, p)

        /**
         * P-181 (GK-045, ADR-0049): `"600".toInt(8)` of a string literal and a literal radix that Go can write (2, 8, 10, 16) is the untyped Go constant in that base:
         * `0o600`, `0xff`, `0b101`, `42` (leading zeros dropped, a decimal one would read as octal in Go; zero is `0`). Only ASCII digits of the radix, no sign, and a
         * value that a Kotlin `Int` literal can have (up to 2^31-1): the value is then the one `strutil.AtoiRadix` computes, and the untyped constant behaves in any
         * expression like the `Int` literal that the backend already writes (a larger one could overflow a constant expression at compile time where the run-time
         * call wraps). The fold changes only how the constant is written. Null for anything else, which stays the run-time call (its exceptions included).
         */
        /**
         * P-302 (D19): `C::class.simpleName`, `x::class.simpleName` and the `T::class.simpleName` of a reified `T` (a class literal after inlining) are the Go string
         * constant of the class's simple name. The instance form is a constant only where the static type is the dynamic type (a final class, an object, a
         * primitive); an open, abstract or sealed class, an interface and `Any` need the run-time class, which Go has no Kotlin name for: a diagnostic.
         */
        private fun classSimpleName(c: IrCall, p: SourcePos?): GoExpr? {
            val receiver = c.arguments.getOrNull(0)
            val type: IrType
            when (receiver) {
                is IrClassReference -> type = receiver.classType
                is IrGetClass -> {
                    val operand = receiver.argument
                    type = operand.type
                    if (!stableOperand(operand)) { unsupported(c, "`::class.simpleName` of an expression that is not a variable (evaluate it into a `val` first)"); return null }
                    val cls = type.classOrNull?.owner
                    val exact = cls != null && cls.kind != ClassKind.INTERFACE && cls.kind != ClassKind.ANNOTATION_CLASS &&
                        (cls.modality == Modality.FINAL || cls.kind == ClassKind.OBJECT) && cls.declarations.none { it is IrClass && it.kind == ClassKind.ENUM_ENTRY }
                    if (!exact) { unsupported(c, "`::class.simpleName` of a value whose static type ${TypeMapper.typeText(type)} is open, abstract, sealed or an interface (the run-time class has no Kotlin name in Go; use `is` checks, or write the class literal `${TypeMapper.typeText(type)}::class.simpleName`)"); return null }
                }
                else -> { unsupported(c, "`simpleName` of a `KClass` value that is not a class literal or `x::class`"); return null }
            }
            val cls = type.classOrNull?.owner
            if (cls == null) { unsupported(c, "`::class.simpleName` of a type that is not a class"); return null }
            if (cls.name.isSpecial) { unsupported(c, "`::class.simpleName` of an anonymous object (Kotlin gives null; the name is not a constant here)"); return null }
            return BasicLit.string(cls.name.asString(), p)
        }

        private fun radixConstant(c: IrCall): GoExpr? = gokotlin.backend.lower.radixLiteral(c)?.let { BasicLit(LitKind.INT, it, pos(c)) }

        /** P-301: `"""…""".trimIndent()` and its relatives of string constants are the Go string constant of the result ([GoConstants.indentedText]). */
        private fun indentConstant(c: IrCall): GoExpr? = GoConstants.indentedText(c)?.let { BasicLit.string(it, pos(c)) }

        /** The name of a function of the package `kotlin` that is an interop intrinsic (S5-05), or null. */
        private fun kotlinFunction(c: IrCall): String? {
            val callee = c.symbol.owner
            if ((callee.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin") return null
            return callee.name.asString().takeIf { it == "defer" || it == "go" || it == "ptr" || it == "send" || it == "select" || it == "zeroValue" }
        }

        /**
         * `defer { … }` / `go { … }` (S5-05) as the statement [stmt] of the lambda's body, a func literal called at once. Only a lambda literal is
         * accepted. When the function has a `defer` in a `try` closure all its `defer`s are appended to a list that runs at the function's end (Q151).
         */
        private fun lambdaStatement(c: IrCall, name: String, p: SourcePos?, stmt: (Call, SourcePos?) -> GoStmt): GoStmt? {
            val lambda = c.arguments.singleOrNull() as? IrFunctionExpression
                ?: run { unsupported(c, "`$name` with something other than a lambda literal: the Go `$name` statement calls a func literal written in place"); return null }
            val fn = funcLit(lambda.function) ?: return null
            val list = deferList
            // P-543: `defer close(ch)`, `defer ticker.Stop()`: no literal when the operands are the same at the end of the function
            if (name == "defer" && list == null) plainCall(fn.body)?.let { call -> if (root?.let { shapes.deferredCall(lambda.function, it) } != null) return stmt(call, p) }
            if (name == "defer" && list != null) return Assign(listOf(Ident(list, p)), "=", listOf(Call(Ident("append"), listOf(Ident(list, p), fn), pos = p)), p)
            return stmt(Call(fn, pos = p), p)
        }

        /** `ch.send(v)` (S5-06) is the Go statement `ch <- v`; the value is converted to the channel's element type (a boxed `Int?`, an interface). */
        private fun sendStatement(c: IrCall, p: SourcePos?): GoStmt? {
            val ch = c.arguments[0] ?: return null
            val value = c.arguments[1] ?: return null
            val elem = c.typeArguments.firstOrNull() ?: run { unsupported(c, "`send` without its type argument"); return null }
            return Send(expr(ch) ?: return null, exprAs(value, elem) ?: return null, p)
        }

        /**
         * `select { onReceive(ch) { v -> … }; onSend(ch, v) { … }; default { … } }` (S5-06) is the Go `select`. The block is read, not run: each statement of it
         * must be a call of [SelectScope] with a lambda literal, which is the body of one case (its parameters are the variables bound by the case, an unread
         * one is dropped). The case bodies are Go statements of the enclosing function, so a `return@onReceive` (which Kotlin allows) has no Go form.
         */
        private fun selectStatement(c: IrCall, p: SourcePos?): GoStmt? {
            val lambda = c.arguments.singleOrNull() as? IrFunctionExpression
                ?: run { unsupported(c, "`select` with something other than a lambda literal: the Go `select` is written in place"); return null }
            val body = lambda.function.body as? IrBlockBody ?: run { unsupported(lambda, "`select` without a block body"); return null }
            // a Go `break` in a case leaves the select: a jump to a loop around it is labelled (P-31)
            val before = ArrayList<GoStmt>()
            val select = within(c) { selectClauses(c, lambda, body, p, before) } ?: return null
            val stmt = if (labels.selectUsed(c)) Labeled(labels.selectFor(c), select, p) else select
            return if (before.isEmpty()) stmt else Block(before + stmt, p)
        }

        /** `select { }` or one of the case calls of [SelectScope]: the calls whose lambdas are read in place (P-31). */
        private fun isSelectPart(c: IrCall): Boolean =
            SelectCalls.isSelect(c) || SelectCalls.isCaseFunction(c.symbol.owner)

        /**
         * The case functions of `gokotlin.concurrent` (P-99, ADR-0039): extensions of `SelectScope` that are read in place like its members, `onDone(ctx)` is
         * `case <-ctx.Done():`, `onAfter(d)` is `case <-time.After(d):`, `onTick(ticker)` is `case <-ticker.C:`. Their Kotlin bodies are never run.
         */
        private fun selectCaseExtension(f: IrSimpleFunction): String? = SelectCalls.caseExtension(f)

        /** The `t := &_t1` that starts the body of a case on a channel of a struct by value (P-137), by the lambda of the case. */
        private val caseConversions = HashMap<IrSimpleFunction, GoStmt>()

        private fun selectClauses(c: IrCall, lambda: IrFunctionExpression, body: IrBlockBody, p: SourcePos?, before: MutableList<GoStmt>): GoStmt? {
            val scope = lambda.function.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }?.symbol
            val clauses = ArrayList<CommClause>()
            var failed = false
            var seenDefault = false
            // P-862: the `return` that ends the block is all there is
            if (body.statements.all { it is IrReturn && it.returnTargetSymbol == lambda.function.symbol }) {
                unsupported(c, "a `select` without a case (it would wait forever; give it one, `onReceive(ch) { v -> }`, `onSend(ch, v) { }` or `default { }`, or leave it out)"); return null
            }
            for (s in body.statements) {
                // the temporaries of an inlined argument of a case (`onAfter((n * 10).milliseconds)`): Go evaluates the channels and values of all cases once, when the `select`
                // is reached, so the variable is declared before the `select` (P-99)
                if (s is IrVariable) { statement(s, before); continue }
                // P-232: the statements that the arguments of the cases need (an `if`, an elvis), made by the expression lowering in source order
                if (s is IrBlock && s.origin == GoktOrigins.SELECT_ARGS) { for (st in s.statements) statement(st, before); continue }
                val call = SelectCalls.caseCall(s, scope)
                if (call == null) { unsupported(s, "${describe(s)} in a `select` block (only onReceive, onReceiveOk, onSend, default and the cases of gokotlin.concurrent are allowed)"); failed = true; continue }
                val owner = call.symbol.owner
                val name = owner.name.asString()
                val block = call.arguments.last() as? IrFunctionExpression
                if (block == null) { unsupported(call, "`$name` with something other than a lambda literal as its block"); failed = true; continue }
                val fn = block.function
                caseTargets[fn] = c
                if (name == "default") {
                    if (seenDefault) { unsupported(call, "more than one `default` in a `select`"); failed = true; continue }
                    seenDefault = true
                    caseBody(fn)?.let { clauses += CommClause(null, it) } ?: run { failed = true }
                    continue
                }
                val cp = pos(call)
                val chan = (if (selectCaseExtension(owner) != null) caseChannel(name, call.arguments[1] ?: continue, cp) else expr(call.arguments[1] ?: continue)) ?: run { failed = true; null } ?: continue
                val comm: GoStmt = when (name) {
                    "onSend" -> Send(chan, exprAs(call.arguments[2]!!, call.typeArguments.first()!!) ?: run { failed = true; null } ?: continue, cp)
                    "onReceive", "onReceiveOk" -> {
                        // the parameters of the lambda are the variables of the case; one that nothing reads is `_` (Go rejects an unused one)
                        val names = fn.parameters.filter { it.kind == IrParameterKind.Regular }.map { prm -> if (prm.symbol in reads) local(prm, prm)?.let { Ident(it, pos(prm)) } else null }
                        // P-137: a channel of a struct by value (`time.After`) hands out the struct; the case variable is the pointer that Kotlin holds: `case _t1 := <-ch:` then `t := &_t1`
                        val valChan = TypeMapper.isValChan(call.arguments[1]?.type ?: return null) && names.firstOrNull() != null
                        val bound = if (valChan) listOf<Ident>(Ident(freshTemp(), cp)) + names.drop(1).map { it ?: Ident("_", cp) } else names.map { it ?: Ident("_", cp) }
                        if (valChan) caseConversions[fn] = Assign(listOf(names[0]!!), ":=", listOf(Unary("&", Ident(bound[0].name, cp), cp)), cp)
                        if (bound.all { it.name == "_" }) ExprStmt(Unary("<-", chan, cp), cp)
                        else Assign(bound, ":=", listOf(Unary("<-", chan, cp)), cp)
                    }
                    // P-99: the cases of gokotlin.concurrent receive a value that nobody reads (a `struct{}` or a time)
                    "onDone", "onAfter", "onTick" -> ExprStmt(Unary("<-", chan, cp), cp)
                    else -> { unsupported(call, "select case $name"); failed = true; continue }
                }
                caseBody(fn)?.let { clauses += CommClause(comm, listOfNotNull(caseConversions.remove(fn)) + it) } ?: run { failed = true }
            }
            return if (failed) null else Select(clauses, p)
        }

        /** The channel of a case of gokotlin.concurrent: `ctx.Done()`, `time.After(d)` or `ticker.C`; [arg] is the Kotlin argument of the case. */
        private fun caseChannel(name: String, arg: IrExpression, p: SourcePos?): GoExpr? {
            val value = expr(arg) ?: return null
            return when (name) {
                "onDone" -> Call(Selector(value, "Done", p), emptyList(), pos = p)
                "onAfter" -> Call(Selector(Ident(imports.use("time"), p), "After", p), listOf(value), pos = p)
                else -> Selector(value, "C", p)
            }
        }

        /** The statements of a case's lambda in the function around it; null when something in it was reported. */
        private fun caseBody(f: IrSimpleFunction): List<GoStmt>? {
            val body = f.body as? IrBlockBody ?: run { unsupported(f, "`select` case without a block body"); return null }
            val out = ArrayList<GoStmt>()
            var statements: List<org.jetbrains.kotlin.ir.IrStatement> = body.statements
            // the implicit `return Unit` that ends a lambda
            (statements.lastOrNull() as? IrReturn)?.takeIf { it.returnTargetSymbol == f.symbol && it.value.isUnitValue() }?.let { statements = statements.dropLast(1) }
            val reported = diagnostics.reports
            for (s in statements) statement(s, out)
            return if (diagnostics.reports == reported) out else null
        }

        private val rejectedZeroValues = HashSet<String>()

        /**
         * P-289 (ADR-0050): `zeroValue<T>()` as an expression: `*new(T)` (a literal where the value is stored or returned, [GoTidy], P-410), the zero struct `&pkg.T{}`
         * of a Go struct, or (P-410, Q710) the empty array or hash-keyed collection; a variable it initialises is `var v T` ([variable]).
         * A type whose Go zero value is no Kotlin value of it (a class of the program, an interface, ...) is reported at the call, which after the inliner is the
         * outermost call site in the program's code ([ZeroValues.classify]).
         */
        private fun zeroValue(c: IrCall, p: SourcePos?): GoExpr? {
            val t = c.typeArguments.singleOrNull() ?: run { unsupported(c, "zeroValue without its type argument"); return null }
            return when (val zero = ZeroValues.classify(t)) {
                // an inline function that calls zeroValue twice (or two that call it) is reported once at the call site
                is ZeroValues.Zero.Rejected -> { if (rejectedZeroValues.add("$p ${zero.why}")) unsupported(c, zero.why) else diagnostics.suppress(); null }
                ZeroValues.Zero.Declared -> Star(Call(Ident("new", p), listOf(TypeExpr(goType(c, t) ?: return null, p)), pos = p), p)
                ZeroValues.Zero.Struct -> Unary("&", CompositeLit((goType(c, t) as? GoType.Pointer)?.elem ?: run { unsupported(c, "zeroValue<${TypeMapper.typeText(t)}>(): the Go struct has no Go type"); return null }, pos = p), p)
                // P-410 (Q710): an empty array `[]int{}`, an empty hash-keyed set or map `rt.HashSetOf[E]()`
                ZeroValues.Zero.Empty -> {
                    val g = goType(c, t) ?: return null
                    val hashed = ZeroValues.hashed(t)
                    if (hashed != null) Call(Selector(Ident(imports.use(Templates.RT), p), hashed.name + "Of", p), emptyList(), targs = hashed.targs, pos = p)
                    else CompositeLit(g, pos = p)
                }
            }
        }

        /** P-309: the `ptr` calls of a parameter that leave their function, per function (computed once; lookups only), and the ones warned about. */
        private val escaping = java.util.IdentityHashMap<IrFunction, Set<IrCall>>()
        private val warnedEscapes = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<IrCall, Boolean>())

        /**
         * P-309: `ptr(x)` of a value parameter or the extension receiver of a function that is not inline is the address of the function's own copy of the argument (S5-05):
         * when the pointer leaves the function (returned, stored in a property or in a variable of an enclosing function, directly or through a local `val`), a write
         * through it never reaches the caller's variable. A warning, the Go is what Kotlin says.
         */
        private fun escapingParameter(c: IrCall, operand: IrGetValue) {
            val param = operand.symbol.owner as? IrValueParameter ?: return
            if (param.kind != IrParameterKind.Regular && param.kind != IrParameterKind.ExtensionReceiver) return
            val f = param.parent as? IrFunction ?: return
            if (f.isInline || c !in escaping.getOrPut(f) { PointerEscapes.of(f) } || !warnedEscapes.add(c)) return
            val what = if (param.kind == IrParameterKind.ExtensionReceiver) "the receiver" else "the parameter `${param.name.asString()}`"
            val name = (f as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.let { "the getter of `${it.name.asString()}`" }
                ?: if (f.name.isSpecial) "a lambda" else "`${f.name.asString()}`"
            warn(c, "`ptr` of $what of $name leaves the function: it points to the function's own copy of the argument, so a write through it does not reach the caller's variable; take `ptr` at the call site and pass the `Ptr`, or make the function `inline`")
        }

        /** The read of a property of a class of the program that has a backing field and a default getter: Go's `p.field`. */
        private fun isFieldRead(c: IrCall): Boolean {
            val getter = c.symbol.owner
            val property = getter.correspondingPropertySymbol?.owner ?: return false
            return property.getter === getter && property.backingField != null && getter.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && !goCalls.handles(getter) && classes.isMember(getter)
        }

        /**
         * P-349: a call of a function with pair results ([PairResults]) is, as a value, the pair of its results ("box canonical"): `rt.MakePair[A, B](f())`,
         * `rt.MakeTriple`, for a nullable result `rt.MakePairNil1(f())` (the niche is component 1: nil when it is nil) or `rt.MakePairOk(f())` (nil when `ok` is false).
         * Every use of a pair works on it as before; the uses that do not need the pair read the results directly ([rawPairCall]: `a, b := f()`, `return f()`,
         * the call as a statement).
         */
        private fun call(c: IrCall): GoExpr? {
            // P-374: the call of a function with the results `(X, bool)` is, as a value, the `X?` that they are: `rt.MakeOpt(f())`
            if (rawPair !== c && OptResults.of(c.symbol.owner) && !goCalls.handles(c.symbol.owner)) {
                val raw = call0(c) ?: return null
                return Call(Selector(Ident(imports.use(Templates.RT), raw.pos), "MakeOpt", raw.pos), listOf(raw), pos = raw.pos).also { optWrappers += it }
            }
            // P-375: the Go interface method called on a Kotlin type with its twin is the twin's call ([call0]), which has the twin's Go results
            val shape = (PairResults.of(c.symbol.owner)?.takeIf { !goCalls.handles(c.symbol.owner) } ?: classes.twinTarget(c)?.let { PairResults.of(it) })
                ?.takeIf { rawPair !== c } ?: return call0(c)
            val raw = call0(c) ?: return null
            return pairValue(c, shape, raw)
        }

        /** P-374: true when [e] casts the read [arg] of a `X?` local to `X` itself (the smart cast after a null test). */
        private fun smartCastOf(e: IrTypeOperatorCall, arg: IrGetValue): Boolean =
            TypeMapper.map(e.typeOperand)?.let { it == (TypeMapper.map(arg.symbol.owner.type) as? GoType.Pointer)?.elem } == true

        /** P-374: the Opts `rt.MakeOpt(b, ok)` of the reads of split locals ([splitOptRead]), by identity: [OptReads] reads `b` and `ok` of them. Never iterated. */
        private val splitOptReads: MutableSet<GoExpr> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** P-374: `rt.MakeOpt(b, ok)`, the `X?` of the local [g] that holds the results `b, ok` of a call ([split]). */
        private fun splitOptRead(split: SplitLookup, g: GoExpr): GoExpr {
            val p = g.pos
            return Call(Selector(Ident(imports.use(Templates.RT), p), "MakeOpt", p), listOf(g, Ident(split.flag!!, p)), pos = p).also { splitOptReads += it }
        }

        /** P-374: the `rt.MakeOpt(f())` of [call], recognised by identity where the `X?` is dropped ([discarded], [OptReads]). Never iterated. */
        private val optWrappers: MutableSet<GoExpr> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** P-349: the call that [rawPairCall] asks for, which [call] leaves as the Go call. */
        private var rawPair: IrCall? = null

        override fun rawPairCall(c: IrCall): GoExpr? {
            val saved = rawPair
            rawPair = c
            try { return call(c) } finally { rawPair = saved }
        }

        /** P-349: the wrappers of [pairValue], recognised by identity where the pair is dropped ([discarded]). Never iterated. */
        private val pairWrappers: MutableSet<GoExpr> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** P-349: the Go results [raw] of the call [c] of a function of the form [shape] as the `*rt.Pair` / `*rt.Triple` that Kotlin's value of the call is. */
        private fun pairValue(c: IrCall, shape: PairResults.Shape, raw: GoExpr): GoExpr? {
            val p = pos(c)
            val types = (c.type as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: run { unsupported(c, "a Pair result with a projection"); return null } } ?: return null
            val targs = pairGoTypes(c, types) ?: return null
            val base = if (shape.arity == 2) "MakePair" else "MakeTriple"
            val name = when {
                !shape.nullable -> base
                shape.ok -> base + "Ok"
                else -> base + "Nil" + (shape.niche + 1)
            }
            return Call(Selector(Ident(imports.use(Templates.RT), p), name, p), listOf(raw), targs = targs, pos = p).also { pairWrappers += it }
        }

        /**
         * P-500: `s.substring(a..b)`, `slice`, `removeRange` and `replaceRange` of a `String` with a range written at the call: `strutil.Substring(s, a, b+1)`, the
         * end exclusive (`a until b` gives `b` itself). Null for any other call.
         */
        private fun textOfRange(c: IrCall, p: SourcePos?): Pair<Unit, GoExpr?>? {
            val callee = c.symbol.owner
            val name = when (callee.name.asString()) {
                "substring" -> "Substring"
                "slice" -> "SliceRange"
                "removeRange" -> "RemoveRange"
                "replaceRange" -> "ReplaceRange"
                else -> return null
            }
            if ((callee.parent as? IrPackageFragment)?.packageFqName?.asString() != "kotlin.text" || c.arguments.getOrNull(1)?.type?.let(TypeMapper::fqName) != "kotlin.ranges.IntRange") return null
            val range = boundsAtCall(c.arguments[1]!!) ?: run {
                unsupported(c, "${callee.name}() of a range that is not written `a..b`, `a until b` or `a..<b` at the call (a range is not a value; write the two bounds)")
                return Unit to null
            }
            val recv = expr(c.arguments[0] ?: return Unit to null) ?: return Unit to null
            val first = expr(range.first) ?: return Unit to null
            var end = expr(range.last) ?: return Unit to null
            if (!range.exclusive) {
                val constant = (range.last as? IrConst)?.value as? Int
                end = if (constant != null && constant < Int.MAX_VALUE) BasicLit.int((constant + 1).toLong(), p) else Binary("+", end, BasicLit.int(1, p), p)
            }
            val rest = c.arguments.drop(2).map { expr(it ?: return Unit to null) ?: return Unit to null }
            return Unit to Call(Selector(Ident(imports.use("github.com/CaspianVahagn/gokotlin/rt/strutil"), p), name, p), listOf(recv, first, end) + rest, pos = p)
        }

        private fun call0(c: IrCall): GoExpr? {
            val callee = c.symbol.owner
            val p = pos(c)
            val args = c.arguments
            when (kotlinFunction(c)) {
                // P-836: only one without a value comes here, in a place where no statement can stand (the channel of a case)
                "select" -> { unsupported(c, "a `select` whose cases all return or throw, in this place (it never has a value); write it as a statement of its own before this one"); return null }
                "defer", "go", "send" -> { unsupported(c, "`${callee.name}` used as a value (it is a statement)"); return null }
                "zeroValue" -> return zeroValue(c, p)
                // `ptr(x)` is `&x`: Go takes the address of a variable only
                // a field of a class of the program (`ptr(p.count)`) and an element of a list or an array (`ptr(xs[i])`) are addressable as well (Q152)
                "ptr" -> {
                    val operand = args.singleOrNull()
                    if (operand !is IrGetValue) {
                        // P-419: `ptr(m.body)` of a `[]byte` field ([TaggedBytes]): the `*[]int8` at the field's address, `rt.Int8sPtr(&m.Body)`
                        (operand as? IrCall)?.takeIf { isFieldRead(it) }?.let { read ->
                            val property = read.symbol.owner.correspondingPropertySymbol!!.owner
                            if (!classes.taggedBytes.isProperty(property)) return@let
                            val field = classes.selector(read.arguments[0], property, read) ?: return null
                            return Call(Selector(Ident(imports.use(Templates.RT), p), "Int8sPtr", p), listOf(Unary("&", field, p)), pos = p)
                        }
                        val addressable = (operand as? IrCall)?.takeIf { isFieldRead(it) || Builtins.isElementRead(it) }?.let { expr(it) }?.takeIf { it is Selector || it is Index }
                        // P-309: the argument of an inline function's parameter that `ReturnableBlocks` put here is reported as such
                        if (addressable == null) { InlinedPointers.message(c)?.let { problem(c, it); return null }; unsupported(c, "`ptr` of an expression that is not addressable (Go takes the address of a variable, a field of a class of the program or an element of a list or an array: `ptr(x)`, `ptr(p.field)`, `ptr(xs[i])`)"); return null }
                        return Unary("&", addressable, p)
                    }
                    escapingParameter(c, operand)
                }
            }
            // P-146 (Q493): `a.slice(1..2)` / `a.slice(0 until n)` read the two bounds of the range written at the call (a range is no value): `rt.SliceRange(a, 1, 2)`
            if ((callee.name.asString() == "slice" || callee.name.asString() == "sliceArray") && args.size == 2 && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin" &&
                TypeMapper.fqName(args[1]?.type ?: return null) == "kotlin.ranges.IntRange") {
                val range = args[1]?.let { boundsAtCall(it) } ?: run { unsupported(c, "slice() of a range that is not written `a..b`, `a until b` or `a..<b` at the call (a range is not a value; write the bounds, or use `drop` / `take`)"); return null }
                val recv = expr(args[0] ?: return null) ?: return null
                val first = expr(range.first) ?: return null
                val last = expr(range.last) ?: return null
                return Call(Selector(Ident(imports.use(Templates.RT)), if (range.exclusive) "SliceRangeUntil" else "SliceRange"), listOf(recv, first, last), pos = p)
            }
            textOfRange(c, p)?.let { return it.second }
            // P-06: `(a..b).asSequence()` / `(a until b).asSequence()` read the range expression (a range is no value): `rt.SeqRange(a, b)`
            if (callee.name.asString() == "asSequence" && args.size == 1 && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.sequences" &&
                TypeMapper.fqName(args[0]?.type ?: return null).let { it == "kotlin.ranges.IntRange" || it == "kotlin.ranges.LongRange" }) {
                val range = args[0]?.let { boundsAtCall(it) } ?: run { unsupported(c, "asSequence() of a range that is not written `a..b`, `a until b` or `a..<b` (a range is not a value; for `step` and `downTo` use a loop)"); return null }
                // an untyped constant bound of a `Long` range is typed, so that the Go function is instantiated with int64
                val bounds = listOf(range.first, range.last).map { b -> (expr(b) ?: return null).let { g -> if (TypeMapper.fqName(b.type) == "kotlin.Long" && !GoTyping.isTyped(g)) Conversion(GoType.Named(null, "int64"), g, p) else g } }
                return Call(Selector(Ident(imports.use(Templates.RT)), if (range.exclusive) "SeqRangeUntil" else "SeqRange"), bounds, pos = p)
            }
            radixConstant(c)?.let { return it }
            if (callee.name.asString() == "<get-simpleName>" && (callee.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.reflect.KClass") return classSimpleName(c, p)
            indentConstant(c)?.let { return it }
            // `m.entries` of a map of data class keys: the entries hold the instances, not the key structs (P-18)
            if (callee.name.asString() == "<get-entries>" && args.size == 1 && (args[0]?.type?.let { keyedCollection(it) }) != null) {
                val fromKey = keyValueOf(args[0]!!.type, c) ?: return null
                val m = expr(args[0] ?: return null) ?: return null
                return Call(Selector(Ident(imports.use(Templates.RT)), "EntriesBy"), listOf(m, fromKey), pos = p)
            }
            // P-345: the Go interface method on a receiver of a Kotlin type that has its twin (`t.write(p)` of a `T : BufWriter`) is the twin's call
            classes.twinTarget(c)?.let { return classes.twinCall(c, it) }
            // a function, method or field of a Go binding stub (S5-07)
            if (goCalls.handles(callee)) return goCalls.call(c, callee)
            typedHash(c, callee, p)?.let { return it }
            // P-444: `x.hashCode()` / `x.equals(y)` of a Go type, and `x.toString()` of a defined type without a String method: of the value (GoStubs.isContainer)
            goValueMember(c, callee, p)?.let { return it }
            if ((callee.parent as? IrClass)?.let { TypeMapper.isGoErrorValue(it.defaultType) } == true) return anyCall(c, callee, p) // P-868: it has the members of `Any` only
            // P-240 (GK-091): `x.toString()` of a Go type is its `String() string` method (`fmt.Stringer`), with a value or a pointer receiver
            goToString(callee)?.let { type ->
                val m = goCalls.stringMethod(type) ?: run {
                    unsupported(c, "`${type.name}.toString()` has no Go mapping: the Go type ${GoStub.of(type)?.let { "${it.pkgName.ifEmpty { ImportRegistry.defaultName(it.pkg) }}.${it.name}" } ?: type.name} has no String() method; format it with go.fmt.sprint(x) (Go's default format)")
                    return null
                }
                return goCalls.stringCall(c, m)
            }
            classes.isInitializedCall(c)?.let { return it }
            classes.companionMemberCall(c)?.let { return it }
            classes.inheritedSuperMember(c)?.let { return it.second }
            // a member that a user class inherits from a stdlib exception (`e.message`) is the stdlib's own intrinsic
            if (isComparableCompare(c)) return comparableCall(c) // before the members: `interface Shape : Comparable<Shape>` has no method of its own
            if (classes.isMember(callee) && !(callee.isFakeOverride && Builtins.intrinsic(callee) != null)) return classes.call(c)
            if (callee.name.asString() == "CHECK_NOT_NULL" && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir") return notNull(c)
            if (callee.name.asString() == "noWhenBranchMatchedException" && (callee.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin.internal.ir") return noWhenBranchMatched(p)
            if (c.superQualifierSymbol != null) { unsupported(c, "super call `super.${callee.name}()` of a member outside of the user's code"); return null }
            // P-662: `u.toString()`, `u.hashCode()`, `u.equals(x)` of a value `Unit`
            if (c.arguments.getOrNull(0)?.type?.let(TypeMapper::isUnit) == true && StdlibMembers.overridesAny(callee))
                return if (callee.name.asString() == "toString" && unitFold(c)) BasicLit.string("kotlin.Unit", p) else anyCall(c, callee, p)
            if (StdlibMembers.isAnyMember(callee) || StdlibMembers.isAnyMemberOfComparable(callee)) return anyCall(c, callee, p)
            if (isNullableHash(callee)) return nullableHash(c, callee, p)
            // P-318 (RW-05): `e.toString()` of a stdlib exception (a fake override of `Any.toString` in the exception class) is what a template prints: `Kind: message`, rt.ToString
            if (callee.name.asString() == "toString" && callee.isFakeOverride && callee.parameters.all { it.kind == IrParameterKind.DispatchReceiver } &&
                c.arguments.getOrNull(0)?.type?.let { TypeMapper.isException(it) } == true && StdlibMembers.overridesAny(callee)) return anyCall(c, callee, p)
            // P-462 (Q1181): `f.toString()` of a function value is the text of a template
            if (callee.name.asString() == "toString" && callee.isFakeOverride && c.arguments.size == 1 && c.arguments[0]?.let { FuncTypes.isFunctionType(it.type) } == true && StdlibMembers.overridesAny(callee))
                return c.arguments[0]!!.let { f -> expr(f)?.let { functionText(f, it) } }
            // P-388: `eof!!.equals(e.err)` of a stdlib exception is its `==`, rt.Equals: a GoError compares the Go errors (rt's GoErrorBase.Equals), any other exception its identity
            // `ex.hashCode()` likewise (P-730): rt.HashCode, the identity of the exception unless it has a HashCode of its own
            if ((callee.name.asString() == "equals" || callee.name.asString() == "hashCode") && callee.isFakeOverride &&
                c.arguments.getOrNull(0)?.type?.let { TypeMapper.isException(it.makeNotNull()) } == true && StdlibMembers.overridesAny(callee)) return anyCall(c, callee, p)
            // `xs.toString()`, `xs.hashCode()`, `xs.equals(ys)` of a collection: a fake override of the member of `Any`, structural at run time (P-10, Q169);
            // `p.hashCode()` / `p.equals(q)` of a Pair / Triple too: the methods of rt's tuples, by components (P-195); `Color.entries.toString()` is a list's (P-256, Q608);
            // `n.toString()` / `hashCode()` / `equals(m)` of a `Number` (an `any`, P-352) those of the value it holds
            if (callee.isFakeOverride && (callee.parent as? IrClass)?.kotlinFqName?.asString()?.let { it.startsWith("kotlin.collections.") || it == "kotlin.Pair" || it == "kotlin.Triple" || it == "kotlin.Lazy" || it == "kotlin.enums.EnumEntries" || it == "kotlin.Number" } == true &&
                StdlibMembers.overridesAny(callee)) return anyCall(c, callee, p)
            // P-719: `sb.equals(x)` and `sb.hashCode()` of a StringBuilder, ByteBuilder, Regex or Random are the identity of its pointer, what rt.Equals and rt.HashCode give
            if (callee.isFakeOverride && callee.name.asString() != "toString" && c.arguments.getOrNull(0)?.type?.let { TypeMapper.isIdentityStdlib(it.makeNotNull()) } == true &&
                StdlibMembers.overridesAny(callee)) return anyCall(c, callee, p)
            // `it.hasNext()` on a receiver of the library type Iterator / Iterable (S3-19): the Go method of the rt interface
            // P-497: `xs.iterator()` of a list or a set outside of a `for`: the iterator of its view (`rt.SliceIterable[int](xs).Iterator()`)
            StdlibMembers.iterableOfIterator(callee)?.let { iterable ->
                val recv = args.singleOrNull()?.takeIf { !TypeMapper.isIterable(it.type) } ?: return@let
                val elem = gokotlin.backend.lower.IterableSources.elementType(recv.type) ?: return@let
                return Call(Selector(exprAs(recv, iterable.typeWith(elem)) ?: return null, "Iterator", p), emptyList(), pos = p)
            }
            // P-672: `arr.iterator()` and `arr.withIndex()` as a value: an array is a slice, so its views are those of a list (a `for` over either is a loop, ForLoopsLowering)
            val arrayOp = callee.name.asString()
            if (arrayOp == "iterator" || arrayOp == "withIndex") {
                val of = if (arrayOp == "iterator") (callee.parent as? IrClass)?.kotlinFqName?.asString() else callee.parameters.singleOrNull()?.type?.classFqName?.asString()
                if (of != null && Builtins.isArrayClass(of)) args.singleOrNull()?.let { recv ->
                    val elem = (TypeMapper.map(recv.type.makeNotNull()) as? GoType.Slice)?.elem ?: return@let
                    val view = Call(Selector(Ident(imports.use(Templates.RT)), "SliceIterable"), listOf(expr(recv) ?: return null), targs = listOf(elem), pos = p)
                    return if (arrayOp == "iterator") Call(Selector(view, "Iterator", p), emptyList(), pos = p)
                        else Call(Selector(Ident(imports.use(Templates.RT)), "IndexedIterable"), listOf(view), pos = p)
                }
            }
            // P-498: `next()` of a `ListIterator` is the one it inherits
            (StdlibMembers.libraryIteratorName(callee)
                ?: StdlibMembers.inheritedIteratorName(callee)?.takeIf { (callee.parent as? IrClass)?.kotlinFqName?.asString()?.startsWith("kotlin.collections.") == true })?.let { name ->
                val recv = expr(c.arguments[0] ?: return null) ?: return null
                return Call(Selector(recv, name, p), emptyList(), pos = p)
            }
            // `r.close()` on a receiver of the library type AutoCloseable / Closeable (S4-04): the Go method of the rt interface
            StdlibMembers.libraryCloseableName(callee)?.let { name ->
                val recv = expr(c.arguments[0] ?: return null) ?: return null
                return Call(Selector(recv, name, p), emptyList(), pos = p)
            }
            // `cmp.compare(a, b)` on a receiver of the library type Comparator (P-129): the Go method of the rt interface
            StdlibMembers.libraryComparatorName(callee)?.let { name ->
                val recv = expr(c.arguments[0] ?: return null) ?: return null
                // P-530: the values are converted to the `T` of the receiver: a smart cast of a `T?` is read out of its box
                val subst = substitution(c, callee)
                return Call(Selector(recv, name, p), args.drop(1).mapIndexed { i, a -> exprAs(a ?: return null, callee.parameters[i + 1].type.substitute(subst)) ?: return null }, pos = p)
            }
            if (isTypeParamCompare(c)) return compareCall(c)
            // P-650: the `a.compareTo(b)` of an inlined `T : Comparable<T>` body, where the inliner put a primitive for `T`, is the one of the primitive
            if (isPrimitiveComparableCompare(c)) return primitive(c, CalleeKind.Primitive(TypeMapper.fqName(c.arguments[0]!!.type)!!, "compareTo"), p)
            return when (val kind = Builtins.classify(callee, args.size)) {
                is CalleeKind.Operator -> operator(c, kind, p)
                is CalleeKind.Primitive -> primitive(c, kind, p)
                is CalleeKind.GoIntrinsic -> intrinsicCall(c, callee, kind.spec, p)
                is CalleeKind.NoMapping -> { unsupported(c, kind.what); null }
                is CalleeKind.UserFunction -> {
                    val file = callee.fileOrNull
                    if (file == null || file !in userFiles) { unsupported(c, "`${callee.correspondingPropertySymbol?.owner?.name ?: callee.name}` has no Go form in this place"); return null }
                    if (names.throwsBody(callee) != null) throwsCall(c, callee, p) else userCall(c, callee, topLevel(c, callee), p)
                }
                is CalleeKind.LocalFunction -> {
                    val captured = classes.capturedRead(c, callee) // a local function of the enclosing function, held by an anonymous object (S3-26)
                    userCall(c, callee, if (captured == null) local(c, callee) else "", p, captured)
                }
                is CalleeKind.Invoke -> {
                    val value = args[0] ?: return null
                    if (TypeMapper.isTypeParam(value.type)) return typeParameterAsFunction(value, "call of")
                    // P-662: `b.f()` of a `Box<Unit>(val f: () -> T)`: nobody reads the `struct{}` that the call gives
                    val fn = (if (TypeMapper.isNoResult(c.type)) withUnits(value) { expr(value) } else expr(value)) ?: return null
                    Call(fn, (if (callee.isSuspend) listOf(suspendContext(c)) else emptyList()) + (invokeArgs(c, callee) ?: return null), pos = p)
                }
                is CalleeKind.StringPlus -> stringConcat(c, p)
                // P-444: `[a, b]` / the hash of the elements of an array property of a data class; a null array is "null" / 0 as on the JVM
                is CalleeKind.ArrayMember -> {
                    val a = c.arguments.getOrNull(0) ?: return null
                    val g = wholeRead(a) ?: return null
                    if (!kind.hash) return textOf(a, g, p, uncast(a).type)
                    val nulls = nullsOf(a)
                    if (hasNonNullInside(a)) Call(Selector(Ident(imports.use(Templates.RT)), "HashCodeNulls"), listOf(g, nullsLit(nulls, p)), pos = p)
                    else Call(Selector(Ident(imports.use(Templates.RT)), if (TypeMapper.isNullableArray(uncast(a).type)) "HashCodeNull" else "HashCode"), listOf(g), pos = p)
                }
                is CalleeKind.ArrayFactory -> {
                    val type = TypeMapper.map(c.type) as? GoType.Slice ?: run { unsupported(c, "array of ${TypeMapper.typeText(c.type)}"); return null }
                    sliceOf(args.singleOrNull() as? IrVararg, type, p)
                }
                is CalleeKind.ArrayOp -> arrayOp(c, kind, p)
                is CalleeKind.PropertyRead -> classes.lazyCompanionRead(kind.property, c) ?: propertyName(c, kind.property)?.let { n ->
                    if (TypeMapper.isPackageLateinit(kind.property)) lateinitCall(QualifiedName.expr(n, p), "Get", listOf(BasicLit.string(kind.property.name.asString(), p)), p) else QualifiedName.expr(n, p)
                }
                is CalleeKind.PropertyWrite -> { unsupported(c, "assignment to ${kind.property.name} used as a value"); null }
                is CalleeKind.Unsupported -> { unsupported(c, kind.what); null }
            }
        }

        // ------------------------------------------------------------ @GoIntrinsic (S2-06)

        /** The value of an intrinsic call (S2-06); a statement template (`into`) is only valid as a statement, see [intrinsicStatement]. */
        private fun intrinsicCall(c: IrCall, callee: IrFunction, spec: IntrinsicSpec, p: SourcePos?): GoExpr? {
            // P-138: the Go form of an rt.HashSet's add / remove is a method that returns the Boolean (HashedCollections), whatever the template of the Go-map set says
            val hashedValue = c.arguments.firstOrNull()?.type?.takeIf { TypeMapper.isHashed(it) && !TypeMapper.isLinked(it) }?.let { t -> HashedCollections.spec(callee.name.asString(), TypeMapper.isSet(if (t.isMarkedNullable()) t.makeNotNull() else t))?.isStatement == false } == true
            val old = HashedCollections.oldValue(c)
            if (spec.isStatement && !hashedValue && old == null) { unsupported(c, "the result of ${callee.name} (it is the Go statement `$spec`, which has no value)"); return null }
            typedCompare(c, callee, p)?.let { return it }
            val value = expandIntrinsic(c, c.arguments, callee, spec, p, old)?.value ?: return null
            untypedBuiltinConstant(c, value, p)?.let { return it }
            // P-140: `m[k]` of a `Map<K, V>` whose `V?` is an rt.Opt (a type parameter of the declaration) is the box of the template as an Opt, so `m[k] ?: d` reads it like any `T?`
            if ((callee.name.asString() == "get" || old != null) && TypeMapper.isOpt(c.type) && c.arguments.firstOrNull()?.type?.let { TypeMapper.isMap(it) || TypeMapper.isLinked(it) } == true) {
                val call = value as? Call
                val fn = call?.fn as? Selector
                if (fn != null && fn.sel == "Lookup" && (fn.x as? Ident)?.name == imports.use(Templates.RT)) return Call(Selector(fn.x, "LookupOpt"), call.args, pos = p)
                return Call(Selector(Ident(imports.use(Templates.RT)), "OptBox"), listOf(value), pos = p)
            }
            return goBytesText(value, p) ?: value
        }

        /**
         * P-468: `compareValues(a, b)` of two keys whose static type, after inlining the selector of `compareBy` / `thenBy`, is one non-null type with a Go order is
         * the typed comparison, -1 / 0 / 1 as `rt.CompareValues` gives but without boxing the keys into `any`: `cmp.Compare` for the integers, `Char` and `String`,
         * `rt.CompareDoubles` (Kotlin's order, NaN greatest and -0.0 < 0.0) for `Double` and `Float`. Null, so the helper stays, for every other type.
         */
        private fun typedCompare(c: IrCall, callee: IrFunction, p: SourcePos?): GoExpr? {
            if (callee.kotlinFqName.asString() != "kotlin.compareValues") return null
            val a = c.arguments.getOrNull(0)?.let { uncoercedKey(it) } ?: return null
            val b = c.arguments.getOrNull(1)?.let { uncoercedKey(it) } ?: return null
            typedCompareTo(c, a, b, p)?.let { return it }
            compareTypeParams(a, b, p)?.let { return it }
            comparePointers(a, b, p)?.let { return it }
            val type = a.type.takeIf { !it.isMarkedNullable() }?.classFqName?.asString() ?: return null
            if (b.type.isMarkedNullable() || b.type.classFqName?.asString() != type || (a is IrConst && b is IrConst)) return null
            val float = type == "kotlin.Float" || type == "kotlin.Double"
            // P-502: an enum is a Go int in the order of its entries
            if (!float && type !in ORDERED_KEYS && !TypeMapper.isEnum(a.type)) return null
            var x = expr(a) ?: return null
            var y = expr(b) ?: return null
            if (type == "kotlin.Float") {
                val double = TypeMapper.mapFq("kotlin.Double") ?: return null
                x = Conversion(double, x, p)
                y = Conversion(double, y, p)
            }
            return if (float) Call(Selector(Ident(imports.use(Templates.RT)), "CompareDoubles"), listOf(x, y), pos = p)
            else Call(Selector(Ident(imports.use("cmp")), "Compare"), listOf(x, y), pos = p)
        }

        /**
         * P-583: two keys of one type parameter keep their Go type, which the `compareTo` of a class takes: `rt.Compare(a, b)`, with a `T?` `rt.CompareOpts(a, b)`, null first. Null for
         * a `T` that may be null itself (`T : Comparable<T>?`, [TypeMapper.legacyNullable]): the helper gets what Kotlin's `Any?` holds.
         */
        private fun compareTypeParams(a: IrExpression, b: IrExpression, p: SourcePos?): GoExpr? {
            val tp = TypeMapper.typeParameter(a.type) ?: return null
            if (TypeMapper.typeParameter(b.type) !== tp || TypeMapper.legacyNullable(tp) || TypeMapper.takesNullable(tp.symbol.typeWith())) return null
            val nullable = TypeMapper.isOpt(a.type) || TypeMapper.isOpt(b.type)
            fun operand(x: IrExpression) = if (nullable) toOpt(x, tp.symbol.typeWith()) else expr(x)
            return Call(Selector(Ident(imports.use(Templates.RT)), if (nullable) "CompareOpts" else "Compare"), listOf(operand(a) ?: return null, operand(b) ?: return null), pos = p)
        }

        /**
         * P-502: two keys that may be null of one ordered type (`Int?`, `String?`, `Double?`, an enum), each the pointer of its box: `rt.ComparePtrs` / `rt.CompareFloatPtrs`, null
         * first, no boxing into `any`. Null for every other pair of keys.
         */
        private fun comparePointers(a: IrExpression, b: IrExpression, p: SourcePos?): GoExpr? {
            if (!a.type.isMarkedNullable() || !b.type.isMarkedNullable() || !TypeMapper.isBoxed(a.type) || !TypeMapper.isBoxed(b.type)) return null
            val type = a.type.makeNotNull().classFqName?.asString() ?: return null
            if (b.type.makeNotNull().classFqName?.asString() != type) return null
            val float = type == "kotlin.Float" || type == "kotlin.Double"
            if (!float && type !in ORDERED_KEYS && !TypeMapper.isEnum(a.type.makeNotNull())) return null
            return Call(Selector(Ident(imports.use(Templates.RT)), if (float) "CompareFloatPtrs" else "ComparePtrs"), listOf(expr(a) ?: return null, expr(b) ?: return null), pos = p)
        }

        /**
         * P-468: two keys of one class of the program with a `compareTo` of its own (inherited too) call it: `a.CompareTo(b)`, the value `compareValues` gives in
         * Kotlin, without reflection. A nullable key goes through `rt.CompareRefs` (a base class's `compareTo`: both keys as the base class), the box of a nullable
         * value class through `rt.CompareBoxed`. Null, so the helper stays, for every other type: a type parameter, `Comparable<*>`, a generic class, an enum
         * (its ordinal), and a nullable key whose `compareTo` takes a type without that method.
         */
        private fun typedCompareTo(c: IrCall, a: IrExpression, b: IrExpression, p: SourcePos?): GoExpr? {
            val cls = a.type.classOrNull?.owner ?: return null
            if (b.type.classOrNull?.owner !== cls || TypeMapper.userClass(a.type) !== cls || cls.kind == ClassKind.ENUM_CLASS || cls.typeParameters.isNotEmpty() || GoStub.isStubClass(cls)) return null
            val compareTo = comparableCompareTo(cls) ?: return null
            val taken = compareTo.parameters.singleOrNull { it.kind == IrParameterKind.Regular }?.type ?: return null
            val base = taken.classOrNull?.owner ?: return null
            if (!a.type.isMarkedNullable() && !b.type.isMarkedNullable()) {
                if (!a.type.isSubtypeOfClass(base.symbol)) return null
                val call = IrCallImpl(c.startOffset, c.endOffset, c.type, compareTo.symbol, 0, null, null)
                call.arguments[0] = a
                call.arguments[1] = b
                return expr(call)
            }
            val rt = imports.use(Templates.RT)
            if (cls.isValue) {
                if (base !== cls || !TypeMapper.isBoxed(a.type) || !TypeMapper.isBoxed(b.type)) return null
                return Call(Selector(Ident(rt), "CompareBoxed"), listOf(expr(a) ?: return null, expr(b) ?: return null), pos = p)
            }
            // the helper's type must have `CompareTo` of that same type: the class itself, or the base class whose `compareTo` takes the base class
            val own = comparableCompareTo(base)?.parameters?.singleOrNull { it.kind == IrParameterKind.Regular }?.type?.classOrNull?.owner
            if (base.kind != ClassKind.CLASS || own !== base || !a.type.makeNotNull().isSubtypeOfClass(base.symbol)) return null
            val x = (if (base === cls) expr(a) else exprAs(a, taken.makeNullable())) ?: return null
            val y = (if (base === cls) expr(b) else exprAs(b, taken.makeNullable())) ?: return null
            return Call(Selector(Ident(rt), "CompareRefs"), listOf(x, y), pos = p)
        }

        /** The `compareTo` of `Comparable` that [c], a class of the program, has: its own or one inherited from the program. An interface or abstract class that only has `Comparable`'s has no Go method. */
        private fun comparableCompareTo(c: IrClass): IrSimpleFunction? =
            c.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { StdlibMembers.overridesComparable(it) && declaredByProgram(it) }

        private fun declaredByProgram(f: IrSimpleFunction): Boolean = !f.isFakeOverride || f.overriddenSymbols.any {
            it.owner.parentClassOrNull?.fqNameWhenAvailable?.asString() != "kotlin.Comparable" && declaredByProgram(it.owner)
        }

        /** [e] without the implicit upcast to `Comparable<*>?` / `Any?` that the inliner puts around the result of a key selector; any other cast (a smart cast) stays. */
        private fun uncoercedKey(e: IrExpression): IrExpression {
            val cast = e as? IrTypeOperatorCall ?: return e
            val to = cast.typeOperand.classFqName?.asString()
            return if (cast.operator == IrTypeOperator.IMPLICIT_CAST && (to == "kotlin.Comparable" || to == "kotlin.Any")) uncoercedKey(cast.argument) else e
        }

        /**
         * P-344: Go's builtin `max` / `min` of untyped constants is an untyped constant, whose default type is `int` / `float64`. `maxOf(1L, 2L)` is therefore
         * converted to the Go type of the result, `int64(max(1, 2))`, so `val x = maxOf(1L, 2L)` is an `int64` and `minOf(1.5f, 2.5f)` a `float32`. P-831: untyped
         * is what Go sees so ([GoTyping]), `-3L` too, not only a literal; an argument with a type (a variable, a call, a `const val` of the type `Long`) types the
         * call itself. Null when nothing is to be done.
         */
        private fun untypedBuiltinConstant(c: IrCall, value: GoExpr, p: SourcePos?): GoExpr? {
            if (GoConstants.builtin(c) == null || (value as? Call)?.args?.any(GoTyping::isTyped) != false) return null
            val type = TypeMapper.map(c.type) as? GoType.Named ?: return null
            if (type.pkg != null || type.name == "int" || type.name == "float64") return null
            return Conversion(type, value, p)
        }

        /**
         * P-291 (X8, Q678): `decodeToString()` of the `[]byte` of a Go call (`rt.DecodeToString(rt.Int8s(b))`) is `string(rt.ValidUTF8(b))`. rt.DecodeToString is
         * `string(ValidUTF8(Bytes(x)))` and rt.Bytes undoes rt.Int8s (both are views of the same memory), so the round trip through `[]int8` is dropped; the
         * malformed UTF-8 replacement stays (P-403), a scan that returns b itself for valid text. Null for any other expression.
         */
        private fun goBytesText(e: GoExpr, p: SourcePos?): GoExpr? {
            val rt = imports.use(Templates.RT)
            fun rtCall(x: GoExpr?, name: String): GoExpr? = (x as? Call)?.takeIf { c ->
                c.targs.isEmpty() && c.args.size == 1 && (c.fn as? Selector)?.let { it.sel == name && (it.x as? Ident)?.name == rt } == true
            }?.args?.single()
            val bytes = rtCall(rtCall(e, "DecodeToString"), "Int8s") ?: return null
            return Conversion(GoType.Named(null, "string"), Call(Selector(Ident(rt), "ValidUTF8"), listOf(bytes), pos = p), p)
        }

        /** `into = target` of a `@GoIntrinsic(target, into = ...)` call in statement position. */
        private fun intrinsicStatement(c: IrCall, callee: IrFunction, spec: IntrinsicSpec, p: SourcePos?): GoStmt? {
            val x = expandIntrinsic(c, c.arguments, callee, spec, p) ?: return null
            // P-469: `sb.append("")` of a constant (the separator of `joinToString("")`) writes nothing, as `s += ""` is dropped ([assignment])
            if (callee.kotlinFqName.asString() == "kotlin.text.StringBuilder.append" && ((x.value as? Call)?.args?.singleOrNull() as? BasicLit)?.value == BasicLit.string("").value) { dropped = true; return null }
            val place = x.place ?: return ExprStmt(x.value, p)
            return Assign(listOf(place), "=", listOf(x.value), p)
        }

        private fun expandIntrinsic(at: IrElement, args0: List<IrExpression?>, callee: IrFunction, spec00: IntrinsicSpec, p: SourcePos?, value: IntrinsicSpec? = null): Expansion? {
            splicedSuspending(args0, callee)?.let { return it }
            // a `Set` / `Map` that a Go map cannot hold (a List key, a class with its own equals ...) is an rt.HashSet / rt.HashMap: its own table of operations (P-25, ADR-0043)
            val hashedType = args0.firstOrNull()?.type?.takeIf { TypeMapper.isHashed(it) && !TypeMapper.isLinked(it) && callee.parameters.firstOrNull()?.kind.let { k -> k != null && k != IrParameterKind.Regular } }
                ?: (at as? IrExpression)?.type?.takeIf { TypeMapper.isHashed(it) && HashedCollections.isFactory(callee.name.asString()) && callee.parameters.none { it.kind != IrParameterKind.Regular } }
            // P-506: a new `LinkedHashMap` whose keys Go's == cannot compare is the rt.HashMap of ADR-0043, which has the same methods
            val linkedKey = (at as? IrExpression)?.type?.takeIf { TypeMapper.isLinked(it) && !it.isMarkedNullable() }?.let { typeArgOf(it, 0) }
            val spec0 = value ?: if (hashedType == null) linkedKey?.takeIf { !TypeMapper.isLinkedKey(it) && callee.parameters.none { p -> p.kind != IrParameterKind.Regular } }
                ?.let { HashedCollections.linkedFactory(callee.name.asString()) } ?: spec00 else {
                val name = callee.name.asString()
                // P-717: `HashMap(original)`, the one factory that is handed a map and no elements
                val copies = name == "HashMap" && callee.parameters.singleOrNull()?.let { it.varargElementType == null } == true && args0.single()?.type?.let { TypeMapper.map(it) } == TypeMapper.map(hashedType)
                (if (copies) HashedCollections.COPY
                    else if (HashedCollections.isFactory(name) && callee.parameters.all { it.kind != IrParameterKind.Regular || it.varargElementType != null }) HashedCollections.factory(name, args0.singleOrNull() as? IrVararg)
                    else HashedCollections.spec(name, TypeMapper.isSet(hashedType.let { if (it.isMarkedNullable()) it.makeNotNull() else it }))) ?: run {
                    unsupported(at, "${callee.name} on a Set or Map whose keys are compared by hashCode / equals (an rt.HashSet / rt.HashMap): ${HashedCollections.SUPPORTED}; use a List or a key of Int / String for this operation")
                    return null
                }
            }
            // a member of a companion object is package-level (S3-03): its dispatch receiver, the companion instance, is neither an argument nor a parameter of the template (`Result.success`)
            val receiver = if ((callee.parent as? IrClass)?.isCompanion == true && callee.dispatchReceiverParameter != null) 1 else 0
            val args = args0.drop(receiver)
            val params = callee.parameters.drop(receiver)
            // a nullable class reference needs no box: some intrinsics have a second template for it (`Map.get`)
            val spec1 = if (spec0.refTarget != null && (at as? IrExpression)?.type?.let { TypeMapper.isNilable(it) && (!TypeMapper.isBoxed(it) || ownBox(at, callee, it)) } == true) spec0.forReference() else spec0
            // `sorted()` of a `T : Comparable<T>` or of a class: no `cmp.Ordered`, the order is `rt.Compare` (S3-23)
            val spec2 = if (spec1.unorderedTarget != null && (at as? IrCall)?.typeArguments?.firstOrNull()?.let { TypeMapper.hasNoGoOrder(it) } == true) spec1.forUnordered() else spec1
            // P-176 (GK-043): `x in xs` / `indexOf` of a list or array whose elements compare with equals (a data class, an interface ...) is `rt.ListContains`, not `slices.Contains`
            val spec3 = (if (spec2.equalsTarget != null && (!goEqualElement(args0.firstOrNull()?.type) || asksElement(args0))) spec2.forEquals() else spec2).let { s -> deepNullsSpec(callee, args0) ?: nullableArraysSpec(callee, s, args0) ?: arraySpec(s, args0) ?: nullsSpec(s, args0) ?: s }
            // `runBlocking { println() }`: the block has no Go result, so the non-generic Go function is called (P-27)
            val spec4 = if (spec3.unitTarget != null && (at as? IrMemberAccessExpression<*>)?.typeArguments?.firstOrNull()?.let { TypeMapper.isNoResult(it) } == true) spec3.forUnit() else spec3
            // P-477: `clear()` of a list of numbers has no element to let go of
            val spec5 = if (spec4.scalarTarget != null && scalarElements(args0.firstOrNull()?.type)) spec4.forScalar() else spec4
            // P-495: `strutil.LastIndex` differs from `strings.LastIndex` for an empty string only, so a constant that is not empty takes Go's own
            val spec = if (callee.kotlinFqName.asString() == "kotlin.text.lastIndexOf" && args0.size == 2 && (GoConstants.of(args0[1])?.value as? String)?.isNotEmpty() == true)
                IntrinsicSpec("strings.LastIndex(\$0, \$1)", null) else spec5
            val reported = diagnostics.reports
            // P-461: `contains` / `indexOf` of a function value that equals no element
            if (RT_LOOKUPS.containsMatchIn(spec.target)) {
                val element = ((args0.firstOrNull()?.type as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type
                if (args0.getOrNull(1)?.let { neverEqualFunction(it, element) } == true) return null
            }
            // a `Set` / `Map` of data class keys stores key structs (P-18, ADR-0024): the operations that know them convert the key, any other is reported
            val keyed = hashedType == null && (args0.mapNotNull { it?.type } + listOfNotNull((at as? IrExpression)?.type)).any { keyedCollection(it) != null }
            if (keyed && callee.name.asString() !in MapKeys.KNOWN_OPERATIONS) {
                unsupported(at, "${callee.name} on a Set or Map whose keys are data classes (they are stored as key structs: supported are `m[k]`, `m[k] = v`, `k in s`, add, remove, put, containsKey, getOrDefault, getValue, size, keys, values, entries, for loops, toSet, distinct, groupBy, associateBy; use a List or a key of Int / String for this operation)")
                return null
            }
            val keyOperation = keyed && callee.name.asString() in MapKeys.KEY_OPERATIONS && args0.firstOrNull()?.type?.let { keyedCollection(it) } != null
            val holes = object : IntrinsicHoles {
                private val cache = HashMap<Int, List<GoExpr>>()
                // P-393, P-394: the interface type that a Go package function of the template gets argument n as ([packageCallIface]: `Any` for `int64(3)` or a `Long` local)
                private val packageIfaces = HashMap<Int, IrType>() // lookups only
                override val argCount: Int get() = args.size

                override fun constantKey(e: GoExpr): String? = literalKeys[e]

                override fun args(n: Int): List<GoExpr> = cache.getOrPut(n) {
                    val param = params.getOrNull(n)
                    val a = args[n]
                    if (param?.varargElementType != null) return@getOrPut if (a == null) emptyList() else varargHole(at, a, param.varargElementType?.classFqName?.asString() == "kotlin.Pair") // no element: an empty vararg
                    if (a == null) throw IntrinsicException("call of ${callee.name} without an argument for parameter '${param?.name}' (no default value could be filled in)")
                    val g0 = intrinsicArg(a, param, at, callee) ?: throw Reported
                    val g = anyElement(a, g0, param, at, callee) ?: g0
                    packageCallIface(a, g, param, at, callee)?.let { packageIfaces[n] = it }
                    listOf(if (keyOperation && n == 1) asKey(g, p, keyedCollection(args0[0]!!.type)!!) else g)
                }

                // the Go type only where a package call takes the argument: `rt.Throwable` must not import rt for an `append`
                override fun packageCallArgs(n: Int): List<GoExpr> = args(n).let { gs -> packageIfaces[n]?.let { goType(at, it) }?.let { t -> gs.map { Conversion(t, it, it.pos) } } ?: gs }

                private val spreads = HashMap<Int, GoExpr?>()

                // P-308: a vararg with a spread as the slice that `append(x, $n)` appends: one spread is its array as it is (`append` copies the elements), several parts the new
                // slice of [sliceOf]. P-871: `awaitAll(*xs)` reads the array while other coroutines run, so it takes a copy, as in Kotlin
                override fun spread(n: Int): GoExpr? = spreadOf(n, copy = callee.kotlinFqName.asString().startsWith("kotlinx.coroutines."))

                // P-871: `listOf(*xs)` and `sequenceOf(*xs)` hold the slice, `s.split(*xs)` only reads it
                override fun spreadLiteral(n: Int): GoExpr? = spreadOf(n, copy = !callee.kotlinFqName.asString().startsWith("kotlin.text."))

                private fun spreadOf(n: Int, copy: Boolean): GoExpr? = spreads.getOrPut(n) {
                    if (params.getOrNull(n)?.varargElementType == null) return@getOrPut null
                    val v = args[n] as? IrVararg ?: return@getOrPut null
                    val parts = varargParts(v)
                    if (parts.none { it.spread }) return@getOrPut null
                    // P-202: the element type of a literal that is made at a wider type is its type argument
                    val elem = (at as? IrCall)?.takeIf { isRetypedLiteral(it.symbol.owner) }?.typeArguments?.singleOrNull() ?: v.varargElementType
                    val type = GoType.Slice(goType(v, elem) ?: throw Reported)
                    (if (parts.size == 1 && !copy) spreadSlice(parts[0].expr, elem)?.first else sliceOf(v, type, pos(v), elem)) ?: throw Reported
                }

                override fun resultType(): GoType {
                    val t = (at as? IrExpression)?.type
                    return t?.let { TypeMapper.map(it) } ?: throw IntrinsicException(t?.let { TypeMapper.keyProblem(it) ?: TypeMapper.genericProblem(it) } ?: "no Go type for the result of ${callee.name}")
                }

                override fun typeArg(n: Int): GoType {
                    val t = (at as? IrMemberAccessExpression<*>)?.typeArguments?.getOrNull(n) ?: throw IntrinsicException("${callee.name} has no type argument $n")
                    // P-414 (Q1022): a type argument `Unit` is `struct{}` (D9): `runCatching { check() }` is an `rt.Result[struct{}]`
                    return TypeMapper.typeArgument(t) ?: throw IntrinsicException(TypeMapper.keyProblem(t) ?: "type ${TypeMapper.typeText(t)} has no Go mapping")
                }
            }
            return try {
                IntrinsicCodegen.expand(spec, holes, imports, p)
            } catch (e: IntrinsicException) {
                problem(at, "unsupported: ${if (callee.fileOrNull.let { it != null && it in userFiles }) "@GoIntrinsic of " else "in a call of "}`${callee.name}`: ${e.message}", "unsupported: ${e.message}"); null
            } catch (_: Reported) {
                if (diagnostics.reports == reported) unsupported(at, "argument of ${callee.name}")
                null
            }
        }

        /**
         * P-196: true when the call [at] of [callee], whose declared result is a `V?` of a type parameter `V` of the receiver's class, has the boxed result type [result]
         * because `V` itself is that nullable type (`m[k]` of a `Map<String, Double?>`): the Go value the template reads (the map's `*float64`) is the box already, and
         * nil when the key is missing, so the template for a reference applies (`m[k]`), not the box of the box (`rt.Lookup`, a `**float64`).
         */
        private fun ownBox(at: IrElement, callee: IrFunction, result: IrType): Boolean {
            val declared = callee.returnType as? IrSimpleType ?: return false
            if (at !is IrFunctionAccessExpression || !declared.isMarkedNullable() || declared.classifier !is IrTypeParameterSymbol) return false
            val v = substitution(at, callee)[declared.classifier] ?: return false
            return v.isMarkedNullable() && TypeMapper.map(v) == TypeMapper.map(result)
        }

        /** The data class that is the key of the `Set` / `Map` type [t] (nullable or not), when it is stored as its key struct (P-18, ADR-0024); null for any other type. */
        private fun keyedCollection(t: IrType): IrType? = MapKeys.keyedType(t)

        /** True when an element of [collection] is a Go value without a pointer: a number, `Boolean`, `Char`, an enum, not nullable (P-477). */
        private fun scalarElements(collection: IrType?): Boolean {
            val element = ((collection as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type ?: return false
            if (element !is IrSimpleType || element.isMarkedNullable()) return false
            return TypeMapper.isPrimitive(element) && TypeMapper.fqName(element) != "kotlin.String" || TypeMapper.isEnum(element)
        }

        /**
         * P-176 (GK-043): true when the elements of the list or array [collection] compare with Go's `==` exactly as Kotlin's `equals` does, so a lookup
         * (`contains`, `indexOf`, `lastIndexOf`) may be `slices.Contains` / `slices.Index`: a non-null `Int`, `Long`, `Char`, `Boolean`, `String`, unsigned
         * value, enum, the pointer of a final class without an equals (identity), or the pointer of a Go struct class. Anything else (a data class, an interface,
         * `Any`, a type parameter, a nullable element, which is a box or nil, a `Double` / `Float`, compared by bits as on the JVM, a value class, a list, a
         * star projection) takes the `equalsTarget` (`rt.ListContains`, the equality of `==`).
         */
        private fun goEqualElement(collection: IrType?): Boolean {
            val element = ((collection as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type ?: return false
            if (element !is IrSimpleType || element.isMarkedNullable()) return false
            if (TypeMapper.fqName(element) in GO_EQUAL_ELEMENTS || TypeMapper.isEnum(element) || TypeMapper.isRtEnum(element)) return true
            TypeMapper.goClass(element)?.let { return !GoStub.isInterface(it) && TypeMapper.map(element) is GoType.Pointer }
            val cls = TypeMapper.userClass(element) ?: return false
            return cls.kind == ClassKind.CLASS && cls.modality == Modality.FINAL && !cls.isValue && !cls.isInner && !classes.hasEquals(cls) && TypeMapper.map(element) is GoType.Pointer
        }

        /** P-712: true for `xs.contains(x)` whose x may be of a class that [gokotlin.backend.lower.WiderElementLowering] keeps, although the elements are of a type that Go compares. */
        private fun asksElement(args: List<IrExpression?>): Boolean = nullEquals.isNotEmpty() && args.size == 2 && args[1]?.let { NullEqualsLowering.mayBeCalled(uncast(it).type, nullEquals) } == true

        /**
         * P-712: `contentDeepEquals` in a program with a class whose `equals` does something for null: unlike every other comparison it does not ask an element of an array when the
         * other one is null. `rt.ArraysDeepEqual(a, b, depth)`, [args] being arrays nested that deep.
         */
        private fun deepNullsSpec(callee: IrFunction, args: List<IrExpression?>): IntrinsicSpec? {
            if (nullEquals.isEmpty() || callee.name.asString() != "contentDeepEquals" || args.size != 2) return null
            fun depth(t: IrType?): Int = if (t == null || !ElementEquality.isArray(t)) 0 else 1 + depth(((t as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type)
            return IntrinsicSpec("`${Templates.RT}`.ArraysDeepEqual(\$0, \$1, ${minOf(depth(args[0]?.let(::uncast)?.type), depth(args[1]?.let(::uncast)?.type))})", null)
        }

        /**
         * P-672: `contentEquals` of two arrays of arrays that may be null ([arraySpec]'s identity, and a null array equals only null). `contentDeepEquals` has the same
         * template and stays structural.
         */
        private fun nullableArraysSpec(callee: IrFunction, spec: IntrinsicSpec, args: List<IrExpression?>): IntrinsicSpec? {
            if (callee.name.asString() != "contentEquals" || args.size != 2 || !spec.target.startsWith("`github.com/CaspianVahagn/gokotlin/rt`.EqualsNulls(")) return null
            if (!args.all { it != null && arrayElements(it) }) return null
            return IntrinsicSpec("(\$0 == nil) == (\$1 == nil) && slices.EqualFunc(\$0, \$1, `github.com/CaspianVahagn/gokotlin/rt`.SameArray)", null)
        }

        /**
         * P-481: `contains` / `indexOf` / `lastIndexOf` of an array in a list of arrays, whose elements are equal by identity: `rt.ListIndexOfArray(xs, a)`; `contentEquals`
         * of two arrays of arrays is `slices.EqualFunc(xs, ys, rt.SameArray)`. Null for any other call.
         */
        private fun arraySpec(spec: IntrinsicSpec, args: List<IrExpression?>): IntrinsicSpec? {
            if (spec.isStatement || args.size != 2) return null
            val m = NULLS_FORMS.matchEntire(spec.target) ?: return null
            val list = args[0] ?: return null
            val other = args[1] ?: return null
            if (!arrayElements(list)) return null
            val (pkg, name) = m.groupValues.drop(1)
            if (name == "Equals") return if (arrayElements(other)) IntrinsicSpec("slices.EqualFunc(\$0, \$1, $pkg.SameArray)", null) else null
            val isNull = (other as? IrConst)?.let { it.value == null } == true
            return if (isNull || ElementEquality.isArray(uncast(other).type)) IntrinsicSpec("$pkg.${name}Array(\$0, \$1)", null) else null
        }

        /**
         * P-346 (Q809): the `Nulls` form of an equality intrinsic whose receiver nests nullable collections ([TypeMapper.nulls]): `x in xs` / `indexOf` /
         * `lastIndexOf` of a `List<List<Int>?>` is `rt.ListContainsNulls(xs, x, ne, nx)` (the depths of the elements and of the argument), `contentEquals` of an
         * `Array<List<Int>?>` is `rt.EqualsNulls`. Null where no depth below the top is nullable, or for any other template ([spec] as it is).
         */
        private fun nullsSpec(spec: IntrinsicSpec, args: List<IrExpression?>): IntrinsicSpec? {
            if (spec.isStatement || args.size != 2) return null
            val m = NULLS_FORMS.matchEntire(spec.target) ?: return null
            val first = nullsOf(args[0] ?: return null)
            val second = nullsOf(args[1] ?: return null)
            val name = m.groupValues[2]
            // a list lookup: the elements' depths and the argument's; an equality of two arrays: each side's
            // `shr`: the depths of a type parameter go on to the last one (a negative mask, P-405)
            val lookup = name != "Equals"
            val (a, b) = if (lookup) (first shr 1) to second else first to second
            // P-481: `rt.Equals` reads a nil below the top as null; the top of an element or of the argument is null only where its type says so, and a non-null
            // collection inside is one that Go may have made nil
            val element = ((args[0]?.type as? IrSimpleType)?.arguments?.firstOrNull() as? IrTypeProjection)?.type
            val nullTop = lookup && (b and 1L != 0L || element != null && TypeMapper.nulls(element) and 1L != 0L)
            if (!nullTop && !hasNonNullInside(args[1]!!) && !(if (lookup) element != null && TypeMapper.hasNonNullInside(element) else hasNonNullInside(args[0]!!))) return null
            fun lit(n: Long) = when {
                n == -1L -> "${m.groupValues[1]}.NullsAll"
                n < 0L -> "${m.groupValues[1]}.NullsAll&^0b" + java.lang.Long.toBinaryString(n.inv())
                else -> if (n == 0L) "0" else "0b" + java.lang.Long.toBinaryString(n)
            }
            return IntrinsicSpec("${m.groupValues[1]}.${name}Nulls(\$0, \$1, ${lit(a)}, ${lit(b)})", null)
        }

        /** The key struct of the instance [g] of the key type [key]: `p.AsKey()` of a data class, `rt.KeyOfPair(p)` of a `Pair` (`KeyOfTriple`). */
        private fun asKey(g: GoExpr, p: SourcePos?, key: IrType): GoExpr {
            val tuple = MapKeys.tupleKey(key) ?: return Call(Selector(g, MapKeys.TO_KEY, p), pos = p)
            return Call(Selector(Ident(imports.use(Templates.RT)), if (tuple.classFqName?.asString() == "kotlin.Pair") "KeyOfPair" else "KeyOfTriple"), listOf(g), pos = p)
        }

        /** P-479: [IntrinsicHoles.constantKey] of the literal elements written so far. Lookups only. */
        private val literalKeys = java.util.IdentityHashMap<GoExpr, String>()

        /** The elements of a `vararg` argument as Go expressions; a `Pair` element of a map literal written `k to v` is the map entry `k: v` (S2-03); [entries] says that the vararg is one of Pairs. */
        private fun varargHole(at: IrElement, a: IrExpression, entries: Boolean): List<GoExpr> {
            val v = a as? IrVararg ?: throw IntrinsicException("these arguments of a `vararg` in this place")
            val keyed = (at as? IrExpression)?.type?.let { keyedCollection(it) }
            // a map literal of rt.HashMap: `rt.Entry[K, V]{Key: k, Value: v}` per pair (P-25)
            val hashedEntry = if (entries) (at as? IrExpression)?.type?.takeIf { TypeMapper.isHashed(it) }?.let { t ->
                val targs = (t as IrSimpleType).arguments.map { a -> TypeMapper.map((a as IrTypeProjection).type) ?: throw IntrinsicException("no Go type for the map literal ${TypeMapper.typeText(t)}") }
                GoType.Named(imports.use(Templates.RT), "Entry", targs)
            } else null
            // the value type of the map: a value of another Go type is converted to it as any argument is (P-196: `"a" to 1.5` in a `Map<String, Double?>` is the box `rt.Ptr(1.5)`)
            val valueType = if (entries) ((at as? IrExpression)?.type as? IrSimpleType)?.arguments?.getOrNull(1)?.let { (it as? IrTypeProjection)?.type } else null
            val entryValue = { x: IrExpression, e: IrExpression, alias: Boolean ->
                if (valueType != null && (!mentionsTypeParam(valueType) && TypeMapper.map(x.type) != TypeMapper.map(valueType) || elementConverts(x.type, valueType))) exprAs(x, valueType)
                else expr(x)?.let { v -> valueType?.takeIf { alias }?.let { goCalls.aliasAsAny(v, x, it, e) } ?: v }
            }
            // P-481: so is the key of a hashed map (`listOf(1) to 1` in a `Map<List<Int?>, Int>`)
            val keyType = if (hashedEntry != null) (((at as IrExpression).type as IrSimpleType).arguments[0] as? IrTypeProjection)?.type else null
            val entryKey = { x: IrExpression -> if (keyType != null && (!mentionsTypeParam(keyType) && TypeMapper.map(x.type) != TypeMapper.map(keyType) || elementConverts(x.type, keyType))) exprAs(x, keyType) else expr(x) }
            // the element type of a list or set literal is its type argument: the vararg's own unless the literal is made at a wider type (P-202, [literalAs])
            val element = (at as? IrCall)?.takeIf { !entries && isRetypedLiteral(it.symbol.owner) }?.typeArguments?.singleOrNull() ?: v.varargElementType
            // P-479: the keys that are constants in Go, by their value: `mapOf(ONE to "a", 1 to "b")` writes one of them
            fun keyed(k: IrExpression, g: GoExpr): GoExpr = g.also { ConstantKeys.valueOf(k)?.let { c -> literalKeys[it] = c } }
            val elements = v.elements.map { el ->
                if (el is IrSpreadElement) throw IntrinsicException("a spread argument (`*xs`) is not supported in a collection literal")
                val e = el as IrExpression
                val pair = (e as? IrCall)?.takeIf { entries && it.symbol.owner.name.asString() == "to" && it.symbol.owner.parent is IrFile && it.arguments.size == 2 }
                if (pair != null && hashedEntry != null) CompositeLit(hashedEntry, listOf(KeyValue(Ident("Key", pos(e)), entryKey(pair.arguments[0]!!) ?: throw Reported, pos(e), field = true), KeyValue(Ident("Value", pos(e)), entryValue(pair.arguments[1]!!, e, false) ?: throw Reported, pos(e), field = true)), pos(e))
                else if (pair != null) KeyValue((expr(pair.arguments[0]!!) ?: throw Reported).let { if (keyed != null) asKey(it, pos(e), keyed) else keyed(pair.arguments[0]!!, it) },
                    entryValue(pair.arguments[1]!!, e, true) ?: throw Reported, pos(e))
                else if (entries) throw IntrinsicException("a Pair value as an element of a map literal (only `a to b` literals are read as entries)")
                else (inferredReference(e, element) ?: exprAs(e, element) ?: throw Reported).let { if (keyed != null) asKey(it, pos(e), keyed) else keyed(e, it) }
            }
            return if (keyed != null || hashedEntry != null) elements else variableKeys((at as? IrExpression)?.type, v.elements, elements, entries, valueType)
        }

        /**
         * P-540, P-572: the [elements] of a map or set literal of the type [type] with the constant keys that Go could store out of the order of the source, or that it could reject as
         * written twice ([ConstantKeys.arrange]), as values: `map[int]string{k: "x", rt.Variable(1): "y"}`.
         */
        private fun variableKeys(type: IrType?, source: List<IrElement>, elements: List<GoExpr>, entries: Boolean, valueType: IrType?): List<GoExpr> {
            val key = type?.let { MapKeys.keyArgument(if (it.isMarkedNullable()) it.makeNotNull() else it) } ?: return elements
            val goValue = if (entries) valueType?.let { TypeMapper.map(it) } else null
            val all = source.mapIndexed { i, e ->
                val pair = if (entries) e as IrCall else null
                val g = elements[i]
                ConstantKeys.Element((pair?.arguments?.get(0) ?: e) as IrExpression, if (g is KeyValue) g.key else g, pair?.arguments?.get(1), (g as? KeyValue)?.value, goValue)
            }
            val variables = ConstantKeys.arrange(all, entries, IntrinsicCodegen::isPlainValue)
            if (variables.isEmpty()) return elements
            return elements.mapIndexed { i, e ->
                if (i !in variables) return@mapIndexed e
                val k = all[i].goKey
                // Go infers `int` from `1`: the type is written where the key has another one
                val targ = goType(source[i], key)?.takeIf { t -> !TypeMapper.isGoScalarKey(key) && !TypeMapper.isEnum(key) && k !is Conversion && (t as? GoType.Named)?.name !in INFERRED_KEYS }
                val value = Call(Selector(Ident(imports.use(Templates.RT)), "Variable"), listOf(k), targs = listOfNotNull(targ), pos = k.pos)
                literalKeys[k]?.let { literalKeys[value] = it }
                if (e is KeyValue) e.copy(key = value) else value
            }
        }

        /**
         * P-393 (Q940): [g], the Go of the argument [a] of an intrinsic whose parameter is a type parameter that the call instantiates with a type whose Go type is
         * `any` (the element of a `MutableList<Any>`, the value of a `MutableMap<String, Any?>`, a `Number`): an untyped constant of a Kotlin type that Go does not
         * default to is converted to its Go type ([typedForAny]: `m["a"] = 3L` is `m["a"] = int64(3)`, `ys.add(2.5f)` appends a `float32`), so the `any` holds
         * what Kotlin's `Any` does. Null when nothing is converted (a Go default type, a typed value, another parameter).
         */
        private fun anyElement(a: IrExpression, g: GoExpr, param: IrValueParameter?, at: IrElement, callee: IrFunction): GoExpr? {
            if (param == null || param.type.classifierOrNull !is IrTypeParameterSymbol || at !is IrFunctionAccessExpression) return null
            val to = param.type.substitute(substitution(at, callee))
            if (!TypeMapper.isGoAny(to) || TypeMapper.isTypeParam(to)) return null
            return typedForAny(a, g).takeIf { it !== g }
        }

        /**
         * P-394 (Q945): the interface type that [g], the Go of the argument [a] of an intrinsic, must be converted to where the template passes it to a function of a Go
         * package ([IntrinsicHoles.packageCallArgs]): its parameter is a type parameter that the call instantiates with an interface (`MutableList<Any>`, `MutableList<Shape>`)
         * and [g] is a typed value of another Go type ([contradictsIface]: a `Long` local, the `int64(3)` of [anyElement], a `*Circle`). Go infers the element type of
         * `slices.Insert(xs, 0, l)` / `rt.GetOrDefault(m, k, l)` from it as `int64`, which contradicts `[]any`; `any(l)`, `Shape(c)` agree. Null for any other argument.
         */
        private fun packageCallIface(a: IrExpression, g: GoExpr, param: IrValueParameter?, at: IrElement, callee: IrFunction): IrType? {
            if (param == null || param.varargElementType != null || param.type.classifierOrNull !is IrTypeParameterSymbol || at !is IrFunctionAccessExpression) return null
            return param.type.substitute(substitution(at, callee)).takeIf { contradictsIface(a, g, it) }
        }

        /** P-587: the type of the parameter [param] of [callee], a function of a collection, as the type of the receiver itself says it (`T` of the `MutableList<T>`), or null. */
        private fun storedAs(at: IrFunctionAccessExpression, callee: IrFunction, param: IrValueParameter): IrType? {
            val index = callee.parameters.indexOfFirst { it.kind != IrParameterKind.Regular } // behind the contexts of an extension function (P-810)
            val declared = callee.parameters.getOrNull(index)?.takeIf { it !== param }?.type as? IrSimpleType ?: return null
            val receiver = uncast(at.arguments.getOrNull(index) ?: return null)
            val actual = ((receiver as? IrGetValue)?.symbol?.owner?.type ?: receiver.type) as? IrSimpleType ?: return null
            if (declared.arguments.size != actual.arguments.size || actual.classFqName?.asString()?.startsWith("kotlin.collections.") != true) return null
            val held = HashMap(substitution(at, callee)) // lookups only
            for ((d, a) in declared.arguments.zip(actual.arguments)) {
                val tp = (d as? IrTypeProjection)?.type?.classifierOrNull as? IrTypeParameterSymbol ?: continue
                held[tp] = (a as? IrTypeProjection)?.type ?: continue
            }
            return param.type.substitute(held)
        }

        /** P-587: true for an `S` or `S?` where a `T` or `T?` is expected, `S : T` ([boundedBy]). */
        private fun boundedValue(from: IrType, to: IrType): Boolean =
            TypeMapper.isTypeParam(from) && TypeMapper.isTypeParam(to) && boundedBy(TypeMapper.optBase(from), TypeMapper.optBase(to))

        /**
         * P-620: true when [from] has an `S` somewhere in its type arguments where [to] has a `T`, `S : T`, and the two Go types differ: Go's generic types are invariant
         * (`map[string]S` is no `map[string]T`). Not for the values themselves ([boundedValue]).
         */
        private fun boundedContainer(from: IrType, to: IrType): Boolean {
            if (TypeMapper.isTypeParam(from) || TypeMapper.isTypeParam(to) || !boundedArgument(from, to)) return false
            // those with a conversion of their own
            if (TypeMapper.isTuple(from) && TypeMapper.isTuple(to) || funcWidens(from, to) || sequenceWidens(from, to) || comparatorWidens(from, to) || resultWidens(from, to)) return false
            val a = TypeMapper.map(from) ?: return false
            val b = TypeMapper.map(to) ?: return false
            return a != b
        }

        private fun boundedArgument(from: IrType, to: IrType): Boolean {
            val target = to as? IrSimpleType ?: return false
            val targetClass = target.classOrNull?.takeIf { it.isBound }?.owner ?: return false
            var source = from as? IrSimpleType ?: return false
            if (source.classOrNull != target.classOrNull) source = generics.supertypeOf(source.makeNotNull(), targetClass) as? IrSimpleType ?: source
            if (source.arguments.size != target.arguments.size) return false
            return source.arguments.indices.any { i ->
                val a = (source.arguments[i] as? IrTypeProjection)?.type ?: return@any false
                val b = (target.arguments[i] as? IrTypeProjection)?.type ?: return@any false
                boundedValue(a, b) || boundedArgument(a, b)
            }
        }

        /** The diagnostic of [boundedContainer]: it names the copy that the program can write. */
        private fun boundedProblem(at: IrElement, from: IrType, to: IrType) {
            val args = { t: IrType -> (t as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type?.let(::typeText) ?: "*" }.orEmpty() }
            val (a, b) = args(from) to args(to)
            val name = from.makeNotNull().classFqName?.shortName()?.asString().orEmpty()
            val elements = if (a.size == 1 && b.size == 1) "<${a[0]}, ${b[0]}>" else ""
            // `{ it }` converts an element that is an `S` or a list of it; any other container needs its own copy
            val types = { t: IrType -> (t as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type }.orEmpty() }
            val each = types(from).zip(types(to)).all { (x, y) -> x == null || y == null || !boundedArgument(x, y) || boundedList(x, y) }
            val lambda = if (each) "{ it }`" else "{ }`, copying each element"
            val copy = when {
                name == "Array" -> "an array is changed through its other names, so none is copied here; a List of its elements is `map$elements $lambda"
                TypeMapper.isMap(from.makeNotNull()) || name == "LinkedHashMap" ->
                    if (a.size == 2 && b.size == 2 && a[0] == b[0]) "copy it with `mapValues<${a[0]}, ${a[1]}, ${b[1]}> { it.value }`" else "build a map of the expected type"
                TypeMapper.isSet(from.makeNotNull()) || name == "LinkedHashSet" -> "copy it with `map$elements { it }.toSet()`"
                TypeMapper.isMutableListOrNullable(from) && TypeMapper.isMutableListOrNullable(to) -> "copy it with `map$elements { it }.toMutableList()`"
                TypeMapper.isSliceViewOrNullable(from) || TypeMapper.isIterable(from) -> "copy it with `map$elements $lambda"
                else -> "make a new ${typeText(to.makeNotNull())} of its parts"
            }
            unsupported(at, "${asText(from, to)} (the Go types differ; $copy)")
        }

        /**
         * P-781: true when a value of the type [from] goes where a [to] is expected and Go has no such value: an instance of a generic class of the program with another type argument (`Box<Sq>` as
         * `Box<Shape>`), or one that would fail a test (`is Ok`) as a [to] ([WidenedClasses]). What is made at the place has the type arguments of [to] already (`WiderClassArguments`).
         */
        private fun classWidens(from: IrType, to: IrType): Boolean {
            if (TypeMapper.isTypeParam(from) || ProgramGenerics.instantiated(to) == null || !typeParamsInScope(to)) return false
            return widened.refused(from, to)
        }

        /**
         * P-781: true for the unchecked cast of a `Box<Shape>` to a `Box<Sq>`, or of a `Res<Shape>` to an `Ok<Sq>`, which the JVM does not look at. Not for a class that fixes the argument
         * (`r as Err`, `class Err : Res<Nothing>`), whose objects are taken as a [from], and not for a type parameter, which may be the wider type.
         */
        private fun castsArgumentDown(from: IrType, to: IrType): Boolean {
            val c = ProgramGenerics.instantiated(from) ?: return false
            val target = ProgramGenerics.instantiated(to) ?: return false
            if (mentionsTypeParam(from) || mentionsTypeParam(to) || !isUpcast(to.makeNotNull(), from.makeNotNull())) return false
            val own = supertypeAs(target.defaultType, c) ?: return false
            return ProgramGenerics.differingArguments(to, from).any { i -> ProgramGenerics.argument(own, i)?.classifierOrNull is IrTypeParameterSymbol }
        }

        /** False when [t] names a type parameter that is not one of a declaration around the code being generated: the type of a parameter that was not substituted. */
        private fun typeParamsInScope(t: IrType): Boolean {
            val s = t as? IrSimpleType ?: return true
            val tp = s.classifier.owner as? IrTypeParameter ?: return s.arguments.all { a -> (a as? IrTypeProjection)?.type?.let(::typeParamsInScope) != false }
            val owner = tp.parent
            if (owner is IrClass) return owner.fileOrNull in userFiles
            var at: IrDeclarationParent? = currentFn
            while (at != null && at !== owner) at = (at as? IrDeclaration)?.parent
            return at != null
        }

        /** P-781: the diagnostic of [classWidens], with what the program can write instead. */
        private fun classProblem(at: IrElement, from: IrType, to: IrType) {
            if (TypeMapper.hasUnitResult(from) != TypeMapper.hasUnitResult(to))
                return unsupported(at, "${asText(from, to)} (the Go types differ; make a new one of its parts where it goes${remade(from, to, readName(at, from) ?: "x")?.let { ", `$it`" }.orEmpty()})${unitUse(at, from, to)}")
            if (!isUpcast(from.makeNotNull(), to.makeNotNull()) && isUpcast(to.makeNotNull(), from.makeNotNull())) return unsupported(at, WiderClassArguments.smartCastProblem(from, to))
            val hidden = ProgramGenerics.differingArguments(from, to).firstNotNullOfOrNull { i -> if (widened.inSignatures(ProgramGenerics.instantiated(to)!!, i)) null else widened.hidden(from, to, i) }
            val why = if (hidden == null) "Go has no variance, they are two types"
                else "Go has no variance: the object keeps its type arguments and would be no `${typeText(hidden)}` in an `is` or `as` of the program"
            val value = TypeMapper.userClass(from)?.takeIf { names.anonymousObject(it) != null }?.superTypes?.firstOrNull { TypeMapper.userClass(it) === ProgramGenerics.instantiated(to) }
            unsupported(at, "${if (value != null) "an object : ${typeText(value)}" else article(typeText(from))} as ${typeText(to)} ($why; ${classWayOut(at, from, to)})")
        }

        /**
         * P-784: true when the array [from] goes where an `Array<out B>` of another Go element type is expected: `[]*Sq` is no `[]Shape`, and Kotlin sees a later write to the array through both
         * names. An array that is made at the place has the elements of [to] already (`WiderClassArguments`).
         */
        private fun arrayWidens(from: IrType, to: IrType): Boolean {
            val a = ProgramGenerics.arrayElement(from) ?: return false
            val b = ProgramGenerics.arrayElement(to) ?: return false
            return typeParamsInScope(to) && ProgramGenerics.argumentsDiffer(a, b)
        }

        /** P-784: the diagnostic of [arrayWidens], with what the program can write instead. */
        private fun arrayProblem(at: IrElement, from: IrType, to: IrType) {
            val unit = TypeMapper.hasUnitResult(from) != TypeMapper.hasUnitResult(to)
            if (!unit && !isUpcast(from.makeNotNull(), to.makeNotNull()) && isUpcast(to.makeNotNull(), from.makeNotNull())) return unsupported(at, WiderClassArguments.smartCastProblem(from, to))
            val function = at is IrExpression && FuncTypes.isFunctionType(at.type)
            val b = ProgramGenerics.arrayElement(to)!!
            val made = "make it an `Array<${typeText(b)}>` where it is made"
            val contravariant = ((to as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.variance == Variance.IN_VARIANCE
            val name = readName(at, from) ?: "x"
            val way = when {
                unit && TypeMapper.hasUnitResult(to) -> UNIT_FUNCTIONS
                contravariant -> "declare the place as an `${typeText(from.makeNotNull())}`"
                else -> partsMadeWider(ProgramGenerics.arrayElement(from)!!, b) ?: "${if (unit) "" else "$made, or "}${if (function) "convert it in a lambda with" else "give a copy,"} `${valueCopyText(from, to, name)}`"
            }
            unsupported(at, "${asText(from, to)}${if (function) " in a function type" else ""} (the Go types differ, and a copy would not see a later write to the array; $way)${unitUse(at, from, to)}")
        }

        /** P-784: why an override takes functions with the result `struct{}`, for a message at [at]: its interface is used as a type. Empty where that is not known. */
        private fun unitUse(at: IrElement, from: IrType, to: IrType): String {
            if (TypeMapper.hasUnitResult(from) == TypeMapper.hasUnitResult(to)) return ""
            var f = ((at as? IrGetValue)?.symbol?.owner as? IrValueParameter)?.parent as? IrSimpleFunction
            if (f?.overriddenSymbols.isNullOrEmpty()) file.acceptChildrenVoid(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildrenVoid(this)
                override fun visitCall(expression: IrCall) { if (expression.arguments.any { it === at }) f = expression.symbol.owner else super.visitCall(expression) }
            })
            fun used(m: IrSimpleFunction): Pair<IrClass, String>? = m.overriddenSymbols.firstNotNullOfOrNull { o -> (o.owner.parent as? IrClass)?.let { c -> interfaceUses[c]?.let { c to it } } ?: used(o.owner) }
            val (c, place) = f?.let(::used) ?: return ""
            return ". The Go types differ because `${c.name}` is used as a type ($place)"
        }

        /** The name of the variable of the program that [at], a value of the type [from], reads; null for any other expression and for a function type. */
        private fun readName(at: IrElement, from: IrType): String? {
            // a name of the program: not one of an inlined function, whose read has the place of the call
            val value = (at as? IrExpression)?.takeIf { !FuncTypes.isFunctionType(it.type) }?.let(::uncast).let { if (it is IrTypeOperatorCall) uncast(it.argument) else it } as? IrGetValue
            return value?.symbol?.owner?.takeIf { v ->
                v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && !v.name.isSpecial && v.type.classifierOrNull == from.classifierOrNull && value.endOffset - value.startOffset == v.name.asString().length
            }?.name?.asString()
        }

        private fun classWayOut(at: IrElement, from: IrType, to: IrType): String {
            val target = typeText(to.makeNotNull())
            val own = TypeMapper.userClass(from) ?: return "make it ${article(target, "`")}"
            val name = own.name.asString()
            val wide = WidenedClasses.counterpart(from, to)
            if (wide == null) {
                if (names.anonymousObject(own) != null) return "write the object as an `object : $target` with members of those types"
                return classWithParameter(own, from, to) ?: "declare `$name` with the supertype `$target` and its members with those types"
            }
            val declare = "make it ${article(typeText(wide), "`")} where it is made"
            val function = at is IrExpression && FuncTypes.isFunctionType(at.type)
            val copy = remade(from, to, readName(at, from) ?: "x") ?: return declare
            return if (function) "$declare, or convert it in a lambda with `$copy`" else "$declare, or make a new one of its parts, `$copy`"
        }

        /** P-781: the declaration of the class [own] that fits every type argument where it says `Nothing` now: `class None<T> : Opt<T>` for an `object None : Opt<Nothing>`; null when it does not. */
        private fun classWithParameter(own: IrClass, from: IrType, to: IrType): String? {
            val c = ProgramGenerics.instantiated(to) ?: return null
            val declared = supertypeAs(own.defaultType, c) ?: return null
            val given = supertypeAs(from.makeNotNull(), c) ?: return null
            val added = ProgramGenerics.differingArguments(from, to).filter { i -> ProgramGenerics.argument(given, i)?.isNothing() == true }
            if (added.isEmpty()) return null
            val parameters = own.typeParameters.map { it.name.asString() } + added.map { c.typeParameters[it].name.asString() }
            val arguments = c.typeParameters.indices.map { i -> if (i in added) c.typeParameters[i].name.asString() else ProgramGenerics.argument(declared, i)?.let(::typeText) ?: "*" }
            return "`Nothing` is no subtype of other types in Go; give `${own.name.asString()}` a type parameter for it, `class ${own.name.asString()}<${parameters.joinToString()}> : ${c.name.asString()}<${arguments.joinToString()}>`"
        }

        /** P-781: `Box<Shape>(b.v)`, the object [name] of the type [from] made again as a [to]; null when its class has no public constructor of its public properties. */
        private fun remade(from: IrType, to: IrType, name: String): String? {
            if (from.isMarkedNullable()) return remade(from.makeNotNull(), to.makeNotNull(), "it")?.let { "$name?.let { $it }" }
            val wide = WidenedClasses.counterpart(from, to) as? IrSimpleType ?: return null
            val c = TypeMapper.userClass(wide) ?: return null
            val parts = WidenedClasses.parts(c)?.takeIf { it.isNotEmpty() } ?: return null
            fun arguments(t: IrType): Map<IrTypeParameterSymbol, IrType> = c.typeParameters.withIndex().mapNotNull { (i, tp) -> ProgramGenerics.argument(t, i)?.let { tp.symbol to it } }.toMap()
            val (held, wanted) = arguments(from) to arguments(wide)
            val copies = parts.map { p ->
                val type = p.backingField?.type ?: return null
                val (a, b) = type.substitute(held) to type.substitute(wanted)
                val read = "$name.${p.name.asString()}"
                if (classWidens(a, b)) remade(a, b, read) ?: return null else valueCopyText(a, b, read)
            }
            return copies.joinToString(", ", "${typeText(wide)}(", ")")
        }

        /** P-781: what a program does about the elements, values or components of the type [from] that go where a [to] is expected and that no copy of the container can make again; null when it can. */
        private fun partsMadeWider(from: IrType, to: IrType): String? {
            if (classWidens(from, to)) return if (remade(from, to, "x") != null) null else "make each `${typeText(from.makeNotNull())}` in it ${article(typeText(WidenedClasses.counterpart(from, to) ?: to.makeNotNull()), "`")} where it is made"
            val (a, b) = ((from as? IrSimpleType)?.arguments ?: return null) to ((to as? IrSimpleType)?.arguments ?: return null)
            return if (a.size != b.size) null else a.indices.firstNotNullOfOrNull { i -> partsMadeWider((a[i] as? IrTypeProjection)?.type ?: return@firstNotNullOfOrNull null, (b[i] as? IrTypeProjection)?.type ?: return@firstNotNullOfOrNull null) }
        }

        /** P-587: the same for the elements of two lists: `[]S` where a `[]T` is expected. */
        private fun boundedList(from: IrType, to: IrType): Boolean =
            TypeMapper.isSliceViewOrNullable(to) && boundedValue(listElem(from) ?: return false, listElem(to) ?: return false)

        /** True for `contains`, `indexOf` ... of a list, array or map value, whose element is compared by `rt.Equals`; the keys of a hashed set or map have one Go type. */
        private fun looksUpByEquality(at: IrFunctionAccessExpression, callee: IrFunction): Boolean =
            callee.name.asString().let { it == "contains" || it == "indexOf" || it == "lastIndexOf" || it == "containsValue" } && at.arguments.getOrNull(0)?.type?.let { TypeMapper.isHashed(it.makeNotNull()) } != true

        /**
         * P-768: true when a value of the type [from] that is stored as an element, key or value of the type [to] has another Go type, so that [exprAs] converts it as it does for a
         * variable. Not for a [to] that is Go's `any` or a type parameter, whose values are told apart before.
         */
        private fun elementConverts(from: IrType, to: IrType): Boolean {
            if (TypeMapper.isGoAny(to) || TypeMapper.isTypeParam(to)) return false
            val a = TypeMapper.map(from) ?: return false
            val b = TypeMapper.map(to) ?: return false
            return a != b
        }

        /** P-768: the same for the elements of a list that goes where a list of others is expected (`out.addAll(pairs)`, a `List<Pair<T, Int>>` into a `MutableList<Pair<Shape, Int>>`). */
        private fun elementsConvert(from: IrType, to: IrType): Boolean {
            val a = TypeMapper.map(listElem(from) ?: return false) ?: return false
            val b = listElem(to)?.takeIf { !TypeMapper.isTypeParam(it) } ?: return false
            return a != (TypeMapper.map(b) ?: return false)
        }

        /**
         * An argument of an intrinsic: a `MutableList` is its slice (templates are written for slices, ADR-0004) unless the parameter is
         * a type parameter (`mutableListOf(a, b)` stores the lists themselves); a parameter of type `Any?` gets what Kotlin would print.
         */
        private fun intrinsicArg(a: IrExpression, param: IrValueParameter?, at: IrElement, callee: IrFunction): GoExpr? = when {
            // P-781: `box in boxes` of a `Box<Sq>` in a `List<Box<Shape>>`, which Go compares with `==`; a class with an `equals` is compared by `rt`
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && at is IrFunctionAccessExpression && looksUpByEquality(at, callee) && TypeMapper.userClass(a.type)?.let(classes::hasEquals) == false &&
                classWidens(a.type, param.type.substitute(substitution(at, callee))) -> { classProblem(a, a.type, param.type.substitute(substitution(at, callee))); null }
            // P-316: a key or value given to a map / slice member of a defined Go type (`claims["sub"] = null`, `MapClaims.set` of a binding stub) is stored as Go holds it,
            // the value of its Kotlin type (an `Any?` is the value or nil, as for `MutableMap<String, Any?>`), not what Kotlin would print as the `Any?` of a stdlib function
            param != null && param.kind == IrParameterKind.Regular && (callee as? IrSimpleFunction)?.isFakeOverride != true &&
                (callee.parent as? IrClass)?.let { GoStub.isStubClass(it) } == true -> exprAs(a, param.type)
            // P-571: the template of `StringBuilder.append(Any?)` takes a Go string; argFor gives `fmt` the value itself where fmt prints it as Kotlin does (an enum, a Short, a Go value)
            param?.type?.classFqName?.asString() == "kotlin.Any" && !a.type.isMarkedNullable() && (callee.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.text.StringBuilder" -> stringConcat(a, pos(a))
            param?.type?.classFqName?.asString() == "kotlin.Any" -> argFor(a, param.type)
            // P-587: an `S`, `S?` or `List<S>` that goes into a collection of `T`, with `S : T`: Kotlin infers `S` for the function (`MutableCollection<in T>.plusAssign`), the Go list holds `T`
            param != null && at is IrFunctionAccessExpression && mentionsTypeParam(param.type) && mentionsTypeParam(a.type) && !looksUpByEquality(at, callee) &&
                storedAs(at, callee, param)?.let { boundedValue(a.type, it) || boundedList(a.type, it) || TypeMapper.isTypeParam(a.type) && FuncTypes.isFunctionType(it) } == true -> exprAs(a, storedAs(at, callee, param)!!)
            // P-871: `m.putAll(pairs)` of a `Pair<String, Int>` with an `m: MutableMap<String, Int?>` (`MutableMapLike<in K, in V>`): the map decides what Go stores, not the `V` of the function
            param != null && at is IrFunctionAccessExpression && param.type.classifierOrNull is IrTypeParameterSymbol && !looksUpByEquality(at, callee) &&
                storedAs(at, callee, param)?.let { held -> ProgramGenerics.argumentsDiffer(held, param.type.substitute(substitution(at, callee))) } == true -> exprAs(a, storedAs(at, callee, param)!!)
            // P-468: a nullable key of `compareValues` is its value or nil (`rt.AnyOrNil`, `rt.IfaceOrNil`), not the box or a typed nil pointer, which `rt.CompareValues` would not take for null
            // P-583: the `T?` of a type parameter is `n.Any()` (`rt.CompareValues` takes no `rt.Opt`), a `T` that may be a box or a typed nil `rt.Erase(n)`
            callee.kotlinFqName.asString() == "kotlin.compareValues" && (uncoercedKey(a).type.isMarkedNullable() || erasesOperand(uncoercedKey(a).type)) -> uncoercedKey(a).let { k ->
                expr(k)?.let { if (TypeMapper.isOpt(k.type)) Call(Selector(it, "Any", pos(k)), pos = pos(k)) else if (erasesOperand(k.type)) eraseCall(it) else switchOperand(k, it) }
            }
            // a Pair or Triple holds the type its type arguments say: a `MutableList` given as `List<T>` is stored as the slice, not as the list (S2-08)
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && at is IrFunctionAccessExpression && isTupleMaker(callee) -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // a `MutableList` stored as an element whose type is a read-only `List` (`result.add(chunk)` with `result: MutableList<List<T>>`): the slice, not the box (Q72)
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && at is IrFunctionAccessExpression && TypeMapper.isMutableList(a.type) &&
                param.type.substitute(substitution(at, callee)).let { TypeMapper.isSliceView(it) } -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // a value stored as a `T` that is a nullable value type (`MutableList<Int?>.add(1 + 2)`) is its box, as it is for a local (S3-09, P-96)
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && at is IrFunctionAccessExpression &&
                TypeMapper.isBoxed(param.type.substitute(substitution(at, callee))) -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-203: a box or a nullable class stored as a `T` whose Go type is `any` (`mm["m"] = d` of a `MutableMap<String, Comparable<*>?>`, `MutableList<Any?>.add(n)`):
            // the value or nil, as for any other value that goes into an `any`; P-219: the same for a value of a type parameter that may be a box or a typed nil
            // (`xs.add(t)` of a `MutableList<Any?>` with `T = Int?`); P-222: and where the Go type is an interface of the program (`xs.add(t)` of a `MutableList<Named?>`);
            // P-225 (Q572): a nullable class reference (`t: Tag?`, a `*Tag`) stored as such an interface is the nil interface for null (`rt.IfaceOrNil[Named](t)`), not
            // the typed nil `(*Tag)(nil)`, which is != nil: `xs.add(t)`, `xs[i] = t`, `xs.add(0, t)`, `m[k] = t`, `m.put(k, t)`, `xs.contains(t)` ...
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && at is IrFunctionAccessExpression &&
                param.type.substitute(substitution(at, callee)).let { to ->
                    // P-235: and a ByteArray stored as an `Any` (`xs.add(bytes)` of a `MutableList<Any>`) is the `[]byte` view, as for any other `any`; P-270: a Go struct the struct value
                    // P-343: and a nullable list, array, map or set the nil interface for null ([nilCollectionToAny])
                    (TypeMapper.isBoxed(a.type) || a.type.isMarkedNullable() && TypeMapper.map(a.type) is GoType.Pointer || erasesOperand(a.type) || holdsBytes(a.type) || sendsStructValue(a) ||
                        nilCollectionAny(a.type) != null || isTypedNil(a.type)) && TypeMapper.isGoAny(to) ||
                        typeParamToIface(a.type, to) || nilRefToIface(a.type, to)
                } -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-481 (Q1223), P-768: any other value whose Go type is not the one of the element, key or value (`xs.add(ints)` of a `MutableList<List<Any>>`, `m[ints]` of a
            // `Map<List<Int?>, V>`, `out.add(bag)` of a `MutableList<Iterable<Shape>>`) is converted, or reported, as for a variable; a lookup that `rt` answers by equality takes it as it is
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && at is IrFunctionAccessExpression && !looksUpByEquality(at, callee) &&
                elementConverts(a.type, param.type.substitute(substitution(at, callee))) -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-530: a box whose value goes where the `T` of the call is not nullable (`out.add(r)` after `if (r != null)` in an inline function with `R = Int`, which leaves no cast): the value
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && at is IrFunctionAccessExpression && TypeMapper.isBoxed(a.type) &&
                param.type.substitute(substitution(at, callee)).let { !it.isMarkedNullable() && TypeMapper.map(it) == TypeMapper.boxedElem(a.type) } -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-583: a `T?` that Kotlin narrowed (`xs.add(b)` after `if (b != null)`; no cast in the IR where the bound of `T` is not null) where the `T` of the call is not nullable
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && !param.type.isMarkedNullable() && at is IrFunctionAccessExpression && TypeMapper.isOpt(a.type) &&
                param.type.substitute(substitution(at, callee)).let { !it.isMarkedNullable() && TypeMapper.isTypeParam(it) } -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-857: `xs + null` of a `Sequence<T>`: the zero value of the type parameter
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && at is IrFunctionAccessExpression && a is IrConst && a.value == null &&
                TypeMapper.isTypeParam(param.type.substitute(substitution(at, callee))) -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-870: `xs.add(b)`, `m[k] = b` with `val b = null`: the null of the element type
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol && at is IrFunctionAccessExpression && nullAsAny(a) -> exprAs(a, param.type.substitute(substitution(at, callee)))
            param != null && param.type.classifierOrNull is IrTypeParameterSymbol -> expr(a)
            // P-784: `l.addAll(fs)` of an array of `func() struct{}` where the list holds a `func()`
            param != null && param.kind == IrParameterKind.Regular && at is IrFunctionAccessExpression && TypeMapper.hasUnitResult(a.type) && ProgramGenerics.arrayElement(param.type) != null -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-789: `fs.removeAll(p)` of a list of `func() struct{}` with a `p` that takes a `func()`
            param != null && at is IrFunctionAccessExpression && TypeMapper.isMutableList(param.type) && TypeMapper.hasUnitResult(a.type) &&
                param.type.substitute(substitution(at, callee)).let { !TypeMapper.hasUnitResult(it) } ->
                if (callee.parameters.none { FuncTypes.isFunctionType(it.type) }) exprAs(a, param.type.substitute(substitution(at, callee)))
                else { unsupported(at, "a function value for ${article(typeText(a.type, param.type.substitute(substitution(at, callee))))} (the Go function types differ; write a lambda that calls it, `{ p(it) }`)"); null }
            // P-197: a `List<Square>` given to a `List<T>` receiver or parameter whose `T` is a wider type at this call (`squares.toList<Shape>()`, `ArrayList<Shape>(squares)`):
            // the template uses it as the `[]Shape` of `$T0`, and a Go slice is invariant, so the list is widened first (Q88, ADR-0021)
            param != null && at is IrFunctionAccessExpression && TypeMapper.isSliceView(param.type) && mentionsTypeParam(param.type) &&
                param.type.substitute(substitution(at, callee)).let { listWidens(a.type, it) || elementsConvert(a.type, it) } -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-821: a list, a `Collection` or a set given to an `Iterable` receiver or parameter that Go holds as the interface (`rt.IndexedIterable` of a `val vs = m.values`): its view, as anywhere else
            param != null && at is IrFunctionAccessExpression && TypeMapper.isIterable(param.type) -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-849, P-857: `ints + anys`, a `Sequence<Int>` where the `T` of the call is a wider type: Go infers one element type for both, so the narrower one is converted ([sequenceAdapter])
            param != null && at is IrFunctionAccessExpression && TypeMapper.isSequence(param.type) &&
                param.type.substitute(substitution(at, callee)).let { sequenceWidens(a.type, it) } -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-859: `lazy(make)` of a `() -> Sq` for a `Lazy<Shape>`; P-870: `ints.asSequence().sortedBy(f)` of an `f: (Any?) -> String`. Not the block of a function with a form of its own for `Unit`
            param != null && at is IrFunctionAccessExpression && FuncTypes.isFunctionType(param.type) && Builtins.intrinsic(callee)?.unitTarget == null &&
                TypeMapper.instantiate(param.type, substitution(at, callee)).let { funcWidens(a.type, it) } -> exprAs(a, TypeMapper.instantiate(param.type, substitution(at, callee)))
            // P-530: the comparator of `sortedWith` and friends, whose Go type may be that of a wider type
            param != null && TypeMapper.isComparator(param.type) && at is IrFunctionAccessExpression -> exprAs(a, param.type.substitute(substitution(at, callee)))
            // P-662: `seq.map { println(it) }`: the Go function has a `func(T) R`; where Go has no result for `Unit` ([IntrinsicSpec.unitTarget]), the template takes the `func()`
            param != null && at is IrFunctionAccessExpression && TypeMapper.hasFunctionOfTypeParam(param.type) && Builtins.intrinsic(callee)?.unitTarget == null &&
                TypeMapper.instantiate(param.type, substitution(at, callee)).let { TypeMapper.hasUnitResult(it) } -> exprAs(a, TypeMapper.instantiate(param.type, substitution(at, callee)))
            // `Exception(message: String?, cause: Throwable?)` takes the box of a `String` and a nil interface for a nil user class (S4-01)
            param != null && param.kind == IrParameterKind.Regular && (TypeMapper.isBoxed(param.type) || TypeMapper.isException(param.type)) -> exprAs(a, param.type)
            param != null && param.kind == IrParameterKind.Regular && TypeMapper.isSliceView(param.type) -> exprAs(a, param.type) // not a receiver: `size` of a Set is `len(s)`
            else -> sliceOrExpr(a)
        }

        // ------------------------------------------------------------ lists (ADR-0004)

        /** P-832: true for a read of a variable declared as `Nothing?` and for a call with that result, whose Go value is an `any`; a smart cast to `Nothing?` keeps the Go type of its variable. */
        private fun nullAsAny(e: IrExpression): Boolean = TypeMapper.isNull(e.type) && ((e as? IrGetValue)?.symbol?.owner?.type?.let(TypeMapper::isNull) == true || e is IrCall)

        /** P-870: the constant `null` at the place of [e]. */
        private fun nullOf(e: IrExpression): IrExpression = IrConstImpl.constNull(e.startOffset, e.endOffset, e.type)

        /** [e] where a Go value of the Kotlin type [expected] is needed: a `MutableList` (`*[]T`) given to a read-only `List` parameter is its slice. */
        /** P-701: Go calls no value of a type parameter, and a constraint would refuse the function types that Kotlin takes as subtypes of the bound. */
        private fun typeParameterAsFunction(e: IrExpression, use: String): GoExpr? {
            val f = TypeMapper.typeText(e.type)
            unsupported(e, "$use a value of the type parameter $f, whose bound is a function type: give it the function type itself instead of $f")
            return null
        }

        override fun exprAs(e: IrExpression, expected: IrType?): GoExpr? =
            if (expected != null && TypeMapper.isTypeParam(e.type) && FuncTypes.isFunctionType(expected)) typeParameterAsFunction(e, "function made of") else
            // P-662: a value that is a `func() struct{}` already where one is expected (`run2(b.f)` of a `Box<Unit>`)
            if (expected != null && unitSide(e)?.let { TypeMapper.map(it) == TypeMapper.map(expected) } == true) withUnits(e) { expr(e) } else
            // the inliner casts the `null` of an inlined `return null` to the type of the call (`T?`): the cast is no Go operation (S3-23)
            if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && e.argument.let { it is IrConst && it.value == null }) exprAs(e.argument, expected)
            // P-832: a variable or a call of the type `Nothing?` (`val s: String? = e.firstOrNull()` of a `List<Nothing>`) is an `any` that is nil, not yet the nil of another Go type
            // P-870: the `b` of `xs + b` with `val b = null`, the argument of an inlined `plus`: the cast to its `String?` says nothing about the Go value
            else if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && expected != null && nullAsAny(e.argument)) exprAs(e.argument, expected)
            else if (expected != null && nullAsAny(e) && !TypeMapper.isNull(expected) && TypeMapper.map(expected).let { it != null && it != TypeMapper.map(e.type) })
                // P-870: reading the variable does nothing, the value is known
                if (isPlainRead(e)) exprAs(nullOf(e), expected) else goType(e, expected)?.let { t ->
                expr(e)?.let { Call(Selector(Ident(imports.use(Templates.RT)), "Widen"), listOf(it), targs = listOf(t), pos = pos(e)) } }
            // P-540: `b as Reader` of a Go class that is one, where the interface is expected: Go assigns the value
            else if (expected != null && goUpcastValue(e) != null && TypeMapper.goClass(expected).let { it != null && it == TypeMapper.goClass((e as IrTypeOperatorCall).typeOperand) }) exprAs(goUpcastValue(e)!!, expected)
            // P-744: the smart cast of a `Result` (after an assignment) that goes where a `Result` or an `Any` is expected is converted once, from the value itself
            else if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && expected != null && TypeMapper.isResult(e.argument.type) && TypeMapper.isResult(e.typeOperand) &&
                (TypeMapper.isResult(expected) || TypeMapper.isGoAny(expected)) && TypeMapper.map(expected.makeNotNull()) != TypeMapper.map(e.typeOperand.makeNotNull())) exprAs(e.argument, expected)
            // P-105: the smart cast of an interface value to a Go struct class that goes on where an `Any` is expected is the interface value itself: the struct that Go put in it, by value or
            // as a pointer, is what the callee (`spinner.Model.Update(msg)`, which switches on the value type) must get back
            else if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && expected != null && TypeMapper.isAny(expected) && structTarget(e.typeOperand) != null && TypeMapper.isAny(e.argument.type)) exprAs(e.argument, expected)
            // P-211: the smart cast of an `Iterable` variable after `v = listOf(...)` (Kotlin reads it as a `List<Sq>`) that goes where the variable's own Go type is expected
            // (`total(v)`) is the variable itself: the cast narrows nothing that the use needs; P-213: the same for an `Iterator` variable after `v = SqIt(3)`
            else if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && expected != null && (TypeMapper.isIterable(e.argument.type) || TypeMapper.isIterator(e.argument.type)) && e.argument is IrGetValue &&
                TypeMapper.map(e.argument.type).let { it != null && it == TypeMapper.map(expected) }) exprAs(e.argument, expected)
            // P-222: the smart cast of an interface or `Any?` value to a type parameter (`n = t`, then `n` is a `T`) that goes where that same Go interface type is
            // expected (`takeNamed(n)`) is the value itself: the cast and the way back ([typeParamToIface]) change nothing Kotlin sees; P-226: the same for the smart
            // cast to a box (`n = l`, then `n` is a `Label?`: `rt.AsPtrOrNilCast` boxes the value, [boxToIface] unboxes it again)
            else if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST && expected != null && (TypeMapper.isTypeParam(e.typeOperand) || TypeMapper.isBoxed(e.typeOperand)) &&
                (TypeMapper.isInterface(expected) || TypeMapper.isGoAny(expected)) && TypeMapper.map(e.argument.type).let { it != null && it == TypeMapper.map(expected) }) exprAs(e.argument, expected)
            // P-235 (GK-073): a ByteArray (`ptr(bytes)`, a list or map of them) that goes where Go has an `any` is the `[]byte` view of the same memory ([bytesToAny])
            else if (expected != null && TypeMapper.isGoAny(expected) && !TypeMapper.isTypeParam(expected) && holdsBytes(e.type)) expr(e)?.let { bytesToAny(it, e.type, pos(e)) ?: it }
            // P-119 (Q470): a Go struct class (a pointer in Kotlin) that goes where a Go empty interface is named is the struct value, as Go code sends it; P-270: the same
            // wherever it becomes a Go `any` (`Any`, `Any?`: an element of a Go `...any` such as `slog.Info("m", attr)`, a `List<Any>` element, a `val x: Any`)
            else if (structIntoAny(e, expected)) structValue(e, expected!!)
            // the `this` of a `produce` block (`*rt.ProducerScope[T]`) where a `CoroutineScope` (its embedded `*rt.Scope`) or a channel (its `Ch`) is expected (P-30)
            else if (expected != null && TypeMapper.isProducerScope(e.type) && (TypeMapper.isCoroutineScope(expected) || TypeMapper.isChan(expected)))
                expr(e)?.let { Selector(it, if (TypeMapper.isChan(expected)) "Ch" else "Scope", pos(e)) }
            // `T?` inside a generic declaration is `rt.Opt[T]` (Q112, ADR-0021): a value, null or a `Circle?` that goes there is converted at the boundary
            else if (expected != null && TypeMapper.isOpt(expected)) toOpt(e, TypeMapper.optBase(expected))
            // the value of a `T?` that Kotlin knows is not null (the else branch of an elvis) goes where a `T` is expected
            else if (expected != null && TypeMapper.isTypeParam(expected) && !expected.isMarkedNullable() && TypeMapper.isOpt(e.type)) {
                val value = expr(e)?.let { Call(Selector(it, "Value", pos(e)), pos = pos(e)) }
                // P-583: an `S?` with `S : T` that is not null, where a `T` is expected
                if (value != null && boundedBy(TypeMapper.optBase(e.type), expected)) goType(e, expected)?.let { ifaceOf(value, it, pos(e)) } else value
            }
            // P-587: an `S?` where the `T?` is the Go type `T` itself (the element of a `MutableList<T?>`, ADR-0003), `S : T`: nil, or the value as a `T`
            else if (expected != null && TypeMapper.isOpt(e.type) && !TypeMapper.isOpt(expected) && boundedValue(e.type, expected))
                goType(e, expected)?.let { t -> expr(e)?.let { ifaceOf(Call(Selector(it, "Any", pos(e)), pos = pos(e)), t, pos(e)) } }
            // and an `Opt` that goes where an `Any?` is expected is its value or nil
            else if (expected != null && (TypeMapper.isAny(expected) || TypeMapper.isNumber(expected)) && TypeMapper.isOpt(e.type)) expr(e)?.let { Call(Selector(it, "Any", pos(e)), pos = pos(e)) }
            // `null` where a `T?` is expected inside a generic declaration: the zero value of T, which is nil for the nullable instantiations (ADR-0003)
            else if (e is IrConst && e.value == null && expected != null && TypeMapper.isTypeParam(expected)) zero(e, expected)
            else if (e is IrConst && e.value == null && expected != null && TypeMapper.isNilable(expected)) Ident("nil", pos(e))
            // the branch of an elvis (`n ?: 0`) gives the box itself where the type is already non-null: the value is read out of it (S3-09)
            else if (expected != null && !expected.isMarkedNullable() && TypeMapper.isBoxed(e.type) && TypeMapper.map(expected) == TypeMapper.boxedElem(e.type))
                expr(e)?.let { Star(it, pos(e)) }
            // a non-null `Int` / `String` / enum where `Int?` ... is expected is boxed: `rt.Ptr(v)` (S3-09)
            else if (expected != null && TypeMapper.isBoxed(expected) && !e.type.isMarkedNullable() && e.type.classFqName?.asString() != "kotlin.Nothing" && !entryWidens(e.type, expected)) box(e, expected)
            // a nullable value type (`Int?`) is a `*int` box: as an `Any` it holds the value, or nil (`x is Int` is then Kotlin's answer, Q103); the same for every Kotlin
            // type whose Go type is `any` (`Comparable<*>?`, the type Kotlin infers for a mixed `mapOf("n" to d, "s" to "x")`, P-203)
            else if (expected != null && TypeMapper.isGoAny(expected) && TypeMapper.isBoxed(e.type))
                expr(e)?.let { Call(Selector(Ident(imports.use(Templates.RT)), "AnyOrNil"), listOf(it), pos = pos(e)) }
            // P-462: a nil func in an `any` is != nil: `rt.FuncOrNil`, the nil interface for a null function value (`rt.FuncOrNil(context.CancelFunc(c))` keeps Go's type name)
            else if (expected != null && TypeMapper.isGoAny(expected) && isTypedNil(e.type)) expr(e)?.let { nilOrAny(goCalls.aliasAsAny(it, e, expected, e), e.type) }
            // P-219 (Q567): a value of a type parameter that may be a box or a typed nil pointer ([erasesOperand]: `T = Int?` is a `*int`, `T = Circle?` holding null a
            // `(*Circle)(nil)`) is Kotlin's `Any?` of it where Go has an `any` (`rt.Erase`: the value of a box, nil for any nil); a class-bounded `T` stays as it is
            else if (expected != null && TypeMapper.isGoAny(expected) && erasesOperand(e.type)) expr(e)?.let { eraseCall(it) }
            // P-222 (Q569): the same value where Go has an interface of the program (`Named?`, an open class): `rt.Widen[Named](t)`, the nil interface for any nil (not
            // the typed nil `(*Tag)(nil)` of a `T = Tag?`, which is != nil) and the value of a box (`*Label` of a value class `T = Label?`)
            else if (expected != null && typeParamToIface(e.type, expected)) goType(e, expected)?.let { t -> expr(e)?.let { ifaceOf(it, t, pos(e)) } }
            // P-208: a class of the program that implements `Iterable<Sq>` where an `Iterable<Shape>` is expected: Go's `Iterator() rt.Iterator[*Sq]` is no method of
            // `rt.Iterable[Shape]`, so the view `rt.WidenIterable` (before the nil interface below: a nil `Bag?` is a nil `Iterable` there too); the same for an interface
            // of the program that extends `Iterable` (P-209) and for a value of the stdlib `Iterable<Sq>` or `Iterable<T>` (P-210)
            else if (expected != null && userIterableWidens(e.type, expected)) expr(e)?.let { userIterableConv(it, e.type, expected, e) }
            // P-744: a `Result<Int>` where a `Result<Any?>` is expected: Go generics are invariant, so a new one (Kotlin's `Result` has no identity)
            else if (expected != null && resultWidens(e.type, expected)) expr(e)?.let { resultWiden(it, e.type, expected, e) }
            // P-764: a map of mutable lists where the map of read-only ones is expected: Kotlin's is a view of the same map, Go's a copy where nobody can tell
            else if (expected != null && mapOfLists(e.type, expected) && literalRetype(e, expected) == null) mapAsLists(e, expected)
            // P-620: any other container of an `S` where the one of a `T` is expected, `S : T` (a map, a set, an array, a class with `out`): two Go types, and a copy would be
            // seen (before the nil interface of a pointer below, whose assertion would panic). A list goes on to the list conversions
            else if (expected != null && boundedContainer(e.type, expected) && !((TypeMapper.isIterable(expected) || TypeMapper.isSliceViewOrNullable(expected)) && (isIterableTable(e.type) ||
                    TypeMapper.isSliceViewOrNullable(e.type) || TypeMapper.isMutableListOrNullable(e.type)))) { boundedProblem(e, e.type, expected); null }
            // P-781: a `Box<Sq>` that exists where a `Box<Shape>` is expected (before the nil interface of a pointer below)
            else if (expected != null && classWidens(e.type, expected)) { classProblem(e, e.type, expected); null }
            // P-784: an `Array<Sq>` that exists where an `Array<out Shape>` is expected
            else if (expected != null && arrayWidens(e.type, expected)) { arrayProblem(e, e.type, expected); null }
            // P-226 (Q575): a box (`l: Label?` of a value class that implements `Named`) where Go has an interface of the program: `rt.BoxValue[Named](l)`, the value
            // `Label` or the nil interface (before the nil interface of a pointer below, which would store the box `*Label`)
            else if (expected != null && boxToIface(e.type, expected)) goType(e, expected)?.let { t -> expr(e)?.let { boxValueOf(it, t, pos(e)) } }
            // a `*T` that is nil must become a nil interface, not an interface holding a nil pointer (that one is != nil): S3-05; a nullable collection that is a pointer
            // (`MutableList<T>?`, a set of hashed keys) is no `Iterable` itself (P-201: [iterableOf] below)
            else if (expected != null && (TypeMapper.isInterface(expected) && !isCollection(e.type) || TypeMapper.isGoAny(expected)) && e.type.isMarkedNullable() && TypeMapper.map(e.type) is GoType.Pointer)
                goType(e, expected)?.let { t -> expr(e)?.let { Call(Selector(Ident(imports.use(Templates.RT)), "IfaceOrNil"), listOf(it), targs = listOf(t), pos = pos(e)) } }
            // an untyped constant of a type Go would not default to keeps its type in an `any` (`3L` is an int64, not an int; S3-08), also in a `Number` (P-352)
            // P-495: also a constant expression (`1f / 3`, `-(1f / 3)`), which Go would give its default type (a float64); Go rounds it once, at the conversion
            else if (expected != null && (TypeMapper.isGoAny(expected) || TypeMapper.isNumber(expected)) && isGoConstant(e) && TypeMapper.fqName(e.type)?.let { it !in TypeMapper.CONST_DEFAULTS } == true)
                expr(e)?.let { v -> typedForAny(e, v) }
            // a Pair / Triple of other type arguments (`Pair<Int, Dog>` as `Pair<Any, Animal>`): Go generics are invariant, so a copy (S3-27, Q125)
            else if (expected != null && TypeMapper.isTuple(expected) && TypeMapper.isTuple(e.type) && TypeMapper.map(expected) != TypeMapper.map(e.type)) tupleWiden(e, expected)
            // P-767: the entry of a map of another value type (`Map.Entry<Int, String>` as `Map.Entry<Int, Any>`): a new one, as a tuple is
            else if (expected != null && entryWidens(e.type, expected)) {
                val maker = indexedMaker(e)
                if (maker != null) indexedLiteral(maker, expected) else expr(e)?.let { entryWiden(it, e.type, expected, e) }
            }
            // P-202: a collection literal whose Go type differs from the expected one (`mapOf("a" to 1.5)` as `Map<String, Double?>`, Kotlin infers `Map<String, Double>`):
            // the literal of the expected type, each element converted, no copy and no diagnostic
            else if (expected != null && literalRetype(e, expected) != null) literalAs(e as IrCall, literalRetype(e, expected)!!)
            // a `() -> Circle` where a `() -> Shape` is expected: Go func types are invariant, so an adapter closure (Q47, ADR-0021)
            else if (expected != null && funcWidens(e.type, expected)) funcWiden(e, expected)
            // P-511: a `Sequence<Int>` where a `Sequence<Any>` is expected: a lazy sequence that converts each element
            else if (expected != null && sequenceWidens(e.type, expected)) sequenceAdapter(e.type, expected, e, simple = fixedFunction(e)) { expr(e) }
            // P-530: a `Comparator<Animal>` where a `Comparator<in Dog>` is expected: Go generics are invariant, so an adapter ([comparatorAdapter])
            else if (expected != null && comparatorWidens(e.type, expected)) expr(e)?.let { comparatorAdapter(it, e.type, expected, e, simple = e is IrGetValue && (e.symbol.owner as? IrVariable)?.isVar != true) }
            // a `List<Circle>` where a `List<Shape>` is expected: Go slices are invariant, so a copy into the target element type (Q88, ADR-0021)
            else if (expected != null && listWidens(e.type, expected)) listWiden(e, expected)
            // P-208: a `List<T>` of a type parameter of the declaration where a `List<Shape>` is expected: the same copy when `rt.Widen` converts every `T` ([listElementProblem])
            else if (expected != null && typeParamListWidens(e.type, expected)) listWiden(e, expected)
            // a `Map<K, Double>` where a `Map<K, Double?>` is expected: the Go map types differ and a map is not copied implicitly (P-122, Q212)
            else if (expected != null && mapWidens(e.type, expected)) { mapWidenProblem(e, e.type, expected); null }
            // P-201: a `Set<Sq>` where a `Set<Shape>` is expected: the Go set types differ (`map[*Sq]struct{}`, `*rt.HashSet[Shape]`) and a set is not copied implicitly either
            else if (expected != null && setWidens(e.type, expected)) { setWidenProblem(e, e.type, expected); null }
            // P-480: a `MutableList<Int>` where a `MutableList<out Int?>` is expected (what Kotlin infers for the `T` of `same(ints, nullableInts)`): two Go types
            else if (expected != null && mutableListWidens(e.type, expected) && TypeMapper.hasUnitResult(e.type)) { unitHolderProblem(e, e.type, expected); null }
            // P-875: the class of an `object : R { .. }` has no name to write down
            else if (expected != null && mutableListWidens(e.type, expected) && gokotlin.backend.lower.WiderClassArguments.holdsObject(e.type, expected)) {
                val element = typeArgOf(expected, 0)?.let { typeText(it) }
                unsupported(e, "a MutableList of an anonymous object as ${typeText(expected)}; name the type of its elements where it is made: `mutableListOf<$element>(...)`"); null
            }
            else if (expected != null && mutableListWidens(e.type, expected)) { unsupported(e, noResults(expected) ?: "${article(typeText(e.type))} as ${typeText(expected)} (the Go element types differ; pass a read-only copy, `toList()`)"); null }
            // a list where an `Iterable<T>` value is expected: the slice wrapped in `rt.SliceIterable` (Q124, ADR-0021)
            else if (expected != null && TypeMapper.isIterable(expected) && (TypeMapper.isSliceViewOrNullable(e.type) || TypeMapper.isMutableListOrNullable(e.type))) iterableOf(e, expected)
            else if (expected != null && TypeMapper.isSliceViewOrNullable(expected) && TypeMapper.isMutableList(e.type)) listValue(e)
            // a `MutableList<T>?` (a `*[]T`, nil for null) where a `List<T>?` is expected: the slice, nil for nil (ADR-0019)
            // (the value of a branch that Kotlin knows is not null, such as `m ?: listOf(0)`, is read through the pointer)
            else if (expected != null && TypeMapper.isSliceViewOrNullable(expected) && TypeMapper.isMutableListOrNullable(e.type) && e.type.isMarkedNullable())
                expr(e)?.let { if (expected.isMarkedNullable()) Call(Selector(Ident(imports.use(Templates.RT)), "ListOrNil"), listOf(it), pos = pos(e)) else Star(it, pos(e)) }
            // P-497: a set where an `Iterable<T>` value is expected is a view of it, `rt.SetIterable(s)` (ADR-0021)
            else if (expected != null && TypeMapper.isIterable(expected) && isIterableTable(e.type)) expr(e)?.let { setIterable(it, e.type, expected, e) }
            else if (expected != null && TypeMapper.isSliceViewOrNullable(expected) && TypeMapper.isSet(e.type.makeNotNull())) { unsupported(e, "${article(typeText(e.type))} as ${typeText(expected)} (a set is a Go map, not a slice; copy it with `${if (e.type.isMarkedNullable()) "xs?" else "xs"}.toList()`)"); null }
            // P-208: any other collection of a type parameter whose Go type differs (`Set<T>` as `Set<Shape>`, `Map<String, T>` as `Map<String, Shape>`): a diagnostic, not Go that does not compile
            else if (expected != null && typeParamHole(e.type, expected)) { unsupported(e, "${article(typeText(e.type))} as ${typeText(expected)} (the Go types differ; build it with the target type)"); null }
            // a class of the user's code that implements Iterable is no slice: it is used through its class type (S3-19, ADR-0004)
            else if (expected != null && TypeMapper.isSliceView(expected) && TypeMapper.userClass(e.type) != null) { unsupported(e, "${article(typeText(e.type))} as ${typeText(expected)} (a class of the program is no list in Go; declare the place with the class or as an Iterable)"); null }
            // P-137 (Q201): a value of the alias of a named Go map type (`gin.H`) that goes where an `Any` is expected keeps its Go type
            // P-343 (Q806): a null `List<T>?` / `Map<K, V>?` / `IntArray?` (a nil slice or map) is the nil interface there ([nilCollectionToAny])
            // P-789: a `Lazy`, an `ArrayDeque` or another object of the library with functions that Go gives another result
            else if (expected != null && TypeMapper.hasUnitResult(e.type) != TypeMapper.hasUnitResult(expected) && holdsOtherFunctions(e.type, expected)) { unitHolderProblem(e, e.type, expected); null }
            // P-859: a `Lazy<Sq>` that exists where a `Lazy<Shape>` is expected (one that is made there is made as one, [gokotlin.backend.lower.WiderClassArguments])
            else if (expected != null && lazyWidens(e.type, expected)) lazyAdapter(e.type, expected, e, simple = fixedFunction(e)) { expr(e) }
            else if (expected != null && TypeMapper.isAny(expected)) expr(e)?.let { nilCollectionToAny(goCalls.aliasAsAny(it, e, expected, e), e.type, pos(e)) }
            else if (expected != null && TypeMapper.isGoAny(expected) && !TypeMapper.isTypeParam(expected)) expr(e)?.let { nilCollectionToAny(it, e.type, pos(e)) }
            else expr(e)

        /** True when [from] and [to] are one generic Go type with other functions inside, `*rt.Lazy[func()]` and `*rt.Lazy[func() struct{}]`. */
        private fun holdsOtherFunctions(from: IrType, to: IrType): Boolean {
            fun named(t: IrType) = TypeMapper.map(t).let { g -> (if (g is GoType.Pointer) g.elem else g) as? GoType.Named }?.takeIf { it.targs.isNotEmpty() }
            val (a, b) = (named(from) ?: return false) to (named(to) ?: return false)
            return a.name == b.name && a != b
        }

        private fun unitHolderProblem(at: IrElement, from: IrType, to: IrType) {
            val name = readName(at, from) ?: "x"
            val element = ProgramGenerics.argument(to, 0)?.let(::typeText)
            val way = when {
                TypeMapper.isLazy(to) -> ", `lazy { $name.value }`"
                TypeMapper.isMutableListOrNullable(to) -> ", `$name.map<$element, $element> { it }.toMutableList()`"
                TypeMapper.fqName(to) == "kotlin.collections.ArrayDeque" -> ", `ArrayDeque($name.${if (TypeMapper.hasUnitResult(to)) "map" else "map<$element, $element>"} { it })`"
                else -> ""
            }
            unsupported(at, "${asText(from, to)} (the Go types differ; make a new one where it goes$way)${unitUse(at, from, to)}")
        }

        /** The `T` of the `Comparator<T>` that a value of the type [t] is (the type itself, or a class of the program that implements it), for the `Comparator` of [comparator]. */
        private fun comparedType(t: IrType, comparator: IrClass): IrType? = typeArgOf(if (TypeMapper.isComparator(t)) t else generics.supertypeOf(t, comparator) ?: return null, 0)

        /** P-530: true when a comparator of the type [from] is used as the `Comparator` [to] of a narrower type and their Go types differ (`rt.Comparator[Animal]` and `rt.Comparator[*Dog]`). */
        private fun comparatorWidens(from: IrType, to: IrType): Boolean {
            if (!TypeMapper.isComparator(to)) return false
            val a = comparedType(from, to.classOrNull?.owner ?: return false) ?: return false
            val b = typeArgOf(to, 0) ?: return false
            val x = TypeMapper.map(a) ?: return false
            val y = TypeMapper.map(b) ?: return false
            return x != y
        }

        /**
         * P-530: the comparator [g] of the Kotlin type [from] as the `Comparator` [to]: `rt.ComparatorFunc[*Dog](func(a, b *Dog) int { return byName.Compare(a, b) })`, the values
         * converted as any argument is. A [simple] value (a variable that is not a `var`) is named in the adapter; any other is evaluated once, as the argument of the closure that
         * makes the adapter. Null stays null.
         */
        private fun comparatorAdapter(g: GoExpr, from: IrType, to: IrType, at: IrElement, simple: Boolean): GoExpr? {
            val a = comparedType(from, to.classOrNull?.owner ?: return null) ?: return null
            val b = typeArgOf(to, 0) ?: return null
            val source = goType(at, from.makeNotNull()) ?: return null
            val target = goType(at, to.makeNotNull()) ?: return null
            val elem = goType(at, b) ?: return null
            val p = pos(at)
            val nullable = from.isMarkedNullable()
            val c = if (simple && !nullable) g else Ident("c", p)
            val call = Call(Selector(c, "Compare", p), listOf("a", "b").map { convertGo(Ident(it, p), b, a, at) }, pos = p)
            val lit = FuncLit(Signature(listOf(Param("a", elem), Param("b", elem)), listOf(Param(null, GoType.Named(null, "int")))), Block(listOf(Return(listOf(call), p)), p), p)
            val adapter = Conversion(GoType.Named("rt", "ComparatorFunc", listOf(elem)), lit, p)
            imports.use(Templates.RT)
            if (c === g) return adapter
            val check = if (nullable) listOf(If(null, Binary("==", c, Ident("nil", p), p), Block(listOf(Return(listOf(Ident("nil", p)), p)), p), null, p)) else emptyList()
            return Call(FuncLit(Signature(listOf(Param("c", source)), listOf(Param(null, target))), Block(check + Return(listOf(adapter), p), p), p), listOf(g), pos = p)
        }

        /** The parameter types and the result of a type that is a Go `func`: a function type, or the `SequenceScope<T>` of a sequence, which is its `yield`, `func(T) bool` (P-505). */
        private fun funcParts(t: IrType): List<IrType>? {
            SequenceScopeLowering.scopeParts(t)?.let { return it }
            return (t as? IrSimpleType)?.takeIf { FuncTypes.isFunctionType(it) }?.arguments?.map { (it as? IrTypeProjection)?.type ?: return null }
        }

        /**
         * P-744: true when the `Result` [from] is used as the `Result` [to] whose Go type differs (`*rt.Result[int]` as `*rt.Result[any]`; also the other way, a smart cast
         * after an assignment). Not for a [to] with a type parameter that [from] does not name: a declared type that was not substituted.
         */
        private fun resultWidens(from: IrType, to: IrType): Boolean {
            if (!TypeMapper.isResult(from) || !TypeMapper.isResult(to) || mentionsTypeParam(to) && !mentionsTypeParam(from)) return false
            val a = TypeMapper.map(from.makeNotNull()) ?: return false
            val b = TypeMapper.map(to.makeNotNull()) ?: return false
            return a != b
        }

        /**
         * P-744: true when `rt.Widen` (of `rt.WidenResult`) does not convert the value of a `Result` of [a] into a [b]: a tuple, function, collection or `Result` of another
         * Go type, a `T?` of a generic declaration (an `rt.Opt`).
         */
        private fun resultValueProblem(a: IrType, b: IrType): Boolean = TypeMapper.typeArgument(a) != TypeMapper.typeArgument(b) && !TypeMapper.isNothing(a) &&
            (TypeMapper.isOpt(b) || TypeMapper.isTuple(a) && TypeMapper.isTuple(b) || funcWidens(a, b) || sequenceWidens(a, b) || comparatorWidens(a, b) || listWidens(a, b) ||
                mapWidens(a, b) || setWidens(a, b) || mutableListWidens(a, b) || collectionHole(a, b) || typeParamHole(a, b) || userIterableWidens(a, b) || resultWidens(a, b) || boundedContainer(a, b) || classWidens(a, b))

        /**
         * P-744: true, after a diagnostic at [at], when the `Result` [from] has no copy as the `Result` [to] ([resultValueProblem]). [smartCast]: the narrower type is that
         * of an assigned value, which `map` cannot help with.
         */
        private fun resultProblem(at: IrElement, from: IrType, to: IrType, smartCast: Boolean = false): Boolean {
            val a = typeArgOf(from, 0) ?: return false
            val b = typeArgOf(to, 0) ?: return false
            if (!resultValueProblem(a, b)) return false
            val help = if (smartCast) "give the new value a `val` of its own instead of assigning the variable" else partsMadeWider(from, to) ?: "write `.map<${typeText(b)}, ${typeText(a)}> { ${if (classWidens(a, b)) valueCopyText(a, b, "it") else "it"} }`"
            unsupported(at, noResults(to) ?: "${asText(from, to)} (the Go types of the values differ; $help)")
            return true
        }

        /** P-744: `rt.WidenResultList[W](g)`, the list [g] of `Result`s of the type [a] as one of `Result`s of the type [b]; null after a diagnostic. */
        private fun resultList(g: GoExpr, a: IrType, b: IrType, at: IrElement): GoExpr? {
            if (resultProblem(at, a, b)) return null
            val named = (goType(at, b.makeNotNull()) as? GoType.Pointer)?.elem as? GoType.Named ?: return null
            return Call(Selector(Ident(imports.use(Templates.RT)), "WidenResultList"), listOf(g), targs = named.targs, pos = pos(at))
        }

        /** P-744: `rt.WidenResult[W](g)`, the `Result` [g] of the Kotlin type [from] as a new one of the value type of [to]; null after a diagnostic. */
        private fun resultWiden(g: GoExpr, from: IrType, to: IrType, at: IrElement, smartCast: Boolean = false): GoExpr? {
            if (resultProblem(at, from, to, smartCast)) return null
            val named = (goType(at, to.makeNotNull()) as? GoType.Pointer)?.elem as? GoType.Named ?: return null
            return Call(Selector(Ident(imports.use(Templates.RT)), "WidenResult"), listOf(g), targs = named.targs, pos = pos(at))
        }

        /** True when the function type [from] is used as [to] and their Go `func` types differ (`func() *Circle` and `func() Shape`). */
        private fun funcWidens(from: IrType, to: IrType): Boolean {
            if (funcParts(from)?.size != funcParts(to)?.size || funcParts(from) == null || FuncTypes.isSuspendType(from) != FuncTypes.isSuspendType(to)) return false
            val a = TypeMapper.map(from) ?: return false
            val b = TypeMapper.map(to) ?: return false
            return a != b
        }

        /** P-235: true for `ByteArray` and `ByteArray?` (the Go `[]int8`, P-166). */
        private fun isByteArray(t: IrType): Boolean = t.classFqName?.asString() == "kotlin.ByteArray"

        private fun typeArgOf(t: IrType, i: Int): IrType? = ((t as? IrSimpleType)?.arguments?.getOrNull(i) as? IrTypeProjection)?.type

        /**
         * P-235 (GK-073): true when a value of the Kotlin type [t] holds a ByteArray that Go code reads as a `[]byte` where it becomes an `any` ([bytesToAny]): a `ByteArray`
         * (`ByteArray?`), `ptr(bytes)` (a `Ptr<ByteArray>`), a read-only `List<ByteArray>` or `Map<K, ByteArray>`.
         */
        private fun holdsBytes(t: IrType): Boolean = when (t.classFqName?.asString()) {
            "kotlin.ByteArray" -> true
            "kotlin.Ptr", "kotlin.collections.List" -> typeArgOf(t, 0)?.let(::isByteArray) == true
            "kotlin.collections.Map" -> typeArgOf(t, 1)?.let(::isByteArray) == true
            else -> false
        }

        /**
         * P-235 (GK-073, ADR-0009 amendment): [g], a value of the Kotlin type [from] that [holdsBytes], as the `any` (`Any`, `Any?`, a Go `...any`) that Go code reads: a
         * ByteArray is the Go `[]int8` in Kotlin code and the `[]byte` view of the same memory wherever it becomes an `any`, so `fmt` prints `[]uint8`, `encoding/json`
         * writes base64 and `database/sql` stores a BLOB. `rt.Bytes(b)` (`[]byte(s)` for `s.toByteArray()`, the Go result itself for `rt.Int8s(r)`), `rt.BytesOrNil(b)` for a
         * `ByteArray?` (the nil interface for null), `rt.BytesPtr(p)` for `ptr(b)` (the `*[]byte` at the same address: `rows.Scan` assigns the Kotlin variable),
         * `rt.BytesList(xs)` / `rt.BytesValues(m)` for a read-only list or map of ByteArrays (a copy of the list or map, the arrays shared). Null when [from] holds none.
         */
        /** The argument `x` of the call `rt.<name>(x)` [g], or null for any other expression. */
        private fun rtArg(g: GoExpr, name: String): GoExpr? = (g as? Call)?.takeIf { c ->
            c.targs.isEmpty() && c.args.size == 1 && !c.ellipsis && (c.fn as? Selector)?.let { it.sel == name && (it.x as? Ident)?.name == imports.use(Templates.RT) } == true
        }?.args?.single()

        private fun bytesToAny(g: GoExpr, from: IrType, p: SourcePos?): GoExpr? {
            if (!holdsBytes(from)) return null
            val rt = { Ident(imports.use(Templates.RT)) }
            fun call(name: String, x: GoExpr) = Call(Selector(rt(), name), listOf(x), pos = p)
            return when (from.classFqName?.asString()) {
                "kotlin.ByteArray" -> if (from.isMarkedNullable()) call("BytesOrNil", g) else goCalls.bytesOf(g, p)
                // a nullable `Ptr<ByteArray>?` is the nil interface for null, as any other nil pointer (S3-05)
                // P-419: `ptr(m.body)` of a `[]byte` field is that field's address again (`&m.Body`, not `rt.BytesPtr(rt.Int8sPtr(&m.Body))`)
                "kotlin.Ptr" -> (rtArg(g, "Int8sPtr") ?: call("BytesPtr", g)).let { if (from.isMarkedNullable()) Call(Selector(rt(), "IfaceOrNil"), listOf(it), targs = listOf(GoType.Any()), pos = p) else it }
                // P-343: a nullable list or map of them is the nil interface for null
                "kotlin.collections.List" -> call("BytesList", g).let { if (from.isMarkedNullable()) call("SliceOrNil", it) else it }
                else -> call("BytesValues", g).let { if (from.isMarkedNullable()) call("MapOrNil", it) else it }
            }
        }

        /**
         * P-343 (Q806): the rt function that puts a value of the nullable list, array, map or set type [t] whose Go type is a slice or a map (nil is null, ADR-0019) into
         * an `any`: `SliceOrNil` / `MapOrNil`, the nil interface for null. Null for any other type: a non-null collection that is a nil slice is an empty list (ADR-0019,
         * P-340) and goes into the `any` as it is; a `MutableList<T>?` or a set of hashed keys (a pointer) is `rt.IfaceOrNil`'s, a `ByteArray?` `rt.BytesOrNil`'s.
         */
        private fun nilCollectionAny(t: IrType): String? {
            if (!TypeMapper.isNullableCollection(t) && !TypeMapper.isNullableArray(t)) return null
            return when (val g = TypeMapper.map(t)) {
                is GoType.Map -> "MapOrNil"
                else -> if (TypeMapper.isSliceType(g)) "SliceOrNil" else null
            }
        }

        /**
         * P-343 (Q806): [g], a value of the Kotlin type [from], as the Go `any` it goes into (`val a: Any? = xs`, an `Any?` argument, result or element): a nullable list,
         * array, map or set ([nilCollectionAny]) is `rt.SliceOrNil(g)` / `rt.MapOrNil(g)`, the nil interface for null, where Go would store the typed nil `[]int(nil)`,
         * which is != nil (`a == null` false, `a as List<Int>` no NullPointerException). [g] for any other type.
         */
        private fun nilCollectionToAny(g: GoExpr, from: IrType, p: SourcePos?): GoExpr =
            nilCollectionAny(from)?.let { Call(Selector(Ident(imports.use(Templates.RT)), it), listOf(g), pos = p) } ?: g

        /**
         * P-854: [g], the operand [e] of an `rt.Equals` that meets an `Any?` or another value whose type is only known at run time: null of a nullable list, array, map or set is
         * the nil interface ([nilCollectionToAny]), as in an `Any?`. A nil slice would be the empty list for `rt.Equals`, which has no static type to tell the two apart.
         */
        private fun nullable(e: IrExpression, g: GoExpr): GoExpr = nilCollectionToAny(g, e.type, pos(e))

        /** [g], a Go value of the Kotlin type [from], as a value of its supertype [to] where Go would not convert it by itself (a nil pointer in an interface, a value in a box). */
        private fun convertGo(g: GoExpr, from: IrType, to: IrType, at: IrElement): GoExpr {
            val p = pos(at)
            val rtq = { name: String -> Selector(Ident(imports.use(Templates.RT)), name) }
            return when {
                // P-862: the null of a `Nothing?` (`sequenceOf(null)` as a `Sequence<Int?>`) is an `any` that is nil, not yet the nil of another Go type
                TypeMapper.isNull(from) && !TypeMapper.isNull(to) && TypeMapper.map(to).let { it != null && it != TypeMapper.map(from) } ->
                    if (g is Ident && TypeMapper.isNilable(to)) Ident("nil", p) else goType(at, to)?.let { Call(rtq("Widen"), listOf(g), targs = listOf(it), pos = p) } ?: g
                TypeMapper.isGoAny(to) && !TypeMapper.isTypeParam(to) && holdsBytes(from) -> bytesToAny(g, from, p) ?: g // P-235: the `[]byte` view
                takesStructValue(to) && sendsStructValueType(from) -> structToAnyGo(g, from, to, p) ?: g // P-270: the struct value
                TypeMapper.isBoxed(from) && TypeMapper.isGoAny(to) -> Call(rtq("AnyOrNil"), listOf(g), pos = p)
                TypeMapper.isGoAny(to) && isTypedNil(from) -> nilOrAny(g, from) // P-462, P-512
                TypeMapper.isGoAny(to) && !TypeMapper.isTypeParam(to) && nilCollectionAny(from) != null -> nilCollectionToAny(g, from, p) // P-343: nil for null
                TypeMapper.isGoAny(to) && erasesOperand(from) -> eraseCall(g) // P-219: a `T` that may be a box or a typed nil, as Kotlin's `Any?`
                typeParamToIface(from, to) -> TypeMapper.map(to)?.let { ifaceOf(g, it, p) } ?: g // P-222: the same as an interface of the program
                TypeMapper.isBoxed(to) && !from.isMarkedNullable() && !TypeMapper.isBoxed(from) && !entryWidens(from, to) -> Call(rtq("Ptr"), listOf(g), targs = listOfNotNull(TypeMapper.map(from)), pos = p)
                // a list (a `MutableList` is the slice it points to) as a list or an `Iterable` whose Go type differs: `rt.WidenList`, `rt.PtrList`, `rt.SliceIterable` (P-194, P-201;
                // before the nil interface of a nullable pointer: a `MutableList?` is a `*[]T`, but no `Iterable`)
                (TypeMapper.isSliceViewOrNullable(from) || TypeMapper.isMutableListOrNullable(from)) && (TypeMapper.isSliceViewOrNullable(to) || TypeMapper.isIterable(to)) &&
                    TypeMapper.map(from).let { it != null && it != TypeMapper.map(to) } -> listConv(g, from, to, at) ?: g
                TypeMapper.isIterable(to) && isIterableTable(from) -> setIterable(g, from, to, at) ?: g // P-497
                // P-208: a class of the program that implements `Iterable<Sq>` as an `Iterable<Shape>`: the view `rt.WidenIterable` (nil for nil, before the nil interface)
                userIterableWidens(from, to) -> userIterableConv(g, from, to, at) ?: g
                comparatorWidens(from, to) -> comparatorAdapter(g, from, to, at, simple = false) ?: g // P-530
                mapOfLists(from, to) -> { mapOfListsProblem(at, from, to); g } // P-764
                boundedContainer(from, to) -> { boundedProblem(at, from, to); g } // P-620
                classWidens(from, to) -> { classProblem(at, from, to); g } // P-781
                arrayWidens(from, to) -> { arrayProblem(at, from, to); g } // P-784
                boxToIface(from, to) -> TypeMapper.map(to)?.let { boxValueOf(g, it, p) } ?: g // P-226: the value of the box, not the box
                (TypeMapper.isInterface(to) && !isCollection(from) || TypeMapper.isGoAny(to)) && from.isMarkedNullable() && TypeMapper.map(from) is GoType.Pointer ->
                    Call(rtq("IfaceOrNil"), listOf(g), targs = listOfNotNull(TypeMapper.map(to)), pos = p)
                // P-194: a map of another Go map type is not copied implicitly, as for a single map value (P-122); P-201: a set neither
                mapWidens(from, to) -> { mapWidenProblem(at, from, to); g }
                setWidens(from, to) -> { setWidenProblem(at, from, to); g }
                // P-192: a function whose result is a tuple of other type arguments (`() -> Pair<Sq, Int>` as `() -> Pair<Shape, Int>`); null after a diagnostic
                TypeMapper.isTuple(from) && TypeMapper.isTuple(to) && TypeMapper.map(from) != TypeMapper.map(to) -> tupleConv(g, from, to, at) ?: g
                resultWidens(from, to) -> resultWiden(g, from, to, at) ?: g // P-744
                entryWidens(from, to) -> entryWiden(g, from, to, at) ?: g // P-767
                // P-201: a function whose result is a function of another Go func type (`() -> () -> MutableList<Int>` as `() -> () -> List<Int>`): its own adapter
                // P-662: the parameter of an adapter holds one function: the adapter of a `func() struct{}` may name it
                funcWidens(from, to) -> funcAdapter(from, to, at, simple = g is Ident && (TypeMapper.givesUnitValue(from) || TypeMapper.givesUnitValue(to))) { g } ?: g
                lazyWidens(from, to) -> lazyAdapter(from, to, at, simple = false) { g } ?: g // P-859
                sequenceWidens(from, to) -> sequenceAdapter(from, to, at, simple = false) { g } ?: g // P-511
                // P-201: any other collection whose Go type differs has no conversion here: a diagnostic, not Go that does not compile
                collectionHole(from, to) || typeParamHole(from, to) -> { unsupported(at, "${asText(from, to)} in a function type (the Go types differ; convert it in a lambda)"); g }
                else -> g
            }
        }

        /**
         * P-201: [g], a list of the Kotlin type [from] (a `MutableList` is the slice it points to, nil for nil: ADR-0004, ADR-0019), as the list or `Iterable` type [to] whose
         * Go type differs: the slice itself, `rt.PtrList` of values that go into boxes, `rt.WidenList` of a wider element type (Q88), and for an `Iterable` that slice in
         * `rt.SliceIterable` (`rt.IterableOrNil` for a nullable list, Q124); a `MutableList` as an `Iterable` is the view of the list ([listView], P-215). Elements that `rt.WidenList` cannot convert are reported ([listElementProblem]). The same
         * conversions as a single value has ([listWiden], [iterableOf]), over a Go value; the adapters of function types use them. Null after a diagnostic.
         */
        private fun listConv(g: GoExpr, from: IrType, to: IrType, at: IrElement): GoExpr? {
            val p = pos(at)
            val rt = { Ident(imports.use(Templates.RT)) }
            // P-215: a `MutableList` (the `*[]T` a function returns or takes, never a private slice) as an `Iterable` is the view of the list, not its slice of now
            if (TypeMapper.isIterable(to) && TypeMapper.isMutableListOrNullable(from)) {
                val a = listElem(from) ?: return null
                val b = listElem(to) ?: return null
                // a type parameter of a library function is no Go type of this code (as for a list below)
                if (mentionsTypeParam(b) && TypeMapper.map(a) != TypeMapper.map(b)) {
                    unsupported(at, "${asText(from, to)} in a function type (the Go element types differ; convert it in a lambda)"); return null
                }
                return listView(g, from, to, at)
            }
            val slice = when {
                TypeMapper.isMutableList(from) -> Star(g, p)
                TypeMapper.isMutableListOrNullable(from) -> Call(Selector(rt(), "ListOrNil"), listOf(g), pos = p)
                else -> g
            }
            val a = listElem(from) ?: return null
            val b = listElem(to) ?: return null
            val gb = goType(at, b) ?: return null
            val elements = when {
                TypeMapper.map(a) == gb -> slice
                // a type parameter of a library function is no Go type of this code; one of the declaration ([a]) is converted when rt.Widen can (P-208, [listElementProblem])
                mentionsTypeParam(b) -> { unsupported(at, "${asText(from, to)} in a function type (the Go element types differ; convert it in a lambda)"); return null }
                valueToPtrList(from, to) -> Call(Selector(rt(), "PtrList"), listOf(slice), pos = p)
                resultWidens(a, b) -> resultList(slice, a, b, at) ?: return null // P-744
                listElementProblem(at, from, to) -> return null
                else -> Call(Selector(rt(), widenListFn(a, b)), listOf(slice), targs = listOf(gb), pos = p)
            }
            if (!TypeMapper.isIterable(to)) return elements
            return if (from.isMarkedNullable()) Call(Selector(rt(), "IterableOrNil"), listOf(elements), pos = p)
            else Call(Selector(rt(), "SliceIterable"), listOf(elements), targs = listOf(gb), pos = p)
        }

        /** A collection type (nullable or not): a list, `MutableList`, `Iterable`, map or set (P-201). */
        private fun isCollection(t: IrType): Boolean = t.makeNotNull().let { n ->
            TypeMapper.isSliceView(n) || TypeMapper.isMutableList(n) || TypeMapper.isMap(n) || TypeMapper.isSet(n) || TypeMapper.isIterable(n)
        }

        /**
         * P-201: true when the collection [from] goes where the Go type of [to] differs and is no `any` (which takes every collection as it is): no conversion of the
         * caller applies, so Go would reject the value (an adapter of a function type) or `rt.Widen` would panic on it (an element of a list). A type parameter is left alone.
         */
        private fun collectionHole(from: IrType, to: IrType): Boolean {
            if (!isCollection(from) || TypeMapper.isGoAny(to) || mentionsTypeParam(from) || mentionsTypeParam(to) || entriesOf(from, to)) return false
            val a = TypeMapper.map(from) ?: return false
            val b = TypeMapper.map(to) ?: return false
            return a != b
        }

        /**
         * P-767: true when the `Map.Entry` [from] is used as the `Map.Entry` [to] of another key or value type (`rt.Entry[int, string]` and `rt.Entry[int, any]`);
         * P-778: also where one of them is nullable, a `*rt.Entry`. P-812: the same for an `IndexedValue`, the other struct value of `rt`.
         */
        private fun entryWidens(from: IrType, to: IrType): Boolean {
            val (f, t) = from.makeNotNull() to to.makeNotNull()
            if (!(TypeMapper.isEntry(f) && TypeMapper.isEntry(t)) && !(TypeMapper.isIndexedValue(f) && TypeMapper.isIndexedValue(t))) return false
            val a = TypeMapper.map(f) ?: return false
            return a != (TypeMapper.map(t) ?: return false)
        }

        /** P-767: true when `rt.Widen` does not convert the key or the value of the entry [from] into that of the entry [to]. */
        private fun entryWidenProblem(from: IrType, to: IrType): Boolean = (0 until if (TypeMapper.isEntry(from)) 2 else 1).any { i ->
            val a = typeArgOf(from, i) ?: return true
            val b = typeArgOf(to, i) ?: return true
            TypeMapper.map(a) != TypeMapper.map(b) && elementWidenProblem(a, b)
        }

        /** P-767: `rt.Widen[rt.Entry[int, any]](g)`, the entry [g] of the type [from] as one of the type [to] (`rt.Widen[*rt.Entry[int, any]](g)` of a nullable one: nil for null, P-778); null after a diagnostic. */
        private fun entryWiden(g: GoExpr, from: IrType, to: IrType, at: IrElement): GoExpr? {
            if (entryWidenProblem(from, to)) {
                unsupported(at, "${asText(from, to)} (the Go types differ; ${if (TypeMapper.isEntry(from)) "build the map with the target type" else "build it with the target type, `IndexedValue<${typeText(typeArgOf(to, 0) ?: to)}>(w.index, w.value)`"})")
                return null
            }
            return Call(Selector(Ident(imports.use(Templates.RT)), "Widen"), listOf(g), targs = listOf(goType(at, to) ?: return null), pos = pos(at))
        }

        /** P-812: the call `IndexedValue(i, x)`, null for any other expression. */
        private fun indexedMaker(e: IrExpression): IrConstructorCall? = (e as? IrConstructorCall)?.takeIf { TypeMapper.isIndexedValue(it.type) && it.arguments.none { a -> a == null } }

        /**
         * P-812: `IndexedValue(i, x)` made as the literal of the wider type [expected] (`rt.IndexedValue[Shape]{Index: i, Value: x}`; Kotlin infers the type of `x`), as a `Pair` is
         * ([tupleLiteral]); its box where [expected] is nullable. Null after a diagnostic.
         */
        private fun indexedLiteral(c: IrConstructorCall, expected: IrType): GoExpr? {
            val target = goType(c, expected.makeNotNull()) ?: return null
            val value = typeArgOf(expected, 0) ?: return null
            val p = pos(c)
            val literal = CompositeLit(target, listOf(KeyValue(Ident("Index", p), expr(c.arguments[0]!!) ?: return null, p, field = true), KeyValue(Ident("Value", p), exprAs(c.arguments[1]!!, value) ?: return null, p, field = true)), p)
            return if (expected.isMarkedNullable()) Call(Selector(Ident(imports.use(Templates.RT)), "Ptr"), listOf(literal), pos = p) else literal
        }

        /** P-767: true for the entries of a map used as a list of the same entries, or a list of entries as a `Collection` of them: Go assigns one to the other, `rt.Widen` converts it. */
        private fun entriesOf(from: IrType, to: IrType): Boolean {
            val a = TypeMapper.map(from)
            val b = TypeMapper.map(to)
            return TypeMapper.isSliceType(a) && TypeMapper.isSliceType(b) && TypeMapper.isEntrySetType(a) != TypeMapper.isEntrySetType(b) &&
                TypeMapper.map(listElem(from) ?: return false) == TypeMapper.map(listElem(to) ?: return false)
        }

        /**
         * P-208: true when the collection [from], whose type mentions a type parameter of the declaration (a Go type parameter), goes where the Go type of [to], which
         * mentions none, differs (`Set<T>` as `Set<Shape>`, `Iterable<T>` as `Iterable<Shape>`) and no conversion of the caller applies; [collectionHole] leaves type
         * parameters alone, as [to] may name one of a library function there.
         */
        private fun typeParamHole(from: IrType, to: IrType): Boolean {
            if (!isCollection(from) || TypeMapper.isGoAny(to) || !mentionsTypeParam(from) || mentionsTypeParam(to)) return false
            val a = TypeMapper.map(from) ?: return false
            val b = TypeMapper.map(to) ?: return false
            return a != b
        }

        /**
         * P-208: true when `rt.Widen` converts every value of the type parameter [a] into the element type [b], which mentions no type parameter: [b] is an interface or open
         * class of the program (the argument of [a] is a subtype of it, a pointer or an interface value that passes the assertion), or `Any` when no argument of [a] can be a
         * box (its bounds are not nullable: a `*int` would stay a box in the `any`, Q103). `T?` (an `rt.Opt[T]`, Q112) and anything else is not.
         */
        private fun typeParamWidens(a: IrType, b: IrType): Boolean {
            val tp = TypeMapper.typeParameter(a) ?: return false
            if (a.isMarkedNullable() || mentionsTypeParam(b)) return false
            val nb = b.makeNotNull()
            if (TypeMapper.userClass(nb)?.let { it.kind == ClassKind.INTERFACE || TypeMapper.isOpenClass(it) } == true && !TypeMapper.isErased(nb)) return true
            return TypeMapper.isGoAny(b) && nonNullBounds(tp, HashSet())
        }

        /** True when no argument of [tp] can be null: every bound is a type that is not nullable (a bound that is a type parameter has the same rule). */
        private fun nonNullBounds(tp: IrTypeParameter, seen: MutableSet<IrTypeParameter>): Boolean {
            if (!seen.add(tp)) return true // `T : U, U : T` does not happen in valid Kotlin; a cycle adds no nullable bound
            return tp.superTypes.all { b -> !b.isMarkedNullable() && (TypeMapper.typeParameter(b)?.let { nonNullBounds(it, seen) } ?: true) }
        }

        /**
         * P-208: the element type of the `Iterable` that [from] implements when it is a class or interface of the program (`Bag : Iterable<Sq>` -> `Sq`, `Box<Sq>` of
         * `Box<T> : Iterable<T>` -> `Sq`, also through a superclass), or of [from] itself when it is the stdlib `Iterable` (P-210), used where the `Iterable` [to] is
         * expected; the same for an `Iterator` [to] (P-213: `ListIt<Sq> : Iterator<Sq>`, a stdlib `Iterator<Sq>`); null for anything else (a list or set, which
         * [listConv] / [iterableOf] convert or report, a star projection).
         */
        private fun userIterableElem(from: IrType, to: IrType): IrType? {
            val iterator = TypeMapper.isIterator(to)
            if (!TypeMapper.isIterable(to) && !iterator) return null
            // P-210: a value of the stdlib `Iterable<Sq>` itself (an `rt.Iterable[*Sq]`, whatever is behind it) is viewed the same way; P-213: an `Iterator<Sq>` as well
            if (if (iterator) TypeMapper.isIterator(from) else TypeMapper.isIterable(from)) return viewElem(from)
            if (isCollection(from) || TypeMapper.userClass(from.makeNotNull()) == null) return null
            val iterable = to.classOrNull?.takeIf { it.isBound }?.owner ?: return null
            val sup = generics.supertypeOf(from.makeNotNull(), iterable) as? IrSimpleType ?: return null
            return (sup.arguments.singleOrNull() as? IrTypeProjection)?.type
        }

        /** The element type of the stdlib `Iterable` or `Iterator` [t] (P-213), null for a star projection or any other type. */
        private fun viewElem(t: IrType): IrType? =
            if (TypeMapper.isIterator(t)) ((t as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type else listElem(t)

        /**
         * P-208: true when [from], a class or interface of the program that implements `Iterable<Sq>` or a stdlib `Iterable<Sq>` / `Iterable<T>` (P-210), goes where an
         * `Iterable<Shape>` is expected and the Go element types differ: Go's `Iterator() rt.Iterator[*Sq]` is no method of `rt.Iterable[Shape]`, so the value is wrapped
         * ([userIterableConv]). P-213: the same for an `Iterator<Sq>` where an `Iterator<Shape>` is expected (`Next() *Sq` is no `Next() Shape`).
         */
        private fun userIterableWidens(from: IrType, to: IrType): Boolean {
            val a = userIterableElem(from, to) ?: return false
            val b = viewElem(to) ?: return false
            if (mentionsTypeParam(b) && !boundedValue(a, b)) return false // P-620: the view of an `Iterable<S>` as an `Iterable<T>`
            // P-724: the elements of an `Iterator<Nothing>` are `struct{}` in Go ([TypeMapper.typeArgument]); none is ever read
            val ga = (if (TypeMapper.isNothing(a)) TypeMapper.typeArgument(a) else TypeMapper.map(a)) ?: return false
            val gb = TypeMapper.map(b) ?: return false
            return ga != gb
        }

        /**
         * P-208: [g], a value of the class or interface [from] of the program that implements `Iterable<Sq>` (or of the stdlib `Iterable<Sq>`, P-210), as the `Iterable<Shape>` [to] ([userIterableWidens]):
         * `rt.WidenIterable[Shape, *Sq](g)`, a view that asks [g] for a new iterator each time and widens each element as it is read (`rt.Widen`), nil for nil; equals,
         * hashCode and toString stay the class's. P-213: an `Iterator<Sq>` as an `Iterator<Shape>` is `rt.WidenIterator[Shape, *Sq](g)`, a view that reads [g] (its
         * state is [g]'s) and widens each `next()`. Elements that `rt.Widen` cannot convert ([elementWidenProblem]) are reported. Null after a diagnostic.
         */
        private fun userIterableConv(g: GoExpr, from: IrType, to: IrType, at: IrElement): GoExpr? {
            val a = userIterableElem(from, to) ?: return null
            val b = viewElem(to) ?: return null
            val kind = if (TypeMapper.isIterator(to)) "Iterator" else "Iterable"
            // an interface of the program that extends `Iterable<Sq>` embeds `rt.Iterable[*Sq]` (P-209): its value is wrapped as a class's is
            if (elementWidenProblem(a, b)) {
                val what = if (TypeMapper.isIterable(from) || TypeMapper.isIterator(from)) article(typeText(from, to)) else "${article(typeText(from, to))} (an $kind<${typeText(a)}>)"
                unsupported(at, "$what as ${typeText(to, from)}: rt.Widen$kind cannot convert each ${typeText(a, b)} to ${typeText(b, a)} (build the elements with the target type, `map { }`)")
                return null
            }
            val ga = (if (TypeMapper.isNothing(a)) TypeMapper.typeArgument(a) else goType(at, a)) ?: return null
            val gb = goType(at, b) ?: return null
            return Call(Selector(Ident(imports.use(Templates.RT)), "Widen$kind"), listOf(g), targs = listOf(gb, ga), pos = pos(at))
        }

        /** True when the set [from] is used as a set type [to] whose Go type differs (`map[*Sq]struct{}` as `*rt.HashSet[Shape]`, P-201). */
        private fun setWidens(from: IrType, to: IrType): Boolean {
            if (!TypeMapper.isSet(from.makeNotNull()) || !TypeMapper.isSet(to.makeNotNull()) || mentionsTypeParam(from) || mentionsTypeParam(to)) return false
            val a = TypeMapper.map(from) ?: return false
            val b = TypeMapper.map(to) ?: return false
            return a != b
        }

        /** The diagnostic of a set [from] used as the set type [to] whose Go type differs ([setWidens]): a set is not copied implicitly, as a map is not (P-122, P-201). */
        private fun setWidenProblem(at: IrElement, from: IrType, to: IrType) {
            val elem = { t: IrType -> ((t as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type?.let(::typeText) ?: "*" }
            val (a, b) = typeArgOf(from, 0) to typeArgOf(to, 0)
            val copy = partsMadeWider(from, to) ?: "copy it with `map<${elem(from)}, ${elem(to)}> { ${if (a != null && b != null && classWidens(a, b)) valueCopyText(a, b, "it") else "it"} }.toSet()`" // P-781
            unsupported(at, "${asText(from, to)} (the Go set types differ; $copy)")
        }

        private fun article(s: String, quote: String = "") = (if (s.firstOrNull()?.lowercaseChar()?.let { it in "aeiou" } == true) "an " else "a ") + quote + s + quote

        /** [t] as a diagnostic names it ([TypeMapper.typeText], P-201). */
        private fun typeText(t: IrType): String = TypeMapper.typeText(t)

        /**
         * `an Array<Sq> as Array<out Shape>`, what a value of the type [from] cannot be. The `() -> Unit` of a declaration with `() -> T` ([TypeMapper.unitResult]) is another Go type than any other
         * one: `an Array<() -> T> with T = Unit as Array<() -> Unit>`, so that a message never has the same type on both sides.
         */
        private fun asText(from: IrType, to: IrType): String = "${article(typeText(from, to))} as ${typeText(to, from)}"

        /** [t] in a message that also names [other]. */
        private fun typeText(t: IrType, other: IrType): String = if (TypeMapper.hasUnitResult(t) && !TypeMapper.hasUnitResult(other)) "${TypeMapper.typeText(t, unit = "T")} with T = Unit" else typeText(t)

        /**
         * The function [e] as the function type [expected], whose Go type differs: the adapter closure `func() Shape { return f() }` that converts the arguments (a
         * contravariant parameter) and the result (covariant) at the boundary. A function that is not a variable of one value ([fixedFunction]) is evaluated once, as the
         * argument of the closure that returns the adapter. (Q47, ADR-0021)
         */
        private fun funcWiden(e: IrExpression, expected: IrType): GoExpr? =
            unitLambda(e, expected) ?: funcAdapter(e.type, expected, e, simple = fixedFunction(e) || TypeMapper.givesUnitValue(expected) && fixedReference(e)) { expr(e) }

        /**
         * P-662: the lambda [e] without a value (`{ println() }`) where a `() -> T` with `T = Unit` is expected: a func literal with the result `struct{}`. Null for anything else, and for a
         * lambda with a parameter of another Go type, which gets the adapter.
         */
        private fun unitLambda(e: IrExpression, expected: IrType): GoExpr? {
            if (!TypeMapper.givesUnitValue(expected)) return null
            // `::f` that is adapted arrives as a block with the adapter ([adaptedReference])
            val f = (e as? IrFunctionExpression)?.function
                ?: (e as? IrBlock)?.takeIf { it.origin == IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE }?.statements?.firstOrNull() as? IrSimpleFunction ?: return null
            if (!TypeMapper.isNoResult(f.returnType)) return null
            val own = TypeMapper.map(e.type.makeNotNull()) as? GoType.Func ?: return null
            if (own.sig.params != (TypeMapper.map(expected.makeNotNull()) as? GoType.Func)?.sig?.params) return null
            unitResults += f
            return expr(e)
        }

        /** P-662: true for a function reference that an adapter may name: `f` of `::f`, `b.M` of `b::m` whose receiver a later read gives again. */
        private fun fixedReference(e: IrExpression): Boolean = e is IrFunctionReference && stableBoundReceiver(e) &&
            e.symbol.owner.parameters.withIndex().all { (i, p) -> p.kind == IrParameterKind.DispatchReceiver || e.arguments[i] == null }

        /** P-662: the expression whose Go value is wanted as it is, a `func() struct{}` where Kotlin has a `() -> Unit` ([withUnits]). */
        private var unitsKept: IrExpression? = null

        private inline fun <T> withUnits(e: IrExpression, value: () -> T): T {
            val saved = unitsKept
            unitsKept = e
            try { return value() } finally { unitsKept = saved }
        }

        /**
         * P-662: the type of the Go value of [e] where it is not the one of [e]'s Kotlin type: the declaration behind [e] has a function type with a type parameter as its result that is `Unit`
         * here, so Go has a `func() struct{}` where Kotlin has a `() -> Unit` (`b.f` of a `class Box<T>(val f: () -> T)`, the result of a `fun <T> make(x: T): () -> T`, `::id` of a
         * `fun <T> id(x: T): T`). Null for everything else.
         */
        private fun unitSide(e: IrExpression): IrType? {
            val side: IrType = when (e) {
                is IrCall -> {
                    val callee = e.symbol.owner
                    if (goCalls.handles(callee) || Builtins.intrinsic(callee) != null) return null
                    val d = genericDeclaration(callee)
                    if (!TypeMapper.hasFunctionOfTypeParam(d.returnType) && !TypeMapper.hasUnitResult(d.returnType)) return null
                    TypeMapper.instantiate(d.returnType, substitution(e, d))
                }
                is IrGetField -> {
                    val field = e.symbol.owner
                    if (!TypeMapper.hasFunctionOfTypeParam(field.type) && !TypeMapper.hasUnitResult(field.type)) return null
                    val owner = field.parent as? IrClass ?: return null
                    val receiver = e.receiver?.type?.let { generics.supertypeOf(it, owner) } as? IrSimpleType ?: return null
                    TypeMapper.instantiate(field.type, owner.typeParameters.withIndex().mapNotNull { (i, tp) -> typeArgOf(receiver, i)?.let { tp.symbol to it } }.toMap())
                }
                is IrFunctionReference -> referenceSide(e) ?: return null
                // P-696: a parameter of an override whose function type has the result of [UnitMembers]
                is IrGetValue -> (e.symbol.owner as? IrValueParameter)?.type?.takeIf(TypeMapper::hasUnitResult) ?: return null
                else -> return null
            }
            return side.takeIf { it != e.type && TypeMapper.map(it).let { g -> g != null && g != TypeMapper.map(e.type) } }
        }

        /** The function type of the function that [e] refers to, by its declaration: `(T) -> T` of `::id`, the parameters that [e] binds left out. Null when no type parameter is `Unit`. */
        private fun referenceSide(e: IrFunctionReference): IrType? {
            val target = genericDeclaration(e.symbol.owner as? IrSimpleFunction ?: return null)
            if (goCalls.handles(target) || Builtins.intrinsic(target) != null) return null
            // P-696: `c::exec` of a member of [UnitMembers]
            if (target in unitResults) return funcParts(e.type)?.let { (e.type as IrSimpleType).classOrNull?.typeWith(it.dropLast(1) + TypeMapper.unitResult) }
            val subst = referenceSubstitution(e, target)
            if (subst.values.none(TypeMapper::isNoResult)) return null
            val own = funcParts(e.type) ?: return null
            val declared = target.parameters.filterIndexed { i, _ -> e.arguments[i] == null }.map { p -> p.type.takeIf { p.kind != IrParameterKind.DispatchReceiver } }
            if (declared.size + 1 != own.size) return null
            val type = (e.type as IrSimpleType).classOrNull?.typeWith(declared.mapIndexed { i, t -> t ?: own[i] } + target.returnType) ?: return null
            return TypeMapper.instantiate(type, subst).takeIf { TypeMapper.hasUnitResult(it) }
        }

        /** The declaration of the member [f] that a class inherits, whose types mention the type parameters of its class; any other function is itself. */
        private fun genericDeclaration(f: IrSimpleFunction): IrSimpleFunction {
            var d = f
            while (d.isFakeOverride) d = d.overriddenSymbols.firstOrNull { classes.isMember(it.owner) }?.owner ?: return f
            return d
        }

        /** P-662: the Go value [g] of [e], a `func() struct{}`, as the `func()` that a `() -> Unit` is ([unitSide]). */
        private fun unitRead(e: IrExpression, g: GoExpr): GoExpr {
            if (e === unitsKept) return g
            val side = unitSide(e) ?: return g
            if (!funcWidens(side, e.type)) return convertGo(g, side, e.type, e)
            return funcAdapter(side, e.type, e, simple = gokotlin.backend.lower.isStableField(e) || fixedReference(e) || (e as? IrGetValue)?.symbol?.owner is IrValueParameter) { g } ?: g
        }

        /**
         * P-508: true for the read of a `val` or a parameter whose function is not null: an adapter may name it, as it holds the same function whenever the adapter runs. A `var`
         * may hold another one by then (Go's closure would see it), and Kotlin converts the function of now.
         */
        private fun fixedFunction(e: IrExpression): Boolean = e is IrGetValue && !e.type.isMarkedNullable() && (e.symbol.owner as? IrVariable)?.isVar != true

        /**
         * The adapter of [funcWiden] for the Go value that [value] makes, a function of the Kotlin type [fromType] used as [toType]. A [simple] value ([fixedFunction])
         * is called in the adapter itself; any other is evaluated once, as the argument of the closure that returns the adapter (a component of a tuple, P-192).
         */
        private fun funcAdapter(fromType: IrType, toType: IrType, at: IrElement, simple: Boolean, value: () -> GoExpr?): GoExpr? {
            val from = funcParts(fromType)!!
            val to = funcParts(toType)!!
            val sig = (goType(at, toType.makeNotNull()) as? GoType.Func)?.sig ?: return null
            val src = (goType(at, fromType.makeNotNull()) as? GoType.Func) ?: return null
            val x = value() ?: return null
            val p = pos(at)
            val names = (0 until from.size - 1).map { "p$it" }
            // a function that is called `p1` itself would be hidden by the parameter of the adapter
            val named = simple && (x as? Ident)?.name !in names
            val f: GoExpr = if (named) x else Ident("f", p)
            // P-135 (Q256): a `suspend` function value is the Go func with the context first; the adapter forwards its own
            val suspending = FuncTypes.isSuspendType(fromType)
            val ctxArg = if (suspending) listOf<GoExpr>(Ident(GoNameRules.CTX, p)) else emptyList()
            val call = Call(f, ctxArg + names.mapIndexed { i, n -> convertGo(Ident(n, p), to[i], from[i], at) }, pos = p)
            // P-849: a `(String) -> Int` seen as `(Nothing) -> Int`: no value to call it with
            val uncalled = (0 until from.size - 1).any { TypeMapper.isNothing(to[it]) && !TypeMapper.isNothing(from[it]) }
            // a `() -> Unit` seen as `() -> Any`: the call is a statement (it has no Go result), then the value is `Unit` (Q258, ADR-0003)
            val stmts: List<GoStmt> = if (uncalled) listOf(unreachable(p)) else if (TypeMapper.isNoResult(to.last())) listOf(ExprStmt(call, p))
                else if (TypeMapper.isNothing(from.last())) listOf(ExprStmt(call, p), unreachable(p))
                else if (TypeMapper.isUnit(from.last())) listOf(ExprStmt(call, p), Return(listOf(convertGo(CompositeLit(GoType.Struct(), emptyList(), p), to.last(), to.last(), at)), p))
                else listOf(Return(listOf(convertGo(call, from.last(), to.last(), at)), p))
            val lit = FuncLit(Signature(sig.params.mapIndexed { i, prm -> if (suspending && i == 0) Param(GoNameRules.CTX, prm.type) else Param(names[if (suspending) i - 1 else i], prm.type) }, sig.results), Block(stmts, p), p)
            if (named) return lit
            val body = if (fromType.isMarkedNullable()) listOf(If(null, Binary("==", f, Ident("nil", p), p), Block(listOf(Return(listOf(Ident("nil", p)), p)), p), null, p), Return(listOf(lit), p))
            else listOf(Return(listOf(lit), p))
            return Call(FuncLit(Signature(listOf(Param("f", src)), listOf(Param(null, sig.let { GoType.Func(it) }))), Block(body, p), p), listOf(x), pos = p)
        }

        /** P-511: true for two `Sequence` types (nullable or not) whose Go types `iter.Seq[..]` differ. */
        private fun sequenceWidens(from: IrType, to: IrType): Boolean {
            if (!TypeMapper.isSequence(from) || !TypeMapper.isSequence(to)) return false
            val a = TypeMapper.map(from.makeNotNull()) ?: return false
            val b = TypeMapper.map(to.makeNotNull()) ?: return false
            return a != b
        }

        /**
         * P-511 (ADR-0023, amendments): the sequence that [value] makes, a `Sequence` of the Kotlin type [fromType] used as [toType]: a new lazy sequence that converts
         * each element as it passes, `func(yield func(any) bool) { s(func(x int) bool { return yield(x) }) }`; nothing is read before it is iterated, and a consumer
         * that stops early stops the source. A [simple] source ([fixedFunction]) is named in it; any other is evaluated once, where the value is used, as the argument
         * of the function that returns the adapter. Null stays null.
         */
        private fun sequenceAdapter(fromType: IrType, toType: IrType, at: IrElement, simple: Boolean, value: () -> GoExpr?): GoExpr? {
            val a = typeArgOf(fromType, 0) ?: return null
            val b = typeArgOf(toType, 0) ?: return null
            val src = goType(at, fromType.makeNotNull()) ?: return null
            val dst = goType(at, toType.makeNotNull()) ?: return null
            val from = goType(at, a) ?: return null
            val to = goType(at, b) ?: return null
            val x = value() ?: return null
            val p = pos(at)
            val named = simple && (x as? Ident)?.name != "yield"
            val s: GoExpr = if (named) x else Ident("s", p)
            val bool = listOf(Param(null, GoType.Named(null, "bool")))
            // P-849: a sequence of `Nothing` has no element to give, but what is in front of it still runs
            val next = if (TypeMapper.isNothing(a)) unreachable(p) else Return(listOf(Call(Ident("yield", p), listOf(convertGo(Ident("x", p), a, b, at)), pos = p)), p)
            val each = FuncLit(Signature(listOf(Param("x", from)), bool), Block(listOf(next), p), p)
            val lit = FuncLit(Signature(listOf(Param("yield", GoType.Func(Signature(listOf(Param(null, to)), bool)))), emptyList()), Block(listOf(ExprStmt(Call(s, listOf(each), pos = p), p)), p), p)
            if (named) return lit
            val body = if (fromType.isMarkedNullable()) listOf(If(null, Binary("==", s, Ident("nil", p), p), Block(listOf(Return(listOf(Ident("nil", p)), p)), p), null, p), Return(listOf(lit), p))
            else listOf(Return(listOf(lit), p))
            return Call(FuncLit(Signature(listOf(Param("s", src)), listOf(Param(null, dst))), Block(body, p), p), listOf(x), pos = p)
        }

        /** P-859: true for two `Lazy` types (nullable or not) whose Go types `*rt.Lazy[..]` differ. */
        private fun lazyWidens(from: IrType, to: IrType): Boolean {
            if (!TypeMapper.isLazy(from.makeNotNull()) || !TypeMapper.isLazy(to.makeNotNull())) return false
            val a = TypeMapper.map(from.makeNotNull()) ?: return false
            val b = TypeMapper.map(to.makeNotNull()) ?: return false
            return a != b
        }

        /**
         * P-859: the `Lazy` that [value] makes, of the Kotlin type [fromType], as a [toType]: `rt.NewLazyView(l, func() Shape { return l.Get() })`, whose state and text are those of `l` (P-874). The value is computed once, by [value] itself,
         * at the first read of either. A [simple] source is named in it, any other is the argument of the function that returns the new one; null stays null ([sequenceAdapter]).
         */
        private fun lazyAdapter(fromType: IrType, toType: IrType, at: IrElement, simple: Boolean, value: () -> GoExpr?): GoExpr? {
            val a = typeArgOf(fromType, 0) ?: return null
            val b = typeArgOf(toType, 0) ?: return null
            val src = goType(at, fromType.makeNotNull()) ?: return null
            val dst = goType(at, toType.makeNotNull()) ?: return null
            val to = goType(at, b) ?: return null
            val x = value() ?: return null
            val p = pos(at)
            val l: GoExpr = if (simple) x else Ident("l", p)
            val get = Call(Selector(l, "Get", p), emptyList(), pos = p)
            val body = if (TypeMapper.isNothing(a)) listOf(ExprStmt(get, p), unreachable(p)) else listOf(Return(listOf(convertGo(get, a, b, at)), p))
            val made = Call(Selector(Ident(imports.use(Templates.RT)), "NewLazyView"), listOf(l, FuncLit(Signature(emptyList(), listOf(Param(null, to))), Block(body, p), p)), pos = p)
            if (simple) return made
            val check = if (fromType.isMarkedNullable()) listOf(If(null, Binary("==", l, Ident("nil", p), p), Block(listOf(Return(listOf(Ident("nil", p)), p)), p), null, p)) else emptyList()
            return Call(FuncLit(Signature(listOf(Param("l", src)), listOf(Param(null, dst))), Block(check + Return(listOf(made), p), p), p), listOf(x), pos = p)
        }

        /**
         * `rt.SliceIterable[T](xs)`: the list [e] (widened to the element type of [expected] when that differs) as an `Iterable` value; `rt.IterableOrNil` for a nullable list.
         * A `MutableList` that another holder can still change is the view `rt.PtrIterable` ([listView], P-215); a fresh list (`mutableListOf(1, 2)` at the conversion) and a
         * private local (a bare slice, only borrowed here: ADR-0004) have no other holder, so their slice is all there is.
         */
        private fun iterableOf(e: IrExpression, expected: IrType): GoExpr? {
            val to = listElem(expected) ?: return null
            val elem = goType(e, to) ?: return null
            if (TypeMapper.isMutableListOrNullable(e.type) && !(TypeMapper.isMutableList(e.type) && (MutableLists.isFresh(e) || e is IrGetValue && lists.isPrivate(e.symbol))))
                return listView(expr(e) ?: return null, e.type, expected, e)
            val widened = listElem(e.type)?.let { TypeMapper.map(it) } != TypeMapper.map(to)
            // P-767: the entries of a map are an `rt.Iterable` themselves, with the equality of a set; not a local `Collection` of entries whose Go variable is the list it was given
            val set = !widened && !e.type.isMarkedNullable() && TypeMapper.isEntrySetType(TypeMapper.map(e.type))
            if (set) (expr(e) ?: return null).let { if (!hasOwnGoType(e, it, e.type)) return it }
            val slice: GoExpr = when {
                widened -> listWiden(e, expected) ?: return null
                TypeMapper.isMutableList(e.type) -> listValue(e) ?: return null
                else -> expr(e) ?: return null
            }
            val nullable = e.type.isMarkedNullable()
            return Call(Selector(Ident(imports.use(Templates.RT)), if (nullable) "IterableOrNil" else "SliceIterable"), listOf(slice), targs = if (nullable) emptyList() else listOf(elem), pos = pos(e))
        }

        /**
         * P-215: [g], a `MutableList` of the Kotlin type [from] (the box `*[]T` of its slice, nil for null: ADR-0004, ADR-0019), as the `Iterable` [to]: `rt.PtrIterable[T](g)`,
         * a view that reads the slice through the box when it is iterated, so an element added to the list later is seen, as through Kotlin's `Iterable`, which is the list
         * object itself (`rt.SliceIterable[T](*g)` kept the slice header of the conversion and missed the `append`). Equals, hashCode and toString are the list's; nil stays nil.
         * Elements of another Go type are widened as they are read, `rt.WidenIterable[Shape, *Sq](rt.PtrIterable[*Sq](g))` (a view too, `rt.Widen` boxes an `Int` for an
         * `Int?`), where `rt.WidenList` would have copied them; elements it cannot convert are reported as for a list ([listElementProblem]), and so are Go struct classes
         * that go into a named Go empty interface (their values, which only a copy makes: [structElements]). Null after a diagnostic.
         */
        private fun listView(g: GoExpr, from: IrType, to: IrType, at: IrElement): GoExpr? {
            val a = listElem(from) ?: return null
            val b = listElem(to) ?: return null
            val ga = goType(at, a) ?: return null
            val rtq = { name: String -> Selector(Ident(imports.use(Templates.RT)), name) }
            val view = Call(rtq("PtrIterable"), listOf(g), targs = listOf(ga), pos = pos(at))
            if (TypeMapper.map(a) == TypeMapper.map(b)) return view
            if (listElementProblem(at, from, to)) return null
            if (structElements(a, b)) {
                unsupported(at, "${asText(from, to)}: Go code expects the struct values, which only a copy has (take `toList()` of it, a snapshot)")
                return null
            }
            val gb = goType(at, b) ?: return null
            return Call(rtq("WidenIterable"), listOf(view), targs = listOf(gb, ga), pos = pos(at))
        }

        /** `PointKey.AsValue`, `rt.PairKey[int, int].AsValue`: the function that makes the Kotlin value of a key struct of the map or set [collection] (P-18), the method expression. */
        private fun keyValueOf(collection: IrType, at: IrElement): GoExpr? {
            val p = pos(at)
            val keyType = TypeMapper.map(collection.makeNotNull())?.let { (it as? GoType.Map)?.key as? GoType.Named }
                ?: run { unsupported(at, "key struct of ${TypeMapper.typeText(keyedCollection(collection) ?: collection)} has no Go name"); return null }
            val owner: GoExpr = if (keyType.targs.isEmpty()) QualifiedName.expr(if (keyType.pkg != null) keyType.pkg + "." + keyType.name else keyType.name, p)
                else Index(Selector(Ident(keyType.pkg!!, p), keyType.name, p), keyType.targs.map { TypeExpr(it, p) }, p)
            return Selector(owner, MapKeys.FROM_KEY, p)
        }

        /**
         * P-497 (ADR-0021): [g], a set of the Kotlin type [from], as the `Iterable` [to]: `rt.SetIterable(g)`, a view that copies the elements once per walk, `rt.SetIterableBy(g,
         * PointKey.AsValue)` of a set of key structs; an `rt.HashSet` is an `rt.Iterable` itself. A null set is nil. Elements of another Go type are widened as they are read
         * (`rt.WidenIterable`), as those of a `MutableList` are. Null after a diagnostic.
         */
        private fun setIterable(g: GoExpr, from: IrType, to: IrType, at: IrElement): GoExpr? {
            val p = pos(at)
            val rtq = { name: String -> Selector(Ident(imports.use(Templates.RT)), name) }
            val a = ((from as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type ?: run { unsupported(at, "a set of unknown elements as ${typeText(to)}"); return null }
            val b = listElem(to) ?: return null
            val ga = goType(at, a) ?: return null
            val widens = TypeMapper.map(a) != TypeMapper.map(b)
            if (widens && (mentionsTypeParam(b) && !boundedValue(a, b) || elementWidenProblem(a, b))) {
                unsupported(at, "${asText(from, to)}: rt.WidenIterable cannot convert each ${typeText(a, b)} to ${typeText(b, a)} (build the elements with the target type, `map { }`)")
                return null
            }
            val view = when {
                TypeMapper.isLinkedView(from) -> g // an interface of rt that has the methods of rt.Iterable
                TypeMapper.isHashed(from) -> if (from.isMarkedNullable()) Call(rtq("IfaceOrNil"), listOf(g), targs = listOf(GoType.Named("rt", "Iterable", listOf(ga))), pos = p) else g
                keyedCollection(from) != null -> Call(rtq("SetIterableBy"), listOf(g, keyValueOf(from, at) ?: return null), pos = p)
                else -> Call(rtq("SetIterable"), listOf(g), pos = p)
            }
            return if (widens) Call(rtq("WidenIterable"), listOf(view), targs = listOf(goType(at, b) ?: return null, ga), pos = p) else view
        }

        /** A set, or the keys, values or entries of a `LinkedHashMap` (P-506), nullable or not: what [setIterable] makes an `Iterable` of. */
        private fun isIterableTable(t: IrType): Boolean = TypeMapper.isSet(t.makeNotNull()) || TypeMapper.isLinkedSet(t) || TypeMapper.isLinkedView(t)

        /** The element type of a `List` / `Collection` / `Iterable` / `MutableList` (nullable or not), or null. */
        private fun listElem(t: IrType): IrType? =
            if (TypeMapper.isSliceViewOrNullable(t) || TypeMapper.isMutableListOrNullable(t) || TypeMapper.isIterable(t)) ((t as? IrSimpleType)?.arguments?.singleOrNull() as? IrTypeProjection)?.type else null

        private fun mentionsTypeParam(t: IrType): Boolean = TypeMapper.isTypeParam(t) || (t as? IrSimpleType)?.arguments?.any { (it as? IrTypeProjection)?.type?.let(::mentionsTypeParam) == true } == true

        /** True when the list [from] is used as the list type [to] and their Go slices differ in the element type (`[]*Circle` and `[]Shape`). */
        private fun listWidens(from: IrType, to: IrType): Boolean {
            if (!TypeMapper.isSliceViewOrNullable(to)) return false
            val a = listElem(from) ?: return false
            val b = listElem(to) ?: return false
            if (a == b) return false
            // a type parameter of a library function is not a Go type that differs; the ones of the declaration are (P-764: a `MutableList<MutableList<V>>` as a `List<List<V>>`)
            if ((mentionsTypeParam(a) || mentionsTypeParam(b)) && !(sameTypeParams(a, b) && (TypeMapper.isMutableListOrNullable(a) || TypeMapper.isSliceViewOrNullable(a) || TypeMapper.isTuple(a) || mapWidens(a, b)))) return false
            if (TypeMapper.isNothing(a)) return true // P-832: the empty `[]struct{}` of `xs.mapNotNull { null }`
            val ga = TypeMapper.map(a) ?: return false
            val gb = TypeMapper.map(b) ?: return false
            return ga != gb
        }

        /**
         * P-208: true when the list [from], whose element type mentions a type parameter of the declaration, is used as the list type [to], whose element type mentions none,
         * and their Go slices differ (`[]T` and `[]Shape`); [listWidens] leaves type parameters alone (a library function's are no Go type here).
         */
        private fun typeParamListWidens(from: IrType, to: IrType): Boolean {
            if (!TypeMapper.isSliceViewOrNullable(to)) return false
            if (boundedList(from, to)) return true
            val a = listElem(from) ?: return false
            val b = listElem(to) ?: return false
            if (boundedContainer(a, b)) return true // P-620: a `List<List<S>>`, which [listElementProblem] reports
            if (!mentionsTypeParam(a) || mentionsTypeParam(b)) return false
            val ga = TypeMapper.map(a) ?: return false
            val gb = TypeMapper.map(b) ?: return false
            return ga != gb
        }

        /** P-480: true when the `MutableList` [from] is used as a `MutableList` [to] whose Go type differs (`*[]int` as `*[]*int`). */
        private fun mutableListWidens(from: IrType, to: IrType): Boolean {
            if (!TypeMapper.isMutableListOrNullable(from) || !TypeMapper.isMutableListOrNullable(to) || mentionsTypeParam(from) || mentionsTypeParam(to)) return false
            val a = TypeMapper.map(from) ?: return false
            val b = TypeMapper.map(to) ?: return false
            return a != b
        }

        /** True when the map [from] is used as a map type [to] whose Go map type differs (`map[string]float64` as `map[string]*float64`). */
        private fun mapWidens(from: IrType, to: IrType): Boolean {
            val fq = { t: IrType -> t.classFqName?.asString()?.removePrefix("kotlin.collections.")?.takeIf { it == "Map" || it == "MutableMap" } }
            if (fq(from) == null || fq(to) == null) return false
            if ((mentionsTypeParam(from) || mentionsTypeParam(to)) && !sameTypeParams(from, to)) return false
            val a = TypeMapper.map(from) ?: return false
            val b = TypeMapper.map(to) ?: return false
            return a != b
        }

        /** P-764: true when [to] names type parameters and [from] names every one of them: they are the ones of the declaration, not of a library function whose type was not substituted. */
        private fun sameTypeParams(from: IrType, to: IrType): Boolean {
            fun params(t: IrType): Set<IrTypeParameter> = TypeMapper.typeParameter(t)?.let { setOf(it) } ?: (t as? IrSimpleType)?.arguments.orEmpty().flatMapTo(LinkedHashSet()) { a -> (a as? IrTypeProjection)?.type?.let(::params).orEmpty() }
            return params(to).let { it.isNotEmpty() && params(from).containsAll(it) }
        }

        /** P-764: the reads of local maps that [mapAsLists] may copy; made when the first map of this file asks for it. */
        private val ownedMaps by lazy {
            OwnedMaps(file, ::mapOfLists) { c, i -> c.symbol.owner.let { f -> f.parameters.getOrNull(i)?.type?.let { TypeMapper.instantiate(it, substitution(c, f)) } } }
        }

        /**
         * P-764: true when the map [from] is used as the map [to] and their Go types differ because the lists in it are mutable: a `MutableMap<K, MutableList<V>>` as a
         * `Map<K, List<V>>` (also as one of `Collection<V>` or `Iterable<V>`), or a map of such maps.
         */
        private fun mapOfLists(from: IrType, to: IrType): Boolean {
            if (!mapWidens(from, to)) return false
            val a = typeArgOf(from, 1) ?: return false
            val b = typeArgOf(to, 1) ?: return false
            if (a.isMarkedNullable() && !b.isMarkedNullable()) return false
            if (TypeMapper.isMap(a.makeNotNull())) return mapOfLists(a, b)
            if (!TypeMapper.isMutableListOrNullable(a) || !(TypeMapper.isSliceViewOrNullable(b) || TypeMapper.isIterable(b))) return false
            return listElem(a)?.let { x -> listElem(b)?.let { y -> TypeMapper.map(x) == TypeMapper.map(y) || !mentionsTypeParam(y) && !elementWidenProblem(x, y) } } == true
        }

        /** P-764: the map [e] of mutable lists as the map [expected] of read-only ones: a copy where [OwnedMaps] says that it is as good as Kotlin's view, else a diagnostic. */
        private fun mapAsLists(e: IrExpression, expected: IrType): GoExpr? {
            var read = e
            while (read is IrTypeOperatorCall && read.operator == IrTypeOperator.IMPLICIT_CAST) read = read.argument
            if (read !is IrGetValue || !ownedMaps.isCopy(read)) { mapOfListsProblem(e, e.type, expected); return null }
            return expr(e)?.let { mapCopy(it, e.type, expected, e) }
        }

        /** P-764: `rt.MapOfLists(g)`, or `rt.MapValues(g, func(v ..) .. { .. })` where a value is no plain list; the `rt.HashMap` ones of a hashed map. */
        private fun mapCopy(g: GoExpr, from: IrType, to: IrType, at: IrElement): GoExpr? {
            val p = pos(at)
            val hashed = if (TypeMapper.isHashed(from)) "Hash" else ""
            val rt = { name: String -> Selector(Ident(imports.use(Templates.RT)), hashed + name) }
            val a = typeArgOf(from, 1) ?: return null
            val b = typeArgOf(to, 1) ?: return null
            if (TypeMapper.isMutableList(a) && TypeMapper.isSliceViewOrNullable(b) && TypeMapper.map(listElem(a)!!) == TypeMapper.map(listElem(b)!!)) return Call(rt("MapOfLists"), listOf(g), pos = p)
            val ga = goType(at, a) ?: return null
            val gb = goType(at, b) ?: return null
            val v = Ident("v", p)
            val value = if (TypeMapper.isMap(a.makeNotNull())) mapCopy(v, a, b, at) else listConv(v, a, b, at)
            return Call(rt("MapValues"), listOf(g, FuncLit(Signature(listOf(Param("v", ga)), listOf(Param(null, gb))), Block(listOf(Return(listOf(value ?: return null), p)), p), p)), pos = p)
        }

        /** P-764: the diagnostic of [mapOfLists] where a copy could be told from Kotlin's view. */
        private fun mapOfListsProblem(at: IrElement, from: IrType, to: IrType) {
            unsupported(at, "${asText(from, to)}: in Kotlin that is the same map, which shows every later change; in Go it is a copy, made only of a local map " +
                "that nothing else holds and nothing changes afterwards. Make the copy yourself: ${copyText(from, to, if (from.isMarkedNullable()) "m?" else "m")?.let { "`$it`" } ?: "build a map of the expected type"}")
        }

        /** True when the list [from] of `T` is used as a list of `T?` where Go's `T?` is a pointer (`[]float64` as `[]*float64`): `rt.PtrList` (P-122, Q478). */
        private fun valueToPtrList(from: IrType, to: IrType): Boolean {
            val a = listElem(from) ?: return false
            val b = listElem(to) ?: return false
            return !a.isMarkedNullable() && b.isMarkedNullable() && a == b.makeNotNull() && TypeMapper.map(b) is GoType.Pointer && TypeMapper.map(a) !is GoType.Pointer
        }

        /**
         * `rt.WidenList[Shape](cs)`: the list [e] as a slice of the wider element type of [expected] (Q88, ADR-0021). Kotlin's `List<out E>` is covariant, a Go slice is not,
         * so this is a copy; a later change of a `MutableList` that [e] was taken from is not seen by it.
         */
        private fun listWiden(e: IrExpression, expected: IrType): GoExpr? {
            val from = listElem(e.type)!!
            val to = listElem(expected)!!
            // P-744: the elements are `Result`s of another value type: each one converted
            val results = resultWidens(from, to)
            if (!results && listElementProblem(e, e.type, expected)) return null
            val ptr = valueToPtrList(e.type, expected)
            val target = goType(e, to) ?: return null
            // P-119 (Q470): the elements of a list that goes where Go has a slice of an empty interface are the values that Go code sends: `listOf(key, tick)` is the literal of them
            if (TypeMapper.isGoEmptyInterface(to) && e is IrCall && e.symbol.owner.name.asString() == "listOf") {
                val v = e.arguments.singleOrNull() as? IrVararg
                if (v != null && v.elements.none { it is IrSpreadElement }) {
                    val items = ArrayList<GoExpr>()
                    for (it in v.elements) items += exprAs(it as IrExpression, to) ?: return null
                    return CompositeLit(GoType.Slice(target), items, pos(e))
                }
            }
            val src: GoExpr = when {
                TypeMapper.isMutableList(e.type) -> listValue(e)
                TypeMapper.isMutableListOrNullable(e.type) -> expr(e)?.let { Call(Selector(Ident(imports.use(Templates.RT)), "ListOrNil"), listOf(it), pos = pos(e)) }
                else -> expr(e)
            } ?: return null
            val structs = structElements(from, to)
            if (results) return resultList(src, from, to, e)
            if (ptr) return Call(Selector(Ident(imports.use(Templates.RT)), "PtrList"), listOf(src), pos = pos(e))
            return Call(Selector(Ident(imports.use(Templates.RT)), if (structs) "WidenStructList" else widenListFn(from, to)), listOf(src), targs = listOf(target), pos = pos(e))
        }

        /**
         * The rt copy of a list of the element type [a] into a list of the element type [b] (`rt.WidenList`, Q88): P-343 (Q806): `rt.WidenNilList` where [a] is a nullable
         * list, array, map or set whose Go type is a slice or a map ([nilCollectionAny]) and [b] Go's `any` (`List<List<Int>?>` as `List<Any?>`), so that a null element is
         * the nil interface, not the nil slice in an `any`.
         */
        private fun widenListFn(a: IrType, b: IrType): String =
            if (nilCollectionAny(a) != null && TypeMapper.isGoAny(b) && !TypeMapper.isTypeParam(b)) "WidenNilList" else "WidenList"

        /** P-119 (Q470): true when elements of the type [a], Go structs (pointers) whose methods take the value, go into the named Go empty interface [b]: Go code expects the values. */
        private fun structElements(a: IrType, b: IrType): Boolean =
            takesStructValue(b) && sendsStructValueType(a) // P-270: any Go `any`, not only a named one

        /**
         * True, after a diagnostic at [at], when the elements of the list [from] cannot be copied into the list [to] by `rt.WidenList`, which converts each element with
         * `rt.Widen`, a type assertion: a box is not unwrapped (`List<Int?>` as `List<Any?>` would keep the `*int` in the `any`), a tuple or a function of another Go type
         * (P-192) and a list or map of another Go type (P-194) do not pass it. Shared by a single list value ([listWiden]) and a list inside a function type ([convertGo]).
         */
        private fun listElementProblem(at: IrElement, from: IrType, to: IrType): Boolean {
            val a = listElem(from) ?: return false
            val b = listElem(to) ?: return false
            if (!elementWidenProblem(a, b)) return false
            if (boundedContainer(a, b)) { boundedProblem(at, from, to); return true } // P-620
            unsupported(at, noResults(to) ?: listCopyProblem(at, from, to))
            return true
        }

        /**
         * True when `rt.Widen` (of `rt.WidenList`, `rt.WidenIterable`) does not convert an element of the type [a] into the element type [b]: see [listElementProblem]; also
         * a class of the program that implements an `Iterable` of other elements (P-208: the assertion to `rt.Iterable[Shape]` fails) and a type parameter that
         * [typeParamWidens] does not admit (P-208).
         */
        private fun elementWidenProblem(a: IrType, b: IrType): Boolean =
            TypeMapper.isBoxed(a) && !entryWidens(a, b) || TypeMapper.isTuple(a) || entryWidens(a, b) && entryWidenProblem(a, b) || resultWidens(a, b) || TypeMapper.isOpt(a) && mentionsTypeParam(b) && a != b || funcWidens(a, b) || sequenceWidens(a, b) || listWidens(a, b) || mapWidens(a, b) || collectionHole(a, b) || userIterableWidens(a, b) || boundedContainer(a, b) || classWidens(a, b) || arrayWidens(a, b) ||
                TypeMapper.isMutableListOrNullable(a) && sameTypeParams(a, b) && TypeMapper.map(a) != TypeMapper.map(b) || // P-764, as [collectionHole] without type parameters
                (mentionsTypeParam(a) && !mentionsTypeParam(b) && TypeMapper.map(a) != TypeMapper.map(b) && !typeParamWidens(a, b))

        /** P-766: the text for the list [from] where a [to] is expected, with the copy that the program writes; a function value [at] has the list as its parameter or result. */
        private fun listCopyProblem(at: IrElement, from: IrType, to: IrType): String {
            val function = at is IrExpression && FuncTypes.isFunctionType(at.type)
            val name = if (from.isMarkedNullable()) "xs?" else "xs"
            val (a, b) = listElem(from) to listElem(to)
            // P-778: a variable that Kotlin reads as the `List<Int>` it was given last ([readsNarrower]); no `{ it }` makes an `Int` of its `Int?`
            if (at is IrGetValue && at.type == from && a?.isMarkedNullable() == true && b?.isMarkedNullable() == false)
                return "${asText(from, to)} (Kotlin reads the variable as the type of the value it was given last, and the two Go types differ. Read it as the type it is declared with, `val xs: ${typeText(from)} = ${at.symbol.owner.name.asString()}`)"
            if (a != null && b != null && TypeMapper.isEntry(a) && entryWidens(a, b) && entryWidenProblem(a, b)) // P-767: no `{ it }` converts such an entry, and a program cannot make one
                return "${asText(from, to)}${if (function) " in a function type" else ""} (the Go element types differ; build the map with the target type)"
            partsMadeWider(from, to)?.let { return "${asText(from, to)}${if (function) " in a function type" else ""} (the Go element types differ; $it)" } // P-781
            val copy = copyText(from, to, name) ?: mapText(a!!, b!!, name)
            return "${asText(from, to)}${if (function) " in a function type" else ""} (the Go element types differ; ${if (function) "convert it in a lambda" else "copy it"} with `$copy`)" + unitUse(at, from, to)
        }

        /** `xs.map<A, B> { it }`, the copy of the list or set [xs] with the elements converted. */
        private fun mapText(a: IrType, b: IrType, xs: String): String = "$xs.map<${typeText(a)}, ${typeText(b)}> { ${valueCopyText(a, b, "it")} }"

        /**
         * P-766: what a program writes for the value [name] of the type [from] where a [to] is expected and the place names the type (`map<A, B> { .. }`, a component of a tuple):
         * [name] itself where the compiler converts it, else a copy of the list, set, map or tuple, down to the values in it.
         */
        private fun valueCopyText(from: IrType, to: IrType, name: String): String {
            if (classWidens(from, to)) return remade(from, to, name) ?: name // P-781
            val (a, b) = from.makeNotNull() to to.makeNotNull()
            if (TypeMapper.map(from) == TypeMapper.map(to) || TypeMapper.isGoAny(to) || mentionsTypeParam(to) && TypeMapper.typeParameter(to) != null) return name
            // a list (or a mutable one) where an `Iterable` is named is a view that the compiler makes
            if (TypeMapper.isIterable(b) && listElem(a)?.let { e -> listElem(b)?.let { TypeMapper.map(e) == TypeMapper.map(it) } } == true) return name
            val x = if (from.isMarkedNullable()) "$name?" else name
            copyText(from, to, x)?.let { return it }
            fun arg(t: IrType, i: Int): IrType? = typeArgOf(t, i)
            fun elements(): String? { val e = arg(a, 0) ?: return null; val f = arg(b, 0) ?: return null; return mapText(e, f, x) }
            return when {
                TypeMapper.isTuple(a) && TypeMapper.isTuple(b) -> {
                    val parts = (tupleParts(a) ?: return name).zip(tupleParts(b) ?: return name)
                    if (from.isMarkedNullable() || tuplePartProblem(a, b) == null) return name
                    val names = parts.indices.map { "$name.${TUPLE_FIELDS[it].replaceFirstChar(Char::lowercase)}" }
                    val copies = parts.mapIndexed { i, (f, t) -> valueCopyText(f, t, names[i]) }
                    // Kotlin infers the type of a component from its value: one that only the compiler converts needs the type written
                    val typed = parts.withIndex().any { (i, p) -> copies[i] == names[i] && TypeMapper.map(p.first) != TypeMapper.map(p.second) }
                    val targs = if (typed) parts.joinToString(", ", "<", ">") { typeText(it.second) } else ""
                    copies.joinToString(", ", "${if (parts.size == 2) "Pair" else "Triple"}$targs(", ")")
                }
                TypeMapper.isSet(a) && TypeMapper.isSet(b) -> elements()?.let { "$it.toSet()" } ?: name
                TypeMapper.isMap(a) && TypeMapper.isMap(b) -> {
                    val (k, v, w) = listOf(arg(a, 0), arg(a, 1), arg(b, 1)).map { it ?: return name }
                    "$x.mapValues<${typeText(k)}, ${typeText(v)}, ${typeText(w)}> { ${valueCopyText(v, w, "it.value")} }"
                }
                (TypeMapper.isMutableList(a) || TypeMapper.isSliceViewOrNullable(a)) && TypeMapper.isSliceViewOrNullable(b) -> elements() ?: name
                arrayWidens(a, b) -> elements()?.let { "$it${if (from.isMarkedNullable()) "?" else ""}.toTypedArray()" } ?: name // P-784
                else -> name
            }
        }

        /** The diagnostic of a map [from] used as the map type [to] whose Go map type differs ([mapWidens]): a map is not copied implicitly (P-122, Q212). */
        private fun mapWidenProblem(at: IrElement, from: IrType, to: IrType) =
            unsupported(at, noResults(to) ?: "${asText(from, to)} (the Go map types differ; ${mapCopyText(from, to)})")

        /** The copy that a program writes itself for the map [from] as the map [to]. */
        private fun mapCopyText(from: IrType, to: IrType): String {
            partsMadeWider(from, to)?.let { return it } // P-781
            copyText(from, to, if (from.isMarkedNullable()) "m?" else "m")?.let { return "copy it with `$it`" }
            val (k, a, b) = listOf(typeArgOf(from, 0), typeArgOf(from, 1), typeArgOf(to, 1)).map { it ?: return "build a map of the expected type" }
            return "copy it with `mapValues<${typeText(k)}, ${typeText(a)}, ${typeText(b)}> { ${if (classWidens(a, b) || arrayWidens(a, b)) valueCopyText(a, b, "it.value") else "it.value"} }`"
        }

        /** What a program writes to copy the map or list [name] of the type [from] as a [to], down to the lists in it: `m.mapValues { it.value.toList() }`; null where that needs more than copies. */
        private fun copyText(from: IrType, to: IrType, name: String): String? {
            if (TypeMapper.map(from) == TypeMapper.map(to)) return name.removeSuffix("?")
            if (TypeMapper.isMap(from.makeNotNull()) && TypeMapper.isMap(to.makeNotNull())) {
                val a = typeArgOf(from, 1) ?: return null
                val value = if (a.isMarkedNullable()) "?" else ""
                if (TypeMapper.isMap(a.makeNotNull())) return copyText(a, typeArgOf(to, 1) ?: return null, "v$value")?.let { "$name.mapValues { (_, v) -> $it }" }
                return copyText(a, typeArgOf(to, 1) ?: return null, "it.value$value")?.let { "$name.mapValues { $it }" }
            }
            if (!TypeMapper.isMutableListOrNullable(from) && !TypeMapper.isSliceViewOrNullable(from) || !TypeMapper.isSliceViewOrNullable(to) && !TypeMapper.isIterable(to)) return null
            val a = listElem(from) ?: return null
            val b = listElem(to) ?: return null
            if (TypeMapper.map(a) == TypeMapper.map(b)) return "$name.toList()"
            return copyText(a, b, if (a.isMarkedNullable()) "it?" else "it")?.let { "$name.map { $it }" }
        }

        /**
         * The tuple [e] as the tuple of the wider type arguments of [expected] (S3-27, Q125, P-192). Kotlin's `Pair<out A, out B>` is covariant, Go's generic type is not, so this
         * is a new tuple; it is the one place where a tuple of other type arguments is converted. A literal `Pair(a, b)` / `a to b` is made as the literal of the target type,
         * any other tuple is converted by [tupleConv].
         */
        private fun tupleWiden(e: IrExpression, expected: IrType): GoExpr? {
            val parts = tupleParts(expected)
            val maker = (e as? IrFunctionAccessExpression)?.takeIf { c -> isKotlinTupleMaker(c.symbol.owner) && c.arguments.size == parts?.size && c.arguments.none { it == null } }
            // P-768: the components of a literal are converted, or reported, one by one, as any argument is
            if (maker != null) return tupleLiteral(maker, expected, parts!!)
            if (tupleCollectionProblem(e, e.type, expected)) return null
            val x = expr(e) ?: return null
            return tupleConv(x, e.type, expected, e)
        }

        /**
         * Q471 (P-119): a list inside a tuple (also inside a nested one) whose Go element type differs: the widening of the component would be a type assertion that a slice of
         * another element type (`[]*Tick` as `[]Msg`) does not pass, no Go compile error but a panic. The same for a map whose Go map type differs (P-194, Q542:
         * `map[string]float64` as `map[string]*float64`), as for a single map value ([mapWidens], P-122), and for any other collection component of another Go type
         * (a `MutableList` as a `List`, a `List` as an `Iterable`, a `Set` of other elements): only `Any` takes every collection as it is (a class of the user's code that
         * implements `Iterable` is no collection here: its pointer passes the assertion to the interface). Reported at [at]; true when it was. Not asked for a literal
         * (`a to b`), whose components are values of their own ([tupleLiteral]).
         */
        private fun tupleCollectionProblem(at: IrElement, from: IrType, to: IrType): Boolean {
            val kind = tuplePartProblem(from, to) ?: return false
            val copy = if (from.isMarkedNullable() || partsMadeWider(from, to) != null) "" else ", or copy it with `${valueCopyText(from, to, "p")}`"
            unsupported(at, "${asText(from, to)}: $kind (build the tuple with the target type$copy)")
            return true
        }

        /** The component of the tuple type [a] that keeps it from being used as [b], as [tupleCollectionProblem] names it; null when every component is converted. */
        private fun tuplePartProblem(a: IrType, b: IrType): String? {
            fun collection(t: IrType) = TypeMapper.isSliceViewOrNullable(t) || TypeMapper.isMutableListOrNullable(t) || TypeMapper.isMap(t) || TypeMapper.isSet(t) || TypeMapper.isIterable(t)
            val fs = tupleParts(a) ?: return null
            val ts = tupleParts(b) ?: return null
            if (fs.size != ts.size) return null
            for (i in fs.indices) {
                val f = fs[i]
                val t = ts[i]
                if (!TypeMapper.isTuple(f) && boundedContainer(f, t)) return "the ${typeText(f)} inside the tuple has another Go type than ${typeText(t)} (`S : T`)" // P-620
                if (classWidens(f, t) || arrayWidens(f, t)) return "the ${typeText(f)} inside the tuple has another Go type than ${typeText(t)}" // P-781
                if (listWidens(f, t) || mapWidens(f, t)) return "the ${typeText(f)} inside the tuple has another Go type than ${typeText(t)}"
                if (TypeMapper.isTuple(f) && TypeMapper.isTuple(t)) tuplePartProblem(f, t)?.let { return it }
                // P-210: an `Iterable<Sq>` component as an `Iterable<Shape>` is the view of [widenPart] (its elements are checked there)
                else if (collection(f) && !TypeMapper.isAny(t) && (!mentionsTypeParam(t) || sameTypeParams(f, t)) && !userIterableWidens(f, t) && !entriesOf(f, t) &&
                    TypeMapper.map(f).let { g -> g != null && g != TypeMapper.map(t) }) return "the ${typeText(f)} inside the tuple has another Go type than ${typeText(t)}"
            }
            return null
        }

        /** The component types of the tuple type [t] (its type arguments), null for a star projection. */
        private fun tupleParts(t: IrType): List<IrType>? = (t as? IrSimpleType)?.arguments?.map { (it as? IrTypeProjection)?.type ?: return null }

        /** True for the constructors of Kotlin's `Pair` and `Triple` and for Kotlin's `a to b` (not a `to` of the user's code). */
        private fun isKotlinTupleMaker(f: IrFunction): Boolean =
            (f is IrConstructor && f.parentAsClass.kotlinFqName.asString().let { it == "kotlin.Pair" || it == "kotlin.Triple" }) ||
                (f is IrSimpleFunction && f.kotlinFqName.asString() == "kotlin.to")

        /**
         * P-192: the tuple literal [c] (`Pair(a, b)`, `a to b`) made as the literal of the tuple type [expected]: each argument converted to its component type, as for any other
         * argument (`&rt.Pair[*int, Shape]{First: rt.Ptr(3), Second: NewSq(2)}`), no copy. [ts] are the component types of [expected], one per argument. Null after a diagnostic.
         */
        private fun tupleLiteral(c: IrFunctionAccessExpression, expected: IrType, ts: List<IrType>): GoExpr? {
            val target = (goType(c, expected.makeNotNull()) as? GoType.Pointer)?.elem as? GoType.Named ?: return null
            val p = pos(c)
            val fields = c.arguments.mapIndexed { i, a -> KeyValue(Ident(TUPLE_FIELDS[i], p), exprAs(a!!, ts[i]) ?: return null, p, field = true) }
            return Unary("&", CompositeLit(target, fields, p), p)
        }

        /**
         * P-202: the type that the collection literal [e] is made as where [expected] is needed, or null when it is no such literal or needs no other type. A call of
         * `listOf` / `emptyList` (as a `List` / `Collection`), `setOf` / `mutableSetOf` / `emptySet`, `mapOf` / `mutableMapOf` / `emptyMap` whose Go type differs from
         * the expected one in the element types ([listWidens], [setWidens], [mapWidens]; Kotlin infers `mapOf("a" to 1.5)` as `Map<String, Double>` also where a
         * `Map<String, Double?>` is declared): the literal's own class with the type arguments of [expected]. The new collection is seen through the expected type only,
         * so making it of that type is what Kotlin's covariant view means, without the copy (`rt.PtrList`) or the diagnostic (P-122) of a collection that exists already.
         * A `mutableListOf` is not retyped (its `*[]T` is read as a slice, a copy); a spread element (`*xs`) is not a literal.
         */
        private fun literalRetype(e: IrExpression, expected: IrType): IrType? {
            val c = e as? IrCall ?: return null
            val f = c.symbol.owner
            val name = f.name.asString()
            if (!isRetypedLiteral(f)) return null
            if (c.arguments.any { a -> a is IrVararg && a.elements.any { it is IrSpreadElement } }) return null
            val to = expected.makeNotNull() as? IrSimpleType ?: return null
            val own = c.type as? IrSimpleType ?: return null
            if (own.isMarkedNullable() || c.typeArguments.size != to.arguments.size || own.arguments.size != to.arguments.size) return null
            val widens = when (name) {
                "mapOf", "mutableMapOf", "emptyMap" -> mapWidens(own, to)
                "setOf", "mutableSetOf", "emptySet" -> setWidens(own, to)
                else -> listWidens(own, to)
            }
            if (!widens) return null
            val args = to.arguments.map { (it as? IrTypeProjection)?.takeIf { p -> p.variance == Variance.INVARIANT || p.variance == Variance.OUT_VARIANCE }?.type ?: return null }
            return own.classOrNull?.typeWith(args)
        }

        /** True for a collection literal function of `kotlin.collections` that [literalRetype] may make at a wider type (top level, no receiver). */
        private fun isRetypedLiteral(f: IrFunction): Boolean =
            f.name.asString() in RETYPED_LITERALS && f.parent is IrFile && f.kotlinFqName.parent().asString() == "kotlin.collections" && f.parameters.all { it.kind == IrParameterKind.Regular }

        /** P-202: the literal [c] made as [type] ([literalRetype]): the same call with that result type and its type arguments, generated as any intrinsic call is. */
        private fun literalAs(c: IrCall, type: IrType): GoExpr? {
            val copy = IrCallImpl(c.startOffset, c.endOffset, type, c.symbol, c.typeArguments.size, c.origin, null)
            (type as IrSimpleType).arguments.forEachIndexed { i, a -> copy.typeArguments[i] = (a as IrTypeProjection).type }
            c.arguments.forEachIndexed { i, a -> copy.arguments[i] = a }
            return expr(copy)
        }

        /**
         * True when the tuple component [from], widened to [to], needs a conversion that `rt.Widen` (a type assertion, or the box of a value: P-190) does not make (P-192): a
         * nested tuple of other Go type arguments, a function of another Go func type, and a box (`Int?`, a `*int`) that goes into an interface (its value, not the box);
         * P-219: a type parameter that may be a box or a typed nil ([erasesOperand]) that goes into an `any` (`rt.Erase`, not the `rt.Widen[any]` that keeps it); P-343: a
         * nullable list, array, map or set that goes into an `any` (the nil interface for null, [nilCollectionToAny], not the nil slice that `rt.Widen[any]` keeps). Not a
         * nullable function value (P-462): `rt.Widen` reads a nil func as null.
         */
        private fun ownConversion(from: IrType, to: IrType): Boolean {
            val a = TypeMapper.map(from) ?: return false
            val b = TypeMapper.map(to) ?: return false
            return a != b && (TypeMapper.isTuple(from) && TypeMapper.isTuple(to) || resultWidens(from, to) || funcWidens(from, to) || sequenceWidens(from, to) || TypeMapper.isBoxed(from) && b !is GoType.Pointer || userIterableWidens(from, to) ||
                TypeMapper.isGoAny(to) && erasesOperand(from) || TypeMapper.isGoAny(to) && !TypeMapper.isTypeParam(to) && nilCollectionAny(from) != null)
        }

        /**
         * [g], a Go value of the tuple type [from], as the tuple type [to] (S3-27, Q125). When `rt.Widen` converts every component, it is `rt.WidenPair[A2, B2](g)`
         * (`WidenTriple`). When a component needs a conversion of its own ([ownConversion], P-192), the new tuple is built component by component ([widenPart]): for a
         * variable that is not nullable `&rt.Pair[A2, B2]{First: rt.AnyOrNil(p.First), Second: p.Second}`, for any other value the same in a closure that is called with it
         * (it is evaluated once; null stays null). Null after a diagnostic.
         */
        private fun tupleConv(g: GoExpr, from: IrType, to: IrType, at: IrElement): GoExpr? {
            if (tupleCollectionProblem(at, from, to)) return null
            val target = goType(at, to.makeNotNull()) as? GoType.Pointer ?: return null
            val named = target.elem as? GoType.Named ?: return null
            val p = pos(at)
            val fs = tupleParts(from)
            val ts = tupleParts(to)
            if (fs == null || ts == null || fs.size != ts.size || fs.indices.none { ownConversion(fs[it], ts[it]) })
                return Call(Selector(Ident(imports.use(Templates.RT)), "Widen" + named.name), listOf(g), targs = named.targs, pos = p)
            val src = goType(at, from.makeNotNull()) ?: return null
            val nullable = from.isMarkedNullable()
            val v = if (g is Ident && !nullable) g else Ident(if (named.name == "Pair") "p" else "t", p)
            val fields = fs.indices.map { i -> KeyValue(Ident(TUPLE_FIELDS[i], p), widenPart(Selector(v, TUPLE_FIELDS[i], p), fs[i], ts[i], at) ?: return null, p, field = true) }
            val lit = Unary("&", CompositeLit(named, fields, p), p)
            if (v === g) return lit
            val body = (if (nullable) listOf(If(null, Binary("==", v, Ident("nil", p), p), Block(listOf(Return(listOf(Ident("nil", p)), p)), p), null, p)) else emptyList()) + Return(listOf(lit), p)
            return Call(FuncLit(Signature(listOf(Param(v.name, src)), listOf(Param(null, target))), Block(body, p), p), listOf(g), pos = p)
        }

        /**
         * [g], the component of a tuple of the Kotlin type [from], as a component of the type [to] in the tuple that [tupleConv] builds (P-192): a nested tuple is converted
         * itself, a function gets an adapter ([funcAdapter]), a box that goes into an interface is its value (`rt.AnyOrNil`, Q103; `rt.BoxValue[I]` for an interface of the program, P-226), a value that goes into a box is boxed, a
         * nullable class reference that goes into an interface is a nil interface for nil (`rt.IfaceOrNil`, S3-05), any other value that goes into an interface is assigned as
         * Go converts it; a type parameter that may be a box or a typed nil that goes into an `any` is `rt.Erase` (P-219); what is left (a type parameter, which may stand
         * for a nil pointer) is `rt.Widen`, the conversion of `rt.WidenPair`.
         */
        private fun widenPart(g: GoExpr, from: IrType, to: IrType, at: IrElement): GoExpr? {
            val a = TypeMapper.map(from)
            val b = goType(at, to) ?: return null
            val p = pos(at)
            val rtq = { name: String -> Selector(Ident(imports.use(Templates.RT)), name) }
            val iface = TypeMapper.isInterface(to) || TypeMapper.isGoAny(to)
            return when {
                a == b -> g
                TypeMapper.isTuple(from) && TypeMapper.isTuple(to) -> tupleConv(g, from, to, at)
                resultWidens(from, to) -> resultWiden(g, from, to, at) // P-744
                funcWidens(from, to) -> funcAdapter(from, to, at, simple = false) { g }
                sequenceWidens(from, to) -> sequenceAdapter(from, to, at, simple = false) { g }
                userIterableWidens(from, to) -> userIterableConv(g, from, to, at) // P-208
                boxToIface(from, to) -> boxValueOf(g, b, p) // P-226: the value of the box, one typed call
                TypeMapper.isBoxed(from) && b !is GoType.Pointer -> Call(rtq("AnyOrNil"), listOf(g), pos = p).let { v -> if (TypeMapper.isGoAny(to)) v else Call(rtq("Widen"), listOf(v), targs = listOf(b), pos = p) }
                a != null && (b as? GoType.Pointer)?.elem == a && !from.isMarkedNullable() -> Call(rtq("Ptr"), listOf(g), pos = p)
                iface && from.isMarkedNullable() && a is GoType.Pointer -> Call(rtq("IfaceOrNil"), listOf(g), targs = listOf(b), pos = p)
                TypeMapper.isGoAny(to) && isTypedNil(from) -> nilOrAny(g, from) // P-462, P-512
                TypeMapper.isGoAny(to) && erasesOperand(from) -> eraseCall(g) // P-219: `rt.Widen[any]` would keep the box or the typed nil
                TypeMapper.isGoAny(to) && !TypeMapper.isTypeParam(to) && nilCollectionAny(from) != null -> nilCollectionToAny(g, from, p) // P-343: and the nil slice or map
                iface && !from.isMarkedNullable() && !TypeMapper.isTypeParam(from) -> g
                else -> Call(rtq("Widen"), listOf(g), targs = listOf(b), pos = p)
            }
        }

        /** `rt.None[U]()`: the null `U?` (Q112). */
        private fun none(at: IrElement, u: IrType): GoExpr? =
            goType(at, u)?.let { Call(Selector(Ident(imports.use(Templates.RT)), "None"), emptyList(), targs = listOf(it), pos = pos(at)) }

        /**
         * [a] as the `Opt` of the Go type of [u], the type that a `T?` of a generic declaration stands for here (Q112, ADR-0021): null is `None`, an `Opt` stays, a value
         * of a type with a nil (a class, `Any`, a nullable type) is `OptNil`, a box (`Int?` for `Int`) is `OptBox`, a plain value is `Some`. A box for a [u] with a nil is converted to it first
         * (P-788: a `String?` for `Any` is `rt.OptNil(rt.AnyOrNil(k))`).
         */
        private fun toOpt(a: IrExpression, u: IrType): GoExpr? {
            if (a is IrGetField && optFieldType(a) != null) return makeOpt(a, u)?.let { passedOpt(it, u) }
            return makeOpt(a, u)
        }

        private fun makeOpt(a: IrExpression, u: IrType): GoExpr? {
            if (a is IrConst && a.value == null) return none(a, u)
            val rt = Ident(imports.use(Templates.RT))
            val p = pos(a)
            // P-587: an `S?` where a `T?` is expected, `S : T`: the `rt.Opt` of the other type
            if (TypeMapper.isOpt(a.type)) return if (!boundedBy(TypeMapper.optBase(a.type), u)) expr(a) else Call(Selector(rt, "WidenOpt"), listOf(expr(a) ?: return null), targs = listOf(goType(a, u) ?: return null), pos = p)
            val g = goType(a, u) ?: return null
            if (a.type.isMarkedNullable() && boundedValue(a.type, u)) return exprAs(a, u)?.let { Call(Selector(rt, "OptNil"), listOf(it), pos = p) }
            val x = exprAs(a, if (a.type.isMarkedNullable() && !TypeMapper.hasNil(u)) a.type else u) ?: return null
            // P-487: the null that an inlined call left as its value (`xs.getOrNull(1)`, `run { null }`) is the null, whatever its IR is: `rt.OptBox(nil)` has no type
            if (x is Ident && x.name == "nil") return none(a, u)
            // P-394 (Q945): a typed value of another Go type than the interface [u] (`l` of a `Long` for `T? = Any?`) makes `rt.Some[any](l)`, not an `rt.Opt[int64]`
            val targs = if (GoTyping.isTyped(x) && !contradictsIface(a, x, u)) emptyList() else listOf(g)
            return when {
                a.type.isMarkedNullable() && TypeMapper.isBoxed(a.type) && !TypeMapper.hasNil(u) -> Call(Selector(rt, "OptBox"), listOf(x), pos = p)
                a.type.isMarkedNullable() || TypeMapper.hasNil(u) && TypeMapper.isNilable(a.type) -> Call(Selector(rt, "OptNil"), listOf(x), targs = targs, pos = p)
                else -> Call(Selector(rt, "Some"), listOf(x), targs = targs, pos = p)
            }
        }

        // ------------------------------------------------------------ nullable struct values (P-348, ADR-0055 phase 2)

        /**
         * P-348: the reads of an `rt.Opt[X]` declaration as the box `o.Ptr()` ([optPtr]) that [expr] made, by identity. The Go form of an expression of a type
         * [TypeMapper.isValueOpt] is the box of D12; [OptReads] takes the box back where the use takes the Opt itself (`o.IsNull()`, `o.Value()`, `o.Get()`, ...).
         * A lookup by identity only, never iterated.
         */
        private val optPtrs: MutableSet<GoExpr> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** P-348: the result temporaries of a tail `try` that are the function's named result ([tailTry]), with the Opt form of that result. A lookup only. */
        private val optAliases = java.util.IdentityHashMap<IrVariable, Boolean>()

        /** P-348: `o.Ptr()`, the box of the `rt.Opt[X]` value [g], remembered for [OptReads]. */
        private fun optPtr(g: GoExpr): GoExpr = Call(Selector(g, "Ptr", g.pos), pos = g.pos).also { optPtrs += it }

        /** P-348: true when the local [v] is an `rt.Opt[X]` ([TypeMapper.optVariable]); a local that a Go statement of its own declares (`v, ok := m[k]`) keeps its form, and the variable of an enum entry the box of the tables (P-865). */
        private fun optLocal(v: IrVariable): Boolean = optAliases[v] ?: (TypeMapper.optVariable(v) && v.symbol !in splitLookups && v.symbol !in tryCopies && v.symbol !in goFuncLocals && !boxTemporary(v) && !classes.isEntryValue(v))

        /**
         * P-348: a temporary of the lowerings that holds a box that is read (`_t2 := c.Next` of `c.next?.sum()`, a field of the class's own type, a list
         * element, the result of a generic `T` for `T = Segment?`) stays that box: an `rt.OptBox` copy would only add noise. A named local is always the Opt (the rule of the ticket).
         */
        private fun boxTemporary(v: IrVariable): Boolean {
            if (v.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE) return false
            val init = v.initializer ?: return false
            if (init is IrCall && optResultType(init)?.let { TypeMapper.isValueOpt(it.makeNullable()) } == true) return false // a generic `T?` result: its Opt
            return (init is IrGetValue || init is IrGetField || init is IrCall) && !optRead(init)
        }

        /** P-348: true when the Go type of the declaration [d] (a local, a parameter, a field, the result of a function) is `rt.Opt[X]`. */
        private fun optDecl(d: IrDeclaration): Boolean = when (d) {
            is IrVariable -> optLocal(d)
            is IrValueParameter -> TypeMapper.optParam(d)
            is org.jetbrains.kotlin.ir.declarations.IrField -> TypeMapper.optField(d)
            is IrFunction -> TypeMapper.optReturn(d)
            else -> false
        }

        /** P-380 (ADR-0056): `[256]bool`, the Go array of the fixed-size table [t] (its element type is the one of the slice the array type is otherwise). */
        private fun fixedType(e: IrElement, t: FixedArrays.Table): GoType? {
            val slice = goType(e, t.type) ?: return null
            if (slice !is GoType.Slice) { unsupported(e, "fixed-size array ${t.name} of the Go type ${TypeMapper.typeText(t.type)} (no slice)"); return null }
            return GoType.Array(BasicLit.int(t.size.toLong()), slice.elem)
        }

        override fun fixedZeroStore(s: IrSetField): Boolean = fixed.field(s.symbol.owner) != null && fixed.isZeroValue(s.value)

        /** The Kotlin type that the Go type of the declaration [d] is made of: its type, the result type of a function. */
        private fun declaredType(d: IrDeclaration): IrType? = when (d) {
            is IrValueDeclaration -> d.type
            is org.jetbrains.kotlin.ir.declarations.IrField -> d.type
            is IrFunction -> d.returnType
            else -> null
        }

        /** P-348: the Go type of the declaration [d]: `rt.Opt[X]` where [optDecl], else the Go type of its Kotlin type. */
        override fun declType(e: IrElement, d: IrDeclaration): GoType? {
            fixed.declared(d)?.let { return fixedType(e, it) }
            // P-419: the field of a ByteArray property of a class with struct tags is Go's `[]byte`
            if (d is org.jetbrains.kotlin.ir.declarations.IrField && classes.taggedBytes.isField(d)) return TaggedBytes.GO_BYTES
            val t = declaredType(d) ?: return null
            // P-875: a property holds `Unit` as a `T` of `Unit` does (D9)
            if (TypeMapper.isUnit(t) && (d is org.jetbrains.kotlin.ir.declarations.IrField || d is IrValueParameter)) return GoType.Struct()
            // P-487: the `rt.Opt[int]` of the `T?` that the member overrides
            optOverride(d)?.let { u -> return TypeMapper.optOf(u)?.also { imports.use(Templates.RT) } ?: goType(e, t) }
            if (optDecl(d)) return TypeMapper.optType(t)?.also { imports.use(Templates.RT) } ?: goType(e, t)
            return goType(e, t)
        }

        /** P-348: [e] as the value of the declaration [d] (a store into a local or field, an argument of a parameter, a returned result): converted to `rt.Opt[X]` where [optDecl]. */
        override fun exprInto(e: IrExpression, d: IrDeclaration): GoExpr? {
            val t = declaredType(d) ?: return exprAs(e, null)
            optOverride(d)?.let { u -> return passedOpt(toOpt(e, u) ?: return null, u) }
            val g = exprAs(e, t) ?: return null
            // P-419: a store into a `[]byte` field ([TaggedBytes]) is the `[]byte` view of the ByteArray (`b` itself for the view `rt.Int8s(b)` of one)
            if (d is org.jetbrains.kotlin.ir.declarations.IrField && classes.taggedBytes.isField(d)) return goCalls.bytesOf(g, g.pos)
            if (!optDecl(d)) return g
            // a declaration of the non-null `X` that is the Opt of another one (the tail `try`'s temporary of a `Segment?` result, [optAliases]): the value
            return if (t.isMarkedNullable()) intoOpt(g, t) else Call(Selector(Ident(imports.use(Templates.RT), g.pos), "Some", g.pos), listOf(g), pos = g.pos)
        }

        /**
         * P-348: the box [g] (a Go value of the Kotlin type [t], [TypeMapper.isValueOpt]) as the `rt.Opt[X]` it goes into: the Opt that [optPtr] boxed is itself,
         * `rt.Ptr(v)` is `rt.Some(v)`, `nil` is `rt.None[X]()`, the box of a cast from `Any` (`rt.AsPtrOrNil`, `rt.AsPtrOrNilCast`) the Opt form of the same cast,
         * anything else `rt.OptBox(g)` (null for nil, the value of the box: no allocation either way).
         */
        private fun intoOpt(g: GoExpr, t: IrType): GoExpr {
            if (g in optPtrs) return ((g as Call).fn as Selector).x
            val p = g.pos
            val rt = imports.use(Templates.RT)
            fun rtCall(name: String, args: List<GoExpr>, targs: List<GoType> = emptyList()) = Call(Selector(Ident(rt, p), name, p), args, targs = targs, pos = p)
            if (g is Ident && g.name == "nil") return TypeMapper.map(t.makeNotNull())?.let { rtCall("None", emptyList(), listOf(it)) } ?: rtCall("OptBox", listOf(g))
            val call = g as? Call
            val fn = call?.fn as? Selector
            if (call != null && fn != null && !call.ellipsis && (fn.x as? Ident)?.name == rt) when (fn.sel) {
                "Ptr" -> if (call.args.size == 1) return rtCall("Some", call.args, call.targs)
                "AsPtrOrNil" -> if (call.args.size == 1) return rtCall("AsOpt", call.args, call.targs)
                "AsPtrOrNilCast" -> if (call.args.size == 2) return rtCall("AsOptCast", call.args, call.targs)
            }
            return rtCall("OptBox", listOf(g))
        }

        /** True for a read [e] whose Go value is the `rt.Opt[X]` of its declaration (P-348): a local or parameter, a field, the call of a function with that result. */
        private fun optRead(e: IrExpression): Boolean = when (e) {
            is IrGetValue -> when (val d = e.symbol.owner) {
                is IrVariable -> optLocal(d)
                is IrValueParameter -> TypeMapper.optParam(d)
                else -> false
            }
            is IrGetField -> TypeMapper.optField(e.symbol.owner)
            // P-865: in the body of an enum entry the property is its variable, a box also where its getter is an Opt
            is IrCall -> TypeMapper.optReturn(e.symbol.owner) && !goCalls.handles(e.symbol.owner) && classes.fieldRead(e)?.let(TypeMapper::optField) != false
            else -> false
        }

        /** True for a function whose `T?` parameters and result are `rt.Opt`: a function or member of the user's code (an intrinsic or a library function has its own types). */
        private fun optCallee(f: IrFunction): Boolean = Builtins.intrinsic(f) == null && (f.fileOrNull in userFiles || classes.isMember(f))

        /** The argument [a] of a parameter declared [declared]: a `T?` is an `Opt` of the type that [subst] makes of `T`, any other is converted to the instantiated type. */
        private fun argAs(a: IrExpression, declared: IrType, subst: Map<IrTypeParameterSymbol, IrType>, user: Boolean = true): GoExpr? =
            if (user && TypeMapper.isOpt(declared)) toOpt(a, if (subst.isEmpty()) TypeMapper.optBase(declared) else TypeMapper.optBase(declared).substitute(subst))
            else exprAs(a, TypeMapper.instantiate(declared, subst))

        /** The call [g] of [c], whose declared result is a `T?`, read as the Kotlin type of the call: the value (`Value`) where `T` has a nil, else the box (`Ptr`) (Q112). */
        private fun optResult(c: IrCall, g: GoExpr): GoExpr {
            return optValue(g, optResultType(c) ?: return g)
        }

        /** The `rt.Opt[u]` [g] read as the Kotlin type `u?`: `g.Value()` where `u` has a nil, else the box `g.Ptr()`. */
        private fun optValue(g: GoExpr, u: IrType): GoExpr {
            // P-348: the box of a struct value (`T?` for `T = Segment`) is the read of an Opt like any other ([optPtr])
            val read = if (!TypeMapper.hasNil(u) && TypeMapper.isValueOpt(u.makeNullable())) optPtr(g) else Call(Selector(g, if (TypeMapper.hasNil(u)) "Value" else "Ptr", g.pos), pos = g.pos)
            TypeMapper.typeArgument(u)?.let { optValues[read] = g to it }
            return read
        }

        // ------------------------------------------------------------ overrides of a member with a `T?` for one type argument (P-487, Q1222)

        /** P-487: the `rt.Opt[U]` reads that [optValue] made, by identity: the Opt and its Go type argument ([passedOpt]). A lookup only, never iterated. */
        private val optValues = java.util.IdentityHashMap<GoExpr, Pair<GoExpr, GoType>>()

        /** P-487: the result temporaries of a tail `try` that are the named result of a function whose result is [TypeMapper.optOverride], with that `U`. A lookup only. */
        private val optOverrides = java.util.IdentityHashMap<IrVariable, IrType>()

        /** P-487: the `U` of the `rt.Opt[U]` that the declaration [d] (a parameter, the result of a function) has because it overrides a `T?` ([TypeMapper.optOverride]), or null. */
        private fun optOverride(d: IrDeclaration): IrType? = when (d) {
            is IrVariable -> optOverrides[d]
            is IrValueParameter -> TypeMapper.optOverride(d)
            is IrFunction -> TypeMapper.optOverride(d)
            else -> null
        }

        /**
         * P-487: the read [g] of a parameter of the Go type `rt.Opt[u]` as the Kotlin type [t]: the `u?` of [optValue], and the value itself where the IR reads it as not null.
         * Where the use only looks at the box (`x == null`, a smart cast, `x!!`), [OptReads] reads the Opt: `x.IsNull()`, `x.Value()`, `x.Get()`.
         */
        private fun optOverrideRead(g: GoExpr, u: IrType, t: IrType): GoExpr {
            if (t.isMarkedNullable()) return optValue(g, u).also { if (!TypeMapper.hasNil(u) && it !in optPtrs) { optPtrs += it; optBoxes += it } }
            val value = Call(Selector(g, "Value", g.pos), pos = g.pos)
            return if (TypeMapper.isBoxed(u)) Star(value, g.pos) else value
        }

        // ------------------------------------------------------------ a function as a `fun interface` with a `T?` (P-491)

        /**
         * P-491: the function [arg] as the Go func type of the `fun interface` that the SAM conversion [e] makes of it. A `T?` in the method is an `rt.Opt[int]` there
         * (`type srcFunc[T any] func() rt.Opt[T]`), an `Int?` of a Kotlin function type a `*int`. A lambda is written with the types of the method, as an override is (P-487):
         * `srcFunc[int](func() rt.Opt[int] { return rt.Some(5) })`. Any other function value gets an adapter ([samAdapter]). A method without a `T?` takes the value itself,
         * widened where its Go func type differs (`Fmt<String>(g)` with `g: (Any) -> String`).
         */
        private fun samValue(e: IrTypeOperatorCall, arg: IrExpression): GoExpr? {
            val type = e.typeOperand as? IrSimpleType ?: return expr(arg)
            // P-661: `Comparator<Int>(f)` of an `f: (Any?, Any?) -> Int`
            if (TypeMapper.isComparator(type) && funcParts(arg.type)?.size == 3) {
                val t = (type.arguments.firstOrNull() as? IrTypeProjection)?.type ?: return expr(arg)
                val view = ((arg.type as IrSimpleType).classifier as IrClassSymbol).typeWith(t, t, funcParts(arg.type)!!.last())
                return if (funcWidens(arg.type, view)) funcWiden(arg, view) else expr(arg)
            }
            val c = TypeMapper.userClass(type) ?: return expr(arg)
            val m = classes.samMethod(c)?.takeIf { !it.isSuspend } ?: return expr(arg)
            val map = HashMap<IrTypeParameterSymbol, IrType>()
            for ((i, tp) in c.typeParameters.withIndex()) map[tp.symbol] = (type.arguments.getOrNull(i) as? IrTypeProjection)?.type ?: return expr(arg)
            val regular = m.parameters.filter { it.kind == IrParameterKind.Regular }
            if (funcParts(arg.type)?.size != regular.size + 1) return expr(arg)
            val opts = regular.map { p -> (if (TypeMapper.isOpt(p.type)) TypeMapper.optBase(p.type) else TypeMapper.optOverride(p))?.substitute(map) }
            val result = (if (TypeMapper.isOpt(m.returnType)) TypeMapper.optBase(m.returnType) else TypeMapper.optOverride(m))?.substitute(map)
            // the types of the method as a Kotlin function type has them
            val function = (arg.type as IrSimpleType).classifier as IrClassSymbol
            // P-662: the func type of an `Act<Unit>` whose method returns `T` is `func() struct{}`
            val inst = (TypeMapper.instantiate(function.typeWith(regular.map { it.type } + m.returnType), map) as IrSimpleType).arguments.map { (it as IrTypeProjection).type }
            val seen = regular.indices.map { i -> opts[i]?.makeNullable() ?: inst[i] } + (result?.makeNullable() ?: inst.last())
            val view = function.typeWith(seen)
            fun widened(): GoExpr? = if (funcWidens(arg.type, view)) funcWiden(arg, view) else expr(arg)
            if (result == null && opts.all { it == null }) return widened()
            (arg as? IrFunctionExpression)?.function?.let { f ->
                val own = f.parameters.filter { it.kind == IrParameterKind.Regular || it.kind == IrParameterKind.ExtensionReceiver }
                val same = own.indices.all { i -> TypeMapper.map(own[i].type).let { it != null && it == (opts[i]?.let(TypeMapper::optValueType) ?: TypeMapper.map(seen[i])) } } &&
                    if (result != null) TypeMapper.map(f.returnType.makeNullable()).let { it != null && it == TypeMapper.optValueType(result) } else TypeMapper.map(f.returnType) == TypeMapper.map(seen.last())
                if (!same) return@let
                for ((i, p) in own.withIndex()) opts[i]?.let { TypeMapper.samOpt(p, it) }
                result?.let { TypeMapper.samOpt(f, it) }
                return expr(arg)
            }
            return samAdapter(arg, view, opts, result, widened() ?: return null)
        }

        /**
         * P-491: the function value [value] (the Go form of [arg] as the Kotlin function type [view]) as the func type of a method whose parameters and result are `rt.Opt`s:
         * `func(p0 rt.Opt[int]) bool { return isOne(p0.Ptr()) }`. Kotlin evaluates the function once, at the conversion: a function of the program and a `val` are named in
         * the adapter, any other value is the argument of the closure that makes it.
         */
        private fun samAdapter(arg: IrExpression, view: IrType, opts: List<IrType?>, result: IrType?, value: GoExpr): GoExpr? {
            val p = pos(arg)
            val rt = imports.use(Templates.RT)
            val plain = (goType(arg, view) as? GoType.Func) ?: return null
            val stable = value is Ident && (arg is IrFunctionReference || arg is IrGetValue && (arg.symbol.owner as? IrVariable)?.isVar != true) && plain.sig.params.indices.none { value.name == "p$it" }
            fun opt(u: IrType): GoType? = TypeMapper.optOf(u).also { if (it == null) goType(arg, u) }
            val params = plain.sig.params.mapIndexed { i, prm -> Param("p$i", opts[i]?.let { opt(it) ?: return null } ?: prm.type) }
            val results = if (result != null) listOf(Param(null, opt(result) ?: return null)) else plain.sig.results
            val call = Call(if (stable) value else Ident("f", p), params.mapIndexed { i, prm -> Ident(prm.name!!, p).let { x -> opts[i]?.let { u -> optValue(x, u) } ?: x } }, pos = p)
            val stmt: GoStmt = when {
                result != null -> Return(listOf(Call(Selector(Ident(rt, p), if (TypeMapper.hasNil(result)) "OptNil" else "OptBox", p), listOf(call), pos = p)), p)
                results.isEmpty() -> ExprStmt(call, p)
                else -> Return(listOf(call), p)
            }
            val sig = Signature(params, results)
            val adapter = FuncLit(sig, Block(listOf(stmt), p), p)
            if (stable) return adapter
            return Call(FuncLit(Signature(listOf(Param("f", plain)), listOf(Param(null, GoType.Func(sig)))), Block(listOf(Return(listOf(adapter), p)), p), p), listOf(value), pos = p)
        }

        override fun optOverrideOf(getter: IrFunction, field: GoExpr): GoExpr {
            if (ownOptField(getter)) return field
            // P-865: the box of an enum's table as the result of the member it overrides
            if (TypeMapper.optReturn(getter)) return intoOpt(field, getter.returnType)
            val u = TypeMapper.optOverride(getter) ?: return field
            return Call(Selector(Ident(imports.use(Templates.RT), field.pos), if (TypeMapper.hasNil(u)) "OptNil" else "OptBox", field.pos), listOf(field), pos = field.pos)
        }

        override fun optOverrideValue(p: IrValueParameter, v: GoExpr): GoExpr =
            if (ownOptField(p.parent)) v else if (TypeMapper.optParam(p)) optPtr(v) else TypeMapper.optOverride(p)?.let { u -> optValue(v, u) } ?: v

        /** P-487: true when the field of the property of the accessor [accessor] is an `rt.Opt[X]` itself (a nullable struct value, P-348). */
        private fun ownOptField(accessor: Any): Boolean = (accessor as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.backingField?.let(TypeMapper::optField) == true

        /** P-487: the reads in [optPtrs] whose value is no Go struct: [OptReads] leaves their `==` as it is (`rt.EqVal(x.Ptr(), 3)`: an untyped constant has no `rt.Some(3)` of a `Long`). */
        private val optBoxes: MutableSet<GoExpr> = java.util.Collections.newSetFromMap(java.util.IdentityHashMap())

        /** P-487: the Opt [g] that [toOpt] made for the type argument [u]: `rt.OptBox(o.Ptr())` and `rt.OptNil(o.Value())` of an Opt `o` of the same Go type are `o` (`return s.Next()`). */
        private fun passedOpt(g: GoExpr, u: IrType): GoExpr {
            val name = (((g as? Call)?.fn as? Selector)?.takeIf { (it.x as? Ident)?.name == imports.use(Templates.RT) } ?: return g).sel
            if (name != "OptBox" && name != "OptNil") return g
            val (o, type) = optValues[g.args.singleOrNull() ?: return g] ?: return g
            return if (type == TypeMapper.typeArgument(u)) o else g
        }

        /** The `T` of the call [c] whose declared result is a `T?` that [optResult] reads, or null for any other call. */
        private fun optResultType(c: IrCall): IrType? {
            val callee = optDeclaration(c.symbol.owner)
            val declared = callee.returnType
            // P-487: the member has the `rt.Opt[U]` of the member it overrides (not the read of the field of a property, which has the property's own type)
            if (!TypeMapper.isOpt(declared)) TypeMapper.optOverride(c.symbol.owner)?.let { u ->
                return if (classes.fieldRead(c)?.let { !TypeMapper.optField(it) } == true) null else u.substitute(substitution(c, c.symbol.owner))
            }
            if (!TypeMapper.isOpt(declared) || TypeMapper.isOpt(c.type) || !optCallee(callee)) return null
            // P-480 (Q1183): the member of the erased interface (`b.OptAny()` of a `Box<*>`) returns the value or nil as an `any` already
            if (c.arguments.getOrNull(0)?.type?.let { TypeMapper.hasErasedInterface(it) } == true && c.symbol.owner.dispatchReceiverParameter != null) return null
            return TypeMapper.optBase(declared).substitute(substitution(c, callee))
        }

        /**
         * The `T` of the read [e] of a field declared `T?` where the type of the read is that of the instance, or null: the default of `copy` (`b = this.b`) at a call with a
         * `q: Q<Int>` (P-551) reads the `rt.Opt[int]` as the `Int?`, as [optResultType] does for the getter.
         */
        private fun optFieldType(e: IrGetField): IrType? {
            val field = e.symbol.owner
            if (!TypeMapper.isOpt(field.type) || TypeMapper.isOpt(e.type)) return null
            val owner = field.parent as? IrClass ?: return null
            val receiver = e.receiver?.type?.let { generics.supertypeOf(it, owner) } as? IrSimpleType ?: return null
            val i = owner.typeParameters.indexOf(TypeMapper.typeParameter(field.type)).takeIf { it >= 0 } ?: return null
            return typeArgOf(receiver, i)
        }

        /** `rt.Zero[T]()`: the zero value of the type parameter [t], Kotlin's `null` of a `T?` (S3-13, ADR-0003). */
        private fun zero(at: IrElement, t: IrType): GoExpr? =
            goType(at, t)?.let { Call(Selector(Ident(imports.use(Templates.RT)), "Zero"), emptyList(), targs = listOf(it), pos = pos(at)) }

        /** `rt.Ptr(v)`: the box of a value that goes where a nullable one is expected; an untyped constant gets its type argument unless Go's default type is the right one. */
        private fun box(e: IrExpression, expected: IrType): GoExpr? {
            val elem = TypeMapper.boxedElem(expected) ?: return null
            val v = expr(e) ?: return null
            if (e.boxedInPlace == true && (v is Ident || v is Selector)) return Unary("&", v, pos(e)) // P-816
            val natural = TypeMapper.fqName(e.type) in TypeMapper.CONST_DEFAULTS || GoTyping.isTyped(v)
            return Call(Selector(Ident(imports.use(Templates.RT)), "Ptr"), listOf(v), targs = if (natural) emptyList() else listOf(elem), pos = pos(e))
        }

        /**
         * A whole-value read that `MutableLists` models as a borrow (P-23): the text, equality or hash of the list. A private list is its bare
         * slice there, which `rt.ToString` / `rt.Equals` / `rt.HashCode` accept like a boxed one; any other read of a private list is rejected by [expr].
         */
        private fun wholeRead(e: IrExpression): GoExpr? {
            val inner = if (e is IrTypeOperatorCall && e.operator == IrTypeOperator.IMPLICIT_CAST) e.argument else e
            if (inner is IrGetValue && lists.isPrivate(inner.symbol)) return local(inner, inner.symbol.owner)?.let { Ident(it, pos(inner)) }
            return expr(e)
        }

        /** An argument of an intrinsic: the slice of a `MutableList`, otherwise the plain expression. */
        private fun sliceOrExpr(a: IrExpression): GoExpr? = if (TypeMapper.isMutableList(a.type)) listValue(a) else expr(a)

        /**
         * The Go slice a list expression stands for, which is also the assignable place of a `MutableList`: a private local is its own
         * variable, a fresh list is the slice literal itself, any other `MutableList` expression (a `*[]T`) is dereferenced.
         */
        private fun listValue(e: IrExpression): GoExpr? {
            if (e is IrGetValue && lists.isPrivate(e.symbol)) return local(e, e.symbol.owner)?.let { Ident(it, pos(e)) }
            val g = expr(e) ?: return null
            if (!TypeMapper.isMutableList(e.type)) return g
            // `&[]T{...}`, or the `rt.Ptr(append(...))` of a list that a call makes (`toMutableList()`, P-197): the slice inside
            if (MutableLists.isFresh(e)) IntrinsicCodegen.boxedSlice(g, imports.use(Templates.RT))?.let { return it }
            // P-340 (Q793): the slice of a Go field or variable (`&r.Env`) that may be nil, read as a list that may reach a nullable place: the empty slice for nil
            if (goNil.needsDeref(e)) return Call(Selector(Ident(imports.use(Templates.RT)), "OrEmpty"), listOf(Star(g, pos(e))), pos = pos(e))
            return Star(g, pos(e))
        }

        /** `NewX(args)` for a class of the user's code (S3-01); `IntArray(n)` and friends are `@GoIntrinsic` constructors (S2-06). */
        private fun constructorCall(c: IrConstructorCall): GoExpr? {
            val ctor = c.symbol.owner
            if (classes.handlesConstructor(c)) return classes.constructorCall(c)
            if (GoStub.isStubClass(ctor.parentAsClass)) return goCalls.constructor(c)
            val spec = Builtins.intrinsic(ctor) ?: run { unsupported(c, "constructor call of ${ctor.parentAsClass.name} (a class outside of user code)"); return null }
            return expandIntrinsic(c, c.arguments, ctor, spec, pos(c))?.value
        }

        private fun omitted(c: IrFunctionAccessExpression, callee: IrFunction, i: Int) {
            // P-810: the frontend of Kotlin 2.5 leaves the contexts out in `x[i] += v` (kotlinc fails to compile it for the JVM as well); `x[i]++` has them
            if (callee.parameters.any { it.origin == GoktOrigins.CONTEXT_PARAMETER }) unsupported(c, "Kotlin passes no context to '${callee.name}' in an assignment such as x[i] += v; write x[i] = x[i] + v")
            else unsupported(c, "call of ${callee.name} without an argument for parameter '${callee.parameters.getOrNull(i)?.name}' (no default value could be filled in)")
        }

        /** A call of a user function (top-level or local): positional arguments, a trailing `vararg` as a Go variadic (S1-06). */
        /**
         * A call of a `@Throws` function (P-39): in the Go package of the function the body (it panics like any Kotlin function); from another package the wrapper, whose `error` is
         * thrown again as it is (`rt.Must(core.ParseUser(s))`). Null after a diagnostic.
         */
        private fun throwsCall(c: IrCall, callee: IrSimpleFunction, p: SourcePos?): GoExpr? {
            val body = names.throwsBody(callee) ?: return null
            if (names.inCurrentPackage(callee)) return userCall(c, callee, body, p)
            val call = userCall(c, callee, topLevel(c, callee), p) ?: return null
            return GoThrows.rethrow(imports.use(Templates.RT), call, throwsResults(callee), p, if (callee.isSuspend) signature(callee) else null)
        }

        /** The number of Go results of the body of the `@Throws` function [callee] (without the wrapper's `error`): 0, 1, or the values of its pair results (P-363). */
        override fun throwsResults(callee: IrSimpleFunction): Int = PairResults.of(callee)?.results ?: if (TypeMapper.isNoResult(callee.returnType)) 0 else 1

        private fun userCall(c: IrCall, callee: IrSimpleFunction, name: String?, p: SourcePos?, target: GoExpr? = null): GoExpr? {
            if (name == null) return null
            val args = callArgs(c, callee, p) ?: return null
            val targs = if (callee.typeParameters.isEmpty()) emptyList() else {
                val given = c.typeArguments.map { it ?: run { unsupported(c, "call of ${callee.name} without all its type arguments"); return null } }
                typeArguments(c, callee, callee.typeParameters, given, args) ?: return null
            }
            return Call(target ?: QualifiedName.expr(name), args.args, ellipsis = args.ellipsis, targs = targs, pos = p)
        }

        /**
         * The type parameters of the callee that this call instantiates, with their arguments: those of the function, of the class for a constructor, and
         * of the class of the receiver for a member of a generic class. The declared parameter types mention them; the caller needs the instantiated ones.
         */
        private fun substitution(c: IrFunctionAccessExpression, callee: IrFunction): Map<IrTypeParameterSymbol, IrType> {
            val map = HashMap<IrTypeParameterSymbol, IrType>() // lookups only
            val tps = if (callee is IrConstructor) callee.parentAsClass.typeParameters + callee.typeParameters else callee.typeParameters
            for ((i, tp) in tps.withIndex()) c.typeArguments.getOrNull(i)?.let { map[tp.symbol] = it }
            val owner = callee.parent as? IrClass
            if (callee is IrSimpleFunction && owner != null && owner.typeParameters.isNotEmpty()) {
                val sup = c.arguments.getOrNull(0)?.type?.let { receiverAs(it, owner) } as? IrSimpleType
                if (sup != null) for ((i, tp) in owner.typeParameters.withIndex()) (sup.arguments.getOrNull(i) as? IrTypeProjection)?.type?.let { map[tp.symbol] = it }
            }
            return map
        }

        override fun typeArguments(c: IrFunctionAccessExpression, callee: IrFunction, tparams: List<IrTypeParameter>, targs: List<IrType>, args: GoArgs, receiver: Pair<IrExpression, GoExpr>?): List<GoType>? {
            if (tparams.isEmpty()) return emptyList()
            if (targs.size != tparams.size) { unsupported(c, "call of ${callee.name} without all its type arguments"); return null }
            for ((i, tp) in tparams.withIndex()) TypeMapper.argumentProblem(tp, targs[i])?.let { unsupported(c, it); return null }
            // P-720: `f(null)` of a `T : Sh?` infers `T = Nothing?`, whose Go type `any` does not satisfy the constraint: the type argument is the bound
            @Suppress("NAME_SHADOWING")
            val targs = targs.mapIndexed { i, t -> if (t.classFqName?.asString() == "kotlin.Nothing") StdlibBounds.constraintType(tparams[i]) ?: t else t }
            val goTargs = targs.map { t -> TypeMapper.typeArgument(t) ?: run { unsupported(c, TypeMapper.keyProblem(t) ?: TypeMapper.genericProblem(t) ?: "type argument ${TypeMapper.typeText(t)}"); return null } }
            // Go infers a type argument from an argument whose Go type is exactly the instantiated parameter type: not from an untyped constant of a type
            // that Go would not default to, a value that is converted on the way (a class passed as its interface) or a parameter that does not mention it
            val subst = tparams.map { it.symbol }.zip(targs).toMap()
            val evidence = ArrayList<Triple<IrType, IrType, GoExpr>>()
            if (receiver != null) callee.dispatchReceiverParameter?.let { evidence += Triple(it.type, receiver.first.type, receiver.second) }
            var next = firstValueArg(callee) // P-396 (Q950): the `ctx` of a suspend callee is no evidence
            for ((i, p) in callee.parameters.withIndex()) {
                if (p.kind != IrParameterKind.Regular && p.kind != IrParameterKind.ExtensionReceiver) continue
                if (p.varargElementType != null) {
                    if (i == callee.parameters.lastIndex) break
                    // P-428: a vararg that is not the last parameter is one Go argument, the slice of the instantiated element type ([notLastVararg]), or the array value
                    val a = c.arguments.getOrNull(i)
                    evidence += Triple(p.type, if (a is IrVararg || a == null) p.type.substitute(substitution(c, callee)) else a.type, args.args.getOrNull(next++) ?: break)
                    continue
                }
                val a = c.arguments.getOrNull(i) ?: break
                evidence += Triple(p.type, a.type, args.args.getOrNull(next++) ?: break)
            }
            fun same(a: IrType, b: IrType): Boolean = TypeMapper.map(a)?.let { it == TypeMapper.map(b) } == true
            val inferred = tparams.all { tp ->
                evidence.any { (declared, actual, go) ->
                    generics.mentionsInGo(declared, tp) && namedInGo(declared, tp) && !TypeMapper.isOpt(declared) && (GoTyping.isTyped(go) || TypeMapper.fqName(actual) in TypeMapper.CONST_DEFAULTS) && same(declared.substitute(subst), actual)
                }
            }
            // P-394 (Q945): Go infers from every typed argument and finds no interface in an `int64` or a `*Circle`: one that goes to a parameter `T` instantiated with an
            // interface (`addTo(xs, l)` with `xs: MutableList<Any>`) contradicts what the others agree on, so the type arguments stay (`AddTo[any](xs, l)`)
            return if (inferred && targs.none { TypeMapper.isUnit(it) } && !contradictsInference(c, callee, tparams.map { it.symbol }.toSet(), subst, args)) emptyList() else goTargs
        }

        override fun baseTypeArguments(c: IrDelegatingConstructorCall, args: GoArgs): List<GoType>? {
            val ctor = c.symbol.owner
            val tparams = ctor.parentAsClass.typeParameters
            if (tparams.isEmpty() || !contradictsInference(c, ctor, tparams.map { it.symbol }.toSet(), substitution(c, ctor), args, ofBase = true)) return emptyList()
            return tparams.mapIndexed { i, tp ->
                val t = c.typeArguments[i] ?: run { unsupported(c, "constructor call of ${ctor.parentAsClass.name} without all its type arguments"); return null }
                TypeMapper.argumentProblem(tp, t)?.let { unsupported(c, it); return null }
                TypeMapper.typeArgument(t) ?: run { unsupported(c, TypeMapper.keyProblem(t) ?: TypeMapper.genericProblem(t) ?: "type argument ${TypeMapper.typeText(t)}"); return null }
            }
        }

        /**
         * P-781: false when [declared] is an interface or open class of the program whose Go interface has no method with the type parameter [tp] in it (`sealed class Res<out T>`): Go infers from
         * the methods of two interfaces, so `show(r)` of a `fun <T> show(r: Res<T>)` is `Show[int](r)`.
         */
        private fun namedInGo(declared: IrType, tp: IrTypeParameter): Boolean {
            val c = ProgramGenerics.instantiated(declared) ?: return true
            return c.typeParameters.indices.any { i -> ProgramGenerics.argument(declared, i)?.let { generics.mentions(it, tp) } == true && widened.inSignatures(c, i) }
        }

        /** The index in the Go arguments of [callArgs] of the first Kotlin value argument of [callee]: 1 after the `ctx` of a suspend function, else 0. */
        private fun firstValueArg(callee: IrFunction): Int = if (callee is IrSimpleFunction && callee.isSuspend) 1 else 0

        /**
         * P-394 (Q945): true when an argument of [c] that Go infers a type argument from has a Go type other than the interface its parameter `T` (one of [tparams]) is
         * instantiated with ([contradictsIface]): the argument of a `v: T`, or each element of a `vararg vs: T` without a spread. A parameter type that only mentions `T`
         * (`MutableList<T>`) is converted to the instantiated type on the way where the Go types differ ([argAs]: `rt.WidenList[any](xs)`). [args] are the Go arguments
         * of [callArgs] (after the `ctx` of a suspend function). [ofBase] (P-786): in the call of an `init<Base>` a `T?` is none, it is `rt.Some[any](k)` already.
         */
        private fun contradictsInference(c: IrFunctionAccessExpression, callee: IrFunction, tparams: Set<IrTypeParameterSymbol>, subst: Map<IrTypeParameterSymbol, IrType>, args: GoArgs, ofBase: Boolean = false): Boolean {
            var next = firstValueArg(callee)
            for ((i, p) in callee.parameters.withIndex()) {
                if (p.kind != IrParameterKind.Regular && p.kind != IrParameterKind.ExtensionReceiver) continue
                val a = c.arguments.getOrNull(i)
                val elem = p.varargElementType
                if (elem == null) {
                    val go = args.args.getOrNull(next++) ?: return false
                    if (a != null && p.type.classifierOrNull in tparams && !(ofBase && TypeMapper.isOpt(p.type)) && contradictsIface(a, go, p.type.substitute(subst))) return true
                    continue
                }
                // P-428: a vararg that is not the last parameter is one Go argument, a slice of the instantiated element type ([notLastVararg]), which Go infers from as it is
                if (i != callee.parameters.lastIndex) { next++; continue }
                if (a !is IrVararg || args.ellipsis) return false // a spread is converted to the instantiated element type ([spreadSlice]); no element is no argument
                for (part in varargParts(a)) {
                    val go = args.args.getOrNull(next++) ?: return false
                    if (elem.classifierOrNull in tparams && contradictsIface(part.expr, go, elem.substitute(subst))) return true
                }
            }
            return false
        }

        /**
         * P-394 (Q945): true when [g], the Go of the argument [a], is a typed Go value (no untyped constant, no `nil`) whose Go type is not the interface that [to], the
         * instantiated type of its parameter, is in Go (`any` for `Any` / `Any?` / `Number`, `Shape` for an interface or open class): a `Long` (`int64`), a `*Circle`, another
         * interface (`Named` for a `Shape`), a function. Go infers a type parameter from such a value as its own type, never as the interface. The Go type of [a] is that of
         * its Kotlin type, or of the operand of an upcast to `Any` ([anyUpcastValue], `l as Any` is `l`). A value that [exprAs] converts to the interface by a call Go types
         * as such is none ([convertsToGoAny]: `rt.AnyOrNil(n)` of an `Int?`; `rt.IfaceOrNil[Named](t)` of a `Tag?`, `rt.BoxValue[Named](l)` of a `Label?`).
         */
        private fun contradictsIface(a: IrExpression, g: GoExpr, to: IrType): Boolean {
            if (!GoTyping.isTyped(g) || TypeMapper.isTypeParam(to) || TypeMapper.isBoxed(to)) return false
            if (a is IrTypeOperatorCall && a.operator == IrTypeOperator.SAM_CONVERSION) return true // P-491: the func type `srcFunc[int]`, not the `Src[int]` of its Kotlin type
            return hasOwnGoType(a, g, to)
        }


        override fun stubCall(c: IrCall, stubFn: IrSimpleFunction): GoExpr? = goCalls.call(c, stubFn)

        override fun callArgs(c: IrFunctionAccessExpression, callee: IrFunction, p: SourcePos?): GoArgs? = declaredArgs(c, optDeclaration(callee), p)

        /**
         * P-480: the declaration of the member [f] that a class inherits from a generic supertype with a `T?` in its signature: `Sub(4).get()` of `class Sub : Src<Int>()` calls
         * the Go method of `Src[int]`, whose `T?` is an `rt.Opt[int]`, while the inherited member of `Sub` has `Int?`. Any other function is itself.
         */
        private fun optDeclaration(f: IrFunction): IrFunction {
            if (f !is IrSimpleFunction || !f.isFakeOverride || !classes.isMember(f)) return f
            var d: IrSimpleFunction = f
            while (d.isFakeOverride) d = d.overriddenSymbols.firstOrNull { classes.isMember(it.owner) }?.owner ?: return f
            // P-662: `Sub(..).on { }` of a `class Sub : Base<Unit>()` with an inherited `fun on(f: () -> T)` is given a `func() struct{}`
            return if (TypeMapper.isOpt(d.returnType) || d.parameters.any { it.kind == IrParameterKind.Regular && TypeMapper.isOpt(it.type) } ||
                d.parameters.any { TypeMapper.hasFunctionOfTypeParam(it.type) } && f.parameters.any { hasNoResultFunction(it.type) }) d else f
        }

        /** True when [t] is or holds a function type without a Go result. */
        private fun hasNoResultFunction(t: IrType): Boolean = FuncTypes.isFunctionType(t) && funcParts(t)?.last()?.let(TypeMapper::isNoResult) == true ||
            (t as? IrSimpleType)?.arguments?.any { a -> (a as? IrTypeProjection)?.type?.let(::hasNoResultFunction) == true } == true

        private fun declaredArgs(c: IrFunctionAccessExpression, callee: IrFunction, p: SourcePos?): GoArgs? {
            val args = ArrayList<GoExpr>()
            if (callee is IrSimpleFunction && callee.isSuspend) args += suspendContext(c)
            var ellipsis = false
            val subst = substitution(c, callee)
            fun inst(t: IrType): IrType = TypeMapper.instantiate(t, subst)
            for ((i, param) in callee.parameters.withIndex()) {
                if (param.kind != IrParameterKind.Regular && param.kind != IrParameterKind.ExtensionReceiver) continue // the receiver of a member is the caller's business
                val a = c.arguments.getOrNull(i)
                val elem = param.varargElementType
                if (elem == null) {
                    if (a == null) { omitted(c, callee, i); return null }
                    // P-119 (Q470): a struct of a Go package that goes to an `any` parameter of a Go function is the value, as Go code passes it
                    if (TypeMapper.isAny(param.type) && (GoStub.ofFunction(callee) != null || GoStub.of(callee) != null) && sendsStructValue(a)) { args += structValue(a, param.type) ?: return null; continue }
                    // P-462: `f(::id)` is `F(Id)` where Go infers the type arguments of `Id`
                    if (goInfers(a, param.type, c, callee, i)) { args += inferredReference(a, inst(param.type)) ?: return null; continue }
                    // P-348: a `Segment?` parameter is `rt.Opt[Segment]`
                    // P-487: a parameter that overrides a `T?` is `rt.Opt[int]`
                    val u = TypeMapper.optOverride(param)
                    if (u != null) { args += passedOpt(toOpt(a, inst(u)) ?: return null, inst(u)); continue }
                    args += argAs(a, param.type, subst, optCallee(callee))?.let { if (TypeMapper.optParam(param)) intoOpt(it, param.type) else it } ?: return null
                    continue
                }
                if (i != callee.parameters.lastIndex) { args += notLastVararg(c, callee, param, a, subst, p) ?: return null; continue }
                if (a == null) continue // no element: an empty Go variadic
                // P-492: the member that `I by b` makes passes its own `vararg` parameter on, the array itself as Kotlin does: `b.All(xs...)`
                if (a is IrGetValue && delegatedVararg(a)) { args += expr(a) ?: return null; ellipsis = true; continue }
                if (a !is IrVararg) { unsupported(c, "these arguments of a `vararg` in this place"); return null }
                val parts = varargParts(a)
                when {
                    // P-221 (Q568): each element is converted to the element type as a single argument is ([argAs]): a box (`Int?`) given to an `Any?` element is its
                    // value or nil, a nil class pointer a nil interface, an `Int` given to an `Int?` element its box; P-219: a value of a type parameter that may be a box
                    // or a typed nil is Kotlin's `Any?` of it (`rt.Erase`)
                    parts.none { it.spread } -> for (part in parts) args += (if (goInfers(part.expr, elem, c, callee, i)) inferredReference(part.expr, inst(elem)) else null) ?: argAs(part.expr, elem, subst, optCallee(callee)) ?: return null
                    parts.size == 1 -> { // f(*arr) is f(arr...); Kotlin copies, so a callee that may write to its vararg gets `slices.Clone(arr)...` (Q51)
                        // P-224 (Q570): an array of another Go element type is converted, which is a copy already
                        val (spread, copied) = spreadSlice(parts[0].expr, inst(elem)) ?: return null
                        // P-308: a new array (`*xs.toTypedArray()`) is no other holder's: it needs no second copy
                        args += if (!copied && !newSlice(spread) && (varargs.mayWrite(callee, superCall(c)) || varargs.mayChange(callee, superCall(c), parts[0].expr))) Call(Selector(Ident(imports.use("slices")), "Clone"), listOf(spread), pos = p) else spread
                        ellipsis = true
                    }
                    else -> { args += sliceOf(a, GoType.Slice(goType(a, inst(elem)) ?: return null), p, inst(elem)) ?: return null; ellipsis = true }
                }
            }
            return GoArgs(args, ellipsis)
        }

        /** P-492: true for the read [a] of the `vararg` parameter of a member that the compiler made for `I by b`. */
        private fun delegatedVararg(a: IrGetValue): Boolean {
            val param = a.symbol.owner as? IrValueParameter ?: return false
            return param.varargElementType != null && (param.parent as? IrFunction)?.origin == IrDeclarationOrigin.DELEGATED_MEMBER
        }

        /**
         * P-428: the argument of the `vararg` parameter [param] of [callee] that is not its last one, a plain Go slice parameter: the slice literal of the elements
         * (`[]T{a, b}`, converted as the elements of a Go variadic are), `[]T{}` for none (never nil: an array the program makes is non-nil, P-325, ADR-0019), the spread
         * `*xs` as for a last vararg (a copy, `slices.Clone(xs)`, when the callee may write to it, Q51), several parts the new slice of [sliceOf]. An array value instead of
         * the elements (the temporary that [gokotlin.backend.lower.DefaultArgsLowering] moved the vararg into, the parameter that a `@GoOverloads` variant passes on) is
         * that array.
         */
        private fun notLastVararg(c: IrFunctionAccessExpression, callee: IrFunction, param: IrValueParameter, a: IrExpression?, subst: Map<IrTypeParameterSymbol, IrType>, p: SourcePos?): GoExpr? {
            val declared = param.varargElementType ?: return null
            val elem = TypeMapper.instantiate(declared, subst)
            val type = GoType.Slice(goType(c, elem) ?: return null)
            if (a == null) return CompositeLit(type, emptyList(), p)
            if (a !is IrVararg) return argAs(a, param.type, subst, optCallee(callee))
            val parts = varargParts(a)
            return when {
                // P-221 (Q568): each element is converted to the element type as for a Go variadic (a box given to an `Any?` element is its value or nil, ...)
                parts.none { it.spread } -> CompositeLit(type, parts.map { argAs(it.expr, declared, subst, optCallee(callee)) ?: return null }, p)
                parts.size == 1 -> {
                    val (spread, copied) = spreadSlice(parts[0].expr, elem) ?: return null
                    if (!copied && !newSlice(spread) && (varargs.mayWrite(callee, superCall(c)) || varargs.mayChange(callee, superCall(c), parts[0].expr))) Call(Selector(Ident(imports.use("slices")), "Clone"), listOf(spread), pos = p) else spread
                }
                else -> sliceOf(a, type, p, elem)
            }
        }

        /** True for `super.f(..)`. */
        private fun superCall(c: IrFunctionAccessExpression): Boolean = c is IrCall && c.superQualifierSymbol != null

        /** True for the constructors of `Pair`, `Triple` and `IndexedValue` and for `a to b`. */
        private fun isTupleMaker(f: IrFunction): Boolean =
            (f is IrConstructor && f.parentAsClass.kotlinFqName.asString().let { it == "kotlin.Pair" || it == "kotlin.Triple" || it == "kotlin.collections.IndexedValue" }) ||
                (f is IrSimpleFunction && f.name.asString() == "to" && f.parent is IrFile)

        private fun varargParts(v: IrVararg): List<VarargPart> =
            v.elements.map { if (it is IrSpreadElement) VarargPart(it.expression, true) else VarargPart(it as IrExpression, false) }

        /**
         * The elements of [v] as one Go slice of [type]: `[]T{a, b}`; with spreads `append(append([]T{a}, xs...), b)`, in source order
         * (a leading spread copies: `append([]T{}, xs...)`, so the result never aliases the spread array, and it is non-nil when `xs` is empty or nil, P-325:
         * `arrayOf(*xs)` is an array the program makes, which a nullable array must not read as `null`, ADR-0019). A null [v] is no element. Elements are converted to [elem],
         * the instantiated element type, and so is a spread of another Go element type ([spreadSlice], P-224: `rt.WidenList[any](xs)`, which is a copy itself).
         */
        private fun sliceOf(v: IrVararg?, type: GoType.Slice, p: SourcePos?, elem: IrType? = v?.varargElementType): GoExpr? {
            val parts = v?.let { varargParts(it) } ?: emptyList()
            var acc: GoExpr? = null
            var run = ArrayList<GoExpr>()
            fun flush() {
                if (run.isEmpty()) return
                acc = acc?.let { Call(Ident("append"), listOf(it) + run, pos = p) } ?: CompositeLit(type, run, p)
                run = ArrayList()
            }
            for (part in parts) {
                if (!part.spread) { run += (if (acc == null) inferredReference(part.expr, elem) else null) ?: exprAs(part.expr, elem) ?: return null; continue }
                val (g, copied) = (if (elem == null) expr(part.expr)?.let { it to false } else spreadSlice(part.expr, elem)) ?: return null
                flush()
                // P-224: a leading spread of another Go element type is converted into a new slice already, which needs no second copy; P-308: nor does a new array
                // (`*xs.toTypedArray()`), and `append` copies the elements of a later spread, so the copy of a list there is the list (`append([]T{a}, xs...)`)
                acc = if (acc == null && (copied || newSlice(g))) g else Call(Ident("append"), listOf(acc ?: CompositeLit(type, emptyList(), p), if (acc == null) g else copiedFrom(g) ?: g), ellipsis = true, pos = p)
            }
            flush()
            return acc ?: CompositeLit(type, emptyList(), p)
        }

        /**
         * P-271: a `vararg` argument as a value of its array type, which is what the inliner leaves of the vararg argument of an `inline` function (the initializer of the
         * temporary its parameter reads, `_t1 := []string{"a", "b"}`). The elements are [sliceOf] the element type (boxes, widening as for a call); Kotlin's array is always a
         * new one, so the single spread `*arr` is a copy too: `slices.Clone(arr)` (a spread of another Go element type is converted, which copies already, P-224).
         */
        private fun varargValue(v: IrVararg, p: SourcePos?): GoExpr? {
            val type = (goType(v, v.type) ?: return null) as? GoType.Slice ?: run { unsupported(v, "vararg of ${TypeMapper.typeText(v.type)} as a value"); return null }
            val single = varargParts(v).singleOrNull()
            if (single == null || !single.spread) return sliceOf(v, type, p)
            val (g, copied) = spreadSlice(single.expr, v.varargElementType) ?: return null
            return if (copied || newSlice(g)) g else Call(Selector(Ident(imports.use("slices")), "Clone"), listOf(g), pos = p)
        }

        /**
         * P-308 (GK-116): [g] is a slice that the expression itself makes, which no other holder sees: a slice literal `[]T{..}`, `make(..)`, or `append` to a slice literal
         * or to `[]T(nil)` (`append([]string{}, xs...)`, the copy of `xs.toTypedArray()`; `append` to a new slice is that slice or a newer one). The spread of such a slice
         * needs no copy of its own (Kotlin's spread copies so that the callee cannot change the caller's array; this array is nobody's).
         */
        override fun newSlice(g: GoExpr): Boolean = when {
            g is CompositeLit -> g.type is GoType.Slice
            g !is Call || g.fn !is Ident -> false
            (g.fn as Ident).name == "make" -> g.args.firstOrNull()?.let { it is TypeExpr && it.type is GoType.Slice } == true
            (g.fn as Ident).name == "append" -> g.args.firstOrNull()?.let { a -> newSlice(a) || (a is Conversion && a.type is GoType.Slice && (a.x as? Ident)?.name == "nil") } == true
            else -> false
        }

        /** P-308: the `xs` of the copy `append([]T{}, xs...)` (an empty slice literal), whose elements a spread into `append` reads as they are; null for any other expression. */
        private fun copiedFrom(g: GoExpr): GoExpr? {
            val c = g as? Call ?: return null
            if ((c.fn as? Ident)?.name != "append" || !c.ellipsis || c.args.size != 2) return null
            val base = c.args[0] as? CompositeLit ?: return null
            return if (base.type is GoType.Slice && base.elts.isEmpty()) c.args[1] else null
        }

        override fun spreadAs(e: IrExpression, elem: IrType): GoExpr? = spreadSlice(e, elem)?.let { (g, copied) -> if (copied) uncopied(g) else g }

        /**
         * P-320 (RW-15, Q765): the copy [g] that [spreadSlice] made (`rt.WidenList[any](...)`, `rt.PtrList(...)`, `rt.WidenStructList[...](...)`) of a slice that is itself a
         * fresh copy, `append([]T{}, xs...)` (what `toTypedArray()` is), as the copy of `xs`: `*ids.toTypedArray()` into `...any` is `rt.WidenList[any](ids)...`, one copy
         * instead of two. Only for a Go variadic ([spreadAs]): the copy of a nil `xs` is nil, where the copy of the copy was an empty slice; Go passes nil for no arguments
         * itself, while a Kotlin `vararg` parameter must not look like a null array. [g] as it is for any other shape.
         */
        private fun uncopied(g: GoExpr): GoExpr {
            val widen = g as? Call ?: return g
            val fn = widen.fn as? Selector ?: return g
            if (fn.sel !in setOf("WidenList", "WidenNilList", "WidenStructList", "WidenResultList", "PtrList") || (fn.x as? Ident)?.name != imports.use(Templates.RT) || widen.args.size != 1 || widen.ellipsis) return g
            val copy = widen.args[0] as? Call ?: return g
            if ((copy.fn as? Ident)?.name != "append" || !copy.ellipsis || copy.args.size != 2) return g
            val lit = copy.args[0] as? CompositeLit ?: return g
            if (lit.elts.isNotEmpty() || lit.type !is GoType.Slice) return g
            return widen.copy(args = listOf(copy.args[1]))
        }

        /**
         * P-224 (Q570): the spread `*arr` ([e], an `Array<A>`) given to a `vararg` of the element type [elem] (instantiated), as the Go slice that the variadic takes, and
         * whether that slice is a copy of the array. Kotlin's `Array<out B>` takes an `Array<A>` of a subtype `A`; a Go slice `[]A` is no `[]B` where the Go types differ,
         * so the elements are copied as a list is widened ([listWiden]): `rt.PtrList(arr)` of values that go into boxes (`Int` as `Int?`), `rt.WidenList[B](arr)`
         * into `Any` / an interface (a box is its value, P-222, also the box of a value class over a list or a map, P-228; a nil pointer the nil interface;
         * `rt.WidenStructList` of Go structs into a named Go empty interface, P-119). Elements that `rt.Widen` does not convert into an interface
         * ([elementWidenProblem]) have no such copy, nor have those of any other pair of Go types (`List<Int>` and `List<Any>`, P-871): a diagnostic.
         */
        private fun spreadSlice(e: IrExpression, elem: IrType): Pair<GoExpr, Boolean>? {
            val g = expr(e) ?: return null
            val a = (e.type as? IrSimpleType)?.takeIf { TypeMapper.fqName(it) == "kotlin.Array" }?.let { (it.arguments.singleOrNull() as? IrTypeProjection)?.type } ?: return g to false
            val ga = TypeMapper.map(a) ?: return g to false
            val gb = TypeMapper.map(elem) ?: return g to false
            val bounded = boundedValue(a, elem) // P-620: an `Array<S>` spread into `vararg T`; the spread is a copy in Kotlin too
            if (ga == gb || TypeMapper.isTypeParam(elem) && !bounded) return g to false
            val p = pos(e)
            val rtq = { name: String -> Selector(Ident(imports.use(Templates.RT)), name) }
            val iface = TypeMapper.isGoAny(elem) || TypeMapper.isInterface(elem)
            return when {
                !a.isMarkedNullable() && elem.isMarkedNullable() && a == elem.makeNotNull() && gb is GoType.Pointer && ga !is GoType.Pointer -> Call(rtq("PtrList"), listOf(g), pos = p) to true
                bounded -> Call(rtq("WidenList"), listOf(g), targs = listOf(gb), pos = p) to true
                resultWidens(a, elem) -> resultList(g, a, elem, e)?.let { it to true } // P-744
                // P-871: a slice of another element type is never assignable in Go (`[][]int` as `[][]any`); only a type parameter may still turn out to be the same type
                !iface && !(typeParamsInScope(elem) && funcWidens(a, elem)) && (mentionsTypeParam(a) || mentionsTypeParam(elem)) -> g to false
                iface && (TypeMapper.isGoAny(elem) || TypeMapper.isBoxed(a) || TypeMapper.isTypeParam(a) || !elementWidenProblem(a, elem)) ->
                    Call(rtq(if (structElements(a, elem)) "WidenStructList" else widenListFn(a, elem)), listOf(g), targs = listOf(gb), pos = p) to true
                else -> {
                    val way = if (TypeMapper.hasUnitResult(elem) && !TypeMapper.hasUnitResult(a)) UNIT_FUNCTIONS else "spread a copy: `*${mapText(a, elem, "xs")}.toTypedArray()`"
                    unsupported(e, "a spread of ${article(typeText(e.type, elem))} into a vararg of ${typeText(elem, a)} (the Go element types differ; $way)")
                    null
                }
            }
        }

        private fun arrayOp(c: IrCall, kind: CalleeKind.ArrayOp, p: SourcePos?): GoExpr? {
            val array = expr(c.arguments[0] ?: return null) ?: return null
            return when (kind.op) {
                "size" -> Call(Ident("len"), listOf(array), pos = p)
                "get" -> Index(array, listOf(expr(c.arguments[1] ?: return null) ?: return null), p)
                else -> { unsupported(c, "array store used as a value"); null }
            }
        }

        // ------------------------------------------------------------ string templates (S1-05)

        /** `"a $x ${y}"` and `s + x`: see [Templates]. */
        /** The qualifier of the package of an rt enum, imported. */
        private fun rtEnumPackage(type: IrType): String = TypeMapper.rtEnumQualifier(type).let { if (it == "rt") imports.use(Templates.RT) else it }

        private fun stringConcat(e: IrExpression, p: SourcePos?): GoExpr? {
            val parts = ArrayList<Templates.Part>()
            if (!templateParts(e, parts)) return null
            return Templates.concat(parts, p)
        }

        private fun templateParts(e: IrExpression, out: MutableList<Templates.Part>): Boolean {
            when {
                e is IrStringConcatenation -> return e.arguments.all { templateParts(it, out) }
                e is IrCall && Builtins.classify(e.symbol.owner, e.arguments.size) is CalleeKind.StringPlus ->
                    return templateParts(e.arguments[0] ?: return false, out) && templateParts(e.arguments[1] ?: return false, out)
                e is IrConst -> {
                    val text = GoConstants.literalText(e)
                    if (text == null) { unsupported(e, "constant ${TypeMapper.typeText(e.type)} in a string template"); return false }
                    if (BasicLit.hasLoneSurrogate(text)) { unsupported(e, "string constant with a lone surrogate (not valid UTF-8; Go strings are UTF-8)"); return false }
                    out += Templates.Part.Text(text)
                    return true
                }
            }
            val fq = (e.type as? IrSimpleType)?.classFqName?.asString()
            // P-515: `RegexOption` has a String() method that gives the name of the entry
            if (fq == "kotlin.text.RegexOption" && !TypeMapper.isBoxed(e.type)) { out += Templates.Part.Dynamic(Call(Selector(expr(e) ?: return false, "String"), emptyList(), pos = pos(e))); return true }
            // P-294: `Unit` (also a read of a `Unit` local) is the text `kotlin.Unit`
            if (e is IrGetObjectValue && TypeMapper.isUnit(e.type)) { out += Templates.Part.Text("kotlin.Unit"); return true }
            if (TypeMapper.isBoxed(e.type)) {
                out += Templates.Part.Dynamic(boxText(e, expr(e) ?: return false))
                return true
            }
            // a class or interface of the program prints its toString (S3-12)
            if (TypeMapper.userClass(e.type).let { it != null && it.kind != ClassKind.ENUM_CLASS }) {
                out += Templates.Part.Dynamic(objectText(e, expr(e) ?: return false) ?: return false)
                return true
            }
            // an exception prints `Kind: message` (S4-01): the run-time function (a null one is "null")
            if (TypeMapper.isException(e.type) || TypeMapper.isGoErrorValue(e.type) || TypeMapper.isTuple(e.type) || TypeMapper.isLazy(e.type) || TypeMapper.isUnit(e.type) || TypeMapper.isIndexedValue(e.type) || TypeMapper.isEntry(e.type)) { out += Templates.Part.Dynamic(Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(expr(e) ?: return false), pos = pos(e))); return true }
            // a value of a type parameter is printed at run time, as an `Any` is (ADR-0003)
            // P-416 (Q1020): a nil slice or map in it is null (`rt.ToStringNull`), as its equality reads it (P-405)
            if (TypeMapper.isTypeParam(e.type)) { out += Templates.Part.Dynamic(textOf(e, expr(e) ?: return false)); return true }
            // a collection prints `[a, b]` / `{k=v}` (P-10, Q169): the run-time function reads the slice or map
            // P-416 (Q1021): a nil element of a non-null element type (a `[][]string` that Go made) prints `[]` (textOf)
            if (TypeMapper.isCollection(e.type)) { out += Templates.Part.Dynamic(textOf(e, wholeRead(e) ?: return false)); return true }
            // a nullable collection prints `null` for a nil slice or map (ADR-0019), so does a nullable array (P-166)
            if (TypeMapper.isNullableCollection(e.type) || TypeMapper.isNullableArray(e.type)) { out += Templates.Part.Dynamic(textOf(e, expr(e) ?: return false)); return true }
            // P-214: an `Iterable`, nullable or not, prints as println prints it (argFor): rt.ToString of the rt.Iterable value, nil is "null"
            // P-506: and a linked map or set or a view of one (its String())
            if (TypeMapper.isIterable(e.type) || TypeMapper.isLinked(e.type) || TypeMapper.isLinkedView(e.type)) { out += Templates.Part.Dynamic(Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(expr(e) ?: return false), pos = pos(e))); return true }
            // P-211: every other value whose Go type is `any` (`Comparable<*>`, the value type of a mixed `mapOf("n" to 1, "s" to "x")`; `Any?`) is printed at run time
            // as an `Any` is: rt.ToString prints each value as Kotlin does, a box as its value, nil as "null"
            if (TypeMapper.isGoAny(e.type)) { out += Templates.Part.Dynamic(Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(expr(e) ?: return false), pos = pos(e))); return true }
            // P-462: a function value prints as it does in an `any` (`null`, or the text of rt.ToString)
            if (FuncTypes.isFunctionType(e.type)) { out += Templates.Part.Dynamic(functionText(e, expr(e) ?: return false)); return true }
            // P-433 (Q598, EV-012): a Go value with a `String() string` method prints it, as `x.toString()` does (goToString, P-240); a nullable one stays reported
            if (!e.type.isMarkedNullable()) e.type.classOrNull?.owner?.takeIf { GoStub.isStubClass(it) }?.let { cls ->
                goCalls.stringMethod(cls)?.let { m ->
                    out += Templates.Part.Dynamic(goCalls.stringOf(e, m) ?: return false)
                    return true
                }
            }
            // P-444: the generated `toString` of a data class prints every other Go value but a defined map, slice or func type at run time: its String(), a
            // defined number or string as its underlying value, a struct without String() as `Name@hash`, nil as "null"
            val generatedText = currentFn?.let { it.origin == IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER || it.origin == IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER } == true
            val goClass = if (generatedText) TypeMapper.classOf(if (e.type.isMarkedNullable()) e.type.makeNotNull() else e.type)?.takeIf { GoStub.isStubClass(it) && !GoStub.isContainer(it) } else null
            if (goClass != null) { out += Templates.Part.Dynamic(Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(expr(e) ?: return false), pos = pos(e))); return true }
            // P-571: a defined Go number, string, bool, array or complex number without a String method prints its value, as println does
            goValueText(e.type)?.let { text -> out += Templates.Part.Dynamic(text(expr(e) ?: return false, pos(e))); return true }
            // P-494: a nullable channel, iterator, sequence, ... (also in the message of `assertNull`) prints as println prints it
            if (e.type.isMarkedNullable() && (TypeMapper.isStdlibReference(e.type) || TypeMapper.isStringBuilder(e.type))) { out += Templates.Part.Dynamic(stdlibText(e, expr(e) ?: return false)); return true }
            if (e.type.isMarkedNullable() || fq == null) { unsupported(e, "nullable value ${TypeMapper.typeText(e.type)} in a string template (a nullable reference needs toString)"); return false }
            val g = expr(e) ?: return false
            // an enum prints its entry name (`Color.RED` -> "RED"): the String() method
            if (TypeMapper.isEnum(e.type)) { out += Templates.Part.Dynamic(Call(Selector(g, "String"), emptyList(), pos = pos(e))); return true }
            // an `Any` holds any of the types above: rt.ToString prints each one as Kotlin does (a Double `5.0`, a Stringer its String())
            if (fq == "kotlin.Any") { out += Templates.Part.Dynamic(Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(g), pos = pos(e))); return true }
            val text = Templates.toStringExpr(fq, g, pos(e), imports)
                ?: stdlibText(e, g).takeIf { TypeMapper.isStdlibReference(e.type) }
                ?: run { unsupported(e, "value of type ${TypeMapper.typeText(e.type)} in a string template (a type without a toString mapping: write the text yourself, or call a method that returns a String; for a Go type, go.fmt.sprint(x))"); return false }
            out += Templates.Part.Dynamic(text)
            return true
        }

        /** `rt.ToString` of a value of [TypeMapper.isStdlibReference]; a nil channel is not nil in an `any`, `rt.IfaceOrNil` makes it `null`. */
        private fun stdlibText(e: IrExpression, g: GoExpr): GoExpr {
            val p = pos(e)
            val rt = Ident(imports.use(Templates.RT))
            val value = if (e.type.isMarkedNullable() && TypeMapper.isChan(e.type)) Call(Selector(rt, "IfaceOrNil"), listOf(g), targs = listOf(GoType.Named(null, "any")), pos = p) else g
            return Call(Selector(rt, "ToString"), listOf(value), pos = p)
        }

        /**
         * A value of a class or interface of the program as the Go string that Kotlin prints (S3-12): an interface value (and an open class, whose
         * value is one) asks the value at run time (`rt.ToString`, which calls String() when there is one); a final class calls its `String()`,
         * a nullable one goes through the run-time function too, since its nil pointer is `null`. A class without a toString prints `ClassName@hash` (rt.ToString).
         */
        private fun objectText(e: IrExpression, g: GoExpr): GoExpr? {
            val p = pos(e)
            val c = TypeMapper.userClass(e.type) ?: return null
            fun rt(): Ident = Ident(imports.use(Templates.RT))
            return when {
                // no toString of its own: `ClassName@hash` is what rt.ToString prints (P-09, Q107)
                TypeMapper.isInterface(e.type) || (c.kind != ClassKind.INTERFACE && !classes.hasToString(c)) && !e.type.isMarkedNullable() -> Call(Selector(rt(), "ToString"), listOf(g), pos = p)
                e.type.isMarkedNullable() -> Call(Selector(rt(), "ToString"), listOf(Call(Selector(rt(), "IfaceOrNil"), listOf(g), targs = listOf(GoType.Named(null, "any")), pos = p)), pos = p)
                else -> Call(Selector(g, "String"), emptyList(), pos = p)
            }
        }

        /** Arguments of a call to a closure; an omitted argument (a default value) cannot happen there (function types have none). */
        /** The `ctx` that a call of a suspend function passes: the innermost one, a suspend lambda's own parameter shadows the outer one (ADR-0029, P-27). */
        private fun suspendContext(at: IrElement): GoExpr = ctxOverride?.let { Ident(it.name, pos(at)) } ?: Ident(GoNameRules.CTX, pos(at))

        /** The Go name that the suspend calls of the expression being printed pass as their `ctx` instead of `ctx` ([splicedSuspending]). */
        private var ctxOverride: Ident? = null

        /**
         * P-138 (Q443): `runSuspending(gctx) { userName(id) }` (the P-100 bridge `callSuspending(gctx, block)`) whose block is the one expression `userName(id)` is the call
         * with `gctx` as its context, `UserName(gctx, id)`, not `func(ctx context.Context) string { return UserName(ctx, id) }(gctx)`. Only when the context is a plain read
         * and every suspend call in the expression is one of the user's functions (an intrinsic template names `ctx` itself) and no literal is inside (it would shadow it).
         */
        private fun splicedSuspending(args0: List<IrExpression?>, callee: IrFunction): Expansion? {
            if (callee.name.asString() != "callSuspending" || (callee.parent as? IrFile)?.packageFqName?.asString() != "gokotlin.internal") return null
            val ctxArg = args0.getOrNull(0) as? IrGetValue ?: return null
            val block = (args0.getOrNull(1) as? IrFunctionExpression)?.function ?: return null
            if (block.parameters.isNotEmpty() || TypeMapper.isNoResult(block.returnType)) return null
            val value = ((block.body as? IrBlockBody)?.statements?.singleOrNull() as? IrReturn)?.value ?: return null
            var plain = true
            value.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) { if (plain) element.acceptChildren(this, null) }
                override fun visitFunctionExpression(expression: IrFunctionExpression) { plain = false }
                override fun visitClass(declaration: IrClass) { plain = false }
                override fun visitCall(expression: IrCall) {
                    val f = expression.symbol.owner
                    if (f.isSuspend && Builtins.intrinsic(f) != null) plain = false
                    if (f.name.asString() == "invoke" && f.isSuspend) plain = false
                    super.visitCall(expression)
                }
            }, null)
            if (!plain) return null
            val name = Ident(local(ctxArg, ctxArg.symbol.owner as? IrDeclaration ?: return null) ?: return null, pos(ctxArg))
            val saved = ctxOverride
            ctxOverride = name
            try { return expr(value)?.let { Expansion(it, null) } } finally { ctxOverride = saved }
        }

        private fun goArgs(c: IrCall, args: List<IrExpression?>): List<GoExpr>? = args.map { a ->
            if (a == null) { unsupported(c, "call with an omitted argument of a function value"); return null }
            expr(a) ?: return null
        }

        /**
         * P-233 (GK-074): the arguments of `f(x)` / `f.invoke(x)` / `f?.invoke(x)` of a function value [c] (the `invoke` [callee] of `kotlin.FunctionN`), each converted
         * to its parameter type in the function type of the receiver as the argument of any other call is ([exprAs]): `(Long?) -> R` takes the box `rt.Ptr(n)`, `(Any?) -> R`
         * the value of a box or nil, `(Shape?) -> R` the nil interface for a nil class, `(List<Any>) -> R` a widened list. The Go func type is the one of the receiver's
         * Kotlin type, so its type arguments are the parameter types; the same for a `suspend` function type (P-701). A receiver whose function type is not known here keeps the
         * plain arguments.
         */
        private fun invokeArgs(c: IrCall, callee: IrSimpleFunction): List<GoExpr>? {
            val owner = callee.parent as? IrClass
            val fnType = if (owner == null) null else c.arguments.getOrNull(0)?.type?.let { generics.supertypeOf(it, owner) } as? IrSimpleType
            val subst = fnType?.let { t ->
                if (t.arguments.size != owner!!.typeParameters.size) return@let null
                owner.typeParameters.zip(t.arguments).associate { (tp, a) -> tp.symbol to ((a as? IrTypeProjection)?.type ?: return@let null) }
            }
            if (subst == null) return goArgs(c, c.arguments.drop(1))
            return callee.parameters.withIndex().filter { it.value.kind == IrParameterKind.Regular }.map { (i, param) ->
                val a = c.arguments.getOrNull(i) ?: run { unsupported(c, "call with an omitted argument of a function value"); return null }
                exprAs(a, param.type.substitute(subst)) ?: return null
            }
        }

        /**
         * An argument for a parameter of type `Any?`: an untyped Go constant would default to `int`, so wrap other numeric types.
         * `Char` and floating point values are passed as the string Kotlin would print (a rune would print as a number, `5.0` as `5`).
         */
        private fun argFor(a: IrExpression, param: IrType?): GoExpr? {
            // `fmt` prints a slice as `[1 2]`, Kotlin as `[1, 2]`: the run-time function prints a collection as Kotlin does (P-10, Q169)
            // P-416: the nil slices and maps that the static type makes null print `null`, the others as empty (textOf)
            if (TypeMapper.isCollection(a.type)) return textOf(a, wholeRead(a) ?: return null)
            if (TypeMapper.isNullableCollection(a.type) || TypeMapper.isNullableArray(a.type)) return textOf(a, expr(a) ?: return null)
            // P-214: an `Iterable` (the interface rt.Iterable: a list in rt.SliceIterable, a class, a WidenIterable view) prints its toString, a nil one `null`
            // (fmt printed `<nil>`); rt.ToString reads the slice of a list, asks a class (or the source of a view) for its String()
            if (TypeMapper.isIterable(a.type)) return Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(expr(a) ?: return null), pos = pos(a))
            if (TypeMapper.isIndexedValue(a.type) || TypeMapper.isEntry(a.type) && !a.type.isMarkedNullable()) return expr(a) // P-496, P-497: a Go struct with a String()
            // P-499: an ArrayDeque has the String() of its list, and a nil one is `null`
            if (TypeMapper.isArrayDeque(a.type) || TypeMapper.isLinked(a.type) || TypeMapper.isLinkedView(a.type)) return expr(a)?.let { if (a.type.isMarkedNullable()) Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(it), pos = pos(a)) else it }
            if (!TypeMapper.isBoxed(a.type) && TypeMapper.fqName(a.type)?.startsWith("kotlin.collections.") == true) { unsupported(a, "${TypeMapper.typeText(a.type)} passed as Any? (printing a collection needs its toString)"); return null }
            if (a is IrConst && a.value == null) return BasicLit.string("null", pos(a))
            // P-294: `Unit` (also a read of a `Unit` local, UnitLocalsLowering) prints `kotlin.Unit`; fmt would print the `struct{}{}` as `{}`
            if (a is IrGetObjectValue && TypeMapper.isUnit(a.type)) return BasicLit.string("kotlin.Unit", pos(a))
            val g = expr(a) ?: return null
            // P-462: a function value prints the text of rt.ToString, a null one `null` (`go vet` rejects a func given to fmt)
            if (FuncTypes.isFunctionType(a.type)) return functionText(a, g)
            // a class or interface of the program prints its toString (S3-12)
            if (TypeMapper.userClass(a.type).let { it != null && it.kind != ClassKind.ENUM_CLASS }) return objectText(a, g)
            // an exception prints `Kind: message` (it is a Go error, fmt prints it so); a nullable one may be nil, which fmt prints as `<nil>`, not `null` (S4-01)
            // P-750: the Error() of a GoError is the Go text (P-413), so a type that may hold one asks rt.ToString for Kotlin's
            if (TypeMapper.isException(a.type) && (a.type.isMarkedNullable() || a !is IrConstructorCall && TypeMapper.fqName(a.type) in GO_ERROR_STATIC_TYPES)) return Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(g), pos = pos(a))
            // a Pair or Triple prints `(1, 2)`, a null one `null` (S2-08); P-868: a GoErrorValue may hold a GoError
            // P-874: a Lazy prints its value or that it has none yet, which may throw (fmt would print the panic of a String())
            if (TypeMapper.isTuple(a.type) || TypeMapper.isGoErrorValue(a.type) || TypeMapper.isLazy(a.type)) return Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(g), pos = pos(a))
            // P-648: an element of a list of `Unit` (`struct{}`, which fmt prints as `{}`)
            if (TypeMapper.isUnit(a.type)) return Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(g), pos = pos(a))
            // an `Any` / `Any?` value prints what Kotlin prints: `null` for null, the text of a Double, the String() of a Stringer (rt.ToString)
            // P-352: and a `Number` (`3.0` prints `3.0`, null `null`)
            // P-416 (Q1020): a value of a type parameter whose nil slice or map is null (textOf)
            if (TypeMapper.isTypeParam(a.type)) return textOf(a, g)
            // P-489: and every other value whose Go type is `any` (`Comparable<*>`, the type of `if (c) intOrNull else stringOrNull`), as a string template does
            if (TypeMapper.isGoAny(a.type)) return Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(g), pos = pos(a))
            // a nullable value prints its value or `null` (S3-09)
            if (TypeMapper.isBoxed(a.type)) return boxText(a, g)
            // P-360 (Q840): a nullable Go struct pointer is `null` when nil (fmt would print `<nil>`); a value prints what fmt prints for the pointer (its Error / String)
            if (TypeMapper.isNullableGoStruct(a.type)) return Call(Selector(Ident(imports.use(Templates.RT)), "StrPtr"), listOf(g), pos = pos(a))
            // P-360 (Q-P360-1): a nullable Go interface is `null` when nil (an untyped nil in the interface; fmt would print `<nil>`)
            if (TypeMapper.isNullableGoInterface(a.type)) return Call(Selector(Ident(imports.use(Templates.RT)), "StrAny"), listOf(g), pos = pos(a))
            // P-489: fmt prints a nil one of the stdlib's interfaces, pointers and channels as `<nil>`
            // P-718: and of a nil `*strings.Builder` in the place of its text
            if (a.type.isMarkedNullable() && (TypeMapper.isStdlibReference(a.type) || TypeMapper.isStringBuilder(a.type))) return stdlibText(a, g)
            // P-571: a defined Go float prints `2.0`, as in a template (fmt prints `2`)
            if (GoScalar.of(a.type)?.isFloat == true) goValueText(a.type)?.let { return it(g, pos(a)) }
            val fq = TypeMapper.fqName(a.type)
            // `fmt` prints a rune as a number and `5.0` as `5`: pass what Kotlin prints (Q39)
            if (fq == "kotlin.Char" || fq == "kotlin.Double" || fq == "kotlin.Float") {
                val text = (a as? IrConst)?.let { Templates.constantText(it.value) }
                if (text != null) return BasicLit.string(text, pos(a))
                return Templates.toStringExpr(fq, g, pos(a), imports) ?: run { unsupported(a, "${TypeMapper.typeText(a.type)} passed as Any?"); null }
            }
            if (fq !in TypeMapper.CONST_DEFAULTS && !GoTyping.isTyped(g)) {
                val t = TypeMapper.map(a.type) ?: return g
                return Conversion(t, g, pos(a))
            }
            return g
        }

        /**
         * `300.toByte()` on a constant: Go rejects `int8(300)` and `int(3.9)` at compile time, Kotlin wraps / truncates, so the
         * value is computed here (Kotlin semantics, `Int` widened to 64 bit per D1) and printed as `int8(44)`.
         */
        private fun foldedConversion(c: IrCall, name: String, p: SourcePos?): GoExpr? {
            val arg = c.arguments.firstOrNull()
            // P-542: `LIMIT.toInt()` of a floating point `const val` is `int(LIMIT)` where Go takes it (a whole number that fits), else the number
            val named = arg?.takeIf { gokotlin.backend.lower.isConstRead(it) }?.takeIf { GoConstants.of(it)?.isFloat == true }
            val a0 = (if (named != null) (named as IrCall).symbol.owner.correspondingPropertySymbol!!.owner.backingField?.initializer?.expression else arg) as? IrConst ?: return null
            if (TypeMapper.fqName(a0.type) == TypeMapper.fqName(c.type)) return null
            val v = a0.value ?: return null
            val unsignedSource = TypeMapper.fqName(a0.type) in Operators.UNSIGNED
            // the bits of the source as a 64 bit number: an unsigned constant is stored as the signed constant of its width, a Double saturates (P-07: toUInt of 3.9 is 3, of -2.5 is 0)
            val n: Long = when {
                unsignedSource && v is Number -> java.math.BigInteger(Operators.unsignedText(v)).toLong()
                v is Byte -> v.toLong(); v is Short -> v.toLong(); v is Int -> v.toLong(); v is Long -> v
                v is Char -> v.code.toLong()
                v is Double || v is Float -> {
                    val d = (v as Number).toDouble()
                    if (name == "toUInt" || name == "toULong") (if (d.isNaN() || d <= 0) 0L else if (d >= 18446744073709551616.0) -1L else java.math.BigDecimal(d).toBigInteger().toLong())
                    else d.toLong()
                }
                else -> return null
            }
            val type = TypeMapper.map(c.type) ?: return null
            val unsignedResult = TypeMapper.fqName(c.type) in Operators.UNSIGNED
            val folded: Long = when (name) {
                "toByte" -> n.toByte().toLong(); "toShort" -> n.toShort().toLong(); "toInt", "toLong" -> n
                "toUByte" -> n and 0xFF; "toUShort" -> n and 0xFFFF; "toUInt", "toULong" -> n
                else -> return null
            }
            if (named != null && (a0.value as Number).toDouble().let { it == folded.toDouble() && folded in -(1L shl 53)..(1L shl 53) }) return Conversion(type, expr(named) ?: return null, p)
            return Conversion(type, if (unsignedResult) BasicLit(LitKind.INT, java.lang.Long.toUnsignedString(folded), p) else number(folded, p), p)
        }

        /**
         * P-479 (Q37, P-07): the value [v] of a constant expression that Go cannot compute ([GoConstants.folded]) as Go writes it. An `Int` is the untyped
         * literal, every other type is converted, as the expression it replaces had that type; an Infinity, a NaN and -0.0 are no Go constants.
         */
        private fun constant(v: GoConstants.Const, p: SourcePos?): GoExpr? {
            val type = TypeMapper.mapFq(v.fq) ?: return null
            v.int?.let { n ->
                val literal = if (n.signum() < 0) Unary("-", BasicLit(LitKind.INT, n.negate().toString(), p), p) else BasicLit(LitKind.INT, n.toString(), p)
                return if (v.fq == "kotlin.Int") literal else Conversion(type, literal, p)
            }
            val d = v.value as Double
            val math = { Ident(imports.use("math")) }
            val out: GoExpr = when {
                d.isNaN() -> Call(Selector(math(), "NaN"), emptyList(), pos = p)
                d.isInfinite() -> Call(Selector(math(), "Inf"), listOf(if (d > 0) BasicLit.int(1, p) else Unary("-", BasicLit.int(1, p), p)), pos = p)
                d == 0.0 && 1 / d < 0 -> return Operators.negativeZero(v.fq, p, imports)
                d < 0 -> Unary("-", BasicLit(LitKind.FLOAT, GoConstants.text(v.fq, d).removePrefix("-"), p), p)
                else -> BasicLit(LitKind.FLOAT, GoConstants.text(v.fq, d), p)
            }
            return if (v.fq == "kotlin.Float" && !d.isFinite()) Conversion(type, out, p) else out
        }

        /** P-831: lookups only. */
        private val shiftedConstants = ShiftedConstants()

        private fun primitive(c: IrCall, kind: CalleeKind.Primitive, p: SourcePos?): GoExpr? {
            // `300.toByte()` of a literal is written as `int8(44)`; any other constant expression stays as written where Go computes Kotlin's value
            if (c.arguments.size == 1) foldedConversion(c, kind.name, p)?.let { return it }
            if (kind.name == "equals" && c.arguments.size == 2) return primitiveEquals(c, kind.owner, p)
            GoConstants.folded(c)?.let { return constant(it, p) }
            shiftedConstants.argumentsOf(c)
            val operands = c.arguments.mapIndexed { i, a ->
                val g = a?.let { expr(it) } ?: return null
                // `hashCode` of a nullable value (the IR calls it on the `String?` of a data class's `if (x == null)` else branch, S3-02): the box is read, and rt.Deref panics on null as Kotlin does
                val value = if (i == 0 && kind.name == "hashCode" && TypeMapper.isBoxed(a.type)) {
                    // P-243: the `else` of that test, where the box is known to be there: `*n.Name`
                    if (knownNonNull(a)) Star(g, p) else Call(Selector(Ident(imports.use(Templates.RT)), "Deref"), listOf(g), pos = p)
                } else if (i == 0 && shiftedConstants.needsType(c) && g !is Conversion) Conversion(TypeMapper.map(a.type) ?: return null, g, p)
                else g
                Operand(value, TypeMapper.fqName(a.type), a is IrConst, a is IrConst || a is IrGetValue, GoConstants.of(a))
            }
            return when (val r = Operators.member(kind.owner, kind.name, TypeMapper.fqName(c.type), operands, p, imports)) {
                is OpResult.Ok -> r.expr
                is OpResult.Fail -> { unsupported(c, r.message); null }
            }
        }

        /**
         * P-531: `a.equals(b)` of a primitive or a `String` is Kotlin's boxed equality: `a == b` for a [b] of the same type (NaN equals NaN and 0.0 is not -0.0 for
         * `Double` / `Float`, `rt.EqDouble`), `rt.Equals(a, b)` for any other (null, a nullable value, `Any`: false unless it holds a value of the type of `a`).
         */
        private fun primitiveEquals(c: IrCall, owner: String, p: SourcePos?): GoExpr? {
            val left = c.arguments[0] ?: return null
            val right = c.arguments[1] ?: return null
            val a = expr(left) ?: return null
            val b = expr(right) ?: return null
            val rt = Ident(imports.use(Templates.RT))
            if (TypeMapper.fqName(right.type) != owner || right.type.isMarkedNullable() || left.type.isMarkedNullable()) return Call(Selector(rt, "Equals", p), listOf(typedForAny(left, a), typedForAny(right, b)), pos = p) // a constant keeps its Kotlin type in an `any`
            if (owner == "kotlin.Double" || owner == "kotlin.Float") return Call(Selector(rt, if (owner == "kotlin.Float") "EqFloat" else "EqDouble", p), listOf(a, b), pos = p)
            return Binary("==", a, b, p)
        }

        /**
         * The `==` / `!=` of two Doubles or two Floats that is Kotlin's `equals`: NaN equals NaN, 0.0 is not -0.0 (`rt.EqDouble` / `rt.EqFloat`). It is every `EQEQ` of the IR
         * with such operands (P-650): the one of an inlined `a == b` of a type parameter, whose `T` the inliner replaced with the type argument, and the one of the generated
         * `equals` of a data class or a value class (S3-25, P-347). An `==` of the program whose operands Kotlin knows as Doubles is `ieee754equals`, Go's `==`.
         * Beside a constant that is neither zero nor NaN the two agree: `x == 1.5`.
         */
        private fun floatEquality(c: IrCall, args: List<IrExpression>, kind: CalleeKind.Operator, p: SourcePos?): GoExpr? {
            if (!isEqualsOperator(c) || args.size != 2) return null
            val fq = TypeMapper.fqName(args[0].type)
            if ((fq != "kotlin.Double" && fq != "kotlin.Float") || TypeMapper.fqName(args[1].type) != fq || args.any { it.type.isMarkedNullable() }) return null
            val l = expr(args[0]) ?: return null
            val r = expr(args[1]) ?: return null
            if (args.any(::sameInBothEqualities)) return Binary(kind.op, l, r, p)
            val eq = Call(Selector(Ident(imports.use(Templates.RT)), if (fq == "kotlin.Float") "EqFloat" else "EqDouble"), listOf(l, r), pos = p)
            return if (kind.op == "!=") Unary("!", eq, p) else eq
        }

        /** P-662: why a collection of functions without a result is no [to], whose elements return a type parameter (`List<() -> T>`); null for any other type. */
        private fun noResults(to: IrType): String? = if (!TypeMapper.hasUnitResult(to)) null
            else "a collection of functions without a result where the declaration has functions that return a type parameter (`func()` and `func() struct{}` in Go; write `listOf({ ... })` as the argument itself)"

        /** P-662: the value `Unit` or the read of a variable that holds it: evaluating it does nothing. */
        private fun isUnitRead(e: IrExpression): Boolean = e.isUnitValue() || isPlainRead(e)

        /** P-662: the comparison or the text of values `Unit` that are read and nothing else: a constant, Go sees no use of the variables. */
        private fun unitFold(c: IrCall): Boolean {
            if (c.arguments.isEmpty() || c.arguments.any { it == null || !TypeMapper.isUnit(it.type) || !isUnitRead(it) }) return false
            return if (c.arguments.size == 1) c.symbol.owner.name.asString() == "toString" && StdlibMembers.overridesAny(c.symbol.owner)
                else (Builtins.classify(c.symbol.owner, c.arguments.size) as? CalleeKind.Operator)?.op.let { it == "==" || it == "!=" }
        }

        /** The operand of `x == null` / `null != x`, or null when [c] is no comparison with the constant `null`. */
        private fun nullTestOperand(c: IrCall): IrExpression? {
            if (c.arguments.size != 2 || (Builtins.classify(c.symbol.owner, 2) as? CalleeKind.Operator)?.op.let { it != "==" && it != "!=" }) return null
            val (l, r) = c.arguments
            return if (l is IrConst && l.value == null) r else if (r is IrConst && r.value == null) l else null
        }

        /** A value of a non-null type for which Go has no nil: it is not `null`, whatever it is. */
        private fun neverNil(e: IrExpression): Boolean =
            !e.type.isMarkedNullable() && !TypeMapper.isNilable(e.type) && !TypeMapper.isCollection(e.type) && !TypeMapper.isTypeParam(e.type)

        /** True for `==` as Kotlin's `equals`; false for `===` and for the IEEE comparison of two operands that Kotlin knows as Doubles or Floats. */
        private fun isEqualsOperator(c: IrCall): Boolean = c.symbol.owner.name.asString() == "EQEQ"

        /** A constant Double or Float for which `equals` and the IEEE comparison agree, whatever the other operand is. */
        private fun sameInBothEqualities(e: IrExpression): Boolean = ((e as? IrConst)?.value as? Number)?.toDouble()?.let { it != 0.0 && !it.isNaN() } == true

        /** The stub class of a named Go integer type (`FileMode`, `Duration`; it has the `convert` constructors of P-64) that [t] is, or null. */
        private fun namedGoInteger(t: IrType): IrClass? {
            val cls = TypeMapper.classOf(t) ?: return null
            return cls.takeIf { k -> k.constructors.any { GoStub.of(it)?.recv == "convert" } }
        }

        /** The operator of [c] that has no Go form for [args], as a program writes it, with a way out where there is one. */
        private fun operatorProblem(c: IrCall, args: List<IrExpression>): String {
            val name = c.symbol.owner.name.asString()
            val operator = when (name) {
                "EQEQ", "ieee754equals" -> "`==` / `!=`"
                "EQEQEQ" -> "`===` / `!==`"
                "less", "lessOrEqual", "greater", "greaterOrEqual" -> "a comparison (`<`, `>`, `<=`, `>=`)"
                else -> "`$name`"
            }
            val types = args.map { TypeMapper.typeText(it.type) }
            if (name == "EQEQ" && args.size == 2 && args.count { it is IrConst && it.value == null } == 1)
                return "`== null` / `!= null` of `${TypeMapper.typeText(args.first { !(it is IrConst && it.value == null) }.type)}`"
            val compared = args.firstOrNull { it.type.classFqName?.asString() != "kotlin.Nothing" }?.type
            val wayOut = when {
                name != "EQEQ" || compared == null -> ""
                Builtins.isArrayClass(TypeMapper.fqName(compared)) -> ": Kotlin compares two arrays by identity, which Go cannot do with slices. " +
                    "To compare the elements write `a.contentEquals(b)`, to compare identity write `a === b`"
                else -> ""
            }
            return "$operator of ${types.joinToString(" and ") { "`$it`" }}$wayOut"
        }

        private fun operator(c: IrCall, kind: CalleeKind.Operator, p: SourcePos?): GoExpr? {
            // P-870: `x == b` with `val b = null` is `x == null`
            val args = c.arguments.map { a -> (a ?: run { unsupported(c, "call without argument"); return null }).let { if (nullAsAny(it) && isPlainRead(it)) nullOf(it) else it } }
            floatEquality(c, args, kind, p)?.let { return it }
            // P-650: the IEEE comparison of a `T : Double`, a Go `any`: `rt.Equals` would be Kotlin's `equals`
            if (c.symbol.owner.name.asString() == "ieee754equals" && args.any { TypeMapper.isTypeParam(it.type) }) {
                unsupported(c, "`==` of a `${TypeMapper.typeText(args.first { TypeMapper.isTypeParam(it.type) }.type)}`, a type parameter that can only be a Double or a Float: declare the value with that type")
                return null
            }
            dataClassGoEquality(args, kind, p)?.let { return it }
            // P-495: Go compares untyped constants exactly, `16777216f + 1f == 16777216f` is true in Kotlin: the arithmetic is converted to float32, which rounds it
            if (!kind.unary && args.size == 2 && args.all { isGoConstant(it) && TypeMapper.fqName(it.type) == "kotlin.Float" } && args.any { it !is IrConst }) {
                val (l, r) = args.map { a -> expr(a)?.let { if (a is IrConst) it else typedForAny(a, it) } ?: return null }
                return Binary(kind.op, l, r, p)
            }
            // `p == null` of a class reference is a nil test (D11); `a == b` of two references of one class is pointer equality (the class has no `equals`, S3-12)
            if (!kind.unary && (kind.op == "==" || kind.op == "!=")) {
                val nullIndex = args.indexOfFirst { (it as? IrConst)?.value == null && it is IrConst }
                val other = args[1 - maxOf(nullIndex, 0)]
                if (args.all { it is IrConst && it.value == null }) return Ident(if (kind.op == "==") "true" else "false", p) // null == null
                // P-704: an inlined `a == b` whose b is a `null` of the call: the `equals` of the program runs
                if (nullIndex == 1 && c.comparesValue == true && callsEquals(args[0], args[1])) return equalsWithNull(kind.op, args, p)
                // P-244: the null test of a map lookup that is `v, ok := m[k]`: `!ok` / `ok`
                if (nullIndex >= 0 && other is IrGetValue) splitLookups[other.symbol]?.flag?.let { ok -> return if (kind.op == "==") Unary("!", Ident(ok, p), p) else Ident(ok, p) }
                // `message == null` of an inlined parameter whose argument was a literal (`assertEquals(1, 2, "text")`): a value of a non-null type is never null, and it has no effect to drop
                if (nullIndex >= 0 && (other is IrConst || isPlainRead(other)) && neverNil(other)) return Ident(if (kind.op == "==") "false" else "true", p)
                // P-448: any other expression of a type that Go has no nil for (`name() != null` of a `String`, which Kotlin only warns about) is evaluated, the answer is known
                if (nullIndex >= 0 && TypeMapper.isPrimitive(other.type) && !other.type.isMarkedNullable())
                    return Call(Selector(Ident(imports.use(Templates.RT)), "Const"), listOf(expr(other) ?: return null, Ident(if (kind.op == "==") "false" else "true", p)), pos = p)
                // P-691: `o?.size` of an `Array<T>?` that Kotlin already knows is not null (after `o!!`): the test of `o` itself, as of a list. An array of a type that is not nullable
                // has no null, whatever Go gave for it (a nil slice is an empty array)
                if (nullIndex >= 0 && !other.type.isMarkedNullable() && other.type.classFqName?.asString()?.let(Builtins::isArrayClass) == true) {
                    var array = other
                    while (array is IrTypeOperatorCall && array.operator == IrTypeOperator.IMPLICIT_CAST) array = array.argument
                    if (TypeMapper.isNullableArray(array.type)) return Binary(kind.op, expr(array) ?: return null, Ident("nil", p), p)
                    val known = Ident(if (kind.op == "==") "false" else "true", p)
                    return if (isPlainRead(array)) known else Call(Selector(Ident(imports.use(Templates.RT)), "Const"), listOf(expr(other) ?: return null, known), pos = p)
                }
                // P-76: a Go function field compared with null is `x.F == nil`, no wrapper
                if (nullIndex >= 0 && other is IrCall) goCalls.funcPlace(other)?.let { return Binary(kind.op, it, Ident("nil", p), p) }
                // P-287: `rt.WrapError(err) != nil` is `err != nil` (the wrapper of a nil error is nil, of any other one not)
                if (nullIndex >= 0 && (TypeMapper.isNilable(other.type) || TypeMapper.isCollection(other.type) || TypeMapper.isStdlibReference(other.type))) return Binary(kind.op, (wholeRead(other) ?: return null).let { wrappedError(it) ?: it }, Ident("nil", p), p)
                // `x == null` of a type parameter: nil only for a nullable instantiation, decided at run time (ADR-0003)
                if (nullIndex >= 0 && TypeMapper.isTypeParam(other.type)) {
                    val test = Call(Selector(Ident(imports.use(Templates.RT)), "IsNil"), listOf(expr(other) ?: return null), pos = p)
                    return if (kind.op == "!=") Unary("!", test, p) else test
                }
                // P-667: so is any other value without a nil (`make()::m == null`, a `lateinit` array)
                if (nullIndex >= 0 && neverNil(other)) return Call(Selector(Ident(imports.use(Templates.RT)), "Const"), listOf(expr(other) ?: return null, Ident(if (kind.op == "==") "false" else "true", p)), pos = p)
                // P-662: there is one `Unit`, so two values of the type are equal and the same (Go compares two `struct{}` so too)
                if (nullIndex < 0 && args.all { TypeMapper.isUnit(it.type) })
                    return if (unitFold(c)) Ident(if (kind.op == "==") "true" else "false", p) else bin(kind.op, args[0], args[1], p)
                if (nullIndex < 0 && c.symbol.owner.name.asString() != "EQEQEQ") programEquality(kind.op, args, p)?.let { return it }
                // P-812, P-828: an `IndexedValue` or a `Map.Entry`, or the box of a nullable one, is equal by its two parts, whatever the Go types
                if (nullIndex < 0 && c.symbol.owner.name.asString() != "EQEQEQ" && args.all { isPartsStruct(it.type) }) {
                    // the array of an entry would be compared as the Go slice of a list is
                    args.firstOrNull { TypeMapper.isEntry(it.type.makeNotNull()) && containsArray(it.type) }?.let { a ->
                        unsupported(c, "`==` / `!=` of two `${TypeMapper.typeText(a.type.makeNotNull())}`: Kotlin compares the arrays in them by identity, which Go cannot do here. " +
                            if (generatedFrom(c) != null) "Declare the key and the value as two properties of the class"
                            else "Compare the key and the value on their own, `a.key == b.key && a.value.contentEquals(b.value)` for the elements of an array or `===` for its identity")
                        return null
                    }
                    val eq = Call(Selector(Ident(imports.use(Templates.RT)), "Equals"), args.map { expr(it) ?: return null }, pos = p)
                    return if (kind.op == "!=") Unary("!", eq, p) else eq
                }
                if (nullIndex < 0 && args.any { TypeMapper.isBoxed(it.type) }) return boxedEquality(c, kind.op, args, p)
                // P-506: a `LinkedHashMap` or `LinkedHashSet` is equal to any map or set with the same contents, in any order: its Equals
                if (nullIndex < 0 && c.symbol.owner.name.asString() != "EQEQEQ" && args.any { TypeMapper.isLinked(it.type) || TypeMapper.isLinkedView(it.type) }) {
                    val same = args.all { TypeMapper.isLinked(it.type) } && TypeMapper.map(args[0].type) == TypeMapper.map(args[1].type)
                    val eq = Call(Selector(Ident(imports.use(Templates.RT)), if (same) "EqualsRef" else "Equals"), args.map { a -> nullable(a, wholeRead(a) ?: return null) }, pos = p)
                    return if (kind.op == "!=") Unary("!", eq, p) else eq
                }
                // two collections are equal by their elements (P-10, Q169)
                if (nullIndex < 0 && c.symbol.owner.name.asString() != "EQEQEQ" && args.all { TypeMapper.isCollection(it.type) }) {
                    val eq = collectionEquality(args[0], args[1], "Equals", p) ?: return null
                    return if (kind.op == "!=") Unary("!", eq, p) else eq
                }
                // a nullable collection is null (nil) or equal by its elements (ADR-0019)
                if (nullIndex < 0 && c.symbol.owner.name.asString() != "EQEQEQ" && args.any { TypeMapper.isNullableCollection(it.type) } && args.all { TypeMapper.isNullableCollection(it.type) || TypeMapper.isCollection(it.type) }) {
                    val eq = collectionEquality(args[0], args[1], "EqualsNull", p) ?: return null
                    return if (kind.op == "!=") Unary("!", eq, p) else eq
                }
                if (nullIndex < 0 && TypeMapper.isEnum(args[0].type) && TypeMapper.userClass(args[0].type) === TypeMapper.userClass(args[1].type)) return bin(kind.op, args[0], args[1], p) // an int each
                if (nullIndex < 0 && TypeMapper.isRtEnum(args[0].type) && TypeMapper.isRtEnum(args[1].type)) return bin(kind.op, args[0], args[1], p) // an rt enum is an int too (S3-28)
                val identity = c.symbol.owner.name.asString() == "EQEQEQ"
                // P-78: two values of one named Go integer type (`mode.perm() == FileMode(493)`, `d != Second`) compare with Go's `==`
                if (nullIndex < 0 && !identity && args.none { it.type.isMarkedNullable() }) {
                    val named = namedGoInteger(args[0].type)
                    if (named != null && named === namedGoInteger(args[1].type)) return bin(kind.op, args[0], args[1], p)
                }
                // P-461: `a == obj::method` of an `Any`
                if (nullIndex < 0 && !identity && args.any { TypeMapper.isAny(it.type) } && args.any { neverEqualFunction(it, null) }) return null
                // P-718: a `StringBuilder` has no `equals` of its own: `==` and `===` of two, nullable or not, compare the `*strings.Builder` pointers
                if (nullIndex < 0 && args.all { TypeMapper.isStringBuilder(it.type) }) return bin(kind.op, args[0], args[1], p)
                if (nullIndex < 0 && !identity) referenceEquality(kind.op, args, p)?.let { return it }
                if (nullIndex < 0) stdlibEquality(kind.op, identity, args, p)?.let { return it }
                // P-781: `a === b` of a `Box<Sq>` and a `Box<Shape>`, two Go types that `==` does not compare
                if (identity && nullIndex < 0 && (ProgramGenerics.differ(args[0].type, args[1].type) || ProgramGenerics.differ(args[1].type, args[0].type))) {
                    val same = Call(Selector(Ident(imports.use(Templates.RT)), "Same"), listOf(wholeRead(args[0]) ?: return null, wholeRead(args[1]) ?: return null), pos = p)
                    return if (kind.op == "!=") Unary("!", same, p) else same
                }
                // a pointer and an interface value that holds one compare in Go when the pointer's type implements the interface (S3-06)
                if (identity && nullIndex < 0 && args.all { TypeMapper.userClass(it.type) != null && TypeMapper.isNilable(it.type) }) return bin(kind.op, args[0], args[1], p)
                // `this === other` with `other: Any?` (the generated equals of a data class, S3-02): a non-null reference compares with the interface value in Go
                if (identity && nullIndex < 0 && args.any { TypeMapper.userClass(it.type) != null && !it.type.isMarkedNullable() && TypeMapper.isNilable(it.type) } &&
                    args.all { (TypeMapper.userClass(it.type) != null && TypeMapper.isNilable(it.type)) || TypeMapper.isAny(it.type) }) return bin(kind.op, args[0], args[1], p)
                // P-335 (MK-09): `a === b` of two arrays (Go slices) is the identity of the backing memory: rt.SameArray (same first element and same length)
                if (identity && nullIndex < 0 && args.all { a -> TypeMapper.fqName(a.type.let { t -> if (t.isMarkedNullable()) t.makeNotNull() else t })?.let(Builtins::isArrayClass) == true }) {
                    val same = Call(Selector(Ident(imports.use(Templates.RT)), "SameArray"), listOf(wholeRead(args[0]) ?: return null, wholeRead(args[1]) ?: return null), pos = p)
                    return if (kind.op == "!=") Unary("!", same, p) else same
                }
                // P-447 (NG-001): `a === b` with an operand of a type parameter: the type argument may be a class (its pointer), a list, a function (which Go's `==` cannot compare)
                // or a value type (equality): rt.Same decides at run time. A type parameter whose bound is a class of the program is always a pointer or an interface: `any(a) == any(b)`
                if (identity && nullIndex < 0 && args.any { TypeMapper.isTypeParam(it.type) } && args.all { TypeMapper.isTypeParam(it.type) || TypeMapper.isAny(it.type) || isExceptionReference(it.type) || (TypeMapper.isNilable(it.type) && TypeMapper.userClass(it.type) != null) }) {
                    val l = wholeRead(args[0]) ?: return null
                    val r = wholeRead(args[1]) ?: return null
                    if (args.all { boundedByClass(it.type) } && args[0].type == args[1].type)
                        return Binary(kind.op, Conversion(GoType.Any(), l, p), Conversion(GoType.Any(), r, p), p)
                    // P-854: null of a `T` that is a nullable list is a nil slice, which only the static type tells from an empty list: beside a value of another type it is null as in an `Any?`
                    val operands = args.zip(listOf(l, r)).map { (a, g) -> if (args[0].type != args[1].type && !TypeMapper.isOpt(a.type) && TypeMapper.nulls(a.type) == -1L) eraseCall(g) else g }
                    val same = Call(Selector(Ident(imports.use(Templates.RT)), "Same"), operands, pos = p)
                    return if (kind.op == "!=") Unary("!", same, p) else same
                }
                if (identity && nullIndex < 0) exceptionIdentity(kind.op, args, p)?.let { return it }
                if (nullIndex < 0 && functionComparison(c, args)) return null
                if (identity) { unsupported(c, identityProblem(args)); return null }
                if (nullIndex < 0 && comparedAsAny(args)) return equalityAsAny(c, kind.op, args, p)
            }
            if (kind.unary) {
                val x = expr(args[0]) ?: return null
                // `!(a == b)` reads better as `a != b`
                if (kind.op == "!" && x is Binary && x.op == "==") return Binary("!=", x.l, x.r, p)
                // `!!ok` (P-244: `v != null` of a comma-ok lookup) is `ok`
                if (kind.op == "!" && x is Unary && x.op == "!") return x.x
                // `!(i > 0)` reads better as `i <= 0`; not for floats, where NaN makes the two differ
                if (kind.op == "!" && x is Binary && x.op in NEGATED_COMPARISON && isNonFloatComparison(args[0])) return Binary(NEGATED_COMPARISON.getValue(x.op), x.l, x.r, p)
                return Unary(kind.op, x, p)
            }
            // `a < b` on Char (and mixed numeric types) arrives as `less(a.compareTo(b), 0)`
            val cmp = args[0] as? IrCall
            if (cmp != null && (args[1] as? IrConst)?.value == 0 && isTypeParamCompare(cmp)) return compareCall(cmp)?.let { Binary(kind.op, it, BasicLit.int(0, p), p) }
            if (cmp != null && (args[1] as? IrConst)?.value == 0 && isComparableCompare(cmp)) return comparableCall(cmp)?.let { Binary(kind.op, it, BasicLit.int(0, p), p) }
            // P-74: `d > time.Second` on a named Go integer type arrives as `less(compareTo(d, Second), 0)`: the Go comparison
            if (cmp != null && (args[1] as? IrConst)?.value == 0 && cmp.arguments.size == 2 && GoStub.ofFunction(cmp.symbol.owner)?.let { it.recv == "operator" && it.name == "compareTo" } == true) {
                val l = cmp.arguments[0]?.let { expr(it) } ?: return null
                val r = cmp.arguments[1]?.let { expr(it) } ?: return null
                return Binary(kind.op, l, r, p)
            }
            if (cmp != null && (args[1] as? IrConst)?.value == 0 && cmp.arguments.size == 2) {
                val k = Builtins.classify(cmp.symbol.owner, 2)
                if ((k is CalleeKind.Primitive && k.name == "compareTo") || isPrimitiveComparableCompare(cmp)) {
                    shiftedConstants.argumentsOf(cmp)
                    val ops = cmp.arguments.map { a ->
                        val g = a?.let { expr(it) } ?: return null
                        Operand(g, TypeMapper.fqName(a.type), a is IrConst, a is IrConst || a is IrGetValue)
                    }
                    // P-408, P-650: of a Double / Float this is Kotlin's total order, an explicit `a.compareTo(b) > 0` or the `a > b` of a `T : Comparable<T>` that is one; the `a > b`
                    // of two operands that Kotlin knows as Doubles is `greater(a, b)` in the IR, Go's IEEE comparison
                    return Operators.compare(kind.op, ops[0], ops[1], p, imports) ?: run { unsupported(c, operatorProblem(c, cmp.arguments.filterNotNull())); null }
                }
            }
            // `x > 2` on a smart-cast `Any` (`x is Int && x > 2`): the IR has no cast node, so the operand is asserted to the parameter type of the operator (Q99, Q102);
            // the same for any operand whose Go type is `any` (P-207: a `Comparable<*>`, the value type of a mixed literal)
            val paramTypes = c.symbol.owner.parameters.map { it.type }
            if (args.size == 2 && paramTypes.size == 2 && args.indices.any { TypeMapper.isGoAny(args[it].type) && TypeMapper.isPrimitive(paramTypes[it]) }) {
                val operands = args.mapIndexed { i, a ->
                    val g = expr(a) ?: return null
                    if (TypeMapper.isGoAny(a.type) && TypeMapper.isPrimitive(paramTypes[i])) {
                        val goType = TypeMapper.map(paramTypes[i]) ?: return null
                        // inside `if (x is Int && ...)` the value is already narrowed: its temporary, not another assertion
                        val n = (a as? IrGetValue)?.let { narrowed[it.symbol] }?.takeIf { it.type == goType }
                        if (n != null) { n.used = true; Ident(n.name, pos(a)) } else TypeAssert(g, goType, pos(a))
                    } else g
                }
                return Binary(kind.op, operands[0], operands[1], p)
            }
            // `x > best` after `best == null ||`: the IR keeps the nullable type of a smart-cast variable in a comparison, the box is read (S3-09)
            val unboxed = args.map { if (TypeMapper.isBoxed(it.type)) TypeMapper.unboxedFq(it.type) else TypeMapper.fqName(it.type) }
            // P-545: a variable of type `Unit?` (the temporary of `a?.let { f() } ?: b`) is reported at its declaration, and once is enough
            if (args.any { it is IrGetValue && it.type.isMarkedNullable() && TypeMapper.fqName(it.type.makeNotNull()) == "kotlin.Unit" }) return Ident("nil", p)
            if (unboxed[0] != unboxed[1] || !Builtins.isComparable(unboxed[0])) {
                unsupported(c, operatorProblem(c, args)); return null
            }
            if (args.any { TypeMapper.isBoxed(it.type) }) {
                val operands = args.map { a -> (expr(a) ?: return null).let { g -> if (TypeMapper.isBoxed(a.type)) Star(g, pos(a)) else g } }
                return Binary(kind.op, operands[0], operands[1], p)
            }
            return bin(kind.op, args[0], args[1], p)
        }

        /**
         * P-837: true for `a == b` of two classes that have nothing in common, a `Triple` and a `V`. Kotlin refuses that where it sees the types, so both were an `Any` (or a `Comparable`)
         * of an inline function, `inline fun eq(x: Any?, y: Any?) = x == y`. False for two values of one class, and where the static type matters: an array (a slice in an `Any`), a Go type.
         */
        private fun comparedAsAny(args: List<IrExpression>): Boolean {
            val (a, b) = args.map { it.type.classFqName?.asString() ?: return false }
            return a != b && args.none { x -> TypeMapper.isNull(x.type) || TypeMapper.isNothing(x.type) || Builtins.isArrayClass(TypeMapper.fqName(x.type.makeNotNull())) || TypeMapper.goClass(x.type.makeNotNull()) != null }
        }

        /** P-837: [c], an `a == b` that is [comparedAsAny]: `rt.Equals` of the two as the `Any?`s they were, as in a function that is not inline. Null after a diagnostic. */
        private fun equalityAsAny(c: IrCall, op: String, args: List<IrExpression>, p: SourcePos?): GoExpr? {
            if (callsEquals(args[0], args[1])) return equalsWithNull(op, args, p)
            val any = c.symbol.owner.parameters[0].type // the `Any?` of `==`
            val operands = args.map { a -> (if (a.type.isMarkedNullable()) exprAs(a, any) else wholeRead(a))?.let { if (isGoConstant(a)) typedForAny(a, it) else it } ?: return null }
            val call = Call(Selector(Ident(imports.use(Templates.RT)), "Equals"), operands, pos = p)
            return if (op == "!=") Unary("!", call, p) else call
        }

        /** P-828: true for `IndexedValue` and `Map.Entry`, also nullable: a Go struct value of `rt` with an `Equals`. */
        private fun isPartsStruct(t: IrType): Boolean = t.makeNotNull().let { TypeMapper.isIndexedValue(it) || TypeMapper.isEntry(it) }

        /** P-828: true when [t] is an array or has one as a type argument, at any depth. */
        private fun containsArray(t: IrType): Boolean =
            Builtins.isArrayClass(t.classFqName?.asString()) || (t as? IrSimpleType)?.arguments?.any { a -> (a as? IrTypeProjection)?.type?.let(::containsArray) == true } == true

        /** The report of an `a === b` that has no Go: with the reason and `==` for values that Go copies (P-828). */
        private fun identityProblem(args: List<IrExpression>): String {
            val types = "identity comparison === of ${args.joinToString { TypeMapper.typeText(it.type) }}"
            args.firstOrNull { isPartsStruct(it.type) }?.let { a ->
                val name = if (TypeMapper.isEntry(a.type.makeNotNull())) "Map.Entry" else "IndexedValue"
                return "$types: ${if (name == "Map.Entry") "a" else "an"} `$name` is copied where it is passed on and has no identity; compare the contents with `==`"
            }
            val goError = args.any { TypeMapper.exceptionClass(it.type)?.name?.asString() == "GoError" }
            return "$types (only references of classes and interfaces of the user's code and of stdlib exceptions; `==` compares ${if (goError) "two `GoError`s by their Go errors" else "the values"})"
        }

        /** P-729: true for a stdlib exception type whose values have an identity: any but `GoError`, whose value is a new wrapper at every read of the Go error (Q162). */
        private fun isExceptionReference(t: IrType): Boolean = TypeMapper.exceptionClass(t)?.let { it.name.asString() != "GoError" } == true

        /**
         * P-729: `a === b` of two references of which one has a stdlib exception type, a Go interface of rt: Go's `==` of the pointers that the two hold. A user interface is no
         * Go subtype of it, so both are compared as `any`. A nullable class reference is a typed nil pointer that Go's `==` tells from the nil interface: rt.Same when both may be null.
         */
        private fun exceptionIdentity(op: String, args: List<IrExpression>, p: SourcePos?): GoExpr? {
            if (args.none { isExceptionReference(it.type) }) return null
            if (!args.all { isExceptionReference(it.type) || TypeMapper.isAny(it.type) || (TypeMapper.userClass(it.type) != null && TypeMapper.isNilable(it.type)) }) return null
            val l = wholeRead(args[0]) ?: return null
            val r = wholeRead(args[1]) ?: return null
            fun nullablePointer(t: IrType) = t.isMarkedNullable() && TypeMapper.userClass(t) != null && !TypeMapper.isInterface(t)
            if (args.all { it.type.isMarkedNullable() } && args.any { nullablePointer(it.type) }) {
                val same = Call(Selector(Ident(imports.use(Templates.RT)), "Same"), listOf(l, r), pos = p)
                return if (op == "!=") Unary("!", same, p) else same
            }
            if (args.any { TypeMapper.userClass(it.type)?.kind == ClassKind.INTERFACE })
                return Binary(op, Conversion(GoType.Any(), l, p), Conversion(GoType.Any(), r, p), p)
            return Binary(op, l, r, p)
        }

        /**
         * `a == b` where an operand is a nullable value type (S3-09): equality of the values, never of the addresses. Two boxes are `rt.EqPtr(a, b)`
         * (both null is equal), a box and a value `rt.EqVal(a, v)`; `!=` is the negation.
         */
        private fun boxedEquality(c: IrCall, op: String, args: List<IrExpression>, p: SourcePos?): GoExpr? {
            val boxed = args.map { TypeMapper.isBoxed(it.type) }
            // P-195: a box and a value of type `Any` / `Any?` (`a == b` of an `Int?` and an `Any`): `rt.Equals`, which compares the box by its value, also with the
            // value that the `any` holds (5 in an `Int?` equals 5 in an `Any`)
            if (boxed.any { it } && args.any { TypeMapper.isAny(it.type) || TypeMapper.isNumber(it.type) }) {
                if (callsEquals(args[0], args[1])) return equalsWithNull(op, args, p)
                val call = Call(Selector(Ident(imports.use(Templates.RT)), "Equals"), listOf(expr(args[0]) ?: return null, expr(args[1]) ?: return null), pos = p)
                return if (op == "!=") Unary("!", call, p) else call
            }
            if (comparedAsAny(args)) return equalityAsAny(c, op, args, p)
            if (!boxed.all { it } && (boxed.none { it } || args.any { it.type.isMarkedNullable() && !TypeMapper.isBoxed(it.type) })) { unsupported(c, operatorProblem(c, args)); return null }
            val rt by lazy { Ident(imports.use(Templates.RT)) }
            // P-327: a value class whose `==` is its `Equals` ([TypeMapper.valueEqualsByMethod]: the struct form, a named slice, map or function type) compares the values with it
            val byMethod = args.any { a -> TypeMapper.userClass(a.type)?.let { TypeMapper.valueEqualsByMethod(it) } == true }
            // P-475, P-650: `equals` of two `Double?` / `Float?` (the generated one of a data class, an inlined `a == b` of a type parameter) has NaN equal to NaN; an `a == b`
            // that Kotlin knows as one of Doubles is IEEE, which Go's `==` in `rt.EqPtr` / `rt.EqVal` is
            val float = when (TypeMapper.fqName(args[0].type.makeNotNull()).takeIf { isEqualsOperator(c) && args.none(::sameInBothEqualities) }) {
                "kotlin.Double" -> "Double"
                "kotlin.Float" -> "Float"
                else -> ""
            }
            val eqPtr = if (byMethod) "EqPtrEquals" else "EqPtr$float"
            val eqVal = if (byMethod) "EqValEquals" else "EqVal$float"
            val call: GoExpr = when {
                boxed[0] && boxed[1] -> Call(Selector(rt, eqPtr), listOf(expr(args[0]) ?: return null, expr(args[1]) ?: return null), pos = p)
                boxed[0] -> Call(Selector(rt, eqVal), listOf(expr(args[0]) ?: return null, expr(args[1]) ?: return null), pos = p)
                // `3 == n`: the box first; the value is written first in Kotlin, so only a value without effects can move
                (args[0] is IrConst || args[0] is IrGetValue) -> Call(Selector(rt, eqVal), listOf(expr(args[1]) ?: return null, expr(args[0]) ?: return null), pos = p)
                // P-116 (Q467): `computed() == n`: `rt.EqVal` takes the box first, but Kotlin computes the left operand first. A right operand that cannot change (a `val`, a parameter) is read
                // after it either way; any other is read inside a function literal that is called with the computed value
                args[1].let { it is IrGetValue && (it.symbol.owner as? IrVariable)?.isVar != true && !it.symbol.owner.isAddressed } -> Call(Selector(rt, eqVal), listOf(expr(args[1]) ?: return null, expr(args[0]) ?: return null), pos = p)
                else -> {
                    val valueType = TypeMapper.map(args[0].type) ?: run { unsupported(c, operatorProblem(c, args)); return null }
                    val value = Ident("_v", p)
                    val body = Block(listOf(Return(listOf(Call(Selector(rt, eqVal), listOf(expr(args[1]) ?: return null, value), pos = p)), p)), p)
                    Call(FuncLit(Signature(listOf(Param("_v", valueType)), listOf(Param(null, GoType.Named(null, "bool")))), body, p), listOf(expr(args[0]) ?: return null), pos = p)
                }
            }
            return if (op == "!=") Unary("!", call, p) else call
        }

        /**
         * `a == b` of references, not null (S3-12, D20): an operand of type `Any` or of an interface compares at run time (`rt.Equals`). Two references of
         * one class with an `equals` compare with it (`rt.EqualsRef`); two without one compare
         * the pointers. Null for anything else (the caller reports it).
         */
        private fun referenceEquality(op: String, args: List<IrExpression>, p: SourcePos?): GoExpr? {
            // P-352: a constant that Go would give its default type (`3L` is an untyped `3`, an int in the `any` of `rt.Equals`) keeps its Kotlin type: `n == 3L` of a
            // `Number` (or an `Any`) that holds the Int 3 is false, as Kotlin's `equals` of an Int and a Long
            fun equalsOperand(x: IrExpression): GoExpr? = expr(x)?.let { g ->
                val fq = TypeMapper.fqName(x.type)
                if (!isGoConstant(x) || fq == null) nullable(x, g) else typedForAny(x, g)
            }
            val a = args[0]
            val b = args[1]
            if (callsEquals(a, b)) return equalsWithNull(op, args, p)
            val cls = TypeMapper.userClass(a.type)
            val sameClass = cls != null && cls === TypeMapper.userClass(b.type)
            // P-472: two references of one Go pointer type to a class with an `equals` call it (`rt.EqualsRef`, null equal only to null); of two (`Box<Int>` and `Box<Any>`) `rt.Equals` decides
            fun byReference() = ElementEquality.byReference(a.type, classes::hasEquals) && TypeMapper.map(a.type) == TypeMapper.map(b.type)
            val call: GoExpr = when {
                // Pair and Triple are data classes: `equals` compares the components (D20, S2-08)
                TypeMapper.isTuple(a.type) && TypeMapper.isTuple(b.type) -> {
                    val fn = if (byReference()) "EqualsRef" else "Equals"
                    Call(Selector(Ident(imports.use(Templates.RT)), fn), listOf(expr(a) ?: return null, expr(b) ?: return null), pos = p)
                }
                TypeMapper.isAny(a.type) || TypeMapper.isAny(b.type) || TypeMapper.isNumber(a.type) || TypeMapper.isNumber(b.type) || TypeMapper.isInterface(a.type) || TypeMapper.isInterface(b.type) || TypeMapper.isTypeParam(a.type) || TypeMapper.isTypeParam(b.type) ->
                    // P-405 (Q822): a type parameter that may be a collection reads a nil slice or map as null, at every depth (`same<List<Int>?>(null, emptyList())`)
                    (if (TypeMapper.isTypeParam(a.type) || TypeMapper.isTypeParam(b.type)) nullsEquality(a, b, p) else null)
                        ?: Call(Selector(Ident(imports.use(Templates.RT)), "Equals"), listOf(equalsOperand(a) ?: return null, equalsOperand(b) ?: return null), pos = p)
                // P-327: a struct form (an interface or pointer inside) or a named slice, map or function type: the generated `Equals`, which compares the property
                // with Kotlin's `equals` (Go's `==` would compare the interface by identity, or not compile)
                sameClass && TypeMapper.valueEqualsByMethod(cls) -> Call(Selector(expr(a) ?: return null, "Equals", p), listOf(expr(b) ?: return null), pos = p)
                // P-781: `Box<Sq> == Box<Shape>` are two Go types, which `==` does not compare
                ProgramGenerics.differ(a.type, b.type) || ProgramGenerics.differ(b.type, a.type) ->
                    Call(Selector(Ident(imports.use(Templates.RT)), "Equals"), listOf(expr(a) ?: return null, expr(b) ?: return null), pos = p)
                sameClass && cls.isValue -> return bin(op, a, b, p) // a value class is its underlying Go value: `==` compares it (S3-14)
                sameClass && classes.hasEquals(cls) -> {
                    val fn = if (byReference()) "EqualsRef" else "Equals"
                    Call(Selector(Ident(imports.use(Templates.RT)), fn), listOf(expr(a) ?: return null, expr(b) ?: return null), pos = p)
                }
                sameClass -> return bin(op, a, b, p)
                else -> return null
            }
            return if (op == "!=") Unary("!", call, p) else call
        }

        /** P-704: true when `a == b` must reach the `equals` of the program for a null [b]: [a] may be of a class whose `equals` does something then, and [b] may be null. */
        private fun callsEquals(a: IrExpression, b: IrExpression): Boolean = nullEquals.isNotEmpty() && b.type.isNullable() && NullEqualsLowering.mayBeCalled(a.type, nullEquals)

        override fun equalsWithNull(a: IrExpression, b: IrExpression, p: SourcePos?): GoExpr? = if (callsEquals(a, b)) equalsWithNull("==", listOf(a, b), p) else null

        /**
         * P-704: `a == b` (or `!=`, [op]) that calls the `equals` of [args]`[0]` for a null `args[1]` too, as the JVM does: `a.Equals(rt.Erase(b))` of a reference to a class,
         * `rt.EqualsOther(a, b)` where it may be null itself, `rt.Equals(a, b)` where the class is only known at run time (it asks for null too, `rt/nullequals`).
         */
        private fun equalsWithNull(op: String, args: List<IrExpression>, p: SourcePos?): GoExpr? {
            val (a, b) = args
            val rt = Ident(imports.use(Templates.RT))
            fun operand(x: IrExpression): GoExpr? = expr(x)?.let { g -> if (isGoConstant(x) && TypeMapper.fqName(x.type) != null) typedForAny(x, g) else nullable(x, g) }
            val none = b is IrConst && b.value == null
            val left = operand(a) ?: return null
            val right = if (none) Ident("nil", p) else operand(b) ?: return null
            val call = when {
                !ElementEquality.byReference(a.type, classes::hasEquals) -> {
                    val na = nullsOf(a)
                    val nb = nullsOf(b)
                    if (!none && (na == -1L || nb == -1L || hasNonNullInside(b))) Call(Selector(rt, "EqualsNulls"), listOf(left, right, nullsLit(na, p), nullsLit(nb, p)), pos = p)
                    else Call(Selector(rt, "Equals"), listOf(left, right), pos = p)
                }
                a.type.isMarkedNullable() -> Call(Selector(rt, "EqualsOther"), listOf(left, right), pos = p)
                else -> Call(Selector(left, "Equals", p), listOf(if (none || TypeMapper.isAny(b.type)) right else Call(Selector(rt, "Erase"), listOf(right), pos = p)), pos = p)
            }
            return if (op == "!=") Unary("!", call, p) else call
        }

        /**
         * P-668: `a == b` where `a` is of a class with an `equals` of its own and `b` of another type (an inlined `eq<Any>(E(1), D(1))`): the `equals` of the program, as on
         * the JVM, which calls it with a null `b` too; a null `a` is equal to null (`rt.EqualsOther`). Null for any other pair.
         */
        private fun programEquality(op: String, args: List<IrExpression>, p: SourcePos?): GoExpr? {
            val (a, b) = args
            if (TypeMapper.isAny(a.type) || TypeMapper.isInterface(a.type) || TypeMapper.isTypeParam(a.type)) return null
            val cls = TypeMapper.userClass(a.type)?.takeIf { !it.isValue && classes.hasEquals(it) } ?: return null
            // what an `any` holds as Kotlin does: a class of the program, a primitive or `String` (also in the box of a nullable one), a collection that is not null
            // an interface or a type parameter as b is compared at run time already
            if (TypeMapper.isInterface(b.type) || TypeMapper.isTypeParam(b.type)) return null
            val other = TypeMapper.userClass(b.type)
            val held = when {
                other != null -> other !== cls && !(other.isValue && b.type.isMarkedNullable())
                TypeMapper.isCollection(b.type) -> true
                else -> Builtins.isComparable(TypeMapper.unboxedFq(b.type) ?: TypeMapper.fqName(b.type))
            }
            if (!held) return null
            val left = expr(a) ?: return null
            var right = expr(b) ?: return null
            if (isGoConstant(b) && TypeMapper.fqName(b.type) != null) right = typedForAny(b, right)
            val call = if (a.type.isMarkedNullable()) Call(Selector(Ident(imports.use(Templates.RT)), "EqualsOther"), listOf(left, right), pos = p)
            else Call(Selector(left, "Equals", p), listOf(if (b.type.isMarkedNullable()) Call(Selector(Ident(imports.use(Templates.RT)), "Erase"), listOf(right), pos = p) else right), pos = p)
            return if (op == "!=") Unary("!", call, p) else call
        }

        /**
         * P-494: `==` / `===` of two values of one of the stdlib's reference types ([TypeMapper.isStdlibReference]), as `assertEquals` / `assertSame` of a `Chan`
         * need it: channels compare in Go, every other one in `rt.Equals` / `rt.Same` (which can compare the func of a `Sequence` or a `Flow`). `==` of two
         * `Comparable<*>` (a Go `any`) is `rt.Equals` too. Function values stay reported (P-461). Null for any other pair.
         */
        private fun stdlibEquality(op: String, identity: Boolean, args: List<IrExpression>, p: SourcePos?): GoExpr? {
            if (args.all { TypeMapper.isChan(it.type) }) return bin(op, args[0], args[1], p)
            val references = args.all { TypeMapper.isStdlibReference(it.type) } || (!identity && args.all { TypeMapper.isGoAny(it.type) })
            if (!references || (!identity && args.any { neverEqualFunction(it, null) })) return null
            fun operand(x: IrExpression): GoExpr? = expr(x)?.let { g -> if (x.type.isMarkedNullable() && TypeMapper.isSequence(x.type)) funcOrNil(g) else g }
            val call = Call(Selector(Ident(imports.use(Templates.RT)), if (identity) "Same" else "Equals"), listOf(operand(args[0]) ?: return null, operand(args[1]) ?: return null), pos = p)
            return if (op == "!=") Unary("!", call, p) else call
        }

        /** True for `a.compareTo(b)` of `kotlin.Comparable` on a value whose type is a type parameter (`T : Comparable<T>`) or, in an inlined body, a class of the program (`level.coerceIn(a, b)`, P-10). */
        private fun isTypeParamCompare(c: IrCall): Boolean =
            c.symbol.owner.name.asString() == "compareTo" && (c.symbol.owner.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.Comparable" &&
                c.arguments.size == 2 && c.arguments[0]?.type?.let { TypeMapper.isTypeParam(it) || TypeMapper.userClass(it) != null } == true

        /**
         * True for `a.compareTo(b)` of `kotlin.Comparable` whose operands are primitives: the inlined body of `min()` / `sortedBy` over a `K : Comparable<K>`
         * keeps the interface member as its callee, but the inliner has substituted `Int` / `String` / ... for `K` (S3-23), so it is the Go operator.
         */
        private fun isPrimitiveComparableCompare(c: IrCall): Boolean =
            c.symbol.owner.name.asString() == "compareTo" && (c.symbol.owner.parent as? IrClass)?.kotlinFqName?.asString() == "kotlin.Comparable" && c.arguments.size == 2 &&
                c.arguments.all { a -> a?.type?.let { TypeMapper.fqName(it) }?.let { it in Operators.OWNERS || it == "kotlin.String" } == true }

        /**
         * `rt.Compare(a, b)`: Go has no constraint for `Comparable<T>` that admits both `int` and a class with a CompareTo method (ADR-0003). Both operands have one Go type:
         * a `T?` that Kotlin has narrowed is its value (P-583: the IR reads the `T?` itself, without a cast), and of a `T` and an `S : T` it is the `T`.
         */
        private fun compareCall(c: IrCall): GoExpr? {
            val a = c.arguments[0] ?: return null
            val b = c.arguments[1] ?: return null
            fun value(t: IrType): IrType = if (TypeMapper.isOpt(t)) TypeMapper.optBase(t) else t
            val type = value(a.type).let { ta -> value(b.type).let { tb -> if (boundedBy(ta, tb)) tb else ta } }
            return Call(Selector(Ident(imports.use(Templates.RT)), "Compare"), listOf(exprAs(a, type) ?: return null, exprAs(b, type) ?: return null), pos = pos(c))
        }

        /**
         * P-856: true for `c.compareTo(b)` (also from `c < b`) of a [c] whose static type is `Comparable<T>` itself, an `any` in Go, or an interface or abstract class of the program
         * that only inherits the `compareTo` of `Comparable` (`interface Shape : Comparable<Shape>`), which has no Go method for it. An enum has none either, but its ordinals.
         */
        private fun isComparableCompare(c: IrCall): Boolean {
            val callee = c.symbol.owner
            if (callee.name.asString() != "compareTo" || c.arguments.size != 2) return false
            val parent = callee.parent as? IrClass ?: return false
            if (parent.kotlinFqName.asString() == "kotlin.Comparable") return c.arguments[0]?.type?.classFqName?.asString() == "kotlin.Comparable"
            if (parent.kind != ClassKind.INTERFACE && parent.kind != ClassKind.CLASS) return false // an enum, or an entry with a body: `int(a) - int(b)`
            return callee.isFakeOverride && names.method(callee) == null && StdlibMembers.overridesComparable(callee)
        }

        /**
         * P-856: `rt.CompareTo(c, b)`: what the `Comparable<T>` holds is known at run time only. [b] is a value of the `T`, which Go infers from it; it is written where the Go value
         * says another type (`null`, a subclass). A `T` whose `compareTo` is the one of its base class is compared as the base class, whose Go method takes that.
         */
        private fun comparableCall(c: IrCall): GoExpr? {
            val b = c.arguments[1] ?: return null
            val declared = c.symbol.owner.parameters[1].type.substitute(substitution(c, c.symbol.owner))
            val type = declared.classOrNull?.owner?.takeIf { it.typeParameters.isEmpty() && TypeMapper.userClass(declared) === it }?.let(::comparableCompareTo)
                ?.parameters?.singleOrNull { it.kind == IrParameterKind.Regular }?.type?.takeIf { t -> t.classOrNull != null && t.classOrNull != declared.classOrNull && TypeMapper.userClass(t) != null }
                ?.let { if (declared.isMarkedNullable()) it.makeNullable() else it } ?: declared
            val receiver = expr(c.arguments[0] ?: return null) ?: return null
            val other = exprAs(b, type)?.let { typedForAny(b, it) } ?: return null
            val targs = if ((b as? IrConst)?.value == null && b is IrConst || hasOwnGoType(b, other, type) || TypeMapper.map(b.type) != TypeMapper.map(type)) listOf(goType(c, type) ?: return null) else emptyList()
            return Call(Selector(Ident(imports.use(Templates.RT)), "CompareTo"), listOf(receiver, other), targs = targs, pos = pos(c))
        }

        /** P-240 (GK-091): the Go stub class of [callee] when it is the `toString()` that a Go type inherits from `Any` (a fake override in the stub class), else null. */
        private fun goToString(callee: IrSimpleFunction): IrClass? {
            if (callee.name.asString() != "toString" || callee.parameters.any { it.kind != IrParameterKind.DispatchReceiver }) return null
            val owner = callee.parent as? IrClass ?: return null
            return owner.takeIf { GoStub.isStubClass(it) && StdlibMembers.overridesAny(callee) }
        }

        /**
         * P-346 (Q809), P-481: `rt.EqualsNulls(a, b, na, nb)` when rt cannot tell by the Go values which nil slices and maps are null, so the static types say it
         * ([TypeMapper.equalityNulls]): the type of [a] or [b] is a type parameter that may be a collection, or has a non-null collection inside (`List<List<P>>`, whose nil
         * element is a Go value that Kotlin reads as the empty list). Null for any other pair: the plain forms read a nil inside a value as null.
         */
        private fun nullsEquality(a: IrExpression, b: IrExpression, p: SourcePos?): GoExpr? {
            val na = nullsOf(a)
            val nb = nullsOf(b)
            if (na != -1L && nb != -1L && !hasNonNullInside(a) && !hasNonNullInside(b)) return null
            return Call(Selector(Ident(imports.use(Templates.RT)), "EqualsNulls"), listOf(wholeRead(a) ?: return null, wholeRead(b) ?: return null, nullsLit(na, p), nullsLit(nb, p)), pos = p)
        }

        /** [TypeMapper.equalityNulls] of the static type of [e] before an implicit cast (the receiver of `xs.equals(ys)` / `xs.hashCode()` is cast to `Any` in the IR). */
        private fun nullsOf(e: IrExpression): Long = TypeMapper.equalityNulls(uncast(e).type)

        /** P-481: true for a list or a map of arrays, which are compared by identity (`slices.EqualFunc(xs, ys, rt.SameArray)`) and not by what is in them. */
        private fun arrayElements(e: IrExpression): Boolean =
            ((uncast(e).type as? IrSimpleType)?.arguments?.lastOrNull() as? IrTypeProjection)?.type?.let { ElementEquality.isArray(it) } == true

        /** [TypeMapper.hasNonNullInside] of the static type of [e] before an implicit cast. */
        private fun hasNonNullInside(e: IrExpression): Boolean = TypeMapper.hasNonNullInside(uncast(e).type)

        /** True for a type parameter with an upper bound that is a class of the program (not an interface, which a value class or an enum may implement): its values are pointers or null (P-447). */
        private fun boundedByClass(t: IrType): Boolean {
            val seen = HashSet<org.jetbrains.kotlin.ir.declarations.IrTypeParameter>()
            fun bounded(x: IrType): Boolean = when (val owner = (x as? IrSimpleType)?.classifier?.owner) {
                is org.jetbrains.kotlin.ir.declarations.IrTypeParameter -> seen.add(owner) && owner.superTypes.any(::bounded)
                is IrClass -> TypeMapper.userClass(x) === owner && owner.kind == ClassKind.CLASS && !owner.isValue
                else -> false
            }
            return TypeMapper.isTypeParam(t) && !TypeMapper.isOpt(t) && bounded(t)
        }

        /**
         * P-461: reports and is true when [x], an operand that `rt` compares (compared with values of the type [wanted]), is a function value that Go makes for this
         * comparison alone, so that no other value is equal to it while Kotlin may find one: a bound reference (`obj::m` is a new Go method value each time, Kotlin
         * compares the receivers), an adapted reference (a new func literal), or a function value used as another function type (a new wrapper). The temporaries of an
         * inlined call that are read once (`remove(x)`) are followed; a `val` of the program is not, its value may be the one that was stored.
         */
        private fun neverEqualFunction(x: IrExpression, wanted: IrType?): Boolean {
            var v = uncast(x)
            var wrapped = wanted != null && funcWidens(v.type, wanted)
            while (!wrapped && v is IrGetValue) {
                val d = v.symbol.owner as? IrVariable ?: break
                if (d.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE && d.origin != IrDeclarationOrigin.IR_TEMPORARY_VARIABLE_FOR_INLINED_PARAMETER) break
                if (reads(d) != 1) break
                v = uncast(d.initializer ?: break)
                wrapped = funcWidens(v.type, d.type)
            }
            val reference = ((v as? IrBlock)?.takeIf { it.origin == IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE }?.statements?.lastOrNull() ?: v) as? IrFunctionReference
            // P-644: also the lambda that a bound reference with an adapter, or to a property, became (BoundReferenceLowering)
            val made = v is IrBlock && reference != null || v is IrFunctionExpression && v.origin == IrStatementOrigin.ADAPTED_FUNCTION_REFERENCE || reference?.let { r -> r.arguments.any { it != null } || hasOptAdapter(r.symbol.owner, r) } == true
            if (!wrapped && !made) return false
            unsupported(v, "comparison with a function value that is made here: " +
                (if (wrapped) "a function value used as another function type is a new Go wrapper" else "a bound or adapted function reference (`obj::method`) is a new Go func value each time") +
                ", which equals no other value, while Kotlin may find it equal. Keep the function value in a `val` and use that `val` here and where it is stored")
            return true
        }

        /** P-461: reports and is true for `a == b`, `a === b` of two function values: Go compares no funcs, `rt.Equals` does it for an `Any`. */
        private fun functionComparison(c: IrCall, args: List<IrExpression>): Boolean {
            if (args.size != 2 || !args.all { FuncTypes.isFunctionType(it.type) || it.type.classFqName?.asString()?.startsWith("kotlin.reflect.KFunction") == true }) return false
            unsupported(c, "comparison of two function values: Go has no `==` of funcs. Give one of them the type `Any` (`val x: Any = f; x == g`), or keep them in a list (`g in listOf(f)`): " +
                "both compare the identity of the function")
            return true
        }

        /** How often the body of the current function reads [d]. */
        private fun reads(d: IrVariable): Int {
            var n = 0
            currentFn?.body?.acceptChildren(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
                override fun visitGetValue(expression: IrGetValue) { if (expression.symbol == d.symbol) n++ }
            }, null)
            return n
        }

        /** [e] without the implicit casts around it. */
        private fun uncast(e: IrExpression): IrExpression {
            var x = e
            while (x is IrTypeOperatorCall && (x.operator == IrTypeOperator.IMPLICIT_CAST || x.operator == IrTypeOperator.IMPLICIT_NOTNULL)) x = x.argument
            return x
        }

        /**
         * An `rt.Nulls` value as a Go binary literal (`0b10`: the elements are nullable collections, P-346). P-405: a mask that holds every depth from some
         * depth on (a type parameter, [TypeMapper.nulls] is negative) is `rt.NullsAll`, without the depths above it `rt.NullsAll &^ 0b1` (`List<T>`).
         */
        private fun nullsLit(n: Long, p: SourcePos?): GoExpr = when {
            n == -1L -> Selector(Ident(imports.use(Templates.RT)), "NullsAll", p)
            n < 0L -> Binary("&^", Selector(Ident(imports.use(Templates.RT)), "NullsAll", p), BasicLit(LitKind.INT, "0b" + java.lang.Long.toBinaryString(n.inv()), p), p)
            else -> BasicLit(LitKind.INT, if (n == 0L) "0" else "0b" + java.lang.Long.toBinaryString(n), p)
        }

        /**
         * P-416 (Q1020, Q1021): the text of [g], the Go value of [e] (a collection, an array or a value of a type parameter), with the depths at which its
         * static type makes a nil slice or map `null` ([TypeMapper.textNulls]): `rt.ToString` where only the depths below the top are (the text of rt's
         * elements: `List<Int>`, `List<List<Int>?>`, `List<T>`), `rt.ToStringNull` where every depth is (`List<Int>?`, a `T` that may be a collection), and
         * `rt.ToStringNulls(v, n)` where some depth is a non-null collection below the top (`List<List<String>>`, whose nil element that Go made prints `[]`).
         */
        private fun textOf(e: IrExpression, g: GoExpr, p: SourcePos? = pos(e), type: IrType = e.type): GoExpr = when (val n = TypeMapper.textNulls(type)) {
            -2L -> Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(g), pos = p)
            -1L -> Call(Selector(Ident(imports.use(Templates.RT)), "ToStringNull"), listOf(g), pos = p)
            else -> Call(Selector(Ident(imports.use(Templates.RT)), "ToStringNulls"), listOf(g, nullsLit(n, p)), pos = p)
        }

        /**
         * P-472: `a == b` of two collections (a nullable one: [rtHelper] is `EqualsNull`): `slices.Equal(a, b)`, `slices.EqualFunc(a, b, rt.EqDouble)`, `maps.Equal(a, b)` ... where the
         * element type says how the elements compare ([ElementEquality]), else the run-time helper; a hashed set or map by its own `Equals`. A null collection is equal only to a null one, not to an empty one, which
         * those functions do not tell apart: `(a == nil) == (b == nil) && slices.Equal(a, b)`, for operands that can be read twice. A `MutableList` that is a pointer in Go
         * (ADR-0004) keeps the helper.
         */
        private fun collectionEquality(a: IrExpression, b: IrExpression, rtHelper: String, p: SourcePos?): GoExpr? {
            val l = wholeRead(a) ?: return null
            val r = wholeRead(b) ?: return null
            fun private(e: IrExpression) = (uncast(e) as? IrGetValue)?.let { lists.isPrivate(it.symbol) } == true
            // a hashed set or map is a pointer to a class of rt that has an Equals (ADR-0043)
            if (TypeMapper.isHashed(a.type) && TypeMapper.map(a.type) == TypeMapper.map(b.type)) return Call(Selector(Ident(imports.use(Templates.RT)), "EqualsRef"), listOf(l, r), pos = p)
            val typed = ElementEquality.ofElements(a.type, b.type, private(a), private(b), classes::hasEquals)
            // P-712: the elements are asked for a null counterpart; a key that the other map does not have reads as null there too, which `maps.EqualFunc` does not know
            val asked = nullEquals.isNotEmpty() && ((uncast(a).type as? IrSimpleType)?.arguments?.lastOrNull() as? IrTypeProjection)?.type?.let { NullEqualsLowering.mayBeCalled(it, nullEquals) } == true
            if (asked && TypeMapper.isMap(a.type)) return Call(Selector(Ident(imports.use(Templates.RT)), rtHelper), listOf(l, r), pos = p)
            val nullable = rtHelper == "EqualsNull"
            // P-481: nullable lists or maps of arrays that are read once (`f() == g()`): by identity there too
            if (typed != null && nullable && (typed.equality as? ElementEquality.Function)?.name == "SameArray" && !(rereadable(l) && rereadable(r)))
                return Call(Selector(Ident(imports.use(Templates.RT)), if (typed.pkg == "maps") "EqualArrayMaps" else "EqualArrayLists"), listOf(l, r), pos = p)
            if (typed == null || (nullable || typed.swapped) && !(rereadable(l) && rereadable(r))) 
                // P-346 (Q809): which nil elements are null (`List<List<Int>?>`) or empty, where the static types say it; an array element is no collection
                return (if (arrayElements(a) || arrayElements(b)) null else nullsEquality(a, b, p)) ?: Call(Selector(Ident(imports.use(Templates.RT)), rtHelper), listOf(l, r), pos = p)
            val pkg = typed.pkg
            val equal = when (val element = typed.equality) {
                is ElementEquality.Go -> Call(Selector(Ident(imports.use(pkg)), "Equal"), listOf(l, r), pos = p)
                is ElementEquality.Function -> {
                    val operands = if (typed.swapped) listOf(r, l) else listOf(l, r)
                    Call(Selector(Ident(imports.use(pkg)), "EqualFunc"), operands + Selector(Ident(imports.use(element.pkg)), if (asked && element.name == "EqualsRef") "EqualsRefNull" else element.name, p), pos = p)
                }
            }
            if (!nullable) return equal
            fun isNil(x: GoExpr) = Paren(Binary("==", x, Ident("nil", p), p), p)
            return Binary("&&", Binary("==", isNil(l), isNil(r), p), equal, p)
        }

        /** P-481: the stdlib's `Any?.hashCode()`, 0 for null. */
        private fun isNullableHash(f: IrSimpleFunction): Boolean = f.name.asString() == "hashCode" && (f.parent as? IrPackageFragment)?.packageFqName?.asString() == "kotlin"

        /** `x.hashCode()` of a nullable value ([typedHash] had no typed helper for it): the rt helpers answer 0 for null; a type they do not know as it is goes in as an `Any?`. */
        private fun nullableHash(c: IrCall, callee: IrSimpleFunction, p: SourcePos?): GoExpr? {
            val a = c.arguments[0] ?: return null
            if (NullableHash.nullSafe(a.type)) return anyCall(c, callee, p)
            return Call(Selector(Ident(imports.use(Templates.RT)), "HashCode", p), listOf(exprAs(a, callee.parameters[0].type) ?: return null), pos = p)
        }

        /**
         * P-472: the hash of a value whose static type names the rt helper: an enum or a defined Go number, string or bool is hashed as its underlying value
         * (`rt.HashLong(int64(l.Timeout))`), and in a generated `hashCode` a nullable property, whose null test [gokotlin.backend.lower.DataClassLowering] dropped
         * ([NullableHash.nullSafe]), by a helper that answers 0 for null: `rt.HashPtr(p.Age, rt.HashInt)`, `rt.HashPtr(p.Id, UserId.HashCode)`, `rt.HashRef(p.Next)`. Null for
         * any other call, whose Go (`rt.HashCode` ...) is right as it is.
         */
        private fun typedHash(c: IrCall, callee: IrSimpleFunction, p: SourcePos?): GoExpr? {
            if (callee.name.asString() != "hashCode" || c.superQualifierSymbol != null) return null
            val a = c.arguments.singleOrNull() ?: return null
            val t = a.type
            fun rt(name: String) = Selector(Ident(imports.use(Templates.RT)), name, p)
            val scalar = GoScalar.of(t)?.takeIf { !it.hasMethod("HashCode") }
            if (!t.isMarkedNullable()) return if (scalar == null) null else Call(rt(scalar.hashHelper), listOf(Conversion(scalar.hashParam, expr(a) ?: return null, p)), pos = p)
            if (!(isGeneratedMember(currentFn, "hashCode") || isNullableHash(callee)) || !NullableHash.nullSafe(t)) return null
            val value = t.makeNotNull()
            if (NullableHash.isBoxedPrimitive(t)) return Call(rt("HashPtr"), listOf(expr(a) ?: return null, rt(Operators.hashHelper(TypeMapper.fqName(value)!!))), pos = p)
            if (scalar != null && scalar.sameType && TypeMapper.isBoxed(t))
                return Call(rt("HashPtr"), listOf(Conversion(GoType.Pointer(scalar.hashParam), expr(a) ?: return null, p), rt(scalar.hashHelper)), pos = p)
            val cls = TypeMapper.userClass(t) ?: return null
            val g = expr(a) ?: return null
            val named = TypeMapper.map(value) as? GoType.Named
            if (cls.isValue && named != null) {
                val type = if (named.pkg != null) Selector(Ident(named.pkg!!, p), named.name, p) else Ident(named.name, p)
                return Call(rt("HashPtr"), listOf(g, Selector(type, "HashCode", p)), pos = p)
            }
            val method = cls.kind == ClassKind.CLASS && !cls.isValue && TypeMapper.map(t) is GoType.Pointer && classes.hasHashCode(cls)
            return Call(rt(if (method) "HashRef" else "HashCode"), listOf(g), pos = p)
        }

        /**
         * P-472: the body of the `equals` that Kotlin generates for a data class or a value class: `o, ok := other.(*X)` and `return ok && (x == o || x.A == o.A && ...)`, one
         * comparison per property in their order, which stops at the first difference as the `if (...) return false` of the IR do. Every line of it is the line of the
         * class, so the one `return` loses no position. The assertion is what `rt.Is` is: false for null and for another class. Null when [body] has another shape.
         */
        private fun generatedEquals(f: IrFunction, body: IrBlockBody): Block? {
            val parts = GeneratedEquals.of(f, body) ?: return null
            val p = pos(parts.cast)
            val test = rtAssertion(expr(parts.test) ?: return null)?.takeIf { it.kind == RtAssertion.Kind.IS && it.negated } ?: return null
            val cast = expr(parts.cast.initializer!!) as? TypeAssert ?: return null
            if (cast.type != test.target || (test.x as? Ident)?.name != (cast.x as? Ident)?.name || test.x !is Ident) return null
            // the receiver is no local that [freeName] knows: `o` of the class `Order` must not be hidden
            val receiver = (f.parent as? IrClass)?.let { names.receiver(it) }
            fun free(vararg names: String) = (names.asSequence() + generateSequence(1) { it + 1 }.map { "${names[0]}_$it" }).first { it != receiver && freeName(it) == it }
            val o = free("o", "that")
            val ok = free("ok")
            loopIterators[parts.cast.symbol] = o
            val terms = ArrayList<GoExpr>()
            fun add(term: GoExpr) { if (term is Binary && term.op == "&&") { add(term.l); add(term.r) } else terms += term }
            for (c in parts.comparisons) add(expr(c) ?: return Block(emptyList(), p)) // reported
            fun all(list: List<GoExpr>) = list.reduce { l, r -> Binary("&&", l, r, p) }
            val self = parts.self?.let { expr(it) ?: return Block(emptyList(), p) }
            // P-481: an instance of the class with other type arguments (`Box<Int>` and `Box<Any>`) is another Go type: its properties are compared as values of `Any`
            val cls = f.parent as? IrClass
            val generic = if (cls != null && cls.typeParameters.isNotEmpty() && self is Ident) {
                val method = names.partsMethod(cls)
                val type = GoType.Interface(listOf(Method(method, Signature(emptyList(), listOf(Param(null, GoType.Slice(GoType.Named(null, "any"))))))))
                fun parts(of: GoExpr) = Call(Selector(of, method, p), emptyList(), pos = p)
                val same = Call(Selector(Ident(imports.use(Templates.RT), p), "Equals", p), listOf(parts(self), parts(Ident(o, p))), pos = p)
                If(cond = Unary("!", Ident(ok, p), p), then = Block(listOf(
                    Assign(listOf(Ident(o, p), Ident(ok, p)), ":=", listOf(TypeAssert(cast.x, type, p)), p),
                    Return(listOf(Binary("&&", Ident(ok, p), same, p)), p),
                ), p), pos = p)
            } else null
            if (generic != null) return Block(listOf(
                Assign(listOf(Ident(o, p), Ident(ok, p)), ":=", listOf(cast), p), generic,
                Return(listOf(Binary("||", Binary("==", self!!, Ident(o, p), p), all(terms), p)), p),
            ), pos(f))
            val equal = if (self == null) all(listOf<GoExpr>(Ident(ok, p)) + terms) else Binary("&&", Ident(ok, p), Binary("||", Binary("==", self, Ident(o, p), p), all(terms), p), p)
            // P-475: `rt.Equals` calls the Equals of a value class also on a box (`Id?` in a list is a `*Id`) and with a box as the argument: `o, ok := rt.Unboxed[Id](other)`
            val other: GoExpr = if ((f.parent as? IrClass)?.isValue == true) Call(Selector(Ident(imports.use(Templates.RT), p), "Unboxed", p), listOf(cast.x), targs = listOf(cast.type), pos = p) else cast
            return Block(listOf(Assign(listOf(Ident(o, p), Ident(ok, p)), ":=", listOf(other), p), Return(listOf(equal), p)), pos(f))
        }

        override fun equalsParts(f: IrFunction): List<GoExpr>? {
            val parts = (f.body as? IrBlockBody)?.let { GeneratedEquals.of(f, it) } ?: return null
            return enter(f) { parts.comparisons.map { c -> expr((c as IrCall).arguments[0] ?: return null) ?: return null } }
        }

        /** The text of a nullable value type (a box, S3-09); a defined Go float (P-571) is asked by `rt.ToString`, fmt prints its `3.0` as `3`. */
        private fun boxText(e: IrExpression, g: GoExpr): GoExpr =
            if (GoScalar.of(e.type)?.isFloat == true) Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(g), pos = pos(e))
            else Templates.nullableToString(TypeMapper.unboxedFq(e.type), g, pos(e), imports)

        /**
         * P-571: the text of a value of the type [t], a non-null defined Go type that is no struct, interface, map, slice or func and has no String method: `string(name)`,
         * `strconv.Itoa(int(level))`, else `rt.ToString`. Null for any other type.
         */
        private fun goValueText(t: IrType): ((GoExpr, SourcePos?) -> GoExpr)? {
            if (t.isMarkedNullable()) return null
            val c = TypeMapper.goClass(t)?.takeIf { GoStub.isValue(it) && !GoStub.isContainer(it) && goCalls.stringMethod(it) == null } ?: return null
            val (fq, go) = GoScalar.of(t)?.text ?: return { g, p -> Call(Selector(Ident(imports.use(Templates.RT)), "ToString"), listOf(g), pos = p) }
            return { g, p -> Templates.toStringExpr(fq, Conversion(go, g, p), p, imports)!! }
        }

        /**
         * P-444: the members that a Go type inherits from `Any`, when they are those of the value: `hashCode` and `equals` of every Go type but a defined map, slice
         * or func type (`rt.HashCode` hashes a defined number or string as its underlying value, a struct pointer by its address), and `toString` of a defined type
         * that is neither a struct nor an interface and has no String method. Null for any other call.
         */
        private fun goValueMember(c: IrCall, callee: IrSimpleFunction, p: SourcePos?): GoExpr? {
            val name = callee.name.asString()
            if (name != "hashCode" && name != "equals" && name != "toString") return null
            val owner = callee.parent as? IrClass ?: return null
            if (!GoStub.isStubClass(owner) || GoStub.isContainer(owner) || !StdlibMembers.overridesAny(callee)) return null
            if (name == "toString" && (!GoStub.isValue(owner) || goCalls.stringMethod(owner) != null)) return null
            val args = c.arguments.map { a -> a?.let { wholeRead(it) } ?: return null }
            if (name == "toString") goValueText(c.arguments[0]!!.type)?.let { return it(args[0], p) }
            val helper = when (name) { "hashCode" -> "HashCode"; "equals" -> "Equals"; else -> "ToString" }
            return Call(Selector(Ident(imports.use(Templates.RT)), helper), args, pos = p)
        }

        /**
         * P-444: `==` / `!=` of the generated `equals` of a data class over a property of an array (identity, as on the JVM) or of a Go type: a struct pointer is
         * compared by identity (the Kotlin object without an `equals` of its own), a defined number, string or array type by Go's `==`, a nullable one and an
         * interface by `rt.Equals`. A defined map, slice or func type is not comparable and stays reported.
         */
        private fun dataClassGoEquality(args: List<IrExpression>, kind: CalleeKind.Operator, p: SourcePos?): GoExpr? {
            val fn = currentFn
            if (fn == null || (fn.origin != IrDeclarationOrigin.GENERATED_DATA_CLASS_MEMBER && fn.origin != IrDeclarationOrigin.GENERATED_FULL_VALUE_CLASS_MEMBER) || fn.name.asString() != "equals") return null
            if ((kind.op != "==" && kind.op != "!=") || args.size != 2 || args.any { it is IrConst }) return null
            val type = args[0].type
            val notNull = if (type.isMarkedNullable()) type.makeNotNull() else type
            val array = TypeMapper.fqName(notNull)?.let(Builtins::isArrayClass) == true
            val stub = TypeMapper.classOf(notNull)?.takeIf { GoStub.isStubClass(it) && !GoStub.isContainer(it) }
            val helper = when {
                array -> "SameArray"
                stub == null -> return null
                GoStub.isStruct(stub) -> null
                // P-472: the box of a defined Go number, string or bool: by value, no reflection
                (ElementEquality.of(type, classes::hasEquals) as? ElementEquality.Function)?.name == "EqPtr" -> "EqPtr"
                GoStub.isInterface(stub) || type.isMarkedNullable() && GoStub.isValue(stub) -> "Equals"
                else -> null
            }
            val l = wholeRead(args[0]) ?: return null
            val r = wholeRead(args[1]) ?: return null
            if (helper == null) return Binary(kind.op, l, r, p)
            val eq = Call(Selector(Ident(imports.use(Templates.RT)), helper), listOf(l, r), pos = p)
            return if (kind.op == "!=") Unary("!", eq, p) else eq
        }

        /** `x.toString()`, `x.equals(y)`, `x.hashCode()` of a value typed `Any` (S3-12, S3-20): the run-time functions of rt. */
        private fun anyCall(c: IrCall, callee: IrSimpleFunction, p: SourcePos?): GoExpr? {
            val nullable = c.arguments.getOrNull(0)?.type?.let { TypeMapper.isNullableCollection(it) } == true
            // P-166: a nullable array prints `null` for a nil slice too
            val nullableArray = c.arguments.getOrNull(0)?.type?.let { TypeMapper.isNullableArray(it) } == true
            return when (callee.name.asString()) {
                "toString" -> {
                    val recv = c.arguments[0] ?: return null
                    val g = wholeRead(recv) ?: return null
                    // P-416: a collection or a type parameter prints by the depths its static type makes null (textOf), any other value as it is
                    val t = uncast(recv).type
                    if (TypeMapper.isTypeParam(t) || TypeMapper.isCollection(t) || TypeMapper.isNullableCollection(t) || TypeMapper.isNullableArray(t)) textOf(recv, g, p, t)
                    else Call(Selector(Ident(imports.use(Templates.RT)), if (nullable || nullableArray) "ToStringNull" else "ToString"), listOf(g), pos = p)
                }
                "equals" -> if (c.arguments.any { a -> a != null && neverEqualFunction(a, null) }) null
                    // P-481: the arrays of `xs.equals(ys)` compare by identity, as in `xs == ys`
                    else if (c.arguments.all { a -> a != null && arrayElements(a) }) collectionEquality(uncast(c.arguments[0]!!), uncast(c.arguments[1]!!), if (c.arguments.any { TypeMapper.isNullableCollection(uncast(it!!).type) }) "EqualsNull" else "Equals", p)
                    else if (callsEquals(c.arguments[0] ?: return null, c.arguments[1] ?: return null)) equalsWithNull("==", listOf(c.arguments[0]!!, c.arguments[1]!!), p)
                    else nullsEquality(c.arguments[0] ?: return null, c.arguments[1] ?: return null, p)
                    ?: c.arguments.map { a -> a?.let { x -> wholeRead(x)?.let { if (isGoConstant(x)) typedForAny(x, it) else if (nullable) it else nullable(x, it) } } ?: return null }
                        .let { Call(Selector(Ident(imports.use(Templates.RT)), if (nullable) "EqualsNull" else "Equals"), it, pos = p) }
                // P-346 (Q809): a null element of a `List<List<Int>?>` hashes as 0, not as the empty list
                "hashCode" -> nullsOf(c.arguments[0] ?: return null).takeIf { it == -1L || hasNonNullInside(c.arguments[0]!!) }?.let { n ->
                    Call(Selector(Ident(imports.use(Templates.RT)), "HashCodeNulls"), listOf(wholeRead(c.arguments[0] ?: return null) ?: return null, nullsLit(n, p)), pos = p)
                } ?: Call(Selector(Ident(imports.use(Templates.RT)), if (nullable || nullableArray) "HashCodeNull" else "HashCode"), listOf(wholeRead(c.arguments[0] ?: return null) ?: return null), pos = p)
                else -> { unsupported(c, "call of ${callee.name} on a value of type Any"); null }
            }
        }

        /** True for `less(a, b)` and friends whose operands are integers or `Char` (a total order, so `!(a < b)` is `a >= b`). */
        /** True when nothing in [e] is a `Float` or a `Double`, so no comparison that its Go form is left with (`i < 0 || i >= n` of a constant `i`) can meet a NaN. */
        private fun readsNoFloat(e: IrExpression): Boolean {
            var found = false
            e.accept(object : IrVisitorVoid() {
                override fun visitElement(element: IrElement) {
                    if (element is IrExpression && element.type.classFqName?.asString().let { it == "kotlin.Float" || it == "kotlin.Double" }) found = true
                    if (!found) element.acceptChildren(this, null)
                }
            }, null)
            return !found
        }

        private fun isNonFloatComparison(e: IrExpression): Boolean {
            val c = e as? IrCall ?: return false
            val fq = TypeMapper.fqName(c.arguments.firstOrNull()?.type ?: return false)
            return fq != null && fq in Operators.OWNERS && fq != "kotlin.Float" && fq != "kotlin.Double" && fq != "kotlin.Boolean"
        }

        /** [e] in the words of a program; a node without a word of its own is "this expression". */
        private fun describe(e: IrElement): String = when (e) {
            is IrWhen -> if (e.origin == IrStatementOrigin.IF) "an `if`" else "a `when`"
            is IrLoop -> "a loop"
            is IrTry -> "a `try`"
            is IrCall -> "a call of `${e.symbol.owner.name.asString()}`"
            is IrVariable -> "a local declaration"
            is IrSetValue -> "an assignment"
            is IrReturn -> "a `return`"
            is IrThrow -> "a `throw`"
            is IrConst -> "a constant"
            is IrGetValue -> "a value"
            else -> "this expression"
        }
    }
}

/** Thrown inside an intrinsic expansion once a diagnostic about its argument was reported. */
private object Reported : Exception() { private fun readResolve(): Any = Reported; override fun fillInStackTrace(): Throwable = this }

/** The package of rt that gives `*rt.LinkedMap` and its like their JSON form (P-506). */
private const val LINKED_JSON = "github.com/CaspianVahagn/gokotlin/rt/linkedjson"

/** The package of rt whose init makes the comparisons of rt call the `equals` of the program for null (P-712). */
private const val NULL_EQUALS = "github.com/CaspianVahagn/gokotlin/rt/nullequals"

/** P-784: the way out for an array of `() -> Unit` where the declaration has a `() -> T`. */
private const val UNIT_FUNCTIONS = "make it where it goes, `arrayOf({ .. })`, or in a function with that type parameter, `fun <T> functions(f: () -> T): Array<() -> T> = arrayOf(f)`"

/** The fields of `rt.Pair` / `rt.Triple` in the order of the components (rt/tuples.go). */
private val TUPLE_FIELDS = listOf("First", "Second", "Third")

/** P-750: the exception types whose value may be a GoError (its supertypes and itself); no RuntimeException is one. */
private val GO_ERROR_STATIC_TYPES = setOf("kotlin.GoError", "kotlin.Exception", "kotlin.Throwable")

/** The collection literals of `kotlin.collections` that are made at a wider expected type (P-202, `IrToGo.literalRetype`). */
/** P-334 (MK-19): the collection types that a cast may name with concrete type arguments ([collectionCastTarget]); the first two are lists, [LIST_CASTS]. */
private val LIST_CASTS = setOf("kotlin.collections.List", "kotlin.collections.Collection")
private val COLLECTION_CASTS = LIST_CASTS + setOf("kotlin.collections.LinkedHashMap", "kotlin.collections.LinkedHashSet", "kotlin.collections.MutableList", "kotlin.collections.Map", "kotlin.collections.MutableMap", "kotlin.collections.Set", "kotlin.collections.MutableSet")

private val RETYPED_LITERALS = setOf("listOf", "emptyList", "setOf", "mutableSetOf", "emptySet", "mapOf", "mutableMapOf", "emptyMap")

private val VALUE_BUILTINS = setOf("len", "cap", "append", "make", "new", "min", "max", "complex", "real", "imag")

/** P-291: the `fResult` wrappers of rt/gocall.go and the number of results of the Go call each one takes (the `error` included). */
private val RESULT_WRAPPERS = mapOf("ResultErr" to 1, "ResultOf" to 2, "ResultOfBytes" to 2, "ResultOfPtr" to 2, "ResultOf2" to 3, "ResultOf3" to 4)

/** P-468: the key types that `cmp.Compare` orders as Kotlin does (Go orders strings by their bytes, which is the code point order of the dialect). */
private val ORDERED_KEYS: Set<String> = linkedSetOf("kotlin.Byte", "kotlin.Short", "kotlin.Int", "kotlin.Long", "kotlin.Char", "kotlin.String") + gokotlin.backend.codegen.Operators.UNSIGNED

/** P-461: the templates of `contains` / `indexOf` / `lastIndexOf` that compare with `rt.Equals`. */
private val RT_LOOKUPS = Regex("`\\.(ListContains|ListIndexOf|ListLastIndexOf)\\(")

/** P-346: the rt equality templates that have a `Nulls` form (`rt.ListContains($0, $1)` -> `rt.ListContainsNulls($0, $1, ne, nx)`): group 1 the package, group 2 the name. */
private val NULLS_FORMS = Regex("""(`github\.com/CaspianVahagn/gokotlin/rt`)\.(ListContains|ListIndexOf|ListLastIndexOf|Equals)\(\$0, \$1\)""")

/** The element types whose Go `==` is Kotlin's `equals` (P-176): `slices.Contains` serves their lists. Not `Double` / `Float`: `==` of Go is IEEE, `equals` compares the bits. */
private val GO_EQUAL_ELEMENTS = setOf(
    "kotlin.Int", "kotlin.Long", "kotlin.Short", "kotlin.Byte", "kotlin.Char", "kotlin.Boolean", "kotlin.String",
    "kotlin.UInt", "kotlin.ULong", "kotlin.UShort", "kotlin.UByte",
)

/** P-572: the key types that Go infers from an untyped constant (`rt.Variable(1)` is an `int`). */
private val INFERRED_KEYS = setOf("int", "string", "rune", "bool")

private class VarargPart(val expr: IrExpression, val spread: Boolean)

/** P-184 (Q517): the kinds of operand of a type operator that are no Go interface value: a primitive or `String` value, a box of one (`Int?`, `*int`), the `null` literal. */
private enum class ValueOperand { VALUE, BOXED, NULL }

/** A local value narrowed by an `if (x is T)` (S3-08): the Go name of its narrowed temporary, its Go type, and whether the branch reads it. */
private class Narrowing(val name: String, val type: GoType) { var used = false; var struct: GoType.Named? = null }

/**
 * P-378 (Q881): the subject of a narrowing that is no local: a `val` property read from a stable receiver (`h.last`), which Kotlin smart-casts like a local.
 * [receiver] is the local, parameter or `this` the property is read from, [property] the property (or the field of a field read).
 */
private data class PropertySubject(val receiver: IrSymbol, val property: IrSymbol)

/** P-377: an inlined rt helper of an interface (`rt.Is[I](x)`, `!rt.Is[I](x)`, `rt.As[I](x, "I")`, `rt.AsOrNil[I](x)`), see `FileGen.rtAssertion`. */
private class RtAssertion(val kind: Kind, val negated: Boolean, val x: GoExpr, val target: GoType, val to: GoExpr?) {
    enum class Kind { IS, AS, AS_OR_NIL }
}

private val BOOL = GoType.Named(null, "bool")

/** A way out of a `try` closure (S4-02): a `return` of the function, or a `break` / `continue` of a loop that is outside of the closure. */
private data class EscapeKey(val kind: Int, val loop: IrElement?) {
    companion object {
        const val BREAK = 1
        const val CONTINUE = 2
        const val SELECT = 3 // `return@case` of a `select` case: [loop] is the select call (P-31)
        val RETURN = EscapeKey(0, null)
    }
}

/**
 * The `try` closure whose body is being generated. [base] is the number of loops and switches that were open when the closure began (a jump
 * to one of them leaves the closure), [keys] the ways out, [flag] the Go variable that tells which one was taken (a `bool` for one way, an `int`
 * numbering the keys from 1 otherwise; null when the closure has no way out or, being [nothing], a single one), [result] the variable that
 * carries the value of a `return`.
 */
private class TryFrame(val base: Int, val keys: List<EscapeKey>, val flag: String?, val boolFlag: Boolean, val result: String?, val nothing: Boolean) {
    /** P-848: the code being generated runs after another way out may have set the flag (a jump in the `finally` block): the last way out sets it too. */
    var flagged = false

    /** Generates the `finally` block [block]; see [flagged]. */
    inline fun <T> inFinally(flagged: Boolean, block: () -> T): T {
        this.flagged = flagged
        try { return block() } finally { this.flagged = false }
    }
}

/** P-244: the Go names of a map lookup that is `value, flag := m[k]` (see `FileGen.splitLookups`); null when nothing reads the one or the other. */
private class SplitLookup(val value: String?, val flag: String?, val results: Boolean = false)

/** P-243: the read of the final [field] of the object in [receiver], a key of `FileGen.knownNonNull`. */
private data class FieldOf(val receiver: IrSymbol, val field: IrSymbol)

/** P-272: what every check of an error check needs to print its copy of the catch (`errorCatch`); [completes]: the catch can complete. */
private class ErrorCatch(val c: IrCatch, val kind: String, val type: GoType, val rt: Ident, val err: String, val completes: Boolean)

/**
 * P-366: the components that the stores into the result temporary of a destructured `if` / `when` assign (`IrToGo.FileGen.pairBranches`): [lhs] one Go name per
 * component (`_` for one that is not declared, the test's variable for an undeclared niche), [flag] the `ok` flag of a nullable [form] with one, [types] the
 * Kotlin types of the components.
 */
private class PairTargets(val lhs: List<String>, val flag: String?, val form: PairResults.Form, val types: List<IrType>)

/** P-737: the operand of a type operator is of a final class (of the program, or a stdlib class with identity) and the target a class: whether each value of it is an instance. */
private class FinalOperand(val sameClass: Boolean, val holds: Boolean)

/** P-737: the Go of a type operator that the static types decide; [expr] is null when an error was reported. */
private class Decided(val expr: GoExpr?)
