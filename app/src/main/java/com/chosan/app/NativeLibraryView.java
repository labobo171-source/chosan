package com.chosan.app;

import android.content.Context;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class NativeLibraryView extends LinearLayout {
    public interface Callbacks {
        void onBack();
        void onTrackSelected(String uri, String title, String artist);
        void onShare(String uri, String title, String artist);
        void onDelete(String uri, String title);
        void onFavoriteChanged(String uri, boolean favorite);
    }
    private final Context context;
    private final LinearLayout list;
    private final EditText search;
    private final TextView allTab, favoritesTab, count;
    private final List<JSONObject> tracks = new ArrayList<>();
    private Callbacks callbacks;
    private boolean favoritesOnly = false;
    private String query = "";
    private final SharedPreferences prefs;

    public NativeLibraryView(Context context) {
        super(context);
        this.context = context;
        this.prefs = context.getSharedPreferences("native_library_favorites", Context.MODE_PRIVATE);
        setOrientation(VERTICAL);
        setPadding(dp(18), dp(18), dp(18), dp(12));
        setBackgroundColor(Color.rgb(4, 7, 20));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView back = label("‹", 32, Color.WHITE, true);
        back.setGravity(Gravity.CENTER);
        back.setOnClickListener(v -> { if (callbacks != null) callbacks.onBack(); });
        header.addView(back, new LayoutParams(dp(42), dp(48)));
        TextView heading = label("کتابخانه موسیقی", 20, 0xff00e5ff, true);
        LayoutParams hp = new LayoutParams(0, -2, 1);
        hp.leftMargin = dp(8);
        header.addView(heading, hp);
        count = label("۰ آهنگ", 12, 0xffa9c5e8, false);
        header.addView(count);
        addView(header);

        search = new EditText(context);
        search.setSingleLine(true);
        search.setTextColor(Color.WHITE);
        search.setHintTextColor(0xff7893b8);
        search.setHint("جستجو در آهنگ‌ها یا نام خواننده...");
        search.setTextSize(14);
        search.setPadding(dp(14), 0, dp(14), 0);
        search.setBackground(roundBg(0xff101a3e, 0xff3769aa, 1, 14));
        LayoutParams sp = new LayoutParams(-1, dp(48));
        sp.topMargin = dp(14);
        addView(search, sp);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { query = s.toString().trim().toLowerCase(java.util.Locale.ROOT); render(); }
            @Override public void afterTextChanged(Editable e) {}
        });

        LinearLayout tabs = new LinearLayout(context);
        tabs.setGravity(Gravity.CENTER);
        allTab = tab("همه آهنگ‌ها");
        favoritesTab = tab("علاقه‌مندی‌ها");
        tabs.addView(allTab, new LayoutParams(0, dp(42), 1));
        LayoutParams fp = new LayoutParams(0, dp(42), 1);
        fp.leftMargin = dp(8);
        tabs.addView(favoritesTab, fp);
        LayoutParams tp = new LayoutParams(-1, dp(42));
        tp.topMargin = dp(10);
        addView(tabs, tp);
        allTab.setOnClickListener(v -> showFavorites(false));
        favoritesTab.setOnClickListener(v -> showFavorites(true));

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        list = new LinearLayout(context);
        list.setOrientation(VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(-1, -2));
        LayoutParams lp = new LayoutParams(-1, 0, 1);
        lp.topMargin = dp(12);
        addView(scroll, lp);
        render();
    }

    public void setCallbacks(Callbacks callbacks) { this.callbacks = callbacks; }
    public void showFavorites(boolean value) {
        favoritesOnly = value;
        allTab.setTextColor(value ? 0xffa9c5e8 : 0xff00e5ff);
        favoritesTab.setTextColor(value ? 0xffff6b9a : 0xffa9c5e8);
        render();
    }
    public void setTracks(JSONArray data) {
        tracks.clear();
        if (data != null) for (int i = 0; i < data.length(); i++) {
            JSONObject item = data.optJSONObject(i);
            if (item != null && item.optString("uri").length() > 0) tracks.add(item);
        }
        render();
    }
    private Set<String> favorites() { return new HashSet<>(prefs.getStringSet("uris", new HashSet<>())); }
    public void setFavorite(String uri, boolean value) {
        Set<String> saved = favorites();
        if (value) saved.add(uri); else saved.remove(uri);
        prefs.edit().putStringSet("uris", saved).apply();
        render();
    }
    private void toggleFavorite(String uri) {
        boolean next = !favorites().contains(uri);
        setFavorite(uri, next);
        if (callbacks != null) callbacks.onFavoriteChanged(uri, next);
    }
    private void render() {
        if (list == null) return;
        list.removeAllViews();
        count.setText(tracks.size() + " آهنگ");
        Set<String> saved = favorites();
        int shown = 0;
        for (JSONObject track : tracks) {
            String uri = track.optString("uri");
            String title = track.optString("title", "بدون عنوان");
            String artist = track.optString("artist", "ناشناخته");
            boolean favorite = saved.contains(uri);
            if (favoritesOnly && !favorite) continue;
            if (!query.isEmpty() && !title.toLowerCase(java.util.Locale.ROOT).contains(query) && !artist.toLowerCase(java.util.Locale.ROOT).contains(query)) continue;
            list.addView(trackRow(uri, title, artist, favorite));
            shown++;
        }
        if (shown == 0) {
            TextView empty = label(favoritesOnly ? "هنوز آهنگ مورد علاقه‌ای وجود ندارد." : (tracks.isEmpty() ? "هنوز آهنگی در کتابخانه پیدا نشده است." : "نتیجه‌ای برای جستجو پیدا نشد."), 14, 0xff91a9ca, false);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(12), dp(36), dp(12), dp(36));
            list.addView(empty, new LayoutParams(-1, -2));
        }
    }
    private View trackRow(String uri, String title, String artist, boolean favorite) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(9), dp(10), dp(9));
        row.setBackground(roundBg(0xff101a32, favorite ? 0xff3769aa : 0x334f83c8, 1, 16));
        LayoutParams rp = new LayoutParams(-1, dp(68));
        rp.bottomMargin = dp(8);
        row.setLayoutParams(rp);
        TextView play = label("▶", 18, 0xff00e5ff, true);
        play.setGravity(Gravity.CENTER);
        row.addView(play, new LayoutParams(dp(34), -1));
        LinearLayout info = new LinearLayout(context);
        info.setOrientation(VERTICAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = label(title, 14, Color.WHITE, true);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView by = label(artist, 11, 0xffa9c5e8, false);
        by.setSingleLine(true);
        by.setEllipsize(android.text.TextUtils.TruncateAt.END);
        info.addView(name);
        info.addView(by);
        LayoutParams ip = new LayoutParams(0, -1, 1);
        ip.leftMargin = dp(8);
        row.addView(info, ip);
        TextView heart = label(favorite ? "♥" : "♡", 22, 0xffff5a86, true);
        heart.setGravity(Gravity.CENTER);
        row.addView(heart, new LayoutParams(dp(34), -1));
        heart.setOnClickListener(v -> toggleFavorite(uri));
        TextView share = label("↗", 21, 0xff7dd3fc, true);
        share.setGravity(Gravity.CENTER);
        row.addView(share, new LayoutParams(dp(34), -1));
        share.setOnClickListener(v -> { if (callbacks != null) callbacks.onShare(uri, title, artist); });
        TextView delete = label("×", 25, 0xfffda4af, true);
        delete.setGravity(Gravity.CENTER);
        row.addView(delete, new LayoutParams(dp(30), -1));
        delete.setOnClickListener(v -> new AlertDialog.Builder(context).setTitle("حذف آهنگ")
                .setMessage("آیا می‌خواهید این فایل آهنگ از حافظه گوشی حذف شود؟")
                .setNegativeButton("انصراف", (dialog, which) -> dialog.dismiss())
                .setPositiveButton("حذف", (dialog, which) -> { if (callbacks != null) callbacks.onDelete(uri, title); }).show());
        row.setOnClickListener(v -> { if (callbacks != null) callbacks.onTrackSelected(uri, title, artist); });
        return row;
    }
    private TextView tab(String text) {
        TextView v = label(text, 13, 0xffa9c5e8, true);
        v.setGravity(Gravity.CENTER);
        v.setBackground(roundBg(0xff101a3e, 0xff3769aa, 1, 20));
        return v;
    }
    private TextView label(String text, int size, int color, boolean bold) {
        TextView v = new TextView(context);
        v.setText(text);
        v.setTextSize(size);
        v.setTextColor(color);
        if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return v;
    }
    private GradientDrawable roundBg(int color, int stroke, int width, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(width), stroke);
        return d;
    }
    private int dp(int value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }
}
