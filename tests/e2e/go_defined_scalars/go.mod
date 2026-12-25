module example.com/go_defined_scalars

go 1.26

require (
	example.com/lib v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/lib => ./lib

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
