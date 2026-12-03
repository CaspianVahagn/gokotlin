package main

import (
	"os"

	"github.com/caspian/gokotlin/bind/internal/app"
)

func main() {
	os.Exit(app.Run(os.Args[1:], os.Environ(), os.Stderr))
}
