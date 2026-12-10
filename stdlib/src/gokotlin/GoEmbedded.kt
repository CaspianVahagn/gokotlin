package gokotlin

/**
 * The property is an embedded (anonymous) field of the Go struct (P-153, ADR-0046): `@GoEmbedded var env: Envelope` is the field `*Envelope` with no name of its own, the way Go code embeds
 * a struct. `encoding/json` (and yaml, toml) then flatten it: the fields of `Envelope` are keys of the outer object, and Go code sees them promoted (`m.V`).
 *
 * The property's type is a final class of the program (not open, abstract, sealed, an interface or an enum) or a Go struct of a binding; a nullable type is allowed (`nil` is skipped when marshalling and
 * allocated when unmarshalling). Kotlin sees no promoted members: `m.env.v`, never `m.v`. The Go field is called like the type (`m.Envelope`), so the property must be public, have no custom accessor, and
 * no struct tag (a tag would stop the flattening): an error. A name the embedded struct promotes that the outer class also has is an error, as are two embedded fields of one type.
 * Not to be confused with [GoEmbed], which embeds files (`//go:embed`).
 */
@Target(AnnotationTarget.PROPERTY)
public annotation class GoEmbedded
