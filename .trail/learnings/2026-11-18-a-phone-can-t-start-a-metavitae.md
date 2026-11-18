---
title: "A phone can't start a Kithe Link from the background; start it while the app is on screen"
author: Metavitae
date: 2026-11-18
branch: main
cost: { minutes: 25, tokens: 251794 }
id: l-4b094e66
scope: repo
status: active
src: agent
touches:
  - app/src/main/java/com/metavitae/linklab/Lab.kt
  - app/src/main/java/com/metavitae/linklab/MainActivity.kt
  - app/src/main/java/com/metavitae/linklab/TestDoor.kt
  - ".github/shots.sh"
  - app/src/main/assets/ssgp-saved-race.ssr
  - app/src/main/assets/stage.html
  - app/src/main/java/com/metavitae/linklab/Broadcast.kt
  - app/src/main/java/com/metavitae/linklab/stage/EventLog.java
  - app/src/main/java/com/metavitae/linklab/stage/FakeFeeds.java
  - app/src/main/java/com/metavitae/linklab/stage/Feed.java
---

## Decided
Games that anchor a fight (Nightlife "cells") must start their Kithe Link while the game is on screen, at fight start or end. They hand the end result to the MC with retries until it confirms.

## Tried and ruled out
Cold start with Link Lab on the POCO's Home screen (Android, Xiaomi): Bluetooth search never found the host and Wi-Fi Direct never joined. Two tries, 120 s each, MC never found.

## Watch out
A link started on screen DOES survive going to Home. After 30 s, Wi-Fi Direct had dropped but Bluetooth still carried the result in under 0.4 s. Not tried on the 8T.

In the code: Lab.result() (relay, 'X' result / 'Y' confirm), test door cmd "result" [--ez cold true]; measured 2026-11-17 on build 9 (5fa6ed6).
