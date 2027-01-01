package gokotlin.backend.codegen

import gokotlin.backend.SourceLayer
import gokotlin.backend.SourceLayers
import gokotlin.backend.lower.capturedFrom
import gokotlin.backend.ExternalTests
import gokotlin.backend.Builtins
import gokotlin.backend.GoConstants
import gokotlin.backend.GoktOrigins
import gokotlin.backend.HeaderDeclarations
import gokotlin.backend.TypeMapper
import org.jetbrains.kotlin.descriptors.ClassKind
import org.jetbrains.kotlin.descriptors.DescriptorVisibilities
import org.jetbrains.kotlin.descriptors.Modality
import org.jetbrains.kotlin.ir.util.isFunction
import org.jetbrains.kotlin.ir.util.isSuspendFunction
import org.jetbrains.kotlin.ir.IrElement
import gokotlin.backend.lower.NestedClasses
import gokotlin.backend.lower.isConstRead
import gokotlin.backend.lower.SequenceScopeLowering
import org.jetbrains.kotlin.ir.declarations.IrClass
import org.jetbrains.kotlin.ir.expressions.IrConst
import org.jetbrains.kotlin.ir.expressions.IrDelegatingConstructorCall
import org.jetbrains.kotlin.ir.expressions.IrGetEnumValue
import org.jetbrains.kotlin.ir.expressions.IrTypeOperator
import org.jetbrains.kotlin.ir.expressions.IrTypeOperatorCall
import org.jetbrains.kotlin.ir.declarations.IrConstructor
import org.jetbrains.kotlin.ir.declarations.IrDeclaration
import org.jetbrains.kotlin.ir.declarations.IrEnumEntry
import org.jetbrains.kotlin.ir.declarations.IrDeclarationOrigin
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithName
import org.jetbrains.kotlin.ir.declarations.IrDeclarationWithVisibility
import org.jetbrains.kotlin.ir.declarations.IrFile
import org.jetbrains.kotlin.ir.declarations.IrFunction
import org.jetbrains.kotlin.ir.declarations.IrParameterKind
import org.jetbrains.kotlin.ir.declarations.IrProperty
import org.jetbrains.kotlin.ir.declarations.IrSimpleFunction
import org.jetbrains.kotlin.ir.declarations.IrTypeParameter
import org.jetbrains.kotlin.ir.declarations.IrTypeParametersContainer
import org.jetbrains.kotlin.ir.declarations.IrValueParameter
import org.jetbrains.kotlin.ir.declarations.IrVariable
import org.jetbrains.kotlin.ir.declarations.IrValueDeclaration
import org.jetbrains.kotlin.ir.types.IrSimpleType
import org.jetbrains.kotlin.ir.types.classOrNull
import org.jetbrains.kotlin.ir.types.IrType
import org.jetbrains.kotlin.ir.types.IrTypeProjection
import org.jetbrains.kotlin.ir.types.classFqName
import org.jetbrains.kotlin.ir.util.fileOrNull
import org.jetbrains.kotlin.ir.util.superTypes
import org.jetbrains.kotlin.ir.types.isMarkedNullable
import org.jetbrains.kotlin.ir.visitors.IrVisitorVoid
import org.jetbrains.kotlin.ir.expressions.IrCall
import org.jetbrains.kotlin.ir.expressions.IrFunctionAccessExpression
import org.jetbrains.kotlin.ir.expressions.IrFunctionReference
import org.jetbrains.kotlin.ir.visitors.acceptChildrenVoid
import org.jetbrains.kotlin.ir.symbols.IrSymbol
import org.jetbrains.kotlin.ir.expressions.IrGetValue
import org.jetbrains.kotlin.ir.expressions.IrConstructorCall
import org.jetbrains.kotlin.ir.util.kotlinFqName
import gokotlin.goast.GoExpr
import gokotlin.goast.GoNames as GoSyntax
import gokotlin.goast.GoType
import gokotlin.goast.Ident
import gokotlin.goast.Selector
import gokotlin.goast.SourcePos

/**
 * The rules that turn a Kotlin name into a Go name (plan D22, section 3.2). All of them are pure functions of the name, so the
 * result never depends on iteration order of anything unordered.
 *
 * - invalid characters (backticked Kotlin names: `my name`) become `_`, a leading digit gets a `_` in front;
 * - a Go keyword, a predeclared identifier the generated code uses, `init`, and a name of the shape `_t<digits>` (the compiler
 *   temporaries) get the suffix `_` (`type` -> `type_`, `len` -> `len_`, `_t1` -> `_t1_`), repeated until the name is free;
 * - `public` (the Kotlin default) declarations are exported (`fib` -> `Fib`), `internal` / `private` ones are unexported;
 * - `main` of package `main` stays `main`.
 */
object GoNameRules {
    /**
     * True when the accessors of [p] are methods although they are default accessors: a member of an interface is a method set, and a
     * property that overrides one has to provide the methods (so its field is `x_` and a read of it is `p.X()`). Depends on [p] alone, so a lowering may ask it too (P-274).
     */
    fun hasAccessorMethods(p: IrProperty): Boolean =
        (p.parent as? IrClass)?.kind.let { it == ClassKind.INTERFACE || it == ClassKind.ENUM_CLASS } ||
            // the value of a value class is its property: its getter is the method `Raw()` (S3-14); one of several properties is a field as in a final class (P-347)
            (p.parent as? IrClass)?.let { it.isValue && !TypeMapper.isMultiFieldValueClass(it) } == true ||
            // a property of an open class is reached through the interface value: methods (S3-06)
            ((p.parent as? IrClass)?.let { TypeMapper.isOpenClass(it) } == true && p.visibility != DescriptorVisibilities.PRIVATE) || p.getter?.overriddenSymbols?.isNotEmpty() == true || p.setter?.overriddenSymbols?.isNotEmpty() == true ||
            listOfNotNull(p.getter, p.setter).any { it.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR } ||
            // a lateinit property checks its reads: the accessors are methods that carry the check (P-09, Q85)
            p.isLateinit

    /**
     * P-336 (MK-06): true when the method [f], whose exported Go name is [goName], is one that `go vet` (stdmethods) would report: it is named like a method that vet checks
     * and its Go signature is not that method's. Vet checks a method of these names whatever it takes (`WriteByte`, `ReadByte`, `MarshalJSON`, ...), compares the spelling of
     * the types (`byte`, which a Kotlin `UByte` is not: Go prints it `uint8`) and wants results that a Kotlin function does not have (`(byte, error)`); of `Seek`, `Format`,
     * `Scan`, `ReadFrom` and `WriteTo` it checks only a method whose first parameter is the one that makes it that method (`int64`, `fmt.State`, `fmt.ScanState`, `io.Reader`,
     * `io.Writer`), so `peek()` or `seek(x: Int)` keep their names. `UnreadByte() error` and `UnreadRune() error` (a `@Throws` function without a result) fit and keep theirs.
     * A member that implements a Go interface has the Go name anyway (GoImplements) and is not asked.
     */
    fun breaksStdMethod(goName: String, f: IrSimpleFunction): Boolean {
        val params = f.parameters.filter { it.kind == IrParameterKind.Regular || it.kind == IrParameterKind.ExtensionReceiver }
        val first = params.firstOrNull()?.type?.let { TypeMapper.fqName(it) }
        return when (goName) {
            "WriteByte", "ReadByte", "ReadRune", "GobDecode", "GobEncode", "MarshalJSON", "UnmarshalJSON", "MarshalXML", "UnmarshalXML" -> true
            "UnreadByte", "UnreadRune" -> !(params.isEmpty() && TypeMapper.isUnit(f.returnType) && f.annotations.any { it.type.classFqName?.asString() == "kotlin.Throws" })
            "Seek" -> first == "kotlin.Long"
            "Format" -> first == "go.fmt.State"
            "Scan" -> first == "go.fmt.ScanState"
            "ReadFrom" -> first == "go.io.Reader"
            "WriteTo" -> first == "go.io.Writer" && params.size == 1
            else -> false
        }
    }

    /** The Go methods of `toString`, `hashCode` and `equals` (S3-12): only an override of those members has them (P-445). */
    private val ANY_METHODS = setOf("String", "HashCode", "Equals")

    /**
     * P-445 (MQ-002): true when Go would call the member [f], whose exported Go name is [goName], by itself: `fmt` prints a value through `String() string`, `GoString() string` or
     * `Error() string`, `rt` compares and hashes one through `Equals(any) bool` and `HashCode() int`, `errors` asks `As(any) bool`, the encoders ask `MarshalText`, `AppendText` and their
     * binary twins. Go looks such a method up by its name and its exact signature, so `fun error(message: String)` and `fun string(key: String)` keep their names. In an open class
     * or an interface the three methods of `Any` are taken whatever the signature is: a subclass may override `toString`, and one Go method set has one `String`.
     * `Format`, `MarshalJSON` and the other names that `go vet` checks are [breaksStdMethod]'s. `Len`, `Less` and `Swap` are free: Go never looks for a `sort.Interface` in a
     * value, the program names it. The caller leaves out what is meant to be that method: an override of `toString`, a member that implements a Go interface, `@GoName`.
     */
    fun pickedUpByGo(goName: String, f: IrSimpleFunction): Boolean {
        val owner = f.parent as? IrClass
        if (goName in ANY_METHODS && owner != null && (owner.kind == ClassKind.INTERFACE || TypeMapper.isOpenClass(owner))) return true
        if (f.isSuspend) return false // it takes the context
        val params = f.parameters.filter { it.kind == IrParameterKind.Regular || it.kind == IrParameterKind.ExtensionReceiver }
        if (params.any { it.varargElementType != null }) return false
        val throws = f.annotations.any { it.type.classFqName?.asString() == "kotlin.Throws" }
        // a type parameter of a generic class may be the type: `Box[string]` has `String() string` when `Box[T]` has `String() T`
        fun result(fqName: String): Boolean = !throws && f.returnType.let { t -> (t as? IrSimpleType)?.classifier?.owner is IrTypeParameter || (TypeMapper.fqName(t) == fqName && !t.isMarkedNullable()) }
        // P-751: also a type that is `any` in Go without being `Any` (`Comparable<*>`)
        fun anyParam(): Boolean = params.singleOrNull()?.type?.let { TypeMapper.isGoAny(it) || (it as? IrSimpleType)?.classifier?.owner is IrTypeParameter } == true
        // P-751: an `Array<UByte>?` is the same `[]uint8` as the non-null one, and `Box[[]uint8]` has it where `Box[T]` says `T` (a `T?` is another Go type, `rt.Opt[T]`)
        fun bytes(t: IrType): Boolean = (t as? IrSimpleType)?.classifier?.owner is IrTypeParameter && !t.isMarkedNullable() ||
            (TypeMapper.map(t) as? GoType.Slice)?.elem.let { it is GoType.Named && it.pkg == null && (it.name == "uint8" || it.name == "byte") }
        return when (goName) {
            "String", "GoString", "Error" -> params.isEmpty() && result("kotlin.String")
            "HashCode" -> params.isEmpty() && result("kotlin.Int")
            "Equals", "As" -> anyParam() && result("kotlin.Boolean")
            "MarshalText", "MarshalBinary" -> throws && params.isEmpty() && bytes(f.returnType)
            "UnmarshalText", "UnmarshalBinary" -> throws && params.size == 1 && bytes(params[0].type) && TypeMapper.isUnit(f.returnType)
            "AppendText", "AppendBinary" -> throws && params.size == 1 && bytes(params[0].type) && bytes(f.returnType)
            else -> false
        }
    }

    /** The context parameter of every suspend function, method and lambda (ADR-0029, P-27): a user name `ctx` in a function that has one is renamed (`ctx_`). */
    const val CTX = "ctx"

    /** The predeclared identifiers that generated code refers to (types of the primitive mapping, `len`, `append`, `nil`, ...): a Kotlin name must not shadow them. */
    val PREDECLARED: Set<String> = linkedSetOf(
        "bool", "byte", "rune", "string", "error", "any",
        "int", "int8", "int16", "int32", "int64", "uint", "uint8", "uint16", "uint32", "uint64", "uintptr", "float32", "float64",
        "true", "false", "nil", "iota", "len", "cap", "append", "copy", "make", "new", "panic", "recover",
        // P-424 (Q1075): the other builtins too (a template of the stdlib calls `max(a, b)`, `clear(m)`, `close(ch)`; a local `max` would hide them)
        "min", "max", "clear", "close", "delete", "complex", "real", "imag", "print", "println", "comparable", "complex64", "complex128",
    )

    /** Qualifiers of the packages generated code imports; a local of that name would shadow the import. */
    val IMPORT_QUALIFIERS: Set<String> = linkedSetOf(
        "fmt", "math", "strconv", "strings", "errors", "os", "rt", "context",
        // standard packages that `@GoIntrinsic` templates of the stdlib name (S2-06, S2-03); a package added there is added here
        "slices", "maps", "iter", "sort", "cmp", "utf8", "unicode", "bytes", "rand", "time", "sync", "bufio", "io", "testing",
        // the rt subpackage the String conversions of S2-07 name
        "strutil",
        // P-515: rt/regex
        "regex",
        // P-520: rt/grapheme
        "grapheme",
    )

    private val TEMPORARY = Regex("_t[0-9]+")

    /** The predeclared values: a local of their name is always escaped (`nil_`), shadowed they would read as the literal (P-245). */
    val PREDECLARED_VALUES: Set<String> = linkedSetOf("nil", "true", "false")

    /** True for a name of the shape of the compiler temporaries, `_t<digits>`. */
    fun isTemporaryShape(name: String): Boolean = TEMPORARY.matches(name)

    /** Characters that are not allowed in a Go identifier become `_`; an empty result or a leading digit gets a `_` prefix. */
    fun sanitize(name: String): String {
        if (GoSyntax.isValidIdentifier(name)) return name
        // P-645 (GG-009): a name without a letter or digit (`×`, `·`) is named by its code points (`U00D7`), not by underscores that meet each other
        if (name.isNotEmpty() && name.none { it.isLetterOrDigit() || it == '_' }) return name.codePoints().toArray().joinToString("") { "U%04X".format(it) }
        val cleaned = name.map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("")
        return if (cleaned.isEmpty() || cleaned[0].isDigit()) "_$cleaned" else cleaned
    }

    /** True when [name] (already sanitised) cannot be used as it is. */
    fun needsEscape(name: String): Boolean =
        name in GoSyntax.KEYWORDS || name in PREDECLARED || name == "init" || name == "_" || TEMPORARY.matches(name)

    /** Export rule: the first letter is upper case for an exported name, lower case otherwise (Go exports by the case of the first letter). */
    fun withCase(name: String, exported: Boolean): String =
        if (exported) name.replaceFirstChar { it.uppercaseChar() } else if (isScreamingCase(name)) screamingToCamel(name) else if (isAllCapsWord(name)) name.lowercase() else name.replaceFirstChar { it.lowercaseChar() }

    /**
     * P-410 (Q867): a single all-caps word (`URL`, `ABC`, `HTTP2`: upper case letters and digits, no `_`, starting with a letter, at least two letters). Its unexported
     * Go name is the word in lower case (`url`), as Go writes an initialism, not the first letter lowered (`uRL`). [allCapsFallback] is the old form, which a scope
     * takes back when the lower case name would meet another name of it.
     */
    fun isAllCapsWord(name: String): Boolean =
        name.isNotEmpty() && name[0].isUpperCase() && name.all { (it.isLetter() && it.isUpperCase()) || it.isDigit() } && name.count { it.isLetter() } >= 2

    /** P-410 (Q867): the name an unexported all-caps word had before (`uRL`) when [cased] is its lower case form ([withCase]) of [base]; null for any other name. */
    fun allCapsFallback(base: String, cased: String): String? =
        if (isAllCapsWord(base) && cased == base.lowercase() && cased != base.replaceFirstChar { it.lowercaseChar() }) base.replaceFirstChar { it.lowercaseChar() } else null

    /**
     * P-367: a SCREAMING_CASE name (`MAX_CHILD_RUNE_SCAN`: upper case letters, digits and `_`, at least one `_`, starting with a letter). Its unexported Go name is
     * lower camel case (`maxChildRuneScan`), not the first letter lowered (`mAX_CHILD_RUNE_SCAN`). An exported name keeps its spelling: the Kotlin name is the Go API.
     */
    fun isScreamingCase(name: String): Boolean =
        name.contains('_') && name[0].isUpperCase() && name.all { it.isUpperCase() || it.isDigit() || it == '_' }

    /** P-367: `MAX_CHILD_RUNE_SCAN` -> `maxChildRuneScan`; the words are the parts between the `_`, lower case, each after the first capitalised. */
    fun screamingToCamel(name: String): String =
        name.split('_').filter { it.isNotEmpty() }.mapIndexed { i, w -> w.lowercase().let { if (i == 0) it else it.replaceFirstChar { c -> c.uppercaseChar() } } }.joinToString("")

    private val TEST_PREFIXES = listOf("Test", "Benchmark", "Example", "Fuzz")

    /** True when `go test` / `go vet` would take a top-level function of this name in a `_test.go` file for a test, benchmark, example or fuzz target: the prefix, then not a lower case letter. */
    fun readAsTestFunction(name: String): Boolean = TEST_PREFIXES.any { p -> name.startsWith(p) && (name.length == p.length || !name[p.length].isLowerCase()) }

    /** The Kotlin default visibility is `public` -> exported; everything else is unexported. */
    fun isExported(d: IrDeclaration): Boolean =
        (d as? IrDeclarationWithVisibility)?.visibility == DescriptorVisibilities.PUBLIC
}

/**
 * The one authority for Go names of one Go package (all user files together): computed once, before code generation, from
 * the declarations only, in declaration order (files in the given order). IrToGo asks it for declarations and references alike.
 *
 * Package level ([top], [property]): case by visibility, escape, overload mangling (`parse_String`, `parse_Int` when several
 * functions end up with one name), then clashes of whatever kind (`foo` / `Foo` both exported, a property and a function, two
 * files) are resolved by a numeric suffix (`Foo_2`): a type keeps the name, then a value, then a function (P-163, ADR-0047), declaration order within one kind. Members (S3-01) are meant to join the same scheme:
 * they register entries in [PackageScope] with their own desired names.
 *
 * Locals ([local]): a name is kept as written unless it is invalid, a keyword, a predeclared identifier, an import qualifier,
 * a compiler temporary shape or a package-level Go name (a local `sum` must not hide the function `sum` that the same body
 * calls); then it is escaped with a `_` suffix. The mapping is per top-level declaration, so the same Kotlin name always
 * gets the same Go name inside it.
 */
class GoNaming(userFiles: List<IrFile>, private val packages: PackageMap? = null, goQualifiers: (List<IrFile>) -> Set<String> = { emptySet() }, private val keyClasses: Map<IrClass, SourceLayer> = emptyMap(), private val layers: SourceLayers = SourceLayers(), private val exportCheck: Boolean = false, private val libraryMode: Boolean = false, private val header: HeaderDeclarations? = null, defaultHelpers: Map<IrValueParameter, IrSimpleFunction> = emptyMap()) {
    /**
     * P-198c: the program's files and the library headers it is compiled against: what the source compile (ADR-0045 A) counts as the files of the project, for the
     * package count, `main` and the package qualifiers. The header's declarations are named from the header only ([seedHeader]).
     */
    private val projectFiles: List<IrFile> = if (header == null) userFiles else userFiles + header.files

    /**
     * True when the project has several Go packages: `internal` (visible in the whole module) is then exported, a Go package boundary being all that Go knows (S8-02).
     * P-198d ([libraryMode], ADR-0045 B' rule 6): a library compiled alone is always one of several packages, the program's being another, so it exports as under A.
     */
    private val exportInternal: Boolean = packages != null && (libraryMode || severalPackages(projectFiles))

    /** P-809: [exportInternal] for the main sources: a package that only the tests or fixtures have is no reason to export, unless it needs what is not exported otherwise ([SourceLayers.needInternals]). */
    private val mainExportsInternal: Boolean = exportInternal && (libraryMode || severalPackages(layers.upTo(SourceLayer.MAIN, projectFiles)) || layers.needInternals(userFiles))

    private fun severalPackages(files: List<IrFile>): Boolean = files.filter(ExternalTests::countsAsPackage).map { it.packageFqName.asString() }.distinct().size > 1

    private fun exportsInternal(d: IrDeclaration): Boolean = if (layers.of(d) == SourceLayer.MAIN) mainExportsInternal else exportInternal

    /**
     * P-300: a library is a compile without a program, no file of the project declares a top-level `fun main`; its exported overloads are a Go API even without `--export-check`.
     * P-198d: not a library-mode compile, the library of a program: its Go is read by the program's Go only (under A it was compiled with the program and said nothing either).
     */
    private val isLibrary: Boolean = !libraryMode && projectFiles.none { f -> layers.of(f) != SourceLayer.TESTS && f.declarations.any { it is IrSimpleFunction && it.name.asString() == "main" && it.correspondingPropertySymbol == null } }

    companion object {
        private const val SELF_GUARD = "selfOrPanic"
        /** The [ObjectPart] of [companionStart]; no part of [OBJECT_PARTS], as a header records it only when the function is made (role `start`). */
        const val START = "start"
        /** The [ObjectPart]s of a class, as [headerNames] lists them. */
        private val OBJECT_PARTS = listOf("global", "instance", "clinit", "key", "base", "setself", "samfunc", "wtype", "wvalue", "clinitfn")
    }

    private val renamed = ArrayList<Rename>()
    private val problemList = ArrayList<Problem>()
    private val internalList = ArrayList<InternalExport>()
    /** P-328 (MK-11): the `protected` members exported only because the project has several packages; `gokt api-dump` marks them `// protected` (P-43). */
    private val protectedMemberList = ArrayList<InternalExport>()
    private val protectedList = ArrayList<ProtectedExport>()
    private val explicitNames = HashMap<IrDeclaration, String?>() // the `@GoName` of a declaration, checked once; lookups only

    /** The `@Throws` functions that get a `(T, error)` wrapper (P-39, ADR-0030 #5); lookups only. */
    private val throwsOk = HashSet<IrSimpleFunction>()
    /** The Go name of the unexported panicking body of a `@Throws` function (`parseUser`), the exported name being its wrapper; lookups only. */
    private val throwsBodies = HashMap<IrSimpleFunction, String>()

    /** P-198c: the program's files and the library headers': a call into a header declaration runs the library's code, as a call into the program's does. */
    private val projectFileSet: Set<IrFile> = projectFiles.toHashSet()

    /** The companion objects whose initialisers run lazily, on the first use of the companion (P-09, Q92); lookups only. */
    private val lazyCompanions = HashSet<IrClass>()

    private val functions = HashMap<IrSimpleFunction, String>() // lookups only, never iterated
    private val properties = HashMap<IrProperty, String>()
    private val locals = HashMap<IrDeclaration, String>()
    /** P-245: see [softLocals]; lookups only, [softOrder] keeps the order. */
    private val softNames = HashMap<IrDeclaration, String>()
    private val softOrder = ArrayList<IrDeclaration>()
    /** P-328 (MK-05): see [shadowedParameter]; lookups only. */
    private val shadowedParameters = HashMap<IrVariable, IrValueParameter>()
    private val types = HashMap<IrClass, String>()
    private val constructors = HashMap<IrConstructor, String>()
    private val fields = HashMap<IrProperty, String>()
    private val lateinitFlags = HashMap<IrProperty, String>()
    private val methods = HashMap<IrSimpleFunction, String>()
    private val receivers = HashMap<IrClass, String>()
    private val enumEntries = HashMap<IrEnumEntry, String>()
    private val enumTables = HashMap<IrProperty, String>()
    private val enumNameTables = HashMap<IrClass, String>()
    /** P-321: the package variables of the arguments of a `this(...)` that needs statements, per entry; lookups only. */
    private val entryArgs = HashMap<EntryArgKey, String>()
    private val entryInits = HashMap<EntryInitKey, String>()
    private val objectParts = HashMap<ObjectPart, String>()
    private val propParts = HashMap<PropPart, String>()
    private val initFunctions = HashMap<IrConstructor, String>()
    private val memberScopes = HashMap<IrClass, Set<String>>()
    private val typeParams = HashMap<IrTypeParameter, String>()
    /** The anonymous objects of the user's code (S3-17) and their analysis; lookups only. */
    private val anonymous = HashMap<IrClass, AnonymousAnalysis>()
    /** The struct field of a captured value of an anonymous object (`k`), filled with the members. */
    private val captureFields = HashMap<CaptureKey, String>()

    /**
     * What the code of a layer may import (P-336, P-809): the Go packages that the files of the layer and of those before it name (Q161), and the Go packages of these files in a multi-package
     * project (S8-02). A name of the main code that only a test imports stays as it is, so a main file reads the same under `gokt build` and `gokt test`. Lookups only.
     */
    private val goQualifiers: Map<SourceLayer, Set<String>> = layers.present.associateWith { goQualifiers(layers.upTo(it, projectFiles)) }
    private val packageQualifiers: Map<SourceLayer, Set<String>> = layers.present.associateWith { layer ->
        if (packages == null) emptySet() else layers.upTo(layer, projectFiles).filter(ExternalTests::countsAsPackage).map { packages.of(it.packageFqName.asString()).name }.toSortedSet()
    }

    /** The layer whose code sees everything: of a declaration without a file. */
    private val last: SourceLayer = layers.present.last()

    /** True for the qualifier of a Go package that the code of [layer] may import: the fixed list of [GoNameRules.IMPORT_QUALIFIERS] and the Go packages that the program names (Q161). */
    private fun isQualifier(n: String, layer: SourceLayer): Boolean = n in GoNameRules.IMPORT_QUALIFIERS || n in goQualifiers.getValue(layer)

    /** The package-level Go names that the declarations of a layer and of those before it have. */
    private val namesUpTo = HashMap<SourceLayer, Set<String>>()

    /**
     * P-336: the package-level Go names that code of [file] has to keep away from (the reserved names of its imports, the locals): those of its layer and of the ones before it. A file of the
     * main sources never sees the names that only tests or fixtures declare. `gokt build` and `gokt test` then give a main file the same imports and local names.
     */
    fun packageNamesFor(file: IrFile?): Set<String> = namesUpTo.getValue(if (file == null) last else layers.of(file))

    /** P-681: true when [n] is a package-level Go name or the qualifier of an import for the code of [d]'s file: a main file does not see those of the test sources ([packageNamesFor]). */
    private fun takenFor(d: IrDeclaration, n: String): Boolean = n in packageNamesFor(d.fileOrNull) || isQualifier(n, d.fileOrNull?.let(layers::of) ?: last)

    /** Every package-level Go name, to keep imports and locals away from them. */
    val packageLevelNames: Set<String>

    /** P-410: the program's classes by their direct superclass (declaration order), for [subclassNames]; filled on first use (while the init block names the members). */
    private var subclassCache: Map<IrClass, List<IrClass>>? = null
    private val subclassIndex: Map<IrClass, List<IrClass>> get() = subclassCache ?: LinkedHashMap<IrClass, MutableList<IrClass>>().also { out ->
        for (f in projectFiles) for (d in f.declarations) if (d is IrClass) TypeMapper.superclass(d)?.let { out.getOrPut(it) { ArrayList() } += d }
        subclassCache = out
    }

    /** P-454: the program's classes and interfaces by each supertype they declare, for [libraryMethodNames]. */
    private var subtypeCache: Map<IrClass, List<IrClass>>? = null
    private val subtypeIndex: Map<IrClass, List<IrClass>> get() = subtypeCache ?: LinkedHashMap<IrClass, MutableList<IrClass>>().also { out ->
        for (f in projectFiles) for (d in f.declarations) if (d is IrClass) for (t in d.superTypes) t.classOrNull?.owner?.let { out.getOrPut(it) { ArrayList() } += d }
        subtypeCache = out
    }

    /**
     * P-697: the functions that are connected by overriding, in either direction and over any number of classes, with a member of a stdlib interface that `rt` finds by its
     * Go name (`close` of `AutoCloseable`, `next` of `Iterator`): `G.close` of `class R : AutoCloseable, G`, `Base.close` of `class D : Base(), AutoCloseable`.
     * One Go method set has one `Close`, so all of them have that name. Lookups only.
     */
    private val libraryLinked: Set<IrSimpleFunction> by lazy {
        val linked = HashMap<IrSimpleFunction, MutableList<IrSimpleFunction>>()
        val queue = ArrayList<IrSimpleFunction>()
        for (file in projectFiles) for (k in file.declarations) if (k is IrClass) for (f in k.declarations) {
            if (f !is IrSimpleFunction || f.correspondingPropertySymbol != null || StdlibMembers.anyGoName(f) != null) continue
            if (StdlibMembers.overridesKnown(f)) queue += f
            for (o in f.overriddenSymbols) {
                linked.getOrPut(f) { ArrayList() } += o.owner
                linked.getOrPut(o.owner) { ArrayList() } += f
            }
        }
        val out = HashSet<IrSimpleFunction>(queue)
        var i = 0
        while (i < queue.size) for (n in linked[queue[i++]].orEmpty()) if (out.add(n)) queue += n
        out
    }

    init {
        for (file in userFiles) for (d in file.declarations) if (d is IrClass && AnonymousObjects.isAnonymous(d)) anonymous[d] = AnonymousObjects.analyze(d)
        for (file in userFiles) checkThrows(file)
        // one Go package per Kotlin package (S8-02), each with a scope of its own; without a [PackageMap] all files are one package
        val groups = userFiles.groupBy { goPackageOf(it) }.entries.sortedBy { it.key }.map { it.value }
        val entries = ArrayList<Entry>()
        // P-809: the main sources first, as if there were nothing else; then what only a test build has, which finds their names taken
        val taken = layers.present.associateWith { LinkedHashSet<String>() }
        for (g in groups) {
            val scope = PackageScope()
            val classBases = HashSet<String>()
            val named = ArrayList<Entry>()
            val waiting = ArrayList<Entry>() // the key structs that only a later layer needs
            for (layer in layers.present) {
                val found = waiting + collectEntries(g.filter { layers.of(it) == layer }, classBases)
                waiting.clear()
                val (own, later) = found.partition { e -> (e.decl as? ObjectPart)?.takeIf { it.part == "key" }?.let { keyClasses.getValue(it.obj) > layer } != true }
                waiting += later
                resolve(own, scope, earlier = named.toList(), layer = layer)
                named += own
                taken.getValue(layer) += scope.taken
            }
            entries += named
        }
        for (e in entries) {
            noteInternal(e)
            when (val d = e.decl) {
                is IrSimpleFunction -> functions[d] = e.goName
                is ThrowsBody -> throwsBodies[d.function] = e.goName
                is IrProperty -> if ((d.parent as? IrClass)?.let { !it.isCompanion } == true) enumTables[d] = e.goName else properties[d] = e.goName
                is IrClass -> types[d] = e.goName
                is ObjectPart -> objectParts[d] = e.goName
                is PropPart -> propParts[d] = e.goName
                is IrEnumEntry -> enumEntries[d] = e.goName
                is EnumNamesKey -> enumNameTables[d.enumClass] = e.goName
                is EntryArgKey -> entryArgs[d] = e.goName
                is EntryInitKey -> entryInits[d] = e.goName
                is IrConstructor -> constructors[d] = e.goName
                is InitKey -> initFunctions[d.ctor] = e.goName
                else -> {}
            }
        }
        // P-198c: the names of the library headers, as the library's compile chose them; they take part in no scope of the program's packages but are package-level names of the project
        if (header != null) seedHeader(header, defaultHelpers).let { names -> taken.values.forEach { it += names } }
        namesUpTo.putAll(taken)
        packageLevelNames = taken.getValue(last)
        for (file in userFiles) for (d in file.declarations) if (d !is IrClass) nameLocals(file, rootsOf(d))
        // the bodies of a companion object's members are package-level functions and initialisers (S3-03)
        for (file in userFiles) for (c in file.declarations.filterIsInstance<IrClass>()) for (comp in c.declarations.filterIsInstance<IrClass>()) if (comp.isCompanion) {
            for (d in comp.declarations) if ((d is IrSimpleFunction && !d.isFakeOverride) || (d is IrProperty && !d.isFakeOverride)) nameLocals(file, rootsOf(d))
        }
        // the members of an enum entry body are package functions too (P-09, Q13)
        for (file in userFiles) for (c in file.declarations.filterIsInstance<IrClass>()) if (c.kind == ClassKind.ENUM_CLASS) for (e in c.declarations.filterIsInstance<IrEnumEntry>()) {
            // P-323: the locals of the code that evaluates the entry's arguments into its package variables (the body of a package-level func literal);
            // P-851: arguments that are expressions may be lambdas, with locals of their own
            entryCall(c, e)?.let { x -> nameLocals(file, listOf(x.host?.takeIf { x.head.isNotEmpty() || e.correspondingClass == null } ?: x.call)) }
            val ec = e.correspondingClass ?: continue
            for (d in ec.declarations) when (d) {
                is IrSimpleFunction -> if (!d.isFakeOverride) nameLocals(file, rootsOf(d), setOf(receiver(c)))
                is IrProperty -> if (!d.isFakeOverride) nameLocals(file, rootsOf(d), setOf(receiver(c)))
                else -> {}
            }
        }
        // P-198c: the member scopes of the header classes, which a program class that extends one starts from
        if (header != null) {
            val headerClasses = header.files.flatMap { f -> f.declarations.filterIsInstance<IrClass>() }
            for (c in headerClasses.sortedBy { depth(it, headerClasses) }) headerMemberScope(c)
        }
        // supertypes first: a member that overrides one takes its Go name
        val classes = userFiles.flatMap { f -> f.declarations.filterIsInstance<IrClass>() }
        for (c in classes.sortedBy { depth(it, classes) }) nameMembers(c)
    }

    /** The Go package of [file]: its Kotlin package, or the one package of a single-package compilation. */
    private fun goPackageOf(file: IrFile): String = if (packages == null) "" else file.packageFqName.asString()

    /**
     * Export rule of D22, plus `internal` and `protected` members when the project has several packages ([exportInternal]): a subclass in another Go package
     * calls or overrides a `protected` member of its base, which Go allows only for an exported name (P-328, MK-11). A `protected` constructor stays unexported:
     * a subclass of another package initialises its base through the exported `InitX` piece (P-41), never through `NewX`.
     */
    private fun exported(d: IrDeclaration): Boolean =
        GoNameRules.isExported(d) || (exportsInternal(d) && (d as? IrDeclarationWithVisibility)?.visibility.let { it == DescriptorVisibilities.INTERNAL || (it == DescriptorVisibilities.PROTECTED && d !is IrConstructor) })

    // ------------------------------------------------------------ references across packages (S8-02)

    /** True when [a] and [b] are generated into the same Go package. */
    fun samePackage(a: IrDeclaration, b: IrDeclaration): Boolean = a.fileOrNull?.let(::goPackageOf) == b.fileOrNull?.let(::goPackageOf)

    private class Current(val pkg: String, val qualifier: (GoPackage) -> String)

    private var current: Current? = null

    /**
     * Runs [body] (the generation of [file]) so that every name this class hands out for a declaration of ANOTHER Go package is qualified with the
     * package qualifier that [qualifier] returns (it registers the import): `util.Greet`. See [QualifiedName]. Outside of it names are plain.
     */
    fun <T> inFile(file: IrFile, qualifier: (GoPackage) -> String, body: () -> T): T {
        val saved = current
        current = Current(goPackageOf(file), qualifier)
        try { return body() } finally { current = saved }
    }

    private fun q(d: IrDeclaration, name: String?): String? {
        val cur = current ?: return name
        if (name == null || packages == null) return name
        val file = d.fileOrNull ?: return name
        if (goPackageOf(file) == cur.pkg) return name
        return QualifiedName.of(cur.qualifier(packages.of(file.packageFqName.asString())), name)
    }

    private fun depth(c: IrClass, all: List<IrClass>): Int =
        1 + c.superTypes.mapNotNull { t -> (t as? IrSimpleType)?.classifier?.owner as? IrClass }.filter { it in all }.maxOfOrNull { depth(it, all) }.let { it ?: 0 }

    /** The Go name of the panicking body of the `@Throws` function [f] (`parseUser`, a function or a method; its exported name is the `(T, error)` wrapper), null for any other function (P-39). */
    fun throwsBody(f: IrSimpleFunction): String? = throwsBodies[f]

    /** True when a reference to a declaration of [d]'s Go package is a plain name here: [d] is in the Go package of the file being generated. */
    fun inCurrentPackage(d: IrDeclaration): Boolean = current?.let { cur -> d.fileOrNull?.let { goPackageOf(it) == cur.pkg } ?: true } ?: true

    /** The Go name of a top-level function, including the custom accessors of a property (`GetX` / `SetX`). */
    fun top(f: IrSimpleFunction): String? = q(f, functions[f])

    /** The Go name of the package variable of a top-level property. */
    fun property(p: IrProperty): String? = q(p, properties[p])

    /** The Go name of a class (struct, interface or enum type). */
    fun type(c: IrClass): String? = q(c, types[c])

    /** P-384: whether [c] has a Go type name, without qualifying it ([type] registers the import of another Go package). */
    fun hasType(c: IrClass): Boolean = types[c] != null

    /** The Go name of the key struct of a data class that is a map or set key (`PKey`, P-18, ADR-0024), null for any other class. */
    fun keyType(c: IrClass): String? = q(c, objectParts[ObjectPart(c, "key")])

    /** The analysis of an anonymous object (S3-17): its captured values and what makes it unsupported; null for any other class. */
    fun anonymousObject(c: IrClass): AnonymousAnalysis? = anonymous[c]

    /** The captured values of the anonymous object that [call] makes, as the code around [call] declares them (P-851: [captureCopies]); empty for any other class. */
    fun captured(call: IrConstructorCall): List<IrDeclaration> {
        val captures = (call.symbol.owner.parent as? IrClass)?.let(::anonymousObject)?.captures.orEmpty()
        val copies = call.captureCopies ?: return captures
        return captures.map { copies[it] ?: it }
    }

    /** The struct field that holds the captured value [d] of the anonymous object [c] (`k`). */
    fun captureField(c: IrClass, d: IrDeclaration): String? = captureFields[CaptureKey(c, d)]

    /** The constructor parameter that sets [captureField] (`k_`): a name that no package-level name of the Go package takes, nor the receiver. */
    fun captureParam(c: IrClass, d: IrDeclaration): String? = captureField(c, d)?.let { field ->
        var n = field
        while (takenFor(c, n) || GoNameRules.needsEscape(n) || n == receiver(c)) n += "_"
        n
    }

    /** True when the initialisers of the companion [comp] run on its first use, not at package initialisation (P-09, Q92). */
    fun lazyCompanion(comp: IrClass): Boolean = comp in lazyCompanions

    /** The package variable that holds the value of the property [p] of a lazy companion (its accessor is [property]). */
    fun companionValue(p: IrProperty): String? = propParts[PropPart(p, "value")]

    /** The setter function of the `var` [p] of a lazy companion. */
    fun companionSetter(p: IrProperty): String? = q(p, propParts[PropPart(p, "setter")])

    /** The struct type that makes the companion [comp] a value of the interfaces it implements (`pCompanionType`); null for a companion without supertypes (P-21, Q193). */
    fun companionType(comp: IrClass): String? = q(comp, objectParts[ObjectPart(comp, "wtype")])

    /** The package variable that holds that value (`PCompanion`); null for a companion without supertypes. */
    fun companionObject(comp: IrClass): String? = q(comp, objectParts[ObjectPart(comp, "wvalue")])

    /** The `rt.ClassInit` variable of the lazy companion [comp]. */
    fun companionInitVar(comp: IrClass): String? = objectParts[ObjectPart(comp, "clinit")]

    /**
     * P-654: the exported function `StartConfigCompanion` that runs the initialisers of the lazy companion [comp] for a use in another Go package (`configClassInit` is unexported).
     * Null in a project of one package, and for a companion of a library header whose compile was not asked for it.
     */
    fun companionStart(comp: IrClass): String? = q(comp, objectParts[ObjectPart(comp, START)])

    /** The function that runs the initialisers of the lazy companion [comp] in order. */
    fun companionInitFunc(comp: IrClass): String? = objectParts[ObjectPart(comp, "clinitfn")]

    /** The Go name of the func type that implements the `fun interface` [c] for a lambda (`checkFunc`), P-09. */
    fun samFunc(c: IrClass): String? = q(c, objectParts[ObjectPart(c, "samfunc")])

    /** The package variable of a constant object (`Counter`), or the accessor function of a lazy one (S3-03). */
    fun objectGlobal(c: IrClass): String? = q(c, objectParts[ObjectPart(c, "global")])

    /** The unexported variable that holds the value of a lazy object (`counterValue`); null for a constant object. */
    fun objectInstance(c: IrClass): String? = objectParts[ObjectPart(c, "instance")]

    /** The `rt.ClassInit` that runs the constructor of a lazy object once, on its first use (`counterClassInit`); null for a constant object. */
    fun objectClassInit(c: IrClass): String? = objectParts[ObjectPart(c, "clinit")]

    /** The Go name of the constructor function of [c] (`NewPoint`; `newPoint` when the class or the constructor is not public). */
    fun constructor(c: IrConstructor): String? = q(c, constructors[c])

    /** The struct of an open or abstract class (`ShapeBase`); the class name itself is its virtual-method interface (S3-06, ADR-0002). */
    fun baseType(c: IrClass): String? = q(c, objectParts[ObjectPart(c, "base")])

    /** The function `initShape(s *ShapeBase, ...)` that runs the constructor [c] of an open class on an allocated value (ADR-0002). */
    fun initFunction(c: IrConstructor): String? = q(c, initFunctions[c])

    /** The Kotlin name a Go name is made of: the class name, for a lifted nested class the names of the outer chain joined (`LookupFound`, ADR-0015). */
    private fun kotlinName(c: IrClass): String =
        if (!NestedClasses.isLifted(c)) c.name.asString() else NestedClasses.path(c).joinToString("") { n -> n.replaceFirstChar { it.uppercaseChar() } }

    /**
     * The marker method of an open class or an interface (`isShape`, from the final Go type name, so `Box.Item` = `BoxItem_2` and a top-level `BoxItem` differ, Q188)
     * that makes `x is Shape` a type assertion that only subclasses / implementers satisfy. An open class (its subclasses embed its struct) and a sealed interface (its
     * subtypes are in its package) have the unexported `isShape`. P-354 (Q834): any other interface has one too, so that a type with its Go method set but not its
     * Kotlin supertype is no instance (Go's assertion is structural); exported (`IsNamed_`) when the interface is, so that an implementer in another Go package
     * (another Kotlin package, a Go type, ADR-0030) can have it, with `_` so that it does not meet the getter `IsNamed()` of a property `isNamed`.
     * P-361 (Q844): a generic final class has the unexported `isBox` in its erased interface `BoxAny` (ADR-0021), which only its instantiations declare.
     */
    fun marker(c: IrClass): String {
        header?.name(c, "marker")?.let { return it }
        val base = GoNameRules.sanitize(types[c] ?: kotlinName(c)).replaceFirstChar { it.uppercaseChar() }
        val exportedIface = c.kind == ClassKind.INTERFACE && c.modality != Modality.SEALED && (types[c]?.first()?.isUpperCase() ?: exported(c))
        return if (exportedIface) "Is${base}_" else "is$base"
    }

    /** P-481: the unexported method of the generic data class [c] with the values of its constructor properties, for the `equals` of two of its instantiations (`partsOfBox() []any`). */
    fun partsMethod(c: IrClass): String = "partsOf" + GoNameRules.sanitize(types[c] ?: kotlinName(c)).replaceFirstChar { it.uppercaseChar() }

    /**
     * P-387 (Q888): the unexported method of the open class [c] that returns its struct (`counterBase() *CounterBase`), through which a private property of [c] is
     * reached on another instance (`other.counterBase().n`, [BaseReads]). Named after the class as the [marker] is; taken in the members of [c] and its subclasses
     * whether or not [c] gets the method, so that a member's name depends on the declarations only.
     */
    fun baseAccessor(c: IrClass): String = header?.name(c, "baseof") ?: GoNameRules.sanitize(types[c] ?: kotlinName(c)).replaceFirstChar { it.lowercaseChar() } + "Base"

    /**
     * P-354: the interfaces of the program whose marker ([marker]) a value of [c] has, the direct ones first (declaration order, deterministic): every interface
     * of the program that the supertypes of [c] reach, sealed or not, and [c] itself when it is an interface.
     */
    fun markedInterfaces(c: IrClass): List<IrClass> {
        val out = LinkedHashSet<IrClass>()
        if (c.kind == ClassKind.INTERFACE && types[c] != null) out += c
        fun walk(t: IrClass) {
            for (st in t.superTypes) {
                // the names of the program, not [TypeMapper.userClass]: members are named before code generation sets the class names
                val u = (st as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner?.takeIf { types[it] != null } ?: continue
                if (u.kind == ClassKind.INTERFACE) out += u
                walk(u)
            }
        }
        walk(c)
        return out.toList()
    }

    /** The Go name of the struct field that holds a member property: the property itself, or `x_` for one with a custom accessor. */
    fun field(p: IrProperty): String? = embeddedField(p) ?: fields[p] ?: enumTables[p]

    /** True when [p] is `@GoEmbedded` (P-153, ADR-0046): its Go field is anonymous and called like its type. */
    fun isEmbedded(p: IrProperty): Boolean = p.annotations.any { it.type.classFqName?.asString() == "gokotlin.GoEmbedded" }

    /** The Go name of the anonymous field of the `@GoEmbedded` property [p]: the name of its type, without package and type arguments (`Envelope`); null for any other property or a type that is no struct. */
    fun embeddedField(p: IrProperty): String? {
        if (!isEmbedded(p)) return null
        val c = p.backingField?.type?.classOrNull?.takeIf { it.isBound }?.owner ?: return null
        val name = if (GoStub.isStubClass(c)) GoStub.of(c)?.name else type(c)
        return name?.substringAfterLast('.')
    }

    /**
     * True when the `lateinit` property [p] is tested for unset by `x_ == nil` (its Go type is a pointer); false for any other type, which has the flag
     * field [lateinitFlag] (a string, an interface or a slice has no value that means unset, P-09, Q85).
     */
    fun lateinitNilTest(p: IrProperty): Boolean {
        if (!p.isLateinit) return false
        // the type mapper is not set up while names are made: a final class of the user's code is the pointer `*T`
        val c = (p.backingField?.type as? IrSimpleType)?.classOrNull?.takeIf { it.isBound }?.owner ?: return false
        return c in types && c.kind == ClassKind.CLASS && c.modality == Modality.FINAL && !c.isValue && !c.isInner
    }

    /** The Go name of the flag field that says whether the `lateinit` property [p] was set (`nameSet`); null when it is tested against nil ([lateinitNilTest]). */
    fun lateinitFlag(p: IrProperty): String? = lateinitFlags[p]

    /** The Go name of a member function, including the custom accessors of a member property (`X` / `SetX`). */
    fun method(f: IrSimpleFunction): String? =
        methods[f] ?: if (f.isFakeOverride) f.overriddenSymbols.firstNotNullOfOrNull { method(it.owner) } else null

    /** The package function that holds the body of a default method or default accessor of an interface (`shape_describe`). */
    fun defaultFunction(f: IrSimpleFunction): String? = q(f, functions[f])

    /** See [GoNameRules.hasAccessorMethods]. */
    fun hasAccessorMethods(p: IrProperty): Boolean = GoNameRules.hasAccessorMethods(p)

    private fun enumOfEntry(c: IrClass): IrClass? = (c.parent as? IrEnumEntry)?.parent as? IrClass ?: (c.parent as? IrClass)

    /**
     * The Go name of the receiver of the methods and the constructor of [c]: no local of those bodies is called like it. P-410 (Q705): it avoids the parameter
     * names of the methods and accessors of [c] (of the entry bodies too, for an enum class), so that a parameter keeps its Kotlin name: the first
     * letter of the class, else its initials when they are two letters or more (`TimerTest` with `t: T` -> `tt`, as P-284 did for a `go.testing.T` parameter),
     * else (P-645, GG-008) its first two letters (`Tree` with `fun add(t: Int)` -> `func (tr *Tree) Add(t int)`, `Vec` with `v` -> `ve`), else the first letter with `_`,
     * never a parameter renamed `t_`.
     */
    fun receiver(c: IrClass): String = if (c.kind == ClassKind.ENUM_ENTRY) enumOfEntry(c)?.let(::receiver) ?: "o" else receivers.getOrPut(c) {
        var n = if (c.kind == ClassKind.INTERFACE) "self" else c.name.asString().firstOrNull { it.isLetter() }?.lowercaseChar()?.toString() ?: "r"
        // Q1163: nor a type parameter (`class Ox<o>`: its receiver is no second `o`)
        val params = parameterNames(c) + generateSequence(c) { it.parent as? IrClass }.flatMap { it.typeParameters }.map { it.name.asString() }
        if (n in params) {
            val name = c.name.asString()
            // a two-letter name must be one that needs no `_` itself, else the `_` form of one letter is shorter
            // nor the name of a local of a member, which would be renamed for it (`val it` next to `it *Item`)
            val locals = localNames(c)
            fun free(s: String) = s.length > 1 && s !in params && s !in locals && s != "it" && GoSyntax.isValidIdentifier(s) && !GoNameRules.needsEscape(s) && !takenFor(c, s)
            n = listOf(name.filter { it.isUpperCase() }.lowercase(), name.take(2).lowercase()).firstOrNull(::free) ?: n
        }
        while (!GoSyntax.isValidIdentifier(n) || GoNameRules.needsEscape(n) || takenFor(c, n) || n in params) n += "_"
        n
    }

    /** True when the fake override [f] is the forwarder of an interface default body in its class (what `ClassCodegen.defaultTarget` finds), not a member of a superclass. */
    private fun forwardsDefault(f: IrSimpleFunction): Boolean {
        if (!f.isFakeOverride) return f.body != null && (f.parent as? IrClass)?.kind == ClassKind.INTERFACE
        if (f.overriddenSymbols.any { o -> (o.owner.parent as? IrClass)?.kind == ClassKind.CLASS }) return false
        return f.overriddenSymbols.any { forwardsDefault(it.owner) }
    }

    /** The names of the locals and lambda parameters in the bodies of the members of [c] (lookups only). */
    private fun localNames(c: IrClass): Set<String> {
        val out = HashSet<String>()
        c.acceptChildren(object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) {
                if (!declaration.name.isSpecial) out += declaration.name.asString()
                super.visitVariable(declaration)
            }
            override fun visitValueParameter(declaration: IrValueParameter) { if (!declaration.name.isSpecial) out += declaration.name.asString() }
        }, null)
        return out
    }

    /**
     * P-410 (Q705): the Kotlin names of the parameters of the own functions and accessors of [c] (and of the fake overrides that forward to an interface default), and of
     * the members of the entry bodies of an enum class (their bodies have the enum's receiver), which the receiver of [c] avoids ([receiver]). Includes P-284's
     * `go.testing.T` parameters. Not the constructors': a constructor names its receiver only where it builds the value, and P-245 keeps a parameter's name there.
     */
    private fun parameterNames(c: IrClass): Set<String> {
        val out = HashSet<String>()
        fun of(f: IrSimpleFunction) {
            // a fake override is a method of the class only when it forwards to an interface default (ClassCodegen.forwarder); one of a superclass is promoted
            if (f.isFakeOverride && !forwardsDefault(f)) return
            for (p in f.parameters) if (p.kind == IrParameterKind.Regular && !p.name.isSpecial) out += p.name.asString()
        }
        fun members(k: IrClass) {
            for (d in k.declarations) when (d) {
                is IrSimpleFunction -> of(d)
                is IrProperty -> listOfNotNull(d.getter, d.setter).forEach(::of)
                else -> {}
            }
        }
        members(c)
        if (c.kind == ClassKind.ENUM_CLASS) for (e in c.declarations.filterIsInstance<IrEnumEntry>()) e.correspondingClass?.let(::members)
        return out
    }

    /**
     * The Go name of a type parameter (S3-13): the Kotlin name, escaped like a local when it is a keyword, a predeclared identifier, an import qualifier or
     * a package-level Go name (a type parameter would hide that type), and distinct from the type parameters of the declarations around it (`fun <T>` in
     * `class Box<T>` is `T_`, as a lifted member has both in one list).
     */
    fun typeParam(tp: IrTypeParameter): String = tp.capturedFrom?.let(::typeParam) ?: typeParams.getOrPut(tp) {
        var n = GoNameRules.sanitize(tp.name.asString())
        if (GoNameRules.needsEscape(n) || (tp.parent as? IrDeclaration)?.let { takenFor(it, n) } ?: (isQualifier(n, last) || n in packageLevelNames)) n += "_"
        val around = generateSequence(tp.parent.let { (it as? IrDeclaration)?.parent }) { (it as? IrDeclaration)?.parent }.filterIsInstance<IrTypeParametersContainer>().flatMap { it.typeParameters }.toList()
        while (around.any { it !== tp && typeParam(it) == n }) n += "_"
        n
    }

    /** The Go name of a local variable, parameter or local function; an unknown or compiler-made declaration keeps its own name. */
    fun local(d: IrDeclaration): String = locals[d] ?: when (d) {
        is IrVariable -> d.name.asString()
        is IrValueParameter -> if (d.kind == IrParameterKind.ExtensionReceiver) headerReceiver(d) else d.name.asString()
        is IrSimpleFunction -> d.name.asString()
        else -> error("not a local declaration: $d")
    }

    /** The receiver of a member extension function of a library header, whose bodies are not named here: named after its type as in the library, apart from the other parameters. */
    private fun headerReceiver(p: IrValueParameter): String {
        val others = (p.parent as? IrFunction)?.parameters.orEmpty().filter { it !== p }.map { it.name.asString() }
        var n = receiverName(p.type)
        while (n in others) n += "_"
        return n
    }

    // ------------------------------------------------------------ package level

    /** What a package-level declaration wants to be called, before clashes are resolved. */
    private class Entry(val decl: Any, val isFunction: Boolean, val base: String, var cased: String, val params: List<String>) {
        var isMain = false
        /** A name that is not negotiable (a method that implements an interface method must be called like it). */
        var fixed: String? = null
        var desired = cased
        var escaped = false
        /** A name that is the library's own (an override of `message`, `toString`): the reserved names of an exception class do not rename it. */
        var keep = false
        /** P-445: a member that Go would call by its name and signature although it is not that method in Kotlin ([GoNameRules.pickedUpByGo]): `String_`. */
        var pickedUp = false
        /** P-454: an overload of a library method of the class (`compareTo(s: String)` next to the override): mangled although the method keeps the name. */
        var besideLibrary = false
        /** The Go name comes from `@GoName("X")` in the user's code ([fixed] holds it, P-37): two of them that agree, or one that a name of the compiler already holds, is a diagnostic. */
        var explicit = false
        /** A constructor: overloads of a different parameter count are told apart by the count (`NewMid_2`), by the types only on a tie (Q128). */
        var arityFirst = false
        /** P-544: a builder whose `BuildX` / `WithX` is taken as well: it is numbered, and the user is told. */
        var builderTaken = false
        /** One of the ADR-0002 pieces that Go (and Kotlin of another package) needs to extend a class and that is exported only because of that (P-41): listed as "protected" for P-43. */
        var protectedPart = false
        lateinit var goName: String
    }

    /** [classBases]: the class names that the files before [files] took; those of [files] are added. */
    private fun collectEntries(files: List<IrFile>, classBases: MutableSet<String>): List<Entry> {
        val out = ArrayList<Entry>()
        fun function(f: IrSimpleFunction) {
            val extension = f.parameters.firstOrNull { it.kind == IrParameterKind.ExtensionReceiver }
            val base = GoNameRules.sanitize(Builtins.goFunctionName(f))
            // extension hook (S3-10): the receiver's class without its type arguments (`List_second`); a real clash is mangled by the parameter types (Q115, ADR-0021)
            val full = if (extension != null) typeName(extension.type, withArguments = false) + "_" + base else base
            // in a `_test.go` file Go reads `TestParse`, `BenchmarkX`, `ExampleY`, `FuzzZ` as test functions of a fixed signature (`go vet`, `go test` reject the package otherwise):
            // such a function of a test file (`@Test fun testParse()`, a helper `fun testData()`) is unexported (`testParse`), P-45. The generated `TestX(t *testing.T)` wrappers are the exception.
            val isWrapper = f.origin == GoktOrigins.TEST_ENTRY || f.origin == GoktOrigins.TEST_IGNORED
            val cased = GoNameRules.withCase(full, exported(f)).let { n -> if (!isWrapper && layers.of(f) == SourceLayer.TESTS && GoNameRules.readAsTestFunction(n)) GoNameRules.withCase(n, false) else n }
            // `@GoName("ParseUser")` is the whole Go name; on a property it names the custom accessors `GetTotal` / `SetTotal` (P-37)
            val property = f.correspondingPropertySymbol?.owner
            val explicit = if (property == null) explicitName(f, exported(f)) else explicitName(property, exported(property))?.let { (if (property.setter === f) "Set" else "Get") + it }
            out += Entry(f, true, base, cased, f.parameters.map { typeName(it.type) }).also { it.setExplicit(explicit) }
            // `@Throws`: the entry above is the exported wrapper, this one the unexported panicking body (P-39)
            if (f in throwsOk) out += Entry(ThrowsBody(f), true, full, GoNameRules.withCase(full, false), f.parameters.map { typeName(it.type) })
        }
        // a lifted nested class yields to every top-level class (their names never change because a nested class appears) and to earlier nested ones: `BoxItem_2` (ADR-0015)
        for (file in files) for (d in file.declarations) if (d is IrClass && !NestedClasses.isLifted(d)) classBases += d.name.asString().replaceFirstChar { it.uppercaseChar() }
        val nestedBases = HashMap<IrClass, String>() // lookups only
        for (file in files) for (d in file.declarations) if (d is IrClass && NestedClasses.isLifted(d)) {
            val plain = kotlinName(d)
            var n = plain
            var i = 2
            while (!classBases.add(n.replaceFirstChar { it.uppercaseChar() })) n = plain + "_" + i++
            nestedBases[d] = n
        }
        for (file in files) for (d in file.declarations) {
            when (d) {
                is IrClass -> {
                    val exported = exported(d)
                    val explicit = explicitName(d, exported)
                    val base = GoNameRules.sanitize(explicit ?: nestedBases[d] ?: d.name.asString())
                    // an object is an unexported type, its value the exported name; in a multi-package project the type of a public object is exported too
                    // (`MissingType`), as another package names it in a type switch (`case *model.MissingType`, P-14)
                    val typeCased = if (d.kind == ClassKind.OBJECT) (if (exportsInternal(d) && exported) GoNameRules.withCase(base + "Type", true) else GoNameRules.withCase(base, false)) else GoNameRules.withCase(base, exported)
                    val classStart = out.size
                    out += Entry(d, false, base, typeCased, emptyList()).also { if (d.kind != ClassKind.OBJECT) it.setExplicit(explicit) }
                    // a data class that is a key of a map or set has the key struct `PKey` (P-18, ADR-0024)
                    if (d in keyClasses) out += Entry(ObjectPart(d, "key"), false, base + "Key", GoNameRules.withCase(base + "Key", exported), emptyList())
                    // an object is an unexported type (`counter`), its value the exported name `Counter` (S3-03)
                    if (d.kind == ClassKind.OBJECT) {
                        objectEntries(d, base, exported, out)
                        // the name the user sees of an object is its value (`Registry`), the type stays unexported
                        out.subList(classStart, out.size).firstOrNull { it.decl == ObjectPart(d, "global") }?.setExplicit(explicit)
                    }
                    for (comp in d.declarations.filterIsInstance<IrClass>()) if (comp.isCompanion) companionEntries(comp, base, exported, out)
                    // one constructor function per constructor, `NewPoint` / `newPoint`, overloads mangled like functions
                    for (c in d.declarations.filterIsInstance<IrConstructor>()) {
                        // the variant that `@GoOverloads` makes of a constructor (P-81) is named after the full one and its parameter count: `NewConfig1`, `NewCfg1` for `@GoName("NewCfg")`
                        val full = if (c.origin == GoktOrigins.GO_OVERLOAD) (c.body as? org.jetbrains.kotlin.ir.expressions.IrBlockBody)?.statements?.firstNotNullOfOrNull { it as? IrDelegatingConstructorCall }?.symbol?.owner else null
                        val variantName = full?.let { (explicitName(it, exported && exported(it)) ?: GoNameRules.withCase("New$base", exported && exported(it))) + c.parameters.size }
                        out += Entry(c, true, "New$base", GoNameRules.withCase("New$base", exported && exported(c)), c.parameters.map { typeName(it.type) }).also { it.arityFirst = true; it.setExplicit(variantName ?: explicitName(c, exported && exported(c))) }
                    }
                    // a `fun interface` has the func type that a lambda is converted to (SAM conversion, P-09): `type checkFunc func(int) bool`
                    if (d.kind == ClassKind.INTERFACE && d.isFun) out += Entry(ObjectPart(d, "samfunc"), false, base + "Func", GoNameRules.withCase(base + "Func", exportsInternal(d) && exported), emptyList())
                    // an open class: the struct `ShapeBase` (the class name is its interface) and one `initShape` per constructor (S3-06)
                    if (TypeMapper.isOpenClass(d)) {
                        out += Entry(ObjectPart(d, "base"), false, base + "Base", GoNameRules.withCase(base + "Base", exported), emptyList())
                        // in a multi-package project the pieces that extend the class from another package are exported: `InitShape`, `SetShapeSelf` (P-41, ADR-0030 #8, "protected" for P-43)
                        val shared = exportsInternal(d) && exported
                        val init = (if (shared) "Init" else "init") + base.replaceFirstChar { it.uppercaseChar() }
                        for (c in d.declarations.filterIsInstance<IrConstructor>()) out += Entry(InitKey(c), true, init, init, c.parameters.map { typeName(it.type) }).also { it.arityFirst = true; it.protectedPart = shared }
                        if (shared) {
                            val setter = "Set" + base.replaceFirstChar { it.uppercaseChar() } + "Self"
                            out += Entry(ObjectPart(d, "setself"), true, setter, setter, emptyList()).also { it.protectedPart = true }
                        }
                    }
                    if (d.kind == ClassKind.ENUM_CLASS) enumEntriesOf(d, base, exported, out)
                    // a generic member of a class has no Go method: it is the package function `Box_map(b *Box[T], ...)` (S3-13, ADR-0003)
                    for (m in d.declarations) if (m is IrSimpleFunction && isLifted(m)) {
                        out += Entry(m, true, base + "_" + memberBase(m), GoNameRules.withCase(base + "_" + memberBase(m), exported && exported(m)), liftedParams(m)).also { it.setExplicit(explicitName(m, exported && exported(m))) }
                    }
                    // the body of a default method of an interface is a package function `shape_describe(self Shape)`, never exported
                    if (d.kind == ClassKind.INTERFACE) {
                        // in a multi-package project an exported interface exports them (`Shape_Describe(self)`): a class of another package calls them (P-41)
                        val shared = exportsInternal(d) && exported
                        val prefix = if (shared) base.replaceFirstChar { it.uppercaseChar() } + "_" else GoNameRules.withCase(base, false) + "_"
                        for (m in defaultMethods(d)) {
                            val n = prefix + memberBase(m).let { if (shared) it.replaceFirstChar { c -> c.uppercaseChar() } else it }
                            out += Entry(m, true, n, n, m.parameters.filter { it.kind == IrParameterKind.Regular }.map { typeName(it.type) }).also { it.protectedPart = shared }
                        }
                    }
                }
                is IrSimpleFunction -> function(d)
                is IrProperty -> {
                    if (d.backingField != null) {
                        val explicit = explicitName(d, exported(d))
                        val base = GoNameRules.sanitize(explicit ?: d.name.asString())
                        out += Entry(d, false, base, GoNameRules.withCase(base, exported(d)), emptyList()).also { it.setExplicit(explicit) }
                    }
                    for (accessor in listOfNotNull(d.getter, d.setter)) {
                        if (accessor.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) function(accessor)
                    }
                }
                else -> {}
            }
        }
        return out
    }

    /**
     * The package names of an object: its value (`Counter`, the variable of a constant object or the accessor of a lazy one) and, for a lazy
     * object, `counterValue` and `counterClassInit`. Decided by [objectHasConstInit] on the constructors after the lowerings.
     */
    private fun objectEntries(c: IrClass, base: String, exported: Boolean, out: MutableList<Entry>) {
        out += Entry(ObjectPart(c, "global"), false, base, GoNameRules.withCase(base, exported), emptyList())
        if (objectHasConstInit(c)) return
        out += Entry(ObjectPart(c, "instance"), false, base + "Value", GoNameRules.withCase(base + "Value", false), emptyList())
        out += Entry(ObjectPart(c, "clinit"), false, base + "ClassInit", GoNameRules.withCase(base + "ClassInit", false), emptyList())
    }

    /**
     * The members of a companion object of the class `base` are package-level names `<Class><Member>`: `POrigin` for `fun origin()`, `PointOriginName`
     * for `const val ORIGIN_NAME` (the enum rule [pascal]). Their case follows the class and the member (exported when both are public); overloads are mangled like functions.
     */
    private fun companionEntries(comp: IrClass, base: String, exported: Boolean, out: MutableList<Entry>) {
        val lazy = isLazyCompanion(comp)
        // a companion that implements an interface is a value of it: the struct `pCompanionType` and the variable `PCompanion` (P-21, Q193)
        if (comp.superTypes.any { it.classFqName?.asString() != "kotlin.Any" }) {
            out += Entry(ObjectPart(comp, "wtype"), false, base + "CompanionType", GoNameRules.withCase(base + "CompanionType", false), emptyList())
            out += Entry(ObjectPart(comp, "wvalue"), false, base + "Companion", GoNameRules.withCase(base + "Companion", exported), emptyList())
        }
        if (lazy) {
            lazyCompanions += comp
            out += Entry(ObjectPart(comp, "clinit"), false, base + "ClassInit", GoNameRules.withCase(base + "ClassInit", false), emptyList())
            // P-654: another Go package starts the companion with the exported `StartConfigCompanion`, made only where one does ([IrToGo]); the name never depends on that
            if (packages != null) out += Entry(ObjectPart(comp, START), false, "Start" + base + "Companion", GoNameRules.withCase("Start" + base.replaceFirstChar { it.uppercaseChar() } + "Companion", true), emptyList())
            out += Entry(ObjectPart(comp, "clinitfn"), true, "init" + base.replaceFirstChar { it.uppercaseChar() } + "Companion", "init" + base.replaceFirstChar { it.uppercaseChar() } + "Companion", emptyList())
        }
        for (d in comp.declarations) when (d) {
            is IrSimpleFunction -> if (!d.isFakeOverride && d.origin != GoktOrigins.INIT_BLOCK) {
                val explicit = explicitName(d, exported && exported(d))
                val n = explicit ?: (base + pascal(d.name.asString()))
                val params = d.parameters.filter { it.kind == IrParameterKind.Regular }.map { typeName(it.type) }
                out += Entry(d, true, n, GoNameRules.withCase(n, exported && exported(d)), params).also { it.setExplicit(explicit) }
            }
            is IrProperty -> if (d.backingField != null && !d.isFakeOverride) {
                val explicit = explicitName(d, exported && exported(d))
                val n = explicit ?: (base + pascal(d.name.asString()))
                // P-871: `val x by lazy { }`: the Lazy is in an unexported variable behind the getter `ConfigX()`, which has the name that the accessor of a lazy companion has
                val delegated = d.getter?.takeIf { _ -> d.isDelegated }
                if (delegated != null) {
                    out += Entry(delegated, true, n, GoNameRules.withCase(n, exported && exported(d)), emptyList()).also { it.setExplicit(explicit) }
                    out += Entry(d, false, n + "Value", GoNameRules.withCase(n + "Value", false), emptyList())
                    continue
                }
                out += Entry(d, false, n, GoNameRules.withCase(n, exported && exported(d)), emptyList()).also { it.setExplicit(explicit) }
                // a lazy companion keeps the value in an unexported variable behind the accessors `ConfigDefault()` / `SetConfigCount(v)`
                if (lazy && !d.isConst) {
                    out += Entry(PropPart(d, "value"), false, n + "Value", GoNameRules.withCase(n + "Value", false), emptyList())
                    if (d.setter != null) out += Entry(PropPart(d, "setter"), true, "Set$n", GoNameRules.withCase("Set$n", exported && exported(d)), emptyList())
                }
            }
            else -> {}
        }
    }

    /**
     * True when a property initialiser of the companion [comp] runs user code (a call of a function or constructor of the program or of a library header, `println`): its effects
     * are observable, so the initialisers must run when Kotlin runs them, on the first use of the class. Initialisers of constants, literals and
     * library calls (`mutableListOf()`) have no effect and stay eager package variables.
     */
    private fun isLazyCompanion(comp: IrClass): Boolean {
        var impure = false
        var delegated = false
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!impure) element.acceptChildren(this, null) }
            override fun visitCall(expression: IrCall) {
                if (delegated && gokotlin.backend.lower.visitLazyDelegate(expression, this)) return
                val f = expression.symbol.owner
                if (f.fileOrNull in projectFileSet || f.kotlinFqName.asString().let { it == "kotlin.io.println" || it == "kotlin.io.print" }) impure = true
                super.visitCall(expression)
            }
            override fun visitConstructorCall(expression: IrConstructorCall) {
                // P-645 (GG-004): `val UP = Vec(0.0, 1.0)` is an eager package variable
                if (gokotlin.backend.lower.isInertConstruction(expression, comp)) return
                if (expression.symbol.owner.fileOrNull in projectFileSet) impure = true
                super.visitConstructorCall(expression)
            }
        }
        for (d in comp.declarations) if (d is IrProperty && !d.isFakeOverride && !d.isConst) {
            delegated = d.isDelegated
            d.backingField?.initializer?.acceptChildren(visitor, null)
        }
        // an `init { }` block is code that runs with the class (P-21, Q192)
        if (comp.declarations.any { it is IrSimpleFunction && it.origin == GoktOrigins.INIT_BLOCK }) impure = true
        return impure || comp.declarations.any { it is IrProperty && it.isDelegated && readsItself(it) }
    }

    /**
     * P-871: the `lazy { .. }` of [p] names a function of the program that reads [p], `val table by lazy { mapOf("x" to ::parse) }` with a `parse` that looks into `table`. As the initialiser
     * of a package variable that is an "initialization cycle" for Go, also when the function never runs there; in the function that initialises a lazy companion it is none.
     */
    private fun readsItself(p: IrProperty): Boolean {
        val getter = p.getter ?: return false
        val seen = HashSet<IrElement>() // lookups only
        var found = false
        val walk = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) { if (!found) element.acceptChildren(this, null) }
            override fun visitFunctionAccess(expression: IrFunctionAccessExpression) { names(expression.symbol.owner); super.visitFunctionAccess(expression) }
            override fun visitFunctionReference(expression: IrFunctionReference) { names(expression.symbol.owner); super.visitFunctionReference(expression) }
            private fun names(f: IrFunction) {
                if (f === getter) found = true
                if (found || f.fileOrNull !in projectFileSet || !seen.add(f)) return
                f.body?.accept(this, null)
                // a package variable that is read: Go sees what its initialiser names
                (f as? IrSimpleFunction)?.correspondingPropertySymbol?.owner?.let { if (seen.add(it)) it.backingField?.initializer?.accept(this, null) }
            }
        }
        p.backingField?.initializer?.accept(walk, null)
        return found
    }

    /** Table key of the `colorNames` variable of an enum class. */
    private data class EnumNamesKey(val enumClass: IrClass)

    /** Key of the package variable of the argument for [param] (of the constructor that an entry call or a `this(...)` with statements calls) of the enum entry [entry] (P-321, P-323). */
    private data class EntryArgKey(val entry: IrEnumEntry, val param: IrValueParameter)

    /** P-359: key of the package variable of an entry that holds the value of an impure initialiser of the enum body ([enumInitialiserVariables]). */
    private data class EntryInitKey(val entry: IrEnumEntry, val property: IrProperty)

    /** Key of the `initShape` function of one constructor of an open class. */
    private data class InitKey(val ctor: IrConstructor)

    /** The Go name a captured declaration gets as a field: `this` of an enclosing class is `outer`, another receiver `receiver`. */
    private fun captureName(d: IrDeclaration): String = when {
        d is IrValueParameter && d.kind == IrParameterKind.DispatchReceiver -> "outer"
        d is IrValueParameter && d.name.asString().startsWith("<") -> "receiver"
        d is IrValueDeclaration -> d.name.asString()
        d is IrSimpleFunction -> d.name.asString()
        else -> "captured"
    }

    /** Keys of the package-level names that belong to a property of a lazy companion: `value`, `setter` (see [companionValue]). */
    private data class PropPart(val property: IrProperty, val part: String)

    /** Key of the unexported body of a `@Throws` function, whose own entry is the exported wrapper (P-39). */
    private data class ThrowsBody(val function: IrSimpleFunction)

    /** Key of the flag field of a `lateinit` property (P-09). */
    private data class LateinitFlagKey(val property: IrProperty)

    /** Key of the struct field of a captured value of an anonymous object (S3-17). */
    private data class CaptureKey(val cls: IrClass, val decl: IrDeclaration)

    /** Keys of the package-level names of an object: `global`, `instance`, `clinit` (see [objectGlobal]). */
    private data class ObjectPart(val obj: IrClass, val part: String)

    /**
     * An enum class is `type Color int`: package-level names `ColorRed` (one per entry, `RED` -> `Red`, `DARK_BLUE` -> `DarkBlue`),
     * `ColorEntries`, `ColorValueOf`, the unexported tables `colorNames` and `colorRgb` (one per property, indexed by the entry).
     */
    private fun enumEntriesOf(c: IrClass, base: String, exported: Boolean, out: MutableList<Entry>) {
        val lower = GoNameRules.withCase(base, false)
        for (e in c.declarations.filterIsInstance<IrEnumEntry>()) {
            val n = base + pascal(e.name.asString())
            out += Entry(e, false, n, GoNameRules.withCase(n, exported), emptyList())
        }
        for (d in c.declarations) when (d) {
            is IrProperty -> if (d.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && d.name.asString() == "entries") out += Entry(d, false, base + "Entries", GoNameRules.withCase(base + "Entries", exported), emptyList())
            else if (d.backingField != null && !d.isFakeOverride) {
                val n = lower + GoNameRules.sanitize(d.name.asString()).replaceFirstChar { it.uppercaseChar() }
                out += Entry(d, false, n, n, emptyList())
            }
            is IrSimpleFunction -> if (d.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && d.name.asString() == "valueOf") out += Entry(d, false, base + "ValueOf", GoNameRules.withCase(base + "ValueOf", exported), emptyList())
            else -> {}
        }
        out += Entry(EnumNamesKey(c), false, lower + "Names", lower + "Names", emptyList())
        // P-321, P-323, P-355: the arguments of an entry's own call or of a secondary constructor's `this(...)` that need statements or run code are package variables of
        // the entry: `tagALabel`
        for (e in c.declarations.filterIsInstance<IrEnumEntry>()) for (a in enumArgumentHeads(c, e)) for (p in a.vars) {
            val n = lower + pascal(e.name.asString()) + GoNameRules.sanitize(p.name.asString()).replaceFirstChar { it.uppercaseChar() }
            out += Entry(EntryArgKey(e, p), false, n, n, emptyList())
        }
        // P-359: an impure initialiser of the enum body in an enum that orders its effects is a package variable of each entry: `atBAt`
        for ((e, p) in enumInitialiserVariables(c)) {
            val n = lower + pascal(e.name.asString()) + GoNameRules.sanitize(p.name.asString()).replaceFirstChar { it.uppercaseChar() }
            out += Entry(EntryInitKey(e, p), false, n, n, emptyList())
        }
        // the members of an entry body are package functions with the entry first: `opAddApply` (P-09, Q13)
        for (e in c.declarations.filterIsInstance<IrEnumEntry>()) {
            val ec = e.correspondingClass ?: continue
            fun member(f: IrSimpleFunction, name: String) {
                val n = lower + pascal(e.name.asString()) + name.replaceFirstChar { it.uppercaseChar() }
                out += Entry(f, true, n, n, f.parameters.filter { it.kind == IrParameterKind.Regular }.map { typeName(it.type) })
            }
            for (d in ec.declarations) when (d) {
                is IrSimpleFunction -> if (!d.isFakeOverride && d.origin != GoktOrigins.INIT_BLOCK) member(d, GoNameRules.sanitize(d.name.asString()))
                is IrProperty -> if (!d.isFakeOverride) {
                    for (a in listOfNotNull(d.getter, d.setter)) if (a.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR) member(a, GoNameRules.sanitize(d.name.asString()))
                    // the state of an entry body is a package variable of the entry: `opAddExtra` (P-21, Q193)
                    if (isEntryVariable(d)) {
                        val n = lower + pascal(e.name.asString()) + GoNameRules.sanitize(d.name.asString()).replaceFirstChar { it.uppercaseChar() }
                        out += Entry(d, false, n, n, emptyList())
                    }
                }
                else -> {}
            }
        }
    }

    private fun pascal(n: String): String {
        val s = GoNameRules.sanitize(n)
        if (s == s.uppercase() && s.any { it.isLetter() }) {
            val parts = s.split('_').filter { it.isNotEmpty() }.joinToString("") { p -> p.lowercase().replaceFirstChar { it.uppercaseChar() } }
            if (parts.isNotEmpty()) return parts
        }
        return s.replaceFirstChar { it.uppercaseChar() }
    }

    /** P-321, P-323, P-355: the package variable that holds the entry [e]'s argument for the constructor parameter [p] (an argument that needs statements or runs code, [enumArgumentHeads]). */
    fun entryArgument(e: IrEnumEntry, p: IrValueParameter): String? = entryArgs[EntryArgKey(e, p)]

    /** P-359: the package variable that holds the entry [e]'s value of the impure initialiser of [p] ([enumInitialiserVariables]): `atBAt`. */
    fun entryInitialiser(e: IrEnumEntry, p: IrProperty): String? = entryInits[EntryInitKey(e, p)]

    /** The Go constant of an enum entry (`ColorRed`). */
    fun enumEntry(e: IrEnumEntry): String? = q(e, enumEntries[e])

    /** The package variable `ColorEntries` that holds `Color.entries`. */
    fun enumEntriesVar(c: IrClass): String? = c.declarations.filterIsInstance<IrProperty>().firstOrNull { it.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && it.name.asString() == "entries" }?.let { q(it, enumTables[it]) }

    /** The package function `ColorValueOf`. */
    fun enumValueOf(c: IrClass): String? = c.declarations.filterIsInstance<IrSimpleFunction>().firstOrNull { it.origin == IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER && it.name.asString() == "valueOf" }?.let { q(it, functions[it]) }

    /** The package variable `colorNames` (the entry names by ordinal). */
    fun enumNames(c: IrClass): String? = q(c, enumNameTables[c])

    /**
     * P-198b (ADR-0045, amendment "Amended in P-198b": the header format): every Go name that this naming holds for the declaration [d], unqualified, as `role=Name` in a
     * fixed order: what a library header records, so that a program never computes a Go name of a library again. A role is there only when the name exists.
     *
     * - class: `type` (struct, interface or enum type; the unexported type of an object), `global` / `instance` / `clinit` (object value, lazy value, its init), `key`
     *   (map-key struct, P-18), `base` / `setself` (open class, P-41), `samfunc` (`fun interface`), `wtype` / `wvalue` / `clinitfn` (companion as a value, its lazy init),
     *   `names` (enum names table), `marker` (interface or open class), `baseof` (the struct accessor of an open class, P-387);
     * - constructor: `new` (`NewX`), `init` (`InitX` of an open class);
     * - function: `func` (package function: top level, companion, lifted generic member, enum entry member, default-method body, default-argument helper), `method`
     *   (method of a class), `throws` (the panicking body of a `@Throws` function, whose wrapper is `func` / `method`);
     * - property: `var` (package variable), `field` (struct field), `table` (enum property table), `lateinit` (its set flag), `value` / `setfn` (lazy companion property),
     *   `get` / `set` (accessor methods), `getfunc` / `setfunc` (accessor package functions: custom top-level accessors, default bodies of an interface);
     * - enum entry: `entry`.
     */
    fun headerNames(d: IrDeclaration): List<String> {
        val out = ArrayList<String>()
        fun add(role: String, name: String?) { if (name != null) out += "$role=$name" }
        when (d) {
            is IrClass -> {
                add("type", types[d])
                for (part in OBJECT_PARTS) add(part, objectParts[ObjectPart(d, part)])
                add("names", enumNameTables[d])
                if (types[d] != null && (d.kind == ClassKind.INTERFACE || TypeMapper.isOpenClass(d))) add("marker", marker(d))
                if (types[d] != null && TypeMapper.isOpenClass(d)) add("baseof", baseAccessor(d))
            }
            is IrConstructor -> { add("new", constructors[d]); add("init", initFunctions[d]) }
            is IrSimpleFunction -> { add("func", functions[d]); add("method", methods[d]); add("throws", throwsBodies[d]) }
            is IrProperty -> {
                add("var", properties[d])
                add("field", embeddedField(d) ?: fields[d])
                add("table", enumTables[d])
                add("lateinit", lateinitFlags[d])
                add("value", propParts[PropPart(d, "value")])
                add("setfn", propParts[PropPart(d, "setter")])
                d.getter?.let { add("get", methods[it]); add("getfunc", functions[it]) }
                d.setter?.let { add("set", methods[it]); add("setfunc", functions[it]) }
            }
            is IrEnumEntry -> add("entry", enumEntries[d])
            else -> {}
        }
        return out
    }

    // ------------------------------------------------------------ library headers (P-198c, ADR-0045 B')

    /**
     * P-198c: fills the maps of this naming with the Go names that the library headers record (`@GoHeaderNames`, [HeaderDeclarations]), the inverse of [headerNames]:
     * every role is put where [headerNames] read it. A header declaration is never named by the rules here (ADR-0045 P-198 rule 1): a name the header lacks stays
     * null. The P-230 helpers that the lowerings made in a header file ([defaultHelpers], by parameter) take the `default.<param>` name of their function. Returns the
     * package-level names (what [resolve] would have put into the scope of the library's package), which the program's locals keep away from as under the source
     * compile (ADR-0045 A).
     */
    private fun seedHeader(h: HeaderDeclarations, defaultHelpers: Map<IrValueParameter, IrSimpleFunction>): Set<String> {
        val packageLevel = LinkedHashSet<String>()
        fun pkg(name: String?) { if (name != null) packageLevel += name }
        for (d in h.declarations) {
            val r = h.roles(d)
            when (d) {
                is IrClass -> {
                    r["type"]?.let { types[d] = it; pkg(it) }
                    for (part in OBJECT_PARTS) r[part]?.let { objectParts[ObjectPart(d, part)] = it; pkg(it) }
                    r["names"]?.let { enumNameTables[d] = it; pkg(it) }
                    if (d.isCompanion && r["clinit"] != null) lazyCompanions += d
                    r[START]?.let { objectParts[ObjectPart(d, START)] = it; pkg(it) }
                }
                is IrConstructor -> {
                    r["new"]?.let { constructors[d] = it; pkg(it) }
                    r["init"]?.let { initFunctions[d] = it; pkg(it) }
                }
                is IrSimpleFunction -> {
                    r["func"]?.let { functions[d] = it; pkg(it) }
                    r["method"]?.let { methods[d] = it }
                    r["throws"]?.let { throwsBodies[d] = it; if (d.parent is IrFile) pkg(it) }
                }
                is IrProperty -> {
                    r["var"]?.let { properties[d] = it; pkg(it) }
                    r["field"]?.let { fields[d] = it }
                    r["table"]?.let { enumTables[d] = it; pkg(it) }
                    r["lateinit"]?.let { lateinitFlags[d] = it }
                    r["value"]?.let { propParts[PropPart(d, "value")] = it; pkg(it) }
                    r["setfn"]?.let { propParts[PropPart(d, "setter")] = it; pkg(it) }
                    d.getter?.let { g -> r["get"]?.let { methods[g] = it }; r["getfunc"]?.let { functions[g] = it; pkg(it) } }
                    d.setter?.let { st -> r["set"]?.let { methods[st] = it }; r["setfunc"]?.let { functions[st] = it; pkg(it) } }
                }
                is IrEnumEntry -> r["entry"]?.let { enumEntries[d] = it; pkg(it) }
                else -> {}
            }
        }
        packageLevel += h.defaultHelperNames
        for ((param, helper) in defaultHelpers) {
            if (!h.declares(helper)) continue
            val owner = param.parent as? IrFunction ?: continue
            h.defaultHelper(owner, param.name.asString())?.let { functions[helper] = it }
        }
        return packageLevel
    }

    /**
     * P-198c: the member scope of the header class [c] ([memberScopes]), from which a program class that extends it starts ([nameMembers]): the Go names of its members
     * that the header records, the fake overrides' names, what its superclass's scope holds and the synthetic members of an open class, as [nameMembers] would have
     * collected them. A private member that the header dropped is not in it (ADR-0045 "Amended in P-198c": Go keeps the unexported names of two packages apart).
     */
    private fun headerMemberScope(c: IrClass) {
        val scope = LinkedHashSet<String>()
        TypeMapper.superclass(c)?.let { sup ->
            memberScopes[sup]?.let { scope.addAll(it) }
            embeddedName(sup)?.let { scope.add(it) }
        }
        for (m in c.declarations) when (m) {
            is IrSimpleFunction -> {
                // P-584: a generated member of `class Open(r: Reader) : Reader by r` is not in the source that the header is made of: it has the name that Go gives it (the member of a
                // Kotlin interface has its annotation)
                if (m.origin == IrDeclarationOrigin.DELEGATED_MEMBER && m !in methods) goInterfaceName(m)?.let { methods[m] = it }
                (methods[m] ?: if (m.isFakeOverride) method(m) else null)?.let { scope += it }
                if (m.parent is IrClass) throwsBodies[m]?.let { scope += it }
            }
            is IrProperty -> {
                fields[m]?.let { scope += it }
                lateinitFlags[m]?.let { scope += it }
                for (a in listOfNotNull(m.getter, m.setter)) (methods[a] ?: if (a.isFakeOverride) method(a) else null)?.let { scope += it }
            }
            else -> {}
        }
        if (TypeMapper.isOpenClass(c)) { scope.add("self"); scope.add(marker(c)); scope.add(baseAccessor(c)); if (guardsSelf(c)) scope.add(SELF_GUARD) }
        else if (TypeMapper.isErasable(c)) scope.add(marker(c))
        for (i in markedInterfaces(c)) scope.add(marker(i))
        memberScopes[c] = scope
    }

    /** True for a generic member function of a class: Go methods cannot have type parameters, so it is lifted to a package function (S3-13). */
    fun isLifted(f: IrSimpleFunction): Boolean {
        val c = f.parent as? IrClass ?: return false
        return f.typeParameters.isNotEmpty() && !f.isFakeOverride && c.kind == ClassKind.CLASS && !c.isCompanion && f.parameters.none { it.kind == IrParameterKind.ExtensionReceiver }
    }

    private fun liftedParams(m: IrSimpleFunction): List<String> = m.parameters.filter { it.kind == IrParameterKind.Regular }.map { typeName(it.type) }

    /** The package function of a lifted generic member (`Box_map`), or null when [f] is not one. */
    fun lifted(f: IrSimpleFunction): String? = if (isLifted(f)) q(f, functions[f]) else null

    /** The base name of a member function or accessor: `describe`, `name` (getter), `setName`. */
    private fun memberBase(f: IrSimpleFunction): String {
        val p = f.correspondingPropertySymbol?.owner ?: return GoNameRules.sanitize(f.name.asString())
        val n = GoNameRules.sanitize(p.name.asString())
        return if (p.setter === f) "set" + n.replaceFirstChar { it.uppercaseChar() } else n
    }

    /** The functions of an interface that have a body (default methods, default accessors). */
    private fun defaultMethods(c: IrClass): List<IrSimpleFunction> {
        val out = ArrayList<IrSimpleFunction>()
        for (d in c.declarations) when (d) {
            is IrSimpleFunction -> if (!d.isFakeOverride && d.body != null) out += d
            is IrProperty -> if (!d.isFakeOverride) for (a in listOfNotNull(d.getter, d.setter)) if (a.body != null) out += a
            else -> {}
        }
        return out
    }

    /** True when the chain of superclasses of [c] ends in a stdlib exception (the struct embeds `rt.ThrowableBase`, ADR-0006). */
    private fun isException(c: IrClass): Boolean =
        (c.kind == ClassKind.CLASS || c.kind == ClassKind.OBJECT) && (c.superTypes.any { TypeMapper.isException(it) } || TypeMapper.superclass(c)?.let(::isException) == true)

    /**
     * P-410 (Q867): an unexported all-caps word is lower case in Go (`URL` -> `url`, [GoNameRules.withCase]) unless that name meets another one of the scope: a name
     * another entry wants or has, a taken or reserved name, a name that is escaped anyway (`INT` -> `int`, `MAX` -> `max`) or an import or the package's own qualifier at package
     * level, or a name that [nearby] says a declaration of the same Go scope elsewhere may want (the members of a subclass). Then it keeps the first letter lowered
     * (`uRL`), as before P-410, so the lower case form never renames or hides a declaration that the old form left alone.
     */
    private fun allCapsClashes(entries: List<Entry>, scope: PackageScope, packageLevel: Boolean, reserved: Set<String>, all: List<Entry>, layer: SourceLayer, nearby: (String) -> Boolean) {
        for (e in entries) {
            val fallback = GoNameRules.allCapsFallback(e.base, e.cased) ?: continue
            if (e.desired != e.cased) continue
            val n = e.cased
            val clash = GoNameRules.needsEscape(n) || n in scope.taken || n in reserved || nearby(n) ||
                (packageLevel && (isQualifier(n, layer) || n in packageQualifiers.getValue(layer) || n == "main" || n == GoNameRules.CTX || n == "context")) ||
                all.any { o -> o !== e && (o.cased == n || o.desired == n || o.fixed == n) }
            if (clash) { e.cased = fallback; e.desired = fallback }
        }
    }

    /**
     * Gives the entries [own] of one [scope] their Go names. [earlier] (P-809): the entries of the layers before [layer], which have theirs: an entry of [own] yields to them as an overload is
     * mangled (`show_String` next to `Show`) or a clash is numbered, and they stay as they are.
     */
    private fun resolve(own: List<Entry>, scope: PackageScope, packageLevel: Boolean = true, reservedNames: Set<String> = emptySet(), onSurface: Boolean = true, earlier: List<Entry> = emptyList(), layer: SourceLayer = last, nearby: (String) -> Boolean = { false }) {
        val all = own + earlier
        // P-445: the library's own methods of a class (`String()` of its `toString`) keep their names whatever else the class declares: they are no overloads of a member of the
        // user (`fun string(x: Int)`), and a field or method that wants the name is escaped (`String_`), as next to the methods of an exception
        val kept = own.filter { it.keep }
        val reserved = if (kept.isEmpty()) reservedNames else reservedNames + kept.map { it.fixed ?: it.desired }
        // `@GoName` names first: two of them that agree, or one that the compiler's own names hold, are reported (P-37)
        val explicitOwners = HashMap<String, Entry>() // lookups only
        for (e in earlier) explicitOwners.putIfAbsent(e.goName, e)
        for (e in own) if (e.explicit) {
            val n = e.fixed!!
            if (explicitOwners.containsKey(n)) problem(e.decl, "@GoName(\"$n\") is already the Go name of ${describe(explicitOwners.getValue(n))}")
            else if (n in scope.taken || n in reserved) problem(e.decl, "@GoName(\"$n\") is taken: a name the compiler or a supertype gives in Go; choose another")
            explicitOwners.putIfAbsent(n, e)
        }
        for (e in own) e.fixed?.let { scope.taken.add(it); e.goName = it }
        for (e in kept) if (e.fixed == null) { e.goName = e.desired; scope.taken.add(e.desired) }
        val entries = own.filter { it.fixed == null && !it.keep }
        allCapsClashes(entries, scope, packageLevel, reserved, all, layer, nearby)
        if (packageLevel) builderNames(entries, all, "Build", { n -> n in scope.taken || n in reserved || isQualifier(n, layer) || n in packageQualifiers.getValue(layer) }) { it.decl is IrClass && it.decl.kind != ClassKind.OBJECT }
        // `main` of package main keeps its name: the function without parameters (or the only one)
        val mains = if (!packageLevel || earlier.any { it.isMain }) emptyList() else entries.filter { it.isFunction && it.base == "main" && it.decl is IrSimpleFunction && it.decl.correspondingPropertySymbol == null }
        (mains.singleOrNull() ?: mains.singleOrNull { it.params.isEmpty() })?.isMain = true
        val byCased = LinkedHashMap<String, MutableList<Entry>>()
        // the helper of a default argument (P-230) or of an inlined body (P-826) is no overload: a user function of its name keeps its name, the helper gets the number below
        for (e in entries) if (e.isFunction && !GoktOrigins.isPackageHelper(e.decl as? IrDeclaration)) byCased.getOrPut(e.cased) { ArrayList() } += e
        // overloads: every function of a shared name is mangled by its parameter types
        val overloads = ArrayList<List<Entry>>()
        // P-454: the overloads of a library method are mangled already ([nameMembers]); the export check says the same of them as of any others
        for ((name, group) in entries.filter { it.besideLibrary }.groupBy { it.cased }) overloads += kept.filter { it.cased == name } + group
        for ((name, group) in byCased) {
            val before = earlier.count { it.isFunction && it.cased == name && !it.isMain }
            if (group.size + before < 2) continue
            overloads += group.filter { !it.isMain }
            // P-336 (MK-07): the one function of the source that shares the name with constructors (`fun newNode()` and the constructor `NewNode`) keeps it; the constructors are
            // mangled by their parameters (`NewNode_2`). Two or more functions are overloads of each other as before.
            val keeper = if (before > 0) null else group.singleOrNull { it.decl is IrSimpleFunction && !it.isMain }?.takeIf { k -> group.all { it === k || it.decl is IrConstructor } }
            for (e in group.filter { !it.isMain && it !== keeper }) {
                val tie = e.arityFirst && group.count { it.arityFirst && it.params.size == e.params.size } > 1
                e.desired = e.cased + "_" + if (e.arityFirst && !tie) e.params.size.toString() else e.params.joinToString("_").ifEmpty { "None" }
            }
        }
        for (e in entries) {
            // P-336: a package-level name of a test source that an import of the main sources could have (`fun bytes` in a test, `bytes` the Go package) is escaped: the main file keeps the import's name
            val importName = packageLevel && layer != SourceLayer.MAIN && (isQualifier(e.desired, layers.present[layers.present.indexOf(layer) - 1]) || e.desired in packageQualifiers.getValue(layer))
            e.escaped = !e.isMain && (GoNameRules.needsEscape(e.desired) || (packageLevel && e.desired == "main") ||
                // P-135 (Q254): an unexported package-level name `ctx` would be hit by the context parameter of a suspend function, `context` hides the import (like a keyword: `ctx_`, `context_`)
                (packageLevel && (e.desired == GoNameRules.CTX || e.desired == "context")) || e.desired in reserved || (e.pickedUp && e.desired == e.cased) || importName)
            if (e.isMain) e.desired = "main"
        }
        val count = HashMap<String, Int>()
        for (e in entries) if (!e.escaped) count.merge(e.desired, 1, Int::plus)
        // 1. names that nobody else wants, 2. clashing plain names (the rest get `_2`, `_3`), 3. escaped names. P-163 (ADR-0047): of the clashing ones a Go type keeps the name,
        // then a value (a property, an object, an enum entry), then a function; declaration order decides within one rank (`sortedBy` is stable)
        for (e in entries) if (!e.escaped && count.getValue(e.desired) == 1) e.goName = scope.numbered(e.desired)
        for (e in entries.filter { !it.escaped && count.getValue(it.desired) > 1 }.sortedBy(::clashRank)) e.goName = scope.numbered(e.desired)
        for (e in entries) if (e.escaped) e.goName = scope.suffixed(e.desired)
        // a name that the rules could not keep (`foo` and `Foo` both public, a property and a function `name`) got a number: the user is told (Q56)
        for (e in entries) if (!e.escaped && e.goName != e.desired && e.decl is IrDeclaration) {
            val holder = all.firstOrNull { it !== e && it.goName == e.desired }
            val rename = Rename(e.decl, e.desired, e.goName, kindAndName(e), holder?.let(::kindAndName), holder in earlier)
            renamed += rename
            // the helper of a default argument (P-230) or of an inlined body (P-826) has no source of its own to put a @GoName on: it yields without a warning
            if (GoktOrigins.isPackageHelper(e.decl)) { rename.reported = true; continue }
            // P-446 (NG-004, ADR-0047): the builder of a Kotlin DSL (`inline fun limits(block)` next to `val limits`, `inline fun options(block)` next to `class Options`) yields
            // silently in a program: Kotlin inlines its calls, and a program has no Go consumer that would call it by name
            if (!isLibrary && !exportCheck && !e.builderTaken && isInlineBuilder(e.decl)) { rename.reported = true; continue }
            // when exporting, an exported name that depends on the order of the declarations is an error (ADR-0030 #3, Q86)
            if (exportCheck && onSurface && isApi(e)) {
                rename.reported = true
                problem(e.decl, "exported ${describe(e)} would be `${e.goName}` in Go because `${e.desired}` is taken by another declaration: name one of them with @GoName")
            }
        }
        // the same for the overloads of an exported name: `Show_Int`, `Show_String` (ADR-0030 #3, Q55)
        // P-300: a library build without the export check says the same as a warning; a program has no Go consumer and stays silent
        if ((exportCheck || isLibrary) && onSurface) for (group in overloads) if (group.size >= 2 && group.any { isApi(it) }) {
            val inSource = group.sortedBy { (it.decl as? IrDeclaration)?.startOffset ?: 0 }
            problem(inSource.first().decl, "exported overload ${describe(inSource.first())} has the Go names ${inSource.joinToString(", ") { it.goName }}: name all but one with @GoName", warning = !exportCheck)
        }
    }


    /**
     * P-544 (ADR-0065): a builder (a function whose last parameter is a function) whose Go name is that of a type of the package is `Build` + the name, one whose
     * name is that of a property of its class `With` + the name (`buildScene`, `withCannon` when unexported). Not an overload (it is told apart by its parameters),
     * not a top-level extension, not with `@GoName` or a name that is fixed. Where the new name is [taken] or another declaration wants it, the name stays and gets
     * the number and the warning of any clash. The answer reads which names the declarations want, not their order.
     */
    private fun builderNames(entries: List<Entry>, all: List<Entry>, prefix: String, taken: (String) -> Boolean, values: Set<String> = emptySet(), isType: (Entry) -> Boolean) {
        val types = all.filter(isType).mapTo(HashSet()) { it.fixed ?: it.desired }
        if (types.isEmpty() && values.isEmpty()) return
        for (e in entries) {
            val f = e.decl as? IrSimpleFunction ?: continue
            if (e.fixed != null || e.desired !in types && e.desired !in values || !isBuilder(f)) continue
            if (f.parent is IrFile && f.parameters.any { it.kind == IrParameterKind.ExtensionReceiver }) continue
            val name = e.desired
            if (entries.any { o -> o !== e && o.desired == name && (o.decl as? IrSimpleFunction)?.let { it.correspondingPropertySymbol == null && !GoktOrigins.isPackageHelper(it) } == true }) continue
            val exported = name.first().isUpperCase()
            val renamed = (if (exported) prefix else prefix.lowercase()) + name.replaceFirstChar { it.uppercaseChar() }
            if (taken(renamed) || all.any { o -> o !== e && (o.fixed == renamed || o.desired == renamed) }) { e.builderTaken = true; continue }
            e.cased = renamed
            e.desired = renamed
        }
    }

    private fun isBuilder(f: IrSimpleFunction): Boolean = f.correspondingPropertySymbol == null &&
        f.parameters.lastOrNull { it.kind == IrParameterKind.Regular }?.let { it.varargElementType == null && FuncTypes.isFunctionType(it.type) } == true

    /** True for an `inline` function (no property accessor) that takes a function, the shape of a builder of a DSL. */
    private fun isInlineBuilder(d: IrDeclaration): Boolean =
        d is IrSimpleFunction && d.isInline && d.correspondingPropertySymbol == null &&
            d.parameters.any { it.kind == IrParameterKind.Regular && it.type.let { t -> t.isFunction() || t.isSuspendFunction() } }

    // ------------------------------------------------------------ @Throws (P-39, ADR-0030 #5)

    /** True when [d] carries `@kotlin.Throws`. */
    private fun hasThrows(d: IrDeclaration): Boolean = d.annotations.any { it.type.classFqName?.asString() == "kotlin.Throws" }

    /**
     * Finds the `@Throws` functions of [file] and decides which of them get a wrapper: a public top-level function, or a public method of a final class (not an object,
     * companion, enum, value class or interface). Every other one is a diagnostic at the declaration: a member of an interface, an open or abstract class and an override cannot
     * add a result to the member it overrides, a non-exported function has no Go consumer, and generic functions have no wrapper yet (a `suspend` one has: P-42).
     */
    private fun checkThrows(file: IrFile) {
        val seen = HashSet<IrDeclaration>()
        fun visit(d: IrDeclaration, owner: IrClass?) {
            if (!seen.add(d)) return
            when (d) {
                is IrClass -> for (m in d.declarations) visit(m, d)
                is IrProperty -> for (a in listOfNotNull(d.getter, d.setter)) visit(a, owner)
                is IrSimpleFunction -> if (hasThrows(d) && !d.isFakeOverride) {
                    val why = throwsProblem(d, owner)
                    if (why == null) throwsOk += d else problem(d, "@Throws on `${d.name}` is not supported: $why")
                }
                else -> {}
            }
        }
        for (d in file.declarations) visit(d, null)
    }

    private fun throwsProblem(f: IrSimpleFunction, owner: IrClass?): String? = when {
        owner != null && owner.kind == ClassKind.INTERFACE -> "a member of an interface cannot add a result, the implementers could not follow (declare the function in a final class or at the top level)"
        f.overriddenSymbols.isNotEmpty() -> "an override has the Go signature of the member it overrides"
        owner != null && f.modality == Modality.ABSTRACT -> "an abstract member cannot add a result, an override could not follow (declare the function in a final class or at the top level)"
        owner != null && (TypeMapper.isOpenClass(owner) || f.modality != Modality.FINAL) -> "a member of an open or abstract class is called through the interface of the class and cannot add a result (make the class and the member final)"
        owner != null && (owner.kind != ClassKind.CLASS || owner.isCompanion || owner.isValue || owner.isInner || anonymous.containsKey(owner)) -> "only a top-level function and a method of a final class get a wrapper"
        f.parent !is IrFile && owner == null -> "only a top-level function and a method of a final class get a wrapper"
        !exported(f) || (owner != null && !exported(owner)) -> "the function is not exported (only a public declaration has a Go consumer)"
        owner != null && f.typeParameters.isNotEmpty() -> "a member function with type parameters of its own is a Go function (Go methods have none) and has no wrapper yet (make it a top-level function)"
        f.isInline -> "an inline function is inlined at its calls and has no Go function to wrap"
        f.name.asString() == "main" && owner == null -> "main is the entry of the program"
        else -> null
    }

    /** True when the Go name of [e] is part of what a Go consumer can name: exported, and not in a test file. */
    private fun isApi(e: Entry): Boolean = (e.decl as? IrDeclaration)?.let { layers.of(it) == SourceLayer.MAIN } == true && e.goName.firstOrNull()?.isUpperCase() == true

    /**
     * P-163 (ADR-0047): who keeps a Go name that several declarations want: 0 a Go type (a class, interface, enum, the type of an object and the structs and func types made for a class),
     * 1 a value (a property, a field, an object or companion value, an enum entry, a table), 2 a function (a function, method, accessor, constructor `NewX` and the other generated functions).
     */
    private fun clashRank(e: Entry): Int = when (val d = e.decl) {
        is IrClass -> 0
        // P-198d (ADR-0045 B'): in library mode the key struct, made only on demand, yields like a default-argument helper, so a demand never renames a declaration of the source
        is ObjectPart -> when (d.part) { "key" -> if (libraryMode) 3 else 0; "base", "samfunc", "wtype" -> 0; "setself", "clinitfn" -> 2; START -> 3; else -> 1 }
        is IrSimpleFunction -> if (GoktOrigins.isPackageHelper(d)) 3 else 2 // the helper of a default argument (P-230) or of an inlined body (P-826) yields to every declaration of the source
        is IrConstructor, is ThrowsBody, is InitKey -> 2
        else -> if (e.isFunction) 2 else 1
    }

    /** `class `Pipeline``, `function `pipeline``, `property `config``: what a rename warning calls [e]. */
    private fun kindAndName(e: Entry): String = when (val d = e.decl) {
        is IrClass -> when (d.kind) {
            ClassKind.INTERFACE -> "interface"
            ClassKind.ENUM_CLASS -> "enum class"
            ClassKind.OBJECT -> "object"
            ClassKind.ANNOTATION_CLASS -> "annotation class"
            else -> "class"
        } + " `${d.name}`"
        is ObjectPart -> if (d.part == "global") "object `${d.obj.name}`" else "`${e.goName}` of `${d.obj.name}`"
        is IrSimpleFunction -> d.correspondingPropertySymbol?.owner?.let { "property `${it.name}`" } ?: "function `${d.name}`"
        is IrConstructor -> "the constructor of `${(d.parent as? IrClass)?.name}`"
        is IrProperty -> "property `${d.name}`"
        is IrEnumEntry -> "enum entry `${d.name}`"
        is IrDeclarationWithName -> "`${d.name}`"
        else -> "`${e.goName}`"
    }

    private fun describe(e: Entry): String = when (val d = e.decl) {
        is IrConstructor -> if (d.origin == GoktOrigins.GO_OVERLOAD) "the constructor variant of `${(d.parent as? IrClass)?.name}` that @GoOverloads makes" else "constructor of `${(d.parent as? IrClass)?.name}`"
        is IrSimpleFunction -> if (d.origin == GoktOrigins.GO_OVERLOAD) "`${d.name}` (the variant that @GoOverloads makes)" else "`${d.name}`"
        is IrDeclarationWithName -> "`${d.name}`"
        else -> "name `${e.desired}`"
    }

    // ------------------------------------------------------------ @GoName (P-37, ADR-0030 #4)

    /** A problem of the names that the user's code decides: an error (or a [warning]) at the annotation or the declaration. */
    class Problem(val decl: IrDeclaration, val offset: Int, val message: String, val warning: Boolean = false)

    /** The problems found while naming, in the order found; IrToGo reports them. */
    val problems: List<Problem> get() = problemList

    /** An `internal` declaration that is exported only because the project has several Go packages (ADR-0030 #2): P-43 lists it as `// internal`. */
    class InternalExport(val decl: IrDeclaration, val goName: String)

    /** The declarations that Go can name only because Go has no module-internal visibility, in the order resolved. */
    val internalExports: List<InternalExport> get() = internalList

    /** One of the pieces of ADR-0002 that a class of another package needs to extend an open class or implement an interface with default bodies (P-41, ADR-0030 #8): `InitShape`, `SetShapeSelf`, `Shape_Describe`. P-43 lists them as `// protected`: outside the stability promise, Go subclassing is not promised. */
    class ProtectedExport(val decl: IrDeclaration, val goName: String)

    /** The "protected" pieces, in the order resolved. */
    val protectedExports: List<ProtectedExport> get() = protectedList


    /** One line of the marks file of `gokt api-dump` (P-43): [mark] is `internal` or `protected`, [kotlinPackage] the Kotlin package of the Go package, [name] the Go name (`Hidden`, or `Owner.Hidden` for a method or field). */
    class ApiMark(val mark: String, val kotlinPackage: String, val name: String)

    /**
     * The declarations that [internalExports] and [protectedExports] list (and the `protected` members of a project of several packages, P-328), as the names `gokt-api` writes `// internal` / `// protected` for (sorted, no duplicates). A member of a class
     * is named `Owner.Name`; constructors, lifted generic members, companion members and every protected piece are package functions.
     */
    fun apiMarks(): List<ApiMark> {
        fun pkg(d: IrDeclaration) = d.fileOrNull?.packageFqName?.asString() ?: ""
        val marks = ArrayList<ApiMark>()
        fun member(e: InternalExport): String {
            val owner = (e.decl.parent as? IrClass)?.takeIf { c -> !c.isCompanion && (e.decl is IrProperty || (e.decl is IrSimpleFunction && !isLifted(e.decl))) }?.let { types[it] }
            return if (owner != null) "$owner.${e.goName}" else e.goName
        }
        // P-809: what tests and fixtures declare is no surface of the project, and `gokt build` does not have it
        fun ofMain(d: IrDeclaration) = layers.of(d) == SourceLayer.MAIN
        for (e in internalList) if (ofMain(e.decl)) marks += ApiMark("internal", pkg(e.decl), member(e))
        for (e in protectedMemberList) if (ofMain(e.decl)) marks += ApiMark("protected", pkg(e.decl), member(e))
        for (e in protectedList) if (ofMain(e.decl)) marks += ApiMark("protected", pkg(e.decl), e.goName)
        return marks.distinctBy { Triple(it.mark, it.kotlinPackage, it.name) }.sortedWith(compareBy({ it.kotlinPackage }, { it.name }, { it.mark }))
    }

    /** True when the unexported pieces of an open class are exported and an uninitialised base fails with a message: a multi-package project or an export build (P-41). Single-package builds are unchanged. */
    fun guardsSelf(c: IrClass): Boolean = exportsInternal(c) || exportCheck

    /** The unexported method of an open class's struct that returns `self`, or panics with a message naming the class when the base was never initialised (P-41). */
    val selfGuard: String get() = SELF_GUARD

    /** The exported function that stores `self` into the base struct of the open class [c] (`SetShapeSelf`) from another Go package; null when the pieces are not exported. */
    fun selfSetter(c: IrClass): String? = q(c, objectParts[ObjectPart(c, "setself")])

    private fun noteInternal(e: Entry) {
        if (e.protectedPart) (e.decl as? IrDeclaration ?: (e.decl as? InitKey)?.ctor ?: (e.decl as? ObjectPart)?.obj)?.let { protectedList += ProtectedExport(it, e.goName) }
        val d = e.decl as? IrDeclarationWithVisibility ?: return
        if (exportsInternal(d) && d.visibility == DescriptorVisibilities.INTERNAL && e.goName.firstOrNull()?.isUpperCase() == true) internalList += InternalExport(d, e.goName)
        if (exportsInternal(d) && d.visibility == DescriptorVisibilities.PROTECTED && d !is IrConstructor && e.goName.firstOrNull()?.isUpperCase() == true) protectedMemberList += InternalExport(d, e.goName)
        // the helper of a default argument (P-230) or of an inlined body (P-826) is exported only because a call of another package needs it
        if (GoktOrigins.isPackageHelper(d) && e.goName.firstOrNull()?.isUpperCase() == true) internalList += InternalExport(d, e.goName)
    }

    private fun problem(decl: Any, message: String, warning: Boolean = false, offset: Int? = null) {
        val d = decl as? IrDeclaration ?: return
        problemList += Problem(d, offset ?: d.startOffset, message, warning)
    }

    private fun Entry.setExplicit(name: String?) {
        if (name == null) return
        fixed = name
        explicit = true
    }

    /**
     * The Go name that `@GoName("ParseUser")` gives [d] (a function, property, class, constructor or member of the user's code), or null without the annotation. Every way to get it
     * wrong is one diagnostic at the annotation (once per declaration) and gives null: the stub-only parameters (`pkg`, `recv`, ... belong to generated binding stubs), no name,
     * a name that is not an exported Go identifier (a keyword, a lower case first letter), an override (it takes the name of the member it overrides). [visible] false (a private
     * declaration) is a warning: the name has no effect where Go cannot see the declaration.
     */
    private fun explicitName(d: IrDeclaration, visible: Boolean): String? {
        if (explicitNames.containsKey(d)) return explicitNames[d]
        // a fake override may carry the annotation of what it overrides: the name is that of the member it overrides
        val ann = if ((d as? IrSimpleFunction)?.isFakeOverride == true || (d as? IrProperty)?.isFakeOverride == true) null else GoStub.annotation(d)
        val result = if (ann == null) null else checkExplicit(d, ann, visible)
        explicitNames[d] = result
        return result
    }

    private fun checkExplicit(d: IrDeclaration, ann: IrConstructorCall, visible: Boolean): String? {
        fun bad(message: String): String? { problem(d, "@GoName$message", offset = ann.startOffset.takeIf { it >= 0 }); return null }
        val stubOnly = listOf("pkg", "pkgName", "recv", "via", "params", "returns", "nonNull", "underlying", "value").filter { (GoStub.argument(ann, it) as? String).orEmpty().isNotEmpty() } +
            listOf("error", "asResult").filter { GoStub.argument(ann, it) == true } + (if (((GoStub.argument(ann, "results") as? Int) ?: 0) != 0) listOf("results") else emptyList())
        if (stubOnly.isNotEmpty()) return bad(": ${stubOnly.joinToString(", ")} ${if (stubOnly.size == 1) "is" else "are"} for the generated Go binding stubs; user code writes only the name: @GoName(\"ParseUser\")")
        val name = (GoStub.argument(ann, "name") as? String).orEmpty()
        if (name.isEmpty()) return bad(" needs the Go name: @GoName(\"ParseUser\")")
        if (name in GoSyntax.KEYWORDS) return bad("(\"$name\"): a Go keyword")
        if (!GoSyntax.isValidIdentifier(name)) return bad("(\"$name\"): not a Go identifier (letters, digits and _)")
        if (!name[0].isUpperCase()) return bad("(\"$name\"): not an exported Go identifier, it must start with an upper case letter")
        val overrides = when (d) { is IrSimpleFunction -> d.overriddenSymbols.isNotEmpty(); is IrProperty -> d.overriddenSymbols.isNotEmpty(); else -> false }
        if (overrides) return bad("(\"$name\"): an override has the Go name of the member it overrides")
        if (!visible) {
            problem(d, "@GoName(\"$name\") has no effect: the declaration is not exported", warning = true, offset = ann.startOffset.takeIf { it >= 0 })
            return null
        }
        return name
    }

    /** A declaration of the program whose Go name is not the one the rules give it, because another declaration has it already (Q56). */
    /** [what] names the renamed declaration (`function `pipeline``), [holder] the one that kept [wanted] (null when no declaration of the scope did: a reserved or a supertype's name); [toEarlier]: a test or fixture yields to the code before it (P-809). */
    class Rename(val decl: IrDeclaration, val wanted: String, val actual: String, val what: String = "", val holder: String? = null, val toEarlier: Boolean = false) {
        /** Already an error of the export check ([problems]): the warning is not printed as well. */
        var reported = false
    }

    /** The renames of the declarations, in the order they were resolved (files as given, declarations in file order). */
    val renames: List<Rename> get() = renamed

    /** The taken Go names of the package, with the three ways of picking a free one. */
    private class PackageScope {
        val taken = LinkedHashSet<String>()

        /** `name`, else `name_2`, `name_3`, ... */
        fun numbered(name: String): String {
            if (taken.add(name)) return name
            var n = 2
            val sep = if (name.endsWith("_")) "" else "_" // `sound_` is `sound_2`, not `sound__2`
            while (!taken.add("$name$sep$n")) n++
            return "$name$sep$n"
        }

        /** `name_`, `name__`, ... for an escaped name. */
        fun suffixed(name: String): String {
            var s = "${name}_"
            while (!taken.add(s)) s += "_"
            return s
        }
    }

    /** Short, identifier-safe name of a parameter type for overload mangling: `String`, `IntArray`, `ListInt`, `StringOrNull`. */
    private fun typeName(t: IrType, withArguments: Boolean = true): String {
        if (t !is IrSimpleType) return "Any"
        val base = t.classFqName?.shortName()?.asString() ?: "Any"
        val args = if (!withArguments) "" else t.arguments.joinToString("") { (it as? IrTypeProjection)?.type?.let(::typeName) ?: "Any" }
        return GoNameRules.sanitize(base + args + if (t.isMarkedNullable()) "OrNull" else "")
    }

    // ------------------------------------------------------------ locals

    private fun rootsOf(root: IrDeclaration): List<IrElement> = when (root) {
        is IrSimpleFunction -> listOf(root)
        is IrProperty -> listOfNotNull(root.backingField?.initializer, root.getter, root.setter).filter { it !is IrFunction || it.origin != IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR }
        else -> emptyList()
    }

    // ------------------------------------------------------------ members (S3-01)

    /**
     * The members of one class or interface share one Go namespace (fields and methods of a struct), so they are resolved in a scope of their
     * own, in declaration order, with the same rules as the package level: case by visibility, escape, overload mangling of methods, `_2` on a
     * clash (a property `count` and a function `count()` are both `Count`: the property keeps it, P-163; two of one kind: the first declared).
     * A property with a custom accessor keeps its backing field as the unexported `x_`; its accessors are the methods `X` / `SetX`.
     * The default accessors of a property vanish (a read is the field), except where the property is part of an interface ([hasAccessorMethods]).
     * A member that overrides an interface member takes the name of the member it overrides (the Go method set must match), and so does a
     * fake override that becomes a forwarding method (S3-05); interfaces are named before the classes that implement them.
     */
    /**
     * P-445: the Go name that the member [f] has through a Kotlin supertype when that is not [goName], the Go interface method that [f] implements too: `class Tag : Show, Stringer`,
     * whose `string()` is `String_` in `Show` and `String` in `fmt.Stringer`. The member then has the Kotlin name and `String()` is the wrapper that calls it ([needsGoWrapper]).
     */
    private fun kotlinRootName(f: IrSimpleFunction, goName: String): String? {
        for (o in f.overriddenSymbols) {
            val owner = o.owner
            if ((owner.parent as? IrClass)?.let { GoStub.isStubClass(it) } != false) continue
            val name = if (owner.isFakeOverride) kotlinRootName(owner, goName) else methods[owner]
            if (name != null && name != goName) return name
        }
        return null
    }

    /** The Go name of the member [f] when it implements a method of a Go interface: that of the method, its twin (P-345), or the one of a Kotlin supertype (P-445); null when it implements none. */
    private fun goInterfaceName(f: IrSimpleFunction): String? {
        val goMethod = GoImplements.stubMethod(f) ?: return null
        return GoImplements.twin(f) ?: kotlinRootName(f, goMethod.name) ?: goMethod.name
    }

    /** P-445: true when the Go method [goMethod] that [f] implements with its very signature needs a wrapper all the same: the member has the name of its Kotlin supertype. */
    fun needsGoWrapper(f: IrSimpleFunction, goMethod: GoStub): Boolean = GoImplements.isDirect(f, goMethod) && methods[f].let { it != null && it != goMethod.name }

    private fun nameMembers(c: IrClass) {
        val entries = ArrayList<Entry>()
        // a captured value of an anonymous object is a field of the struct (S3-17), named like the members
        for (d in anonymous[c]?.captures.orEmpty()) {
            val n = GoNameRules.sanitize(captureName(d))
            entries += Entry(CaptureKey(c, d), false, n, GoNameRules.withCase(n, false), emptyList())
        }
        // the Go names of the methods of Go interfaces that wrappers implement (S5-08): the member itself is the twin `Write_` (P-345), the wrapper has the Go name
        val wrapperNames = ArrayList<String>()
        val libraryNames = libraryMethodNames(c)
        fun method(f: IrSimpleFunction, base: String, exported: Boolean, explicit: String? = null) {
            // the extension receiver of a member extension is a parameter of the method: overloads differ by it (S3-10)
            val params = f.parameters.filter { it.kind == IrParameterKind.Regular || it.kind == IrParameterKind.ExtensionReceiver }.map { typeName(it.type) }
            // a member that implements a method of a Go interface (S5-08) has the exact Go name when its signature is the Go one; otherwise a wrapper has it
            val goMethod = GoImplements.stubMethod(f)
            val wrapped = goMethod != null && !GoImplements.isDirect(f, goMethod) && !GoImplements.directMulti(f, goMethod)
            val e = Entry(f, true, base, GoNameRules.withCase(base, exported && !wrapped), params)
            // P-345: a wrapped member, and the fake override of a Kotlin interface that inherits the Go method, is the Kotlin twin `Write_` (exported: the same in every package)
            val kotlinName = goMethod?.takeIf { !wrapped }?.let { kotlinRootName(f, it.name) }
            if (kotlinName != null) wrapperNames += goMethod.name
            e.fixed = if (goMethod != null && !wrapped) kotlinName ?: goMethod.name else GoImplements.twin(f) ?: f.overriddenSymbols.firstNotNullOfOrNull { method(it.owner) }
            if (wrapped) wrapperNames += goMethod.name
            // P-697: a member of the override group of a library method has the name that `rt` looks for, in every interface and class of the group
            val libraryName = if (f in libraryLinked) GoNameRules.withCase(base.takeIf { explicit == null } ?: GoNameRules.sanitize(f.name.asString()), true) else null
            val at = if (f.isFakeOverride) c else f
            if (libraryName != null && explicit != null && explicit != libraryName)
                problem(at, "@GoName(\"$explicit\"): `${f.name}` is also the `${f.name}` of a stdlib interface in a class of the program, which has the Go name $libraryName")
            else e.setExplicit(explicit)
            if (libraryName != null && wrapped && goMethod.name == libraryName)
                problem(at, "unsupported: member ${f.name} implements a stdlib interface and the Go method $libraryName with another signature: the Go name $libraryName cannot have both")
            // P-336 (MK-06): `go vet` (stdmethods) rejects a method named like one of the standard library's (`WriteByte`) whose signature is not that one's
            if (explicit == null && e.fixed == null && GoNameRules.breaksStdMethod(e.cased, f)) e.desired = e.cased + "_" + params.joinToString("_").ifEmpty { "None" }
            // P-454: `rt` finds these through a Go interface (`rt.Comparer`, `rt.Iterator`, `rt.AutoCloseable`): an overload of the class does not rename them
            if (StdlibMembers.overridesKnown(f)) e.keep = true
            else if (libraryName != null) { e.keep = true; e.cased = libraryName; e.desired = libraryName }
            else if (GoNameRules.pickedUpByGo(e.cased, f)) e.pickedUp = true
            // the overload is mangled by its parameters, as two overloads are (`CompareTo_String`)
            else if (e.cased in libraryNames && f.correspondingPropertySymbol == null && e.desired == e.cased) {
                e.desired = e.cased + "_" + params.joinToString("_").ifEmpty { "None" }
                e.besideLibrary = true
            }
            if (!f.isFakeOverride || e.fixed != null) entries += e // what a class inherits from Any is not a method of ours
            if (f in throwsOk) GoNameRules.sanitize(f.name.asString()).let { own -> entries += Entry(ThrowsBody(f), true, own, GoNameRules.withCase(own, false), params) } // the panicking body of a `@Throws` member (P-39)
        }
        val bodies = ArrayList<IrDeclaration>()
        // P-410 (Q599): the fields behind accessor methods, with the name each takes when nothing of the struct has it (`label`, not `label_`)
        val accessorFields = ArrayList<Pair<Entry, String>>()
        for (d in c.declarations) when (d) {
            is IrConstructor -> bodies += d
            is IrSimpleFunction -> if (d.origin != IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER) {
                if (!d.isFakeOverride) bodies += d
                // an override of toString / hashCode / equals is String() / HashCode() / Equals(), always exported (S3-12)
                val anyName = StdlibMembers.anyGoName(d)
                val explicit = if (isLifted(d)) null else explicitName(d, anyName != null || exported(d))
                if (!isLifted(d)) method(d, anyName ?: GoNameRules.sanitize(explicit ?: d.name.asString()), anyName != null || exported(d), explicit)
            }
            is IrProperty -> if (d.origin != IrDeclarationOrigin.ENUM_CLASS_SPECIAL_MEMBER) {
                val explicit = explicitName(d, exported(d))
                val name = GoNameRules.sanitize(explicit ?: d.name.asString())
                val methodsOnly = hasAccessorMethods(d)
                if (!d.isFakeOverride && d.backingField != null && c.kind != ClassKind.ENUM_CLASS) {
                    // P-336 (MK-20): the field of a property that no other package reads (its class is private) and that a function of the class shares its exported name with
                    // (`var index` beside `fun index()`) is the unexported field `index`; the method keeps `Index`
                    val yields = !methodsOnly && explicit == null && exported(d) && hiddenClass(c) && c.declarations.any { f ->
                        f is IrSimpleFunction && f.correspondingPropertySymbol == null && exported(f) && f.annotations.none { it.type.classFqName?.asString() == "gokotlin.GoName" } &&
                            GoNameRules.withCase(GoNameRules.sanitize(f.name.asString()), true) == GoNameRules.withCase(name, true)
                    }
                    entries += if (!methodsOnly) Entry(d, false, name, GoNameRules.withCase(name, exported(d) && !yields), emptyList()).also { it.setExplicit(explicit) }
                    else Entry(d, false, GoNameRules.withCase(name, false) + "_", GoNameRules.withCase(name, false) + "_", emptyList()).also { accessorFields += it to GoNameRules.withCase(name, false) }
                    if (d.isLateinit && !lateinitNilTest(d)) entries += Entry(LateinitFlagKey(d), false, name + "Set", name + "Set", emptyList())
                }
                for (a in listOfNotNull(d.getter, d.setter)) {
                    if (a.origin == IrDeclarationOrigin.DEFAULT_PROPERTY_ACCESSOR && !methodsOnly) continue
                    method(a, memberBase(a).let { if (d.setter === a) (if (explicit != null) "set" + name.replaceFirstChar { c -> c.uppercaseChar() } else it) else name }, exported(d), explicit?.let { if (d.setter === a) "Set$it" else it })
                    if (!a.isFakeOverride) bodies += a
                }
            }
            else -> {}
        }
        // P-697: two members of different signatures that both are methods `rt` looks for (`compareTo(A)` of `Comparable<A>`, and `compareTo(B)` of an interface whose
        // other class is `Comparable<B>`) would be two Go methods of one name
        for ((name, group) in entries.filter { it.keep && it.isFunction && it.decl is IrSimpleFunction }.groupBy { it.fixed ?: it.desired })
            group.firstOrNull { it.params != group.first().params }?.let { e ->
                val f = e.decl as IrSimpleFunction
                problem(if (f.isFakeOverride) c else f, "unsupported: ${c.name} would have two Go methods $name, of `${f.name}(${group.first().params.joinToString()})` and `${f.name}(${e.params.joinToString()})`: a stdlib interface prescribes the name of both")
            }
        // what the superclasses already named is taken (a derived field never shadows a base member in silence), and so are the
        // synthetic members of an open class (S3-06)
        val scope = PackageScope()
        scope.taken.addAll(wrapperNames)
        TypeMapper.superclass(c)?.let { sup ->
            memberScopes[sup]?.let { scope.taken.addAll(it) }
            embeddedName(sup)?.let { scope.taken.add(it) }
        }
        if (TypeMapper.isOpenClass(c)) { scope.taken.add("self"); scope.taken.add(marker(c)); scope.taken.add(baseAccessor(c)); if (guardsSelf(c)) scope.taken.add(SELF_GUARD) }
        // P-361 (Q844): a generic final class has the marker too when the program star-projects it (its erased interface `BoxAny`); the name is
        // taken for every such class, so that a member's name depends on the declaration only, not on whether some file says `Box<*>`
        else if (TypeMapper.isErasable(c)) scope.taken.add(marker(c))
        // P-354: the markers of the interfaces that [c] is (an interface its own) are methods of it: no member takes their names
        for (i in markedInterfaces(c)) scope.taken.add(marker(i))
        val nearby = subclassNames(c)
        // P-410 (Q599): the field behind accessor methods drops the `_` when no member of the struct, of the structs it embeds or of a subclass in its Go package can
        // have that name: Go keeps a field `label` and a method `Label()` apart, and only code of the package sees the unexported field
        val blocked = embedsProgramStruct(c)
        for ((e, plain) in accessorFields) {
            val free = !blocked && GoSyntax.isValidIdentifier(plain) && !GoNameRules.needsEscape(plain) && plain !in scope.taken && !nearby(plain) &&
                entries.none { o -> o !== e && (o.cased == plain || o.desired == plain || o.fixed == plain) }
            if (free) e.desired = plain
        }
        // P-544 (ADR-0065): a builder beside a property of its Go name, declared or inherited, is `WithX`
        val properties = c.declarations.filterIsInstance<IrProperty>().map { GoNameRules.withCase(GoNameRules.sanitize(it.name.asString()), exported(it)) }.toSet()
        builderNames(entries, entries, "With", { n -> n in scope.taken }, properties) { false }
        // the methods that rt.ThrowableBase gives an exception class are taken: a member of that name is renamed `Kind_` (Q116, P-09)
        resolve(entries, scope, packageLevel = false, reservedNames = when {
            isException(c) -> EXCEPTION_METHODS
            // P-445: `go vet` checks these of every type that is a Go error, whatever they take
            c.declarations.any { f -> f is IrSimpleFunction && GoImplements.stubMethod(f)?.name == "Error" } -> ERROR_METHODS
            // the `String()` that every enum has (S3-04)
            c.kind == ClassKind.ENUM_CLASS -> ENUM_METHODS
            else -> emptySet()
        }, onSurface = exported(c), nearby = nearby)
        memberScopes[c] = LinkedHashSet(scope.taken)
        for (e in entries) noteInternal(e)
        for (e in entries) when (val d = e.decl) {
            is IrProperty -> fields[d] = e.goName
            is IrSimpleFunction -> if (e.fixed != null || !d.isFakeOverride) methods[d] = e.goName
            is ThrowsBody -> throwsBodies[d.function] = e.goName
            is CaptureKey -> captureFields[d] = e.goName
            is LateinitFlagKey -> lateinitFlags[d.property] = e.goName
            else -> {}
        }
        val reserved = setOf(receiver(c))
        for (b in bodies) nameLocals(c.fileOrNull, rootsOf(b).ifEmpty { listOf(b) }, reserved)
    }


    /**
     * P-410 (Q599, Q867): whether a member of a subclass of [c] in the same Go package may want the unexported Go name `n`: the subclass's struct embeds the struct
     * of [c], so a new unexported name of [c] would take it from the subclass (`label_2`). These are the unexported names that the rules of [nameMembers] can
     * give a member of the subclass: a field or method that is not exported, its lateinit flag, accessors that are methods, the body of a `@Throws` method, a
     * captured value of an anonymous object, each also in the form before P-410 (`uRL`). A field behind accessor methods is no such member: it gives way itself.
     */
    private fun subclassNames(c: IrClass): (String) -> Boolean {
        val pkg = c.fileOrNull?.let(::goPackageOf)
        val wanted = HashSet<String>()
        fun add(n: String) { wanted += GoNameRules.withCase(n, false); wanted += n.replaceFirstChar { it.lowercaseChar() } }
        val seen = HashSet<IrClass>()
        fun walk(k: IrClass) {
            for (sub in subclassIndex[k].orEmpty()) {
                if (!seen.add(sub)) continue
                // P-336: a subclass of a test source does not change the names of a class of the main sources (it yields itself, `tag_2`)
                if (layers.of(sub) > layers.of(c)) continue
                if (sub.fileOrNull?.let(::goPackageOf) == pkg) {
                    for (m in sub.declarations) when (m) {
                        is IrSimpleFunction -> if (!m.isFakeOverride && m.correspondingPropertySymbol == null) {
                            val n = GoNameRules.sanitize(m.name.asString())
                            if (!exported(m) || m in throwsOk) add(n)
                        }
                        is IrProperty -> if (!m.isFakeOverride) {
                            val n = GoNameRules.sanitize(m.name.asString())
                            if (!exported(m) || hiddenClass(sub)) { add(n); add("set" + n.replaceFirstChar { it.uppercaseChar() }) }
                            if (m.isLateinit) wanted += n + "Set"
                        }
                        else -> {}
                    }
                    for (d in anonymous[sub]?.captures.orEmpty()) add(GoNameRules.sanitize(captureName(d)))
                }
                walk(sub)
            }
        }
        walk(c)
        return { n -> n in wanted }
    }

    /**
     * P-454: the Go names of the library methods that `rt` finds through a Go interface (`CompareTo`, `Next`, `Close`) and that [c] has, as its own override or an inherited one, or that a
     * subtype of [c] declares (`class Leaf : Node(), Comparable<Leaf>`: one Go method set has one `CompareTo`). A member of [c] of that name that is not the method is mangled.
     */
    private fun libraryMethodNames(c: IrClass): Set<String> {
        val names = HashSet<String>() // lookups only
        fun add(m: IrDeclaration) {
            if (m is IrSimpleFunction && m.correspondingPropertySymbol == null && StdlibMembers.overridesKnown(m) && StdlibMembers.anyGoName(m) == null) names += GoNameRules.withCase(m.name.asString(), true)
        }
        c.declarations.forEach(::add)
        val seen = HashSet<IrClass>()
        fun walk(k: IrClass) {
            for (sub in subtypeIndex[k].orEmpty()) {
                if (!seen.add(sub)) continue
                if (layers.of(sub) <= layers.of(c)) sub.declarations.forEach(::add)
                walk(sub)
            }
        }
        walk(c)
        return names
    }

    /**
     * P-410 (Q599): true when [c] or a superclass of it embeds a struct of the program (`@GoEmbedded`, P-153): its fields and methods are promoted into the struct of
     * [c], and a field of that name would hide them (a promoted method leaves the method set). A field behind accessor methods keeps its `_` there.
     */
    private fun embedsProgramStruct(c: IrClass): Boolean {
        var k: IrClass? = c
        val seen = HashSet<IrClass>()
        while (k != null && seen.add(k)) {
            if (k.declarations.any { p -> p is IrProperty && isEmbedded(p) && p.backingField?.type?.classOrNull?.takeIf { it.isBound }?.owner.let { o -> o != null && (o in types || o.fileOrNull in projectFileSet) } }) return true
            k = TypeMapper.superclass(k)
        }
        return false
    }

    /** True when [c] or a class around it is private (or local): no other Go package names it, so the members of it are not an API even when public. */
    private fun hiddenClass(c: IrClass): Boolean {
        var o: IrDeclaration? = c
        while (o is IrClass) {
            if (o.visibility == DescriptorVisibilities.PRIVATE || o.visibility == DescriptorVisibilities.LOCAL) return true
            o = o.parent as? IrDeclaration
        }
        return false
    }

    /** The name of the struct that [c] embeds in its subclasses (`ShapeBase`). */
    private fun embeddedName(c: IrClass): String? = baseType(c)

    /** [here]: the file of [roots]. The initializer of a property is no declaration and does not know its own (P-809). */
    private fun nameLocals(here: IrFile?, roots: List<IrElement>, reserved: Set<String> = emptySet()) {
        val found = ArrayList<IrDeclaration>()
        val visitor = object : IrVisitorVoid() {
            override fun visitElement(element: IrElement) = element.acceptChildren(this, null)
            override fun visitVariable(declaration: IrVariable) { found += declaration; super.visitVariable(declaration) }
            override fun visitValueParameter(declaration: IrValueParameter) { found += declaration; super.visitValueParameter(declaration) }
            override fun visitSimpleFunction(declaration: IrSimpleFunction) {
                if (declaration !in roots) found += declaration
                super.visitSimpleFunction(declaration)
            }
        }
        for (r in roots) r.accept(visitor, null)
        if (found.isEmpty()) return
        val shown = found.filter { isNamed(it) }
        val namesHere = packageNamesFor(here)
        val layer = here?.let(layers::of) ?: last
        // a suspend function (or lambda) has the parameter `ctx`: no local of the code around it may be called so (P-27)
        val suspending = roots.any { it is IrSimpleFunction && it.isSuspend } || found.any { it is IrSimpleFunction && it.isSuspend }
        fun fine(n: String) = GoSyntax.isValidIdentifier(n) && !GoNameRules.needsEscape(n) && !isQualifier(n, layer) && n !in packageQualifiers.getValue(layer) && n !in namesHere && n !in reserved && !(suspending && n == GoNameRules.CTX)
        val claimed = LinkedHashSet<String>() // temporaries and special names occupy their names too
        for (d in found) rawName(d)?.let { claimed += it }
        val mapping = LinkedHashMap<String, String>()
        // Q795: Kotlin keeps local functions and values apart (`fun w()` next to a parameter `w`), Go does not: a local function whose name a value of the body has
        // too is mapped on its own key ("()w") and gets a numbered name (`w_1`)
        val valueRaws = shown.filter { it !is IrSimpleFunction }.mapNotNull { rawName(it) }.toHashSet()
        fun key(d: IrDeclaration): String = rawName(d)!!.let { if (d is IrSimpleFunction && it in valueRaws) "()$it" else it }
        // the receiver of an extension function is named after its type (`s` for a String), after the names of the body are known
        val receivers = shown.filter { it is IrValueParameter && it.kind == IrParameterKind.ExtensionReceiver }
        for (d in shown) if (d !in receivers && key(d) == rawName(d)) rawName(d)!!.let { if (fine(it)) mapping[it] = it }
        for (d in shown) {
            if (d in receivers) continue
            val raw = rawName(d)!!
            val k = key(d)
            if (k in mapping) continue
            var n = GoNameRules.sanitize(raw)
            if (k != raw) {
                var i = 1
                while (!fine("${n}_$i") || "${n}_$i" in claimed || "${n}_$i" in mapping.values) i++
                n = "${n}_$i"
            } else {
                if (!fine(n)) n += "_"
                // P-424: an escaped `max_` is not the name of a package-level declaration (`private fun max` is `max_` too)
                // P-813: nor is it the receiver of the method (`i_` of a class `IP` next to a package-level `i`)
                while (n in claimed || n in mapping.values || n in namesHere || n in reserved) n += "_"
            }
            mapping[k] = n
        }
        for (d in shown) if (d !in receivers) locals[d] = mapping.getValue(key(d))
        // P-328 (MK-05): a local that Go would see declared a second time in one block (`var n = n` next to the parameter `n`) gets a name of its own, `n_1`,
        // and so does one that would hide a name where that is read (P-813: `for x_1 := 1; x_1 <= x; x_1++`);
        // one that can be the parameter's variable itself is that in IrToGo ([shadowedParameter]), and this name is only its fallback
        val renamed = HashSet<String>()
        for (clash in ScopeClashes.of(roots, ::captured) { d -> if (isNamed(d)) rawName(d)?.takeUnless { it.startsWith("<") } else null }) {
            val d = clash.declaration
            // from the name of its raw name, not from locals[d]: naming the same body again gives the same names
            val base = rawName(d)?.let { mapping[if (d is IrSimpleFunction && "()$it" in mapping) "()$it" else it] } ?: continue
            var k = 1
            var n = "${base}_$k"
            while (!fine(n) || n in claimed || n in mapping.values || n in renamed) n = "${base}_${++k}"
            renamed += n
            claimed += n
            locals[d] = n
            if (clash.reusable) shadowedParameters[d as IrVariable] = clash.other as IrValueParameter
        }
        val wanted = HashMap<IrDeclaration, String>() // lookups only: the name a receiver would have had
        for (d in receivers) {
            var n = (d as IrValueParameter).let { if (isReceiverLambda(d.parent)) lambdaReceiverName(it) else receiverName(it.type) }
            wanted[d] = n
            // P-505: `yield` may hide another function literal's
            if (n == YIELD && fine(n) && SequenceScopeLowering.isScope(d.type) && freeYield(d) != null) { locals[d] = n; continue }
            while (!fine(n) || n in claimed || n in mapping.values) n += "_"
            locals[d] = n
        }
        // P-245: a name escaped only because of what the code around it MIGHT name (an import, a predeclared or package-level name, the receiver, `ctx`) is a
        // candidate to keep: IrToGo keeps it when the generated Go of its top-level declaration names nothing of that name ([softName])
        val taken = shown.map { locals.getValue(it) }.toHashSet()
        for (d in shown) {
            val name = locals.getValue(d)
            val want = wanted[d] ?: GoNameRules.sanitize(rawName(d)!!)
            if (name == want || hardEscape(want) || want in taken) continue
            // the raw names of the compiler temporaries and special declarations of the body, other than the user's names of this very spelling
            if (found.any { o -> !isNamed(o) && rawName(o) == want }) continue
            if (softNames.put(d, want) == null) softOrder += d
        }
    }

    /** P-245: names that are escaped wherever they appear: invalid, a keyword, the blank `_`, a temporary's shape, and the predeclared values `nil`, `true`, `false` (shadowed they read as the literal). */
    private fun hardEscape(n: String): Boolean =
        !GoSyntax.isValidIdentifier(n) || n in GoSyntax.KEYWORDS || n == "_" || GoNameRules.isTemporaryShape(n) || n in GoNameRules.PREDECLARED_VALUES

    /**
     * P-245: the locals whose Go name is escaped ([local]: `bytes_`) only because the code around them might name something of their Kotlin name (an imported package, a
     * predeclared function or type, a package-level name, the receiver, the context parameter `ctx`), in the order they were named; [softName] is the name each would keep.
     */
    val softLocals: List<IrDeclaration> get() = softOrder

    /** P-245: the Kotlin name that the local [d] keeps in Go when nothing of that name is used where it is declared; null when its name is not escaped for that reason. */
    fun softName(d: IrDeclaration): String? = softNames[d]

    /**
     * P-328 (MK-05): the parameter that the local [v] shadows in the same Go block when [v] may be that parameter's Go variable (`var n = n` is no declaration,
     * `val n = n * 2` is `n = n * 2`): the parameter is not read after [v]'s declaration, by no closure, and is no operand of `ptr` ([ScopeClashes]). IrToGo
     * still checks that both have the same Go type; otherwise [v] keeps the name of its own that [local] gives it (`n_1`).
     */
    fun shadowedParameter(v: IrVariable): IrValueParameter? = shadowedParameters[v]

    /** P-245: the Go name of the local [d] is [name] from now on (IrToGo keeps a [softName], or puts the escaped name back). */
    fun renameLocal(d: IrDeclaration, name: String) { locals[d] = name }

    /** P-851: false for a variable or local function of the program that no code of the program declares (any more): [local] would answer with a name that may be another one's. */
    fun isDeclared(d: IrDeclaration): Boolean = d in locals || !isNamed(d) || d !is IrVariable && d !is IrSimpleFunction

    /** P-851: the declarations in [copy], a copy of [e], get the Go names of those that they are copies of. */
    fun nameCopy(e: IrElement, copy: IrElement) {
        for ((d, c) in AnonymousObjects.copiesOf(e, copy)) locals[d]?.let { locals[c] = it }
    }

    /** True for a lambda with a receiver (`Html.() -> Unit`, S3-15): its receiver is the first parameter, named `this` (see [lambdaReceiverName]). */
    private fun isReceiverLambda(parent: Any?): Boolean =
        (parent as? IrSimpleFunction)?.let { it.origin == IrDeclarationOrigin.LOCAL_FUNCTION_FOR_LAMBDA && it.parameters.any { p -> p.kind == IrParameterKind.ExtensionReceiver } } == true

    /**
     * The Go name of the receiver of a lambda (S3-15): `this`, and `_this1`, `_this2`, ... for a lambda nested in receiver lambdas (the inner `this`
     * would hide the outer one, and `this@outer` must still name it). The count is of the enclosing receiver lambdas of the same function.
     */
    private fun lambdaReceiverName(p: IrValueParameter): String {
        if (SequenceScopeLowering.isScope(p.type)) return YIELD
        var depth = 0
        var outer = (p.parent as? IrDeclaration)?.parent as? IrDeclaration
        while (outer != null) {
            if (isReceiverLambda(outer) && (outer as IrSimpleFunction).parameters.none { SequenceScopeLowering.isScope(it.type) }) depth++
            outer = outer.parent as? IrDeclaration
        }
        return if (depth == 0) "this" else "_this$depth"
    }

    /**
     * P-505: `yield` for the `SequenceScope` receiver [p], or null when the code of its function has another value of that name in its way: it reads one from around it (a local
     * `yield` of the program, the receiver of a block around it: `this@sequence` as a value), or declares one where [p] may be read. The parameter `yield` of a function literal
     * inside or around it (another `sequence { }`, a lazy operator of the stdlib) is no such value as long as nothing reads both.
     */
    private fun freeYield(p: IrValueParameter): String? {
        var clash = false
        fun named(d: IrDeclaration?) = d != null && d !== p && (d is IrValueParameter && SequenceScopeLowering.isScope(d.type) || rawName(d) == YIELD)
        (p.parent as? IrFunction)?.acceptChildrenVoid(object : IrVisitorVoid() {
            /** The function literals around the element being visited that have a parameter `yield` of their own. */
            var hidden = 0
            override fun visitElement(element: IrElement) { if (!clash) element.acceptChildrenVoid(this) }
            override fun visitGetValue(expression: IrGetValue) {
                val d = expression.symbol.owner
                if (if (d === p) hidden > 0 else named(d) && !inside(d, p.parent)) clash = true
            }
            override fun visitVariable(declaration: IrVariable) { if (named(declaration)) clash = true else super.visitVariable(declaration) }
            override fun visitFunction(declaration: IrFunction) {
                if (declaration is IrSimpleFunction && rawName(declaration) == YIELD) clash = true
                val own = declaration.parameters.any(::named)
                if (own) hidden++
                super.visitFunction(declaration)
                if (own) hidden--
            }
        })
        return if (clash || (p.parent as? IrFunction)?.parameters.orEmpty().any { named(it) }) null else YIELD
    }

    private fun inside(d: IrDeclaration, f: Any): Boolean {
        var o: Any? = d.parent
        while (o is IrDeclaration) { if (o === f) return true; o = o.parent }
        return false
    }

    /** The Go name of an extension receiver of type [t]: the first letter of its class name (`s` for `String`, `c` for `Circle`); a `SequenceScope` is Go's `yield` (P-505). */
    private fun receiverName(t: IrType): String =
        if (SequenceScopeLowering.isScope(t)) YIELD else (t as? IrSimpleType)?.classFqName?.shortName()?.asString()?.firstOrNull { it.isLetter() }?.lowercaseChar()?.toString() ?: "r"

    private fun rawName(d: IrDeclaration): String? = when (d) {
        is IrVariable -> d.name.asString()
        is IrValueParameter -> if (d.kind == IrParameterKind.ExtensionReceiver) "<receiver>" else d.name.asString()
        is IrSimpleFunction -> d.name.asString()
        else -> null
    }

    /** User-written names only: compiler temporaries keep their own `_t<n>`, special names (`<anonymous>`, `<unused var>`) have none. */
    private fun isNamed(d: IrDeclaration): Boolean {
        val name = rawName(d) ?: return false
        if (name.startsWith("<") && name != "<receiver>") return false
        return !((d is IrVariable || d is IrValueParameter) && d.origin == IrDeclarationOrigin.IR_TEMPORARY_VARIABLE)
    }
}

/** A Go package of the output: its import path (`example.com/app/gen/util`) and the name of its package clause (`util`). */
class GoPackage(val importPath: String, val name: String)

/** Which [GoPackage] a Kotlin package is generated into (S8-02). */
fun interface PackageMap {
    fun of(kotlinPackage: String): GoPackage
}

/**
 * A Go name that belongs to another package is handed around as the string `qualifier.Name` (a Go identifier never contains a dot), so the many
 * places that carry a name need no second field. [expr] and [type] turn it into the AST.
 */
object QualifiedName {
    fun of(qualifier: String, name: String): String = "$qualifier.$name"

    fun isQualified(name: String): Boolean = '.' in name

    fun expr(name: String, pos: SourcePos? = null): GoExpr =
        name.indexOf('.').let { if (it < 0) Ident(name, pos) else Selector(Ident(name.substring(0, it), pos), name.substring(it + 1), pos) }

    fun type(name: String, targs: List<GoType> = emptyList()): GoType.Named =
        name.indexOf('.').let { if (it < 0) GoType.Named(null, name, targs) else GoType.Named(name.substring(0, it), name.substring(it + 1), targs) }
}

/** The Go methods of `rt.ThrowableBase` and the `Kind()` of every exception class (ADR-0006): a member of an exception subclass cannot have these names (Q116). */
private val EXCEPTION_METHODS = setOf("Kind", "Message", "Cause", "Stack", "Unwrap", "Error", "String", "AddSuppressed", "Suppressed", "Is", "As")

/** P-445: the methods that package `errors` asks a Go error for; `go vet` (stdmethods) rejects them on one with another signature than Go's. */
private val ERROR_METHODS = setOf("Unwrap", "Is", "As")

private val ENUM_METHODS = setOf("String")

/**
 * True when the property [p] of an enum entry body is a package variable of that entry (P-21, Q193): it has a backing field and is the entry's own property, an override of a
 * `var`, or a `val` that overrides a member and whose initialiser is not a constant (P-703: it runs once, as in Kotlin; a constant stays in the dispatching method, P-09).
 */
fun isEntryVariable(p: IrProperty): Boolean = p.backingField != null && !p.isFakeOverride && !p.isDelegated && !p.isLateinit &&
    (p.getter?.overriddenSymbols.isNullOrEmpty() || p.setter != null || !isEntryConstant(p)) && (p.parent as? IrClass)?.kind == ClassKind.ENUM_ENTRY

/** P-703: true when the `val` [p] of an enum entry body is set by a constant, which the dispatching method returns. */
internal fun isEntryConstant(p: IrProperty): Boolean {
    var v = p.backingField?.initializer?.expression ?: return true
    while (v is IrTypeOperatorCall && v.operator == IrTypeOperator.IMPLICIT_CAST) v = v.argument
    return v is IrConst || v is IrGetEnumValue || isConstRead(v) || GoConstants.of(v)?.value.let { it != null && it !is String } && GoConstants.isKotlinConstant(v)
}

/** Go's name of the receiver of a `sequence { }` block (P-505). */
private const val YIELD = "yield"
