module example.com/go_callback_structs

go 1.26

require (
	example.com/cb v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/cb => ./cb

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
