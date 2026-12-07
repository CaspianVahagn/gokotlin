module example.com/go_fluent_builders

go 1.26

require (
	example.com/fluent v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/fluent => ./fluent

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
