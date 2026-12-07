module example.com/go_value_structs

go 1.26

require (
	example.com/events v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/events => ./events

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
