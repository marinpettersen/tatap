package id.tatap.app;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.google.android.material.button.MaterialButton;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

import androidx.annotation.NonNull;
import androidx.cardview.widget.CardView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.google.android.material.card.MaterialCardView;

public class DetailActivity extends Activity {
    private String slug;
    private String title;
    private String poster;
    private String type;
    private String eps;
    private String sub;
    private String epsCounter;
    private String synopsis;
    private String studio;
    private String season;
    private String year;
    private String status;
    private String source;
    private String genresStr;
    private String mode = "sub";
    private double score = 0.0;

    private TextView tvTitle, tvTitleFull, tvSlug, tvTypeBadge;
    private TextView tvScore, tvStatus, tvInfoLine;
    private View layoutSynopsis, hsvGenres;
    private LinearLayout llGenres;
    private TextView tvSynopsis, btnToggleSynopsis;
    private boolean isSynopsisExpanded = false;
    private ImageView ivPoster;
    private ImageButton btnBack;
    private Button btnQuickPlay, btnBookmark, btnSortOrder;
    private boolean isBookmarked = false;
    private ProgressBar pbLoading;
    private RecyclerView rvEpisodes;
    private EpisodeAdapter adapter;
    /** Episode selesai menurut backend (ikut tersinkron antar perangkat). */
    private final Set<Integer> syncedWatched = java.util.Collections.synchronizedSet(new HashSet<>());

    private SharedPreferences prefs;
    private final List<Integer> originalEpisodes = new ArrayList<>();
    private boolean isAscending = true;

    private View layoutSeasons;
    private RecyclerView rvSeasons;
    private SeasonAdapter seasonAdapter;

    private RecyclerView rvEpisodeRanges;
    private RangeAdapter rangeAdapter;
    private EpisodeRange activeRange = null;

    static class EpisodeRange {
        final int start;
        final int end;
        final String label;
        final boolean isAll;

        EpisodeRange(int start, int end, String label, boolean isAll) {
            this.start = start;
            this.end = end;
            this.label = label;
            this.isAll = isAll;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Palette.apply(this);
        super.onCreate(savedInstanceState);
        newTvLayout = TvFocusHelper.useNewTvLayout(this);
        phone = !TvFocusHelper.isTv(this);
        setContentView(newTvLayout ? R.layout.activity_detail_tv
                : phone ? R.layout.activity_detail_phone : R.layout.activity_detail);

        slug = getIntent().getStringExtra("slug");
        autoplayPending = getIntent().getBooleanExtra("autoplay", false);
        resumeEp = getIntent().getIntExtra("resume_ep", 0);
        String passedMode = getIntent().getStringExtra("mode");
        mode = (passedMode != null && !passedMode.isEmpty() && "dub".equalsIgnoreCase(passedMode)) ? "dub" : "sub";
        title = getIntent().getStringExtra("title");
        poster = getIntent().getStringExtra("poster");
        type = getIntent().getStringExtra("type");
        eps = getIntent().getStringExtra("eps");
        sub = getIntent().getStringExtra("sub");
        epsCounter = getIntent().getStringExtra("eps_counter");
        synopsis = getIntent().getStringExtra("synopsis");
        score = getIntent().getDoubleExtra("score", 0.0);
        studio = getIntent().getStringExtra("studio");
        season = getIntent().getStringExtra("season");
        year = getIntent().getStringExtra("year");
        status = getIntent().getStringExtra("status");
        source = getIntent().getStringExtra("source");
        genresStr = getIntent().getStringExtra("genres");

        prefs = getSharedPreferences("tatap_history", Context.MODE_PRIVATE);

        tvTitle = findViewById(R.id.tv_detail_title);
        tvTitleFull = findViewById(R.id.tv_detail_title_full);
        tvSlug = findViewById(R.id.tv_detail_slug);
        tvTypeBadge = findViewById(R.id.tv_detail_type_badge);
        tvScore = findViewById(R.id.tv_detail_score);
        tvStatus = findViewById(R.id.tv_detail_status);
        tvInfoLine = findViewById(R.id.tv_detail_info_line);
        hsvGenres = findViewById(R.id.hsv_detail_genres);
        llGenres = findViewById(R.id.ll_detail_genres);
        layoutSynopsis = findViewById(R.id.layout_detail_synopsis);
        tvSynopsis = findViewById(R.id.tv_detail_synopsis);
        btnToggleSynopsis = findViewById(R.id.btn_toggle_synopsis);
        ivPoster = findViewById(R.id.iv_detail_poster);
        btnQuickPlay = findViewById(R.id.btn_quick_play);
        btnSortOrder = findViewById(R.id.btn_sort_order);
        pbLoading = findViewById(R.id.pb_detail_loading);
        btnBack = findViewById(R.id.btn_back);
        rvEpisodes = findViewById(R.id.rv_episodes);
        layoutSeasons = findViewById(R.id.layout_detail_seasons);
        rvSeasons = findViewById(R.id.rv_detail_seasons);
        rvEpisodeRanges = findViewById(R.id.rv_episode_ranges);

        tvTitle.setText(title != null ? title : "Detail Anime");
        tvTitleFull.setText(title != null ? title : "Anime");
        setupSynopsis(synopsis);
        setupMetadata(score, status, studio, season, year, source, genresStr);

        String badgeText = (type != null && !type.isEmpty() ? type : "ANIME")
                + (epsCounter != null && !epsCounter.isEmpty() ? " · " + epsCounter + " EP" : (eps != null && !eps.isEmpty() ? " · " + eps + " EP" : ""))
                + (sub != null && !sub.isEmpty() ? " · " + sub : "");
        tvTypeBadge.setText(badgeText);
        tvSlug.setText("Memuat episode...");
        if (phone) updatePhoneStatLine();

        if (newTvLayout) {
            // TV: key art besar di latar. Banner landscape bila ada, poster sebagai cadangan.
            String banner = getIntent().getStringExtra("banner");
            String posterHd = getIntent().getStringExtra("poster_hd");
            boolean hasBanner = banner != null && !banner.isEmpty();
            String art = hasBanner ? banner : (posterHd != null && !posterHd.isEmpty() ? posterHd : poster);
            if (art != null && !art.isEmpty()) {
                ivPoster.setAlpha(hasBanner ? 0.9f : 0.5f);
                ImageLoader.load(art, ivPoster, 640, 360);
            }
        } else if (poster != null && !poster.isEmpty()) {
            ImageLoader.load(poster, ivPoster);
        }
        if (phone) {
            // HP: banner AniList di atas, poster menumpang di kiri bawahnya.
            android.widget.ImageView banner = findViewById(R.id.iv_detail_banner);
            String b = getIntent().getStringExtra("banner");
            String hd = getIntent().getStringExtra("poster_hd");
            String art = b != null && !b.isEmpty() ? b : (hd != null && !hd.isEmpty() ? hd : poster);
            if (banner != null && art != null && !art.isEmpty()) ImageLoader.load(art, banner, 720, 440);
            View posterBox = findViewById(R.id.layout_detail_poster);
            if (posterBox != null) posterBox.setClipToOutline(true);
            ivPoster.setClipToOutline(true);
            ivPoster.setOutlineProvider(new android.view.ViewOutlineProvider() {
                @Override
                public void getOutline(View v, android.graphics.Outline o) {
                    o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), 6 * getResources().getDisplayMetrics().density);
                }
            });
            if (poster != null && !poster.isEmpty()) {
                ImageLoader.load(poster.replace("/cover/medium/", "/cover/large/").replace("/cover/small/", "/cover/large/"), ivPoster);
            }
            View fav = findViewById(R.id.btn_detail_fav);
            if (fav != null) fav.setOnClickListener(v -> {
                HapticHelper.performHeavyClick(v);
                toggleBookmark();
            });
            checkBookmarkStatus();
            showAllBtn = findViewById(R.id.btn_show_all_eps);
            if (showAllBtn != null) showAllBtn.setOnClickListener(v -> {
                HapticHelper.performTick(v);
                showAllEpisodes = true;
                updateEpisodeDisplay();
            });
        }

        btnBack.setOnClickListener(v -> {
            HapticHelper.performTick(v);
            finish();
        });
        btnBookmark = findViewById(R.id.btn_detail_bookmark);
        if (newTvLayout) {
            // Gaya tombol hero beranda: putih saat difokus, transparan saat tidak.
            attachTvPillFocus(btnBack);
            attachTvPillFocus(btnQuickPlay);
            // Tombol paling kiri membesar ke kanan, agar tidak terpotong tepi kolom.
            btnQuickPlay.setPivotX(0f);
            attachTvPillFocus(btnBookmark);
            View tr = findViewById(R.id.btn_detail_trailer);
            if (tr instanceof MaterialButton) attachTvPillFocus((MaterialButton) tr);
        } else {
            TvFocusHelper.attachFocusScale(btnBack, 1.1f, 6f);
            TvFocusHelper.attachFocusScale(btnQuickPlay, 1.05f, 6f);
            if (btnBookmark != null) TvFocusHelper.attachFocusScale(btnBookmark, 1.05f, 6f);
        }
        if (btnBookmark != null) {
            btnBookmark.setOnClickListener(v -> {
                HapticHelper.performHeavyClick(v);
                toggleBookmark();
            });
            checkBookmarkStatus();
        }
        TvFocusHelper.attachFocusScale(btnSortOrder, 1.05f, 6f);

        if (newTvLayout) {
            // TV: satu baris episode horizontal di bawah layar.
            rvEpisodes.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this, androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false));
        } else {
            int epSpan = getResources().getInteger(R.integer.episode_grid_columns);
            rvEpisodes.setLayoutManager(new GridLayoutManager(this, epSpan));
        }
        adapter = new EpisodeAdapter();
        rvEpisodes.setAdapter(adapter);
        if (TvFocusHelper.isTv(this)) {
            rvEpisodes.setItemViewCacheSize(8);
        }

        if (rvEpisodeRanges != null) {
            rvEpisodeRanges.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this, androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false));
            rangeAdapter = new RangeAdapter();
            rvEpisodeRanges.setAdapter(rangeAdapter);
        }

        if (rvSeasons != null) {
            rvSeasons.setLayoutManager(new androidx.recyclerview.widget.LinearLayoutManager(this, androidx.recyclerview.widget.LinearLayoutManager.HORIZONTAL, false));
            seasonAdapter = new SeasonAdapter();
            rvSeasons.setAdapter(seasonAdapter);
        }

        btnSortOrder.setOnClickListener(v -> {
            HapticHelper.performTick(v);
            isAscending = !isAscending;
            btnSortOrder.setText(phone ? (isAscending ? "1–N" : "N–1") : isAscending ? "Urut 1 – N" : "Urut N – 1");
            updateEpisodeDisplay();
        });

        btnQuickPlay.setOnClickListener(v -> {
            HapticHelper.performClick(v);
            int targetEp = lastPlayedEp();
            if (targetEp <= 0) {
                if (!originalEpisodes.isEmpty()) {
                    targetEp = originalEpisodes.get(0);
                } else {
                    targetEp = 1;
                }
            }
            playEpisode(targetEp);
        });

        updateQuickPlayButton();
        updateTvFocusChains();
        if (TvFocusHelper.isTv(this)) {
            btnQuickPlay.post(() -> btnQuickPlay.requestFocus());
        }
        loadEpisodes();
        loadRelations();
        loadSimilar();
    }

    private String trailerUrl;
    private boolean similarShown = false;

    /** "Mirip dengan ini" + trailer dari AniList (lewat backend). */
    private void loadSimilar() {
        if (slug == null || slug.isEmpty()) return;
        final String s0 = slug;
        new Thread(() -> {
            try {
                String u = "http://127.0.0.1:8767/api/anime/" + URLEncoder.encode(s0, "UTF-8") + "/similar"
                        + "?title=" + URLEncoder.encode(title != null ? title : "", "UTF-8");
                HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(30000);
                java.io.InputStream in = conn.getInputStream();
                String body = new String(readAllBytesCompat(in), java.nio.charset.StandardCharsets.UTF_8);
                in.close();
                conn.disconnect();
                JSONObject res = new JSONObject(body);
                if (!res.optBoolean("success")) return;
                JSONObject data = res.getJSONObject("data");
                JSONObject tr = data.optJSONObject("trailer");
                String url = null;
                if (tr != null && !tr.optString("id").isEmpty()) {
                    url = "dailymotion".equals(tr.optString("site"))
                            ? "https://www.dailymotion.com/video/" + tr.optString("id")
                            : "https://www.youtube.com/watch?v=" + tr.optString("id");
                }
                List<JSONObject> items = new ArrayList<>();
                JSONArray arr = data.optJSONArray("items");
                if (arr != null) for (int i = 0; i < arr.length(); i++) items.add(arr.getJSONObject(i));
                final String trailer = url;
                runOnUiThread(() -> {
                    if (isFinishing() || !s0.equals(slug)) return;
                    showTrailerButton(trailer);
                    showSimilar(items);
                });
            } catch (Exception ignored) {}
        }).start();
    }

    private void showTrailerButton(String url) {
        trailerUrl = url;
        View b = findViewById(R.id.btn_detail_trailer);
        if (b == null) return;
        b.setVisibility(url != null ? View.VISIBLE : View.GONE);
        b.setOnClickListener(v -> {
            if (trailerUrl == null) return;
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(trailerUrl)));
            } catch (Exception e) {
                Toast.makeText(this, "Tidak ada aplikasi untuk memutar trailer", Toast.LENGTH_SHORT).show();
            }
        });
        if (newTvLayout && b instanceof MaterialButton) applyTvPillColors((MaterialButton) b, b.hasFocus());
    }

    private void showSimilar(List<JSONObject> items) {
        View section = findViewById(R.id.layout_detail_similar);
        RecyclerView rv = findViewById(R.id.rv_detail_similar);
        if (section == null || rv == null || items.isEmpty()) return;
        float d = getResources().getDisplayMetrics().density;
        boolean tv = TvFocusHelper.isTv(this);
        AnimeAdapter a = new AnimeAdapter(this);
        a.setCompactCard(Math.round((tv ? 112 : 108) * d), Math.round((tv ? 150 : 144) * d));
        rv.setLayoutManager(new LinearLayoutManager(this, LinearLayoutManager.HORIZONTAL, false));
        rv.setAdapter(a);
        if (phone && section instanceof ViewGroup && ((ViewGroup) section).getChildCount() > 0) {
            // HP: judul sejajar tepi 16dp, kartu bergulir sampai tepi layar.
            View head = ((ViewGroup) section).getChildAt(0);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) head.getLayoutParams();
            lp.setMarginStart(Math.round(16 * d));
            head.setLayoutParams(lp);
            section.setPadding(0, Math.round(24 * d), 0, 0);
            rv.setPadding(Math.round(10 * d), 0, Math.round(10 * d), 0);
            rv.setNestedScrollingEnabled(false);
        }
        a.setData(items);
        section.setVisibility(View.VISIBLE);
        if (newTvLayout) setupTvSimilarSlide(section, rv);
    }

    /**
     * TV: bagian "Mirip dengan ini" menunggu di bawah layar. Saat fokus turun ke sana, kolom
     * detail bergeser naik setinggi bagian itu; saat fokus kembali ke atas, posisinya pulih.
     */
    private void setupTvSimilarSlide(View section, RecyclerView rv) {
        final View column = findViewById(R.id.layout_detail_tv_column);
        if (column == null) return;
        section.post(() -> section.setTranslationY(section.getHeight() + 16 * getResources().getDisplayMetrics().density));
        // Turun dari baris episode ke kartu pertama "Mirip dengan ini".
        if (rvEpisodes != null) rvEpisodes.setNextFocusDownId(R.id.rv_detail_similar);
        rv.setNextFocusUpId(R.id.rv_episodes);
        getWindow().getDecorView().getViewTreeObserver().addOnGlobalFocusChangeListener((oldF, newF) -> {
            boolean in = newF != null && isDescendant(section, newF);
            if (in == similarShown) return;
            similarShown = in;
            float shift = section.getHeight() + 16 * getResources().getDisplayMetrics().density;
            column.animate().translationY(in ? -shift : 0f).setDuration(220).start();
            section.animate().translationY(in ? 0f : shift).setDuration(220).start();
        });
    }

    private static boolean isDescendant(View parent, View v) {
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) {
            if (p == parent) return true;
        }
        return v == parent;
    }

    private void updateTvFocusChains() {
        if (!TvFocusHelper.isTv(this)) return;

        boolean hasSeasons = (layoutSeasons != null && layoutSeasons.getVisibility() == View.VISIBLE);
        boolean hasRanges = (rvEpisodeRanges != null && rvEpisodeRanges.getVisibility() == View.VISIBLE);

        if (btnBack != null) {
            btnBack.setNextFocusRightId(hasSeasons ? R.id.rv_detail_seasons : R.id.btn_sort_order);
            btnBack.setNextFocusDownId(R.id.btn_quick_play);
        }

        if (btnSortOrder != null) {
            btnSortOrder.setNextFocusUpId(hasSeasons ? R.id.rv_detail_seasons : R.id.btn_back);
            btnSortOrder.setNextFocusDownId(hasRanges ? R.id.rv_episode_ranges : R.id.rv_episodes);
            btnSortOrder.setNextFocusLeftId(R.id.btn_quick_play);
        }

        if (rvEpisodeRanges != null) {
            rvEpisodeRanges.setNextFocusUpId(R.id.btn_sort_order);
            rvEpisodeRanges.setNextFocusDownId(R.id.rv_episodes);
            rvEpisodeRanges.setNextFocusLeftId(R.id.btn_quick_play);
        }

        if (rvEpisodes != null) {
            rvEpisodes.setNextFocusUpId(hasRanges ? R.id.rv_episode_ranges : R.id.btn_sort_order);
            rvEpisodes.setNextFocusLeftId(R.id.btn_quick_play);
        }

        if (rvSeasons != null) {
            rvSeasons.setNextFocusUpId(R.id.btn_back);
            rvSeasons.setNextFocusDownId(R.id.btn_sort_order);
            rvSeasons.setNextFocusLeftId(R.id.btn_back);
        }
    }

    private long lastResumeTimeMs = 0;

    @Override
    protected void onResume() {
        super.onResume();
        Palette.load(this);
        lastResumeTimeMs = SystemClock.uptimeMillis();
        updateQuickPlayButton();
        if (adapter != null) {
            adapter.refreshWatched();
        }
        loadWatchedFromBackend();
        updateTvFocusChains();
        if (TvFocusHelper.isTv(this)) {
            // Alihkan fokus remote TV ke tombol lanjutkan atau daftar episode (jangan tertinggal di btnBack)
            getWindow().getDecorView().postDelayed(() -> {
                if (!isFinishing() && !isDestroyed()) {
                    if (btnQuickPlay != null && btnQuickPlay.getVisibility() == View.VISIBLE) {
                        btnQuickPlay.requestFocus();
                    } else if (rvEpisodes != null) {
                        rvEpisodes.requestFocus();
                    }
                }
            }, 150);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getKeyCode() == KeyEvent.KEYCODE_BACK && TvFocusHelper.isTv(this)) {
            // Khusus Android TV: gesture/tombol back di HP tidak boleh ikut terbuang oleh debounce ini.
            // Filter debounce: abaikan pulsa back bocoran dalam 450ms pertama setelah kembali dari PlayerActivity
            if (SystemClock.uptimeMillis() - lastResumeTimeMs < 450) {
                return true;
            }
        }
        // TV: dari "Mirip dengan ini", atas/back kembali ke baris episode. Posisi layout tidak ikut
        // bergeser bersama animasi, jadi pencarian fokus bawaan bisa melompat ke tombol Putar.
        if (newTvLayout && similarShown && event.getAction() == KeyEvent.ACTION_DOWN
                && (event.getKeyCode() == KeyEvent.KEYCODE_DPAD_UP || event.getKeyCode() == KeyEvent.KEYCODE_BACK)
                && rvEpisodes != null && rvEpisodes.getChildCount() > 0) {
            if (event.getRepeatCount() == 0) rvEpisodes.requestFocus();
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private void attachTvPillFocus(View v) {
        if (v == null) return;
        v.setFocusable(true);
        v.setFocusableInTouchMode(false);
        v.setOnFocusChangeListener((view, hasFocus) -> {
            float s = hasFocus ? 1.06f : 1f;
            view.animate().cancel();
            view.animate().scaleX(s).scaleY(s).setDuration(80).withLayer().start();
            if (view instanceof com.google.android.material.button.MaterialButton) {
                applyTvPillColors((com.google.android.material.button.MaterialButton) view, hasFocus);
            }
        });
    }

    private static void applyTvPillColors(com.google.android.material.button.MaterialButton b, boolean focused) {
        // Fokus = pil terbalik (warna teks sebagai latar). Tak terfokus: tombol putar = aksen solid,
        // tombol lain (Favorit/Trailer) = surface. Semua ikut tema.
        boolean primary = b.getId() == R.id.btn_quick_play;
        int fg = focused ? Palette.bgRoot : primary ? Palette.onAccent : Palette.text;
        int bg = focused ? Palette.text : primary ? Palette.accent : Palette.surfaceElevated;
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(bg));
        b.setStrokeWidth(0);
        b.setTextColor(fg);
        b.setIconTint(android.content.res.ColorStateList.valueOf(fg));
    }

    private void updateQuickPlayButton() {
        int lastEp = lastPlayedEp();
        if (phone && btnQuickPlay instanceof com.google.android.material.button.MaterialButton) {
            com.google.android.material.button.MaterialButton mb = (com.google.android.material.button.MaterialButton) btnQuickPlay;
            mb.setText(lastEp > 0 ? "Lanjutkan · Ep " + lastEp : "Tonton · Ep 1");
            mb.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Palette.accent));
            mb.setTextColor(Palette.onAccent);
            mb.setIconTint(android.content.res.ColorStateList.valueOf(Palette.onAccent));
            return;
        }
        if (newTvLayout && btnQuickPlay instanceof com.google.android.material.button.MaterialButton) {
            com.google.android.material.button.MaterialButton mb = (com.google.android.material.button.MaterialButton) btnQuickPlay;
            mb.setIconResource(R.drawable.ic_play);
            mb.setText(lastEp > 0 ? "Lanjutkan · Ep " + lastEp : "Putar · Ep 1");
            applyTvPillColors(mb, mb.hasFocus());
            return;
        }
        if (btnQuickPlay instanceof com.google.android.material.button.MaterialButton) {
            com.google.android.material.button.MaterialButton mb = (com.google.android.material.button.MaterialButton) btnQuickPlay;
            mb.setAllCaps(false);
            mb.setIconResource(R.drawable.ic_play);
            if (lastEp > 0) {
                mb.setText("Lanjutkan · Ep " + lastEp);
                mb.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Palette.accent));
                mb.setTextColor(Palette.onAccent);
                mb.setIconTint(android.content.res.ColorStateList.valueOf(Palette.onAccent));
                mb.setStrokeColor(android.content.res.ColorStateList.valueOf(Palette.accent));
                mb.setStrokeWidth((int) (1 * getResources().getDisplayMetrics().density));
            } else {
                mb.setText("Putar · Ep 1");
                mb.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Palette.accent));
                mb.setTextColor(Palette.onAccent);
                mb.setIconTint(android.content.res.ColorStateList.valueOf(Palette.onAccent));
                mb.setStrokeColor(android.content.res.ColorStateList.valueOf(Palette.accent));
                mb.setStrokeWidth((int) (1 * getResources().getDisplayMetrics().density));
            }
        } else {
            if (lastEp > 0) {
                btnQuickPlay.setText("Lanjutkan · Ep " + lastEp);
            } else {
                btnQuickPlay.setText("Putar · Ep 1");
            }
        }
    }

    private boolean autoplayPending = false;
    /** Episode terakhir dari riwayat (mis. tersinkron dari perangkat lain); dipakai bila progres lokal kosong. */
    private int resumeEp = 0;

    private int lastPlayedEp() {
        int ep = prefs.getInt("last_ep_" + slug, -1);
        return ep > 0 ? ep : (resumeEp > 0 ? resumeEp : -1);
    }
    /** Tampilan TV baru (key art + baris episode); false = layout klasik. */
    private boolean newTvLayout = false;

    /** Ambil daftar episode selesai dari backend, lalu gabungkan ke tanda lokal. */
    private void loadWatchedFromBackend() {
        if (slug == null || slug.isEmpty()) return;
        final String s0 = slug;
        new Thread(() -> {
            try {
                String u = "http://127.0.0.1:8767/api/progress/watched?slug=" + URLEncoder.encode(s0, "UTF-8");
                HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(2000);
                conn.setReadTimeout(3000);
                java.io.InputStream in = conn.getInputStream();
                String body = new String(readAllBytesCompat(in), java.nio.charset.StandardCharsets.UTF_8);
                in.close();
                conn.disconnect();
                JSONArray arr = new JSONObject(body).optJSONObject("data").optJSONArray("episodes");
                Set<Integer> got = new HashSet<>();
                if (arr != null) for (int i = 0; i < arr.length(); i++) got.add(arr.optInt(i));
                runOnUiThread(() -> {
                    if (isFinishing() || !s0.equals(slug)) return;
                    syncedWatched.clear();
                    syncedWatched.addAll(got);
                    if (adapter != null) adapter.refreshWatched();
                });
            } catch (Exception ignored) {}
        }).start();
    }

    private static byte[] readAllBytesCompat(java.io.InputStream in) throws java.io.IOException {
        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toByteArray();
    }

    /** Ringkasan di header episode TV: legenda + "N / M ditonton". */
    private void updateWatchedSummary() {
        if (!newTvLayout && !phone) return;
        TextView sum = findViewById(R.id.tv_ep_watched_summary);
        TextView legend = findViewById(R.id.tv_ep_legend);
        if (sum == null) return;
        int total = originalEpisodes.size(), watched = 0;
        for (int ep : originalEpisodes) if (isEpisodeWatched(ep)) watched++;
        sum.setText(total > 0 ? watched + " / " + total + " ditonton" : "");
        if (legend != null) {
            android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder("✓ Ditonton    ▬ Sedang ditonton");
            int dash = b.toString().indexOf('▬');
            b.setSpan(new android.text.style.ForegroundColorSpan(Palette.accent), dash, dash + 1, 0);
            legend.setText(total > 0 ? b : "");
        }
    }

    private boolean isEpisodeWatched(int ep) {
        return syncedWatched.contains(ep) || prefs.getBoolean("watched_" + slug + "_" + ep, false);
    }

    /** Menu tahan OK / tekan lama pada ubin episode. */
    private void showEpisodeActions(int ep) {
        final boolean watched = isEpisodeWatched(ep);
        final List<Integer> earlier = new ArrayList<>();
        for (int e : originalEpisodes) if (e < ep) earlier.add(e);
        List<String> labels = new ArrayList<>();
        labels.add(watched ? "Tandai belum ditonton" : "Tandai sudah ditonton");
        if (!earlier.isEmpty()) labels.add("Tandai Ep " + earlier.get(0) + "\u2013" + earlier.get(earlier.size() - 1) + " sudah ditonton");
        labels.add("Putar episode ini");
        new android.app.AlertDialog.Builder(this)
                .setTitle("Episode " + ep)
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    String pick = labels.get(which);
                    if (pick.startsWith("Putar")) {
                        playEpisode(ep);
                    } else if (pick.startsWith("Tandai Ep")) {
                        setEpisodesWatched(earlier, true);
                    } else {
                        List<Integer> one = new ArrayList<>();
                        one.add(ep);
                        setEpisodesWatched(one, !watched);
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void setEpisodesWatched(List<Integer> eps, boolean watched) {
        if (eps.isEmpty()) return;
        SharedPreferences.Editor ed = prefs.edit();
        SharedPreferences.Editor pe = getSharedPreferences("tatap_player_prefs", MODE_PRIVATE).edit();
        for (int e : eps) {
            if (watched) {
                ed.putBoolean("watched_" + slug + "_" + e, true);
                syncedWatched.add(e);
            } else {
                ed.remove("watched_" + slug + "_" + e);
                pe.remove("prog_" + slug + "_" + e).remove("dur_" + slug + "_" + e);
                syncedWatched.remove(e);
            }
        }
        ed.apply();
        pe.apply();
        if (adapter != null) adapter.refreshWatched();
        Toast.makeText(this, (eps.size() == 1 ? "Episode " + eps.get(0) : eps.size() + " episode")
                + (watched ? " ditandai sudah ditonton" : " ditandai belum ditonton"), Toast.LENGTH_SHORT).show();
        final String s0 = slug;
        final List<Integer> copy = new ArrayList<>(eps);
        new Thread(() -> {
            try {
                JSONObject b = new JSONObject();
                b.put("slug", s0);
                b.put("episodes", new JSONArray(copy));
                b.put("watched", watched);
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/progress/watched").openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.setConnectTimeout(2000);
                conn.setReadTimeout(5000);
                java.io.OutputStream os = conn.getOutputStream();
                os.write(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                os.close();
                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {}
        }).start();
    }

    private void playEpisode(int ep) {
        prefs.edit()
                .putInt("last_ep_" + slug, ep)
                .apply();
        // Tanda "Ditonton" dipasang PlayerActivity saat episode hampir selesai,
        // bukan saat mulai diputar.

        // Rekam riwayat tontonan ke backend lokal
        new Thread(() -> {
            try {
                JSONObject b = new JSONObject();
                b.put("slug", slug);
                b.put("title", title != null ? title : slug);
                b.put("episode", ep);
                b.put("poster", poster != null ? poster : "");
                b.put("type", type != null ? type : "");
                b.put("mode", mode != null ? mode : "sub");

                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/history").openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.setConnectTimeout(3000);
                java.io.OutputStream os = conn.getOutputStream();
                os.write(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                os.close();
                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {}
        }).start();

        Intent intent = new Intent(DetailActivity.this, PlayerActivity.class);
        intent.putExtra("slug", slug);
        intent.putExtra("ep", ep);
        intent.putExtra("mode", mode != null ? mode : "sub");
        intent.putExtra("title", title);
        intent.putExtra("poster", poster);
        intent.putExtra("type", type);
        if (synopsis != null) intent.putExtra("synopsis", synopsis.length() > 600 ? synopsis.substring(0, 600) : synopsis);
        intent.putIntegerArrayListExtra("episode_list", new ArrayList<>(originalEpisodes));
        startActivity(intent);
    }

    private void loadEpisodes() {
        if (pbLoading != null) pbLoading.setVisibility(View.VISIBLE);
        new Thread(() -> {
            try {
                String u = "http://127.0.0.1:8767/api/anime/" + URLEncoder.encode(slug, "UTF-8") + "/episodes";
                HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                reader.close();

                JSONObject res = new JSONObject(sb.toString());
                if (res.optBoolean("success")) {
                    JSONObject dataObj = res.getJSONObject("data");
                    JSONArray epsArr = dataObj.getJSONArray("episodes");
                    String apiSynopsis = dataObj.optString("synopsis", "");
                    List<Integer> list = new ArrayList<>();
                    for (int i = 0; i < epsArr.length(); i++) {
                        list.add(epsArr.getJSONObject(i).getInt("ep"));
                    }
                    Collections.sort(list);
                    JSONObject detailObj = dataObj.optJSONObject("detail");
                    if (detailObj != null) {
                        double apiScore = detailObj.optDouble("score", 0.0);
                        String apiStatus = detailObj.optString("status", "");
                        String apiStudio = detailObj.optString("studio", "");
                        String apiSeason = detailObj.optString("season", "");
                        String apiYear = detailObj.optString("year", "");
                        String apiSource = detailObj.optString("source", "");
                        JSONArray apiGenres = detailObj.optJSONArray("genres");
                        String apiGenresStr = apiGenres != null ? apiGenres.toString() : "";
                        runOnUiThread(() -> {
                            if (score <= 0 && apiScore > 0) score = apiScore;
                            String sLowerApi = apiStatus.toLowerCase();
                            boolean apiFinished = sLowerApi.contains("finish") || sLowerApi.contains("tamat") || sLowerApi.contains("completed");
                            if (apiFinished || (status == null || status.isEmpty())) {
                                if (!apiStatus.isEmpty()) status = apiStatus;
                            }
                            if ((studio == null || studio.isEmpty()) && !apiStudio.isEmpty()) studio = apiStudio;
                            if ((season == null || season.isEmpty()) && !apiSeason.isEmpty()) season = apiSeason;
                            if ((year == null || year.isEmpty()) && !apiYear.isEmpty()) year = apiYear;
                            if ((source == null || source.isEmpty()) && !apiSource.isEmpty()) source = apiSource;
                            if ((genresStr == null || genresStr.isEmpty()) && !apiGenresStr.isEmpty()) genresStr = apiGenresStr;
                            setupMetadata(score, status, studio, season, year, source, genresStr);
                        });
                    }

                    runOnUiThread(() -> {
                        if (pbLoading != null) pbLoading.setVisibility(View.GONE);
                        originalEpisodes.clear();
                        originalEpisodes.addAll(list);
                        if (autoplayPending && !list.isEmpty() && btnQuickPlay != null) {
                            // Dari tombol "Lanjutkan" di hero beranda TV: langsung putar.
                            autoplayPending = false;
                            int playEp = getIntent().getIntExtra("play_ep", 0);
                            if (playEp > 0 && list.contains(playEp)) {
                                btnQuickPlay.post(() -> playEpisode(playEp));
                            } else {
                                btnQuickPlay.post(() -> btnQuickPlay.performClick());
                            }
                        }
                        if ((synopsis == null || synopsis.trim().isEmpty() || apiSynopsis.length() > synopsis.length()) && !apiSynopsis.trim().isEmpty()) {
                            synopsis = apiSynopsis;
                            setupSynopsis(apiSynopsis);
                        }

                        boolean isFinishedAnime = false;
                        if (status != null && !status.isEmpty()) {
                            String sLower = status.toLowerCase();
                            if (sLower.contains("finish") || sLower.contains("tamat") || sLower.contains("completed")) {
                                isFinishedAnime = true;
                            }
                        }
                        if (epsCounter != null && !epsCounter.isEmpty()) {
                            String[] parts = epsCounter.split("/");
                            if (parts.length == 2 && !parts[1].equals("?")) {
                                try {
                                    int cur = Integer.parseInt(parts[0].trim());
                                    int tot = Integer.parseInt(parts[1].trim());
                                    if (tot > 0 && cur >= tot) {
                                        isFinishedAnime = true;
                                    }
                                } catch (Exception ignored) {}
                            }
                        }
                        if (!isFinishedAnime && !list.isEmpty() && epsCounter != null && !epsCounter.isEmpty()) {
                            String[] parts = epsCounter.split("/");
                            if (parts.length == 2 && !parts[1].equals("?")) {
                                try {
                                    int tot = Integer.parseInt(parts[1].trim());
                                    if (tot > 0 && list.size() >= tot) {
                                        isFinishedAnime = true;
                                    }
                                } catch (Exception ignored) {}
                            }
                        }

                        if (isFinishedAnime) {
                            if (status == null || !status.toLowerCase().contains("finish")) {
                                status = "finished";
                                setupMetadata(score, status, studio, season, year, source, genresStr);
                            }
                        }

                        String countStr;
                        if (epsCounter != null && !epsCounter.isEmpty()) {
                            String[] parts = epsCounter.split("/");
                            if (parts.length == 2 && !parts[1].equals("?")) {
                                if (isFinishedAnime) {
                                    countStr = list.size() + "/" + parts[1] + " Episode (Tamat)";
                                } else {
                                    countStr = list.size() + "/" + parts[1] + " Episode Rilis (Sedang Tayang)";
                                }
                            } else {
                                if (isFinishedAnime) {
                                    countStr = list.size() + " Episode (Tamat)";
                                } else {
                                    countStr = list.size() + " Episode Rilis (Sedang Tayang)";
                                }
                            }
                        } else {
                            if (isFinishedAnime) {
                                countStr = list.size() + " Episode (Tamat)";
                            } else {
                                countStr = list.size() + " Episode Tersedia";
                            }
                        }
                        tvSlug.setText(countStr);
                        if (phone) updatePhoneStatLine();
                        setupEpisodeRanges(list);
                        updateEpisodeDisplay();
                        updateQuickPlayButton();
                    });
                } else {
                    runOnUiThread(() -> {
                        if (pbLoading != null) pbLoading.setVisibility(View.GONE);
                        tvSlug.setText("Episode tidak ditemukan");
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (pbLoading != null) pbLoading.setVisibility(View.GONE);
                    Toast.makeText(this, "Gagal memuat episode: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    tvSlug.setText("Gagal terhubung ke backend");
                });
            }
        }).start();
    }

    private void setupMetadata(double scoreVal, String statusVal, String studioVal, String seasonVal, String yearVal, String sourceVal, String genresData) {
        // Score Badge
        if (tvScore != null) {
            if (scoreVal > 0) {
                tvScore.setText(String.format(Locale.US, "%.1f", scoreVal));
                tvScore.setVisibility(View.VISIBLE);
            } else {
                tvScore.setVisibility(View.GONE);
            }
        }

        // Status Badge
        if (tvStatus != null) {
            if (statusVal != null && !statusVal.trim().isEmpty()) {
                String sLower = statusVal.trim().toLowerCase();
                if (sLower.contains("finish") || sLower.contains("tamat") || sLower.contains("completed")) {
                    tvStatus.setText("Tamat");
                    tvStatus.setBackgroundResource(R.drawable.bg_detail_status_finished);
                    tvStatus.setTextColor(Palette.danger);
                    tvStatus.setVisibility(View.VISIBLE);
                } else if (sLower.contains("releas") || sLower.contains("airing") || sLower.contains("ongoing")) {
                    tvStatus.setText("Sedang tayang");
                    tvStatus.setBackgroundResource(R.drawable.bg_detail_status_ongoing);
                    tvStatus.setTextColor(Palette.success);
                    tvStatus.setVisibility(View.VISIBLE);
                } else {
                    tvStatus.setVisibility(View.GONE);
                }
            } else {
                tvStatus.setVisibility(View.GONE);
            }
        }

        // Info Line
        if (tvInfoLine != null) {
            List<String> metaParts = new ArrayList<>();
            if (studioVal != null && !studioVal.trim().isEmpty()) {
                metaParts.add("Studio: " + studioVal.trim());
            }
            if (seasonVal != null && !seasonVal.trim().isEmpty()) {
                String sTxt = seasonVal.trim();
                if (yearVal != null && !yearVal.trim().isEmpty() && !sTxt.contains(yearVal.trim())) {
                    sTxt += " " + yearVal.trim();
                }
                metaParts.add(sTxt);
            } else if (yearVal != null && !yearVal.trim().isEmpty()) {
                metaParts.add(yearVal.trim());
            }
            if (sourceVal != null && !sourceVal.trim().isEmpty()) {
                metaParts.add("Sumber: " + sourceVal.trim());
            }
            if (phone) {
                // HP (Figma): "Studio Pierrot · Fall 2017", tanpa label dan sumber.
                metaParts.clear();
                if (studioVal != null && !studioVal.trim().isEmpty()) metaParts.add(studioVal.trim());
                if (seasonVal != null && !seasonVal.trim().isEmpty()) {
                    String sTxt = seasonVal.trim();
                    if (yearVal != null && !yearVal.trim().isEmpty() && !sTxt.contains(yearVal.trim())) sTxt += " " + yearVal.trim();
                    metaParts.add(sTxt);
                } else if (yearVal != null && !yearVal.trim().isEmpty()) {
                    metaParts.add(yearVal.trim());
                }
            }
            if (!metaParts.isEmpty()) {
                tvInfoLine.setText(android.text.TextUtils.join(" · ", metaParts));
                tvInfoLine.setVisibility(View.VISIBLE);
            } else {
                tvInfoLine.setVisibility(View.GONE);
            }
        }

        if (phone) updatePhoneStatLine();

        // Genre Chips
        if (llGenres != null && hsvGenres != null) {
            if (genresData != null && !genresData.trim().isEmpty()) {
                try {
                    List<String> genreList = new ArrayList<>();
                    boolean safeMode = getSharedPreferences("tatap_player_prefs", Context.MODE_PRIVATE).getBoolean("pref_safemode", true);
                    if (genresData.startsWith("[")) {
                        JSONArray jArr = new JSONArray(genresData);
                        for (int i = 0; i < jArr.length(); i++) {
                            String g = jArr.optString(i, "").trim();
                            if (!g.isEmpty() && !"hentai".equalsIgnoreCase(g)) {
                                if (safeMode) {
                                    String gl = g.toLowerCase();
                                    if (gl.contains("ecchi") || gl.contains("erotica") || gl.contains("magical-sex-shift")) {
                                        continue;
                                    }
                                }
                                genreList.add(g);
                            }
                        }
                    } else {
                        for (String g : genresData.split(",")) {
                            String trimmed = g.trim();
                            if (!trimmed.isEmpty() && !"hentai".equalsIgnoreCase(trimmed)) {
                                if (safeMode) {
                                    String gl = trimmed.toLowerCase();
                                    if (gl.contains("ecchi") || gl.contains("erotica") || gl.contains("magical-sex-shift")) {
                                        continue;
                                    }
                                }
                                genreList.add(trimmed);
                            }
                        }
                    }

                    if (!genreList.isEmpty()) {
                        llGenres.removeAllViews();
                        for (String genreName : genreList) {
                            TextView chip = new TextView(this);
                            chip.setText(genreName);
                            chip.setTextColor(Palette.textSecondary);
                            chip.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, newTvLayout || phone ? 12f : 10.5f);
                            // TV: chip bergaris tanpa isi (fokus diberi garis aksen oleh TvFocusHelper).
                            chip.setBackgroundResource(phone ? R.drawable.bg_ph_genre_chip
                                    : newTvLayout ? R.drawable.bg_hero_chip : R.drawable.bg_detail_genre_chip);
                            if (phone) chip.setTypeface(android.graphics.Typeface.MONOSPACE);
                            int padH = (int) ((phone ? 10 : 8) * getResources().getDisplayMetrics().density);
                            int padV = (int) (4 * getResources().getDisplayMetrics().density);
                            chip.setPadding(padH, padV, padH, padV);
                            chip.setFocusable(true);
                            chip.setClickable(true);
                            TvFocusHelper.attachFocusScale(chip, 1.08f, 4f);
                            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                                    LinearLayout.LayoutParams.WRAP_CONTENT,
                                    LinearLayout.LayoutParams.WRAP_CONTENT);
                            lp.setMarginEnd((int) (6 * getResources().getDisplayMetrics().density));
                            chip.setLayoutParams(lp);
                            chip.setOnClickListener(v -> {
                                HapticHelper.performClick(v);
                                Intent intent = new Intent(DetailActivity.this, MainActivity.class);
                                intent.putExtra("genre", genreName);
                                intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                                startActivity(intent);
                                finish();
                            });
                            llGenres.addView(chip);
                        }
                        hsvGenres.setVisibility(View.VISIBLE);
                    } else {
                        hsvGenres.setVisibility(View.GONE);
                    }
                } catch (Exception ignored) {
                    hsvGenres.setVisibility(View.GONE);
                }
            } else {
                hsvGenres.setVisibility(View.GONE);
            }
        }
    }

    private void setupSynopsis(String synopsisText) {
        if (layoutSynopsis == null || tvSynopsis == null || btnToggleSynopsis == null) {
            if (layoutSynopsis != null) layoutSynopsis.setVisibility(View.GONE);
            return;
        }

        if (synopsisText == null || synopsisText.trim().isEmpty()) {
            layoutSynopsis.setVisibility(View.GONE);
            return;
        }

        layoutSynopsis.setVisibility(View.VISIBLE);
        tvSynopsis.setText(synopsisText.trim());
        isSynopsisExpanded = false;
        final int defaultLines = phone || (TvFocusHelper.isTv(this) && !newTvLayout) ? 3 : 2;
        tvSynopsis.setMaxLines(defaultLines);
        btnToggleSynopsis.setText(phone ? "Selengkapnya" : "Selengkapnya ▼");

        if (TvFocusHelper.isTv(this)) {
            TvFocusHelper.attachFocusScale(btnToggleSynopsis, 1.05f, 4f);
        }

        View.OnClickListener toggleListener = v -> {
            HapticHelper.performClick(v);
            isSynopsisExpanded = !isSynopsisExpanded;
            if (isSynopsisExpanded) {
                tvSynopsis.setMaxLines(Integer.MAX_VALUE);
                btnToggleSynopsis.setText(phone ? "Lebih sedikit" : "Lipat ke Judul ▲");
            } else {
                tvSynopsis.setMaxLines(defaultLines);
                btnToggleSynopsis.setText(phone ? "Selengkapnya" : "Selengkapnya ▼");
            }
            if (phone) {
                android.graphics.drawable.Drawable[] ds = btnToggleSynopsis.getCompoundDrawablesRelative();
                if (ds[2] != null) ds[2].setLevel(0);
                btnToggleSynopsis.animate().cancel();
            }
        };

        btnToggleSynopsis.setOnClickListener(toggleListener);
        tvSynopsis.setOnClickListener(toggleListener);
    }

    private void setupEpisodeRanges(List<Integer> list) {
        if (rvEpisodeRanges == null) return;
        showAllEpisodes = false;
        if (list != null && list.size() > (phone ? 50 : 100)) {
            rvEpisodeRanges.setVisibility(View.VISIBLE);
            View sp = findViewById(R.id.space_ep_header);
            if (sp != null) sp.setVisibility(View.GONE);
            List<EpisodeRange> ranges = new ArrayList<>();
            int total = list.size();
            // HP (Figma): rentang 50 episode "1–50", tanpa chip Semua (kisi bisa dibuka penuh).
            int step = phone ? 50 : 100;
            for (int s = 1; s <= total; s += step) {
                int e = Math.min(s + step - 1, total);
                String label = phone ? (s == e ? "Ep " + s : s + "\u2013" + e) : s + " - " + e;
                ranges.add(new EpisodeRange(s, e, label, false));
            }
            if (!phone) ranges.add(new EpisodeRange(1, total, "Semua (" + total + ")", true));

            int lastPlayedEp = lastPlayedEp();
            activeRange = ranges.get(0);
            if (lastPlayedEp > 0) {
                for (int i = 0; i < ranges.size() - (phone ? 0 : 1); i++) {
                    EpisodeRange r = ranges.get(i);
                    if (lastPlayedEp >= r.start && lastPlayedEp <= r.end) {
                        activeRange = r;
                        break;
                    }
                }
            }
            if (rangeAdapter != null) {
                rangeAdapter.setRanges(ranges, activeRange);
            }
        } else {
            rvEpisodeRanges.setVisibility(View.GONE);
            View sp = findViewById(R.id.space_ep_header);
            if (sp != null) sp.setVisibility(View.VISIBLE);
            activeRange = null;
        }
        updateTvFocusChains();
    }

    private void updateEpisodeDisplay() {
        List<Integer> displayList = new ArrayList<>();
        if (activeRange != null && !activeRange.isAll) {
            for (int ep : originalEpisodes) {
                if (ep >= activeRange.start && ep <= activeRange.end) {
                    displayList.add(ep);
                }
            }
        } else {
            displayList.addAll(originalEpisodes);
        }
        if (!isAscending) {
            Collections.reverse(displayList);
        }
        if (phone && showAllBtn != null) {
            // HP (Figma): 20 ubin dulu, lalu "Tampilkan semua (51–100)". Episode terakhir
            // yang ditonton di luar 20 ubin pertama: langsung tampil semua.
            int last = lastPlayedEp();
            int idx = displayList.indexOf(last);
            boolean cut = !showAllEpisodes && displayList.size() > 24 && idx < PHONE_EP_PREVIEW;
            if (cut) {
                String what = activeRange != null && !activeRange.isAll ? "(" + activeRange.label + ")"
                        : "(" + displayList.size() + " episode)";
                showAllBtn.setText("Tampilkan semua " + what);
                displayList = new ArrayList<>(displayList.subList(0, PHONE_EP_PREVIEW));
            }
            showAllBtn.setVisibility(cut ? View.VISIBLE : View.GONE);
        }
        adapter.setEpisodes(displayList);
    }

    private static final int PHONE_EP_PREVIEW = 20;
    /** HP: tata letak Figma Phone (activity_detail_phone). */
    private boolean phone = false;
    private boolean showAllEpisodes = false;
    private TextView showAllBtn;

    /** Jumlah episode untuk teks HP: total dari eps_counter/eps, atau jumlah episode yang dimuat. */
    private String phoneTotalEps() {
        if (epsCounter != null && epsCounter.contains("/")) {
            String t = epsCounter.substring(epsCounter.indexOf('/') + 1).trim();
            if (!t.isEmpty() && !"?".equals(t)) return t;
        }
        if (eps != null && !eps.isEmpty() && !"?".equals(eps) && !"0".equals(eps)) return eps;
        return String.valueOf(originalEpisodes.size());
    }

    /** HP: "★ 7.9 · TV · 170 eps" mono; bintang aksen, titik redup. */
    private void updatePhoneStatLine() {
        if (tvTypeBadge == null) return;
        List<String> parts = new ArrayList<>();
        if (score > 0) parts.add("★ " + String.format(Locale.US, "%.1f", score));
        if (type != null && !type.isEmpty()) parts.add(type.toUpperCase(Locale.ROOT));
        String total = phoneTotalEps();
        if (!"0".equals(total)) parts.add(total + " eps");
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        for (String part : parts) {
            if (sb.length() > 0) {
                int at = sb.length();
                sb.append(" · ");
                sb.setSpan(new android.text.style.ForegroundColorSpan(Palette.textHint), at, sb.length(), 0);
            }
            int st = sb.length();
            sb.append(part);
            if (part.startsWith("★")) sb.setSpan(new android.text.style.ForegroundColorSpan(Palette.accent), st, st + 1, 0);
        }
        tvTypeBadge.setText(sb);
        tvTypeBadge.setVisibility(sb.length() > 0 ? View.VISIBLE : View.GONE);
    }

    class EpisodeAdapter extends RecyclerView.Adapter<EpisodeAdapter.EpisodeViewHolder> {
        private final List<Integer> episodes = new ArrayList<>();
        private int cachedLastPlayedEp = -1;
        private final Set<Integer> cachedWatchedSet = new HashSet<>();
        private final boolean tvLayout = newTvLayout;

        public void setEpisodes(List<Integer> list) {
            episodes.clear();
            if (list != null) episodes.addAll(list);
            refreshWatched();
        }

        /** Hitung ulang status tonton (tanda lokal + backend) lalu gambar ulang. */
        public void refreshWatched() {
            cachedWatchedSet.clear();
            cachedLastPlayedEp = lastPlayedEp();
            for (int ep : episodes) {
                if (isEpisodeWatched(ep)) cachedWatchedSet.add(ep);
            }
            updateWatchedSummary();
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public EpisodeViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(tvLayout ? R.layout.item_episode_tv
                    : phone ? R.layout.item_episode_phone : R.layout.item_episode, parent, false);
            return new EpisodeViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull EpisodeViewHolder holder, int position) {
            int ep = episodes.get(position);
            holder.tvTitle.setText(ep < 10 ? "0" + ep : String.valueOf(ep));

            if (ep == cachedLastPlayedEp) {
                // Last played episode: Apple System Blue (Nomor Saja) / Flat Electric Cyan
                holder.card.setCardBackgroundColor(Palette.accentAlpha(0x24));
                holder.card.setStrokeColor(Palette.accent);
                holder.tvTitle.setTextColor(Palette.accent);
                holder.tvTitle.setTypeface(null, android.graphics.Typeface.BOLD);
                holder.tvBadge.setVisibility(View.GONE);
            } else if (cachedWatchedSet.contains(ep)) {
                // Watched episode: Flat Muted Surface
                holder.card.setCardBackgroundColor(Palette.surface);
                holder.card.setStrokeColor(Palette.border);
                holder.tvTitle.setTextColor(Palette.textMuted);
                holder.tvTitle.setTypeface(null, android.graphics.Typeface.NORMAL);
                holder.tvBadge.setVisibility(View.GONE);
            } else {
                // Unwatched episode: Flat Anime Surface
                holder.card.setCardBackgroundColor(Palette.surfaceElevated);
                holder.card.setStrokeColor(Palette.border);
                holder.tvTitle.setTextColor(Palette.text);
                holder.tvTitle.setTypeface(null, android.graphics.Typeface.NORMAL);
                holder.tvBadge.setVisibility(View.GONE);
            }

            if (tvLayout) bindTvEpisodeState(holder, ep);
            else if (phone) bindPhoneEpisodeState(holder, ep);

            holder.itemView.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                playEpisode(ep);
            });
            holder.itemView.setOnLongClickListener(v -> {
                showEpisodeActions(ep);
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return episodes.size();
        }

        /**
         * Ubin TV: ditonton = redup + ✓ di pojok; sedang ditonton = garis progres aksen di bawah
         * (posisi dari pref Player prog_/dur_); fokus diberi bingkai aksen oleh TvFocusHelper.
         */
        private void bindTvEpisodeState(EpisodeViewHolder h, int ep) {
            boolean watched = cachedWatchedSet.contains(ep);
            boolean current = ep == cachedLastPlayedEp && !watched;
            h.tvBadge.setVisibility(View.GONE);
            // Ditonton = latar layar (paling redup), belum = surface yang lebih menonjol, di gelap & terang.
            h.card.setCardBackgroundColor(watched ? Palette.bgRoot : (Palette.light ? Palette.surface : Palette.surfaceElevated));
            h.card.setStrokeColor(Palette.border);
            h.tvTitle.setTypeface(android.graphics.Typeface.MONOSPACE);
            h.tvTitle.setTextColor(watched ? Palette.textMuted : current ? Palette.accent : Palette.text);
            h.tvTitle.setAlpha(watched ? 0.7f : 1f);
            if (h.check != null) {
                // app:tint tidak berlaku di ImageView biasa (Activity bukan AppCompat): warnai di sini.
                ((android.widget.ImageView) h.check).setColorFilter(Palette.textMuted);
                h.check.setVisibility(watched ? View.VISIBLE : View.GONE);
            }
            if (h.progress == null) return;
            if (!current) {
                h.progress.setVisibility(View.GONE);
                return;
            }
            SharedPreferences sp = getSharedPreferences("tatap_player_prefs", Context.MODE_PRIVATE);
            long pos = sp.getLong("prog_" + slug + "_" + ep, 0), dur = sp.getLong("dur_" + slug + "_" + ep, 0);
            // Tanpa durasi tersimpan, tampilkan garis penuh sebagai penanda "sedang ditonton".
            float f = dur > 0 ? Math.max(0.05f, Math.min(1f, pos / (float) dur)) : 1f;
            ((LinearLayout.LayoutParams) h.progressFill.getLayoutParams()).weight = f;
            ((LinearLayout.LayoutParams) h.progressRest.getLayoutParams()).weight = 1f - f;
            h.progress.requestLayout();
            h.progress.setVisibility(View.VISIBLE);
        }

        /**
         * Ubin HP (Figma Phone): belum = permukaan terangkat; ditonton = permukaan biasa, nomor
         * redup + ✓; sedang ditonton = garis aksen di bawah; episode terbaru yang masih tayang = titik hijau.
         */
        private void bindPhoneEpisodeState(EpisodeViewHolder h, int ep) {
            boolean watched = cachedWatchedSet.contains(ep);
            boolean current = ep == cachedLastPlayedEp && !watched;
            h.tvBadge.setVisibility(View.GONE);
            h.card.setCardBackgroundColor(watched ? Palette.surface : (Palette.light ? Palette.surface : Palette.surfaceElevated));
            h.card.setStrokeColor(Palette.border);
            h.tvTitle.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
            h.tvTitle.setTextColor(watched ? Palette.textHint : Palette.text);
            h.tvTitle.setText(String.valueOf(ep));
            if (h.check != null) {
                ((android.widget.ImageView) h.check).setColorFilter(Palette.textMuted);
                h.check.setVisibility(watched ? View.VISIBLE : View.GONE);
            }
            if (h.newDot != null) {
                boolean airing = status == null || !status.toLowerCase(Locale.ROOT).contains("finish");
                boolean newest = airing && !originalEpisodes.isEmpty()
                        && ep == originalEpisodes.get(originalEpisodes.size() - 1) && !watched && !current;
                h.newDot.setVisibility(newest ? View.VISIBLE : View.GONE);
            }
            if (h.progress == null) return;
            if (!current) {
                h.progress.setVisibility(View.GONE);
                return;
            }
            SharedPreferences sp = getSharedPreferences("tatap_player_prefs", Context.MODE_PRIVATE);
            long pos = sp.getLong("prog_" + slug + "_" + ep, 0), dur = sp.getLong("dur_" + slug + "_" + ep, 0);
            float f = dur > 0 ? Math.max(0.05f, Math.min(1f, pos / (float) dur)) : 1f;
            ((LinearLayout.LayoutParams) h.progressFill.getLayoutParams()).weight = f;
            ((LinearLayout.LayoutParams) h.progressRest.getLayoutParams()).weight = 1f - f;
            h.progress.requestLayout();
            h.progress.setVisibility(View.VISIBLE);
        }

        class EpisodeViewHolder extends RecyclerView.ViewHolder {
            MaterialCardView card;
            TextView tvTitle;
            TextView tvBadge;
            View check, progress, progressFill, progressRest, newDot;

            public EpisodeViewHolder(@NonNull View itemView) {
                super(itemView);
                card = itemView.findViewById(R.id.card_episode);
                tvTitle = itemView.findViewById(R.id.tv_ep_title);
                tvBadge = itemView.findViewById(R.id.tv_ep_status_badge);
                check = itemView.findViewById(R.id.iv_ep_check);
                progress = itemView.findViewById(R.id.layout_ep_progress);
                progressFill = itemView.findViewById(R.id.v_ep_progress_fill);
                progressRest = itemView.findViewById(R.id.v_ep_progress_rest);
                newDot = itemView.findViewById(R.id.v_ep_new_dot);
                if (tvLayout) TvFocusHelper.attachCardFocus(card);
                else TvFocusHelper.attachFocusScale(itemView, 1.08f, 6f);
            }
        }
    }

    class RangeAdapter extends RecyclerView.Adapter<RangeAdapter.RangeViewHolder> {
        private final List<EpisodeRange> ranges = new ArrayList<>();
        private EpisodeRange selectedRange;

        public void setRanges(List<EpisodeRange> list, EpisodeRange selected) {
            ranges.clear();
            if (list != null) ranges.addAll(list);
            this.selectedRange = selected;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public RangeViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(
                    phone ? R.layout.item_range_chip_phone : R.layout.item_range_chip, parent, false);
            return new RangeViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull RangeViewHolder holder, int position) {
            EpisodeRange r = ranges.get(position);
            holder.tvLabel.setText(r.label);
            boolean isSel = (selectedRange != null && selectedRange.label.equals(r.label));
            if (phone) {
                // HP: pil aktif berisi warna teks, lainnya bergaris.
                holder.card.setCardBackgroundColor(isSel ? Palette.text : android.graphics.Color.TRANSPARENT);
                holder.card.setStrokeColor(isSel ? Palette.text : Palette.border);
                holder.tvLabel.setTextColor(isSel ? Palette.bgRoot : Palette.textSecondary);
            } else if (isSel) {
                holder.card.setCardBackgroundColor(Palette.accentAlpha(0x24));
                holder.card.setStrokeColor(Palette.accent);
                holder.tvLabel.setTextColor(Palette.accent);
            } else {
                holder.card.setCardBackgroundColor(Palette.surface);
                holder.card.setStrokeColor(Palette.border);
                holder.tvLabel.setTextColor(Palette.textSecondary);
            }
            holder.itemView.setOnClickListener(v -> {
                HapticHelper.performTick(v);
                selectedRange = r;
                activeRange = r;
                showAllEpisodes = false;
                notifyDataSetChanged();
                updateEpisodeDisplay();
            });
        }

        @Override
        public int getItemCount() {
            return ranges.size();
        }

        class RangeViewHolder extends RecyclerView.ViewHolder {
            MaterialCardView card;
            TextView tvLabel;

            public RangeViewHolder(@NonNull View itemView) {
                super(itemView);
                card = itemView.findViewById(R.id.card_range_chip);
                tvLabel = itemView.findViewById(R.id.tv_range_label);
                TvFocusHelper.attachFocusScale(itemView, 1.08f, 6f);
            }
        }
    }

    private void loadRelations() {
        if (slug == null || slug.isEmpty()) return;
        new Thread(() -> {
            try {
                String u = "http://127.0.0.1:8767/api/anime/" + URLEncoder.encode(slug, "UTF-8") + "/relations"
                        + "?title=" + URLEncoder.encode(title != null ? title : "", "UTF-8");
                HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(12000);
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                reader.close();

                JSONObject res = new JSONObject(sb.toString());
                if (res.optBoolean("success")) {
                    JSONArray relArr = res.getJSONObject("data").getJSONArray("relations");
                    List<JSONObject> list = new ArrayList<>();
                    for (int i = 0; i < relArr.length(); i++) {
                        JSONObject item = relArr.getJSONObject(i);
                        String itemSlug = item.optString("slug", "");
                        if (!itemSlug.isEmpty() && !itemSlug.equals(slug)) {
                            list.add(item);
                        }
                    }
                    runOnUiThread(() -> {
                        if (phone && !list.isEmpty()) {
                            // HP: chip pertama = seri yang sedang dibuka.
                            try {
                                JSONObject cur = new JSONObject();
                                cur.put("current", true);
                                cur.put("format", type != null && !type.isEmpty() ? type : "TV");
                                cur.put("count", phoneTotalEps() + " ep");
                                list.add(0, cur);
                            } catch (Exception ignored) {}
                        }
                        if (!list.isEmpty() && seasonAdapter != null && layoutSeasons != null) {
                            seasonAdapter.setRelations(list);
                            layoutSeasons.setVisibility(View.VISIBLE);
                        } else if (layoutSeasons != null) {
                            layoutSeasons.setVisibility(View.GONE);
                        }
                        updateTvFocusChains();
                    });
                }
            } catch (Exception ignored) {
                runOnUiThread(() -> {
                    if (layoutSeasons != null) layoutSeasons.setVisibility(View.GONE);
                    updateTvFocusChains();
                });
            }
        }).start();
    }

    class SeasonAdapter extends RecyclerView.Adapter<SeasonAdapter.SeasonViewHolder> {
        private final List<JSONObject> relations = new ArrayList<>();

        public void setRelations(List<JSONObject> list) {
            relations.clear();
            if (list != null) relations.addAll(list);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public SeasonViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View view = LayoutInflater.from(parent.getContext()).inflate(
                    phone ? R.layout.item_season_chip_phone : R.layout.item_season_chip, parent, false);
            return new SeasonViewHolder(view);
        }

        @Override
        public void onBindViewHolder(@NonNull SeasonViewHolder holder, int position) {
            JSONObject item = relations.get(position);
            String relType = item.optString("relation", "");
            String label = item.optString("label", "Season");
            String relTitle = item.optString("title", "");
            String relSlug = item.optString("slug", "");
            String relPoster = item.optString("poster", "");
            String relFormat = item.optString("format", "TV");

            holder.tvBadge.setText(label.toUpperCase());
            holder.tvTitle.setText(relTitle);
            if (phone) {
                // HP (Figma): "Serial TV · 170 ep" (seri ini, aktif) lalu "Film · Judul".
                boolean current = item.optBoolean("current", false);
                String kind = phoneFormatLabel(relFormat);
                holder.tvBadge.setText(current ? kind + " · " + item.optString("count", "") : kind + " · ");
                holder.tvTitle.setText(current ? "" : relTitle);
                holder.tvTitle.setVisibility(current ? View.GONE : View.VISIBLE);
                holder.itemView.setBackgroundResource(current ? R.drawable.bg_ph_chip_active : R.drawable.bg_ph_chip);
                int fg = current ? Palette.bgRoot : Palette.textSecondary;
                holder.tvBadge.setTextColor(fg);
                holder.tvTitle.setTextColor(fg);
                if (current) {
                    holder.itemView.setOnClickListener(null);
                    return;
                }
            }

            if (phone) {
                // warna sudah diatur di atas
            } else if ("PREQUEL".equalsIgnoreCase(relType)) {
                holder.tvBadge.setTextColor(Palette.accent); // Cyan
            } else if ("SEQUEL".equalsIgnoreCase(relType)) {
                holder.tvBadge.setTextColor(0xFFC084FC); // Purple
            } else if ("MOVIE".equalsIgnoreCase(relFormat)) {
                holder.tvBadge.setTextColor(0xFFFACC15); // Gold/Yellow
            } else if ("OVA".equalsIgnoreCase(relFormat) || "SPECIAL".equalsIgnoreCase(relFormat) || "ONA".equalsIgnoreCase(relFormat)) {
                holder.tvBadge.setTextColor(0xFF34D399); // Emerald / Mint
            } else {
                holder.tvBadge.setTextColor(0xFFA3A09A); // Slate
            }

            holder.itemView.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                Intent intent = new Intent(DetailActivity.this, DetailActivity.class);
                intent.putExtra("slug", relSlug);
                intent.putExtra("title", relTitle);
                intent.putExtra("poster", relPoster.isEmpty() ? poster : relPoster);
                intent.putExtra("type", relFormat);
                intent.putExtra("eps", "");
                intent.putExtra("sub", "SUB");
                intent.putExtra("mode", mode);
                startActivity(intent);
                finish();
            });
        }

        @Override
        public int getItemCount() {
            return relations.size();
        }

        class SeasonViewHolder extends RecyclerView.ViewHolder {
            TextView tvBadge;
            TextView tvTitle;

            public SeasonViewHolder(@NonNull View itemView) {
                super(itemView);
                tvBadge = itemView.findViewById(R.id.tv_season_badge);
                tvTitle = itemView.findViewById(R.id.tv_season_title);
                TvFocusHelper.attachFocusScale(itemView, 1.08f, 6f);
            }
        }
    }

    /** Label jenis untuk chip Musim HP. */
    private static String phoneFormatLabel(String format) {
        String f = format == null ? "" : format.toUpperCase(Locale.ROOT);
        switch (f) {
            case "TV": case "TV_SHORT": return "Serial TV";
            case "MOVIE": return "Film";
            case "OVA": return "OVA";
            case "ONA": return "ONA";
            case "SPECIAL": return "Spesial";
            default: return f.isEmpty() ? "Serial" : format;
        }
    }

    private void checkBookmarkStatus() {
        if (slug == null || slug.isEmpty()) return;
        new Thread(() -> {
            try {
                URL u = new URL("http://127.0.0.1:8767/api/bookmarks/check?slug=" + URLEncoder.encode(slug, "UTF-8"));
                HttpURLConnection conn = (HttpURLConnection) u.openConnection();
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(3000);
                if (conn.getResponseCode() == 200) {
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                    reader.close();
                    JSONObject obj = new JSONObject(sb.toString());
                    if (obj.optBoolean("success", false)) {
                        JSONObject data = obj.optJSONObject("data");
                        boolean b = data != null && data.optBoolean("bookmarked", false);
                        runOnUiThread(() -> updateBookmarkUI(b));
                    }
                }
            } catch (Exception ignored) {}
        }).start();
    }

    private void updateBookmarkUI(boolean bookmarked) {
        this.isBookmarked = bookmarked;
        if (phone) {
            android.widget.ImageView fav = findViewById(R.id.btn_detail_fav);
            int icon = bookmarked ? R.drawable.ic_ph_heart_filled : R.drawable.ic_ph_heart;
            if (fav != null) {
                fav.setImageResource(icon);
                fav.setImageTintList(android.content.res.ColorStateList.valueOf(bookmarked ? Palette.accent : Palette.text));
                fav.setContentDescription(bookmarked ? "Hapus dari favorit" : "Tambah ke favorit");
            }
        }
        if (btnBookmark == null) return;
        if (newTvLayout && btnBookmark instanceof com.google.android.material.button.MaterialButton) {
            com.google.android.material.button.MaterialButton mb = (com.google.android.material.button.MaterialButton) btnBookmark;
            mb.setText(bookmarked ? "Tersimpan" : "Favorit");
            mb.setIconResource(bookmarked ? R.drawable.ic_star_filled : R.drawable.ic_star_outline);
            applyTvPillColors(mb, mb.hasFocus());
            return;
        }
        if (bookmarked) {
            btnBookmark.setText("Tersimpan");
            btnBookmark.setTextColor(Palette.warning);
            btnBookmark.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Palette.alpha(Palette.warning, 0x24)));
            if (btnBookmark instanceof com.google.android.material.button.MaterialButton) {
                com.google.android.material.button.MaterialButton mb = (com.google.android.material.button.MaterialButton) btnBookmark;
                mb.setAllCaps(false);
                mb.setIconResource(R.drawable.ic_star_filled);
                mb.setIconTint(android.content.res.ColorStateList.valueOf(Palette.warning));
            }
        } else {
            btnBookmark.setText("+ Favorit");
            btnBookmark.setTextColor(Palette.accent);
            btnBookmark.setBackgroundTintList(android.content.res.ColorStateList.valueOf(Palette.surfaceElevated));
            if (btnBookmark instanceof com.google.android.material.button.MaterialButton) {
                com.google.android.material.button.MaterialButton mb = (com.google.android.material.button.MaterialButton) btnBookmark;
                mb.setAllCaps(false);
                mb.setIconResource(R.drawable.ic_star_outline);
                mb.setIconTint(android.content.res.ColorStateList.valueOf(Palette.accent));
            }
        }
    }

    private void toggleBookmark() {
        if (slug == null || slug.isEmpty()) return;
        boolean nextState = !isBookmarked;
        updateBookmarkUI(nextState);
        Toast.makeText(this, nextState ? "Tersimpan ke Favorit" : "Dihapus dari Favorit", Toast.LENGTH_SHORT).show();

        new Thread(() -> {
            try {
                if (nextState) {
                    URL u = new URL("http://127.0.0.1:8767/api/bookmarks");
                    HttpURLConnection conn = (HttpURLConnection) u.openConnection();
                    conn.setRequestMethod("POST");
                    conn.setRequestProperty("Content-Type", "application/json");
                    conn.setDoOutput(true);
                    conn.setConnectTimeout(3000);
                    conn.setReadTimeout(3000);
                    JSONObject body = new JSONObject();
                    body.put("slug", slug);
                    body.put("title", title != null ? title : "");
                    body.put("poster", poster != null ? poster : "");
                    body.put("type", type != null ? type : "");
                    body.put("sub", sub != null ? sub : "");
                    body.put("eps", eps != null ? eps : "");
                    body.put("score", 0.0);
                    java.io.OutputStream out = conn.getOutputStream();
                    out.write(body.toString().getBytes("UTF-8"));
                    out.flush();
                    out.close();
                    conn.getResponseCode();
                } else {
                    URL u = new URL("http://127.0.0.1:8767/api/bookmarks/" + URLEncoder.encode(slug, "UTF-8"));
                    HttpURLConnection conn = (HttpURLConnection) u.openConnection();
                    conn.setRequestMethod("DELETE");
                    conn.setConnectTimeout(3000);
                    conn.setReadTimeout(3000);
                    conn.getResponseCode();
                }
            } catch (Exception e) {
                runOnUiThread(() -> checkBookmarkStatus());
            }
        }).start();
    }
}
