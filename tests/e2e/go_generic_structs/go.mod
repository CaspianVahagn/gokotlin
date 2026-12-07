module example.com/go_generic_structs

go 1.26

require (
	example.com/widgets v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/widgets => ./widgets

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
