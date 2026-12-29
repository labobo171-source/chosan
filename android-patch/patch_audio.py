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
new = """            if (window.AydinAndroid && AydinAndroid.setTrackMetadata) {
                AydinAndroid.setTrackMetadata(String(track.title || 'AYDIN Music Player'), String(track.artist || ''));
            }
            if (track.url) {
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
                if (!nativeTrackLoaded) {
                    const firstTrack = Math.max(0, Math.min(currentTrackIdx || 0, playlist.length - 1));
                    loadTrack(firstTrack, true);
                } else {
                    AydinAndroid.togglePlayback();
                }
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
        let nativeTrackLoaded = false;
        window.onNativeAudioSpectrum = function(values) {
            if (Array.isArray(values) && values.length) nativeSpectrum = values;
        };
        window.onNativeAudioPrepared = function(durationMs) {
            nativeTrackLoaded = true;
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
        window.onNativeAudioResumed = function() {
            isPlaying = true;
            updatePlayIcon();
        };
        window.onNativeAudioCompleted = function() {
            isPlaying = false;
            updatePlayIcon();
            document.getElementById('nextBtn').click();
        };
        window.onNativeAudioError = function(message) {
            nativeTrackLoaded = false;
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
                showToast(`${btn.textContent.trim()} ${btn.classList.contains('active') ? 'فعال' : 'غیرفعال'} شد`);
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

# nativeSpectrum is declared once in the callback block above.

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


# Library search and per-track actions.
search_markup = """            <div class="relative mb-5">
                <input id="librarySearchInput" type="search" placeholder="جستجو بین آهنگ‌ها..."
                    aria-label="جستجو در کتابخانه"
                    class="w-full min-h-14 rounded-2xl bg-white/7 border border-cyan-300/25 px-5 py-4 text-base text-white placeholder-blue-200/60 outline-none focus:border-cyan-400/80 focus:ring-2 focus:ring-cyan-400/15"
                    autocomplete="off" />
            </div>
"""
needle = '            <div id="playlistContainer" class="flex flex-col gap-2.5"></div>'
assert needle in s, "Library playlist container not found"
if 'id="librarySearchInput"' not in s:
    s = s.replace(needle, search_markup + needle, 1)

start = s.index("        function renderLists() {")
end = s.index("\n        // Animation Loop", start)
new_renderer = """        function renderLists() {
            const pContainer = document.getElementById('playlistContainer');
            const fContainer = document.getElementById('favoritesContainer');
            const searchInput = document.getElementById('librarySearchInput');
            const query = searchInput ? searchInput.value.trim().toLocaleLowerCase() : '';
            pContainer.innerHTML = '';
            fContainer.innerHTML = '';

            function makeAction(label, icon, color, handler) {
                const button = document.createElement('button');
                button.type = 'button';
                button.title = label;
                button.setAttribute('aria-label', label);
                button.className = 'w-8 h-8 shrink-0 rounded-lg flex items-center justify-center border-0 bg-transparent ' + color;
                button.innerHTML = icon;
                button.addEventListener('click', event => {
                    event.preventDefault();
                    event.stopPropagation();
                    handler();
                });
                return button;
            }

            function makeCard(track, idx) {
                const isActive = idx === currentTrackIdx;
                const card = document.createElement('div');
                card.className = 'flex items-center gap-1.5 p-2 rounded-xl border transition ' +
                    (isActive ? 'bg-cyan-500/15 border-cyan-400/60' : 'bg-white/5 border-white/10 hover:bg-white/10');
                const info = document.createElement('div');
                info.className = 'text-right flex-1 min-w-0 cursor-pointer';
                const title = document.createElement('div');
                title.className = 'text-sm font-bold text-white truncate';
                title.textContent = track.title || 'بدون عنوان';
                const artist = document.createElement('div');
                artist.className = 'text-xs text-blue-200/70 truncate';
                artist.textContent = track.artist || 'هنرمند ناشناس';
                info.appendChild(title);
                info.appendChild(artist);
                info.addEventListener('click', () => { loadTrack(idx, true); switchTab('home'); });

                const duration = document.createElement('div');
                duration.className = 'text-xs text-cyan-300 font-mono shrink-0';
                duration.textContent = formatTime(track.duration || 0);

                const actions = document.createElement('div');
                actions.className = 'flex items-center gap-1 shrink-0';
                const heart = '<svg viewBox="0 0 24 24" width="18" height="18" fill="currentColor"><path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8l1.1 1.1L12 21l7.8-7.5 1.1-1.1a5.5 5.5 0 0 0-.1-7.8Z"/></svg>';
                const share = '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.7 10.7 6.6-4.4M8.7 13.3l6.6 4.4"/></svg>';
                const trash = '<svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 6h18M8 6V4h8v2m3 0-1 14H6L5 6m4 4v6m6-6v6"/></svg>';
                const favoriteButton = makeAction('علاقه‌مندی', heart, '', () => {
                    track.fav = !track.fav;
                    favoriteButton.style.color = track.fav ? '#fb7185' : '#bfdbfe';
                    try {
                        localStorage.setItem('aydinFavorites', JSON.stringify(playlist.filter(t => t.fav).map(t => String(t.id))));
                    } catch (e) {}
                    renderLists();
                });
                favoriteButton.style.color = track.fav ? '#fb7185' : '#bfdbfe';
                actions.appendChild(favoriteButton);
                actions.appendChild(makeAction('اشتراک‌گذاری', share, 'text-cyan-300', async () => {
                    const label = (track.title || '') + ' - ' + (track.artist || '');
                    try {
                        if (window.AydinAndroid && track.url && AydinAndroid.shareAudio) {
                            AydinAndroid.shareAudio(String(track.url), label);
                        } else if (navigator.share) {
                            await navigator.share({ title: track.title || 'AYDIN', text: label });
                        } else if (navigator.clipboard) {
                            await navigator.clipboard.writeText(label);
                            showToast('نام آهنگ کپی شد');
                        } else {
                            showToast('اشتراک‌گذاری در این دستگاه در دسترس نیست');
                        }
                    } catch (e) { showToast('اشتراک‌گذاری انجام نشد'); }
                }));
                actions.appendChild(makeAction('حذف آهنگ', trash, 'text-rose-300', () => {
                    if (window.AydinAndroid && track.url && AydinAndroid.deleteAudio) {
                        AydinAndroid.deleteAudio(String(track.url));
                        showToast('درخواست حذف آهنگ ارسال شد');
                    } else {
                        if (!confirm('این آهنگ از فهرست برنامه حذف شود؟')) return;
                        playlist.splice(idx, 1);
                        if (currentTrackIdx >= playlist.length) currentTrackIdx = Math.max(0, playlist.length - 1);
                        renderLists();
                        showToast('آهنگ از فهرست حذف شد');
                    }
                }));
                card.appendChild(info);
                card.appendChild(duration);
                card.appendChild(actions);
                return card;
            }

            playlist.forEach((track, idx) => {
                const searchable = ((track.title || '') + ' ' + (track.artist || '')).toLocaleLowerCase();
                if (!query || searchable.includes(query)) pContainer.appendChild(makeCard(track, idx));
                if (track.fav) fContainer.appendChild(makeCard(track, idx));
            });

            if (!pContainer.children.length) {
                pContainer.innerHTML = '<div class="text-center text-sm text-blue-200/60 py-10">' +
                    (query ? 'آهنگی با این عبارت پیدا نشد.' : 'کتابخانه خالی است.') + '</div>';
            }
            if (!fContainer.children.length) {
                fContainer.innerHTML = '<div class="text-center text-sm text-blue-200/60 py-10">هنوز آهنگی به علاقه‌مندی‌ها اضافه نشده است.</div>';
            }
        }
"""
s = s[:start] + new_renderer + s[end:]
s = s.replace(
    "        // Animation Loop (Equalizers + Simulated Timer)",
    """        const librarySearchInput = document.getElementById('librarySearchInput');
        if (librarySearchInput) librarySearchInput.addEventListener('input', renderLists);

        // Animation Loop (Equalizers + Simulated Timer)""",
    1
)
s = s.replace("            showToast(track.fav ? 'به علاقه‌مندی‌ها اضافه شد' : 'از علاقه‌مندی‌ها حذف شد');",
              "            showToast(track.fav ? 'به علاقه‌مندی‌ها اضافه شد' : 'از علاقه‌مندی‌ها حذف شد');\n            renderLists();", 1);
p.write_text(s, encoding="utf-8")
print("Patched library search and track action buttons")


# Replace the three legacy 3D effect pills with one amplifier and a smooth-bass control.
ui_patch = r"""
<script>
(function () {
    const oldButtons = Array.from(document.querySelectorAll('#fxSpeakers, #fxSurround, #fxTreble'));
    const firstOld = oldButtons[0] || null;
    // Put the new controls in the existing audio-effects section, not beside the player.
    const effectsSection = firstOld && (
        firstOld.closest('#effects, #audioEffects, #effectsSection, [data-section="effects"], .effects-section') ||
        firstOld.closest('section')
    );
    const host = effectsSection || (firstOld ? firstOld.parentElement : document.body);
    oldButtons.forEach(button => button.remove());

    const panel = document.createElement('section');
    panel.id = 'aydin-audio-enhancer';
    panel.style.cssText = 'display:block;width:100%;max-width:100%;box-sizing:border-box;flex:0 0 100%;grid-column:1/-1;margin:16px 0;padding:16px;border:1px solid rgba(103,232,249,.22);border-radius:18px;background:rgba(15,23,42,.72);color:#fff;';
    panel.innerHTML = `
      <div style="font-size:18px;font-weight:800;margin-bottom:14px">افکت‌های صوتی</div>
      <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;margin-bottom:12px">
        <div>
          <div style="font-size:16px;font-weight:700">آمپلی‌فایر صدا</div>
          <div style="font-size:12px;color:#a5b4fc;margin-top:3px">تقویت صدای خروجی از ۰ تا ۶ دسی‌بل</div>
        </div>
        <output id="aydin-amp-value" style="font-weight:700;color:#67e8f9">۰ dB</output>
      </div>
      <input id="aydin-amp-slider" type="range" min="0" max="6" step="1" value="0"
        aria-label="قدرت آمپلی‌فایر" style="width:100%;accent-color:#22d3ee">
      <div style="display:flex;justify-content:space-between;font-size:11px;color:#94a3b8;margin-top:3px"><span>خاموش</span><span>+۶ dB</span></div>
      <button id="aydin-soft-bass" type="button" aria-pressed="false"
        style="margin-top:16px;width:100%;padding:12px;border-radius:12px;border:1px solid rgba(103,232,249,.3);background:rgba(30,41,59,.9);color:#e2e8f0;font-weight:600">
        نرم‌کننده بیس: خاموش
      </button>
      <div style="font-size:11px;color:#94a3b8;margin-top:8px">بیس ملایم و کنترل‌شده، بدون تقویت شدید فرکانس‌های پایین</div>
      <button id="aydin-3d-sound" type="button" aria-pressed="false"
        style="margin-top:14px;width:100%;padding:12px;border-radius:12px;border:1px solid rgba(103,232,249,.3);background:rgba(30,41,59,.9);color:#e2e8f0;font-weight:600">
        صدای سه‌بعدی: خاموش
      </button>
      <div style="font-size:11px;color:#94a3b8;margin-top:8px">پهن‌سازی فضایی صدا با افکت سه‌بعدی دستگاه</div>
    `;
    if (host && host !== document.body) {
        host.appendChild(panel);
    } else {
        const tab = document.querySelector('#effects, #audioEffects, #effectsSection, [data-section="effects"], .effects-section');
        (tab || document.body).appendChild(panel);
    }

    const slider = panel.querySelector('#aydin-amp-slider');
    const value = panel.querySelector('#aydin-amp-value');
    slider.addEventListener('input', function () {
        const gain = Math.max(0, Math.min(6, Number(this.value) || 0));
        value.textContent = (gain === 0 ? '۰' : '+' + gain) + ' dB';
        if (window.AydinAndroid && AydinAndroid.setAmplifier) AydinAndroid.setAmplifier(gain);
    });

    function bindToggle(id, bridgeMethod, label) {
        const button = panel.querySelector('#' + id);
        button.addEventListener('click', function () {
            const enabled = this.getAttribute('aria-pressed') !== 'true';
            this.setAttribute('aria-pressed', String(enabled));
            this.textContent = label + ': ' + (enabled ? 'روشن' : 'خاموش');
            this.style.background = enabled ? 'rgba(8,145,178,.28)' : 'rgba(30,41,59,.9)';
            this.style.borderColor = enabled ? 'rgba(103,232,249,.8)' : 'rgba(103,232,249,.3)';
            if (window.AydinAndroid && AydinAndroid[bridgeMethod]) AydinAndroid[bridgeMethod](enabled);
        });
    }
    bindToggle('aydin-soft-bass', 'setSoftBass', 'نرم‌کننده بیس');
    bindToggle('aydin-3d-sound', 'set3dSound', 'صدای سه‌بعدی');
})();
</script>
"""
if "</body>" in s:
    s = s.replace("</body>", ui_patch + "\n</body>", 1)
else:
    s += ui_patch
p.write_text(s, encoding="utf-8")
print("Replaced legacy 3D controls with amplifier and smooth-bass controls")
