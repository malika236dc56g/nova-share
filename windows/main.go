// Nova Share for Windows: send and receive files with the Nova Share
// Android app (or another PC) over the same Wi-Fi / hotspot. No internet.
package main

import (
	"bufio"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"mime/multipart"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	tcpPort = 8899
	udpPort = 8898
	uiPort  = 8897
)

var deviceName = hostname()

func hostname() string {
	h, err := os.Hostname()
	if err != nil || h == "" {
		return "Windows PC"
	}
	return h
}

func b64(s string) string { return base64.StdEncoding.EncodeToString([]byte(s)) }
func unb64(s string) string {
	data, err := base64.StdEncoding.DecodeString(s)
	if err != nil {
		return s
	}
	return string(data)
}

// ---------- shared status for the UI ----------
type Status struct {
	mu        sync.Mutex
	Message   string   `json:"message"`
	File      string   `json:"file"`
	Percent   int      `json:"percent"`
	Direction string   `json:"direction"`
	Received  []string `json:"received"`
	IP        string   `json:"ip"`
	Name      string   `json:"name"`
}

var status = &Status{Message: "Ready to receive", Received: []string{}}

func setStatus(message, file, direction string, percent int) {
	status.mu.Lock()
	defer status.mu.Unlock()
	if message != "" {
		status.Message = message
	}
	status.File = file
	status.Direction = direction
	status.Percent = percent
}

func addReceived(name string) {
	status.mu.Lock()
	defer status.mu.Unlock()
	status.Received = append([]string{name}, status.Received...)
}

func localIP() string {
	addrs, err := net.InterfaceAddrs()
	if err != nil {
		return ""
	}
	fallback := ""
	for _, addr := range addrs {
		ipNet, ok := addr.(*net.IPNet)
		if !ok || ipNet.IP.IsLoopback() {
			continue
		}
		ip := ipNet.IP.To4()
		if ip == nil {
			continue
		}
		if strings.HasPrefix(ip.String(), "192.168.") || strings.HasPrefix(ip.String(), "10.") {
			return ip.String()
		}
		if fallback == "" {
			fallback = ip.String()
		}
	}
	return fallback
}

func downloadDir() string {
	home, _ := os.UserHomeDir()
	dir := filepath.Join(home, "Downloads", "NovaShare")
	os.MkdirAll(dir, 0755)
	return dir
}

// ---------- receiving ----------
func startReceiver() {
	listener, err := net.Listen("tcp", fmt.Sprintf(":%d", tcpPort))
	if err != nil {
		setStatus("Receive port busy: "+err.Error(), "", "", 0)
		return
	}
	for {
		conn, err := listener.Accept()
		if err != nil {
			continue
		}
		go handleIncoming(conn)
	}
}

func handleIncoming(conn net.Conn) {
	defer conn.Close()
	reader := bufio.NewReaderSize(conn, 65536)
	hello, err := reader.ReadString('\n')
	if err == nil && strings.TrimSpace(hello) == "NOVASHARE_PING" {
		fmt.Fprintf(conn, "NOVASHARE_HERE %s Windows\n", b64(deviceName))
		return
	}
	if err != nil || !strings.HasPrefix(hello, "NOVASHARE1") {
		return
	}
	parts := strings.Fields(hello)
	sender := "Device"
	if len(parts) > 1 {
		sender = unb64(parts[1])
	}
	setStatus("Connected: "+sender, "", "receive", 0)
	for {
		line, err := reader.ReadString('\n')
		if err != nil {
			return
		}
		line = strings.TrimSpace(line)
		if line == "DONE" {
			setStatus("All files received from "+sender, "", "receive", 100)
			return
		}
		if !strings.HasPrefix(line, "FILE ") {
			continue
		}
		fields := strings.Fields(line)
		size, _ := strconv.ParseInt(fields[1], 10, 64)
		name := sanitize(unb64(fields[2]))
		path := uniquePath(filepath.Join(downloadDir(), name))
		file, err := os.Create(path)
		if err != nil {
			setStatus("Cannot save "+name+": "+err.Error(), name, "receive", 0)
			return
		}
		var done int64
		buffer := make([]byte, 65536)
		for done < size {
			toRead := int64(len(buffer))
			if size-done < toRead {
				toRead = size - done
			}
			n, err := reader.Read(buffer[:toRead])
			if n > 0 {
				file.Write(buffer[:n])
				done += int64(n)
				pct := 0
				if size > 0 {
					pct = int(done * 100 / size)
				}
				setStatus("Receiving from "+sender, name, "receive", pct)
			}
			if err != nil {
				file.Close()
				setStatus("Receive failed: "+err.Error(), name, "receive", 0)
				return
			}
		}
		file.Close()
		conn.Write([]byte("OK\n"))
		addReceived(filepath.Base(path))
		setStatus("Received "+name, name, "receive", 100)
	}
}

func sanitize(name string) string {
	replacer := strings.NewReplacer("\\", "_", "/", "_", ":", "_", "*", "_",
		"?", "_", "\"", "_", "<", "_", ">", "_", "|", "_")
	clean := replacer.Replace(name)
	if clean == "" {
		return "file"
	}
	return clean
}

func uniquePath(path string) string {
	if _, err := os.Stat(path); os.IsNotExist(err) {
		return path
	}
	ext := filepath.Ext(path)
	base := strings.TrimSuffix(path, ext)
	for i := 1; ; i++ {
		candidate := fmt.Sprintf("%s (%d)%s", base, i, ext)
		if _, err := os.Stat(candidate); os.IsNotExist(err) {
			return candidate
		}
	}
}

// ---------- discovery ----------
func startDiscoveryResponder() {
	addr := &net.UDPAddr{Port: udpPort}
	conn, err := net.ListenUDP("udp", addr)
	if err != nil {
		return
	}
	buffer := make([]byte, 512)
	for {
		n, remote, err := conn.ReadFromUDP(buffer)
		if err != nil {
			continue
		}
		if strings.TrimSpace(string(buffer[:n])) == "NOVASHARE_DISCOVER" {
			reply := fmt.Sprintf("NOVASHARE_HERE %s %d Windows", b64(deviceName), tcpPort)
			conn.WriteToUDP([]byte(reply), remote)
		}
	}
}

type Device struct {
	Name     string `json:"name"`
	IP       string `json:"ip"`
	Platform string `json:"platform"`
}

func discover() []Device {
	conn, err := net.ListenUDP("udp", &net.UDPAddr{Port: 0})
	if err != nil {
		return nil
	}
	defer conn.Close()
	targets := []string{"255.255.255.255"}
	ifaces, _ := net.Interfaces()
	for _, iface := range ifaces {
		addrs, _ := iface.Addrs()
		for _, addr := range addrs {
			ipNet, ok := addr.(*net.IPNet)
			if !ok || ipNet.IP.To4() == nil || ipNet.IP.IsLoopback() {
				continue
			}
			ip := ipNet.IP.To4()
			mask := ipNet.Mask
			broadcast := net.IPv4(ip[0]|^mask[0], ip[1]|^mask[1], ip[2]|^mask[2], ip[3]|^mask[3])
			targets = append(targets, broadcast.String())
		}
	}
	sendDiscover := func() {
		for _, target := range targets {
			conn.WriteToUDP([]byte("NOVASHARE_DISCOVER"),
				&net.UDPAddr{IP: net.ParseIP(target), Port: udpPort})
		}
	}
	sendDiscover()
	go func() {
		for i := 0; i < 3; i++ {
			time.Sleep(700 * time.Millisecond)
			sendDiscover()
		}
	}()
	devices := []Device{}
	seen := map[string]bool{}
	buffer := make([]byte, 512)
	deadline := time.Now().Add(3 * time.Second)
	for time.Now().Before(deadline) {
		conn.SetReadDeadline(time.Now().Add(400 * time.Millisecond))
		n, remote, err := conn.ReadFromUDP(buffer)
		if err != nil {
			continue
		}
		msg := strings.TrimSpace(string(buffer[:n]))
		if strings.HasPrefix(msg, "NOVASHARE_HERE") {
			fields := strings.Fields(msg)
			ip := remote.IP.String()
			if seen[ip] || ip == localIP() {
				continue
			}
			seen[ip] = true
			platform := "Device"
			if len(fields) > 3 {
				platform = fields[3]
			}
			devices = append(devices, Device{Name: unb64(fields[1]), IP: ip, Platform: platform})
		}
	}
	// Fallback: scan the local subnet (works when broadcast is blocked).
	myIP := localIP()
	if idx := strings.LastIndex(myIP, "."); idx > 0 {
		prefix := myIP[:idx+1]
		var mu sync.Mutex
		var wg sync.WaitGroup
		sem := make(chan struct{}, 48)
		for i := 1; i <= 254; i++ {
			ip := prefix + strconv.Itoa(i)
			if ip == myIP || seen[ip] {
				continue
			}
			wg.Add(1)
			go func(ip string) {
				defer wg.Done()
				sem <- struct{}{}
				defer func() { <-sem }()
				probe, err := net.DialTimeout("tcp",
					net.JoinHostPort(ip, strconv.Itoa(tcpPort)), 350*time.Millisecond)
				if err != nil {
					return
				}
				defer probe.Close()
				probe.SetDeadline(time.Now().Add(700 * time.Millisecond))
				probe.Write([]byte("NOVASHARE_PING\n"))
				reply, err := bufio.NewReader(probe).ReadString('\n')
				if err != nil || !strings.HasPrefix(reply, "NOVASHARE_HERE") {
					return
				}
				fields := strings.Fields(reply)
				mu.Lock()
				if !seen[ip] {
					seen[ip] = true
					platform := "Device"
					if len(fields) > 2 {
						platform = fields[2]
					}
					devices = append(devices, Device{
						Name: unb64(fields[1]), IP: ip, Platform: platform})
				}
				mu.Unlock()
			}(ip)
		}
		wg.Wait()
	}
	return devices
}

// ---------- sending ----------
func sendFiles(ip string, files []*multipart.FileHeader) error {
	conn, err := net.DialTimeout("tcp", net.JoinHostPort(ip, strconv.Itoa(tcpPort)),
		8*time.Second)
	if err != nil {
		return fmt.Errorf("cannot connect — make sure the other device is on Receive")
	}
	defer conn.Close()
	writer := bufio.NewWriterSize(conn, 65536)
	reader := bufio.NewReader(conn)
	fmt.Fprintf(writer, "NOVASHARE1 %s\n", b64(deviceName))
	writer.Flush()
	for _, header := range files {
		file, err := header.Open()
		if err != nil {
			return err
		}
		fmt.Fprintf(writer, "FILE %d %s\n", header.Size, b64(filepath.Base(header.Filename)))
		buffer := make([]byte, 65536)
		var done int64
		for {
			n, err := file.Read(buffer)
			if n > 0 {
				writer.Write(buffer[:n])
				done += int64(n)
				pct := 0
				if header.Size > 0 {
					pct = int(done * 100 / header.Size)
				}
				setStatus("Sending to "+ip, header.Filename, "send", pct)
			}
			if err == io.EOF {
				break
			}
			if err != nil {
				file.Close()
				return err
			}
		}
		file.Close()
		writer.Flush()
		reader.ReadString('\n') // OK
		setStatus("Sent "+header.Filename, header.Filename, "send", 100)
	}
	writer.WriteString("DONE\n")
	writer.Flush()
	setStatus("All files sent successfully", "", "send", 100)
	return nil
}

// ---------- web UI ----------
func main() {
	go startReceiver()
	go startDiscoveryResponder()

	mux := http.NewServeMux()
	mux.HandleFunc("/", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "text/html; charset=utf-8")
		io.WriteString(w, indexHTML)
	})
	mux.HandleFunc("/api/status", func(w http.ResponseWriter, r *http.Request) {
		status.mu.Lock()
		status.IP = localIP()
		status.Name = deviceName
		data, _ := json.Marshal(status)
		status.mu.Unlock()
		w.Header().Set("Content-Type", "application/json")
		w.Write(data)
	})
	mux.HandleFunc("/api/discover", func(w http.ResponseWriter, r *http.Request) {
		devices := discover()
		if devices == nil {
			devices = []Device{}
		}
		data, _ := json.Marshal(devices)
		w.Header().Set("Content-Type", "application/json")
		w.Write(data)
	})
	mux.HandleFunc("/api/open", func(w http.ResponseWriter, r *http.Request) {
		name := filepath.Base(r.URL.Query().Get("name"))
		path := filepath.Join(downloadDir(), name)
		if runtime.GOOS == "windows" {
			exec.Command("explorer", "/select,", path).Start()
		} else if runtime.GOOS == "darwin" {
			exec.Command("open", "-R", path).Start()
		} else {
			exec.Command("xdg-open", downloadDir()).Start()
		}
		io.WriteString(w, "opened")
	})
	mux.HandleFunc("/api/send", func(w http.ResponseWriter, r *http.Request) {
		r.ParseMultipartForm(64 << 20)
		ip := r.FormValue("ip")
		files := r.MultipartForm.File["files"]
		if ip == "" || len(files) == 0 {
			http.Error(w, "Choose files and a device first", 400)
			return
		}
		go func() {
			if err := sendFiles(ip, files); err != nil {
				setStatus("Send failed: "+err.Error(), "", "send", 0)
			}
		}()
		io.WriteString(w, "started")
	})

	url := fmt.Sprintf("http://localhost:%d", uiPort)
	openUI := func() {
		switch runtime.GOOS {
		case "windows":
			if err := exec.Command("rundll32", "url.dll,FileProtocolHandler", url).Start(); err != nil {
				exec.Command("cmd", "/c", "start", "", url).Start()
			}
		case "darwin":
			exec.Command("open", url).Start()
		default:
			exec.Command("xdg-open", url).Start()
		}
	}
	// If Nova Share is already running, just open its window again
	// instead of exiting silently (which looked like "not opening").
	listener, err := net.Listen("tcp", fmt.Sprintf("127.0.0.1:%d", uiPort))
	if err != nil {
		openUI()
		time.Sleep(500 * time.Millisecond)
		return
	}
	fmt.Println("==============================================")
	fmt.Println("  Nova Share is running")
	fmt.Println("  Open in your browser:", url)
	fmt.Println("  This PC:", deviceName, " IP:", localIP())
	fmt.Println("  Keep this window open while sharing files.")
	fmt.Println("==============================================")
	go func() {
		time.Sleep(600 * time.Millisecond)
		openUI()
	}()
	if err := http.Serve(listener, mux); err != nil {
		showMessage("Nova Share",
			"Nova Share could not start: "+err.Error()+
				"\nTry closing other copies and open it again.")
	}
}
