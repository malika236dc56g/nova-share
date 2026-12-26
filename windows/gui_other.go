//go:build !windows

package main

import "fmt"

func runGUI() {
	fmt.Println("Nova Share receiver running. This PC:", deviceName, "IP:", localIP())
	select {}
}
