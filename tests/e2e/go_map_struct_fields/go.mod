module example.com/go_map_struct_fields

go 1.26

require (
	example.com/store v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/store => ./store

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
