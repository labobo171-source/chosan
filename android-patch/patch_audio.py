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

# Connect the controls to the native Android audio session.
old = """        window.updateFilter = function(type, val) {
            if (!audioCtx) return;
            if (type === 'bass') bassFilter.gain.value = Number(val);
            if (type === 'mid') midFilter.gain.value = Number(val);
            if (type === 'treble') trebleFilter.gain.value = Number(val);
        };"""
new = """        window.updateFilter = function(type, val) {
            if (window.AydinAndroid) { AydinAndroid.setEq(type, Number(val)); return; }
            if (!audioCtx) return;
            if (type === 'bass') bassFilter.gain.value = Number(val);
            if (type === 'mid') midFilter.gain.value = Number(val);
            if (type === 'treble') trebleFilter.gain.value = Number(val);
        };"""
if old in s: s = s.replace(old, new, 1)

old = """        window.updateVolume = function(val) {
            if (gainNode) gainNode.gain.value = val / 100;
            realAudio.volume = val / 100;"""
new = """        window.updateVolume = function(val) {
            if (gainNode) gainNode.gain.value = val / 100;
            if (window.AydinAndroid) AydinAndroid.setVolume(Number(val));
            else realAudio.volume = val / 100;"""
if old in s: s = s.replace(old, new, 1)

old = """        // Audio Effects Pill Buttons
        document.querySelectorAll('.fx-pill').forEach(btn => {
            btn.addEventListener('click', () => {
                btn.classList.toggle('active');
                showToast(\`\${btn.textContent.trim()} \${btn.classList.contains('active') ? 'فعال' : 'غیرفعال'} شد\`);
            });
        });"""
new = """        // Native Android audio effects.
        document.querySelectorAll('.fx-pill').forEach(btn => {
            btn.addEventListener('click', () => {
                btn.classList.toggle('active');
                const key = btn.id === 'fxSpeakers' ? 'speakers' : btn.id === 'fxSurround' ? 'surround' : 'treble';
                if (window.AydinAndroid) AydinAndroid.setEffect(key, btn.classList.contains('active'));
                showToast(btn.textContent.trim() + (btn.classList.contains('active') ? ' فعال شد' : ' غیرفعال شد'));
            });
        });"""
assert old in s, "FX button block not found"
s = s.replace(old, new, 1)

needle = "        window.onNativeAudioPrepared = function(durationMs) {"
assert needle in s, "native callback anchor missing"
s = s.replace(needle, """        let nativeSpectrum = null;
        window.onNativeAudioSpectrum = function(values) {
            if (Array.isArray(values) && values.length) nativeSpectrum = values;
        };
""" + needle, 1)

old = """            const useRealData = isUsingRealAudio && analyser && audioCtx &&
                audioCtx.state === 'running' && !realAudio.paused && !realAudio.ended;

            if (useRealData) {
                analyser.getByteFrequencyData(dataArray);
            }"""
new = """            const useNativeData = !!(window.AydinAndroid && isUsingRealAudio && isPlaying && nativeSpectrum && nativeSpectrum.length);
            const useWebData = !!(!window.AydinAndroid && isUsingRealAudio && analyser && audioCtx &&
                audioCtx.state === 'running' && !realAudio.paused && !realAudio.ended);
            const useRealData = useNativeData || useWebData;
            if (useWebData) analyser.getByteFrequencyData(dataArray);"""
assert old in s, "spectrum gate not found"
s = s.replace(old, new, 1)

old = """                if (useRealData && dataArray && dataArray.length) {
                    const bin = Math.min(dataArray.length - 1,
                        Math.floor(i * dataArray.length / BAR_COUNT));
                    const nextBin = Math.min(dataArray.length - 1, bin + 1);
                    const magnitude = (dataArray[bin] * 0.65 + dataArray[nextBin] * 0.35) / 255;"""
new = """                if (useRealData && ((useNativeData && nativeSpectrum.length) || (useWebData && dataArray && dataArray.length))) {
                    const bins = useNativeData ? nativeSpectrum : dataArray;
                    const scale = useNativeData ? 128 : 255;
                    const bin = Math.min(bins.length - 1, Math.floor(i * bins.length / BAR_COUNT));
                    const nextBin = Math.min(bins.length - 1, bin + 1);
                    const magnitude = Math.min(1, (bins[bin] * 0.65 + bins[nextBin] * 0.35) / scale);"""
assert old in s, "spectrum bins block not found"
s = s.replace(old, new, 1)

old = """                    const highBin = Math.min(dataArray.length - 1,
                        Math.floor((BAR_COUNT - 1 - i) * dataArray.length / BAR_COUNT));
                    rightHeight = 5 + (dataArray[highBin] / 255) * 88 * centerWeight;"""
new = """                    const highBin = Math.min(bins.length - 1,
                        Math.floor((BAR_COUNT - 1 - i) * bins.length / BAR_COUNT));
                    rightHeight = 5 + Math.min(1, bins[highBin] / scale) * 88 * centerWeight;"""
assert old in s, "spectrum right bins block not found"
s = s.replace(old, new, 1)


p.write_text(s, encoding="utf-8")
print("Patched Android native playback bridge in index.html")


p.write_text(s, encoding="utf-8")
print("Patched native effects and spectrum controls")
