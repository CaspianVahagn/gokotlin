package rt

// Unreachable is the panic value of a `when` over a sealed type that no branch matched. The frontend rejects a `when` that misses a
// subtype, so this is only what Go needs after a type switch that ends a function with a result (S3-07).
func Unreachable() string { return "NoWhenBranchMatchedException" }
