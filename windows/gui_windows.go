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

// Native Windows interface — no browser.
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
			names = append(names, fmt.Sprintf("%s  (%s • %s)", d.Name, d.Platform, d.IP))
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
						"device and keep both on the same Wi-Fi or hotspot.")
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
			walk.MsgBox(mw, "Nova Share", "First choose files with the Choose Files button.",
				walk.MsgBoxIconInformation)
			return
		}
		if ip == "" {
			walk.MsgBox(mw, "Nova Share", "Select a device from the list first.",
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

	err := MainWindow{
		AssignTo:   &mw,
		Title:      "Nova Share",
		MinSize:    Size{Width: 760, Height: 620},
		Size:       Size{Width: 820, Height: 680},
		Background: SolidColorBrush{Color: walk.RGB(244, 242, 251)},
		Layout:     VBox{Margins: Margins{Left: 24, Top: 20, Right: 24, Bottom: 20}, Spacing: 12},
		Children: []Widget{
			Label{Text: "✦ Nova Share", Font: Font{Family: "Segoe UI", PointSize: 26, Bold: true},
				TextColor: walk.RGB(27, 20, 64)},
			Label{AssignTo: &deviceLabel, Font: Font{Family: "Segoe UI", PointSize: 11},
				TextColor: walk.RGB(90, 84, 120)},
			Composite{
				Layout: HBox{Spacing: 12},
				Children: []Widget{
					PushButton{Text: "⬆  Choose Files to Send",
						Font: Font{Family: "Segoe UI", PointSize: 13, Bold: true},
						MinSize: Size{Height: 52}, OnClicked: chooseFiles},
					PushButton{Text: "🔍  Search Nearby Devices",
						Font: Font{Family: "Segoe UI", PointSize: 13, Bold: true},
						MinSize: Size{Height: 52}, OnClicked: search},
				},
			},
			Label{AssignTo: &filesLabel, Text: "No files selected yet.",
				Font: Font{Family: "Segoe UI", PointSize: 10}, TextColor: walk.RGB(90, 84, 120)},
			Label{Text: "Nearby devices (double-click a device to send)",
				Font: Font{Family: "Segoe UI", PointSize: 12, Bold: true},
				TextColor: walk.RGB(27, 20, 64)},
			ListBox{AssignTo: &deviceList, MinSize: Size{Height: 130},
				Font: Font{Family: "Segoe UI", PointSize: 12},
				OnItemActivated: func() {
					i := deviceList.CurrentIndex()
					if i >= 0 && i < len(devices) {
						sendTo(devices[i].IP)
					}
				}},
			Composite{
				Layout: HBox{Spacing: 12},
				Children: []Widget{
					PushButton{Text: "Send to Selected Device",
						Font: Font{Family: "Segoe UI", PointSize: 12, Bold: true},
						MinSize: Size{Height: 44},
						OnClicked: func() {
							i := deviceList.CurrentIndex()
							if i >= 0 && i < len(devices) {
								sendTo(devices[i].IP)
							} else {
								sendTo("")
							}
						}},
					LineEdit{AssignTo: &ipEdit, CueBanner: "Or type device IP, e.g. 192.168.1.5",
						Font: Font{Family: "Segoe UI", PointSize: 11}},
					PushButton{Text: "Send to IP",
						Font: Font{Family: "Segoe UI", PointSize: 12},
						MinSize: Size{Height: 44},
						OnClicked: func() { sendTo(strings.TrimSpace(ipEdit.Text())) }},
				},
			},
			ProgressBar{AssignTo: &progress, MinValue: 0, MaxValue: 100, MinSize: Size{Height: 18}},
			Label{AssignTo: &statusLabel, Text: "Ready.",
				Font: Font{Family: "Segoe UI", PointSize: 11}, TextColor: walk.RGB(27, 20, 64)},
			Label{Text: "Received files (double-click to open in file manager)",
				Font: Font{Family: "Segoe UI", PointSize: 12, Bold: true},
				TextColor: walk.RGB(27, 20, 64)},
			ListBox{AssignTo: &receivedList, MinSize: Size{Height: 110},
				Font: Font{Family: "Segoe UI", PointSize: 11},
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
			PushButton{Text: "Open Downloads Folder",
				Font: Font{Family: "Segoe UI", PointSize: 11}, MinSize: Size{Height: 40},
				OnClicked: func() { exec.Command("explorer", downloadDir()).Start() }},
		},
	}.Create()
	if err != nil {
		showMessage("Nova Share", "Nova Share could not open: "+err.Error())
		return
	}
	deviceLabel.SetText(fmt.Sprintf("Share files without internet  •  This PC: %s  •  IP: %s  •  Visible to nearby devices",
		deviceName, localIP()))
	refreshDevices()
	receivedList.SetModel([]string{"Nothing received yet — files you receive appear here."})
	// Live status + progress + received list.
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
							"Nothing received yet — files you receive appear here."})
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
