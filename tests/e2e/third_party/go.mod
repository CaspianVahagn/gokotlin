module example.com/third_party

go 1.27

require github.com/gokotlin/gokotlin/rt v0.0.0

replace github.com/gokotlin/gokotlin/rt => ../../../rt

require github.com/google/uuid v1.6.0
