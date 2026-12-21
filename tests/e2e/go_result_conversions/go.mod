module example.com/go_result_conversions

go 1.26

require (
	example.com/conv v0.0.0
	example.com/sigs v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/conv => ./conv

replace example.com/sigs => ./sigs

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
