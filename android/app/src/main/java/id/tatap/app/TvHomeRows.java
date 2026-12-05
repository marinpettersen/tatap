package id.tatap.app;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Rect;
import android.os.Parcelable;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Beranda TV berbentuk baris (judul baris + daftar kartu horizontal), dipakai di tab "Beranda".
 * Kiri/kanan bergeser di dalam baris, atas/bawah pindah baris dengan kolom terdekat,
 * kiri di kartu pertama kembali ke sidebar.
 */
final class TvHomeRows {

    interface Host {
        boolean isSafeModeEnabled();
        boolean isAdultAnime(JSONObject anime);
        /** Tab sidebar yang aktif, tujuan fokus saat kiri ditekan di kartu pertama. */
        View sidebarTarget();
        /** true bila tab ada di menu atas: atas (bukan kiri) dari tepi beranda menuju tab aktif. */
        boolean topMenu();
    }

    // {judul, endpoint, "1" jika data pribadi (lokal, dimuat ulang saat kembali ke beranda)}
    private static final String[][] ROWS = {
            {"Lanjutkan menonton", "/api/history", "1"},
            {"Tayang hari ini", "/api/schedule?day=today", ""},
            {"Musim ini", "/api/seasonal?which=now&page=1", ""},
            {"Masih tayang", "/api/seasonal?which=airing&page=1", ""},
            {"Favorit", "/api/bookmarks", "1"},
            {"Populer", "/api/catalog?page=1", ""},
    };
    private static final int MAX_ITEMS_PER_ROW = 20;

    private static final class Row {
        final String title, endpoint;
        final boolean personal;
        final AnimeAdapter adapter;
        List<JSONObject> items = new ArrayList<>();
        Parcelable scrollState;

        Row(String title, String endpoint, boolean personal, AnimeAdapter adapter) {
            this.title = title;
            this.endpoint = endpoint;
            this.personal = personal;
            this.adapter = adapter;
        }
    }

    private final Activity activity;
    private final RecyclerView rv;
    private final Host host;
    private final Row[] rows = new Row[ROWS.length];
    private final List<Row> shown = new ArrayList<>();
    private final RowsAdapter rowsAdapter = new RowsAdapter();
    private final RecyclerView.RecycledViewPool cardPool = new RecyclerView.RecycledViewPool();
    private final ExecutorService io = Executors.newFixedThreadPool(2);
    private int lastRow = 0, lastCol = 0;

    // Hero: anime yang sedang disorot (gambar besar, judul, info, tombol aksi).
    private final View home;
    private final ImageView heroImage;
    private final TextView heroKicker, heroTitle, heroSynopsis, heroPlay;
    private final ViewGroup heroChips;
    private final ImageView heroFav, heroInfo;
    private JSONObject heroItem;
    private String heroImageUrl = "";
    private boolean heroFavOn = false;
    private int heroResumeEp = 0;
    /** Episode baru (terakhir + 1) bila episode terakhir sudah selesai; 0 bila tidak ada. */
    private int heroNewEp = 0;
    private final Runnable heroFromFocus = this::showHeroFromFocus;

    /** HP (Figma Phone): kartu 108x144 dengan meta, hero kartu bergeser dengan titik, header 16dp. */
    private final boolean phone;
    private final ViewGroup heroDots;
    private final List<JSONObject> heroPool = new ArrayList<>();
    private int heroIndex = 0;
    private Row heroPoolRow;

    TvHomeRows(Activity activity, RecyclerView rv, Host host) {
        this.activity = activity;
        this.rv = rv;
        this.host = host;
        this.phone = !TvFocusHelper.isTv(activity);
        View parent = (View) rv.getParent();
        home = parent != null && parent.getId() == R.id.layout_tv_home ? parent : rv;
        heroDots = home.findViewById(R.id.layout_hero_dots);
        heroImage = home.findViewById(R.id.iv_hero_backdrop);
        heroKicker = home.findViewById(R.id.tv_hero_kicker);
        heroTitle = home.findViewById(R.id.tv_hero_title);
        heroChips = home.findViewById(R.id.layout_hero_chips);
        heroSynopsis = home.findViewById(R.id.tv_hero_synopsis);
        heroPlay = home.findViewById(R.id.btn_hero_play);
        heroFav = home.findViewById(R.id.btn_hero_fav);
        heroInfo = home.findViewById(R.id.btn_hero_info);
        setupHeroButtons();
        if (phone) setupPhoneHeroSwipe();
        float d = activity.getResources().getDisplayMetrics().density;
        density = d;
        int cardW = Math.round((phone ? 108 : 132) * d);
        // 160dp: kartu + judul + zoom fokus harus muat di bawah hero (±230dp di layar 540dp).
        // HP: poster 108x144 sesuai Figma.
        int posterH = Math.round((phone ? 144 : 160) * d);
        for (int i = 0; i < ROWS.length; i++) {
            AnimeAdapter a = new AnimeAdapter(activity);
            a.setCompactCard(cardW, posterH);
            rows[i] = new Row(ROWS[i][0], ROWS[i][1], "1".equals(ROWS[i][2]), a);
            if (ROWS[i][0].startsWith("Lanjutkan")) {
                a.setOnItemOptions(this::showContinueOptions);
                a.setOptionsEnabled(true);
            }
        }
        cardPool.setMaxRecycledViews(AnimeAdapter.VIEW_TYPE_ANIME, 24);

        LinearLayoutManager lm = new LinearLayoutManager(activity) {
            @Override
            protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extra) {
                // Siapkan baris di atas & bawah layar agar atas/bawah selalu punya target fokus.
                extra[0] = getHeight();
                extra[1] = getHeight();
            }

            @Override
            public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                         @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
                // Baris yang difokus selalu ditaruh di atas (seperti Netflix/YouTube TV).
                // Grid: yang ditaruh di atas adalah baris poster yang difokus; baris pertama
                // sebuah kategori ikut menampilkan judul kategorinya.
                int off = 0;
                if (grid && rect.top > rect.height() / 2) off = rect.top - Math.round(10 * density);
                int dy = child.getTop() + off - parent.getPaddingTop();
                if (dy == 0) return false;
                // Langsung lompat, tanpa animasi: GPU MiTV-MOSR4 tidak sanggup menggambar ulang
                // satu layar poster per frame, animasi gulir justru membuat remote terasa berat.
                parent.scrollBy(0, dy);
                return true;
            }
        };
        rv.setLayoutManager(lm);
        rv.setItemAnimator(null);
        rv.setAdapter(rowsAdapter);

        rv.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            int[] pos = positionOf(newFocus);
            if (isHeroButton(newFocus)) setHeroCollapsed(false);
            if (pos != null) {
                // Hero ikut tergulir: menyingkir saat fokus turun melewati baris pertama.
                setHeroCollapsed(pos[0] > 0);
                lastRow = pos[0];
                lastCol = pos[1];
                // Tunggu remote berhenti sebentar supaya gambar hero tidak dimuat tiap tekan tombol.
                rv.removeCallbacks(heroFromFocus);
                rv.postDelayed(heroFromFocus, 260);
            }
        });
    }

    void setVisible(boolean visible) {
        home.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (home != rv) rv.setVisibility(View.VISIBLE);
        // HP: beranda dibungkus NestedScrollView agar hero ikut tergulir bersama baris.
        View outer = (View) home.getParent();
        if (outer != null && outer.getId() == R.id.sv_phone_home) outer.setVisibility(visible ? View.VISIBLE : View.GONE);
    }

    // ------------------------------------------------------------------ hero

    private boolean heroEnabled = true;
    private int rowsTopMargin = -1;
    private final float density;
    /** Tampilan Grid: tiap kategori berupa kisi poster vertikal, bukan satu baris geser. */
    private boolean grid = false;

    /** "modern" (hero + baris), "grid" (hero + kisi poster) atau "klasik" (baris tanpa hero). */
    void setLayoutMode(String mode) {
        boolean g = "grid".equals(mode);
        boolean klasik = "klasik".equals(mode);
        setHeroEnabled(!klasik);
        for (Row r : rows) {
            if (r.adapter.setKlasikStyle(klasik)) r.adapter.notifyDataSetChanged();
        }
        if (g == grid) return;
        grid = g;
        for (Row r : rows) r.scrollState = null;
        lastRow = 0;
        lastCol = 0;
        rowsAdapter.notifyDataSetChanged();
        rv.scrollToPosition(0);
    }

    /**
     * Jumlah kolom kisi dari lebar layar dikurangi sidebar tertutup (~64dp), dibagi lebar kartu
     * (132dp + margin 2x5dp). Tetap walau sidebar terbuka; kartu yang menyesuaikan lebar kolom.
     */
    private int gridSpan() {
        return Math.max(3, gridContentWidth() / Math.round(142 * density));
    }

    private int gridContentWidth() {
        // Lebar konten: layar dikurangi sidebar ringkas (88dp) atau hanya padding kiri-kanan (56dp).
        return activity.getResources().getDisplayMetrics().widthPixels - Math.round((host.topMenu() ? 56 : 88) * density);
    }

    /**
     * Lebar kartu Grid: selebar kolom dikurangi margin. Sengaja angka tetap, bukan MATCH_PARENT:
     * di satu tahap ukur, baris bisa sempat selebar 0 dan kartu yang difokus lalu kehilangan fokus.
     */
    private int gridCardWidth(int innerWidth) {
        // Lebar sementara (tahap ukur awal) diabaikan; pakai perkiraan dari lebar layar.
        int est = gridContentWidth();
        int w = innerWidth > est / 2 ? innerWidth - Math.round(12 * density) : est;
        return w / gridSpan() - Math.round(10 * density);
    }

    private boolean hasHero() {
        return heroEnabled && heroTitle != null && heroPlay != null;
    }

    /** Tampilan Klasik: sembunyikan hero, baris kembali mulai dari atas. */
    void setHeroEnabled(boolean on) {
        if (home == rv) return;
        heroEnabled = on;
        heroCollapsed = false;
        ViewGroup g = (ViewGroup) home;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c != rv) c.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rv.getLayoutParams();
        if (rowsTopMargin < 0) rowsTopMargin = lp.topMargin;
        lp.topMargin = on ? rowsTopMargin : 0;
        rv.setLayoutParams(lp);
        heroItem = null;
        if (on) showHeroFromFocus();
    }

    private boolean heroCollapsed = false;

    /** Sembunyikan hero dan naikkan baris ke atas (true), atau kembalikan hero (false). */
    private void setHeroCollapsed(boolean collapsed) {
        if (home == rv || !heroEnabled || collapsed == heroCollapsed) return;
        heroCollapsed = collapsed;
        ViewGroup g = (ViewGroup) home;
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c != rv) c.setVisibility(collapsed ? View.INVISIBLE : View.VISIBLE);
        }
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) rv.getLayoutParams();
        if (rowsTopMargin < 0) rowsTopMargin = lp.topMargin;
        lp.topMargin = collapsed ? 0 : rowsTopMargin;
        rv.setLayoutParams(lp);
    }

    private boolean isHeroButton(View v) {
        return v != null && (v == heroPlay || v == heroFav || v == heroInfo);
    }

    private void showHeroFromFocus() {
        if (shown.isEmpty() || lastRow >= shown.size()) return;
        Row r = shown.get(lastRow);
        if (lastCol < r.items.size()) setHero(r.items.get(lastCol), r);
    }

    private void setHero(JSONObject item, Row row) {
        if (!hasHero() || item == null) return;
        String slug = slugOf(item);
        if (heroItem != null && slug.equals(slugOf(heroItem))) return;
        heroItem = item;

        heroTitle.setText(item.optString("title", ""));
        if (phone) {
            setPhoneHero(item, row);
            return;
        }
        renderChips(item);
        String syn = item.optString("synopsis", "").replaceAll("<[^>]*>", "").trim();
        heroSynopsis.setText(syn);
        heroSynopsis.setVisibility(syn.isEmpty() ? View.GONE : View.VISIBLE);
        // Sinopsis 1 baris; judul 2 baris tanpa sinopsis, supaya tombol tidak menimpa baris kartu.
        heroTitle.post(() -> heroSynopsis.setVisibility(
                syn.isEmpty() || heroTitle.getLineCount() > 1 ? View.GONE : View.VISIBLE));

        // "episode" di baris riwayat = progres; di baris lain = episode terbaru yang tayang.
        int ep = row.title.startsWith("Lanjutkan") ? item.optInt("episode", 0) : 0;
        heroNewEp = ep > 0 && item.optBoolean("new_episode", false) ? ep + 1 : 0;
        heroPlay.setText(heroNewEp > 0 ? "Tonton · Ep " + heroNewEp + " (baru)"
                : ep > 0 ? "Lanjutkan · Ep " + ep : "Tonton");
        heroResumeEp = ep;
        // Kicker = nama baris; episode baru diberi penanda hijau "● Ep N baru".
        if (heroNewEp > 0) {
            String badge = "Ep " + heroNewEp + " baru";
            android.text.SpannableString k = new android.text.SpannableString(row.title + "   ● " + badge);
            int at = row.title.length() + 3;
            k.setSpan(new android.text.style.ForegroundColorSpan(Palette.success), at, k.length(), 0);
            heroKicker.setText(k);
        } else {
            heroKicker.setText(row.title);
        }

        // Banner landscape AniList bila ada; poster resolusi tinggi sebagai cadangan.
        String banner = item.optString("banner", "");
        String img = !banner.isEmpty() ? banner : item.optString("poster_hd", "");
        if (img.isEmpty()) {
            // Riwayat hanya menyimpan cover AniList ukuran sedang; folder /cover/large/ berisi
            // berkas yang sama dalam resolusi tertinggi (= coverImage.extraLarge di API AniList).
            img = item.optString("poster", "").replace("/cover/medium/", "/cover/large/")
                    .replace("/cover/small/", "/cover/large/");
        }
        if (heroImage != null && !img.equals(heroImageUrl)) {
            heroImageUrl = img;
            heroImage.setAlpha(banner.isEmpty() ? 0.55f : 0.9f);
            ImageLoader.load(img, heroImage, 640, 360);
        }
        heroFavOn = "Favorit".equals(row.title);
        renderHeroFav();
        if (!heroFavOn) checkHeroFav(slug);
    }

    private static String slugOf(JSONObject o) {
        String s = o.optString("id", "");
        return s.isEmpty() ? o.optString("slug", "") : s;
    }

    /** Hero HP: kicker, satu baris info mono, tombol "Tonton", gambar banner terang penuh. */
    private void setPhoneHero(JSONObject item, Row row) {
        boolean fromPool = row == heroPoolRow;
        int ep = row.title.startsWith("Lanjutkan") ? item.optInt("episode", 0) : 0;
        heroNewEp = ep > 0 && item.optBoolean("new_episode", false) ? ep + 1 : 0;
        heroResumeEp = ep;
        heroPlay.setText(heroNewEp > 0 ? "Tonton · Ep " + heroNewEp
                : ep > 0 ? "Lanjutkan · Ep " + ep : "Tonton · Ep 1");
        heroKicker.setText(fromPool ? "Sorotan musim ini" : row.title);
        if (heroSynopsis != null) heroSynopsis.setVisibility(View.GONE);

        if (heroChips != null) {
            heroChips.removeAllViews();
            List<String> parts = new ArrayList<>();
            double score = item.optDouble("score", 0);
            if (score > 0) parts.add("★ " + String.format(java.util.Locale.US, "%.1f", score));
            String type = item.optString("type", "");
            if (!type.isEmpty()) parts.add(type.toUpperCase(java.util.Locale.ROOT));
            String eps = item.optString("eps", "");
            String cnt = item.optString("eps_counter", "");
            if (!eps.isEmpty() && !"?".equals(eps) && !"0".equals(eps)) parts.add(eps + " eps");
            else if (!cnt.isEmpty() && !cnt.startsWith("?")) parts.add(cnt + " eps");
            JSONArray genres = item.optJSONArray("genres");
            for (int i = 0; genres != null && i < genres.length() && i < 2; i++) {
                String g = genres.optString(i, "");
                if (!g.isEmpty()) parts.add(g);
            }
            android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
            for (String part : parts) {
                if (sb.length() > 0) {
                    int at = sb.length();
                    sb.append(" · ");
                    sb.setSpan(new android.text.style.ForegroundColorSpan(phone ? 0x99FFFFFF : Palette.textHint), at, sb.length(), 0);
                }
                int start = sb.length();
                sb.append(part);
                if (part.startsWith("★")) {
                    sb.setSpan(new android.text.style.ForegroundColorSpan(Palette.accent), start, start + 1, 0);
                }
            }
            TextView info = new TextView(activity);
            info.setText(sb);
            // HP: teks di atas gambar hero, jadi tetap terang di tema Terang.
            info.setTextColor(phone ? 0xFFD6D3CD : Palette.textSecondary);
            info.setTextSize(12);
            info.setTypeface(android.graphics.Typeface.MONOSPACE);
            info.setSingleLine(true);
            info.setEllipsize(android.text.TextUtils.TruncateAt.END);
            heroChips.addView(info, new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            heroChips.setVisibility(parts.isEmpty() ? View.GONE : View.VISIBLE);
        }

        String banner = item.optString("banner", "");
        String img = !banner.isEmpty() ? banner : item.optString("poster_hd", "");
        if (img.isEmpty()) {
            img = item.optString("poster", "").replace("/cover/medium/", "/cover/large/")
                    .replace("/cover/small/", "/cover/large/");
        }
        if (heroImage != null && !img.equals(heroImageUrl)) {
            heroImageUrl = img;
            heroImage.setAlpha(1f);
            ImageLoader.load(img, heroImage, 720, 400);
        }
        heroFavOn = "Favorit".equals(row.title);
        renderHeroFav();
        if (!heroFavOn) checkHeroFav(slugOf(item));
        renderHeroDots();
    }

    /** Titik penanda hero HP: aktif 16x4dp, lainnya 4x4dp. */
    private void renderHeroDots() {
        if (heroDots == null) return;
        heroDots.removeAllViews();
        int n = heroPool.size();
        heroDots.setVisibility(n > 1 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < n; i++) {
            View dot = new View(activity);
            boolean on = i == heroIndex && heroItem != null && heroPoolRow != null
                    && slugOf(heroPool.get(i)).equals(slugOf(heroItem));
            dot.setBackgroundResource(on ? R.drawable.bg_ph_dot_active : R.drawable.bg_ph_dot);
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    Math.round((on ? 16 : 4) * density), Math.round(4 * density));
            if (i > 0) lp.setMarginStart(Math.round(4 * density));
            heroDots.addView(dot, lp);
        }
    }

    /** HP: geser hero ke kiri/kanan di antara sorotan musim ini. */
    private void stepHero(int delta) {
        if (heroPool.size() < 2 || heroPoolRow == null) return;
        heroIndex = (heroIndex + delta + heroPool.size()) % heroPool.size();
        heroItem = null;
        setHero(heroPool.get(heroIndex), heroPoolRow);
    }

    private void setupPhoneHeroSwipe() {
        View card = home.findViewById(R.id.layout_hero_card);
        if (card == null) return;
        // Gambar ikut sudut membulat kartu (tanpa ini sudut atas gambar tampak terpotong lurus).
        card.setClipToOutline(true);
        final int slop = android.view.ViewConfiguration.get(activity).getScaledTouchSlop();
        final float minSwipe = 48 * activity.getResources().getDisplayMetrics().density;
        final float[] down = new float[2];
        final boolean[] dragging = new boolean[1];
        // Geser kiri/kanan dideteksi dari jarak, bukan kecepatan fling, dan scroll vertikal
        // induk dicegah merebut sentuhan begitu gerakan lebih mendatar daripada tegak.
        card.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case android.view.MotionEvent.ACTION_DOWN:
                    down[0] = ev.getRawX();
                    down[1] = ev.getRawY();
                    dragging[0] = false;
                    v.setPressed(true);
                    return true;
                case android.view.MotionEvent.ACTION_MOVE: {
                    float dx = ev.getRawX() - down[0], dy = ev.getRawY() - down[1];
                    if (!dragging[0] && Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy)) {
                        dragging[0] = true;
                        v.setPressed(false);
                        if (v.getParent() != null) v.getParent().requestDisallowInterceptTouchEvent(true);
                    }
                    if (dragging[0]) v.setTranslationX(dx * 0.35f);
                    return true;
                }
                case android.view.MotionEvent.ACTION_UP: {
                    float dx = ev.getRawX() - down[0], dy = ev.getRawY() - down[1];
                    v.setPressed(false);
                    v.animate().translationX(0f).setDuration(150).start();
                    if (dragging[0]) {
                        if (Math.abs(dx) >= minSwipe) stepHero(dx < 0 ? 1 : -1);
                    } else if (Math.abs(dx) < slop && Math.abs(dy) < slop && heroItem != null) {
                        activity.startActivity(AnimeAdapter.detailIntent(activity, heroItem));
                    }
                    dragging[0] = false;
                    return true;
                }
                case android.view.MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    v.animate().translationX(0f).setDuration(150).start();
                    dragging[0] = false;
                    return true;
                default:
                    return true;
            }
        });
    }

    private static List<String> chipsOf(JSONObject o) {
        List<String> parts = new ArrayList<>();
        double score = o.optDouble("score", 0);
        if (score > 0) parts.add("★ " + String.format(java.util.Locale.US, "%.1f", score));
        String season = o.optString("season", "");
        if (!season.isEmpty()) parts.add(season);
        int ep = o.optInt("episode", 0);
        String cnt = o.optString("eps_counter", "");
        String eps = o.optString("eps", "");
        if (ep > 0) parts.add("Terakhir Ep " + ep);
        else if (!cnt.isEmpty() && !cnt.startsWith("?")) parts.add(cnt + " Episode");
        else if (!eps.isEmpty() && !"?".equals(eps) && !"0".equals(eps)) parts.add(eps + " Episode");
        String time = o.optString("time", "");
        if (!time.isEmpty()) parts.add("Tayang " + time);
        String type = o.optString("type", "");
        if (!type.isEmpty()) parts.add(type);
        JSONArray genres = o.optJSONArray("genres");
        for (int i = 0; genres != null && i < genres.length() && i < 3; i++) {
            String g = genres.optString(i, "");
            if (!g.isEmpty()) parts.add(g);
        }
        return parts;
    }

    /** Chip info di hero; chip yang tidak muat di lebar kolom hero disembunyikan. */
    private void renderChips(JSONObject item) {
        if (heroChips == null) return;
        heroChips.removeAllViews();
        int padH = Math.round(10 * density), padV = Math.round(3 * density), gap = Math.round(6 * density);
        for (String text : chipsOf(item)) {
            TextView c = new TextView(activity);
            if (text.startsWith("★")) {
                android.text.SpannableString sp = new android.text.SpannableString(text);
                sp.setSpan(new android.text.style.ForegroundColorSpan(Palette.warning), 0, 1, 0);
                c.setText(sp);
            } else {
                c.setText(text);
            }
            c.setTextColor(Palette.text);
            c.setTextSize(12);
            c.setSingleLine(true);
            c.setBackgroundResource(R.drawable.bg_hero_chip);
            c.setPadding(padH, padV, padH, padV);
            android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (heroChips.getChildCount() > 0) lp.setMarginStart(gap);
            heroChips.addView(c, lp);
        }
        heroChips.setVisibility(heroChips.getChildCount() > 0 ? View.VISIBLE : View.GONE);
        heroChips.post(() -> {
            int w = heroChips.getWidth();
            for (int i = 0; i < heroChips.getChildCount(); i++) {
                View c = heroChips.getChildAt(i);
                if (c.getRight() > w) c.setVisibility(View.INVISIBLE);
            }
        });
    }

    private void renderHeroFav() {
        if (heroFav == null) return;
        if (phone) {
            heroFav.setImageResource(heroFavOn ? R.drawable.ic_ph_heart_filled : R.drawable.ic_ph_heart);
            heroFav.setImageTintList(android.content.res.ColorStateList.valueOf(heroFavOn ? Palette.accent : Palette.text));
        } else {
            heroFav.setImageResource(heroFavOn ? R.drawable.ic_check : R.drawable.ic_add);
        }
        heroFav.setContentDescription(heroFavOn ? "Hapus dari favorit" : "Tambah ke favorit");
    }

    private void checkHeroFav(final String slug) {
        io.execute(() -> {
            boolean on = false;
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/bookmarks/check?slug="
                        + java.net.URLEncoder.encode(slug, "UTF-8")).openConnection();
                c.setConnectTimeout(3000);
                c.setReadTimeout(3000);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                }
                JSONObject d = new JSONObject(sb.toString()).optJSONObject("data");
                on = d != null && d.optBoolean("bookmarked", false);
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            final boolean result = on;
            activity.runOnUiThread(() -> {
                if (heroItem != null && slug.equals(slugOf(heroItem))) {
                    heroFavOn = result;
                    renderHeroFav();
                }
            });
        });
    }

    /** Tahan OK pada kartu Lanjutkan menonton: Detail / Mulai dari awal / Hapus dari riwayat. */
    private void showContinueOptions(JSONObject item) {
        final int ep = item.optInt("episode", 0);
        final int next = ep > 0 && item.optBoolean("new_episode", false) ? ep + 1 : 0;
        final List<String> labels = new ArrayList<>();
        if (next > 0) labels.add("Tonton Ep " + next + " (baru)");
        labels.add("Buka detail");
        if (ep > 0) labels.add("Putar Ep " + ep + " dari awal");
        labels.add("Hapus dari Lanjutkan menonton");
        new android.app.AlertDialog.Builder(activity)
                .setTitle(item.optString("title", ""))
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    String pick = labels.get(which);
                    if (pick.startsWith("Tonton")) {
                        Intent i = AnimeAdapter.detailIntent(activity, item);
                        i.putExtra("autoplay", true);
                        i.putExtra("play_ep", next);
                        activity.startActivity(i);
                    } else if (pick.startsWith("Buka")) {
                        activity.startActivity(AnimeAdapter.detailIntent(activity, item));
                    } else if (pick.startsWith("Putar")) {
                        restartEpisode(item, ep);
                    } else {
                        removeFromContinue(item);
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Buang posisi tersimpan episode ini (lokal + backend), lalu putar dari menit 0. */
    private void restartEpisode(JSONObject item, int ep) {
        final String slug = slugOf(item);
        activity.getSharedPreferences("tatap_player_prefs", Activity.MODE_PRIVATE).edit()
                .remove("prog_" + slug + "_" + ep).remove("dur_" + slug + "_" + ep).apply();
        io.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/progress?slug="
                        + java.net.URLEncoder.encode(slug, "UTF-8") + "&ep=" + ep).openConnection();
                c.setRequestMethod("DELETE");
                c.setConnectTimeout(3000);
                c.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            activity.runOnUiThread(() -> {
                Intent i = AnimeAdapter.detailIntent(activity, item);
                i.putExtra("autoplay", true);
                i.putExtra("play_ep", ep);
                activity.startActivity(i);
            });
        });
    }

    private void removeFromContinue(JSONObject item) {
        final String slug = slugOf(item);
        Toast.makeText(activity, "Dihapus dari Lanjutkan menonton", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/history/"
                        + java.net.URLEncoder.encode(slug, "UTF-8").replace("+", "%20")).openConnection();
                c.setRequestMethod("DELETE");
                c.setConnectTimeout(3000);
                c.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            activity.runOnUiThread(() -> load(true));
        });
    }

    private void setupHeroButtons() {
        if (!hasHero()) return;
        TvFocusHelper.attachFocusScale(heroPlay, 1.06f, 0f);
        if (heroFav != null) TvFocusHelper.attachFocusScale(heroFav, 1.1f, 0f);
        if (heroInfo != null) TvFocusHelper.attachFocusScale(heroInfo, 1.1f, 0f);
        heroPlay.setOnClickListener(v -> {
            if (heroItem == null) return;
            Intent i = AnimeAdapter.detailIntent(activity, heroItem);
            i.putExtra("autoplay", true);
            // Riwayat bisa datang dari perangkat lain lewat sinkron: kirim episodenya.
            if (heroResumeEp > 0) i.putExtra("resume_ep", heroResumeEp);
            if (heroNewEp > 0) i.putExtra("play_ep", heroNewEp);
            activity.startActivity(i);
        });
        if (heroInfo != null) heroInfo.setOnClickListener(v -> {
            if (heroItem != null) activity.startActivity(AnimeAdapter.detailIntent(activity, heroItem));
        });
        if (heroFav != null) heroFav.setOnClickListener(v -> toggleHeroFav());
    }

    private void toggleHeroFav() {
        if (heroItem == null) return;
        final JSONObject item = heroItem;
        final boolean next = !heroFavOn;
        heroFavOn = next;
        renderHeroFav();
        Toast.makeText(activity, next ? "Tersimpan ke Favorit" : "Dihapus dari Favorit", Toast.LENGTH_SHORT).show();
        io.execute(() -> {
            HttpURLConnection c = null;
            try {
                String slug = slugOf(item);
                if (next) {
                    c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/bookmarks").openConnection();
                    c.setRequestMethod("POST");
                    c.setRequestProperty("Content-Type", "application/json");
                    c.setDoOutput(true);
                    JSONObject b = new JSONObject();
                    b.put("slug", slug);
                    b.put("title", item.optString("title", ""));
                    b.put("poster", item.optString("poster", ""));
                    b.put("type", item.optString("type", ""));
                    b.put("sub", item.optString("sub", ""));
                    b.put("eps", item.optString("eps", ""));
                    b.put("score", item.optDouble("score", 0));
                    try (java.io.OutputStream os = c.getOutputStream()) {
                        os.write(b.toString().getBytes("UTF-8"));
                    }
                } else {
                    c = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/bookmarks/"
                            + java.net.URLEncoder.encode(slug, "UTF-8").replace("+", "%20")).openConnection();
                    c.setRequestMethod("DELETE");
                }
                c.setConnectTimeout(3000);
                c.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            activity.runOnUiThread(() -> load(true));
        });
    }

    boolean hasRows() {
        return !shown.isEmpty();
    }

    /** Muat baris. personalOnly=true hanya menyegarkan riwayat & favorit (murah, data lokal). */
    void load(boolean personalOnly) {
        final boolean safe = host.isSafeModeEnabled();
        for (final Row row : rows) {
            if (personalOnly && !row.personal) continue;
            final String endpoint = row.endpoint + (row.endpoint.contains("?") ? "&" : "?") + "safe_mode=" + (safe ? "1" : "0");
            io.execute(() -> {
                List<JSONObject> list = fetch(endpoint, safe);
                if (list == null) return; // gagal: pertahankan isi lama
                activity.runOnUiThread(() -> {
                    if (activity.isFinishing()) return;
                    applyRow(row, list);
                });
            });
        }
    }

    void release() {
        io.shutdownNow();
    }

    private List<JSONObject> fetch(String endpoint, boolean safe) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL("http://127.0.0.1:8767" + endpoint).openConnection();
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(20000);
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
            }
            JSONObject res = new JSONObject(sb.toString());
            if (!res.optBoolean("success")) return null;
            JSONArray arr = res.optJSONArray("data");
            JSONObject dataObj = res.optJSONObject("data");
            if (arr == null && dataObj != null) {
                arr = dataObj.optJSONArray("results");
                if (arr == null) arr = dataObj.optJSONArray("items");
            }
            List<JSONObject> out = new ArrayList<>();
            if (arr == null) return out;
            for (int i = 0; i < arr.length() && out.size() < MAX_ITEMS_PER_ROW; i++) {
                JSONObject it = arr.optJSONObject(i);
                if (it == null || it.optBoolean("is_header", false)) continue;
                if (safe && host.isAdultAnime(it)) continue;
                out.add(it);
            }
            return out;
        } catch (Exception e) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void applyRow(Row row, List<JSONObject> list) {
        row.items = list;
        int idx = shown.indexOf(row);
        if (list.isEmpty()) {
            if (idx >= 0) {
                shown.remove(idx);
                rowsAdapter.notifyItemRemoved(idx);
            }
            return;
        }
        row.adapter.setData(list);
        if (idx >= 0) {
            // Baris sudah tampil: perbarui jumlah judul tanpa rebind (fokus tidak terganggu).
            RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(idx);
            if (vh instanceof RowHolder) bindCount((RowHolder) vh, row);
            return;
        }
        // Sisipkan sesuai urutan ROWS.
        int insertAt = 0;
        for (Row r : rows) {
            if (r == row) break;
            if (shown.contains(r)) insertAt++;
        }
        shown.add(insertAt, row);
        rowsAdapter.notifyItemInserted(insertAt);
        if (phone) {
            // HP: hero = sorotan dari baris "Musim ini" (5 judul pertama, digeser dengan jari).
            if (row.title.equals("Musim ini")) {
                heroPool.clear();
                heroPool.addAll(list.subList(0, Math.min(5, list.size())));
                heroPoolRow = row;
                heroIndex = 0;
                heroItem = null;
                setHero(heroPool.get(0), row);
            } else if (heroItem == null) {
                setHero(list.get(0), row);
            }
            return;
        }
        if (insertAt == 0 && !list.isEmpty() && !isHeroButton(activity.getCurrentFocus())
                && positionOf(activity.getCurrentFocus()) == null) {
            heroItem = null;
            setHero(list.get(0), row);
        }
        if (insertAt == 0 && !rv.canScrollVertically(-1)) rv.scrollToPosition(0);
    }

    // ------------------------------------------------------------------ remote

    /** Kembalikan true bila tombol ditangani di sini. */
    boolean handleKey(KeyEvent event, View focused, boolean focusInSidebar) {
        if (event.getAction() != KeyEvent.ACTION_DOWN || focused == null || shown.isEmpty()) return false;
        int kc = event.getKeyCode();
        boolean dpad = kc == KeyEvent.KEYCODE_DPAD_UP || kc == KeyEvent.KEYCODE_DPAD_DOWN
                || kc == KeyEvent.KEYCODE_DPAD_LEFT || kc == KeyEvent.KEYCODE_DPAD_RIGHT;
        if (!dpad) return false;

        boolean top = host.topMenu();
        if (focusInSidebar && top) {
            if (kc != KeyEvent.KEYCODE_DPAD_DOWN) return false;
            if (hasHero() && heroPlay.getVisibility() == View.VISIBLE) heroPlay.requestFocus();
            else focusRowCol(Math.min(lastRow, shown.size() - 1), lastCol);
            return true;
        }
        if (focusInSidebar) {
            if (kc == KeyEvent.KEYCODE_DPAD_RIGHT) {
                focusRowCol(Math.min(lastRow, shown.size() - 1), lastCol);
                return true;
            }
            return false;
        }

        if (isHeroButton(focused)) {
            switch (kc) {
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    focusRowCol(Math.min(lastRow, shown.size() - 1), lastCol);
                    return true;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (top) focusTop();
                    return true;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (focused == heroPlay) {
                        if (top) return true;
                        View target = host.sidebarTarget();
                        if (target != null) target.requestFocus();
                    } else {
                        (focused == heroInfo ? heroFav : heroPlay).requestFocus();
                    }
                    return true;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (focused == heroPlay && heroFav != null) heroFav.requestFocus();
                    else if (focused == heroFav && heroInfo != null) heroInfo.requestFocus();
                    return true;
            }
            return false;
        }

        int[] pos = positionOf(focused);
        if (pos == null) return false;
        int row = pos[0], col = pos[1];
        RecyclerView inner = innerAt(row);

        // Tahan tombol: buang repeat selama masih bergulir, supaya fokus tidak meloncat.
        if (event.getRepeatCount() > 0 && (rv.getScrollState() != RecyclerView.SCROLL_STATE_IDLE
                || (inner != null && inner.getScrollState() != RecyclerView.SCROLL_STATE_IDLE))) {
            return true;
        }

        if (grid) return handleGridKey(kc, row, col);

        switch (kc) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (col == 0) {
                    if (!top) focusTop();
                    return true;
                }
                return false;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                return col >= shown.get(row).items.size() - 1; // ujung baris: diam
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                int target = row + (kc == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
                if (target < 0 && hasHero() && heroPlay.getVisibility() == View.VISIBLE) {
                    // Atas dari baris pertama: ke tombol hero untuk anime yang sedang disorot.
                    rv.removeCallbacks(heroFromFocus);
                    showHeroFromFocus();
                    heroPlay.requestFocus();
                    return true;
                }
                if (target < 0 && top) {
                    focusTop();
                    return true;
                }
                if (target < 0 || target >= shown.size()) return true;
                View card = inner != null ? inner.findContainingItemView(focused) : null;
                int x = card != null ? card.getLeft() : 0;
                focusRowAtX(target, x);
                return true;
            }
        }
        return false;
    }

    /** Fokus ke tab aktif (sidebar kiri atau menu atas). */
    private void focusTop() {
        View target = host.sidebarTarget();
        if (target != null) target.requestFocus();
    }

    /** Grid: kiri/kanan dalam satu baris poster, atas/bawah per baris poster lalu ke kategori lain. */
    private boolean handleGridKey(int kc, int row, int col) {
        int span = gridSpan();
        int size = shown.get(row).items.size();
        switch (kc) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (col % span == 0) {
                    if (!host.topMenu()) focusTop();
                } else {
                    focusRowCol(row, col - 1);
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (col % span != span - 1 && col + 1 < size) focusRowCol(row, col + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                if (col + span < size) {
                    focusRowCol(row, col + span);
                } else if ((size - 1) / span > col / span) {
                    focusRowCol(row, size - 1); // baris poster terakhir yang tidak penuh
                } else if (row + 1 < shown.size()) {
                    focusRowCol(row + 1, Math.min(col % span, shown.get(row + 1).items.size() - 1));
                }
                return true;
            case KeyEvent.KEYCODE_DPAD_UP:
                if (col >= span) {
                    focusRowCol(row, col - span);
                } else if (row > 0) {
                    int prevSize = shown.get(row - 1).items.size();
                    int lineStart = (prevSize - 1) / span * span;
                    focusRowCol(row - 1, Math.min(lineStart + col, prevSize - 1));
                } else if (hasHero() && heroPlay.getVisibility() == View.VISIBLE) {
                    rv.removeCallbacks(heroFromFocus);
                    showHeroFromFocus();
                    heroPlay.requestFocus();
                } else if (host.topMenu()) {
                    focusTop();
                }
                return true;
        }
        return false;
    }

    /**
     * Grid: taruh baris poster yang difokus di atas daftar. Baris pertama sebuah kategori
     * ikut menampilkan judul kategori. Dilakukan sendiri karena satu kategori bisa lebih
     * tinggi dari layar, dan pengukuran ulang daftar luar menelan gulir bawaan.
     */
    private void scrollGridLineToTop(int row, int col) {
        RecyclerView inner = innerAt(row);
        RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(row);
        if (inner == null || vh == null) return;
        RecyclerView.ViewHolder card = inner.findViewHolderForAdapterPosition(col);
        if (card == null) return;
        int top;
        if (col < gridSpan()) {
            top = vh.itemView.getTop();
        } else {
            Rect r = new Rect();
            card.itemView.getDrawingRect(r);
            rv.offsetDescendantRectToMyCoords(card.itemView, r);
            top = r.top - Math.round(10 * density);
        }
        int dy = top - rv.getPaddingTop();
        if (dy != 0) rv.scrollBy(0, dy);
    }

    /** [baris, kolom] dari view yang difokus, atau null jika bukan kartu beranda. */
    private int[] positionOf(View v) {
        if (v == null || rv.getVisibility() != View.VISIBLE) return null;
        View rowView = rv.findContainingItemView(v);
        if (rowView == null) return null;
        int row = rv.getChildAdapterPosition(rowView);
        RecyclerView inner = rowView.findViewById(R.id.rv_home_row_items);
        if (row == RecyclerView.NO_POSITION || inner == null) return null;
        View card = inner.findContainingItemView(v);
        if (card == null) return null;
        int col = inner.getChildAdapterPosition(card);
        return col == RecyclerView.NO_POSITION ? null : new int[]{row, col};
    }

    private RecyclerView innerAt(int row) {
        RecyclerView.ViewHolder vh = rv.findViewHolderForAdapterPosition(row);
        return vh == null ? null : vh.itemView.findViewById(R.id.rv_home_row_items);
    }

    private void focusRowAtX(int row, int x) {
        if (row < 0 || row >= shown.size()) return;
        RecyclerView inner = innerAt(row);
        if (inner == null) {
            rv.scrollToPosition(row);
            rv.post(() -> focusRowAtX(row, x));
            return;
        }
        View best = null;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 0; i < inner.getChildCount(); i++) {
            View c = inner.getChildAt(i);
            if (c.getRight() <= 0 || c.getLeft() >= inner.getWidth()) continue;
            int dist = Math.abs(c.getLeft() - x);
            if (dist < bestDist) {
                bestDist = dist;
                best = c;
            }
        }
        if (best != null) best.requestFocus();
    }

    private void focusRowCol(int row, int col) {
        if (row < 0 || row >= shown.size()) return;
        RecyclerView inner = innerAt(row);
        if (inner == null) {
            rv.scrollToPosition(row);
            rv.post(() -> focusRowCol(row, col));
            return;
        }
        RecyclerView.ViewHolder card = inner.findViewHolderForAdapterPosition(col);
        if (card != null) {
            card.itemView.requestFocus();
            if (grid) rv.post(() -> scrollGridLineToTop(row, col));
        } else if (grid) {
            rv.scrollToPosition(row);
            inner.post(() -> {
                RecyclerView.ViewHolder c = inner.findViewHolderForAdapterPosition(col);
                if (c != null) c.itemView.requestFocus();
            });
        } else {
            focusRowAtX(row, 0);
        }
    }

    // ------------------------------------------------------------------ adapter

    private final class RowsAdapter extends RecyclerView.Adapter<RowHolder> {
        RowsAdapter() {
            setHasStableIds(true);
        }

        @Override
        public long getItemId(int position) {
            Row r = shown.get(position);
            for (int i = 0; i < rows.length; i++) if (rows[i] == r) return i;
            return position;
        }

        @NonNull
        @Override
        public RowHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_home_row, parent, false);
            return new RowHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull RowHolder h, int position) {
            Row r = shown.get(position);
            h.row = r;
            h.title.setText(r.title);
            bindCount(h, r);
            h.applyMode();
            if (h.items.getAdapter() != r.adapter) h.items.swapAdapter(r.adapter, false);
            if (r.scrollState != null) {
                h.items.getLayoutManager().onRestoreInstanceState(r.scrollState);
            } else {
                h.items.scrollToPosition(0);
            }
        }

        @Override
        public void onViewRecycled(@NonNull RowHolder h) {
            if (h.row != null) h.row.scrollState = h.items.getLayoutManager().onSaveInstanceState();
            h.row = null;
        }

        @Override
        public int getItemCount() {
            return shown.size();
        }
    }

    private static void bindCount(RowHolder h, Row r) {
        if (h.count == null) return;
        int n = r.items.size();
        h.count.setText(n >= MAX_ITEMS_PER_ROW ? n + "+ judul" : n + " judul");
    }

    private final class RowHolder extends RecyclerView.ViewHolder {
        final TextView title, count;
        final RecyclerView items;
        Row row;

        RowHolder(@NonNull View v) {
            super(v);
            title = v.findViewById(R.id.tv_home_row_title);
            count = v.findViewById(R.id.tv_home_row_count);
            items = v.findViewById(R.id.rv_home_row_items);
            LinearLayoutManager lm = new LinearLayoutManager(v.getContext(), LinearLayoutManager.HORIZONTAL, false) {
                @Override
                public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                             @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
                    // Sisakan setengah kartu terlihat di kiri/kanan kartu fokus sebagai petunjuk masih ada isi.
                    int peek = child.getWidth() / 2;
                    int dx = 0;
                    if (child.getRight() + peek > parent.getWidth() - parent.getPaddingRight()) {
                        dx = child.getRight() + peek - (parent.getWidth() - parent.getPaddingRight());
                    } else if (child.getLeft() - peek < parent.getPaddingLeft()) {
                        dx = child.getLeft() - peek - parent.getPaddingLeft();
                    }
                    if (dx == 0) return false;
                    parent.scrollBy(dx, 0); // tanpa animasi, alasan sama dengan gulir vertikal
                    return true;
                }
            };
            lm.setInitialPrefetchItemCount(8);
            linear = lm;
            items.setLayoutManager(lm);
            final int cardW = Math.round((phone ? 108 : 132) * density);
            if (phone) {
                // Figma Phone: header 16sp medium + jumlah mono 12sp, tepi 16dp, jarak kartu 12dp.
                View header = (View) title.getParent();
                ViewGroup.MarginLayoutParams hlp = (ViewGroup.MarginLayoutParams) header.getLayoutParams();
                hlp.leftMargin = hlp.rightMargin = Math.round(16 * density);
                hlp.bottomMargin = Math.round(10 * density);
                header.setLayoutParams(hlp);
                title.setTextSize(16);
                items.setPadding(Math.round(10 * density), 0, Math.round(10 * density), 0);
                v.setPadding(0, Math.round(16 * density), 0, 0);
            }
            // Kartu dipakai bersama semua baris: Grid = selebar kolom, baris geser = 132dp.
            items.addOnChildAttachStateChangeListener(new RecyclerView.OnChildAttachStateChangeListener() {
                @Override
                public void onChildViewAttachedToWindow(@NonNull View view) {
                    ViewGroup.LayoutParams lp = view.getLayoutParams();
                    int want = grid ? gridCardWidth(items.getWidth()) : cardW;
                    if (lp != null && lp.width != want) lp.width = want;
                }

                @Override
                public void onChildViewDetachedFromWindow(@NonNull View view) {}
            });
            // Sidebar dibuka/ditutup mengubah lebar kisi: sesuaikan lebar kartu yang sudah tampil.
            items.addOnLayoutChangeListener((lv, l, t, r, b, ol, ot, or, ob) -> {
                if (!grid || r - l == or - ol || r - l <= gridContentWidth() / 2) return;
                int want = gridCardWidth(r - l);
                boolean changed = false;
                for (int i = 0; i < items.getChildCount(); i++) {
                    ViewGroup.LayoutParams lp = items.getChildAt(i).getLayoutParams();
                    if (lp.width != want) {
                        lp.width = want;
                        changed = true;
                    }
                }
                if (changed) items.post(items::requestLayout);
            });
            items.setRecycledViewPool(cardPool);
            items.setItemAnimator(null);
        }

        private final LinearLayoutManager linear;
        private GridLayoutManager gridLm;

        /** Baris geser (Modern/Klasik) atau kisi tanpa gulir sendiri (Grid; gulir ikut daftar luar). */
        void applyMode() {
            if (grid) {
                int span = gridSpan();
                if (gridLm == null || gridLm.getSpanCount() != span) {
                    gridLm = new GridLayoutManager(itemView.getContext(), span) {
                        @Override
                        public boolean canScrollVertically() {
                            return false;
                        }

                        @Override
                        public boolean requestChildRectangleOnScreen(@NonNull RecyclerView parent, @NonNull View child,
                                                                     @NonNull Rect rect, boolean immediate, boolean focusedChildVisible) {
                            return false; // daftar luar yang menggulir
                        }
                    };
                }
                if (items.getLayoutManager() != gridLm) items.setLayoutManager(gridLm);
            } else if (items.getLayoutManager() != linear) {
                items.setLayoutManager(linear);
            }
        }
    }
}
