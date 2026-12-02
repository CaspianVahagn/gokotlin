package gokotlin

/**
 * The Go struct tag of the field that a property becomes (S5-09): `@GoTag("json:\"name,omitempty\"") val name: String` is
 * ``Name string `json:"name,omitempty"` ``. [value] is the whole tag text. Only a public property is an exported Go field,
 * and `encoding/json` ignores the others: a tag on a non-public property is a warning.
 */
@Target(AnnotationTarget.PROPERTY)
public annotation class GoTag(val value: String)
