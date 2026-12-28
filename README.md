# Handstand Timer

Android app that watches a camera and automatically measures how long you stand on your hands.

- Camera preview, today's handstand intervals, and the daily total - nothing else.
- On-device pose detection (ML Kit) at ~5 fps; no video is ever recorded or stored, only intervals.
- Detects handstands from the side: ankles above hips above shoulders, hands below shoulders. Also tries a 180-degree rotated frame since pose models favour upright people.
- Intervals are smoothed (start after 0.6 s, end after 1 s gap, minimum 1.5 s) and kept in a local text file.

## Build

Needs JDK 17 and the Android SDK (platform 35). Set `sdk.dir` in `local.properties`, then:

    ./gradlew assembleDebug
    adb install -r app/build/outputs/apk/debug/app-debug.apk

Detection thresholds live in `PoseAnalyzer.kt`; tune them with `adb logcat -s Handstand`.
