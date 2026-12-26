# Nova Share — Send files without internet

Zapya-style file sharing for **Android** and **Windows**, in English,
with the supplied modern design (light lavender theme, coral Send,
blue Receive, dark radar device finder, pink progress ring).

## Android (NovaShare.apk)
- **Send**: choose files, tap Find a Device, tap a nearby device
- **Receive**: let others find you; files save to Downloads/NovaShare
- Recent transfers, device name, manual IP fallback

## Windows (NovaShare-Setup.exe / NovaShare.exe)
- Sidebar app UI opens in the browser: Send, Receive, drop files,
  nearby devices, transfers
- Received files save to Downloads/NovaShare

Both devices must be on the same Wi-Fi, or connect one device to the
other's hotspot. Android ↔ Windows ↔ Android all work together.

## Protocol
- Discovery: UDP 8898 `NOVASHARE_DISCOVER` → `NOVASHARE_HERE ...`
- Transfer: TCP 8899, `NOVASHARE1`, then `FILE size name` + raw bytes,
  receiver replies `OK` per file.

## Rebuild
- Android: `cd android && bash build.sh` (JDK 17 + Android SDK 34)
- Windows: `cd windows && GOOS=windows go build -o NovaShare.exe .`
  then `makensis installer.nsi` for the installer.
