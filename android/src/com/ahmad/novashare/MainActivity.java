package com.ahmad.novashare;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity implements ShareEngine.Listener {
    private static final int PICK_FILES = 42;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private ShareEngine engine;
    private String deviceName;

    private LinearLayout homeLayout, sendLayout, receiveLayout;
    private TextView statusView, receiveStatus, sendStatus, selectedInfo;
    private LinearLayout deviceList, progressList, receivedList;
    private ProgressBar progressBar;
    private TextView progressLabel;
    private final List<Uri> selectedFiles = new ArrayList<>();
    private long transferStart = 0;
    private Uri lastReceivedUri;
    private TextView hotspotInfo;
    private android.net.wifi.WifiManager.LocalOnlyHotspotReservation hotspotReservation;
    private final java.util.Map<String, String> receivedUris =
            new java.util.HashMap<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        deviceName = getSharedPreferences("novashare", MODE_PRIVATE)
                .getString("deviceName", Build.MODEL);
        engine = new ShareEngine(this);
        buildUi();
        showHome();
        // Always visible to nearby devices, not only on the Receive screen.
        try {
            android.net.wifi.WifiManager wifi =
                    (android.net.wifi.WifiManager) getApplicationContext()
                            .getSystemService(WIFI_SERVICE);
            if (wifi != null) {
                android.net.wifi.WifiManager.MulticastLock lock =
                        wifi.createMulticastLock("novashare");
                lock.setReferenceCounted(true);
                lock.acquire();
            }
        } catch (Exception ignored) {}
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{
                    "android.permission.NEARBY_WIFI_DEVICES"}, 9);
        }
        engine.startReceiving(deviceName, this::openReceivedFile);
    }

    // ---------------- UI helpers ----------------
    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable gradient(int[] colors, float radiusDp) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR, colors);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    private TextView label(String text, float size, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        return t;
    }

    private LinearLayout screen() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(22), dp(20), dp(26));
        return layout;
    }

    private View bigCard(String title, String subtitle, int[] colors, String icon,
                         View.OnClickListener click) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(22), dp(24), dp(22), dp(24));
        card.setBackground(gradient(colors, 28));
        card.setElevation(dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(8));
        card.setLayoutParams(lp);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(label(title, 26, Color.WHITE, true));
        TextView sub = label(subtitle, 14, Color.argb(220, 255, 255, 255), false);
        sub.setPadding(0, dp(4), 0, 0);
        texts.addView(sub);
        card.addView(texts);
        TextView badge = label(icon, 26, Color.WHITE, true);
        badge.setGravity(Gravity.CENTER);
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(Color.argb(55, 255, 255, 255));
        badge.setBackground(circle);
        badge.setLayoutParams(new LinearLayout.LayoutParams(dp(62), dp(62)));
        card.addView(badge);
        card.setOnClickListener(click);
        return card;
    }

    private Button pillButton(String text, int[] colors) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(16);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(Color.WHITE);
        b.setAllCaps(false);
        b.setBackground(gradient(colors, 30));
        b.setElevation(dp(6));
        b.setPadding(dp(12), dp(14), dp(12), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(8));
        b.setLayoutParams(lp);
        return b;
    }

    private Button backButton(View.OnClickListener click) {
        Button b = pillButton("‹  Back", new int[]{Color.parseColor("#1B1440"),
                Color.parseColor("#1B1440")});
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, dp(14));
        b.setLayoutParams(lp);
        b.setOnClickListener(click);
        return b;
    }

    private void buildUi() {
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.setBackgroundColor(Color.parseColor("#F4F2FB"));

        // ---------- Home ----------
        ScrollView homeScroll = new ScrollView(this);
        homeLayout = screen();
        TextView title = label("✦ Nova Share", 34, Color.parseColor("#1B1440"), true);
        homeLayout.addView(title);
        TextView tagline = label("Share files without internet", 15,
                Color.parseColor("#7A7396"), false);
        tagline.setPadding(0, dp(6), 0, dp(18));
        homeLayout.addView(tagline);
        homeLayout.addView(bigCard("Send", "Pick files and share",
                new int[]{Color.parseColor("#FF5A76"), Color.parseColor("#FF9A5A")},
                "↑", v -> showSend()));
        homeLayout.addView(bigCard("Receive", "Let others find you",
                new int[]{Color.parseColor("#4A3AFF"), Color.parseColor("#2EA6FF")},
                "↓", v -> showReceive()));
        statusView = label("", 14, Color.parseColor("#1B1440"), true);
        statusView.setGravity(Gravity.CENTER);
        statusView.setPadding(dp(8), dp(16), dp(8), dp(4));
        homeLayout.addView(statusView);
        Button rename = pillButton("Device name: " + deviceName,
                new int[]{Color.parseColor("#1B1440"), Color.parseColor("#1B1440")});
        rename.setOnClickListener(v -> renameDevice(rename));
        homeLayout.addView(rename);
        TextView note = label("Both devices must be on the same Wi-Fi, or turn on "
                + "one phone's hotspot and connect the other device to it. "
                + "Works with the Nova Share Windows app too.",
                12.5f, Color.parseColor("#7A7396"), false);
        note.setGravity(Gravity.CENTER);
        note.setPadding(dp(14), dp(14), dp(14), 0);
        homeLayout.addView(note);
        TextView recentTitle = label("Recent", 20, Color.parseColor("#1B1440"), true);
        recentTitle.setPadding(0, dp(22), 0, dp(6));
        homeLayout.addView(recentTitle);
        recentList = new LinearLayout(this);
        recentList.setOrientation(LinearLayout.VERTICAL);
        homeLayout.addView(recentList);
        refreshRecent();
        homeScroll.addView(homeLayout);
        root.addView(homeScroll);
        this.homeScroll = homeScroll;

        // ---------- Send ----------
        ScrollView sendScroll = new ScrollView(this);
        sendLayout = screen();
        sendLayout.addView(backButton(v -> showHome()));
        sendLayout.addView(label("Choose files", 32, Color.parseColor("#1B1440"), true));
        selectedInfo = label("Photos, videos, apps, music, documents", 14,
                Color.parseColor("#7A7396"), false);
        selectedInfo.setPadding(0, dp(6), 0, dp(10));
        sendLayout.addView(selectedInfo);
        fileList = new LinearLayout(this);
        fileList.setOrientation(LinearLayout.VERTICAL);
        sendLayout.addView(fileList);
        Button pick = pillButton("Choose Files",
                new int[]{Color.parseColor("#FF5A76"), Color.parseColor("#FF5A76")});
        pick.setOnClickListener(v -> pickFiles());
        sendLayout.addView(pick);
        Button find = pillButton("Find a Device",
                new int[]{Color.parseColor("#1B1440"), Color.parseColor("#1B1440")});
        find.setOnClickListener(v -> showDevices());
        sendLayout.addView(find);
        sendStatus = label("", 14, Color.parseColor("#1B1440"), true);
        sendStatus.setPadding(0, dp(10), 0, dp(6));
        sendLayout.addView(sendStatus);
        sendScroll.addView(sendLayout);
        root.addView(sendScroll);
        this.sendScroll = sendScroll;

        // ---------- Find a device (dark radar, like design) ----------
        ScrollView deviceScrollView = new ScrollView(this);
        deviceScrollView.setBackgroundColor(Color.parseColor("#17103A"));
        deviceLayout = screen();
        deviceLayout.addView(backButton(v -> showSend()));
        deviceLayout.addView(label("Find a device", 32, Color.WHITE, true));
        TextView deviceSub = label("Keep both devices on the same Wi-Fi or hotspot",
                14, Color.parseColor("#B9B2D9"), false);
        deviceSub.setPadding(0, dp(6), 0, dp(8));
        deviceLayout.addView(deviceSub);
        TextView radar = label("◎", 120, Color.parseColor("#FF5A76"), true);
        radar.setGravity(Gravity.CENTER);
        deviceLayout.addView(radar);
        TextView you = label("You • " + deviceName, 14, Color.WHITE, true);
        you.setGravity(Gravity.CENTER);
        you.setPadding(0, 0, 0, dp(14));
        deviceLayout.addView(you);
        deviceList = new LinearLayout(this);
        deviceList.setOrientation(LinearLayout.VERTICAL);
        deviceLayout.addView(deviceList);
        Button searchAgain = pillButton("Search Again",
                new int[]{Color.parseColor("#FF5A76"), Color.parseColor("#FF5A76")});
        searchAgain.setOnClickListener(v -> {
            deviceList.removeAllViews();
            sendStatus.setText("Searching for nearby devices...");
            engine.discover();
        });
        deviceLayout.addView(searchAgain);
        Button manual = pillButton("Enter IP Manually",
                new int[]{Color.parseColor("#3B2578"), Color.parseColor("#241254")});
        manual.setOnClickListener(v -> askIp());
        deviceLayout.addView(manual);
        progressList = new LinearLayout(this);
        progressList.setOrientation(LinearLayout.VERTICAL);
        progressList.setGravity(Gravity.CENTER_HORIZONTAL);
        progressList.setPadding(0, dp(14), 0, 0);
        sendRing = new RingView(this);
        sendRing.setLayoutParams(new LinearLayout.LayoutParams(dp(210), dp(210)));
        sendRing.setVisibility(View.GONE);
        progressList.addView(sendRing);
        progressLabel = label("", 15, Color.WHITE, true);
        progressLabel.setGravity(Gravity.CENTER);
        progressList.addView(progressLabel);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        progressList.addView(progressBar);
        deviceLayout.addView(progressList);
        deviceScrollView.addView(deviceLayout);
        root.addView(deviceScrollView);
        this.deviceScroll = deviceScrollView;

        // ---------- Receive ----------
        ScrollView receiveScroll = new ScrollView(this);
        receiveLayout = screen();
        receiveLayout.addView(backButton(v -> showHome()));
        receiveLayout.addView(label("Receive", 32, Color.parseColor("#1B1440"), true));
        TextView receiveRadar = label("◎", 110, Color.parseColor("#4A3AFF"), true);
        receiveRadar.setGravity(Gravity.CENTER);
        receiveRadar.setPadding(0, dp(16), 0, dp(4));
        receiveLayout.addView(receiveRadar);
        receiveStatus = label("", 15, Color.parseColor("#1B1440"), true);
        receiveStatus.setGravity(Gravity.CENTER);
        receiveStatus.setPadding(dp(8), dp(8), dp(8), dp(10));
        receiveLayout.addView(receiveStatus);
        receiveRing = new RingView(this);
        receiveRing.setLayoutParams(new LinearLayout.LayoutParams(dp(210), dp(210)));
        receiveRing.setVisibility(View.GONE);
        LinearLayout ringRow = new LinearLayout(this);
        ringRow.setGravity(Gravity.CENTER);
        ringRow.addView(receiveRing);
        receiveLayout.addView(ringRow);
        receivedList = new LinearLayout(this);
        receivedList.setOrientation(LinearLayout.VERTICAL);
        receiveLayout.addView(receivedList);
        Button openFolder = pillButton("Open Downloads Folder",
                new int[]{Color.parseColor("#4A3AFF"), Color.parseColor("#2EA6FF")});
        openFolder.setOnClickListener(v -> openDownloadsFolder());
        receiveLayout.addView(openFolder);
        Button hotspot = pillButton("Create Hotspot — No Wi-Fi Needed",
                new int[]{Color.parseColor("#FF8A3D"), Color.parseColor("#FF4D6D")});
        hotspot.setOnClickListener(v -> startHotspot());
        receiveLayout.addView(hotspot);
        hotspotInfo = label("No Wi-Fi around? Tap Create Hotspot. This phone will "
                + "make its own network — connect the other phone or PC to it, "
                + "then search in Nova Share. No internet needed.",
                13, Color.parseColor("#5A5478"), false);
        hotspotInfo.setGravity(Gravity.CENTER);
        hotspotInfo.setPadding(dp(14), dp(12), dp(14), 0);
        receiveLayout.addView(hotspotInfo);
        TextView saveNote = label("Tap a received file to open it. "
                + "Files are saved in Downloads/NovaShare",
                12.5f, Color.parseColor("#7A7396"), false);
        saveNote.setGravity(Gravity.CENTER);
        saveNote.setPadding(dp(14), dp(16), dp(14), 0);
        receiveLayout.addView(saveNote);
        receiveScroll.addView(receiveLayout);
        root.addView(receiveScroll);
        this.receiveScroll = receiveScroll;

        setContentView(root);
    }

    private ScrollView homeScroll, sendScroll, receiveScroll, deviceScroll;
    private LinearLayout deviceLayout, fileList, recentList;
    private RingView sendRing, receiveRing;

    private void showOnly(ScrollView visible) {
        homeScroll.setVisibility(visible == homeScroll ? View.VISIBLE : View.GONE);
        sendScroll.setVisibility(visible == sendScroll ? View.VISIBLE : View.GONE);
        receiveScroll.setVisibility(visible == receiveScroll ? View.VISIBLE : View.GONE);
        if (deviceScroll != null) {
            deviceScroll.setVisibility(visible == deviceScroll ? View.VISIBLE : View.GONE);
        }
    }

    private void showDevices() {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, "Choose files first", Toast.LENGTH_LONG).show();
            pickFiles();
            return;
        }
        showOnly(deviceScroll);
        deviceList.removeAllViews();
        sendStatus.setText("Searching for nearby devices...");
        engine.discover();
    }

    private void showHome() {
        showOnly(homeScroll);
        String ip = ShareEngine.localIp();
        statusView.setText(ip == null ? "Connect to Wi-Fi or turn on hotspot"
                : "Your IP: " + ip);
    }

    private void showSend() {
        showOnly(sendScroll);
    }

    private void showReceive() {
        showOnly(receiveScroll);
        receivedList.removeAllViews();
        String ip = ShareEngine.localIp();
        receiveStatus.setText("Waiting as \"" + deviceName + "\""
                + (ip == null ? "\nConnect to Wi-Fi or turn on hotspot" : "\nIP: " + ip)
                + "\nAsk the sender to tap Send and choose this device.");
        engine.startReceiving(deviceName, this::openReceivedFile);
    }

    private void renameDevice(Button button) {
        EditText input = new EditText(this);
        input.setText(deviceName);
        new AlertDialog.Builder(this)
                .setTitle("Device Name")
                .setMessage("This name is shown to other devices.")
                .setView(input)
                .setPositiveButton("Save", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) {
                        deviceName = name;
                        getSharedPreferences("novashare", MODE_PRIVATE).edit()
                                .putString("deviceName", name).apply();
                        button.setText("Device name: " + name);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    // ---------------- Sending ----------------
    private void pickFiles() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        startActivityForResult(intent, PICK_FILES);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_FILES || resultCode != RESULT_OK || data == null) return;
        selectedFiles.clear();
        if (data.getClipData() != null) {
            for (int i = 0; i < data.getClipData().getItemCount(); i++) {
                selectedFiles.add(data.getClipData().getItemAt(i).getUri());
            }
        } else if (data.getData() != null) {
            selectedFiles.add(data.getData());
        }
        long total = 0;
        for (Uri uri : selectedFiles) total += fileSize(uri);
        selectedInfo.setText(selectedFiles.size() + " selection(s) • " + formatSize(total));
        fileList.removeAllViews();
        for (Uri uri : selectedFiles) {
            fileList.addView(fileRow(fileName(uri), formatSize(fileSize(uri)), true));
        }
        sendStatus.setText("Tap Find a Device to send.");
    }

    private String fileName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) return cursor.getString(0);
        } catch (Exception ignored) {}
        return "file";
    }

    private long fileSize(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) {
                return cursor.getLong(0);
            }
        } catch (Exception ignored) {}
        return 0;
    }

    private View fileRow(String name, String info, boolean check) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setBackground(gradient(new int[]{Color.WHITE, Color.WHITE}, 22));
        row.setElevation(dp(3));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(5), 0, dp(5));
        row.setLayoutParams(lp);
        String ext = name.contains(".")
                ? name.substring(name.lastIndexOf('.') + 1).toUpperCase(Locale.US) : "FILE";
        if (ext.length() > 4) ext = ext.substring(0, 4);
        TextView chip = label(ext, 12, Color.WHITE, true);
        chip.setGravity(Gravity.CENTER);
        int chipColor = ext.equals("MP4") || ext.equals("MOV") ? Color.parseColor("#5B3DF5")
                : ext.equals("PDF") ? Color.parseColor("#22C58B")
                : ext.equals("APK") ? Color.parseColor("#2EA6FF")
                : ext.equals("MP3") ? Color.parseColor("#FF9A5A")
                : Color.parseColor("#FF5A76");
        chip.setBackground(gradient(new int[]{chipColor, chipColor}, 14));
        chip.setLayoutParams(new LinearLayout.LayoutParams(dp(54), dp(54)));
        row.addView(chip);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(14), 0, 0, 0);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(label(name, 16, Color.parseColor("#1B1440"), true));
        texts.addView(label(info, 13, Color.parseColor("#7A7396"), false));
        row.addView(texts);
        if (check) {
            TextView tick = label("✓", 16, Color.WHITE, true);
            tick.setGravity(Gravity.CENTER);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(Color.parseColor("#22C58B"));
            tick.setBackground(circle);
            tick.setLayoutParams(new LinearLayout.LayoutParams(dp(30), dp(30)));
            row.addView(tick);
        }
        return row;
    }

    private void addRecent(String name, String info) {
        android.content.SharedPreferences prefs =
                getSharedPreferences("novashare", MODE_PRIVATE);
        String old = prefs.getString("recent", "");
        String updated = name + "|" + info + "\n" + old;
        String[] lines = updated.split("\n");
        StringBuilder kept = new StringBuilder();
        for (int i = 0; i < Math.min(6, lines.length); i++) {
            if (!lines[i].isEmpty()) kept.append(lines[i]).append("\n");
        }
        prefs.edit().putString("recent", kept.toString()).apply();
        refreshRecent();
    }

    private void refreshRecent() {
        if (recentList == null) return;
        recentList.removeAllViews();
        String recent = getSharedPreferences("novashare", MODE_PRIVATE)
                .getString("recent", "");
        if (recent.isEmpty()) {
            recentList.addView(label("No transfers yet", 14,
                    Color.parseColor("#7A7396"), false));
            return;
        }
        for (String line : recent.split("\n")) {
            String[] parts = line.split("\\|", 2);
            if (parts.length == 2) {
                View row = fileRow(parts[0], parts[1], true);
                String uriText = getSharedPreferences("novashare", MODE_PRIVATE)
                        .getString("uri_" + parts[0], null);
                row.setOnClickListener(v -> openFile(parts[0], uriText));
                recentList.addView(row);
            }
        }
    }

    private void askIp() {
        EditText input = new EditText(this);
        input.setHint("Receiver IP, for example 192.168.1.5");
        new AlertDialog.Builder(this)
                .setTitle("Send to IP")
                .setMessage("Enter the IP shown on the receiving device.")
                .setView(input)
                .setPositiveButton("Send", (d, w) -> {
                    String ip = input.getText().toString().trim();
                    if (!ip.isEmpty()) sendTo(ip);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void sendTo(String ip) {
        if (selectedFiles.isEmpty()) {
            Toast.makeText(this, "Choose files first", Toast.LENGTH_LONG).show();
            pickFiles();
            return;
        }
        List<ShareEngine.OutFile> files = new ArrayList<>();
        try {
            for (Uri uri : selectedFiles) {
                files.add(new ShareEngine.OutFile(fileName(uri), fileSize(uri),
                        getContentResolver().openInputStream(uri)));
            }
        } catch (Exception e) {
            Toast.makeText(this, "Cannot open file: " + e.getMessage(),
                    Toast.LENGTH_LONG).show();
            return;
        }
        transferStart = System.currentTimeMillis();
        progressBar.setVisibility(View.VISIBLE);
        progressBar.setProgress(0);
        engine.sendFiles(ip, deviceName, files);
    }

    // ---------------- Receiving storage ----------------
    private OutputStream openReceivedFile(String name) throws IOException {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Downloads.DISPLAY_NAME, name);
            values.put(MediaStore.Downloads.RELATIVE_PATH, "Download/NovaShare");
            Uri uri = getContentResolver().insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri != null) {
                OutputStream out = getContentResolver().openOutputStream(uri);
                if (out != null) {
                    lastReceivedUri = uri;
                    receivedUris.put(name, uri.toString());
                    return out;
                }
            }
        }
        File dir = new File(getExternalFilesDir(null), "NovaShare");
        if (!dir.exists()) dir.mkdirs();
        return new FileOutputStream(new File(dir, name));
    }

    // Zapya-style: the app creates its own hotspot, so no existing
    // Wi-Fi network or internet is needed at all.
    private void startHotspot() {
        if (Build.VERSION.SDK_INT < 26) {
            Toast.makeText(this, "Hotspot needs Android 8 or newer",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    android.Manifest.permission.ACCESS_FINE_LOCATION}, 11);
            Toast.makeText(this, "Allow location permission, then tap Create Hotspot again",
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (hotspotReservation != null) {
            hotspotReservation.close();
            hotspotReservation = null;
            hotspotInfo.setText("Hotspot stopped.");
            return;
        }
        try {
            android.net.wifi.WifiManager wifi =
                    (android.net.wifi.WifiManager) getApplicationContext()
                            .getSystemService(WIFI_SERVICE);
            hotspotInfo.setText("Creating hotspot...");
            wifi.startLocalOnlyHotspot(
                    new android.net.wifi.WifiManager.LocalOnlyHotspotCallback() {
                        @Override
                        public void onStarted(
                                android.net.wifi.WifiManager.LocalOnlyHotspotReservation r) {
                            hotspotReservation = r;
                            String ssid = "", pass = "";
                            try {
                                if (Build.VERSION.SDK_INT >= 30) {
                                    android.net.wifi.SoftApConfiguration config =
                                            r.getSoftApConfiguration();
                                    ssid = config.getSsid();
                                    pass = config.getPassphrase();
                                } else {
                                    android.net.wifi.WifiConfiguration config =
                                            r.getWifiConfiguration();
                                    ssid = config.SSID;
                                    pass = config.preSharedKey;
                                }
                            } catch (Exception ignored) {}
                            final String text = "Hotspot is ON — no Wi-Fi or internet needed.\n"
                                    + "On the other phone or PC, connect to Wi-Fi network:\n"
                                    + ssid + "\nPassword: " + pass
                                    + "\nThen open Nova Share there and tap Search. "
                                    + "Tap Create Hotspot again to stop it.";
                            runOnUiThread(() -> hotspotInfo.setText(text));
                        }

                        @Override
                        public void onFailed(int reason) {
                            runOnUiThread(() -> hotspotInfo.setText(
                                    "Hotspot could not start (reason " + reason + "). "
                                    + "Turn Wi-Fi ON on this phone and try again, "
                                    + "or turn on the phone hotspot from Settings."));
                        }

                        @Override
                        public void onStopped() {
                            hotspotReservation = null;
                        }
                    }, new android.os.Handler(android.os.Looper.getMainLooper()));
        } catch (Exception e) {
            hotspotInfo.setText("Hotspot could not start: " + e.getMessage()
                    + ". Turn on the phone hotspot from Settings instead — "
                    + "no internet is needed.");
        }
    }

    private String mimeFor(String name) {
        String lower = name.toLowerCase(Locale.US);
        if (lower.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".zip")) return "application/zip";
        if (lower.endsWith(".txt")) return "text/plain";
        String mime = android.webkit.MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(lower.contains(".")
                        ? lower.substring(lower.lastIndexOf('.') + 1) : "");
        return mime != null ? mime : "*/*";
    }

    private void openFile(String name, String uriText) {
        if (uriText == null) {
            Toast.makeText(this, "Saved in Downloads/NovaShare/" + name,
                    Toast.LENGTH_LONG).show();
            openDownloadsFolder();
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(Uri.parse(uriText), mimeFor(name));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "No app can open this file. "
                    + "It is saved in Downloads/NovaShare/" + name,
                    Toast.LENGTH_LONG).show();
            openDownloadsFolder();
        }
    }

    private void openDownloadsFolder() {
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW);
            intent.setDataAndType(
                    android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    "vnd.android.document/directory");
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(android.app.DownloadManager
                        .ACTION_VIEW_DOWNLOADS));
            } catch (Exception ignored) {
                Toast.makeText(this, "Open your File Manager > Downloads > NovaShare",
                        Toast.LENGTH_LONG).show();
            }
        }
    }

    // ---------------- Engine callbacks ----------------
    @Override
    public void onEvent(String message) {
        ui.post(() -> {
            if (receiveScroll.getVisibility() == View.VISIBLE) {
                receiveStatus.setText(message);
            }
            if (sendScroll.getVisibility() == View.VISIBLE) {
                sendStatus.setText(message);
            }
            if (message.startsWith("All files")) {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    @Override
    public void onProgress(String fileName, long done, long total, boolean receiving) {
        ui.post(() -> {
            int pct = total > 0 ? (int) (done * 100 / total) : 0;
            long elapsed = Math.max(1, System.currentTimeMillis() - transferStart);
            String speed = formatSize(done * 1000 / elapsed) + "/s";
            String text = (receiving ? "Receiving " : "Sending ") + fileName
                    + "  •  " + pct + "%  •  " + speed;
            if (receiving) {
                if (transferStart == 0) transferStart = System.currentTimeMillis();
                receiveStatus.setText(text);
                receiveRing.setVisibility(View.VISIBLE);
                receiveRing.percent = pct;
                receiveRing.speed = speed;
                receiveRing.invalidate();
            } else {
                progressBar.setVisibility(View.VISIBLE);
                progressBar.setProgress(pct);
                progressLabel.setText(text);
                sendRing.setVisibility(View.VISIBLE);
                sendRing.percent = pct;
                sendRing.speed = speed;
                sendRing.invalidate();
            }
        });
    }

    @Override
    public void onFileDone(String fileName, boolean receiving) {
        ui.post(() -> {
            transferStart = System.currentTimeMillis();
            if (receiving) {
                View row = fileRow(fileName,
                        "Downloads/NovaShare/" + fileName + "  •  tap to open", true);
                String uriText = receivedUris.get(fileName);
                row.setOnClickListener(v -> openFile(fileName, uriText));
                receivedList.addView(row);
                addRecent(fileName, "Received • Downloads/NovaShare");
                if (uriText != null) {
                    getSharedPreferences("novashare", MODE_PRIVATE).edit()
                            .putString("uri_" + fileName, uriText).apply();
                }
            } else {
                progressLabel.setText("✓  " + fileName + " sent");
                addRecent(fileName, "Sent");
            }
        });
    }

    @Override
    public void onDevice(String name, String ip, String platform) {
        ui.post(() -> {
            if (ip.equals(ShareEngine.localIp())) return;
            String initials = name.length() >= 2
                    ? name.substring(0, 2).toUpperCase(Locale.US) : name.toUpperCase(Locale.US);
            int[][] palette = {{Color.parseColor("#5B3DF5"), Color.parseColor("#5B3DF5")},
                    {Color.parseColor("#22C58B"), Color.parseColor("#22C58B")},
                    {Color.parseColor("#FF9A5A"), Color.parseColor("#FF9A5A")},
                    {Color.parseColor("#2EA6FF"), Color.parseColor("#2EA6FF")}};
            View card = bigCard(name, platform + "  •  " + ip,
                    palette[Math.abs(name.hashCode()) % palette.length],
                    initials, v -> sendTo(ip));
            deviceList.addView(card);
            sendStatus.setText("Tap a device to send:");
        });
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) {
            return String.format(Locale.US, "%.1f MB", bytes / 1048576.0);
        }
        return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
    }

    @Override
    protected void onDestroy() {
        engine.stopReceiving();
        super.onDestroy();
    }
}
