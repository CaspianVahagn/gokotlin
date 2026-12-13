module example.com/go_func_options

go 1.26

require (
	example.com/opts v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/opts => ./opts

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
