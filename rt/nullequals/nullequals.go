// Package nullequals is imported for its side effect by the generated file of a class whose equals does something for null, or is true for it (P-712): from then on
// the comparisons of package rt call the Equals of a value that is compared with null, as Kotlin does. An imported package is initialised before every package
// variable of the importing one, so a comparison in an initialiser finds the switch set too.
package nullequals

import "github.com/CaspianVahagn/gokotlin/rt"

func init() { rt.CallEqualsForNull() }
