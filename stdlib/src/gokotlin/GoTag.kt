package gokotlin

/**
 * A Go struct tag of the field that a property becomes (S5-09, P-20, ADR-0016), written without escaping:
 * `@GoTag("json", "title", "omitempty") val title: String` is ``Title string `json:"title,omitempty"` ``.
 *
 * [key] is the tag key (`json`, `db`, `binding`, ...), [name] the name under that key (empty: the Kotlin property name as written),
 * [options] the options after the name (`omitempty`). Repeat the annotation for several keys: they are written in source order,
 * separated by one space. The compiler escapes quotes and backslashes of a name (Go `strconv.Quote` rules). The same key twice on a
 * property is an error; so is the old whole-text form `@GoTag("json:\"id\"")` (use `@GoTag("json", "id")` or [GoTagRaw]).
 *
 * The nested annotations are shortcuts for the common keys with named options. Only a public property is an exported Go field
 * (`encoding/json` ignores the others): a tag on a non-public property is a warning. See [GoTags] for the same name under several
 * keys and for class-level tags.
 */
@Target(AnnotationTarget.PROPERTY)
@Repeatable
public annotation class GoTag(val key: String, val name: String = "", vararg val options: String) {
    /** `json:"name,omitempty,omitzero,string"`; [skip] is `json:"-"`. An empty [name] is the property name. */
    @Target(AnnotationTarget.PROPERTY)
    public annotation class Json(val name: String = "", val omitEmpty: Boolean = false, val omitZero: Boolean = false, val string: Boolean = false, val skip: Boolean = false)

    /** `xml:"name,attr,chardata,innerxml,omitempty"`; [skip] is `xml:"-"`. */
    @Target(AnnotationTarget.PROPERTY)
    public annotation class Xml(val name: String = "", val attr: Boolean = false, val chardata: Boolean = false, val innerxml: Boolean = false, val omitEmpty: Boolean = false, val skip: Boolean = false)

    /** `yaml:"name,omitempty,flow,inline"`; [skip] is `yaml:"-"`. */
    @Target(AnnotationTarget.PROPERTY)
    public annotation class Yaml(val name: String = "", val omitEmpty: Boolean = false, val flow: Boolean = false, val inline: Boolean = false, val skip: Boolean = false)

    /** `toml:"name,omitempty"`; [skip] is `toml:"-"`. */
    @Target(AnnotationTarget.PROPERTY)
    public annotation class Toml(val name: String = "", val omitEmpty: Boolean = false, val skip: Boolean = false)

    /** `db:"name"` (sqlx and similar); [skip] is `db:"-"`. */
    @Target(AnnotationTarget.PROPERTY)
    public annotation class Db(val name: String = "", val skip: Boolean = false)

    /** `form:"name"` (gin and similar); [skip] is `form:"-"`. */
    @Target(AnnotationTarget.PROPERTY)
    public annotation class Form(val name: String = "", val skip: Boolean = false)

    /** `binding:"rule,rule"` (gin): the [rules] joined by commas. */
    @Target(AnnotationTarget.PROPERTY)
    public annotation class Binding(vararg val rules: String)

    /** `validate:"rule,rule"` (go-playground/validator): the [rules] joined by commas. */
    @Target(AnnotationTarget.PROPERTY)
    public annotation class Validate(vararg val rules: String)
}

/** How [GoTags] derives the tag name from the Kotlin property name (`listenAddr`, `httpURL`) when no name is given. */
public enum class GoTagNaming {
    /** The Kotlin name unchanged: `listenAddr`. */
    AsWritten,

    /** Words in lower case joined by `_`: `listen_addr`, `httpURL` is `http_url`. */
    SnakeCase,

    /** Words in lower case joined by `-`: `listen-addr`. */
    KebabCase,

    /** Every word capitalised, no separator: `ListenAddr`, `httpURL` is `HttpUrl`. */
    PascalCase,

    /** Words in lower case, no separator: `listenaddr`. */
    LowerCase,
}

/**
 * The same name under several tag keys (P-20, ADR-0016): `@GoTags("json", "yaml", "toml") val title: String` is
 * ``json:"title" yaml:"title" toml:"title"``. [name] is the name for every key (empty: the property name converted by [naming]);
 * [omitEmpty] adds the `omitempty` option to every key.
 *
 * On a class, every public property gets the keys (named by [naming]); a `@GoTag`, `@GoTag.<Key>` or `@GoTags` on the property that
 * names the same key overrides the class default for that key. On an annotation class it is a preset: `@ConfigTags class C(...)` has
 * the tags of the `@GoTags` on `ConfigTags`. Key order: the class keys in their order, then the keys only on the property.
 */
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.CLASS, AnnotationTarget.ANNOTATION_CLASS)
public annotation class GoTags(vararg val keys: String, val name: String = "", val omitEmpty: Boolean = false, val naming: GoTagNaming = GoTagNaming.AsWritten)

/** The escape hatch of [GoTag]: [value] is the whole tag text, ``@GoTagRaw("json:\"id\" custom:\"x\"")``, written as it is. */
@Target(AnnotationTarget.PROPERTY)
public annotation class GoTagRaw(val value: String)
