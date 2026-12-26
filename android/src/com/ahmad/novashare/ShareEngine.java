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
    private String myDeviceName = "Android";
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
        myDeviceName = deviceName;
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
            if (hello != null && hello.equals("NOVASHARE_PING")) {
                out.write(("NOVASHARE_HERE " + b64(myDeviceName) + " Android\n")
                        .getBytes(StandardCharsets.UTF_8));
                out.flush();
                socket.close();
                return;
            }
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
            java.util.Set<String> found = java.util.Collections.synchronizedSet(
                    new java.util.HashSet<>());
            // 1) UDP broadcast, repeated (some routers drop the first packet)
            try (DatagramSocket socket = new DatagramSocket()) {
                socket.setBroadcast(true);
                socket.setSoTimeout(350);
                byte[] data = "NOVASHARE_DISCOVER".getBytes(StandardCharsets.UTF_8);
                List<InetAddress> targets = new ArrayList<>();
                targets.add(InetAddress.getByName("255.255.255.255"));
                for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                        if (ia.getBroadcast() != null) targets.add(ia.getBroadcast());
                    }
                }
                long end = System.currentTimeMillis() + 3000;
                long nextSend = 0;
                byte[] buf = new byte[512];
                while (System.currentTimeMillis() < end) {
                    if (System.currentTimeMillis() >= nextSend) {
                        for (InetAddress target : targets) {
                            try {
                                socket.send(new DatagramPacket(data, data.length, target, UDP_PORT));
                            } catch (Exception ignored) {}
                        }
                        nextSend = System.currentTimeMillis() + 700;
                    }
                    try {
                        DatagramPacket packet = new DatagramPacket(buf, buf.length);
                        socket.receive(packet);
                        String msg = new String(packet.getData(), 0, packet.getLength(),
                                StandardCharsets.UTF_8).trim();
                        if (msg.startsWith("NOVASHARE_HERE")) {
                            String[] parts = msg.split(" ");
                            String ip = packet.getAddress().getHostAddress();
                            if (found.add(ip)) {
                                listener.onDevice(unb64(parts[1]), ip,
                                        parts.length > 3 ? parts[3] : "Device");
                            }
                        }
                    } catch (java.net.SocketTimeoutException ignored) {
                    }
                }
            } catch (Exception ignored) {
            }
            // 2) Fallback: scan the local subnet for Nova Share receivers.
            //    This works even when the router blocks broadcast packets.
            String myIp = localIp();
            if (myIp != null && myIp.contains(".")) {
                String prefix = myIp.substring(0, myIp.lastIndexOf('.') + 1);
                java.util.concurrent.ExecutorService pool =
                        java.util.concurrent.Executors.newFixedThreadPool(48);
                java.util.concurrent.CountDownLatch latch =
                        new java.util.concurrent.CountDownLatch(254);
                for (int i = 1; i <= 254; i++) {
                    final String ip = prefix + i;
                    pool.execute(() -> {
                        try {
                            if (!ip.equals(myIp) && !found.contains(ip)) {
                                try (Socket probe = new Socket()) {
                                    probe.connect(new java.net.InetSocketAddress(ip, TCP_PORT), 350);
                                    probe.setSoTimeout(600);
                                    OutputStream out = probe.getOutputStream();
                                    out.write("NOVASHARE_PING\n".getBytes(StandardCharsets.UTF_8));
                                    out.flush();
                                    String reply = readLine(
                                            new BufferedInputStream(probe.getInputStream()));
                                    if (reply != null && reply.startsWith("NOVASHARE_HERE")) {
                                        String[] parts = reply.split(" ");
                                        if (found.add(ip)) {
                                            listener.onDevice(unb64(parts[1]), ip,
                                                    parts.length > 2 ? parts[2] : "Device");
                                        }
                                    }
                                } catch (Exception ignored) {}
                            }
                        } finally {
                            latch.countDown();
                        }
                    });
                }
                try { latch.await(6, java.util.concurrent.TimeUnit.SECONDS); }
                catch (Exception ignored) {}
                pool.shutdownNow();
            }
            listener.onEvent(found.isEmpty()
                    ? "No device found — open Nova Share on the other device, "
                            + "keep both on the same Wi-Fi/hotspot, then search again"
                    : "Search finished");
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
