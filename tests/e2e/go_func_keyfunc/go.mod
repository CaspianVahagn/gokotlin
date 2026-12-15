module example.com/go_func_keyfunc

go 1.26

require (
	example.com/keyfunc v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/keyfunc => ./keyfunc

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
