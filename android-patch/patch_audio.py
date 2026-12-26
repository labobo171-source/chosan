from pathlib import Path

p = Path("app/src/main/assets/index.html")
s = p.read_text(encoding="utf-8")

old = """            if (track.url) {
                isUsingRealAudio = true;
                realAudio.src = track.url;
                realAudio.currentTime = 0;
                if (autoPlay) {
                    setupAudioContext();
                    realAudio.play().catch(() => {});
                    isPlaying = true;
                }
            } else {"""
new = """            if (track.url) {
                isUsingRealAudio = true;
                if (window.AydinAndroid) {
                    realAudio.pause();
                    realAudio.removeAttribute('src');
                    realAudio.load();
                    isPlaying = false;
                    if (autoPlay) {
                        try { AydinAndroid.playAudio(String(track.url)); }
                        catch (e) { showToast('ارسال فایل به پخش‌کننده اندروید ناموفق بود: ' + e); }
                    }
                } else {
                    realAudio.src = track.url;
                    realAudio.currentTime = 0;
                    if (autoPlay) {
                        setupAudioContext();
                        realAudio.play().catch(() => {});
                    }
                }
            } else {"""
assert old in s, "loadTrack pattern not found"
s = s.replace(old, new, 1)

old = """        playPauseBtn.addEventListener('click', async () => {
            if (!playlist.length || !isUsingRealAudio || !realAudio.src) {
                showToast('ابتدا آهنگ‌ها را از حافظه بارگذاری کنید');
                return;
            }
            setupAudioContext();
            if (audioCtx && audioCtx.state === 'suspended') {
                try { await audioCtx.resume(); } catch (e) {}
            }
            if (realAudio.paused) {
                try { await realAudio.play(); }
                catch (e) { isPlaying = false; updatePlayIcon(); showToast('شروع پخش ناموفق بود'); }
            } else {
                realAudio.pause();
            }
        });"""
new = """        playPauseBtn.addEventListener('click', async () => {
            if (!playlist.length || !isUsingRealAudio) {
                showToast('ابتدا آهنگ‌ها را از حافظه بارگذاری کنید');
                return;
            }
            if (window.AydinAndroid) {
                if (isPlaying) AydinAndroid.pauseAudio();
                else AydinAndroid.playAudio(String(playlist[currentTrackIdx].url));
                return;
            }
            if (!realAudio.src) return;
            setupAudioContext();
            if (audioCtx && audioCtx.state === 'suspended') {
                try { await audioCtx.resume(); } catch (e) {}
            }
            if (realAudio.paused) {
                try { await realAudio.play(); }
                catch (e) { isPlaying = false; updatePlayIcon(); showToast('شروع پخش ناموفق بود: ' + (e.message || e)); }
            } else {
                realAudio.pause();
            }
        });"""
assert old in s, "play button pattern not found"
s = s.replace(old, new, 1)

needle = """        window.onAndroidLibraryDenied = function() { showToast('برای نمایش آهنگ‌ها، اجازه دسترسی به صدا را فعال کنید'); };"""
callbacks = """
        let nativeSpectrum = null;
        window.onNativeAudioSpectrum = function(values) {
            if (Array.isArray(values) && values.length) nativeSpectrum = values;
        };
        window.onNativeAudioPrepared = function(durationMs) {
            isPlaying = true;
            if (playlist[currentTrackIdx]) playlist[currentTrackIdx].duration = durationMs / 1000;
            updatePlayIcon();
            updateProgressUI(0, durationMs / 1000);
        };
        window.onNativeAudioProgress = function(positionMs, durationMs) {
            if (!isDraggingRing) updateProgressUI(positionMs / 1000, durationMs / 1000);
        };
        window.onNativeAudioPaused = function() {
            isPlaying = false;
            updatePlayIcon();
        };
        window.onNativeAudioCompleted = function() {
            isPlaying = false;
            updatePlayIcon();
            document.getElementById('nextBtn').click();
        };
        window.onNativeAudioError = function(message) {
            isPlaying = false;
            updatePlayIcon();
            showToast('خطای پخش اندروید: ' + message);
        };
"""
assert needle in s, "Android callback insertion point not found"
s = s.replace(needle, callbacks + needle, 1)

old = """            if (isUsingRealAudio && realAudio.duration) {
                realAudio.currentTime = newTime;
            } else {
                simulatedTime = newTime;
            }"""
new = """            if (window.AydinAndroid && isUsingRealAudio) {
                AydinAndroid.seekAudio(Math.round(newTime * 1000));
            } else if (isUsingRealAudio && realAudio.duration) {
                realAudio.currentTime = newTime;
            } else {
                simulatedTime = newTime;
            }"""
assert old in s, "seek pattern not found"
s = s.replace(old, new, 1)

p.write_text(s, encoding="utf-8")
print("Patched Android native playback bridge in index.html")
