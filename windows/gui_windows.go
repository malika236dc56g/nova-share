//go:build windows

package main

import (
	"fmt"
	"os/exec"
	"path/filepath"
	"strings"
	"time"

	"github.com/lxn/walk"
	. "github.com/lxn/walk/declarative"
)

var (
	colNavy   = walk.RGB(24, 16, 64)
	colCoral  = walk.RGB(255, 96, 110)
	colOrange = walk.RGB(255, 138, 61)
	colBlue   = walk.RGB(74, 58, 255)
	colSky    = walk.RGB(46, 166, 255)
	colBg     = walk.RGB(244, 242, 251)
	colMuted  = walk.RGB(90, 84, 120)
	colWhite  = walk.RGB(255, 255, 255)
)

func menuLabel(text string, active bool) Widget {
	bg := SolidColorBrush{Color: colNavy}
	if active {
		bg = SolidColorBrush{Color: colCoral}
	}
	return Composite{
		Background: bg,
		Layout:     VBox{Margins: Margins{Left: 16, Top: 10, Right: 16, Bottom: 10}},
		Children: []Widget{
			Label{Text: text, TextColor: colWhite,
				Font: Font{Family: "Segoe UI", PointSize: 12, Bold: active}},
		},
	}
}

// Native Windows interface in Ahmad's supplied design — no browser.
func runGUI() {
	var mw *walk.MainWindow
	var statusLabel, deviceLabel, filesLabel *walk.Label
	var deviceList, receivedList *walk.ListBox
	var progress *walk.ProgressBar
	var ipEdit *walk.LineEdit

	var devices []Device
	var chosenFiles []string

	refreshDevices := func() {
		names := []string{}
		for _, d := range devices {
			names = append(names, fmt.Sprintf("●  %s   (%s • %s)", d.Name, d.Platform, d.IP))
		}
		if len(names) == 0 {
			names = []string{"No device found yet — tap Search Nearby Devices"}
		}
		deviceList.SetModel(names)
	}
	search := func() {
		statusLabel.SetText("Searching nearby devices...")
		go func() {
			found := discover()
			mw.Synchronize(func() {
				devices = found
				refreshDevices()
				if len(found) == 0 {
					statusLabel.SetText("No device found. Open Nova Share on the other " +
						"device (or Create Hotspot there) and search again.")
				} else {
					statusLabel.SetText(fmt.Sprintf("%d device(s) found. Choose files, "+
						"select a device, then tap Send.", len(found)))
				}
			})
		}()
	}
	chooseFiles := func() {
		dlg := &walk.FileDialog{Title: "Choose files to send"}
		ok, err := dlg.ShowOpenMultiple(mw)
		if err == nil && ok && len(dlg.FilePaths) > 0 {
			chosenFiles = dlg.FilePaths
			names := []string{}
			for _, f := range chosenFiles {
				names = append(names, filepath.Base(f))
			}
			filesLabel.SetText(fmt.Sprintf("%d file(s) selected: %s",
				len(chosenFiles), strings.Join(names, ", ")))
		}
	}
	sendTo := func(ip string) {
		if len(chosenFiles) == 0 {
			walk.MsgBox(mw, "Nova Share", "First choose files with the Send card.",
				walk.MsgBoxIconInformation)
			return
		}
		if ip == "" {
			walk.MsgBox(mw, "Nova Share", "Select a device from Nearby devices first.",
				walk.MsgBoxIconInformation)
			return
		}
		files := append([]string{}, chosenFiles...)
		go func() {
			if err := sendFiles(ip, files); err != nil {
				mw.Synchronize(func() {
					statusLabel.SetText("Send failed: " + err.Error())
				})
			}
		}()
	}
	sendSelected := func() {
		i := deviceList.CurrentIndex()
		if i >= 0 && i < len(devices) {
			sendTo(devices[i].IP)
		} else {
			sendTo("")
		}
	}

	err := MainWindow{
		AssignTo:   &mw,
		Title:      "Nova Share",
		MinSize:    Size{Width: 860, Height: 560},
		Size:       Size{Width: 980, Height: 620},
		Background: SolidColorBrush{Color: colBg},
		Layout:     HBox{Margins: Margins{}, Spacing: 0},
		Children: []Widget{
			// ---- Sidebar (design: dark navy) ----
			Composite{
				Background: SolidColorBrush{Color: colNavy},
				MinSize:    Size{Width: 200},
				MaxSize:    Size{Width: 200},
				Layout: VBox{Margins: Margins{Left: 18, Top: 24, Right: 18, Bottom: 18},
					Spacing: 14},
				Children: []Widget{
					Label{Text: "✦ Nova Share", TextColor: colWhite,
						Font: Font{Family: "Segoe UI", PointSize: 16, Bold: true}},
					VSpacer{Size: 10},
					menuLabel("Home", true),
					menuLabel("Send", false),
					menuLabel("Receive", false),
					menuLabel("History", false),
					menuLabel("Settings", false),
					VSpacer{},
					Label{Text: "Share files\nwithout internet", TextColor: colMuted,
						Font: Font{Family: "Segoe UI", PointSize: 10}},
				},
			},
			// ---- Main column ----
			Composite{
				Layout: VBox{Margins: Margins{Left: 22, Top: 18, Right: 14, Bottom: 16},
					Spacing: 10},
				Children: []Widget{
					Label{Text: "Good to see you", TextColor: colNavy,
						Font: Font{Family: "Segoe UI", PointSize: 20, Bold: true}},
					Label{AssignTo: &deviceLabel, TextColor: colMuted,
						Font: Font{Family: "Segoe UI", PointSize: 10}},
					// Send / Receive cards (design: coral + blue)
					Composite{
						Layout: HBox{Spacing: 14},
						Children: []Widget{
							Composite{
								Background: SolidColorBrush{Color: colCoral},
								Layout: VBox{Margins: Margins{Left: 18, Top: 14,
									Right: 18, Bottom: 14}, Spacing: 4},
								Children: []Widget{
									Label{Text: "Send  ⬆", TextColor: colWhite,
										Font: Font{Family: "Segoe UI", PointSize: 18, Bold: true}},
									Label{Text: "Choose files or folders", TextColor: colWhite,
										Font: Font{Family: "Segoe UI", PointSize: 10}},
									PushButton{Text: "Choose Files",
										Font:      Font{Family: "Segoe UI", PointSize: 11, Bold: true},
										MinSize:   Size{Height: 36},
										OnClicked: chooseFiles},
								},
							},
							Composite{
								Background: SolidColorBrush{Color: colBlue},
								Layout: VBox{Margins: Margins{Left: 18, Top: 14,
									Right: 18, Bottom: 14}, Spacing: 4},
								Children: []Widget{
									Label{Text: "Receive  ⬇", TextColor: colWhite,
										Font: Font{Family: "Segoe UI", PointSize: 18, Bold: true}},
									Label{Text: "This PC is visible to nearby devices",
										TextColor: colWhite,
										Font:      Font{Family: "Segoe UI", PointSize: 10}},
									PushButton{Text: "Open Downloads Folder",
										Font:    Font{Family: "Segoe UI", PointSize: 11, Bold: true},
										MinSize: Size{Height: 36},
										OnClicked: func() {
											exec.Command("explorer", downloadDir()).Start()
										}},
								},
							},
						},
					},
					Label{AssignTo: &filesLabel, Text: "Drop files here — or click Choose Files above.",
						TextColor: colMuted, Font: Font{Family: "Segoe UI", PointSize: 10}},
					Label{Text: "Transfers", TextColor: colNavy,
						Font: Font{Family: "Segoe UI", PointSize: 13, Bold: true}},
					ProgressBar{AssignTo: &progress, MinValue: 0, MaxValue: 100,
						MinSize: Size{Height: 16}},
					Label{AssignTo: &statusLabel, Text: "Ready.",
						TextColor: colNavy, Font: Font{Family: "Segoe UI", PointSize: 10}},
					ListBox{AssignTo: &receivedList, MinSize: Size{Height: 84},
						Font: Font{Family: "Segoe UI", PointSize: 10},
						OnItemActivated: func() {
							i := receivedList.CurrentIndex()
							status.mu.Lock()
							names := append([]string{}, status.Received...)
							status.mu.Unlock()
							if i >= 0 && i < len(names) {
								exec.Command("explorer", "/select,",
									filepath.Join(downloadDir(), names[i])).Start()
							}
						}},
				},
			},
			// ---- Nearby devices column (design: right panel) ----
			Composite{
				MinSize: Size{Width: 250},
				MaxSize: Size{Width: 250},
				Layout: VBox{Margins: Margins{Left: 8, Top: 18, Right: 18, Bottom: 16},
					Spacing: 10},
				Children: []Widget{
					Label{Text: "Nearby devices", TextColor: colNavy,
						Font: Font{Family: "Segoe UI", PointSize: 14, Bold: true}},
					ListBox{AssignTo: &deviceList, MinSize: Size{Height: 190},
						Font:            Font{Family: "Segoe UI", PointSize: 11},
						OnItemActivated: sendSelected},
					PushButton{Text: "🔍 Search Nearby Devices",
						Font:      Font{Family: "Segoe UI", PointSize: 11, Bold: true},
						MinSize:   Size{Height: 40},
						OnClicked: search},
					PushButton{Text: "Send to Selected Device",
						Font:      Font{Family: "Segoe UI", PointSize: 11, Bold: true},
						MinSize:   Size{Height: 40},
						OnClicked: sendSelected},
					LineEdit{AssignTo: &ipEdit, CueBanner: "Or type device IP",
						Font: Font{Family: "Segoe UI", PointSize: 10}},
					PushButton{Text: "Send to IP",
						Font:    Font{Family: "Segoe UI", PointSize: 11},
						MinSize: Size{Height: 36},
						OnClicked: func() {
							sendTo(strings.TrimSpace(ipEdit.Text()))
						}},
				},
			},
		},
	}.Create()
	if err != nil {
		showMessage("Nova Share", "Nova Share could not open: "+err.Error())
		return
	}
	deviceLabel.SetText(fmt.Sprintf("This PC is visible as %s  •  IP: %s",
		deviceName, localIP()))
	refreshDevices()
	receivedList.SetModel([]string{"Nothing received yet — received files appear here. Double-click to open."})
	go func() {
		lastReceived := -1
		for {
			time.Sleep(500 * time.Millisecond)
			status.mu.Lock()
			msg, pct := status.Message, status.Percent
			received := append([]string{}, status.Received...)
			status.mu.Unlock()
			mw.Synchronize(func() {
				if msg != "" {
					statusLabel.SetText(msg)
				}
				progress.SetValue(pct)
				if len(received) != lastReceived {
					lastReceived = len(received)
					if len(received) == 0 {
						receivedList.SetModel([]string{
							"Nothing received yet — received files appear here. Double-click to open."})
					} else {
						receivedList.SetModel(received)
					}
				}
			})
		}
	}()
	search()
	mw.Run()
}
