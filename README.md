# Link Lab + Kithe Link

**Kithe Link** (`kithe-link/`, package `com.kithe.link`) — the reusable connection piece for Kithe apps
(Nightlife's MC console and the bar games). Every enabled link runs at once; each peer is reached on its best
alive link in the founder's order (1 anchor/own network, 2 venue Wi-Fi, 3 Bluetooth; Wi-Fi Direct extra);
falls back and climbs back by itself. Built on the Nightlife link tests of 2026-11-17
(find by broadcast, send direct; Bluetooth must stay Bluetooth; say when Bluetooth is off).

**Link Lab** (`app/`) — test tool on top of it. Not a product. Test door for adb: see `TestDoor.kt`.

Build: GitHub Actions (push to main) → release APK (newest 3 kept) + emulator screenshots artifact.
Parts of the UI and log helpers were copied from Field Rig (Field Rig itself unchanged).
