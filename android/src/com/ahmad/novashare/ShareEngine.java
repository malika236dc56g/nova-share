package com.ahmad.novashare;

import android.util.Base64;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Nova Share transfer engine. Same wire protocol as the Windows app:
 *  - Discovery: UDP 8898 "NOVASHARE_DISCOVER" -> "NOVASHARE_HERE name64 port platform"
 *  - Transfer:  TCP 8899, "NOVASHARE1 name64", then per file
 *               "FILE size name64" + raw bytes, receiver replies "OK".
 */
public class ShareEngine {
    public static final int TCP_PORT = 8899;
    public static final int UDP_PORT = 8898;

    public interface Listener {
        void onEvent(String message);
        void onProgress(String fileName, long done, long total, boolean receiving);
        void onFileDone(String fileName, boolean receiving);
        void onDevice(String name, String ip, String platform);
    }

    public interface FileSink {
        OutputStream open(String fileName) throws IOException;
    }

    public static class OutFile {
        public String name;
        public long size;
        public InputStream stream;
        public OutFile(String name, long size, InputStream stream) {
            this.name = name; this.size = size; this.stream = stream;
        }
    }

    private final Listener listener;
    private volatile boolean receiving = false;
    private ServerSocket server;
    private Thread discoveryResponder;
    private volatile boolean responderOn = false;

    public ShareEngine(Listener listener) {
        this.listener = listener;
    }

    private static String b64(String s) {
        return Base64.encodeToString(s.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP);
    }

    private static String unb64(String s) {
        try {
            return new String(Base64.decode(s, Base64.NO_WRAP), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return s;
        }
    }

    public static String localIp() {
        try {
            List<NetworkInterface> ifaces = Collections.list(NetworkInterface.getNetworkInterfaces());
            String fallback = null;
            for (NetworkInterface ni : ifaces) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress addr : Collections.list(ni.getInetAddresses())) {
                    if (addr instanceof Inet4Address) {
                        String ip = addr.getHostAddress();
                        if (ni.getName().startsWith("wlan") || ni.getName().startsWith("ap")) return ip;
                        if (fallback == null) fallback = ip;
                    }
                }
            }
            return fallback;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------------- Receiving ----------------
    public void startReceiving(String deviceName, FileSink sink) {
        if (receiving) return;
        receiving = true;
        startDiscoveryResponder(deviceName);
        new Thread(() -> {
            try {
                server = new ServerSocket(TCP_PORT);
                listener.onEvent("Ready to receive");
                while (receiving) {
                    Socket socket = server.accept();
                    new Thread(() -> handleIncoming(socket, sink)).start();
                }
            } catch (IOException e) {
                if (receiving) listener.onEvent("Receive error: " + e.getMessage());
            }
        }).start();
    }

    public void stopReceiving() {
        receiving = false;
        responderOn = false;
        try { if (server != null) server.close(); } catch (Exception ignored) {}
    }

    public boolean isReceiving() { return receiving; }

    private void handleIncoming(Socket socket, FileSink sink) {
        try {
            InputStream in = new BufferedInputStream(socket.getInputStream(), 65536);
            OutputStream out = socket.getOutputStream();
            String hello = readLine(in);
            if (hello == null || !hello.startsWith("NOVASHARE1")) { socket.close(); return; }
            String sender = unb64(hello.split(" ")[1]);
            listener.onEvent("Connected: " + sender);
            String line;
            while ((line = readLine(in)) != null) {
                if (line.equals("DONE")) break;
                if (!line.startsWith("FILE ")) continue;
                String[] parts = line.split(" ");
                long size = Long.parseLong(parts[1]);
                String name = sanitize(unb64(parts[2]));
                listener.onEvent("Receiving " + name + " from " + sender);
                OutputStream fileOut = new BufferedOutputStream(sink.open(name), 65536);
                byte[] buffer = new byte[65536];
                long done = 0;
                while (done < size) {
                    int read = in.read(buffer, 0, (int) Math.min(buffer.length, size - done));
                    if (read < 0) throw new IOException("Connection lost");
                    fileOut.write(buffer, 0, read);
                    done += read;
                    listener.onProgress(name, done, size, true);
                }
                fileOut.flush();
                fileOut.close();
                out.write("OK\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
                listener.onFileDone(name, true);
            }
            listener.onEvent("All files received from " + sender);
            socket.close();
        } catch (Exception e) {
            listener.onEvent("Receive failed: " + e.getMessage());
        }
    }

    private static String sanitize(String name) {
        String clean = name.replaceAll("[\\\\/:*?\"<>|]", "_");
        return clean.isEmpty() ? "file" : clean;
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        int c;
        while ((c = in.read()) >= 0) {
            if (c == '\n') return sb.toString().trim();
            sb.append((char) c);
            if (sb.length() > 8192) throw new IOException("Line too long");
        }
        return sb.length() == 0 ? null : sb.toString().trim();
    }

    // ---------------- Discovery ----------------
    private void startDiscoveryResponder(String deviceName) {
        if (responderOn) return;
        responderOn = true;
        discoveryResponder = new Thread(() -> {
            try (DatagramSocket socket = new DatagramSocket(UDP_PORT)) {
                socket.setBroadcast(true);
                byte[] buf = new byte[512];
                while (responderOn) {
                    DatagramPacket packet = new DatagramPacket(buf, buf.length);
                    socket.receive(packet);
                    String msg = new String(packet.getData(), 0, packet.getLength(),
                            StandardCharsets.UTF_8).trim();
                    if (msg.equals("NOVASHARE_DISCOVER")) {
                        String reply = "NOVASHARE_HERE " + b64(deviceName)
                                + " " + TCP_PORT + " Android";
                        byte[] data = reply.getBytes(StandardCharsets.UTF_8);
                        socket.send(new DatagramPacket(data, data.length,
                                packet.getAddress(), packet.getPort()));
                    }
                }
            } catch (Exception ignored) {
            }
            responderOn = false;
        });
        discoveryResponder.start();
    }

    public void discover() {
        new Thread(() -> {
            try (DatagramSocket socket = new DatagramSocket()) {
                socket.setBroadcast(true);
                socket.setSoTimeout(400);
                byte[] data = "NOVASHARE_DISCOVER".getBytes(StandardCharsets.UTF_8);
                List<InetAddress> targets = new ArrayList<>();
                targets.add(InetAddress.getByName("255.255.255.255"));
                for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                        if (ia.getBroadcast() != null) targets.add(ia.getBroadcast());
                    }
                }
                for (InetAddress target : targets) {
                    try {
                        socket.send(new DatagramPacket(data, data.length, target, UDP_PORT));
                    } catch (Exception ignored) {}
                }
                long end = System.currentTimeMillis() + 3500;
                byte[] buf = new byte[512];
                java.util.Set<String> seen = new java.util.HashSet<>();
                while (System.currentTimeMillis() < end) {
                    try {
                        DatagramPacket packet = new DatagramPacket(buf, buf.length);
                        socket.receive(packet);
                        String msg = new String(packet.getData(), 0, packet.getLength(),
                                StandardCharsets.UTF_8).trim();
                        if (msg.startsWith("NOVASHARE_HERE")) {
                            String[] parts = msg.split(" ");
                            String ip = packet.getAddress().getHostAddress();
                            if (seen.add(ip)) {
                                listener.onDevice(unb64(parts[1]), ip,
                                        parts.length > 3 ? parts[3] : "Device");
                            }
                        }
                    } catch (java.net.SocketTimeoutException ignored) {
                    }
                }
                listener.onEvent("Search finished");
            } catch (Exception e) {
                listener.onEvent("Search failed: " + e.getMessage());
            }
        }).start();
    }

    // ---------------- Sending ----------------
    public void sendFiles(String ip, String deviceName, List<OutFile> files) {
        new Thread(() -> {
            try (Socket socket = new Socket()) {
                socket.connect(new java.net.InetSocketAddress(ip, TCP_PORT), 8000);
                OutputStream out = new BufferedOutputStream(socket.getOutputStream(), 65536);
                InputStream in = socket.getInputStream();
                out.write(("NOVASHARE1 " + b64(deviceName) + "\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.flush();
                for (OutFile file : files) {
                    listener.onEvent("Sending " + file.name);
                    out.write(("FILE " + file.size + " " + b64(file.name) + "\n")
                            .getBytes(StandardCharsets.UTF_8));
                    byte[] buffer = new byte[65536];
                    long done = 0;
                    int read;
                    InputStream fileIn = new BufferedInputStream(file.stream, 65536);
                    while ((read = fileIn.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                        done += read;
                        listener.onProgress(file.name, done, file.size, false);
                    }
                    fileIn.close();
                    out.flush();
                    readLine(in); // OK
                    listener.onFileDone(file.name, false);
                }
                out.write("DONE\n".getBytes(StandardCharsets.UTF_8));
                out.flush();
                listener.onEvent("All files sent successfully");
            } catch (Exception e) {
                listener.onEvent("Send failed: " + e.getMessage()
                        + " — make sure the other device is on Receive");
            }
        }).start();
    }
}
