module example.com/go_package_names

go 1.26

require (
	example.com/clock-go/v2 v2.0.0
	example.com/tui-go v0.0.0
	github.com/CaspianVahagn/gokotlin/rt v0.0.0
)

replace example.com/tui-go => ./tui-go

replace example.com/clock-go/v2 => ./clock-go/v2

replace github.com/CaspianVahagn/gokotlin/rt => ../../../rt
