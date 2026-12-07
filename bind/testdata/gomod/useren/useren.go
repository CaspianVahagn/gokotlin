// Package useren refers to a type of a package whose name differs from its import path (P-103).
package useren

import rename "example.com/gomod/rename-go/v2"

// Make returns a Thing of rename-go/v2.
func Make() *rename.Thing { return &rename.Thing{} }
