# AYDIN Music Player

Native Android music player built with Java (no WebView).

Features:
- Neon player screen with circular artwork and animated stereo spectrum.
- Local audio library, search, favorites, share and delete per track.
- Playback controls, repeat and shuffle.
- Device-supported Virtualizer, Environmental Reverb and Equalizer treble boost.

Audio effect strength and availability depend on the Android device, its audio output route, and manufacturer audio policy. The app requests the strongest supported effect settings; it cannot guarantee identical results on every phone.

Build: open in Android Studio or run `gradle :app:assembleDebug`.
