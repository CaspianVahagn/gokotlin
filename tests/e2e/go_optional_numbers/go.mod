module example.com/go_optional_numbers

go 1.26

require (
	example.com/opts v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/opts => ./opts

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
