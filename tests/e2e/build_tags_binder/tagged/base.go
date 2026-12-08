// Package tagged has an exported API that differs per build tag (P-128): the files below select it.
package tagged

// Always is in every build.
func Always() string { return "always" }
