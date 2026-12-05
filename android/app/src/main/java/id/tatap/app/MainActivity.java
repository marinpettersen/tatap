package id.tatap.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.util.Log;
import android.animation.ValueAnimator;
import android.view.animation.DecelerateInterpolator;
import android.view.ViewParent;
import android.view.FocusFinder;
import android.view.HapticFeedbackConstants;
import android.content.SharedPreferences;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.inputmethod.EditorInfo;
import android.graphics.PorterDuff;
import android.graphics.drawable.Drawable;
import android.text.Spannable;
import android.text.SpannableString;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String TAG = "TatapMain";

    private EditText etSearch;
    private TextView btnClearSearch;
    private ProgressBar pbLoading;
    private View layoutLoadingState;
    private TextView tvLoadingLabel;
    private TextView tvSectionTitle, tvItemCount, tvPageIndicator;
    private ImageView btnStatusPower;
    private TextView tvStatusPing;
    /** Latensi ping terakhir ke backend lokal (ms), -1 = belum diukur. */
    private volatile long lastPingMs = -1;
    private RecyclerView rvGrid;
    private AnimeAdapter adapter;
    private SwipeRefreshLayout swipeRefreshLayout;

    // Header & Unified Fluid Search Bar
    private ViewGroup layoutHeaderRoot;
    private View layoutSearchBox;
    private TextView btnToggleMenu;

    // Android TV Docked Sidebar (Autohide / Collapsed Rail 64dp <-> Expanded 210dp)
    private View layoutTvSidebar;
    /** TV: tab ada di menu atas (horizontal), bukan sidebar kiri. */
    private boolean tvTopMenu;
    private View layoutSectionHeader;
    private View layoutTvBrand;
    private TextView tvAppLogo;
    private TextView tvBadgeTv;
    private LinearLayout layoutTvBottomControls;
    private boolean isTvSidebarExpanded = true;
    private ValueAnimator tvSidebarAnimator;

    // In-memory tab cache untuk peralihan instan (<1ms) & race condition tokenization
    private static class TabCacheEntry {
        final List<JSONObject> items;
        final int count;
        final int totalPages;
        final boolean hasNextPage;
        final boolean hasPagingInfo;
        final long timestamp;

        TabCacheEntry(List<JSONObject> items, int count, int totalPages, boolean hasNextPage, boolean hasPagingInfo) {
            this.items = items;
            this.count = count;
            this.totalPages = totalPages;
            this.hasNextPage = hasNextPage;
            this.hasPagingInfo = hasPagingInfo;
            this.timestamp = System.currentTimeMillis();
        }

        boolean isExpired() {
            return (System.currentTimeMillis() - timestamp) > 180000L; // TTL 3 menit
        }
    }

    private final java.util.Map<String, TabCacheEntry> tabDataCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger currentFetchToken = new java.util.concurrent.atomic.AtomicInteger(0);

    // Header Quick Actions (Retained for backward safety)
    private TextView btnHeaderAi, btnHeaderGenre, btnHeaderHelp, btnHeaderHistory;

    // Scrollable Category Pills & Pagination
    private View layoutTabsSegmented;
    private LinearLayout layoutTabsContainer;
    private TextView btnTabBeranda;
    private TvHomeRows tvHome;
    private TextView btnTabMusim, btnTabAiring, btnTabJadwal, btnTabRiwayat, btnTabFavorit, btnTabKatalog, btnTabGenre;
    private View layoutScheduleDays;
    // Jelajah TV (desain KitsuneTV): chip di baris header, paginasi bernomor, petunjuk keycap.
    private boolean tvBrowseChrome = false;
    private LinearLayout tvPageNumbers;
    private View tvActivePageView;
    private TextView tvPageLabel;
    private View tvPageHints, tvBottomScrim;
    // Chip pilihan di dalam grup sidebar "Jelajah" / "Koleksi" (lihat setupNavGrouping).
    private TextView[] subTabChips;
    private static final String[] JELAJAH_KEYS = {"musim", "airing", "katalog", "genre"};
    private static final String[] JELAJAH_LABELS = {"Musim ini", "Masih tayang", "Semua", "Genre"};
    // TV (desain KitsuneTV): chip Tahun sendiri; "tahun" bukan tampilan, melainkan katalog + filter tahun.
    private static final String[] TV_JELAJAH_KEYS = {"musim", "airing", "genre", "tahun", "katalog"};
    private static final String[] TV_JELAJAH_LABELS = {"Musim ini", "Masih tayang", "Genre", "Tahun", "Filter katalog"};
    private static final String[] TV_YEAR_VALS = {"", "2026", "2025", "2024", "2023", "2022", "2021", "2020",
            "2015-2019", "2010-2014", "2000-2009", "<2000"};
    private static final String[] TV_YEAR_LABELS = {"Semua tahun", "2026", "2025", "2024", "2023", "2022", "2021", "2020",
            "2015–2019", "2010–2014", "2000–2009", "Sebelum 2000"};
    private static final String[] KOLEKSI_KEYS = {"riwayat", "favorit"};
    private static final String[] KOLEKSI_LABELS = {"Riwayat", "Favorit"};
    // HP (Figma Phone): Jelajah sama dengan TV, label pendek; Koleksi berupa kontrol segmen Favorit | Riwayat.
    private static final String[] PHONE_JELAJAH_LABELS = {"Musim ini", "Masih tayang", "Genre", "Tahun", "Filter"};
    private static final String[] PHONE_KOLEKSI_KEYS = {"favorit", "riwayat"};
    private static final String[] PHONE_KOLEKSI_LABELS = {"Favorit", "Riwayat"};
    /** true di HP dengan layout baru (ada tab Beranda): tampilan Figma Phone. */
    private boolean phoneKit = false;
    /** Grup chip HP yang terakhir tampil, untuk mengembalikan posisi geser saat grup berganti. */
    private String phoneChipGroup = "";
    private View layoutSelectActions;
    private TextView btnSelectAll, btnSelectDelete;
    private ImageView btnHeaderSearch;
    private TextView btnDaySenin, btnDaySelasa, btnDayRabu, btnDayKamis, btnDayJumat, btnDaySabtu, btnDayMinggu;
    private String currentScheduleDay = "today"; // "monday".."sunday" | "today" | "yesterday" | "tomorrow"
    private String currentScheduleActualDay = ""; // actual weekday key dari backend (misal "thursday")
    private TextView btnPrevPage, btnNextPage;
    private View layoutPagination;

    // Empty / Error State Layout
    private View layoutEmptyState;
    private TextView tvEmptyTitle, tvEmptyDesc, btnEmptyRetry;

    // Command Banner & Active Filter Bar Widgets
    private View layoutCommandBanner;
    private TextView tvCommandOutput;
    private Button btnCloseCommandBanner;
    private View layoutActiveFilter;
    private TextView tvActiveFilterLabel;
    private Button btnClearFilter;
    private TextView btnClearHistoryAll;
    private TextView btnFilterCatalog;

    private final Handler bannerHandler = new Handler(Looper.getMainLooper());
    private final Runnable hideBannerRunnable = () -> hideCommandBanner(true);

    // State navigasi tampilan & paging
    private String currentView = "musim"; // "musim" | "airing" | "katalog" | "cari" | "genre" | "season_filter" | "riwayat"
    private String currentSearchQuery = "";
    private String currentGenre = "";
    private String currentSeasonName = "";
    private int currentSeasonYear = 0;
    private int currentPage = 1;
    private int totalPages = 1;
    private boolean hasNextPage = false;
    private boolean hasPagingInfo = false;

    // State Cross Filter Katalog (Urutan + Tahun + Musim + Bulan + Tipe + Status)
    private String filterCatalogSort = "popularity";
    private String filterCatalogYear = "";
    private String filterCatalogSeason = "";
    private String filterCatalogMonth = "";
    private String filterCatalogType = "";
    private String filterCatalogStatus = "";
    private long lastBackPressTime = 0L;
    private String currentPreferredSource = "hianime";
    private boolean isFirstResume = true;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Palette.apply(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        // Root layout sudah menggambar bg_root penuh layar; windowBackground yang sama
        // hanya menambah 1 lapisan overdraw full-screen tiap frame (berat di GPU MT5867).
        getWindow().setBackgroundDrawable(null);
        // Latar root diset langsung: setelah recreate() (ganti tema/menu) drawable warna bertema
        // dari cache bisa kosong, sehingga tepi konten tampil hitam.
        View tvRoot = findViewById(R.id.layout_tv_root);
        if (tvRoot != null) tvRoot.setBackgroundColor(Palette.bgRoot);

        layoutHeaderRoot = findViewById(R.id.layout_header_root);
        layoutSearchBox = findViewById(R.id.layout_search_box);
        btnToggleMenu = findViewById(R.id.btn_toggle_menu);

        layoutTvSidebar = findViewById(R.id.layout_tv_sidebar);
        if (TvFocusHelper.isTv(this) && "sidebar".equals(getSharedPreferences("tatap_player_prefs", MODE_PRIVATE)
                .getString("pref_tv_menu_style", "atas"))) {
            applyTvSidebarLayout();
        }
        tvTopMenu = layoutTvSidebar instanceof LinearLayout
                && ((LinearLayout) layoutTvSidebar).getOrientation() == LinearLayout.HORIZONTAL;
        layoutTvBrand = findViewById(R.id.layout_tv_brand);
        tvAppLogo = findViewById(R.id.tv_app_logo);
        tvBadgeTv = findViewById(R.id.tv_badge_tv);
        layoutTvBottomControls = findViewById(R.id.layout_tv_bottom_controls);

        etSearch = findViewById(R.id.et_search);
        btnClearSearch = findViewById(R.id.btn_clear_search);
        pbLoading = findViewById(R.id.pb_central_loading);
        layoutLoadingState = findViewById(R.id.layout_loading_state);
        tvSectionTitle = findViewById(R.id.tv_section_title);
        tvItemCount = findViewById(R.id.tv_item_count);
        btnStatusPower = findViewById(R.id.btn_status_power);
        tvStatusPing = findViewById(R.id.tv_status_ping);
        tvLoadingLabel = findViewById(R.id.tv_loading_label);
        tvPageIndicator = findViewById(R.id.tv_page_indicator);
        rvGrid = findViewById(R.id.rv_anime_grid);
        layoutSectionHeader = findViewById(R.id.layout_section_header);
        swipeRefreshLayout = findViewById(R.id.swipe_refresh_layout);

        updateBackendStatusUI(0);
        showLoadingState("Memulai backend KitsuneTV...");

        layoutTabsSegmented = findViewById(R.id.layout_tabs_segmented);
        layoutTabsContainer = findViewById(R.id.layout_tabs_container);
        btnTabBeranda = findViewById(R.id.btn_tab_beranda);
        // Flavor TV punya tab Beranda (baris ala Netflix) sebagai layar awal.
        if (btnTabBeranda != null) currentView = "beranda";
        phoneKit = btnTabBeranda != null && !TvFocusHelper.isTv(this);
        btnTabMusim = findViewById(R.id.btn_tab_musim);
        btnTabAiring = findViewById(R.id.btn_tab_airing);
        btnTabJadwal = findViewById(R.id.btn_tab_jadwal);
        btnTabRiwayat = findViewById(R.id.btn_tab_riwayat);
        btnTabFavorit = findViewById(R.id.btn_tab_favorit);
        btnTabKatalog = findViewById(R.id.btn_tab_katalog);
        btnTabGenre = findViewById(R.id.btn_tab_genre);
        layoutScheduleDays = findViewById(R.id.layout_schedule_days);
        btnDaySenin = findViewById(R.id.btn_day_senin);
        btnDaySelasa = findViewById(R.id.btn_day_selasa);
        btnDayRabu = findViewById(R.id.btn_day_rabu);
        btnDayKamis = findViewById(R.id.btn_day_kamis);
        btnDayJumat = findViewById(R.id.btn_day_jumat);
        btnDaySabtu = findViewById(R.id.btn_day_sabtu);
        btnDayMinggu = findViewById(R.id.btn_day_minggu);

        // Tab Jadwal & Riwayat aktif untuk APK Mobile dan Android TV
        if (btnTabJadwal != null) {
            btnTabJadwal.setVisibility(View.VISIBLE);
            if (TvFocusHelper.isTv(this)) {
                TvFocusHelper.attachFocusScale(btnTabJadwal, 1.05f, 4f);
            }
        }
        if (btnTabRiwayat != null) {
            btnTabRiwayat.setVisibility(View.VISIBLE);
            if (TvFocusHelper.isTv(this)) {
                TvFocusHelper.attachFocusScale(btnTabRiwayat, 1.05f, 4f);
            }
        }
        if (TvFocusHelper.isTv(this)) {
            TextView[] scheduleChips = {btnDaySenin, btnDaySelasa, btnDayRabu, btnDayKamis, btnDayJumat, btnDaySabtu, btnDayMinggu};
            for (int i = 0; i < scheduleChips.length; i++) {
                TextView chip = scheduleChips[i];
                if (chip != null) {
                    TvFocusHelper.attachFocusScale(chip, 1.06f, 4f);
                    chip.setNextFocusUpId(R.id.btn_tab_jadwal);
                    chip.setNextFocusDownId(R.id.rv_anime_grid);
                    if (i > 0 && scheduleChips[i - 1] != null) {
                        chip.setNextFocusLeftId(scheduleChips[i - 1].getId());
                    } else {
                        chip.setNextFocusLeftId(R.id.btn_tab_jadwal);
                    }
                    if (i < scheduleChips.length - 1 && scheduleChips[i + 1] != null) chip.setNextFocusRightId(scheduleChips[i + 1].getId());
                }
            }
        }

        btnPrevPage = findViewById(R.id.btn_prev_page);
        btnNextPage = findViewById(R.id.btn_next_page);
        layoutPagination = findViewById(R.id.layout_pagination);

        setupNavGrouping();

        layoutEmptyState = findViewById(R.id.layout_empty_state);
        tvEmptyTitle = findViewById(R.id.tv_empty_title);
        tvEmptyDesc = findViewById(R.id.tv_empty_desc);
        btnEmptyRetry = findViewById(R.id.btn_empty_retry);

        // Command HUD & Filter Bar
        layoutCommandBanner = findViewById(R.id.layout_command_banner);
        tvCommandOutput = findViewById(R.id.tv_command_output);
        btnCloseCommandBanner = findViewById(R.id.btn_close_command_banner);
        layoutActiveFilter = findViewById(R.id.layout_active_filter);
        tvActiveFilterLabel = findViewById(R.id.tv_active_filter_label);
        btnClearFilter = findViewById(R.id.btn_clear_filter);
        btnClearHistoryAll = findViewById(R.id.btn_clear_history_all);
        btnFilterCatalog = findViewById(R.id.btn_filter_catalog);
        if (btnFilterCatalog != null) {
            btnFilterCatalog.setOnClickListener(v -> showCatalogFilterDialog());
            TvFocusHelper.attachFocusScale(btnFilterCatalog, 1.08f, 4f);
        }
        if (tvActiveFilterLabel != null) {
            tvActiveFilterLabel.setOnClickListener(v -> {
                if ("katalog".equals(currentView)) {
                    showCatalogFilterDialog();
                } else if ("genre".equals(currentView)) {
                    showGenreSelectorDialog();
                }
            });
        }

        int spanCount = getResources().getInteger(R.integer.anime_grid_columns);
        final boolean tvGrid = TvFocusHelper.isTv(this);
        GridLayoutManager glm = new GridLayoutManager(this, spanCount) {
            @Override
            protected void calculateExtraLayoutSpace(@NonNull RecyclerView.State state, @NonNull int[] extraLayoutSpace) {
                if (!tvGrid) {
                    super.calculateExtraLayoutSpace(state, extraLayoutSpace);
                    return;
                }
                // Siapkan ±1 baris di luar layar (atas & bawah) supaya saat D-pad ditahan
                // baris berikutnya SUDAH ter-layout dan focusSearch menemukannya,
                // alih-alih fokus "lari" ke tombol halaman / tab.
                int extra = getHeight() / 2;
                extraLayoutSpace[0] = extra;
                extraLayoutSpace[1] = extra;
            }
        };
        adapter = new AnimeAdapter(this);
        adapter.setOnItemOptions(this::showCollectionOptions);
        glm.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return (adapter != null && adapter.isHeader(position)) ? glm.getSpanCount() : 1;
            }
        });
        rvGrid.setLayoutManager(glm);
        rvGrid.setAdapter(adapter);
        // Performance tuning: bedakan antara Android TV (ramah low-RAM STB & 60 FPS) dan Mobile
        rvGrid.setHasFixedSize(true);
        if (TvFocusHelper.isTv(this)) {
            // Pada TV: hilangkan layout animation agar tidak membebani GPU TV Stick
            rvGrid.setLayoutAnimation(null);
            // Sediakan cache 10 view (cukup untuk 1 baris atas & bawah) tanpa boros RAM (< 1.5MB)
            rvGrid.setItemViewCacheSize(10);
            RecyclerView.RecycledViewPool pool = new RecyclerView.RecycledViewPool();
            pool.setMaxRecycledViews(0, 12);
            rvGrid.setRecycledViewPool(pool);
        } else {
            rvGrid.setItemViewCacheSize(20);
            rvGrid.setDrawingCacheEnabled(true);
            rvGrid.setDrawingCacheQuality(View.DRAWING_CACHE_QUALITY_LOW);
        }

        RecyclerView rvHomeRows = findViewById(R.id.rv_home_rows);
        if (btnTabBeranda != null && rvHomeRows != null) {
            tvHome = new TvHomeRows(this, rvHomeRows, new TvHomeRows.Host() {
                @Override public boolean isSafeModeEnabled() { return MainActivity.this.isSafeModeEnabled(); }
                @Override public boolean isAdultAnime(JSONObject anime) { return MainActivity.this.isAdultAnime(anime); }
                @Override public View sidebarTarget() { return getActiveTabButton(); }
                @Override public boolean topMenu() { return tvTopMenu; }
            });
            tvHome.setLayoutMode(TvFocusHelper.homeLayout(this));
        }

        setupTabsAndListeners();
        if (phoneKit) setupPhoneChrome();

        if (TvFocusHelper.isTv(this)) {
            applyTvTopBarCompression();
            setupTvSidebarFocusListener();
            final TextView firstTab = getActiveTabButton();
            firstTab.post(() -> firstTab.requestFocus());
        }

        // 1. Jalankan backend Python lokal
        startEmbeddedBackend();

        // 2. Tunggu backend siap lalu muat konten pertama
        waitForServerAndLoadCatalog(0);

        handleIncomingIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIncomingIntent(intent);
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent != null && intent.hasExtra("genre")) {
            String targetGenre = intent.getStringExtra("genre");
            if (targetGenre != null && !targetGenre.trim().isEmpty()) {
                setGenreFilter(targetGenre.trim());
            }
        }
    }

    private void setupTvSidebarFocusListener() {
        if (layoutTvSidebar == null || !TvFocusHelper.isTv(this) || tvTopMenu) return;
        layoutTvSidebar.getViewTreeObserver().addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
            if (newFocus == null || !TvFocusHelper.isTv(this)) return;
            boolean insideSidebar = isViewDescendantOf(newFocus, layoutTvSidebar);
            if (insideSidebar && !isTvSidebarExpanded) {
                setTvSidebarExpanded(true, true);
            } else if (!insideSidebar && isTvSidebarExpanded) {
                setTvSidebarExpanded(false, true);
            }
        });
    }

    private boolean isViewDescendantOf(View child, View parent) {
        if (child == null || parent == null) return false;
        if (child == parent) return true;
        ViewParent p = child.getParent();
        while (p != null) {
            if (p == parent) return true;
            p = p.getParent();
        }
        return false;
    }

    private void setTvSidebarExpanded(boolean expand, boolean animate) {
        if (layoutTvSidebar == null || !TvFocusHelper.isTv(this) || tvTopMenu) return;
        isTvSidebarExpanded = expand;

        int targetWidth = expand ? dpToPx(210) : dpToPx(64);
        int targetPaddingStart = expand ? dpToPx(16) : dpToPx(8);
        int targetPaddingEnd = expand ? dpToPx(12) : dpToPx(8);

        if (tvSidebarAnimator != null && tvSidebarAnimator.isRunning()) {
            tvSidebarAnimator.cancel();
        }

        if (animate) {
            int startWidth = layoutTvSidebar.getWidth();
            if (startWidth <= 0) startWidth = expand ? dpToPx(64) : dpToPx(210);
            tvSidebarAnimator = ValueAnimator.ofInt(startWidth, targetWidth);
            tvSidebarAnimator.setDuration(200);
            tvSidebarAnimator.setInterpolator(new DecelerateInterpolator());
            tvSidebarAnimator.addUpdateListener(anim -> {
                int val = (Integer) anim.getAnimatedValue();
                ViewGroup.LayoutParams lp = layoutTvSidebar.getLayoutParams();
                if (lp != null) {
                    lp.width = val;
                    layoutTvSidebar.setLayoutParams(lp);
                }
            });
            tvSidebarAnimator.start();
        } else {
            ViewGroup.LayoutParams lp = layoutTvSidebar.getLayoutParams();
            if (lp != null) {
                lp.width = targetWidth;
                layoutTvSidebar.setLayoutParams(lp);
            }
        }

        layoutTvSidebar.setPadding(targetPaddingStart, dpToPx(20), targetPaddingEnd, dpToPx(16));

        // 1. App Brand Logo
        if (layoutTvBrand != null && tvAppLogo != null) {
            if (expand) {
                // Desain: satu kata "KitsuneTV", tanpa badge "TV" terpisah.
                tvAppLogo.setText("KitsuneTV");
                tvAppLogo.setCompoundDrawablePadding(dpToPx(8));
                if (tvBadgeTv != null) tvBadgeTv.setVisibility(View.GONE);
                if (layoutTvBrand instanceof LinearLayout) {
                    ((LinearLayout) layoutTvBrand).setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                }
                layoutTvBrand.setPadding(dpToPx(6), 0, dpToPx(6), 0);
            } else {
                tvAppLogo.setText("");
                tvAppLogo.setCompoundDrawablePadding(0);
                if (tvBadgeTv != null) tvBadgeTv.setVisibility(View.GONE);
                if (layoutTvBrand instanceof LinearLayout) {
                    ((LinearLayout) layoutTvBrand).setGravity(Gravity.CENTER);
                }
                layoutTvBrand.setPadding(0, 0, 0, 0);
            }
        }

        // 2. Quick Search Box
        if (layoutSearchBox != null && etSearch != null) {
            if (expand) {
                etSearch.setHint("Cari");
                layoutSearchBox.setPadding(dpToPx(10), 0, dpToPx(10), 0);
                etSearch.setPadding(0, 0, 0, 0);
                etSearch.setCompoundDrawablePadding(dpToPx(6));
                if (btnClearSearch != null) {
                    btnClearSearch.setVisibility(etSearch.getText().length() > 0 ? View.VISIBLE : View.GONE);
                }
            } else {
                etSearch.setHint("");
                layoutSearchBox.setPadding(0, 0, 0, 0);
                int searchPad = (dpToPx(48) - dpToPx(15)) / 2;
                etSearch.setPadding(searchPad, 0, searchPad, 0);
                etSearch.setCompoundDrawablePadding(0);
                if (btnClearSearch != null) {
                    btnClearSearch.setVisibility(View.GONE);
                }
            }
        }

        // 3. Navigation Tabs
        TextView[] tvTabs = navTabs();
        int tabPad = (dpToPx(48) - dpToPx(15)) / 2;
        for (TextView tab : tvTabs) {
            if (tab == null) continue;
            if (expand) {
                tab.setText(getTabTitleString(tab));
                tab.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                tab.setPadding(dpToPx(10), 0, dpToPx(10), 0);
                tab.setCompoundDrawablePadding(dpToPx(8));
            } else {
                tab.setText("");
                tab.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                tab.setPadding(tabPad, 0, tabPad, 0);
                tab.setCompoundDrawablePadding(0);
            }
        }

        // 4. Bottom Controls (Server Status & Menu)
        if (layoutTvBottomControls != null && btnStatusPower != null && btnToggleMenu != null) {
            if (expand) {
                // Desain KitsuneTV: baris "≡ Menu" seperti tab, lalu teks status "● backend lokal · 12 ms".
                layoutTvBottomControls.setOrientation(LinearLayout.VERTICAL);
                layoutTvBottomControls.setGravity(Gravity.START);
                btnStatusPower.setVisibility(View.GONE);

                LinearLayout.LayoutParams lpMenu = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(38));
                btnToggleMenu.setLayoutParams(lpMenu);
                btnToggleMenu.setText("Menu");
                btnToggleMenu.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                btnToggleMenu.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                btnToggleMenu.setPadding(dpToPx(10), 0, dpToPx(10), 0);
                btnToggleMenu.setCompoundDrawablePadding(dpToPx(8));

                if (tvStatusPing != null) {
                    LinearLayout.LayoutParams lpPing = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    lpPing.topMargin = dpToPx(8);
                    lpPing.setMarginStart(dpToPx(10));
                    tvStatusPing.setLayoutParams(lpPing);
                    tvStatusPing.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f);
                }
                wireTvBottomFocus();
            } else {
                layoutTvBottomControls.setOrientation(LinearLayout.VERTICAL);
                layoutTvBottomControls.setGravity(Gravity.CENTER_HORIZONTAL);
                btnStatusPower.setVisibility(View.VISIBLE);

                LinearLayout.LayoutParams lpPower = new LinearLayout.LayoutParams(dpToPx(38), dpToPx(38));
                lpPower.gravity = Gravity.CENTER_HORIZONTAL;
                btnStatusPower.setLayoutParams(lpPower);
                btnStatusPower.setPadding(dpToPx(9), dpToPx(9), dpToPx(9), dpToPx(9));

                LinearLayout.LayoutParams lpMenu = new LinearLayout.LayoutParams(dpToPx(38), dpToPx(38));
                lpMenu.gravity = Gravity.CENTER_HORIZONTAL;
                lpMenu.topMargin = dpToPx(8);
                btnToggleMenu.setLayoutParams(lpMenu);
                btnToggleMenu.setText("");
                int menuPad = (dpToPx(38) - dpToPx(15)) / 2;
                btnToggleMenu.setPadding(menuPad, 0, menuPad, 0);
                btnToggleMenu.setCompoundDrawablePadding(0);
                btnToggleMenu.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);

                wireTvBottomFocus();
            }
            updateStatusPingLabel(lastBackendState);
        }
    }

    private int lastVisibleTabId() {
        int last = R.id.btn_toggle_menu;
        for (TextView t : navTabs()) if (t != null && t.getVisibility() == View.VISIBLE) last = t.getId();
        return last;
    }

    /** Tombol status backend dan Menu di bawah sidebar TV: kanan/bawah dari status selalu ke Menu,
     *  kiri/atas dari Menu kembali ke status, atas dari status ke baris Cari. */
    private void wireTvBottomFocus() {
        if (btnStatusPower == null || btnToggleMenu == null) return;
        if (btnStatusPower.getVisibility() != View.VISIBLE) {
            // Sidebar terbuka: tombol status disembunyikan, Menu langsung di bawah baris Cari.
            btnToggleMenu.setNextFocusUpId(R.id.layout_search_box);
            btnToggleMenu.setNextFocusLeftId(R.id.btn_toggle_menu);
            btnToggleMenu.setNextFocusRightId(R.id.rv_anime_grid);
            btnToggleMenu.setNextFocusDownId(R.id.btn_toggle_menu);
            return;
        }
        int lastTab = layoutSearchBox != null ? R.id.layout_search_box : lastVisibleTabId();
        btnStatusPower.setNextFocusUpId(lastTab);
        btnStatusPower.setNextFocusLeftId(R.id.btn_status_power);
        btnStatusPower.setNextFocusRightId(R.id.btn_toggle_menu);
        btnStatusPower.setNextFocusDownId(R.id.btn_toggle_menu);
        btnToggleMenu.setNextFocusUpId(R.id.btn_status_power);
        btnToggleMenu.setNextFocusLeftId(R.id.btn_status_power);
        btnToggleMenu.setNextFocusRightId(R.id.rv_anime_grid);
        btnToggleMenu.setNextFocusDownId(R.id.btn_toggle_menu);
    }

    private void applyTvTopBarCompression() {
        if (!TvFocusHelper.isTv(this)) return;
        if (tvTopMenu) {
            setupTvTopMenu();
            return;
        }

        boolean isVerticalSidebar = (layoutTabsContainer != null && layoutTabsContainer.getOrientation() == LinearLayout.VERTICAL);
        if (isVerticalSidebar) {
            // Android TV Left Sidebar (Apple Flat 10-Foot UI):
            TextView[] tvTabs = navTabs();
            for (int i = 0; i < tvTabs.length; i++) {
                TextView tab = tvTabs[i];
                if (tab != null) {
                    LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(38));
                    tlp.setMargins(0, dpToPx(2), 0, dpToPx(2));
                    tab.setLayoutParams(tlp);
                    tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                    tab.setNextFocusRightId(R.id.rv_anime_grid);
                    tab.setNextFocusLeftId(tab.getId());
                    tab.setNextFocusUpId(i == 0 ? tab.getId() : tvTabs[i - 1].getId());
                    tab.setNextFocusDownId(i == tvTabs.length - 1 ? R.id.layout_search_box : tvTabs[i + 1].getId());
                }
            }

            // Baris "Cari" ada di bawah tab terakhir, lalu turun ke Menu.
            if (layoutSearchBox != null) {
                layoutSearchBox.setNextFocusUpId(lastVisibleTabId());
                layoutSearchBox.setNextFocusDownId(R.id.btn_toggle_menu);
                layoutSearchBox.setNextFocusRightId(R.id.rv_anime_grid);
                layoutSearchBox.setNextFocusLeftId(R.id.layout_search_box);
            }
            wireTvBottomFocus();
            setTvSidebarExpanded(isTvSidebarExpanded, false);
            updateTabButtons();
            return;
        }

        if (layoutHeaderRoot != null) {
            ViewGroup.LayoutParams lp = layoutHeaderRoot.getLayoutParams();
            if (lp != null) {
                lp.height = dpToPx(44);
                layoutHeaderRoot.setLayoutParams(lp);
            }
        }
        if (layoutSearchBox != null) {
            ViewGroup.LayoutParams lp = layoutSearchBox.getLayoutParams();
            if (lp != null) {
                lp.height = dpToPx(38);
                layoutSearchBox.setLayoutParams(lp);
            }
        }
        if (btnToggleMenu != null) {
            ViewGroup.LayoutParams lp = btnToggleMenu.getLayoutParams();
            if (lp != null) {
                lp.height = dpToPx(38);
                btnToggleMenu.setLayoutParams(lp);
            }
        }
        if (layoutTabsSegmented != null) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) layoutTabsSegmented.getLayoutParams();
            if (mlp != null) {
                mlp.topMargin = dpToPx(2);
                mlp.bottomMargin = dpToPx(4);
                layoutTabsSegmented.setLayoutParams(mlp);
            }
            layoutTabsSegmented.setPadding(0, 0, 0, 0);
        }

        if (layoutTabsContainer != null) {
            ViewGroup.LayoutParams clp = layoutTabsContainer.getLayoutParams();
            if (clp != null) {
                clp.width = ViewGroup.LayoutParams.MATCH_PARENT;
                clp.height = dpToPx(42);
                layoutTabsContainer.setLayoutParams(clp);
            }
        }
        // Pada Android TV horizontal layout (fallback), seluruh 7 tab
        // dibagikan rata (weight=1.0f) membentang penuh 100% menyesuaikan lebar layar TV (10-Foot UI)
        TextView[] tvTabs = navTabs();
        for (int i = 0; i < tvTabs.length; i++) {
            TextView tab = tvTabs[i];
            if (tab != null) {
                LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, dpToPx(38), 1.0f);
                tlp.setMarginEnd(i < tvTabs.length - 1 ? dpToPx(6) : 0);
                tab.setLayoutParams(tlp);
                tab.setGravity(Gravity.CENTER);
                tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                tab.setPadding(dpToPx(6), 0, dpToPx(6), 0);
                // Kosongkan compound drawable XML agar tidak terpisah ke tepi kiri,
                // di TV digantikan oleh CenteredImageSpan inline di updateTvTabSpannable()
                tab.setCompoundDrawablesWithIntrinsicBounds(null, null, null, null);
            }
        }

        // Hubungkan D-Pad spasial horizontal header TV:
        if (layoutSearchBox != null) {
            layoutSearchBox.setNextFocusRightId(R.id.btn_status_power);
            layoutSearchBox.setNextFocusDownId(R.id.btn_tab_musim);
        }
        if (btnStatusPower != null) {
            btnStatusPower.setNextFocusLeftId(R.id.layout_search_box);
            btnStatusPower.setNextFocusRightId(R.id.btn_toggle_menu);
            btnStatusPower.setNextFocusDownId(R.id.btn_tab_riwayat);
        }
        if (btnToggleMenu != null) {
            btnToggleMenu.setNextFocusLeftId(R.id.btn_status_power);
            btnToggleMenu.setNextFocusDownId(R.id.btn_tab_genre);
        }

        // Hubungkan panah ATAS dari tab ke elemen header yang tepat:
        if (btnTabMusim != null) btnTabMusim.setNextFocusUpId(R.id.layout_search_box);
        if (btnTabAiring != null) btnTabAiring.setNextFocusUpId(R.id.layout_search_box);
        if (btnTabJadwal != null) btnTabJadwal.setNextFocusUpId(R.id.layout_search_box);
        if (btnTabRiwayat != null) btnTabRiwayat.setNextFocusUpId(R.id.btn_status_power);
        if (btnTabFavorit != null) btnTabFavorit.setNextFocusUpId(R.id.btn_status_power);
        if (btnTabKatalog != null) btnTabKatalog.setNextFocusUpId(R.id.btn_toggle_menu);
        if (btnTabGenre != null) btnTabGenre.setNextFocusUpId(R.id.btn_toggle_menu);

        // Sambungkan rantai D-Pad horizontal penuh 7 tab tanpa ada yang ter-skip:
        if (btnTabMusim != null) {
            btnTabMusim.setNextFocusLeftId(R.id.btn_tab_musim);
            btnTabMusim.setNextFocusRightId(R.id.btn_tab_airing);
        }
        if (btnTabAiring != null) {
            btnTabAiring.setNextFocusLeftId(R.id.btn_tab_musim);
            btnTabAiring.setNextFocusRightId(R.id.btn_tab_jadwal);
        }
        if (btnTabJadwal != null) {
            btnTabJadwal.setNextFocusLeftId(R.id.btn_tab_airing);
            btnTabJadwal.setNextFocusRightId(R.id.btn_tab_riwayat);
        }
        if (btnTabRiwayat != null) {
            btnTabRiwayat.setNextFocusLeftId(R.id.btn_tab_jadwal);
            btnTabRiwayat.setNextFocusRightId(R.id.btn_tab_favorit);
        }
        if (btnTabFavorit != null) {
            btnTabFavorit.setNextFocusLeftId(R.id.btn_tab_riwayat);
            btnTabFavorit.setNextFocusRightId(R.id.btn_tab_katalog);
        }
        if (btnTabKatalog != null) {
            btnTabKatalog.setNextFocusLeftId(R.id.btn_tab_favorit);
            btnTabKatalog.setNextFocusRightId(R.id.btn_tab_genre);
        }
        if (btnTabGenre != null) {
            btnTabGenre.setNextFocusLeftId(R.id.btn_tab_katalog);
            btnTabGenre.setNextFocusRightId(R.id.btn_tab_genre);
        }

        updateTabButtons();
    }

    /**
     * Pengaturan "Tampilan Menu: Sidebar": layout TV ditulis sebagai menu atas; di sini disusun
     * ulang menjadi sidebar kiri 210dp (logo, pencarian, tab vertikal, status + Menu di bawah).
     * Setelah ini tvTopMenu bernilai false sehingga logika sidebar lama yang berjalan.
     */
    private void applyTvSidebarLayout() {
        if (!(layoutTvSidebar instanceof LinearLayout) || !(layoutTvSidebar.getParent() instanceof LinearLayout)) return;
        LinearLayout bar = (LinearLayout) layoutTvSidebar;
        LinearLayout root = (LinearLayout) bar.getParent();
        root.setOrientation(LinearLayout.HORIZONTAL);

        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setGravity(Gravity.TOP | Gravity.START);
        bar.setLayoutParams(new LinearLayout.LayoutParams(dpToPx(210), ViewGroup.LayoutParams.MATCH_PARENT));
        bar.setBackgroundResource(R.color.bg_surface);
        bar.setPadding(dpToPx(16), dpToPx(20), dpToPx(12), dpToPx(16));

        View brand = findViewById(R.id.layout_tv_brand);
        if (brand != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dpToPx(12);
            brand.setLayoutParams(lp);
            brand.setPadding(dpToPx(6), 0, dpToPx(6), 0);
        }
        View tabsScroll = findViewById(R.id.layout_tabs_segmented);
        if (tabsScroll != null) {
            tabsScroll.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        LinearLayout tabs = findViewById(R.id.layout_tabs_container);
        if (tabs != null) {
            tabs.setOrientation(LinearLayout.VERTICAL);
            tabs.setGravity(Gravity.TOP | Gravity.START);
            tabs.setLayoutParams(new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        // Desain KitsuneTV: pencarian jadi baris "Cari" biasa tepat di bawah tab terakhir. Diletakkan di
        // bilah (bukan di dalam HorizontalScrollView tab) lalu diikuti spacer, supaya saat keyboard
        // memperkecil jendela yang menyusut spacer-nya dan baris Cari tetap terlihat.
        View search = findViewById(R.id.layout_search_box);
        if (search != null && tabsScroll != null && search.getParent() == bar) {
            bar.removeView(search);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(38));
            lp.setMargins(0, dpToPx(2), 0, dpToPx(2));
            int at = bar.indexOfChild(tabsScroll) + 1;
            bar.addView(search, at, lp);
            bar.addView(new View(this), at + 1, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            search.setBackgroundResource(R.drawable.bg_tv_sidebar_item);
            TextView et = findViewById(R.id.et_search);
            if (et != null) {
                et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                et.setHintTextColor(Palette.textMuted);
            }
        }
        View bottom = findViewById(R.id.layout_tv_bottom_controls);
        if (bottom != null) {
            bottom.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            bottom.setPadding(0, dpToPx(8), 0, 0);
            // Baris status "● backend lokal · 12 ms" di paling bawah, di bawah Menu.
            View ping = findViewById(R.id.tv_status_ping);
            if (ping != null && ping.getParent() == bottom) {
                ((LinearLayout) bottom).removeView(ping);
                ((LinearLayout) bottom).addView(ping);
            }
        }
        if (btnToggleMenu != null) {
            btnToggleMenu.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_menu_lines, 0, 0, 0);
            btnToggleMenu.setBackgroundResource(R.drawable.bg_tv_sidebar_item);
        }

        // Garis pemisah tipis + area konten di kanan, mengisi sisa lebar.
        View divider = new View(this);
        divider.setBackgroundResource(R.color.border_soft);
        int barIndex = root.indexOfChild(bar);
        root.addView(divider, barIndex + 1, new LinearLayout.LayoutParams(dpToPx(1), ViewGroup.LayoutParams.MATCH_PARENT));
        if (root.getChildCount() > barIndex + 2) {
            View content = root.getChildAt(barIndex + 2);
            content.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            content.setPadding(dpToPx(18), dpToPx(16), dpToPx(24), dpToPx(12));
        }
    }

    /**
     * Menu atas TV (ala ani.pm): tab berupa pil teks berderet, lalu pencarian, status backend
     * dan Menu di kanan. Kiri/kanan berpindah di dalam bilah, bawah turun ke konten.
     */
    private void setupTvTopMenu() {
        TextView[] tabs = navTabs();
        for (int i = 0; i < tabs.length; i++) {
            TextView tab = tabs[i];
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(36));
            tlp.setMarginEnd(dpToPx(4));
            tab.setLayoutParams(tlp);
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            tab.setNextFocusUpId(tab.getId());
            tab.setNextFocusDownId(View.NO_ID);
            tab.setNextFocusLeftId(i == 0 ? tab.getId() : tabs[i - 1].getId());
            tab.setNextFocusRightId(i == tabs.length - 1 ? R.id.layout_search_box : tabs[i + 1].getId());
        }
        int lastTab = tabs.length > 0 ? tabs[tabs.length - 1].getId() : R.id.layout_search_box;
        if (layoutSearchBox != null) {
            layoutSearchBox.setNextFocusLeftId(lastTab);
            layoutSearchBox.setNextFocusRightId(R.id.btn_status_power);
            layoutSearchBox.setNextFocusUpId(R.id.layout_search_box);
            layoutSearchBox.setNextFocusDownId(View.NO_ID);
        }
        if (btnStatusPower != null) {
            btnStatusPower.setNextFocusLeftId(R.id.layout_search_box);
            btnStatusPower.setNextFocusRightId(R.id.btn_toggle_menu);
            btnStatusPower.setNextFocusUpId(R.id.btn_status_power);
            btnStatusPower.setNextFocusDownId(View.NO_ID);
        }
        if (btnToggleMenu != null) {
            btnToggleMenu.setNextFocusLeftId(R.id.btn_status_power);
            btnToggleMenu.setNextFocusRightId(R.id.btn_toggle_menu);
            btnToggleMenu.setNextFocusUpId(R.id.btn_toggle_menu);
            btnToggleMenu.setNextFocusDownId(View.NO_ID);
        }
        updateTabButtons();
    }

    private void setupDialogWindowBounds(Dialog dialog) {
        if (dialog == null || dialog.getWindow() == null) return;
        dialog.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        int width = TvFocusHelper.isTv(this)
                ? Math.min(dpToPx(700), (int) (getResources().getDisplayMetrics().widthPixels * 0.80f))
                : ViewGroup.LayoutParams.MATCH_PARENT;
        dialog.getWindow().setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private int dpToPx(int dp) {
        return (int) (dp * getResources().getDisplayMetrics().density + 0.5f);
    }

    /**
     * Mengupdate warna dan background indikator icon server backend.
     * @param state 1 = Online (Hijau), 0 = Checking / Booting (Kuning), 2 = Offline / Error (Merah)
     */
    private void updateBackendStatusUI(int state) {
        updateStatusPingLabel(state);
        if (btnStatusPower == null) return;
        if (state == 1) { // Online
            btnStatusPower.setColorFilter(Palette.success, PorterDuff.Mode.SRC_IN);
            btnStatusPower.setBackgroundResource(R.drawable.bg_status_pill);
        } else if (state == 0) { // Checking / Booting
            btnStatusPower.setColorFilter(Palette.warning, PorterDuff.Mode.SRC_IN);
            btnStatusPower.setBackgroundResource(R.drawable.bg_status_pill_warn);
        } else { // Offline / Error
            btnStatusPower.setColorFilter(Palette.danger, PorterDuff.Mode.SRC_IN);
            btnStatusPower.setBackgroundResource(R.drawable.bg_status_pill_err);
        }
    }

    private int lastBackendState = 0;

    /** Label "● lokal · 12 ms" di menu atas TV (sidebar terbuka: "● backend lokal · 12 ms"); titiknya berwarna sesuai status. */
    private void updateStatusPingLabel(int state) {
        lastBackendState = state;
        if (tvStatusPing == null) return;
        boolean sidebar = !tvTopMenu && TvFocusHelper.isTv(this) && layoutTvSidebar != null;
        if (!tvTopMenu && !(sidebar && isTvSidebarExpanded)) {
            tvStatusPing.setVisibility(View.GONE);
            return;
        }
        String label = state == 1 ? (lastPingMs >= 0 ? "lokal · " + lastPingMs + " ms" : "lokal")
                : state == 0 ? "memeriksa" : "offline";
        if (sidebar) label = "backend " + label;
        android.text.SpannableString sp = new android.text.SpannableString("● " + label);
        int dot = state == 1 ? Palette.success : state == 0 ? Palette.warning : Palette.danger;
        sp.setSpan(new android.text.style.ForegroundColorSpan(dot), 0, 1, 0);
        tvStatusPing.setText(sp);
        tvStatusPing.setVisibility(View.VISIBLE);
    }

    private void showLoadingState(String message) {
        if (layoutLoadingState != null) {
            if (tvLoadingLabel != null && message != null) {
                tvLoadingLabel.setText(message);
            }
            layoutLoadingState.setVisibility(View.VISIBLE);
        }
        if (rvGrid != null) {
            rvGrid.setAlpha(0.25f);
        }
        if (layoutEmptyState != null) {
            layoutEmptyState.setVisibility(View.GONE);
        }
    }

    private void setupTabsAndListeners() {
        if (btnToggleMenu != null) {
            btnToggleMenu.setOnClickListener(v -> showCommandHelpDialog());
        }

        etSearch.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH ||
                    (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER && event.getAction() == KeyEvent.ACTION_DOWN)) {
                hideKeyboard();
                etSearch.clearFocus();
                String raw = etSearch.getText().toString().trim();
                if (!raw.isEmpty()) {
                    if (raw.startsWith(":") || raw.startsWith("/")) {
                        executeCommand(raw.substring(1).trim());
                    } else {
                        if (isSafeModeEnabled() && isVulgarKeyword(raw)) {
                            showCommandOutput("> tatap$ Kata kunci dibatasi dalam Mode Aman. Matikan dengan :safemode off", true);
                            Toast.makeText(this, "Pencarian dibatasi dalam Mode Aman (:safemode off)", Toast.LENGTH_SHORT).show();
                            return true;
                        }
                        currentView = "cari";
                        currentSearchQuery = raw;
                        currentPage = 1;
                        totalPages = 1;
                        hasNextPage = false;
                        hasPagingInfo = false;
                        updateTabButtons();
                        updateActiveFilterBar();
                        showCommandOutput("> tatap$ cari \"" + raw + "\"", false);
                        fetchData();
                    }
                }
                return true;
            }
            return false;
        });

        if (TvFocusHelper.isTv(this)) {
            if (layoutSearchBox != null) {
                layoutSearchBox.setFocusable(true);
                TvFocusHelper.attachFocusScale(layoutSearchBox, 1.04f, 4f);
            }
            if (etSearch != null) {
                etSearch.setFocusable(false);
                etSearch.setFocusableInTouchMode(false);
            }
        }

        if (layoutSearchBox != null) {
            layoutSearchBox.setOnClickListener(v -> activateSearchInput());
            layoutSearchBox.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER) {
                        activateSearchInput();
                        return true;
                    }
                }
                return false;
            });
        }

        if (etSearch != null) {
            etSearch.setOnClickListener(v -> activateSearchInput());
            etSearch.setOnKeyListener((v, keyCode, event) -> {
                if (event.getAction() == KeyEvent.ACTION_DOWN) {
                    if (keyCode == KeyEvent.KEYCODE_BACK) {
                        hideKeyboard();
                        etSearch.clearFocus();
                        if (TvFocusHelper.isTv(this)) {
                            etSearch.setFocusable(false);
                            etSearch.setFocusableInTouchMode(false);
                            if (layoutSearchBox != null) layoutSearchBox.requestFocus();
                        }
                        return true;
                    } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                        hideKeyboard();
                        etSearch.clearFocus();
                        if (TvFocusHelper.isTv(this)) {
                            etSearch.setFocusable(false);
                            etSearch.setFocusableInTouchMode(false);
                            if (layoutTabsSegmented != null) {
                                layoutTabsSegmented.requestFocus();
                            } else if (rvGrid != null) {
                                rvGrid.requestFocus();
                            }
                        }
                        return true;
                    }
                }
                return false;
            });
        }

        if (btnTabBeranda != null) {
            btnTabBeranda.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                resetFiltersToTab("beranda");
            });
        }

        btnTabMusim.setOnClickListener(v -> {
            HapticHelper.performClick(v);
            resetFiltersToTab("musim");
        });

        btnTabAiring.setOnClickListener(v -> {
            HapticHelper.performClick(v);
            resetFiltersToTab("airing");
        });

        if (btnTabJadwal != null) {
            btnTabJadwal.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                resetFiltersToTab("jadwal");
            });
        }

        if (btnTabRiwayat != null) {
            btnTabRiwayat.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                resetFiltersToTab("riwayat");
            });
        }

        if (btnTabFavorit != null) {
            btnTabFavorit.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                resetFiltersToTab("favorit");
            });
        }

        btnTabKatalog.setOnClickListener(v -> {
            HapticHelper.performClick(v);
            if ("katalog".equals(currentView)) {
                showCatalogFilterDialog();
            } else {
                resetFiltersToTab("katalog");
            }
        });

        if (btnTabGenre != null) {
            btnTabGenre.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                showGenreSelectorDialog();
            });
        }

        if (btnDaySenin != null) btnDaySenin.setOnClickListener(v -> { HapticHelper.performTick(v); switchScheduleDay("monday"); });
        if (btnDaySelasa != null) btnDaySelasa.setOnClickListener(v -> { HapticHelper.performTick(v); switchScheduleDay("tuesday"); });
        if (btnDayRabu != null) btnDayRabu.setOnClickListener(v -> { HapticHelper.performTick(v); switchScheduleDay("wednesday"); });
        if (btnDayKamis != null) btnDayKamis.setOnClickListener(v -> { HapticHelper.performTick(v); switchScheduleDay("thursday"); });
        if (btnDayJumat != null) btnDayJumat.setOnClickListener(v -> { HapticHelper.performTick(v); switchScheduleDay("friday"); });
        if (btnDaySabtu != null) btnDaySabtu.setOnClickListener(v -> { HapticHelper.performTick(v); switchScheduleDay("saturday"); });
        if (btnDayMinggu != null) btnDayMinggu.setOnClickListener(v -> { HapticHelper.performTick(v); switchScheduleDay("sunday"); });

        btnPrevPage.setOnClickListener(v -> {
            if (currentPage > 1) {
                HapticHelper.performClick(v);
                currentPage--;
                showLoadingState("Memuat halaman " + currentPage + "...");
                fetchData();
            }
        });

        btnNextPage.setOnClickListener(v -> {
            HapticHelper.performClick(v);
            currentPage++;
            showLoadingState("Memuat halaman " + currentPage + "...");
            fetchData();
        });

        if (layoutCommandBanner != null) {
            layoutCommandBanner.setOnClickListener(v -> hideCommandBanner(true));
        }

        if (btnCloseCommandBanner != null) {
            btnCloseCommandBanner.setOnClickListener(v -> hideCommandBanner(true));
        }

        if (btnClearFilter != null) {
            btnClearFilter.setOnClickListener(v -> {
                if ("katalog".equals(currentView)) {
                    resetCatalogFilterState();
                    updateActiveFilterBar();
                    fetchData();
                } else {
                    resetFiltersToTab("musim");
                }
            });
        }

        if (btnHeaderAi != null) {
            btnHeaderAi.setOnClickListener(v -> {
                showAiSettingsDialog();
            });
        }

        if (btnHeaderGenre != null) {
            btnHeaderGenre.setOnClickListener(v -> {
                showGenreSelectorDialog();
            });
        }

        if (btnHeaderHelp != null) {
            btnHeaderHelp.setOnClickListener(v -> {
                showCommandHelpDialog();
            });
        }

        if (btnHeaderHistory != null) {
            btnHeaderHistory.setOnClickListener(v -> {
                resetFiltersToTab("riwayat");
            });
        }

        if (btnClearHistoryAll != null) {
            btnClearHistoryAll.setOnClickListener(v -> confirmAndClearHistory());
        }

        if (btnClearSearch != null) {
            btnClearSearch.setOnClickListener(v -> {
                HapticHelper.performTick(v);
                etSearch.setText("");
                if ("cari".equals(currentView)) {
                    resetFiltersToTab("musim");
                }
            });
        }

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                if (btnClearSearch != null) {
                    btnClearSearch.setVisibility(s != null && s.length() > 0 ? View.VISIBLE : View.GONE);
                }
            }

            @Override
            public void afterTextChanged(Editable s) {}
        });

        if (swipeRefreshLayout != null) {
            swipeRefreshLayout.setColorSchemeColors(Palette.accent, 0xFF8A5A2E);
            swipeRefreshLayout.setProgressBackgroundColorSchemeColor(Palette.surfaceElevated);
            swipeRefreshLayout.setOnRefreshListener(() -> {
                HapticHelper.performTick(swipeRefreshLayout);
                tabDataCache.clear();
                fetchData();
            });
        }

        if (btnEmptyRetry != null) {
            btnEmptyRetry.setOnClickListener(v -> {
                HapticHelper.performClick(v);
                tabDataCache.clear();
                fetchData();
            });
        }

        if (btnStatusPower != null) {
            btnStatusPower.setOnClickListener(v -> checkBackendStatus());
        }

        // Pasang respon fokus D-Pad TV pada seluruh elemen interaktif
        TvFocusHelper.attachFocusScale(btnToggleMenu, 1.1f, 6f);
        if (btnStatusPower != null) TvFocusHelper.attachFocusScale(btnStatusPower, 1.15f, 6f);
        if (layoutSearchBox != null) TvFocusHelper.attachFocusScale(layoutSearchBox, 1.03f, 4f);
        if (btnTabBeranda != null) TvFocusHelper.attachFocusScale(btnTabBeranda, 1.06f, 6f);
        TvFocusHelper.attachFocusScale(btnTabMusim, 1.06f, 6f);
        TvFocusHelper.attachFocusScale(btnTabAiring, 1.06f, 6f);
        if (btnTabJadwal != null) TvFocusHelper.attachFocusScale(btnTabJadwal, 1.06f, 6f);
        if (btnTabRiwayat != null) TvFocusHelper.attachFocusScale(btnTabRiwayat, 1.06f, 6f);
        if (btnTabFavorit != null) TvFocusHelper.attachFocusScale(btnTabFavorit, 1.06f, 6f);
        TvFocusHelper.attachFocusScale(btnTabKatalog, 1.06f, 6f);
        if (btnTabGenre != null) TvFocusHelper.attachFocusScale(btnTabGenre, 1.06f, 6f);
        TvFocusHelper.attachFocusScale(btnPrevPage, 1.1f, 6f);
        TvFocusHelper.attachFocusScale(btnNextPage, 1.1f, 6f);
        if (TvFocusHelper.isTv(this)) {
            btnPrevPage.setEnabled(false);
            btnPrevPage.setFocusable(false);
            btnPrevPage.setAlpha(0.4f);
        }
        TvFocusHelper.attachFocusScale(btnEmptyRetry, 1.08f, 6f);
        TvFocusHelper.attachFocusScale(btnClearFilter, 1.1f, 6f);
        TvFocusHelper.attachFocusScale(btnClearHistoryAll, 1.1f, 6f);
        TvFocusHelper.attachFocusScale(btnCloseCommandBanner, 1.1f, 6f);

        TextView[] dayButtons = {btnDaySenin, btnDaySelasa, btnDayRabu, btnDayKamis, btnDayJumat, btnDaySabtu, btnDayMinggu};
        for (TextView dBtn : dayButtons) {
            if (dBtn != null) {
                TvFocusHelper.attachFocusScale(dBtn, 1.08f, 6f);
                if (TvFocusHelper.isTv(this)) {
                    dBtn.setNextFocusUpId(R.id.btn_tab_jadwal);
                    dBtn.setNextFocusDownId(R.id.rv_anime_grid);
                    if (dBtn == btnDaySenin) {
                        dBtn.setNextFocusLeftId(R.id.btn_tab_jadwal);
                    }
                }
            }
        }
    }

    private void setFoldedMenuOpen(boolean open) {
        // No-op backward safety
    }

    private void toggleFoldedMenu() {
        showCommandHelpDialog();
    }

    /** Tab sidebar yang tampil, urut atas ke bawah: Beranda, Jadwal, Jelajah, Koleksi. */
    private TextView[] navTabs() {
        List<TextView> out = new ArrayList<>();
        for (TextView t : tabsWithBeranda(btnTabJadwal, btnTabMusim, btnTabAiring, btnTabRiwayat, btnTabFavorit, btnTabKatalog, btnTabGenre)) {
            if (t != null && t.getVisibility() != View.GONE) out.add(t);
        }
        return out.toArray(new TextView[0]);
    }

    /**
     * Sidebar diringkas jadi Beranda, Jadwal, Jelajah, Koleksi. Musim ini, Masih tayang,
     * Katalog dan Genre jadi chip di bawah "Jelajah"; Riwayat dan Favorit di bawah "Koleksi".
     * Chip ditaruh di baris chip hari Jadwal (layout_schedule_days) agar tidak perlu
     * mengubah tiga layout. Tombol tab lama tetap ada (tersembunyi) sehingga kunci view
     * dan perintah :musim/:airing/:katalog/:genre/:riwayat/:favorit tidak berubah.
     */
    private void setupNavGrouping() {
        for (TextView t : new TextView[]{btnTabAiring, btnTabFavorit, btnTabKatalog, btnTabGenre}) {
            if (t != null) t.setVisibility(View.GONE);
        }
        if (btnTabBeranda != null && btnTabJadwal != null && btnTabJadwal.getParent() instanceof ViewGroup
                && btnTabJadwal.getParent() == btnTabBeranda.getParent()) {
            ViewGroup p = (ViewGroup) btnTabJadwal.getParent();
            p.removeView(btnTabJadwal);
            p.addView(btnTabJadwal, p.indexOfChild(btnTabBeranda) + 1);
        }
        for (TextView t : new TextView[]{btnTabMusim, btnTabRiwayat}) {
            if (t == null) continue;
            if (t.getCompoundDrawablesRelative()[0] != null) {
                t.setCompoundDrawablesRelativeWithIntrinsicBounds(getTabIconRes(t), 0, 0, 0);
            }
            t.setText(getTabTitleString(t));
        }

        if (!(layoutScheduleDays instanceof ViewGroup) || ((ViewGroup) layoutScheduleDays).getChildCount() == 0
                || !(((ViewGroup) layoutScheduleDays).getChildAt(0) instanceof LinearLayout)) return;
        LinearLayout row = (LinearLayout) ((ViewGroup) layoutScheduleDays).getChildAt(0);
        boolean tv = TvFocusHelper.isTv(this);
        subTabChips = new TextView[jelajahKeys().length];
        for (int i = 0; i < subTabChips.length; i++) {
            TextView chip = new TextView(this);
            chip.setId(View.generateViewId());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(phoneKit ? 32 : 28));
            lp.setMarginEnd(dpToPx(phoneKit ? 8 : 6));
            chip.setLayoutParams(lp);
            chip.setMinWidth(dpToPx(62));
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(dpToPx(12), 0, dpToPx(12), 0);
            if (phoneKit) chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            else chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_caption));
            chip.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setVisibility(View.GONE);
            final int idx = i;
            chip.setOnClickListener(v -> {
                HapticHelper.performTick(v);
                onSubTabChipClick(idx);
            });
            if (tv) TvFocusHelper.attachFocusScale(chip, 1.06f, 4f);
            row.addView(chip, i);
            subTabChips[i] = chip;
        }
        for (int i = 0; i < subTabChips.length; i++) {
            subTabChips[i].setNextFocusDownId(R.id.rv_anime_grid);
            if (i + 1 < subTabChips.length) subTabChips[i].setNextFocusRightId(subTabChips[i + 1].getId());
            if (i > 0) subTabChips[i].setNextFocusLeftId(subTabChips[i - 1].getId());
        }
        if (tv) setupTvBrowseChrome();
    }

    /**
     * TV: baris chip pindah ke baris header (menggantikan judul seksi), paginasi jadi pil
     * bernomor (‹ 1 2 3 … 20 ›), plus petunjuk keycap di kiri bawah dan "Halaman x / y" di kanan.
     */
    private void setupTvBrowseChrome() {
        tvBrowseChrome = true;
        if (layoutSectionHeader instanceof LinearLayout && layoutScheduleDays.getParent() instanceof ViewGroup) {
            ((ViewGroup) layoutScheduleDays.getParent()).removeView(layoutScheduleDays);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMarginEnd(dpToPx(12));
            ((LinearLayout) layoutSectionHeader).addView(layoutScheduleDays, 1, lp);
            ViewGroup.LayoutParams hp = layoutSectionHeader.getLayoutParams();
            hp.height = dpToPx(48);
            layoutSectionHeader.setLayoutParams(hp);
        }
        if (tvItemCount != null) {
            tvItemCount.setTypeface(android.graphics.Typeface.MONOSPACE);
            tvItemCount.setTextColor(Palette.textMuted);
        }
        if (!(layoutPagination instanceof LinearLayout) || btnPrevPage == null || btnNextPage == null) return;
        LinearLayout bar = (LinearLayout) layoutPagination;
        ViewGroup.LayoutParams bp = bar.getLayoutParams();
        bp.height = dpToPx(46);
        bar.setLayoutParams(bp);
        bar.setPadding(dpToPx(6), dpToPx(5), dpToPx(6), dpToPx(5));
        android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
        pill.setColor(Palette.surface);
        pill.setStroke(dpToPx(1), Palette.border);
        pill.setCornerRadius(dpToPx(23));
        bar.setBackground(pill);
        for (TextView b : new TextView[]{btnPrevPage, btnNextPage}) {
            b.setText(b == btnPrevPage ? "‹" : "›");
            // Kiri/kanan lewat nomor halaman, bukan langsung ke ‹/› (yang bisa tak fokus di halaman 1).
            b.setNextFocusLeftId(View.NO_ID);
            b.setNextFocusRightId(View.NO_ID);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            b.setTextColor(Palette.text);
            b.setBackgroundResource(R.drawable.bg_tv_page_num);
            b.setForeground(null);
            b.setPadding(0, 0, 0, dpToPx(2));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) b.getLayoutParams();
            lp.width = dpToPx(36);
            lp.height = dpToPx(36);
            b.setLayoutParams(lp);
        }
        if (tvPageIndicator != null) tvPageIndicator.setVisibility(View.GONE);
        tvPageNumbers = new LinearLayout(this);
        tvPageNumbers.setOrientation(LinearLayout.HORIZONTAL);
        tvPageNumbers.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT);
        nlp.setMargins(dpToPx(6), 0, dpToPx(6), 0);
        bar.addView(tvPageNumbers, bar.indexOfChild(btnPrevPage) + 1, nlp);

        if (!(bar.getParent() instanceof FrameLayout)) return;
        FrameLayout stage = (FrameLayout) bar.getParent();
        // Scrim bawah agar petunjuk & paginasi terbaca di atas poster.
        tvBottomScrim = new View(this);
        tvBottomScrim.setBackground(new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                // Separuh bawah pekat (di belakang pil & petunjuk), separuh atas memudar ke poster.
                new int[]{Palette.bgRoot, Palette.bgRoot, Palette.alpha(Palette.bgRoot, 0)}));
        stage.addView(tvBottomScrim, stage.indexOfChild(bar),
                new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(84), Gravity.BOTTOM));

        LinearLayout hints = new LinearLayout(this);
        hints.setOrientation(LinearLayout.HORIZONTAL);
        hints.setGravity(Gravity.CENTER_VERTICAL);
        String[] h = {"OK", "Detail", "D-pad", "Pilih"};
        for (int i = 0; i < h.length; i++) {
            TextView t = new TextView(this);
            t.setText(h[i]);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, i % 2 == 0 ? 11 : 13);
            if (i % 2 == 0) {
                t.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
                t.setTextColor(Palette.textSecondary);
                t.setBackgroundResource(R.drawable.bg_tv_keycap);
                t.setPadding(dpToPx(6), dpToPx(1), dpToPx(6), dpToPx(2));
            } else {
                t.setTextColor(Palette.textMuted);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dpToPx(i % 2 == 0 ? 6 : 16));
            hints.addView(t, lp);
        }
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(46), Gravity.BOTTOM | Gravity.START);
        hlp.setMargins(dpToPx(8), 0, 0, dpToPx(10));
        stage.addView(hints, hlp);
        tvPageHints = hints;

        tvPageLabel = new TextView(this);
        tvPageLabel.setTypeface(android.graphics.Typeface.MONOSPACE);
        tvPageLabel.setTextColor(Palette.textMuted);
        tvPageLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tvPageLabel.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams llp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dpToPx(46), Gravity.BOTTOM | Gravity.END);
        llp.setMargins(0, 0, dpToPx(8), dpToPx(10));
        stage.addView(tvPageLabel, llp);

        // Ikuti visibilitas paginasi (diatur di beberapa tempat).
        bar.getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            int v = bar.getVisibility();
            for (View x : new View[]{tvBottomScrim, tvPageHints, tvPageLabel}) {
                if (x.getVisibility() != v) x.setVisibility(v);
            }
        });
        if (rvGrid != null) rvGrid.setPadding(rvGrid.getPaddingLeft(), rvGrid.getPaddingTop(), rvGrid.getPaddingRight(), dpToPx(76));
    }

    /** Nomor halaman TV: 1 … (cur-1) cur (cur+1) … last, minimal tiga nomor bila ada. */
    private void renderTvPageNumbers(boolean canNext) {
        if (tvPageNumbers == null) return;
        boolean hadFocus = tvPageNumbers.hasFocus();
        tvPageNumbers.removeAllViews();
        int last = totalPages > 1 ? totalPages : (canNext ? currentPage + 1 : currentPage);
        int start = Math.max(1, currentPage - 1), end = Math.min(last, currentPage + 1);
        if (start == 1) end = Math.min(last, 3);
        if (end == last) start = Math.max(1, last - 2);
        View active = null;
        if (start > 1) {
            addTvPageNum(1);
            if (start > 2) addTvPageEllipsis();
        }
        for (int p = start; p <= end; p++) {
            View v = addTvPageNum(p);
            if (p == currentPage) active = v;
        }
        if (end < last && totalPages > 1) {
            if (end < last - 1) addTvPageEllipsis();
            addTvPageNum(last);
        }
        tvActivePageView = active;
        if (tvPageLabel != null) tvPageLabel.setText("Halaman " + currentPage + (totalPages > 1 ? " / " + totalPages : ""));
        if (hadFocus && active != null) active.requestFocus();
    }

    private View addTvPageNum(int page) {
        TextView t = new TextView(this);
        boolean cur = page == currentPage;
        t.setText(String.valueOf(page));
        t.setGravity(Gravity.CENTER);
        t.setTypeface(android.graphics.Typeface.MONOSPACE, cur ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setTextColor(cur ? Palette.text : Palette.textMuted);
        t.setBackgroundResource(cur ? R.drawable.bg_tv_page_num_active : R.drawable.bg_tv_page_num);
        t.setFocusable(true);
        t.setClickable(true);
        t.setNextFocusUpId(R.id.rv_anime_grid);
        t.setOnClickListener(v -> {
            if (page == currentPage) return;
            HapticHelper.performClick(v);
            currentPage = page;
            showLoadingState("Memuat halaman " + currentPage + "...");
            fetchData();
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dpToPx(36), dpToPx(36));
        lp.setMargins(dpToPx(2), 0, dpToPx(2), 0);
        tvPageNumbers.addView(t, lp);
        return t;
    }

    private void addTvPageEllipsis() {
        TextView t = new TextView(this);
        t.setText("…");
        t.setGravity(Gravity.CENTER);
        t.setTextColor(Palette.textMuted);
        tvPageNumbers.addView(t, new LinearLayout.LayoutParams(dpToPx(24), dpToPx(36)));
    }

    /** Info kanan header Jelajah TV, mis. "urut populer" atau nama genre. */
    private String tvBrowseContext() {
        switch (currentView) {
            case "musim": return "musim ini";
            case "airing": return "masih tayang";
            case "katalog": return !filterCatalogYear.isEmpty() ? "tahun " + filterCatalogYear.replace("<", "sebelum ")
                    : "popularity".equals(filterCatalogSort) ? "urut populer" : "difilter";
            case "genre": return currentGenre.isEmpty() ? "genre" : prettyGenre(currentGenre);
            default: return "";
        }
    }

    private static String prettyGenre(String g) {
        String t = g.replace("-", " ");
        return t.isEmpty() ? t : Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    // ------------------------------------------------------------------ HP (Figma Phone)

    /** Pasang bilah atas HP (Cari, judul per tab) dan bilah mode pilih Koleksi. */
    private void setupPhoneChrome() {
        btnHeaderSearch = findViewById(R.id.btn_header_search);
        btnSelectAll = findViewById(R.id.btn_select_all);
        layoutSelectActions = findViewById(R.id.layout_select_actions);
        btnSelectDelete = findViewById(R.id.btn_select_delete);
        View cancel = findViewById(R.id.btn_select_cancel);
        if (btnHeaderSearch != null) btnHeaderSearch.setOnClickListener(v -> {
            HapticHelper.performTick(v);
            if (layoutSearchBox == null) return;
            boolean show = layoutSearchBox.getVisibility() != View.VISIBLE;
            layoutSearchBox.setVisibility(show ? View.VISIBLE : View.GONE);
            if (show) activateSearchInput();
            else {
                hideKeyboard();
                if (etSearch != null) etSearch.clearFocus();
            }
        });
        if (cancel != null) cancel.setOnClickListener(v -> exitSelectionMode());
        if (btnSelectAll != null) btnSelectAll.setOnClickListener(v -> adapter.selectAll());
        if (btnSelectDelete != null) btnSelectDelete.setOnClickListener(v -> {
            java.util.List<JSONObject> sel = adapter.getSelectedItems();
            if (sel.isEmpty()) {
                Toast.makeText(this, "Belum ada judul yang dipilih", Toast.LENGTH_SHORT).show();
                return;
            }
            confirmRemoveCollection(sel);
        });
        if (tvAppLogo != null) tvAppLogo.setOnClickListener(v -> {
            if (adapter.isSelectionMode()) exitSelectionMode();
        });
        adapter.setOnSelectionChanged(n -> updatePhoneHeader());
        if (layoutSearchBox != null && "cari".equals(currentView)) layoutSearchBox.setVisibility(View.VISIBLE);
        // Di HP tidak ada pemanggilan awal lain (yang di onCreate hanya jalur TV), jadi tab
        // Beranda baru tampil aktif setelah ini.
        updateTabButtons();
    }

    private void enterSelectionMode(JSONObject first) {
        adapter.setSelectionMode(true, first);
        if (layoutSelectActions != null) layoutSelectActions.setVisibility(View.VISIBLE);
        if (layoutTabsSegmented != null) layoutTabsSegmented.setVisibility(View.GONE);
        updatePhoneHeader();
    }

    private void exitSelectionMode() {
        if (adapter == null || !adapter.isSelectionMode()) return;
        adapter.setSelectionMode(false, null);
        if (layoutSelectActions != null) layoutSelectActions.setVisibility(View.GONE);
        if (layoutTabsSegmented != null) layoutTabsSegmented.setVisibility(View.VISIBLE);
        updateTabButtons();
    }

    /** Bilah atas HP: logo di Beranda, judul halaman di tab lain, "N dipilih" di mode pilih. */
    private void updatePhoneHeader() {
        if (tvAppLogo == null) return;
        boolean selecting = adapter != null && adapter.isSelectionMode();
        if (selecting) {
            int n = adapter.getSelectedItems().size();
            tvAppLogo.setText(n + " dipilih");
            tvAppLogo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            tvAppLogo.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_ph_close, 0, 0, 0);
            tvAppLogo.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(Palette.text));
            tvAppLogo.setCompoundDrawablePadding(dpToPx(16));
            if (btnSelectDelete != null) {
                btnSelectDelete.setText(n > 0 ? "Hapus (" + n + ")" : "Hapus");
                btnSelectDelete.setAlpha(n > 0 ? 1f : 0.5f);
            }
        } else if ("beranda".equals(currentView)) {
            tvAppLogo.setText("KitsuneTV");
            tvAppLogo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
            tvAppLogo.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_kitsune_mark, 0, 0, 0);
            tvAppLogo.setCompoundDrawableTintList(null);
            tvAppLogo.setCompoundDrawablePadding(dpToPx(8));
        } else {
            String title = "cari".equals(currentView) ? "Cari" : getTabTitleString(getActiveTabButton());
            tvAppLogo.setText(title);
            tvAppLogo.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
            tvAppLogo.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
        }
        if (btnHeaderSearch != null) btnHeaderSearch.setVisibility(selecting ? View.GONE : View.VISIBLE);
        if (btnToggleMenu != null) btnToggleMenu.setVisibility(selecting ? View.GONE : View.VISIBLE);
        if (btnSelectAll != null) btnSelectAll.setVisibility(selecting ? View.VISIBLE : View.GONE);
    }

    /** Koleksi = kontrol segmen selebar layar; Jelajah/Jadwal = deret chip bergeser. */
    private void stylePhoneChipRow(boolean koleksi) {
        if (!(layoutScheduleDays instanceof HorizontalScrollView)) return;
        HorizontalScrollView hsv = (HorizontalScrollView) layoutScheduleDays;
        LinearLayout row = (LinearLayout) hsv.getChildAt(0);
        hsv.setFillViewport(koleksi);
        // Pindah grup (Jadwal -> Jelajah, dst.): mulai dari chip pertama, bukan posisi geser
        // dari grup sebelumnya. Di dalam grup yang sama posisi geser dibiarkan.
        String group = koleksi ? "koleksi" : "jadwal".equals(currentView) ? "jadwal" : "jelajah";
        if (!group.equals(phoneChipGroup)) {
            phoneChipGroup = group;
            if (!"jadwal".equals(group)) hsv.post(() -> hsv.scrollTo(0, 0));
        }
        if (koleksi) {
            row.setBackgroundResource(R.drawable.bg_ph_segment);
            int p = dpToPx(3);
            row.setPadding(p, p, p, p);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
            lp.leftMargin = lp.rightMargin = dpToPx(16);
            row.setLayoutParams(lp);
        } else {
            row.setBackground(null);
            row.setPadding(dpToPx(16), 0, dpToPx(16), 0);
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
            lp.leftMargin = lp.rightMargin = 0;
            row.setLayoutParams(lp);
        }
    }

    /** Chip HP: pil 32dp; aktif = isi warna teks. Koleksi: segmen 38dp, aktif = permukaan terangkat. */
    private void stylePhoneChip(TextView chip, String key, boolean active, boolean koleksi) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) chip.getLayoutParams();
        if (koleksi) {
            lp.width = 0;
            lp.weight = 1;
            lp.height = dpToPx(38);
            lp.setMarginEnd(0);
            chip.setLayoutParams(lp);
            chip.setBackgroundResource(active ? R.drawable.bg_ph_segment_active : 0);
            chip.setTextColor(active ? Palette.text : Palette.textMuted);
            chip.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            return;
        }
        lp.width = ViewGroup.LayoutParams.WRAP_CONTENT;
        lp.weight = 0;
        lp.height = dpToPx(32);
        lp.setMarginEnd(dpToPx(8));
        chip.setLayoutParams(lp);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        chip.setMinWidth(0);
        chip.setPadding(dpToPx(12), 0, dpToPx(12), 0);
        chip.setBackgroundResource(active ? R.drawable.bg_ph_chip_active : R.drawable.bg_ph_chip);
        int fg = active ? Palette.bgRoot : Palette.textSecondary;
        chip.setTextColor(fg);
        int start = "musim".equals(key) ? R.drawable.ic_ph_calendar : "katalog".equals(key) ? R.drawable.ic_ph_filter : 0;
        int end = "genre".equals(key) || "tahun".equals(key) ? R.drawable.ic_ph_chevron_down : 0;
        chip.setCompoundDrawablesRelative(phoneChipIcon(start), null, phoneChipIcon(end), null);
        chip.setCompoundDrawablePadding(dpToPx(6));
        chip.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(active ? Palette.bgRoot : Palette.textMuted));
        if ("genre".equals(key) && active && !currentGenre.isEmpty()) chip.setText(prettyGenre(currentGenre));
        if ("tahun".equals(key) && active) {
            int yi = java.util.Arrays.asList(TV_YEAR_VALS).indexOf(filterCatalogYear);
            if (yi > 0) chip.setText(TV_YEAR_LABELS[yi]);
        }
    }

    private Drawable phoneChipIcon(int res) {
        if (res == 0) return null;
        Drawable d = ContextCompat.getDrawable(this, res);
        if (d == null) return null;
        d = d.mutate();
        int s = dpToPx(16);
        d.setBounds(0, 0, s, s);
        return d;
    }

    /** Chip pil TV dengan ikon: Musim ini (kalender), Semua (filter), Genre (panah bawah). */
    private void styleTvChip(TextView chip, String key, boolean active) {
        ViewGroup.LayoutParams lp = chip.getLayoutParams();
        if (lp.height != dpToPx(34)) {
            lp.height = dpToPx(34);
            chip.setLayoutParams(lp);
        }
        chip.setPadding(dpToPx(14), 0, dpToPx(14), 0);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        chip.setBackgroundResource(active ? R.drawable.bg_tv_chip_active : R.drawable.bg_tv_chip);
        chip.setTextColor(active ? Palette.text : Palette.textSecondary);
        int start = "musim".equals(key) ? R.drawable.ic_calendar : "katalog".equals(key) ? R.drawable.ic_filter : 0;
        int end = "genre".equals(key) || "tahun".equals(key) ? R.drawable.ic_chevron_down : 0;
        chip.setCompoundDrawablesRelativeWithIntrinsicBounds(start, 0, end, 0);
        chip.setCompoundDrawablePadding(dpToPx(6));
        chip.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(active ? Palette.text : Palette.textMuted));
        if ("genre".equals(key) && active && !currentGenre.isEmpty()) chip.setText("Genre: " + prettyGenre(currentGenre));
        if ("tahun".equals(key) && active) {
            int yi = java.util.Arrays.asList(TV_YEAR_VALS).indexOf(filterCatalogYear);
            if (yi > 0) chip.setText("Tahun: " + TV_YEAR_LABELS[yi]);
        }
    }

    private String[] jelajahKeys() {
        return TvFocusHelper.isTv(this) || phoneKit ? TV_JELAJAH_KEYS : JELAJAH_KEYS;
    }

    private String[] koleksiKeys() {
        return phoneKit ? PHONE_KOLEKSI_KEYS : KOLEKSI_KEYS;
    }

    /** TV: pilih tahun lalu tampilkan katalog dengan filter tahun itu (filter katalog lain direset). */
    private void showTvYearPicker() {
        int checked = Math.max(0, java.util.Arrays.asList(TV_YEAR_VALS).indexOf(
                "katalog".equals(currentView) ? filterCatalogYear : ""));
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dpToPx(12), dpToPx(12), dpToPx(12), dpToPx(12));
        TextView title = new TextView(this);
        title.setText("Tahun");
        title.setTextColor(Palette.text);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        title.setPadding(dpToPx(12), dpToPx(4), dpToPx(12), dpToPx(10));
        list.addView(title);
        TextView sel = null;
        for (int k = 0; k < TV_YEAR_LABELS.length; k++) {
            final int which = k;
            TextView row = new TextView(this);
            row.setText(TV_YEAR_LABELS[k]);
            row.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            row.setTextColor(k == checked ? Palette.accent : Palette.text);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dpToPx(14), 0, dpToPx(14), 0);
            row.setBackgroundResource(R.drawable.bg_tv_sidebar_item);
            row.setSelected(k == checked);
            row.setFocusable(true);
            row.setClickable(true);
            row.setOnClickListener(v -> {
                dialog.dismiss();
                resetCatalogFilterState();
                filterCatalogYear = TV_YEAR_VALS[which];
                resetFiltersToTab("katalog");
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(36));
            lp.topMargin = dpToPx(2);
            list.addView(row, lp);
            if (k == checked) sel = row;
        }
        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        scroll.setBackgroundResource(R.drawable.bg_dialog_card);
        scroll.addView(list);
        dialog.setContentView(scroll);
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            dialog.getWindow().setLayout(dpToPx(260), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dialog.show();
        if (sel != null) sel.requestFocus();
    }

    private boolean isKoleksiView() {
        return "riwayat".equals(currentView) || "favorit".equals(currentView);
    }

    private void onSubTabChipClick(int idx) {
        String[] keys = isKoleksiView() ? koleksiKeys() : jelajahKeys();
        if (idx >= keys.length) return;
        String key = keys[idx];
        if ("tahun".equals(key)) {
            showTvYearPicker();
        } else if ("genre".equals(key)) {
            showGenreSelectorDialog();
        } else if ("katalog".equals(key) && "katalog".equals(currentView)) {
            showCatalogFilterDialog();
        } else {
            resetFiltersToTab(key);
        }
    }

    /** Tampilkan chip grup aktif (dan sembunyikan chip hari bila bukan Jadwal). @return true bila ada chip grup tampil. */
    private boolean updateSubTabChips() {
        boolean isJadwal = "jadwal".equals(currentView);
        for (TextView d : new TextView[]{btnDaySenin, btnDaySelasa, btnDayRabu, btnDayKamis, btnDayJumat, btnDaySabtu, btnDayMinggu}) {
            if (d != null) d.setVisibility(isJadwal ? View.VISIBLE : View.GONE);
        }
        if (subTabChips == null) return false;
        boolean koleksi = isKoleksiView();
        boolean jelajah = java.util.Arrays.asList(JELAJAH_KEYS).contains(currentView);
        String[] keys = koleksi ? koleksiKeys() : jelajahKeys();
        String[] labels = koleksi ? (phoneKit ? PHONE_KOLEKSI_LABELS : KOLEKSI_LABELS)
                : phoneKit ? PHONE_JELAJAH_LABELS : TvFocusHelper.isTv(this) ? TV_JELAJAH_LABELS : JELAJAH_LABELS;
        if (phoneKit) stylePhoneChipRow(koleksi);
        TextView groupTab = koleksi ? btnTabRiwayat : btnTabMusim;
        for (int i = 0; i < subTabChips.length; i++) {
            TextView chip = subTabChips[i];
            boolean show = (koleksi || jelajah) && i < keys.length;
            chip.setVisibility(show ? View.VISIBLE : View.GONE);
            if (!show) continue;
            boolean active = keys[i].equals(currentView);
            if ((tvBrowseChrome || phoneKit) && "katalog".equals(currentView) && ("tahun".equals(keys[i]) || "katalog".equals(keys[i]))) {
                active = "tahun".equals(keys[i]) != filterCatalogYear.isEmpty();
            }
            chip.setText(labels[i]);
            chip.setBackgroundResource(active ? R.drawable.bg_tab_active : R.drawable.bg_header_button);
            chip.setTextColor(active ? Palette.text : Palette.textMuted);
            if (tvBrowseChrome) styleTvChip(chip, keys[i], active);
            if (phoneKit) stylePhoneChip(chip, keys[i], active, koleksi);
            if (groupTab != null) {
                chip.setNextFocusUpId(groupTab.getId());
                if (i == 0) chip.setNextFocusLeftId(tvTopMenu ? chip.getId() : groupTab.getId());
            }
            if (i == keys.length - 1) chip.setNextFocusRightId(chip.getId());
        }
        if (tvTopMenu) {
            // Bawah dari tab grup: ke chip pertama, bukan chip terdekat secara posisi.
            if (btnTabMusim != null) btnTabMusim.setNextFocusDownId(jelajah ? subTabChips[0].getId() : View.NO_ID);
            if (btnTabRiwayat != null) btnTabRiwayat.setNextFocusDownId(koleksi ? subTabChips[0].getId() : View.NO_ID);
        } else if (TvFocusHelper.isTv(this) && layoutTabsContainer != null
                && layoutTabsContainer.getOrientation() == LinearLayout.VERTICAL) {
            if (btnTabMusim != null) btnTabMusim.setNextFocusRightId(jelajah ? subTabChips[0].getId() : R.id.rv_anime_grid);
            if (btnTabRiwayat != null) btnTabRiwayat.setNextFocusRightId(koleksi ? subTabChips[0].getId() : R.id.rv_anime_grid);
        }
        return koleksi || jelajah;
    }

    /** Daftar tab sidebar, diawali tab Beranda bila ada (flavor TV). */
    private TextView[] tabsWithBeranda(TextView... tabs) {
        if (btnTabBeranda == null) return tabs;
        TextView[] all = new TextView[tabs.length + 1];
        all[0] = btnTabBeranda;
        System.arraycopy(tabs, 0, all, 1, tabs.length);
        return all;
    }

    private TextView getActiveTabButton() {
        if ("beranda".equals(currentView) && btnTabBeranda != null) return btnTabBeranda;
        if ("jadwal".equals(currentView)) return btnTabJadwal;
        if ("riwayat".equals(currentView) || "favorit".equals(currentView)) return btnTabRiwayat;
        return btnTabMusim;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        // Tombol status backend -> Menu. Harus sebelum tvHome, yang membawa semua tombol kanan
        // dari sidebar ke baris anime.
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getKeyCode() == KeyEvent.KEYCODE_DPAD_RIGHT
                && btnStatusPower != null && getCurrentFocus() == btnStatusPower
                && btnToggleMenu != null && btnToggleMenu.isShown()) {
            btnToggleMenu.requestFocus();
            return true;
        }
        if (tvHome != null && "beranda".equals(currentView)) {
            View f = getCurrentFocus();
            boolean inSidebar = f != null && layoutTvSidebar != null && isViewDescendantOf(f, layoutTvSidebar);
            if (tvHome.handleKey(event, f, inSidebar)) return true;
        }
        if (tvTopMenu && event.getAction() == KeyEvent.ACTION_DOWN && TvFocusHelper.isTv(this)) {
            View f = getCurrentFocus();
            boolean inBar = f != null && isViewDescendantOf(f, layoutTvSidebar);
            int kc = event.getKeyCode();
            if (f != null && !inBar && kc == KeyEvent.KEYCODE_DPAD_UP) {
                // Atas dari konten: bila tujuan berikutnya ada di menu atas, ke tab yang aktif.
                View next = FocusFinder.getInstance().findNextFocus((ViewGroup) getWindow().getDecorView(), f, View.FOCUS_UP);
                if (next == null || isViewDescendantOf(next, layoutTvSidebar)) {
                    TextView activeTab = getActiveTabButton();
                    if (activeTab != null) activeTab.requestFocus();
                    return true;
                }
            } else if (f != null && !inBar && kc == KeyEvent.KEYCODE_DPAD_LEFT) {
                // Tepi kiri konten: tidak ada sidebar lagi, fokus tetap di tempat. Di grid dan
                // pagination, cari hanya di dalamnya agar tidak meloncat ke chip di atas.
                ViewGroup scope = rvGrid != null && isViewDescendantOf(f, rvGrid) ? rvGrid
                        : layoutPagination instanceof ViewGroup && isViewDescendantOf(f, layoutPagination)
                        ? (ViewGroup) layoutPagination : (ViewGroup) getWindow().getDecorView();
                View next = FocusFinder.getInstance().findNextFocus(scope, f, View.FOCUS_LEFT);
                if (next == null || isViewDescendantOf(next, layoutTvSidebar)) return true;
            }
        }
        // D-pad ditahan (auto-repeat) di grid TV: buang event repeat selama grid masih
        // bergulir. Tanpa ini, repeat berikutnya tiba sebelum baris baru ter-layout,
        // focusSearch gagal, dan fokus meloncat ke tombol halaman/tab.
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() > 0
                && rvGrid != null && rvGrid.getScrollState() != RecyclerView.SCROLL_STATE_IDLE
                && TvFocusHelper.isTv(this)) {
            int kc = event.getKeyCode();
            if (kc == KeyEvent.KEYCODE_DPAD_UP || kc == KeyEvent.KEYCODE_DPAD_DOWN
                    || kc == KeyEvent.KEYCODE_DPAD_LEFT || kc == KeyEvent.KEYCODE_DPAD_RIGHT) {
                View f = getCurrentFocus();
                if (f != null && isViewDescendantOf(f, rvGrid)) {
                    return true;
                }
            }
        }
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int keyCode = event.getKeyCode();
            if (keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_SETTINGS) {
                showCommandHelpDialog();
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_SEARCH) {
                activateSearchInput();
                return true;
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && TvFocusHelper.isTv(this)) {
                View focused = getCurrentFocus();
                if (focused != null) {
                    if (rvGrid != null && isViewDescendantOf(focused, rvGrid)) {
                        View foundLeft = FocusFinder.getInstance().findNextFocus(rvGrid, focused, View.FOCUS_LEFT);
                        if (foundLeft == null) {
                            TextView activeTab = getActiveTabButton();
                            if (activeTab != null) {
                                activeTab.requestFocus();
                                return true;
                            }
                        }
                    } else if (tvPageNumbers != null && isViewDescendantOf(focused, layoutPagination)) {
                        View f = FocusFinder.getInstance().findNextFocus((ViewGroup) layoutPagination, focused, View.FOCUS_LEFT);
                        View target = f != null ? f : getActiveTabButton();
                        if (target != null) {
                            target.requestFocus();
                            return true;
                        }
                    } else if (focused == btnNextPage) {
                        if (btnPrevPage != null && btnPrevPage.isEnabled() && btnPrevPage.isFocusable()) {
                            btnPrevPage.requestFocus();
                            return true;
                        } else {
                            TextView activeTab = getActiveTabButton();
                            if (activeTab != null) {
                                activeTab.requestFocus();
                                return true;
                            }
                        }
                    } else if (focused == btnPrevPage || isViewDescendantOf(focused, layoutPagination)) {
                        TextView activeTab = getActiveTabButton();
                        if (activeTab != null) {
                            activeTab.requestFocus();
                            return true;
                        }
                    }
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && TvFocusHelper.isTv(this)) {
                View focused = getCurrentFocus();
                if (focused != null) {
                    if (tvPageNumbers != null && isViewDescendantOf(focused, layoutPagination)) {
                        View f = FocusFinder.getInstance().findNextFocus((ViewGroup) layoutPagination, focused, View.FOCUS_RIGHT);
                        if (f != null) f.requestFocus();
                        return true;
                    } else if (focused == btnPrevPage) {
                        if (btnNextPage != null && btnNextPage.isEnabled() && btnNextPage.isFocusable()) {
                            btnNextPage.requestFocus();
                            return true;
                        }
                    } else if (rvGrid != null && isViewDescendantOf(focused, rvGrid)) {
                        View foundRight = FocusFinder.getInstance().findNextFocus(rvGrid, focused, View.FOCUS_RIGHT);
                        if (foundRight == null) {
                            View itemRoot = rvGrid.findContainingItemView(focused);
                            int pos = (itemRoot != null) ? rvGrid.getChildAdapterPosition(itemRoot) : -1;
                            if (pos >= 0 && adapter != null && pos == adapter.getItemCount() - 1) {
                                if (layoutPagination != null && layoutPagination.getVisibility() == View.VISIBLE) {
                                    if (btnNextPage != null && btnNextPage.isEnabled() && btnNextPage.isFocusable()) {
                                        btnNextPage.requestFocus();
                                        return true;
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && TvFocusHelper.isTv(this)) {
                View focused = getCurrentFocus();
                if (focused != null && rvGrid != null && isViewDescendantOf(focused, rvGrid)) {
                    View foundDown = FocusFinder.getInstance().findNextFocus(rvGrid, focused, View.FOCUS_DOWN);
                    if (foundDown == null) {
                        if (layoutPagination != null && layoutPagination.getVisibility() == View.VISIBLE) {
                            View itemRoot = rvGrid.findContainingItemView(focused);
                            int pos = (itemRoot != null) ? rvGrid.getChildAdapterPosition(itemRoot) : -1;
                            int spanIndex = 0;
                            int spanCount = 1;
                            if (rvGrid.getLayoutManager() instanceof GridLayoutManager) {
                                GridLayoutManager glm = (GridLayoutManager) rvGrid.getLayoutManager();
                                spanCount = glm.getSpanCount();
                                if (pos >= 0) {
                                    spanIndex = glm.getSpanSizeLookup().getSpanIndex(pos, spanCount);
                                }
                            }
                            boolean nextEnabled = (btnNextPage != null && btnNextPage.isEnabled() && btnNextPage.isFocusable());
                            boolean prevEnabled = (btnPrevPage != null && btnPrevPage.isEnabled() && btnPrevPage.isFocusable());

                            View target = null;
                            if (tvActivePageView != null && tvActivePageView.isAttachedToWindow()) {
                                target = tvActivePageView;
                            } else if (spanIndex < spanCount / 2) {
                                if (prevEnabled) {
                                    target = btnPrevPage;
                                } else if (nextEnabled) {
                                    target = btnNextPage;
                                }
                            } else {
                                if (nextEnabled) {
                                    target = btnNextPage;
                                } else if (prevEnabled) {
                                    target = btnPrevPage;
                                }
                            }

                            if (target != null) {
                                target.requestFocus();
                                return true;
                            }
                        }
                    }
                }
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP && TvFocusHelper.isTv(this)) {
                View focused = getCurrentFocus();
                if (focused != null && (focused == btnNextPage || focused == btnPrevPage || isViewDescendantOf(focused, layoutPagination))) {
                    if (rvGrid != null && rvGrid.getVisibility() == View.VISIBLE && rvGrid.getLayoutManager() instanceof GridLayoutManager) {
                        GridLayoutManager glm = (GridLayoutManager) rvGrid.getLayoutManager();
                        int lastPos = glm.findLastVisibleItemPosition();
                        if (lastPos != RecyclerView.NO_POSITION && adapter != null && lastPos < adapter.getItemCount()) {
                            int targetPos = lastPos;
                            if (focused == btnPrevPage) {
                                int spanCount = glm.getSpanCount();
                                int spanIndex = glm.getSpanSizeLookup().getSpanIndex(lastPos, spanCount);
                                targetPos = Math.max(0, lastPos - spanIndex);
                            }
                            RecyclerView.ViewHolder vh = rvGrid.findViewHolderForAdapterPosition(targetPos);
                            if (vh != null && vh.itemView != null) {
                                vh.itemView.requestFocus();
                                return true;
                            } else {
                                rvGrid.scrollToPosition(targetPos);
                                final int fTarget = targetPos;
                                rvGrid.post(() -> {
                                    RecyclerView.ViewHolder delayedVh = rvGrid.findViewHolderForAdapterPosition(fTarget);
                                    if (delayedVh != null && delayedVh.itemView != null) {
                                        delayedVh.itemView.requestFocus();
                                    }
                                });
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    public void onBackPressed() {
        if (phoneKit && adapter != null && adapter.isSelectionMode()) {
            exitSelectionMode();
            return;
        }
        if (phoneKit && layoutSearchBox != null && layoutSearchBox.getVisibility() == View.VISIBLE
                && !"cari".equals(currentView)) {
            if (etSearch != null) etSearch.clearFocus();
            hideKeyboard();
            layoutSearchBox.setVisibility(View.GONE);
            return;
        }
        if (etSearch != null && etSearch.hasFocus()) {
            etSearch.clearFocus();
            hideKeyboard();
            if (TvFocusHelper.isTv(this)) {
                etSearch.setFocusable(false);
                etSearch.setFocusableInTouchMode(false);
                if (layoutSearchBox != null) layoutSearchBox.requestFocus();
            }
            return;
        }
        String homeView = tvHome != null ? "beranda" : "musim";
        if (!homeView.equals(currentView)) {
            resetFiltersToTab(homeView);
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastBackPressTime < 2000L) {
            super.onBackPressed();
        } else {
            lastBackPressTime = now;
            Toast.makeText(this, "Tekan sekali lagi untuk keluar dari KitsuneTV", Toast.LENGTH_SHORT).show();
        }
    }


    private void hideCommandBanner(boolean animated) {
        if (layoutCommandBanner == null || layoutCommandBanner.getVisibility() != View.VISIBLE) return;
        bannerHandler.removeCallbacks(hideBannerRunnable);
        if (animated) {
            layoutCommandBanner.animate()
                    .alpha(0f)
                    .setDuration(220)
                    .withEndAction(() -> {
                        layoutCommandBanner.setVisibility(View.GONE);
                        layoutCommandBanner.setAlpha(1.0f);
                    })
                    .start();
        } else {
            layoutCommandBanner.animate().cancel();
            layoutCommandBanner.setVisibility(View.GONE);
            layoutCommandBanner.setAlpha(1.0f);
        }
    }

    private void showCommandOutput(String message, boolean isError) {
        if (layoutCommandBanner == null || tvCommandOutput == null) return;
        layoutCommandBanner.animate().cancel();
        layoutCommandBanner.setAlpha(1.0f);
        tvCommandOutput.setText(message);
        tvCommandOutput.setTextColor(isError ? Palette.danger : Palette.accent);
        layoutCommandBanner.setVisibility(View.VISIBLE);

        bannerHandler.removeCallbacks(hideBannerRunnable);

        // Durasi baca ergonomis berdasarkan panjang teks & kategori pesan
        int len = message != null ? message.length() : 0;
        long delayMs;
        if (isError) {
            delayMs = 4500; // Error / peringatan butuh waktu baca lebih panjang
        } else if (len <= 35) {
            delayMs = 2200; // Pergantian tab / status ringkas
        } else if (len <= 65) {
            delayMs = 3200; // Notifikasi sedang
        } else {
            delayMs = 4500; // Teks panjang
        }

        bannerHandler.postDelayed(hideBannerRunnable, delayMs);
    }

    private boolean isCatalogFilterActive() {
        return !"popularity".equals(filterCatalogSort) ||
                !filterCatalogYear.isEmpty() ||
                !filterCatalogSeason.isEmpty() ||
                !filterCatalogMonth.isEmpty() ||
                !filterCatalogType.isEmpty() ||
                !filterCatalogStatus.isEmpty();
    }

    private String getCatalogFilterSummary() {
        List<String> parts = new ArrayList<>();
        if ("score".equals(filterCatalogSort)) parts.add("SKOR TERTINGGI");
        else if ("latest".equals(filterCatalogSort)) parts.add("TERBARU");
        else if ("trending".equals(filterCatalogSort)) parts.add("TRENDING");
        else if ("az".equals(filterCatalogSort)) parts.add("A-Z");
        else if ("most_favorite".equals(filterCatalogSort)) parts.add("FAVORIT");

        if (!filterCatalogYear.isEmpty()) parts.add(filterCatalogYear.toUpperCase());
        if (!filterCatalogSeason.isEmpty()) {
            if ("spring".equals(filterCatalogSeason)) parts.add("SEMI (SPRING)");
            else if ("summer".equals(filterCatalogSeason)) parts.add("PANAS (SUMMER)");
            else if ("fall".equals(filterCatalogSeason)) parts.add("GUGUR (FALL)");
            else if ("winter".equals(filterCatalogSeason)) parts.add("DINGIN (WINTER)");
            else parts.add(filterCatalogSeason.toUpperCase());
        }
        if (!filterCatalogMonth.isEmpty()) {
            String[] mNames = {"", "JAN", "FEB", "MAR", "APR", "MEI", "JUN", "JUL", "AGU", "SEP", "OKT", "NOV", "DES"};
            try {
                int mi = Integer.parseInt(filterCatalogMonth);
                if (mi >= 1 && mi <= 12) parts.add(mNames[mi]);
                else parts.add("BLN " + filterCatalogMonth);
            } catch (Exception e) {
                parts.add("BLN " + filterCatalogMonth);
            }
        }
        if (!filterCatalogType.isEmpty()) parts.add(filterCatalogType.toUpperCase());
        if (!filterCatalogStatus.isEmpty()) {
            parts.add("releasing".equals(filterCatalogStatus) ? "AIRING" : "TAMAT");
        }
        if (parts.isEmpty()) return "KATALOG TERFILTER";
        StringBuilder sb = new StringBuilder("KATALOG: ");
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) sb.append(" · ");
            sb.append(parts.get(i));
        }
        return sb.toString();
    }

    private void resetCatalogFilterState() {
        filterCatalogSort = "popularity";
        filterCatalogYear = "";
        filterCatalogSeason = "";
        filterCatalogMonth = "";
        filterCatalogType = "";
        filterCatalogStatus = "";
        currentPage = 1;
    }

    private void updateActiveFilterBar() {
        if (btnFilterCatalog != null) {
            btnFilterCatalog.setVisibility("katalog".equals(currentView) && !phoneKit ? View.VISIBLE : View.GONE);
        }
        if (layoutActiveFilter == null || tvActiveFilterLabel == null) return;
        if (phoneKit) {
            // HP: genre, tahun dan koleksi sudah tampil di chip/segmen; bilah hanya untuk cari & filter katalog.
            boolean cari = "cari".equals(currentView);
            boolean kat = "katalog".equals(currentView) && isCatalogFilterActive();
            layoutActiveFilter.setVisibility(cari || kat ? View.VISIBLE : View.GONE);
            if (cari) tvActiveFilterLabel.setText("Hasil cari \u201C" + currentSearchQuery + "\u201D");
            else if (kat) tvActiveFilterLabel.setText(getCatalogFilterSummary());
            if (btnClearHistoryAll != null) btnClearHistoryAll.setVisibility(View.GONE);
            return;
        }

        if ("katalog".equals(currentView) && isCatalogFilterActive()) {
            layoutActiveFilter.setVisibility(View.VISIBLE);
            tvActiveFilterLabel.setText(getCatalogFilterSummary());
            if (btnClearHistoryAll != null) btnClearHistoryAll.setVisibility(View.GONE);
        } else if ("genre".equals(currentView)) {
            layoutActiveFilter.setVisibility(View.VISIBLE);
            tvActiveFilterLabel.setText("GENRE: " + currentGenre.toUpperCase().replace("-", " "));
            if (btnClearHistoryAll != null) btnClearHistoryAll.setVisibility(View.GONE);
        } else if ("season_filter".equals(currentView)) {
            layoutActiveFilter.setVisibility(View.VISIBLE);
            tvActiveFilterLabel.setText("MUSIM: " + currentSeasonName.toUpperCase() + " " + currentSeasonYear);
            if (btnClearHistoryAll != null) btnClearHistoryAll.setVisibility(View.GONE);
        } else if ("cari".equals(currentView)) {
            layoutActiveFilter.setVisibility(View.VISIBLE);
            tvActiveFilterLabel.setText("CARI: \"" + currentSearchQuery + "\"");
            if (btnClearHistoryAll != null) btnClearHistoryAll.setVisibility(View.GONE);
        } else if ("riwayat".equals(currentView)) {
            layoutActiveFilter.setVisibility(View.VISIBLE);
            tvActiveFilterLabel.setText("RIWAYAT TONTONAN");
            if (btnClearHistoryAll != null) btnClearHistoryAll.setVisibility(View.VISIBLE);
        } else if ("favorit".equals(currentView)) {
            layoutActiveFilter.setVisibility(View.VISIBLE);
            tvActiveFilterLabel.setText("ANIME FAVORIT");
            if (btnClearHistoryAll != null) btnClearHistoryAll.setVisibility(View.GONE);
        } else {
            layoutActiveFilter.setVisibility(View.GONE);
            if (btnClearHistoryAll != null) btnClearHistoryAll.setVisibility(View.GONE);
        }
    }

    private void resetFiltersToTab(String targetTab) {
        if (phoneKit) {
            exitSelectionMode();
            if (layoutSearchBox != null && !"cari".equals(targetTab)) {
                layoutSearchBox.setVisibility(View.GONE);
                hideKeyboard();
            }
        }
        currentGenre = "";
        currentSeasonName = "";
        currentSeasonYear = 0;
        currentSearchQuery = "";
        etSearch.setText("");
        if (!"katalog".equals(targetTab)) {
            resetCatalogFilterState();
        }
        switchView(targetTab);
        updateActiveFilterBar();
        // TV: chip aktif sudah menunjukkan tampilan; banner terminal lama tidak dipakai di desain KitsuneTV.
        if (!TvFocusHelper.isTv(this)) showCommandOutput("> tatap$ Tampilan diatur ke: " + targetTab.toUpperCase(), false);
    }

    private void executeCommand(String commandLine) {
        if (commandLine.isEmpty()) return;
        String[] parts = commandLine.split("\\s+");
        String cmd = parts[0].toLowerCase();
        String args = commandLine.length() > cmd.length() ? commandLine.substring(cmd.length()).trim() : "";

        switch (cmd) {
            case "help":
            case "bantuan":
            case "?":
                showCommandOutput("> tatap$ :help [Membuka Terminal Bantuan]", false);
                showCommandHelpDialog();
                break;

            case "musim":
                resetFiltersToTab("musim");
                break;

            case "season":
                if (!args.isEmpty()) {
                    handleSeasonFilterCommand(parts);
                } else {
                    showCommandOutput("> tatap$ Gunakan format: :season <winter|spring|summer|fall> <tahun>", true);
                    Toast.makeText(this, "Format: :season <winter|spring|summer|fall> <tahun> (Contoh: :season fall 2024)", Toast.LENGTH_LONG).show();
                }
                break;

            case "airing":
            case "terbaru":
                resetFiltersToTab("airing");
                break;

            case "katalog":
            case "catalog":
                resetFiltersToTab("katalog");
                break;

            case "jadwal":
            case "schedule":
                if (!args.isEmpty()) {
                    String d = parseScheduleDayArg(args);
                    if (d != null) currentScheduleDay = d;
                } else {
                    currentScheduleDay = "today";
                }
                resetFiltersToTab("jadwal");
                break;

            case "genre":
                if (args.isEmpty() || args.equalsIgnoreCase("list") || args.equalsIgnoreCase("--list")) {
                    showGenreSelectorDialog();
                } else {
                    setGenreFilter(args);
                }
                break;

            case "filter":
                showCommandOutput("> tatap$ :filter [Membuka Filter Katalog]", false);
                showCatalogFilterDialog();
                break;

            case "cari":
            case "search":
                if (!args.isEmpty()) {
                    if (isSafeModeEnabled() && isVulgarKeyword(args)) {
                        showCommandOutput("> tatap$ :cari [Dibatasi: Mode Aman aktif. Matikan dengan :safemode off]", true);
                        Toast.makeText(this, "Pencarian dibatasi dalam Mode Aman (:safemode off)", Toast.LENGTH_SHORT).show();
                        break;
                    }
                    currentView = "cari";
                    currentSearchQuery = args;
                    currentPage = 1;
                    totalPages = 1;
                    hasNextPage = false;
                    hasPagingInfo = false;
                    updateTabButtons();
                    updateActiveFilterBar();
                    showCommandOutput("> tatap$ :cari \"" + args + "\" [Mencari...]", false);
                    fetchData();
                } else {
                    showCommandOutput("> tatap$ :cari [Gagal: Butuh kata kunci judul]", true);
                    Toast.makeText(this, "Gunakan: :cari <judul>", Toast.LENGTH_SHORT).show();
                }
                break;

            case "page":
            case "hal":
                try {
                    int p = Integer.parseInt(args);
                    if (p >= 1) {
                        currentPage = p;
                        showCommandOutput("> tatap$ :page " + p + " [Lompat ke Halaman " + p + "]", false);
                        fetchData();
                    }
                } catch (Exception e) {
                    showCommandOutput("> tatap$ :page [Gagal: Masukkan nomor halaman yang valid]", true);
                }
                break;

            case "source":
            case "switch":
                switchDefaultSource(args);
                break;

            case "ping":
            case "status":
                checkBackendStatus();
                break;

            case "clear":
            case "reset":
                resetFiltersToTab("musim");
                break;

            case "ai":
            case "aitranslate":
                showAiSettingsDialog();
                break;

            case "apikey":
            case "ollama":
            case "groq":
            case "gemini":
            case "openai":
            case "model":
            case "apiurl":
            case "prompt":
            case "fansub":
                cmdTranslateSetting(cmd, args);
                break;

            case "riwayat":
            case "history":
            case "lanjutan":
                if (args.equalsIgnoreCase("clear") || args.equalsIgnoreCase("hapus") || args.equalsIgnoreCase("reset")) {
                    clearWatchHistory();
                } else {
                    resetFiltersToTab("riwayat");
                }
                break;

            case "favorit":
            case "bookmark":
            case "bookmarks":
                resetFiltersToTab("favorit");
                showCommandOutput("> tatap$ :favorit [Menampilkan Anime Favorit]", false);
                break;

            case "logs":
            case "translog":
                showTranslateLogsDialog();
                break;

            case "update":
            case "upgrade":
                checkForUpdates(true);
                break;

            case "haptic":
            case "getar":
                handleHapticCommand(args);
                break;

            case "safemode":
            case "safe":
            case "aman":
                handleSafeModeCommand(args);
                break;

            default:
                showCommandOutput("> tatap$ Perintah tidak dikenal: :" + cmd + " (Ketik :help)", true);
                break;
        }
    }

    private void handleHapticCommand(String args) {
        SharedPreferences sp = getSharedPreferences("tatap_player_prefs", MODE_PRIVATE);
        String trimmed = (args != null) ? args.trim().toLowerCase() : "";

        if (trimmed.startsWith("scene") || trimmed.startsWith("adegan")) {
            String sceneSub = trimmed.replaceFirst("^(scene|adegan)\\s*", "");
            boolean currentScene = sp.getBoolean("pref_scene_haptic", false);
            boolean targetScene;
            if ("on".equals(sceneSub) || "aktif".equals(sceneSub) || "1".equals(sceneSub)) {
                targetScene = true;
            } else if ("off".equals(sceneSub) || "mati".equals(sceneSub) || "0".equals(sceneSub)) {
                targetScene = false;
            } else {
                targetScene = !currentScene;
            }
            sp.edit().putBoolean("pref_scene_haptic", targetScene).apply();
            if (targetScene && btnToggleMenu != null) {
                HapticHelper.performHeavyClick(btnToggleMenu);
            }
            String stScene = targetScene ? "AKTIF" : "MATI";
            showCommandOutput("> tatap$ :haptic scene " + (targetScene ? "on" : "off") + " [Getaran Adegan Audio: " + stScene + "]", false);
            Toast.makeText(this, "Getaran Adegan Audio: " + (targetScene ? "Aktif" : "Mati"), Toast.LENGTH_SHORT).show();
            return;
        }

        if ("status".equals(trimmed)) {
            boolean uiHaptic = sp.getBoolean("pref_general_haptic", sp.getBoolean("pref_haptic", true));
            boolean sceneHaptic = sp.getBoolean("pref_scene_haptic", false);
            showCommandOutput("> tatap$ [STATUS HAPTIK] UI: " + (uiHaptic ? "AKTIF" : "MATI") + " | Adegan Audio: " + (sceneHaptic ? "AKTIF" : "MATI"), false);
            return;
        }

        boolean current = sp.getBoolean("pref_general_haptic", sp.getBoolean("pref_haptic", true));
        boolean target;
        if ("on".equalsIgnoreCase(trimmed) || "aktif".equalsIgnoreCase(trimmed) || "1".equals(trimmed)) {
            target = true;
        } else if ("off".equalsIgnoreCase(trimmed) || "mati".equalsIgnoreCase(trimmed) || "0".equals(trimmed)) {
            target = false;
        } else {
            target = !current;
        }
        sp.edit().putBoolean("pref_general_haptic", target).putBoolean("pref_haptic", target).apply();
        if (target && btnToggleMenu != null) {
            HapticHelper.performHeavyClick(btnToggleMenu);
        }
        String statusStr = target ? "AKTIF" : "MATI";
        showCommandOutput("> tatap$ :haptic " + (target ? "on" : "off") + " [Getaran Sentuh UI: " + statusStr + "]", false);
        Toast.makeText(this, "Getaran Sentuh UI: " + (target ? "Aktif" : "Mati"), Toast.LENGTH_SHORT).show();
    }

    public boolean isSafeModeEnabled() {
        SharedPreferences sp = getSharedPreferences("tatap_player_prefs", MODE_PRIVATE);
        return sp.getBoolean("pref_safemode", true);
    }

    public boolean isVulgarKeyword(String text) {
        if (text == null) return false;
        String t = text.toLowerCase().trim();
        String[] vulgar = new String[]{"ecchi", "erotica", "hentai", "magical-sex-shift", "oppai"};
        for (String v : vulgar) {
            if (t.contains(v)) return true;
        }
        return false;
    }

    public boolean isAdultAnime(JSONObject anime) {
        if (anime == null) return false;
        if (anime.optBoolean("is_adult", false) || anime.optBoolean("isAdult", false) || anime.optBoolean("nsfw", false)) {
            return true;
        }
        String rating = anime.optString("rating", "").toLowerCase();
        if (rating.contains("rx") || rating.contains("18+")) {
            return true;
        }
        String title = anime.optString("title", "").toLowerCase();
        String slug = anime.optString("slug", anime.optString("id", "")).toLowerCase();
        JSONArray genresArr = anime.optJSONArray("genres");
        List<String> genres = new ArrayList<>();
        if (genresArr != null) {
            for (int i = 0; i < genresArr.length(); i++) {
                genres.add(genresArr.optString(i, "").toLowerCase());
            }
        }
        String genresStr = anime.optString("genre", anime.optString("genres", "")).toLowerCase();

        String[] blockedTags = new String[]{"ecchi", "erotica", "hentai", "magical-sex-shift"};
        for (String tag : blockedTags) {
            if (title.contains(tag) || slug.contains(tag) || genresStr.contains(tag)) {
                return true;
            }
            for (String g : genres) {
                if (g.contains(tag)) return true;
            }
        }
        return false;
    }

    private void handleSafeModeCommand(String args) {
        SharedPreferences sp = getSharedPreferences("tatap_player_prefs", MODE_PRIVATE);
        String trimmed = (args != null) ? args.trim().toLowerCase() : "";
        boolean current = sp.getBoolean("pref_safemode", true);
        boolean target;
        if ("on".equalsIgnoreCase(trimmed) || "aktif".equalsIgnoreCase(trimmed) || "1".equals(trimmed)) {
            target = true;
        } else if ("off".equalsIgnoreCase(trimmed) || "mati".equalsIgnoreCase(trimmed) || "0".equals(trimmed)) {
            target = false;
        } else {
            target = !current;
        }
        sp.edit().putBoolean("pref_safemode", target).apply();
        if (target && btnToggleMenu != null) {
            HapticHelper.performHeavyClick(btnToggleMenu);
        }
        tabDataCache.clear();
        syncBackendSafeMode(target);
        String statusStr = target ? "AKTIF" : "MATI";
        showCommandOutput("> tatap$ :safemode " + (target ? "on" : "off") + " [Mode Aman: " + statusStr + (target ? " - Konten vulgar/ecchi disembunyikan" : " - Konten ecchi/dewasa diizinkan") + "]", false);
        Toast.makeText(this, "Mode Aman: " + (target ? "Aktif" : "Mati"), Toast.LENGTH_SHORT).show();
        fetchData();
    }

    private void syncBackendSafeMode(boolean enabled) {
        new Thread(() -> {
            try {
                URL url = new URL("http://127.0.0.1:8767/api/settings");
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.setConnectTimeout(4000);
                JSONObject body = new JSONObject();
                body.put("safe_mode", enabled ? "1" : "0");
                byte[] out = body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                conn.getOutputStream().write(out);
                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {}
        }).start();
    }

    private void handleSeasonFilterCommand(String[] parts) {
        // Format: :season <winter|spring|summer|fall> [tahun]
        if (parts.length >= 2) {
            String sName = parts[1].toLowerCase();
            if (!sName.matches("^(winter|spring|summer|fall)$")) {
                showCommandOutput("> tatap$ Musim harus: winter, spring, summer, fall", true);
                Toast.makeText(this, "Musim valid: winter, spring, summer, fall. Contoh: :season fall 2024", Toast.LENGTH_LONG).show();
                return;
            }
            int sYear = 2024;
            if (parts.length >= 3) {
                try {
                    sYear = Integer.parseInt(parts[2]);
                } catch (Exception ignored) {}
            }
            currentView = "season_filter";
            currentSeasonName = sName;
            currentSeasonYear = sYear;
            currentPage = 1;
            updateTabButtons();
            updateActiveFilterBar();
            showCommandOutput("> tatap$ :season " + sName + " " + sYear + " [Filter Diterapkan]", false);
            fetchData();
        } else {
            showCommandOutput("> tatap$ Format: :season <winter|spring|summer|fall> <tahun>", true);
        }
    }

    private void setGenreFilter(String genreSlugOrTitle) {
        String slug = genreSlugOrTitle.toLowerCase().trim().replace(" ", "-");
        if (isSafeModeEnabled() && (slug.contains("ecchi") || slug.contains("erotica") || slug.contains("magical-sex-shift") || slug.contains("hentai"))) {
            showCommandOutput("> tatap$ Genre ini disembunyikan dalam Mode Aman. Matikan dengan :safemode off", true);
            Toast.makeText(this, "Genre disembunyikan dalam Mode Aman (:safemode off)", Toast.LENGTH_SHORT).show();
            return;
        }
        currentView = "genre";
        currentGenre = slug;
        currentPage = 1;
        updateTabButtons();
        updateActiveFilterBar();
        showCommandOutput("> tatap$ :genre " + currentGenre + " [Filter Genre Aktif]", false);
        fetchData();
    }

    private void showGenreSelectorDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_genre_selector);
        setupDialogWindowBounds(dialog);

        EditText etFilter = dialog.findViewById(R.id.et_filter_genre);
        ProgressBar pbGenre = dialog.findViewById(R.id.pb_genre_loading);
        RecyclerView rvGenres = dialog.findViewById(R.id.rv_genres);
        Button btnClose = dialog.findViewById(R.id.btn_close_genre_dialog);
        Button btnDismiss = dialog.findViewById(R.id.btn_dismiss_genre);
        Button btnReset = dialog.findViewById(R.id.btn_reset_genre_filter);

        int genreSpan = getResources().getInteger(R.integer.genre_dialog_columns);
        rvGenres.setLayoutManager(new GridLayoutManager(this, genreSpan));
        GenreChipAdapter genreAdapter = new GenreChipAdapter((slug, title) -> {
            dialog.dismiss();
            setGenreFilter(slug);
        });
        rvGenres.setAdapter(genreAdapter);

        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnDismiss.setOnClickListener(v -> dialog.dismiss());
        btnReset.setOnClickListener(v -> {
            dialog.dismiss();
            resetFiltersToTab("musim");
        });

        etFilter.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                genreAdapter.filter(s.toString());
            }
            @Override
            public void afterTextChanged(Editable s) {}
        });

        TvFocusHelper.attachFocusScale(btnClose, 1.1f, 4f);
        TvFocusHelper.attachFocusScale(btnDismiss, 1.05f, 4f);
        TvFocusHelper.attachFocusScale(btnReset, 1.05f, 4f);

        dialog.show();

        // Fetch genres from backend
        new Thread(() -> {
            List<GenreItem> list = new ArrayList<>();
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/genres?safe_mode=" + (isSafeModeEnabled() ? "1" : "0")).openConnection();
                conn.setConnectTimeout(6000);
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                reader.close();

                JSONObject res = new JSONObject(sb.toString());
                if (res.optBoolean("success")) {
                    JSONArray arr = res.getJSONObject("data").getJSONArray("list");
                    boolean safe = isSafeModeEnabled();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject g = arr.getJSONObject(i);
                        String slug = g.optString("slug", "");
                        String title = g.optString("title", "");
                        if ("hentai".equalsIgnoreCase(slug) || title.toLowerCase().contains("hentai")) {
                            continue;
                        }
                        if (safe) {
                            String sl = slug.toLowerCase();
                            String tl = title.toLowerCase();
                            if (sl.contains("ecchi") || sl.contains("erotica") || sl.contains("magical-sex-shift") ||
                                tl.contains("ecchi") || tl.contains("erotica")) {
                                continue;
                            }
                        }
                        list.add(new GenreItem(title, slug));
                    }
                }
            } catch (Exception ignored) {}

            if (list.isEmpty()) {
                // Fallback genres
                String[] fallback = new String[]{"Action", "Adventure", "Comedy", "Drama", "Fantasy", "Horror", "Mystery", "Romance", "Sci-Fi", "Slice of Life", "Sports", "Supernatural", "Isekai", "Psychological", "Thriller", "Magic"};
                for (String f : fallback) {
                    list.add(new GenreItem(f, f.toLowerCase().replace(" ", "-")));
                }
            }

            runOnUiThread(() -> {
                pbGenre.setVisibility(View.GONE);
                genreAdapter.setData(list);
            });
        }).start();
    }

    private void showCatalogFilterDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_catalog_filter);
        setupDialogWindowBounds(dialog);

        final String[] tempSort = new String[]{filterCatalogSort};
        final String[] tempYear = new String[]{filterCatalogYear};
        final String[] tempSeason = new String[]{filterCatalogSeason};
        final String[] tempMonth = new String[]{filterCatalogMonth};
        final String[] tempType = new String[]{filterCatalogType};
        final String[] tempStatus = new String[]{filterCatalogStatus};

        interface ChipSelectAction {
            void onSelect(String val);
        }

        class ChipGroupHelper {
            void bind(int[] ids, String[] values, String current, ChipSelectAction action) {
                for (int i = 0; i < ids.length; i++) {
                    final int idx = i;
                    TextView chip = dialog.findViewById(ids[i]);
                    if (chip == null) continue;
                    boolean selected = values[i].equals(current);
                    chip.setBackgroundResource(selected ? R.drawable.bg_chip_selected : R.drawable.bg_tab_inactive);
                    chip.setTextColor(selected ? Palette.text : Palette.textMuted);
                    if (chip.getCompoundDrawables()[0] != null) {
                        chip.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(selected ? Palette.text : Palette.textMuted));
                    }
                    chip.setOnClickListener(v -> {
                        for (int j = 0; j < ids.length; j++) {
                            TextView c = dialog.findViewById(ids[j]);
                            if (c != null) {
                                boolean nowSel = (j == idx);
                                c.setBackgroundResource(nowSel ? R.drawable.bg_chip_selected : R.drawable.bg_tab_inactive);
                                c.setTextColor(nowSel ? Palette.text : Palette.textMuted);
                                if (c.getCompoundDrawables()[0] != null) {
                                    c.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(nowSel ? Palette.text : Palette.textMuted));
                                }
                            }
                        }
                        action.onSelect(values[idx]);
                    });
                    TvFocusHelper.attachFocusScale(chip, 1.05f, 3f);
                }
            }
        }
        ChipGroupHelper helper = new ChipGroupHelper();

        // 1. Sort
        int[] sortIds = new int[]{
            R.id.chip_sort_pop, R.id.chip_sort_score, R.id.chip_sort_latest,
            R.id.chip_sort_trending, R.id.chip_sort_az, R.id.chip_sort_fav
        };
        String[] sortVals = new String[]{"popularity", "score", "latest", "trending", "az", "most_favorite"};
        helper.bind(sortIds, sortVals, tempSort[0], val -> tempSort[0] = val);

        // 2. Year
        int[] yearIds = new int[]{
            R.id.chip_year_all, R.id.chip_year_2026, R.id.chip_year_2025, R.id.chip_year_2024,
            R.id.chip_year_2023, R.id.chip_year_2022, R.id.chip_year_2021, R.id.chip_year_2020,
            R.id.chip_year_2015_2019, R.id.chip_year_2010_2014, R.id.chip_year_2000_2009, R.id.chip_year_classic
        };
        String[] yearVals = new String[]{
            "", "2026", "2025", "2024", "2023", "2022", "2021", "2020",
            "2015-2019", "2010-2014", "2000-2009", "<2000"
        };
        helper.bind(yearIds, yearVals, tempYear[0], val -> tempYear[0] = val);

        // 3. Season
        int[] seasonIds = new int[]{
            R.id.chip_season_all, R.id.chip_season_spring, R.id.chip_season_summer,
            R.id.chip_season_fall, R.id.chip_season_winter
        };
        String[] seasonVals = new String[]{"", "spring", "summer", "fall", "winter"};
        helper.bind(seasonIds, seasonVals, tempSeason[0], val -> tempSeason[0] = val);

        // 4. Month
        int[] monthIds = new int[]{
            R.id.chip_month_all, R.id.chip_month_1, R.id.chip_month_2, R.id.chip_month_3,
            R.id.chip_month_4, R.id.chip_month_5, R.id.chip_month_6, R.id.chip_month_7,
            R.id.chip_month_8, R.id.chip_month_9, R.id.chip_month_10, R.id.chip_month_11, R.id.chip_month_12
        };
        String[] monthVals = new String[]{"", "1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12"};
        helper.bind(monthIds, monthVals, tempMonth[0], val -> tempMonth[0] = val);

        // 5. Type
        int[] typeIds = new int[]{
            R.id.chip_type_all, R.id.chip_type_tv, R.id.chip_type_movie,
            R.id.chip_type_ova, R.id.chip_type_ona, R.id.chip_type_special
        };
        String[] typeVals = new String[]{"", "tv", "movie", "ova", "ona", "special"};
        helper.bind(typeIds, typeVals, tempType[0], val -> tempType[0] = val);

        // 6. Status
        int[] statusIds = new int[]{
            R.id.chip_status_all, R.id.chip_status_airing, R.id.chip_status_completed
        };
        String[] statusVals = new String[]{"", "releasing", "completed"};
        helper.bind(statusIds, statusVals, tempStatus[0], val -> tempStatus[0] = val);

        // Action Buttons
        View btnClose = dialog.findViewById(R.id.btn_close_catalog_dialog);
        View btnReset = dialog.findViewById(R.id.btn_reset_catalog_filter);
        View btnApply = dialog.findViewById(R.id.btn_apply_catalog_filter);

        if (btnClose != null) {
            btnClose.setOnClickListener(v -> dialog.dismiss());
            TvFocusHelper.attachFocusScale(btnClose, 1.1f, 4f);
        }

        if (btnReset != null) {
            btnReset.setOnClickListener(v -> {
                dialog.dismiss();
                resetCatalogFilterState();
                currentView = "katalog";
                updateTabButtons();
                updateActiveFilterBar();
                showCommandOutput("> tatap$ Filter katalog direset ke Terpopuler", false);
                fetchData();
            });
            TvFocusHelper.attachFocusScale(btnReset, 1.05f, 4f);
        }

        if (btnApply != null) {
            btnApply.setOnClickListener(v -> {
                dialog.dismiss();
                filterCatalogSort = tempSort[0];
                filterCatalogYear = tempYear[0];
                filterCatalogSeason = tempSeason[0];
                filterCatalogMonth = tempMonth[0];
                filterCatalogType = tempType[0];
                filterCatalogStatus = tempStatus[0];
                currentPage = 1;
                currentView = "katalog";
                updateTabButtons();
                updateActiveFilterBar();
                showCommandOutput("> tatap$ " + getCatalogFilterSummary() + " [Diterapkan]", false);
                fetchData();
            });
            TvFocusHelper.attachFocusScale(btnApply, 1.05f, 4f);
        }

        dialog.show();
    }

    private void showCommandHelpDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_command_help);
        setupDialogWindowBounds(dialog);

        Button btnClose = dialog.findViewById(R.id.btn_close_help_dialog);
        btnClose.setOnClickListener(v -> dialog.dismiss());

        dialog.findViewById(R.id.cmd_item_season).setOnClickListener(v -> {
            dialog.dismiss();
            etSearch.setText(":season fall 2024");
            etSearch.setSelection(etSearch.getText().length());
            activateSearchInput();
            showCommandOutput("> tatap$ Silakan tentukan musim & tahun lalu tekan Enter", false);
        });

        dialog.findViewById(R.id.cmd_item_source).setOnClickListener(v -> {
            dialog.dismiss();
            switchDefaultSource("");
        });
        TextView srcDesc = dialog.findViewById(R.id.tv_source_desc);
        if (srcDesc != null) {
            srcDesc.setText("Sekarang: " + sourceLabel(isAnipmSourcePreferred() ? "anipm" : currentPreferredSource)
                    + " · urutan HiAnime → Otakudesu → AniChan → ani.pm");
            // Sumber tersimpan di backend, agar siklus mulai dari posisi yang benar.
            new Thread(() -> {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
                    conn.setConnectTimeout(2000);
                    conn.setReadTimeout(3000);
                    BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                    r.close();
                    String pref = new JSONObject(sb.toString()).optJSONObject("data").optString("preferred_source", "hianime");
                    runOnUiThread(() -> {
                        currentPreferredSource = pref;
                        View srcBadge = dialog.getWindow() != null
                                ? dialog.getWindow().getDecorView().findViewWithTag("tv_src_badge") : null;
                        if (srcBadge instanceof TextView) {
                            ((TextView) srcBadge).setText(sourceLabel(isAnipmSourcePreferred() ? "anipm" : pref));
                        }
                        srcDesc.setText("Sekarang: " + sourceLabel(isAnipmSourcePreferred() ? "anipm" : pref)
                                + " · urutan HiAnime → Otakudesu → AniChan → ani.pm");
                    });
                } catch (Exception ignored) {}
            }).start();
        }

        dialog.findViewById(R.id.cmd_item_ping).setOnClickListener(v -> {
            dialog.dismiss();
            checkBackendStatus();
        });

        dialog.findViewById(R.id.cmd_item_ai).setOnClickListener(v -> {
            dialog.dismiss();
            showAiSettingsDialog();
        });

        dialog.findViewById(R.id.cmd_item_logs).setOnClickListener(v -> {
            dialog.dismiss();
            showTranslateLogsDialog();
        });

        View itemSafeMode = dialog.findViewById(R.id.cmd_item_safemode);
        if (itemSafeMode != null) {
            TextView tvBadge = dialog.findViewById(R.id.tv_safemode_badge);
            TextView tvDesc = dialog.findViewById(R.id.tv_safemode_desc);
            SharedPreferences sp = getSharedPreferences("tatap_player_prefs", MODE_PRIVATE);
            Runnable updateSafeModeUI = () -> {
                boolean isEnabled = sp.getBoolean("pref_safemode", true);
                if (tvBadge != null) {
                    tvBadge.setText(isEnabled ? "Aktif" : "Mati");
                    tvBadge.setTextColor(isEnabled ? Palette.accent : Palette.textMuted);
                }
                if (tvDesc != null) {
                    tvDesc.setText(isEnabled
                        ? "Konten dewasa disembunyikan dari katalog dan pencarian"
                        : "Konten ecchi dan dewasa boleh tampil");
                }
            };
            updateSafeModeUI.run();

            itemSafeMode.setOnClickListener(v -> {
                boolean current = sp.getBoolean("pref_safemode", true);
                boolean newSafeMode = !current;
                sp.edit().putBoolean("pref_safemode", newSafeMode).apply();
                updateSafeModeUI.run();
                if (newSafeMode) {
                    HapticHelper.performHeavyClick(v);
                }
                tabDataCache.clear();
                syncBackendSafeMode(newSafeMode);
                showCommandOutput("> tatap$ :safemode " + (newSafeMode ? "on" : "off") + " [Mode Aman: " + (newSafeMode ? "AKTIF" : "MATI") + "]", false);
                Toast.makeText(this, "Mode Aman: " + (newSafeMode ? "Aktif" : "Mati"), Toast.LENGTH_SHORT).show();
                fetchData();
            });
        }

        View itemHaptic = dialog.findViewById(R.id.cmd_item_haptic);
        if (itemHaptic != null && TvFocusHelper.isTv(this)) {
            itemHaptic.setVisibility(View.GONE);
        } else if (itemHaptic != null) {
            TextView tvBadge = dialog.findViewById(R.id.tv_haptic_badge);
            TextView tvDesc = dialog.findViewById(R.id.tv_haptic_desc);
            SharedPreferences sp = getSharedPreferences("tatap_player_prefs", MODE_PRIVATE);
            Runnable updateHapticUI = () -> {
                boolean isEnabled = sp.getBoolean("pref_general_haptic", sp.getBoolean("pref_haptic", true));
                if (tvBadge != null) {
                    tvBadge.setText(isEnabled ? "Aktif" : "Mati");
                    tvBadge.setTextColor(isEnabled ? Palette.accent : Palette.textMuted);
                }
                if (tvDesc != null) {
                    tvDesc.setText("Getaran saat menyentuh tombol. Getar ikut adegan: :haptic scene");
                }
            };
            updateHapticUI.run();

            itemHaptic.setOnClickListener(v -> {
                boolean current = sp.getBoolean("pref_general_haptic", sp.getBoolean("pref_haptic", true));
                boolean newHaptic = !current;
                sp.edit().putBoolean("pref_general_haptic", newHaptic).putBoolean("pref_haptic", newHaptic).apply();
                updateHapticUI.run();
                if (newHaptic) {
                    HapticHelper.performHeavyClick(v);
                }
                showCommandOutput("> tatap$ :haptic " + (newHaptic ? "on" : "off") + " [Getaran Sentuh UI: " + (newHaptic ? "AKTIF" : "MATI") + "]", false);
                Toast.makeText(this, "Getaran Sentuh UI: " + (newHaptic ? "Aktif" : "Mati"), Toast.LENGTH_SHORT).show();
            });
        }

        View itemTvLayout = dialog.findViewById(R.id.cmd_item_tvlayout);
        if (itemTvLayout != null && !TvFocusHelper.isTv(this)) {
            itemTvLayout.setVisibility(View.GONE);
        } else if (itemTvLayout != null) {
            // Tata letak Beranda TV, berputar Modern -> Grid -> Klasik setiap kali OK.
            TextView tvBadge = dialog.findViewById(R.id.tv_tvlayout_badge);
            SharedPreferences sp = getSharedPreferences("tatap_player_prefs", MODE_PRIVATE);
            Runnable updateUI = () -> {
                String mode = TvFocusHelper.homeLayout(this);
                if (tvBadge != null) {
                    tvBadge.setText(homeLayoutLabel(mode));
                    tvBadge.setTextColor("klasik".equals(mode) ? Palette.textMuted : Palette.accent);
                }
            };
            updateUI.run();
            itemTvLayout.setOnClickListener(v -> {
                String cur = TvFocusHelper.homeLayout(this);
                String next = "modern".equals(cur) ? "grid" : "grid".equals(cur) ? "klasik" : "modern";
                sp.edit().putString("pref_tv_home_layout", next)
                        .putBoolean("pref_tv_layout_new", !"klasik".equals(next)).apply();
                updateUI.run();
                if (tvHome != null) tvHome.setLayoutMode(next);
                Toast.makeText(this, "Tampilan Beranda: " + homeLayoutLabel(next), Toast.LENGTH_SHORT).show();
            });
        }

        // Tampilan Menu TV: menu atas atau sidebar kiri; layar dibuat ulang agar susunannya berganti.
        View itemTvMenu = dialog.findViewById(R.id.cmd_item_tvmenu);
        if (itemTvMenu != null && !TvFocusHelper.isTv(this)) {
            itemTvMenu.setVisibility(View.GONE);
        } else if (itemTvMenu != null) {
            SharedPreferences menuSp = getSharedPreferences("tatap_player_prefs", MODE_PRIVATE);
            boolean sidebar = "sidebar".equals(menuSp.getString("pref_tv_menu_style", "atas"));
            TextView menuBadge = dialog.findViewById(R.id.tv_tvmenu_badge);
            if (menuBadge != null) menuBadge.setText(sidebar ? "Sidebar" : "Atas");
            itemTvMenu.setOnClickListener(v -> {
                menuSp.edit().putString("pref_tv_menu_style", sidebar ? "atas" : "sidebar").apply();
                dialog.dismiss();
                recreate();
            });
        }

        // Tema (Gelap / Terang / AMOLED) & warna aksen: simpan lalu buat ulang layar agar tema baru dipakai.
        // Siklus tema: Gelap → Terang → AMOLED (HP dan TV).
        SharedPreferences themeSp = getSharedPreferences(Palette.PREFS, MODE_PRIVATE);
        TextView amoledBadge = dialog.findViewById(R.id.tv_amoled_badge);
        View itemAmoled = dialog.findViewById(R.id.cmd_item_amoled);
        if (amoledBadge != null) {
            amoledBadge.setText(Palette.THEME_LABELS[Palette.themeIndex(themeSp)]);
            amoledBadge.setTextColor(Palette.accent);
        }
        if (itemAmoled != null) itemAmoled.setOnClickListener(v -> {
            int next = (Palette.themeIndex(themeSp) + 1) % Palette.THEME_KEYS.length;
            themeSp.edit().putString(Palette.KEY_THEME, Palette.THEME_KEYS[next])
                    .putBoolean(Palette.KEY_AMOLED, "amoled".equals(Palette.THEME_KEYS[next])).apply();
            Toast.makeText(this, "Tema: " + Palette.THEME_LABELS[next], Toast.LENGTH_SHORT).show();
            dialog.dismiss();
            recreate();
        });
        TextView accentBadge = dialog.findViewById(R.id.tv_accent_badge);
        View itemAccent = dialog.findViewById(R.id.cmd_item_accent);
        if (accentBadge != null) accentBadge.setText(Palette.ACCENT_LABELS[Palette.accentIndex(themeSp)]);
        if (itemAccent != null) itemAccent.setOnClickListener(v -> {
            int next = (Palette.accentIndex(themeSp) + 1) % Palette.ACCENT_KEYS.length;
            themeSp.edit().putString(Palette.KEY_ACCENT, Palette.ACCENT_KEYS[next]).apply();
            Toast.makeText(this, "Warna aksen: " + Palette.ACCENT_LABELS[next], Toast.LENGTH_SHORT).show();
            dialog.dismiss();
            recreate();
        });

        View itemSync = dialog.findViewById(R.id.cmd_item_sync);
        if (itemSync != null) {
            itemSync.setOnClickListener(v -> {
                dialog.dismiss();
                showSyncDialog();
            });
        }

        View itemUpdate = dialog.findViewById(R.id.cmd_item_update);
        if (itemUpdate != null) {
            itemUpdate.setOnClickListener(v -> {
                dialog.dismiss();
                checkForUpdates(true);
            });
        }

        View itemClear = dialog.findViewById(R.id.cmd_item_clear);
        if (itemClear != null) {
            itemClear.setOnClickListener(v -> {
                dialog.dismiss();
                resetFiltersToTab("musim");
            });
        }

        int[] cmdItemIds = new int[]{
            R.id.btn_close_help_dialog,
            R.id.cmd_item_season, R.id.cmd_item_source, R.id.cmd_item_clear,
            R.id.cmd_item_ai, R.id.cmd_item_logs,
            R.id.cmd_item_safemode, R.id.cmd_item_haptic, R.id.cmd_item_tvlayout, R.id.cmd_item_tvmenu, R.id.cmd_item_sync, R.id.cmd_item_update, R.id.cmd_item_ping
        };
        for (int id : cmdItemIds) {
            View item = dialog.findViewById(id);
            if (item != null) {
                TvFocusHelper.attachFocusScale(item, 1.05f, 4f);
            }
        }
        if (TvFocusHelper.isTv(this)) restyleTvMenu(dialog);

        dialog.show();
    }

    /**
     * Menu versi TV (desain baru): grup Tampilan / Sumber streaming / Lainnya, baris berikon dengan
     * nilai berupa pil mono di kanan, dan rantai urutan sumber. Perintah terminal (":season" dll.),
     * deskripsi panjang, dan item yang sudah ada di tempat lain (Musim, Reset filter, Log, Getaran,
     * Ping = status di menu atas) tidak ditampilkan. Layout HP tidak diubah.
     */
    private void restyleTvMenu(Dialog dialog) {
        ViewGroup list = dialog.findViewById(R.id.layout_menu_items);
        if (list == null) return;
        if (dialog.getWindow() != null) {
            dialog.getWindow().setLayout(Math.min(dpToPx(600),
                    (int) (getResources().getDisplayMetrics().widthPixels * 0.80f)), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        TextView subtitle = dialog.findViewById(R.id.tv_menu_subtitle);
        if (subtitle != null) {
            String ver = "";
            try {
                ver = getPackageManager().getPackageInfo(getPackageName(), 0).versionName.replace("-tv", "");
            } catch (Exception ignored) {}
            subtitle.setText("KitsuneTV " + ver);
            subtitle.setTypeface(android.graphics.Typeface.MONOSPACE);
        }

        // {id item, ikon} per grup, urut sesuai desain.
        int[][] tampilan = {{R.id.cmd_item_amoled, R.drawable.ic_tab_season}, {R.id.cmd_item_accent, R.drawable.ic_star_outline},
                {R.id.cmd_item_tvlayout, R.drawable.ic_tab_home}, {R.id.cmd_item_tvmenu, R.drawable.ic_tab_catalog}};
        int[][] sumber = {{R.id.cmd_item_source, R.drawable.ic_server}};
        int[][] lainnya = {{R.id.cmd_item_ai, R.drawable.ic_info}, {R.id.cmd_item_sync, R.drawable.ic_tab_history},
                {R.id.cmd_item_update, R.drawable.ic_update}, {R.id.cmd_item_safemode, R.drawable.ic_lock}};
        java.util.Map<Integer, View> items = new java.util.HashMap<>();
        for (int[][] g : new int[][][]{tampilan, sumber, lainnya}) {
            for (int[] it : g) {
                View v = dialog.findViewById(it[0]);
                if (v != null) items.put(it[0], v);
            }
        }
        list.removeAllViews();
        addTvMenuGroup(list, "Tampilan", tampilan, items, true);
        addTvMenuGroup(list, "Sumber streaming", sumber, items, false);

        // Nilai sumber aktif sebagai pil, lalu rantai urutan fallback.
        View src = items.get(R.id.cmd_item_source);
        if (src instanceof ViewGroup && ((ViewGroup) src).getChildAt(0) instanceof ViewGroup) {
            TextView badge = new TextView(this);
            badge.setTag("tv_src_badge");
            badge.setText(sourceLabel(isAnipmSourcePreferred() ? "anipm" : currentPreferredSource));
            styleTvMenuPill(badge, Palette.accent);
            ((ViewGroup) ((ViewGroup) src).getChildAt(0)).addView(badge);
        }
        LinearLayout chain = new LinearLayout(this);
        chain.setOrientation(LinearLayout.HORIZONTAL);
        chain.setGravity(Gravity.CENTER_VERTICAL);
        chain.setPadding(dpToPx(12), dpToPx(4), dpToPx(12), dpToPx(8));
        TextView chainLabel = new TextView(this);
        chainLabel.setText("Urutan sumber");
        chainLabel.setTextColor(Palette.textMuted);
        chainLabel.setTextSize(12);
        chainLabel.setPadding(0, 0, dpToPx(12), 0);
        chain.addView(chainLabel);
        String[] order = {"HiAnime", "Otakudesu", "AniChan", "ani.pm"};
        for (int i = 0; i < order.length; i++) {
            if (i > 0) {
                TextView arrow = new TextView(this);
                arrow.setText("→");
                arrow.setTextColor(Palette.textHint);
                arrow.setPadding(dpToPx(6), 0, dpToPx(6), 0);
                chain.addView(arrow);
            }
            TextView p = new TextView(this);
            p.setText(order[i]);
            styleTvMenuPill(p, Palette.textSecondary);
            chain.addView(p);
        }
        list.addView(chain);

        addTvMenuGroup(list, "Lainnya", lainnya, items, false);

        // Titik warna di pil aksen.
        TextView accentBadge = dialog.findViewById(R.id.tv_accent_badge);
        if (accentBadge != null) {
            android.text.SpannableString sp = new android.text.SpannableString("● " + accentBadge.getText());
            sp.setSpan(new android.text.style.ForegroundColorSpan(Palette.accent), 0, 1, 0);
            accentBadge.setText(sp);
        }
        View first = items.get(R.id.cmd_item_amoled);
        if (first != null) first.requestFocus();
    }

    private void addTvMenuGroup(ViewGroup list, String title, int[][] group, java.util.Map<Integer, View> items, boolean firstGroup) {
        TextView h = new TextView(this);
        h.setText(title);
        h.setTextColor(Palette.textMuted);
        h.setTextSize(12);
        h.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        h.setPadding(dpToPx(4), firstGroup ? 0 : dpToPx(12), 0, dpToPx(6));
        list.addView(h);
        java.util.Set<Integer> badgeIds = new java.util.HashSet<>(java.util.Arrays.asList(
                R.id.tv_amoled_badge, R.id.tv_accent_badge, R.id.tv_tvlayout_badge, R.id.tv_tvmenu_badge, R.id.tv_safemode_badge));
        for (int[] it : group) {
            View item = items.get(it[0]);
            if (item == null) continue;
            item.setPadding(dpToPx(12), dpToPx(8), dpToPx(12), dpToPx(8));
            List<TextView> tvs = new ArrayList<>();
            collectTextViews(item, tvs);
            for (int i = 0; i < tvs.size(); i++) {
                TextView t = tvs.get(i);
                if (i == 0) {
                    // Label + ikon garis di kiri.
                    android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(this, it[1]);
                    if (d != null) {
                        d = d.mutate();
                        d.setBounds(0, 0, dpToPx(18), dpToPx(18));
                        d.setTint(Palette.textMuted);
                        t.setCompoundDrawablesRelative(d, null, null, null);
                        t.setCompoundDrawablePadding(dpToPx(12));
                    }
                    t.setGravity(Gravity.CENTER_VERTICAL);
                } else if (badgeIds.contains(t.getId())) {
                    styleTvMenuPill(t, t.getCurrentTextColor());
                } else {
                    t.setVisibility(View.GONE); // perintah ":xxx" dan deskripsi
                }
            }
            list.addView(item);
        }
    }

    private static void collectTextViews(View v, List<TextView> out) {
        if (v instanceof TextView) {
            out.add((TextView) v);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) collectTextViews(g.getChildAt(i), out);
        }
    }

    private void styleTvMenuPill(TextView t, int color) {
        t.setBackgroundResource(R.drawable.bg_menu_value_pill);
        t.setTypeface(android.graphics.Typeface.MONOSPACE);
        t.setTextSize(12);
        t.setTextColor(color);
        t.setPadding(dpToPx(8), dpToPx(2), dpToPx(8), dpToPx(2));
        t.setVisibility(View.VISIBLE);
    }

    private void checkForUpdates(boolean manualTrigger) {
        AppUpdateManager.getInstance().checkUpdate(this, (msg, isError) -> {
            showCommandOutput(msg, isError);
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AppUpdateManager.REQUEST_CODE_INSTALL_PERMISSION) {
            AppUpdateManager.getInstance().onInstallPermissionResult(this);
        }
    }

    private String maskKey(String key) {
        if (key == null || key.isEmpty()) return "(kosong)";
        if (key.length() <= 10) return "****";
        int prefixLen = key.startsWith("AQ.") ? 6 : (key.length() > 14 ? 8 : 4);
        return key.substring(0, prefixLen) + "..." + key.substring(key.length() - 4);
    }

    private void cmdTranslateSetting(String cmd, String rawArgs) {
        String args = rawArgs != null ? rawArgs.trim() : "";
        if (cmd.equals("apikey") || cmd.equals("ollama") || cmd.equals("groq") || cmd.equals("gemini") || cmd.equals("openai")) {
            args = args.replaceAll("^[\"']|[\"']$", "").trim();
        }

        if (args.isEmpty()) {
            showCommandOutput("> tatap$ Membaca status AI Translate...", false);
            new Thread(() -> {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
                    conn.setConnectTimeout(3000);
                    BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                    r.close();

                    JSONObject res = new JSONObject(sb.toString());
                    JSONObject d = res.optJSONObject("data");
                    if (d == null) d = res;
                    String key = d.optString("translate_apikey", "");
                    String model = d.optString("translate_model", "gemini-2.0-flash");
                    String url = d.optString("translate_apiurl", "https://generativelanguage.googleapis.com/v1beta/openai");

                    runOnUiThread(() -> {
                        String out = "> tatap$ [AI STATUS] apikey: " + maskKey(key) + " | model: " + model;
                        showCommandOutput(out, false);
                        showAiSettingsDialog();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> showCommandOutput("> tatap$ [ERROR] Gagal membaca setelan: " + e.getMessage(), true));
                }
            }).start();
            return;
        }

        if (cmd.equals("prompt") || cmd.equals("fansub")) {
            if (args.isEmpty()) {
                new Thread(() -> {
                    try {
                        HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
                        conn.setConnectTimeout(3000);
                        BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = r.readLine()) != null) sb.append(line);
                        r.close();
                        JSONObject res = new JSONObject(sb.toString());
                        JSONObject d = res.optJSONObject("data");
                        if (d == null) d = res;
                        String p = d.optString("translate_custom_prompt", "");
                        runOnUiThread(() -> showCommandOutput("> tatap$ [AI PROMPT] " + (p.isEmpty() ? "(default fansub)" : p), false));
                    } catch (Exception e) {
                        runOnUiThread(() -> showCommandOutput("> tatap$ [ERROR] " + e.getMessage(), true));
                    }
                }).start();
                return;
            }
            if (args.equalsIgnoreCase("clear") || args.equalsIgnoreCase("reset")) {
                JSONObject body = new JSONObject();
                try { body.put("translate_custom_prompt", ""); } catch (Exception ignored) {}
                saveAiSettingsAndReport(body, "Custom prompt direset ke default");
                return;
            }
            JSONObject body = new JSONObject();
            try { body.put("translate_custom_prompt", args); } catch (Exception ignored) {}
            saveAiSettingsAndReport(body, "Custom prompt disimpan: " + args);
            return;
        }

        if (args.equalsIgnoreCase("clear") || args.equalsIgnoreCase("reset")) {
            JSONObject body = new JSONObject();
            try {
                if (cmd.equals("model")) body.put("translate_model", "gemini-2.0-flash");
                else if (cmd.equals("apiurl")) body.put("translate_apiurl", "https://generativelanguage.googleapis.com/v1beta/openai");
                else body.put("translate_apikey", "");
            } catch (Exception ignored) {}

            saveAiSettingsAndReport(body, cmd + " direset ke default");
            return;
        }

        JSONObject body = new JSONObject();
        String extra = "";
        try {
            if (cmd.equals("model")) {
                body.put("translate_model", args);
                extra = " [model disetel ke " + args + "]";
            } else if (cmd.equals("apiurl")) {
                body.put("translate_apiurl", args);
                extra = " [apiurl disetel ke " + args + "]";
            } else {
                body.put("translate_apikey", args);
                boolean isOllama = cmd.equals("ollama") || args.startsWith("ollama_") || args.startsWith("ol_") || args.matches("^[a-f0-9]{32}\\.[A-Za-z0-9_-]+$");
                if (isOllama) {
                    body.put("translate_apiurl", "https://ollama.com/v1");
                    body.put("translate_model", "gpt-oss:20b");
                    extra = " [Auto: Ollama Cloud (gpt-oss:20b)]";
                } else if (cmd.equals("gemini") || args.startsWith("AQ.") || args.startsWith("AIza") || args.startsWith("AQ")) {
                    body.put("translate_apiurl", "https://generativelanguage.googleapis.com/v1beta/openai");
                    body.put("translate_model", "gemini-2.0-flash");
                    extra = " [Auto: Google AI Studio (gemini-2.0-flash)]";
                } else if (cmd.equals("groq") || args.startsWith("gsk_")) {
                    body.put("translate_apiurl", "https://api.groq.com/openai/v1");
                    body.put("translate_model", "llama-3.3-70b-versatile");
                    extra = " [Auto: Groq Cloud (llama-3.3-70b-versatile)]";
                } else if (args.startsWith("sk-or-")) {
                    body.put("translate_apiurl", "https://openrouter.ai/api/v1");
                    body.put("translate_model", "google/gemini-2.0-flash-exp:free");
                    extra = " [Auto: OpenRouter (gemini-2.0-flash-exp)]";
                } else if (cmd.equals("openai") || args.startsWith("sk-") || args.startsWith("sk_")) {
                    body.put("translate_apiurl", "https://api.openai.com/v1");
                    body.put("translate_model", "gpt-4o-mini");
                    extra = " [Auto: OpenAI (gpt-4o-mini)]";
                } else {
                    extra = " [Provider Custom]";
                }
            }
        } catch (Exception ignored) {}

        String masked = maskKey(args);
        saveAiSettingsAndReport(body, cmd + " disimpan (" + masked + ")" + extra);
    }

    private void saveAiSettingsAndReport(JSONObject payload, String successMsg) {
        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                conn.getOutputStream().write(payload.toString().getBytes("UTF-8"));
                conn.getInputStream().close();
                runOnUiThread(() -> {
                    showCommandOutput("> tatap$ [OK] " + successMsg, false);
                    Toast.makeText(this, successMsg, Toast.LENGTH_SHORT).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> showCommandOutput("> tatap$ [ERROR] Gagal menyimpan: " + e.getMessage(), true));
            }
        }).start();
    }

    /** QR berisi alamat sementara di TV; HP membuka halaman itu dan menempel API key. */
    /** Nilai dari HP diterima di thread server; kembalikan null bila sukses atau pesan galat. */
    interface PhonePasteHandler {
        String onValue(String value);
    }

    private void showPhoneKeySetupDialog(Dialog aiDialog) {
        showPhonePasteDialog("Tempel API key dari HP", "API key",
                "Tempel API key AI (Gemini, Groq, OpenRouter, dll.) lalu kirim.",
                key -> {
                    try {
                        HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
                        conn.setRequestMethod("POST");
                        conn.setRequestProperty("Content-Type", "application/json");
                        conn.setConnectTimeout(3000);
                        conn.setDoOutput(true);
                        JSONObject body = new JSONObject();
                        body.put("translate_apikey", key);
                        conn.getOutputStream().write(body.toString().getBytes("UTF-8"));
                        int code = conn.getResponseCode();
                        conn.disconnect();
                        if (code != 200) return "backend menjawab " + code;
                    } catch (Exception e) {
                        return "backend tidak terjangkau";
                    }
                    runOnUiThread(() -> { if (aiDialog != null) aiDialog.dismiss(); });
                    return null;
                }, "API key tersimpan dari HP");
    }

    private void showPhonePasteDialog(String heading, String what, String intro, PhonePasteHandler handler, String doneToast) {
        Dialog qr = new Dialog(this);
        qr.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setBackgroundResource(R.drawable.bg_dialog_card);
        box.setPadding(dpToPx(24), dpToPx(20), dpToPx(24), dpToPx(20));

        TextView title = new TextView(this);
        title.setText(heading);
        title.setTextColor(Palette.text);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_title_large));
        box.addView(title);

        ImageView img = new ImageView(this);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dpToPx(200), dpToPx(200));
        ilp.setMargins(0, dpToPx(14), 0, dpToPx(12));
        box.addView(img, ilp);

        TextView info = new TextView(this);
        info.setGravity(Gravity.CENTER);
        info.setTextColor(Palette.textSecondary);
        info.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_caption));
        info.setText("Menyiapkan...");
        info.setMinLines(4);
        box.addView(info, new LinearLayout.LayoutParams(dpToPx(340), ViewGroup.LayoutParams.WRAP_CONTENT));

        Button btnCancel = new Button(this);
        btnCancel.setText("Batal");
        btnCancel.setAllCaps(false);
        btnCancel.setTextColor(Palette.text);
        btnCancel.setBackgroundResource(R.drawable.bg_menu_toggle);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dpToPx(140), dpToPx(38));
        blp.setMargins(0, dpToPx(14), 0, 0);
        box.addView(btnCancel, blp);
        TvFocusHelper.attachFocusScale(btnCancel, 1.06f, 4f);

        qr.setContentView(box);
        if (qr.getWindow() != null) qr.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));

        final PhoneSetupServer[] holder = new PhoneSetupServer[1];
        PhoneSetupServer srv = new PhoneSetupServer(what, intro, new PhoneSetupServer.Listener() {
            @Override
            public String onKey(String key) {
                String err = handler.onValue(key);
                if (err != null) return err;
                runOnUiThread(() -> {
                    qr.dismiss();
                    showCommandOutput("> tatap$ [OK] " + what + " diterima dari HP", false);
                    Toast.makeText(MainActivity.this, doneToast, Toast.LENGTH_LONG).show();
                });
                return null;
            }

            @Override
            public void onStopped() {
                runOnUiThread(() -> { if (qr.isShowing()) info.setText("Waktu habis. Tutup lalu buka lagi untuk QR baru."); });
            }
        });
        holder[0] = srv;
        btnCancel.setOnClickListener(v -> qr.dismiss());
        qr.setOnDismissListener(d -> holder[0].stop());
        qr.show();
        btnCancel.requestFocus();

        new Thread(() -> {
            String url;
            try { url = srv.start(); } catch (Exception e) { url = null; }
            final String u = url;
            if (u == null) {
                runOnUiThread(() -> info.setText("TV tidak terhubung ke jaringan lokal (Wi-Fi/LAN)."));
                return;
            }
            final android.graphics.Bitmap bmp = qrBitmap(u, dpToPx(200));
            runOnUiThread(() -> {
                img.setImageBitmap(bmp);
                info.setText("Pindai pakai kamera HP yang satu Wi-Fi dengan TV, lalu tempel dan tekan Kirim.\n" + u.substring(0, u.indexOf("/k/")) + " · berlaku 5 menit");
            });
        }).start();
    }

    // ---- Sinkron antar perangkat (backend /api/sync -> Supabase) ----

    /** Panggil /api/sync di thread latar. body null = GET status. Hasil: objek "data" atau null. */
    private JSONObject syncCall(JSONObject body) {
        try {
            HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/sync").openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(30000);
            if (body != null) {
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                try (java.io.OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
            JSONObject res = new JSONObject(sb.toString());
            if (!res.optBoolean("success")) {
                String e = res.optString("error", "Sinkron gagal");
                runOnUiThread(() -> Toast.makeText(this, e, Toast.LENGTH_LONG).show());
                return null;
            }
            return res.optJSONObject("data");
        } catch (Exception e) {
            return null;
        }
    }

    private static String syncStatusText(JSONObject d) {
        if (d == null) return "Backend tidak terjangkau";
        if (!d.optBoolean("configured")) return "Server sinkron belum diatur";
        if (!d.optBoolean("enabled")) return "Mati. Buat kode baru, atau pakai kode dari perangkat lain.";
        String err = d.optString("last_error", "");
        if (!err.isEmpty()) return "Gagal: " + err;
        long ok = d.optLong("last_ok", 0);
        if (ok == 0) return "Aktif, menunggu sinkron pertama";
        String t = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(new java.util.Date(ok * 1000));
        return "Aktif · terakhir " + t + " · kirim " + d.optInt("pushed") + ", terima " + d.optInt("pulled");
    }

    private static String homeLayoutLabel(String mode) {
        return "grid".equals(mode) ? "Grid" : "klasik".equals(mode) ? "Klasik" : "Modern";
    }

    private void showSyncDialog() {
        Dialog dlg = new Dialog(this);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        boolean tv = TvFocusHelper.isTv(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_dialog_card);
        box.setPadding(dpToPx(22), dpToPx(18), dpToPx(22), dpToPx(18));

        TextView title = new TextView(this);
        title.setText("Sinkron antar perangkat");
        title.setTextColor(Palette.text);
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_title_large));
        box.addView(title);

        TextView status = new TextView(this);
        status.setTextColor(Palette.textSecondary);
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_caption));
        status.setText("Memeriksa...");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(0, dpToPx(6), 0, dpToPx(10));
        box.addView(status, slp);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView qr = new ImageView(this);
        qr.setVisibility(View.GONE);
        row.addView(qr, new LinearLayout.LayoutParams(dpToPx(120), dpToPx(120)));
        TextView code = new TextView(this);
        code.setTextColor(Palette.text);
        code.setTypeface(android.graphics.Typeface.MONOSPACE);
        code.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.text_body_large));
        code.setTextIsSelectable(!tv);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        clp.setMargins(dpToPx(12), 0, 0, 0);
        row.addView(code, clp);
        box.addView(row, new LinearLayout.LayoutParams(dpToPx(420), ViewGroup.LayoutParams.WRAP_CONTENT));

        EditText input = new EditText(this);
        input.setHint("Tempel kode dari perangkat lain");
        input.setHintTextColor(Palette.textHint);
        input.setTextColor(Palette.text);
        input.setSingleLine(true);
        input.setBackgroundResource(R.drawable.bg_input_field);
        input.setPadding(dpToPx(10), 0, dpToPx(10), 0);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(40));
        ilp.setMargins(0, dpToPx(12), 0, dpToPx(8));
        box.addView(input, ilp);

        java.util.List<Button> buttons = new java.util.ArrayList<>();
        java.util.function.Function<String, Button> mk = label -> {
            Button b = new Button(this);
            b.setText(label);
            b.setAllCaps(false);
            b.setTextColor(Palette.text);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            b.setBackgroundResource(R.drawable.bg_menu_toggle);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dpToPx(38));
            lp.setMargins(0, dpToPx(4), 0, 0);
            box.addView(b, lp);
            TvFocusHelper.attachFocusScale(b, 1.04f, 4f);
            buttons.add(b);
            return b;
        };
        Button btnJoin = mk.apply("Pakai kode ini");
        Button btnFromPhone = tv ? mk.apply("Tempel kode dari HP (pindai QR)") : null;
        Button btnNow = mk.apply("Sinkron sekarang");
        Button btnAi = mk.apply("Pengaturan AI ikut: mati");
        Button btnNew = mk.apply("Buat kode baru");
        Button btnOff = mk.apply("Matikan sinkron");
        Button btnClose = mk.apply("Tutup");

        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        dlg.setContentView(scroll);
        if (dlg.getWindow() != null) dlg.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));

        java.util.function.Consumer<JSONObject> render = d -> {
            status.setText(syncStatusText(d));
            String c = d != null ? d.optString("code", "") : "";
            code.setText(c.isEmpty() ? "Belum ada kode" : c);
            boolean aiOn = d != null && d.optBoolean("ai");
            btnAi.setText("Pengaturan AI ikut: " + (aiOn ? "aktif" : "mati"));
            btnAi.setTag(aiOn);
            btnAi.setEnabled(!c.isEmpty());
            btnAi.setAlpha(c.isEmpty() ? 0.5f : 1f);
            if (tv && !c.isEmpty()) {
                qr.setImageBitmap(qrBitmap(c, dpToPx(120)));
                qr.setVisibility(View.VISIBLE);
            } else {
                qr.setVisibility(View.GONE);
            }
        };
        java.util.function.Consumer<JSONObject> run = body -> {
            status.setText("Menyinkronkan...");
            new Thread(() -> {
                JSONObject d = syncCall(body);
                runOnUiThread(() -> { if (dlg.isShowing()) render.accept(d); });
            }).start();
        };
        java.util.function.Function<String, JSONObject> act = a -> {
            JSONObject o = new JSONObject();
            try { o.put("action", a); } catch (Exception ignored) {}
            return o;
        };

        btnJoin.setOnClickListener(v -> {
            String c = input.getText().toString().trim();
            if (c.isEmpty()) {
                Toast.makeText(this, "Tempel kode dari perangkat lain dulu", Toast.LENGTH_SHORT).show();
                return;
            }
            JSONObject o = act.apply("join");
            try { o.put("code", c); } catch (Exception ignored) {}
            input.setText("");
            run.accept(o);
        });
        if (btnFromPhone != null) {
            btnFromPhone.setOnClickListener(v -> showPhonePasteDialog(
                    "Tempel kode sinkron dari HP", "Kode sinkron",
                    "Tempel kode sinkron dari laptop atau HP lain, lalu kirim.",
                    value -> {
                        JSONObject o = act.apply("join");
                        try { o.put("code", value); } catch (Exception ignored) {}
                        JSONObject d = syncCall(o);
                        if (d == null || !d.optBoolean("enabled")) return "kode ditolak";
                        runOnUiThread(() -> { if (dlg.isShowing()) render.accept(d); });
                        return null;
                    }, "Kode sinkron diterima dari HP"));
        }
        btnNow.setOnClickListener(v -> run.accept(act.apply("now")));
        btnAi.setOnClickListener(v -> {
            boolean on = Boolean.TRUE.equals(btnAi.getTag());
            Runnable go = () -> {
                JSONObject o = act.apply("ai");
                try { o.put("enabled", !on); } catch (Exception ignored) {}
                run.accept(o);
            };
            if (on) { go.run(); return; }
            new AlertDialog.Builder(this)
                    .setTitle("Ikut sinkronkan pengaturan AI?")
                    .setMessage("API key, model, endpoint dan prompt dikirim terenkripsi. Siapa pun yang punya kode sinkron bisa membukanya. Bila perangkat lain sudah mengirim pengaturan AI, pengaturan itu yang dipakai di sini.")
                    .setPositiveButton("Nyalakan", (d2, w) -> go.run())
                    .setNegativeButton("Batal", null)
                    .show();
        });
        btnNew.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle("Buat kode baru?")
                .setMessage("Perangkat lain yang sudah tersambung perlu memakai kode yang baru.")
                .setPositiveButton("Buat", (d, w) -> run.accept(act.apply("new")))
                .setNegativeButton("Batal", null)
                .show());
        btnOff.setOnClickListener(v -> run.accept(act.apply("off")));
        btnClose.setOnClickListener(v -> dlg.dismiss());

        dlg.show();
        (tv ? btnNow : btnJoin).requestFocus();
        run.accept(null);
    }

    static android.graphics.Bitmap qrBitmap(String text, int size) {
        try {
            com.google.zxing.common.BitMatrix m = new com.google.zxing.qrcode.QRCodeWriter()
                    .encode(text, com.google.zxing.BarcodeFormat.QR_CODE, size, size,
                            java.util.Collections.singletonMap(com.google.zxing.EncodeHintType.MARGIN, 2));
            int w = m.getWidth(), h = m.getHeight();
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) px[y * w + x] = m.get(x, y) ? 0xFF101012 : 0xFFFFFFFF;
            return android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888);
        } catch (Exception e) {
            return null;
        }
    }

    private void showTranslateLogsDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_translate_logs);
        setupDialogWindowBounds(dialog);

        TextView tvLogs = dialog.findViewById(R.id.tv_translate_logs_content);
        Button btnClose = dialog.findViewById(R.id.btn_close_logs_dialog);
        Button btnDismiss = dialog.findViewById(R.id.btn_dismiss_logs);
        Button btnRefresh = dialog.findViewById(R.id.btn_refresh_logs);

        btnClose.setOnClickListener(v -> dialog.dismiss());
        btnDismiss.setOnClickListener(v -> dialog.dismiss());

        Runnable loadLogs = () -> {
            tvLogs.setText("Mengambil log terbaru dari server...");
            new Thread(() -> {
                try {
                    HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/translate/logs").openConnection();
                    conn.setConnectTimeout(3000);
                    BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder sb = new StringBuilder();
                    String line;
                    while ((line = r.readLine()) != null) sb.append(line);
                    r.close();

                    JSONObject res = new JSONObject(sb.toString());
                    JSONArray arr = res.getJSONObject("data").getJSONArray("logs");
                    StringBuilder logText = new StringBuilder();
                    for (int i = 0; i < arr.length(); i++) {
                        logText.append("• ").append(arr.getString(i)).append("\n\n");
                    }
                    if (arr.length() == 0) {
                        logText.append("(Belum ada aktivitas translasi subtitle yang tercatat)");
                    }
                    runOnUiThread(() -> tvLogs.setText(logText.toString().trim()));
                } catch (Exception e) {
                    runOnUiThread(() -> tvLogs.setText("Gagal membaca log: " + e.getMessage()));
                }
            }).start();
        };

        TvFocusHelper.attachFocusScale(btnClose, 1.1f, 4f);
        TvFocusHelper.attachFocusScale(btnDismiss, 1.05f, 4f);
        TvFocusHelper.attachFocusScale(btnRefresh, 1.05f, 4f);

        btnRefresh.setOnClickListener(v -> loadLogs.run());
        dialog.show();
        loadLogs.run();
    }

    /** Daftar model dari provider sesuai key (backend /api/translate/models), lalu isi kolom model. */
    private void showLiveModelPicker(EditText etKey, EditText etUrl, EditText etModel) {
        Toast.makeText(this, "Mengambil daftar model...", Toast.LENGTH_SHORT).show();
        String typedKey = etKey.getText().toString().trim();
        String url = etUrl.getText().toString().trim();
        new Thread(() -> {
            String[] ids = new String[0];
            String[] labels = new String[0];
            boolean live = false;
            try {
                JSONObject body = new JSONObject();
                body.put("apikey", typedKey);
                body.put("apiurl", url);
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/translate/models").openConnection();
                conn.setConnectTimeout(3000);
                conn.setReadTimeout(15000);
                conn.setRequestMethod("POST");
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                try (java.io.OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }
                BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                r.close();
                JSONObject d = new JSONObject(sb.toString()).optJSONObject("data");
                JSONArray arr = d != null ? d.optJSONArray("models") : null;
                live = d != null && "live".equals(d.optString("source"));
                if (arr != null) {
                    ids = new String[arr.length()];
                    labels = new String[arr.length()];
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject m = arr.getJSONObject(i);
                        ids[i] = m.optString("id");
                        String desc = m.optString("desc", "");
                        labels[i] = desc.isEmpty() ? ids[i] : ids[i] + "\n" + desc;
                    }
                }
            } catch (Exception ignored) {}
            final String[] fIds = ids, fLabels = labels;
            final boolean fLive = live;
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                if (fIds.length == 0) {
                    Toast.makeText(this, "Daftar model tidak bisa diambil. Cek key dan koneksi", Toast.LENGTH_LONG).show();
                    return;
                }
                String cur = etModel.getText().toString().trim();
                int sel = java.util.Arrays.asList(fIds).indexOf(cur);
                AlertDialog dlg = new AlertDialog.Builder(this)
                        .setTitle(fLive ? "Model tersedia untuk key ini" : "Model bawaan (key belum terbaca)")
                        .setSingleChoiceItems(fLabels, sel, (di, which) -> {
                            etModel.setText(fIds[which]);
                            di.dismiss();
                        })
                        .setNegativeButton("Batal", null)
                        .create();
                dlg.show();
            });
        }).start();
    }

    private void showAiSettingsDialog() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setContentView(R.layout.dialog_ai_settings);
        setupDialogWindowBounds(dialog);

        TextView tvKey = dialog.findViewById(R.id.tv_ai_status_key);
        TextView tvModel = dialog.findViewById(R.id.tv_ai_status_model);
        TextView tvUrl = dialog.findViewById(R.id.tv_ai_status_url);
        EditText etKey = dialog.findViewById(R.id.et_ai_apikey);
        EditText etModel = dialog.findViewById(R.id.et_ai_model);
        EditText etUrl = dialog.findViewById(R.id.et_ai_apiurl);
        EditText etPrompt = dialog.findViewById(R.id.et_ai_custom_prompt);

        Button btnClose = dialog.findViewById(R.id.btn_close_ai_dialog);
        Button btnSave = dialog.findViewById(R.id.btn_ai_save);
        Button btnReset = dialog.findViewById(R.id.btn_ai_reset_key);
        Button btnLogs = dialog.findViewById(R.id.btn_ai_view_logs);

        Button btnPresetGemini = dialog.findViewById(R.id.btn_preset_gemini);
        Button btnPresetGroq = dialog.findViewById(R.id.btn_preset_groq);
        Button btnPresetOpenRouter = dialog.findViewById(R.id.btn_preset_openrouter);
        Button btnPresetCerebras = dialog.findViewById(R.id.btn_preset_cerebras);

        Button btnPromptCasual = dialog.findViewById(R.id.btn_prompt_preset_casual);
        Button btnPromptFormal = dialog.findViewById(R.id.btn_prompt_preset_formal);
        Button btnPromptWibu = dialog.findViewById(R.id.btn_prompt_preset_wibu);
        Button btnPromptReset = dialog.findViewById(R.id.btn_prompt_preset_reset);

        btnClose.setOnClickListener(v -> dialog.dismiss());

        Button btnFromPhone = dialog.findViewById(R.id.btn_ai_from_phone);
        if (btnFromPhone != null && TvFocusHelper.isTv(this)) {
            btnFromPhone.setVisibility(View.VISIBLE);
            TvFocusHelper.attachFocusScale(btnFromPhone, 1.04f, 4f);
            btnFromPhone.setOnClickListener(v -> showPhoneKeySetupDialog(dialog));
        }

        Button btnPickModel = dialog.findViewById(R.id.btn_ai_pick_model);
        if (btnPickModel != null) {
            TvFocusHelper.attachFocusScale(btnPickModel, 1.04f, 4f);
            btnPickModel.setOnClickListener(v -> showLiveModelPicker(etKey, etUrl, etModel));
        }

        etKey.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String k = s.toString().trim();
                if (k.startsWith("gsk_")) {
                    etModel.setText("llama-3.3-70b-versatile");
                    etUrl.setText("https://api.groq.com/openai/v1");
                    tvKey.setText("API Key : " + maskKey(k) + " (Groq Cloud)");
                } else if (k.startsWith("AQ.") || k.startsWith("AIza") || k.startsWith("AQ")) {
                    etModel.setText("gemini-3.1-flash-lite");
                    etUrl.setText("https://generativelanguage.googleapis.com/v1beta/openai");
                    tvKey.setText("API Key : " + maskKey(k) + " (Google AI Studio)");
                } else if (k.startsWith("sk-or-")) {
                    etModel.setText("google/gemini-2.0-flash-exp:free");
                    etUrl.setText("https://openrouter.ai/api/v1");
                    tvKey.setText("API Key : " + maskKey(k) + " (OpenRouter Free)");
                } else if (k.startsWith("csk-")) {
                    etModel.setText("llama3.3-70b");
                    etUrl.setText("https://api.cerebras.ai/v1");
                    tvKey.setText("API Key : " + maskKey(k) + " (Cerebras Fast)");
                } else if (k.startsWith("sk-") || k.startsWith("sk_")) {
                    etModel.setText("gpt-4o-mini");
                    etUrl.setText("https://api.openai.com/v1");
                    tvKey.setText("API Key : " + maskKey(k) + " (OpenAI)");
                }
            }
            @Override
            public void afterTextChanged(Editable s) {}
        });

        btnLogs.setOnClickListener(v -> {
            dialog.dismiss();
            showTranslateLogsDialog();
        });

        btnPresetGemini.setOnClickListener(v -> {
            etModel.setText("gemini-3.1-flash-lite");
            etUrl.setText("https://generativelanguage.googleapis.com/v1beta/openai");
            etKey.setHint("Tempel kunci Google AI (AQ... / AIza...)");
            Toast.makeText(this, "Preset Google Gemini dipilih (gemini-3.1-flash-lite)", Toast.LENGTH_SHORT).show();
        });

        btnPresetGroq.setOnClickListener(v -> {
            etModel.setText("llama-3.3-70b-versatile");
            etUrl.setText("https://api.groq.com/openai/v1");
            etKey.setHint("Tempel kunci Groq Cloud (gsk_...)");
            Toast.makeText(this, "Preset Groq Cloud dipilih (llama-3.3-70b)", Toast.LENGTH_SHORT).show();
        });

        if (btnPresetOpenRouter != null) {
            btnPresetOpenRouter.setOnClickListener(v -> {
                etModel.setText("google/gemini-2.0-flash-exp:free");
                etUrl.setText("https://openrouter.ai/api/v1");
                etKey.setHint("Tempel kunci OpenRouter (sk-or-...)");
                Toast.makeText(this, "Preset OpenRouter Free dipilih (gemini-2.0-flash-exp:free)", Toast.LENGTH_SHORT).show();
            });
            TvFocusHelper.attachFocusScale(btnPresetOpenRouter, 1.05f, 4f);
        }

        if (btnPresetCerebras != null) {
            btnPresetCerebras.setOnClickListener(v -> {
                etModel.setText("llama3.3-70b");
                etUrl.setText("https://api.cerebras.ai/v1");
                etKey.setHint("Tempel kunci Cerebras (csk-...)");
                Toast.makeText(this, "Preset Cerebras Fast dipilih (llama3.3-70b)", Toast.LENGTH_SHORT).show();
            });
            TvFocusHelper.attachFocusScale(btnPresetCerebras, 1.05f, 4f);
        }

        if (btnPromptCasual != null) {
            btnPromptCasual.setOnClickListener(v -> {
                if (etPrompt != null) etPrompt.setText("Gaya bahasa santai & casual anak muda (gunakan aku-kamu / gue-lu secara luwes sesuai karakter). Pertahankan istilah anime populer.");
            });
        }
        if (btnPromptFormal != null) {
            btnPromptFormal.setOnClickListener(v -> {
                if (etPrompt != null) etPrompt.setText("Gunakan bahasa Indonesia baku, sopan, dan terstruktur baik. Hindari bahasa gaul/slang.");
            });
        }
        if (btnPromptWibu != null) {
            btnPromptWibu.setOnClickListener(v -> {
                if (etPrompt != null) etPrompt.setText("Pertahankan honorifik bahasa Jepang (-san, -kun, -chan, Senpai, Sensei, Sama), nama jurus/sihir, dan istilah anime tanpa diterjemahkan.");
            });
        }
        if (btnPromptReset != null) {
            btnPromptReset.setOnClickListener(v -> {
                if (etPrompt != null) etPrompt.setText("");
            });
        }

        if (etPrompt != null) {
            etPrompt.setOnTouchListener((v, event) -> {
                v.getParent().requestDisallowInterceptTouchEvent(true);
                if ((event.getAction() & android.view.MotionEvent.ACTION_MASK) == android.view.MotionEvent.ACTION_UP) {
                    v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return false;
            });
            TvFocusHelper.attachFocusScale(etPrompt, 1.02f, 4f);
        }

        btnReset.setOnClickListener(v -> {
            dialog.dismiss();
            cmdTranslateSetting("apikey", "reset");
        });

        btnSave.setOnClickListener(v -> {
            String newKey = etKey.getText().toString().trim();
            String newModel = etModel.getText().toString().trim();
            String newUrl = etUrl.getText().toString().trim();
            String newPrompt = etPrompt != null ? etPrompt.getText().toString().trim() : "";

            JSONObject payload = new JSONObject();
            try {
                if (!newKey.isEmpty()) payload.put("translate_apikey", newKey);
                if (!newModel.isEmpty()) payload.put("translate_model", newModel);
                if (!newUrl.isEmpty()) payload.put("translate_apiurl", newUrl);
                payload.put("translate_custom_prompt", newPrompt);
            } catch (Exception ignored) {}

            dialog.dismiss();
            saveAiSettingsAndReport(payload, "Pengaturan AI Translate disimpan");
        });

        // Fetch current settings
        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
                conn.setConnectTimeout(3000);
                BufferedReader r = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line);
                r.close();

                JSONObject res = new JSONObject(sb.toString());
                JSONObject d = res.optJSONObject("data");
                if (d == null) d = res;
                String k = d.optString("translate_apikey", "");
                String m = d.optString("translate_model", "gemini-3.1-flash-lite");
                String u = d.optString("translate_apiurl", "https://generativelanguage.googleapis.com/v1beta/openai");
                String p = d.optString("translate_custom_prompt", "");

                runOnUiThread(() -> {
                    tvKey.setText("API Key : " + maskKey(k));
                    tvModel.setText("Model   : " + m);
                    tvUrl.setText("API URL : " + u);
                    etModel.setText(m);
                    etUrl.setText(u);
                    if (etPrompt != null) etPrompt.setText(p);
                });
            } catch (Exception ignored) {}
        }).start();

        TvFocusHelper.attachFocusScale(btnClose, 1.1f, 4f);
        TvFocusHelper.attachFocusScale(btnSave, 1.05f, 4f);
        TvFocusHelper.attachFocusScale(btnReset, 1.05f, 4f);
        TvFocusHelper.attachFocusScale(btnLogs, 1.05f, 4f);
        TvFocusHelper.attachFocusScale(btnPresetGemini, 1.05f, 4f);
        TvFocusHelper.attachFocusScale(btnPresetGroq, 1.05f, 4f);
        if (btnPresetOpenRouter != null) TvFocusHelper.attachFocusScale(btnPresetOpenRouter, 1.05f, 4f);
        if (btnPresetCerebras != null) TvFocusHelper.attachFocusScale(btnPresetCerebras, 1.05f, 4f);
        if (btnPromptCasual != null) TvFocusHelper.attachFocusScale(btnPromptCasual, 1.05f, 4f);
        if (btnPromptFormal != null) TvFocusHelper.attachFocusScale(btnPromptFormal, 1.05f, 4f);
        if (btnPromptWibu != null) TvFocusHelper.attachFocusScale(btnPromptWibu, 1.05f, 4f);
        if (btnPromptReset != null) TvFocusHelper.attachFocusScale(btnPromptReset, 1.05f, 4f);

        TvFocusHelper.applyCustomDialogTvFocus(dialog);
        dialog.show();
    }

    private boolean isAnipmSourcePreferred() {
        return getSharedPreferences("tatap_player_prefs", MODE_PRIVATE).getBoolean("pref_source_anipm", false);
    }

    private static String sourceLabel(String src) {
        if ("anipm".equals(src)) return "ani.pm (embed)";
        if ("otakudesu".equals(src)) return "Otakudesu (Sub Indo)";
        if ("anichan".equals(src)) return "AniChan (Sub Indo)";
        return "HiAnime (Multi-Sub)";
    }

    private void switchDefaultSource(String target) {
        String s = target != null ? target.toLowerCase().trim() : "";
        final String newSrc;
        boolean anipmNow = isAnipmSourcePreferred();
        if (s.isEmpty()) {
            if (anipmNow) newSrc = "hianime";
            else if ("hianime".equals(currentPreferredSource)) newSrc = "otakudesu";
            else if ("otakudesu".equals(currentPreferredSource)) newSrc = "anichan";
            else if ("anichan".equals(currentPreferredSource)) newSrc = "anipm";
            else newSrc = "hianime";
        } else if (s.contains("anipm") || s.contains("ani.pm")) {
            newSrc = "anipm";
        } else if (s.contains("otaku")) {
            newSrc = "otakudesu";
        } else if (s.contains("anichan") || s.equals("ani")) {
            newSrc = "anichan";
        } else {
            newSrc = "hianime";
        }
        // ani.pm hanya pilihan pemutar di perangkat ini; preferred_source backend (katalog,
        // pencarian, failover) tetap sumber stream terakhir karena backend tidak mengenal "anipm".
        getSharedPreferences("tatap_player_prefs", MODE_PRIVATE).edit()
                .putBoolean("pref_source_anipm", "anipm".equals(newSrc)).apply();
        if ("anipm".equals(newSrc)) {
            showCommandOutput("> tatap$ [OK] Sumber diubah ke ani.pm (embed). Judul yang tidak ada di ani.pm memakai "
                    + sourceLabel(currentPreferredSource), false);
            return;
        }
        currentPreferredSource = newSrc;

        showCommandOutput("> tatap$ :source " + newSrc + " [Mengalihkan sumber...]", false);

        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/settings").openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                JSONObject body = new JSONObject();
                body.put("preferred_source", newSrc);
                conn.getOutputStream().write(body.toString().getBytes("UTF-8"));
                conn.getInputStream().close();
                runOnUiThread(() -> {
                    String label = sourceLabel(newSrc);
                    showCommandOutput("> tatap$ [OK] Sumber default berhasil diubah ke " + label, false);
                    tabDataCache.clear();
                    fetchData();
                });
            } catch (Exception e) {
                runOnUiThread(() -> showCommandOutput("> tatap$ [ERROR] Gagal ubah sumber: " + e.getMessage(), true));
            }
        }).start();
    }

    private void checkBackendStatus() {
        showCommandOutput("> tatap$ :ping [Memeriksa 127.0.0.1:8767...]", false);
        updateBackendStatusUI(0);
        new Thread(() -> {
            try {
                long start = System.currentTimeMillis();
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/ping").openConnection();
                conn.setConnectTimeout(2000);
                int code = conn.getResponseCode();
                long elapsed = System.currentTimeMillis() - start;
                conn.disconnect();
                runOnUiThread(() -> {
                    if (code == 200) {
                        lastPingMs = elapsed;
                        updateBackendStatusUI(1);
                        showCommandOutput("> tatap$ [PONG] Backend ONLINE (127.0.0.1:8767 OK, " + elapsed + "ms)", false);
                    } else {
                        updateBackendStatusUI(2);
                        showCommandOutput("> tatap$ [WARN] Backend responded HTTP " + code, true);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    updateBackendStatusUI(2);
                    showCommandOutput("> tatap$ [OFFLINE] Backend tidak terhubung: " + e.getMessage(), true);
                });
            }
        }).start();
    }

    private void switchView(String targetView) {
        currentView = targetView;
        currentPage = 1;
        totalPages = 1;
        hasNextPage = false;
        hasPagingInfo = false;
        updateTabButtons();
        updateActiveFilterBar();
        fetchData();
    }

    private void setTabAppearance(TextView tab, boolean active) {
        if (tab == null) return;
        if (phoneKit) {
            // Navigasi bawah HP: ikon 20dp di atas label 11sp, aktif = aksen.
            int c = active ? Palette.accent : Palette.textMuted;
            tab.setBackground(null);
            tab.setTextColor(c);
            tab.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(c));
            tab.setTypeface(android.graphics.Typeface.create(active ? "sans-serif-medium" : "sans-serif",
                    android.graphics.Typeface.NORMAL));
            return;
        }
        if (tvTopMenu) {
            // Pil teks tanpa ikon; tab aktif diberi latar, fokus diberi garis aksen.
            tab.setBackgroundResource(R.drawable.bg_tv_sidebar_item);
            tab.setSelected(active);
            tab.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, 0, 0);
            tab.setText(getTabTitleString(tab));
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dpToPx(14), 0, dpToPx(14), 0);
            tab.setTextColor(active ? Palette.text : Palette.textMuted);
            return;
        }
        boolean isVerticalSidebar = (layoutTabsContainer != null && layoutTabsContainer.getOrientation() == LinearLayout.VERTICAL);
        if (isVerticalSidebar) {
            tab.setBackgroundResource(R.drawable.bg_tv_sidebar_item);
            tab.setSelected(active);
        } else {
            tab.setBackgroundResource(active ? R.drawable.bg_tab_active : R.drawable.bg_tab_inactive);
        }
        // Sidebar TV (desain KitsuneTV): tab aktif berupa pil aksen dengan teks & ikon aksen.
        int color = active ? (isVerticalSidebar && TvFocusHelper.isTv(this) ? Palette.accent : Palette.text) : Palette.textMuted;
        tab.setTextColor(color);
        if (TvFocusHelper.isTv(this) && !isVerticalSidebar) {
            updateTvTabSpannable(tab, active);
        } else {
            tab.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(color));
        }
        if (isVerticalSidebar) {
            tab.setText(isTvSidebarExpanded ? getTabTitleString(tab) : "");
            tab.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            int tabPad = isTvSidebarExpanded ? dpToPx(10) : (dpToPx(48) - dpToPx(15)) / 2;
            tab.setPadding(tabPad, 0, tabPad, 0);
            tab.setCompoundDrawablePadding(isTvSidebarExpanded ? dpToPx(8) : 0);
        }
    }

    private int getTabIconRes(TextView tab) {
        if (tab == null) return 0;
        int id = tab.getId();
        if (id == R.id.btn_tab_beranda) return R.drawable.ic_tab_home;
        if (id == R.id.btn_tab_musim) return R.drawable.ic_tab_catalog;
        if (id == R.id.btn_tab_airing) return R.drawable.ic_tab_airing;
        if (id == R.id.btn_tab_jadwal) return R.drawable.ic_tab_schedule;
        if (id == R.id.btn_tab_riwayat) return R.drawable.ic_tab_favorite;
        if (id == R.id.btn_tab_favorit) return R.drawable.ic_tab_favorite;
        if (id == R.id.btn_tab_katalog) return R.drawable.ic_tab_catalog;
        if (id == R.id.btn_tab_genre) return R.drawable.ic_tab_genre;
        return 0;
    }

    private String getTabTitleString(TextView tab) {
        if (tab == null) return "";
        int id = tab.getId();
        if (id == R.id.btn_tab_beranda) return "Beranda";
        if (id == R.id.btn_tab_musim) return "Jelajah";
        if (id == R.id.btn_tab_airing) return "Masih Tayang";
        if (id == R.id.btn_tab_jadwal) return "Jadwal";
        if (id == R.id.btn_tab_riwayat) return "Koleksi";
        if (id == R.id.btn_tab_favorit) return "Favorit";
        if (id == R.id.btn_tab_katalog) return "Katalog";
        if (id == R.id.btn_tab_genre) return "Genre";
        CharSequence txt = tab.getText();
        return txt != null ? txt.toString().trim() : "";
    }

    private void updateTvTabSpannable(TextView tab, boolean active) {
        if (tab == null) return;
        int iconRes = getTabIconRes(tab);
        String title = getTabTitleString(tab);
        if (iconRes == 0 || title.isEmpty()) return;

        Drawable icon = ContextCompat.getDrawable(this, iconRes);
        if (icon == null) return;

        icon = DrawableCompat.wrap(icon.mutate());
        int tint = active ? Palette.text : Palette.textMuted;
        DrawableCompat.setTint(icon, tint);

        int iconSize = dpToPx(16);
        icon.setBounds(0, 0, iconSize, iconSize);

        String fullText = "   " + title;
        SpannableString ss = new SpannableString(fullText);
        ss.setSpan(new TvFocusHelper.CenteredImageSpan(icon), 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);

        tab.setText(ss);
    }

    private void updateTabButtons() {
        boolean isMusim = "musim".equals(currentView);
        boolean isAiring = "airing".equals(currentView);
        boolean isJadwal = "jadwal".equals(currentView);
        boolean isRiwayat = "riwayat".equals(currentView);
        boolean isFavorit = "favorit".equals(currentView);
        boolean isKatalog = "katalog".equals(currentView);
        boolean isGenre = "genre".equals(currentView);

        setTabAppearance(btnTabBeranda, "beranda".equals(currentView));
        setTabAppearance(btnTabMusim, isMusim || isAiring || isKatalog || isGenre);
        setTabAppearance(btnTabAiring, isAiring);
        setTabAppearance(btnTabJadwal, isJadwal);
        setTabAppearance(btnTabRiwayat, isRiwayat || isFavorit);
        setTabAppearance(btnTabFavorit, isFavorit);
        setTabAppearance(btnTabKatalog, isKatalog);
        setTabAppearance(btnTabGenre, isGenre);

        if (btnTabJadwal != null && TvFocusHelper.isTv(this)) {
            boolean isVerticalSidebar = (layoutTabsContainer != null && layoutTabsContainer.getOrientation() == LinearLayout.VERTICAL);
            if (tvTopMenu) {
                btnTabJadwal.setNextFocusDownId(View.NO_ID);
            } else if (isVerticalSidebar) {
                btnTabJadwal.setNextFocusDownId(R.id.btn_tab_musim);
                btnTabJadwal.setNextFocusRightId(isJadwal ? R.id.btn_day_senin : R.id.rv_anime_grid);
            } else {
                btnTabJadwal.setNextFocusDownId(isJadwal ? R.id.btn_day_senin : R.id.rv_anime_grid);
            }
        }

        if (layoutScheduleDays != null) {
            boolean hasSubTabs = updateSubTabChips();
            layoutScheduleDays.setVisibility(isJadwal || hasSubTabs ? View.VISIBLE : View.GONE);
            if (isJadwal) {
                updateScheduleDayButtons();
            }
        }

        if (btnHeaderHistory != null) {
            btnHeaderHistory.setTextColor(isRiwayat ? Palette.accent : Palette.textSecondary);
        }
        if (phoneKit) updatePhoneHeader();
    }

    private void switchScheduleDay(String day) {
        currentScheduleDay = day;
        updateScheduleDayButtons();
        fetchData();
    }

    private void updateScheduleDayButtons() {
        TextView[] chips = {btnDaySenin, btnDaySelasa, btnDayRabu, btnDayKamis, btnDayJumat, btnDaySabtu, btnDayMinggu};
        String[] keys = {"monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"};
        String activeKey = currentScheduleDay;
        if ("today".equals(activeKey) && !currentScheduleActualDay.isEmpty()) {
            activeKey = currentScheduleActualDay;
        }

        TextView activeChip = null;
        for (int i = 0; i < chips.length; i++) {
            TextView chip = chips[i];
            if (chip == null) continue;
            boolean isActive = keys[i].equalsIgnoreCase(activeKey);
            if (phoneKit) {
                chip.setBackgroundResource(isActive ? R.drawable.bg_ph_chip_active : R.drawable.bg_ph_chip);
                chip.setTextColor(isActive ? Palette.bgRoot : Palette.textSecondary);
            } else {
                chip.setBackgroundResource(isActive ? R.drawable.bg_tab_active : R.drawable.bg_header_button);
                chip.setTextColor(isActive ? Palette.text : Palette.textMuted);
            }
            if (isActive) activeChip = chip;
        }

        if (activeChip != null && layoutScheduleDays instanceof HorizontalScrollView) {
            final TextView target = activeChip;
            layoutScheduleDays.post(() -> {
                int scrollX = target.getLeft() - dpToPx(20);
                ((HorizontalScrollView) layoutScheduleDays).smoothScrollTo(Math.max(0, scrollX), 0);
            });
        }
    }

    private String getScheduleDayLabel(String key) {
        if (key == null) return "Hari Ini";
        switch (key.toLowerCase()) {
            case "monday": case "senin": return "Senin";
            case "tuesday": case "selasa": return "Selasa";
            case "wednesday": case "rabu": return "Rabu";
            case "thursday": case "kamis": return "Kamis";
            case "friday": case "jumat": return "Jumat";
            case "saturday": case "sabtu": return "Sabtu";
            case "sunday": case "minggu": return "Minggu";
            case "yesterday": case "kemarin": return "Kemarin";
            case "tomorrow": case "besok": return "Besok";
            default: return "Hari Ini";
        }
    }

    private String parseScheduleDayArg(String arg) {
        if (arg == null) return "today";
        String a = arg.trim().toLowerCase();
        switch (a) {
            case "senin": case "mon": case "monday": return "monday";
            case "selasa": case "tue": case "tuesday": return "tuesday";
            case "rabu": case "wed": case "wednesday": return "wednesday";
            case "kamis": case "thu": case "thursday": return "thursday";
            case "jumat": case "fri": case "friday": return "friday";
            case "sabtu": case "sat": case "saturday": return "saturday";
            case "minggu": case "sun": case "sunday": return "sunday";
            case "kemarin": case "yesterday": return "yesterday";
            case "besok": case "tomorrow": return "tomorrow";
            case "hari ini": case "today": default: return "today";
        }
    }

    private void activateSearchInput() {
        if (etSearch == null) return;
        etSearch.setFocusable(true);
        etSearch.setFocusableInTouchMode(true);
        etSearch.requestFocus();
        showKeyboard();
    }

    private void showKeyboard() {
        if (etSearch == null) return;
        etSearch.post(() -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.showSoftInput(etSearch, InputMethodManager.SHOW_FORCED);
            }
        });
    }

    private void hideKeyboard() {
        if (etSearch == null) return;
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
        }
    }

    private void startEmbeddedBackend() {
        new Thread(() -> {
            try {
                Log.d(TAG, "Mencoba menyalakan Chaquopy Python Runtime...");
                Class<?> pyClass = Class.forName("com.chaquo.python.Python");
                if (!(Boolean) pyClass.getMethod("isStarted").invoke(null)) {
                    Class<?> androidPlatform = Class.forName("com.chaquo.python.android.AndroidPlatform");
                    Object platform = androidPlatform.getConstructor(Context.class).newInstance(getApplicationContext());
                    pyClass.getMethod("start", Class.forName("com.chaquo.python.Platform")).invoke(null, platform);
                }
                Object pyInstance = pyClass.getMethod("getInstance").invoke(null);
                Object launcherMod = pyClass.getMethod("getModule", String.class).invoke(pyInstance, "server_launcher");
                boolean isTv = TvFocusHelper.isTv(this);
                String dataDir = getFilesDir().getAbsolutePath();
                Log.d(TAG, "Menjalankan server_launcher.py dengan dataDir=" + dataDir + ", isTv=" + isTv);
                launcherMod.getClass().getMethod("callAttr", String.class, Object[].class).invoke(launcherMod, "run_in_background", new Object[]{dataDir, isTv});
                Log.d(TAG, "server_launcher.run_in_background dipanggil dengan sukses.");
            } catch (Throwable t) {
                Log.e(TAG, "Error startEmbeddedBackend: " + t.getMessage(), t);
                runOnUiThread(() -> {
                    showCommandOutput("> tatap$ Gagal start backend: " + t.getMessage(), true);
                });
            }
        }).start();
    }

    private void waitForServerAndLoadCatalog(final int attempt) {
        new Thread(() -> {
            boolean ready = false;
            long t0 = System.currentTimeMillis();
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/ping").openConnection();
                conn.setConnectTimeout(800);
                conn.setReadTimeout(800);
                ready = (conn.getResponseCode() == 200);
                conn.disconnect();
                if (ready) lastPingMs = System.currentTimeMillis() - t0;
            } catch (Exception ignored) {}

            final boolean isReady = ready;
            if (isReady) {
                runOnUiThread(() -> {
                    updateBackendStatusUI(1);
                    fetchData();
                });
            } else if (attempt < 45) { // Coba sampai ~22 detik
                runOnUiThread(() -> {
                    if (attempt % 5 == 0 && attempt > 0) {
                        updateBackendStatusUI(0);
                    }
                });
                try { Thread.sleep(500); } catch (Exception ignored) {}
                waitForServerAndLoadCatalog(attempt + 1);
            } else {
                runOnUiThread(() -> {
                    updateBackendStatusUI(2);
                    showCommandOutput("> tatap$ Server butuh inisialisasi lebih lama. Ketuk badge status untuk mencoba ulang.", true);
                    if (btnStatusPower != null) {
                        btnStatusPower.setOnClickListener(v -> {
                            updateBackendStatusUI(0);
                            startEmbeddedBackend();
                            waitForServerAndLoadCatalog(0);
                        });
                    }
                    fetchData();
                });
            }
        }).start();
    }

    private void fetchData() {
        if (tvHome != null) {
            boolean home = "beranda".equals(currentView);
            tvHome.setVisible(home);
            if (swipeRefreshLayout != null) swipeRefreshLayout.setVisibility(home ? View.GONE : View.VISIBLE);
            if (layoutSectionHeader != null) layoutSectionHeader.setVisibility(home ? View.GONE : View.VISIBLE);
            if (home) {
                if (layoutPagination != null) layoutPagination.setVisibility(View.GONE);
                tvHome.load(false);
                return;
            }
        }
        if (pbLoading != null) pbLoading.setVisibility(View.VISIBLE);
        if (tvPageIndicator != null) {
            if (totalPages > 1) {
                tvPageIndicator.setText("Hal " + currentPage + " / " + totalPages);
            } else {
                tvPageIndicator.setText("Hal " + currentPage);
            }
        }
        btnPrevPage.setEnabled(currentPage > 1);
        btnPrevPage.setAlpha(currentPage > 1 ? 1.0f : 0.4f);
        if (TvFocusHelper.isTv(this)) {
            btnPrevPage.setFocusable(currentPage > 1);
        }

        String[] titleEndpoint = titleAndEndpointFor(currentPage);
        String title = titleEndpoint[0];
        final boolean safeModeActive = isSafeModeEnabled();
        final String finalEndpoint = withSafeMode(titleEndpoint[1], safeModeActive);

        tvSectionTitle.setText(title);
        if (tvBrowseChrome) {
            boolean jelajah = java.util.Arrays.asList(JELAJAH_KEYS).contains(currentView);
            boolean chips = jelajah || "jadwal".equals(currentView) || isKoleksiView();
            tvSectionTitle.setVisibility(chips ? View.GONE : View.VISIBLE);
            if (adapter != null) adapter.setBrowseStyle(jelajah);
            renderTvPageNumbers(currentPage < totalPages || hasNextPage);
        }
        if (layoutPagination != null) {
            layoutPagination.setVisibility("riwayat".equals(currentView) || "jadwal".equals(currentView) || "favorit".equals(currentView) ? View.GONE : View.VISIBLE);
        }

        final String cacheKey = cacheKeyFor(currentPage, safeModeActive);
        final boolean canCache = !"cari".equals(currentView) && !"riwayat".equals(currentView) && !"favorit".equals(currentView);

        // 1. Cek In-Memory Cache untuk peralihan instan (<1ms)
        if (canCache && (swipeRefreshLayout == null || !swipeRefreshLayout.isRefreshing())) {
            TabCacheEntry cached = tabDataCache.get(cacheKey);
            if (cached != null && !cached.isExpired()) {
                totalPages = cached.totalPages;
                hasNextPage = cached.hasNextPage;
                hasPagingInfo = cached.hasPagingInfo;
                renderAnimeData(cached.items, cached.count);
                maybePrefetchNextPage();
                return;
            }
        }

        // 2. Aktifkan animasi pemuatan data
        showLoadingState("Memuat " + title + "...");

        final int fetchToken = currentFetchToken.incrementAndGet();

        new Thread(() -> {
            try {
                String u = "http://127.0.0.1:8767" + finalEndpoint;
                HttpURLConnection conn = (HttpURLConnection) new URL(u).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(15000);
                BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) sb.append(line);
                reader.close();

                // Abaikan jika token sudah tidak mutakhir (mencegah race condition antar-tab)
                if (fetchToken != currentFetchToken.get()) {
                    return;
                }

                JSONObject res = new JSONObject(sb.toString());
                if (res.optBoolean("success")) {
                    JSONArray arr = res.optJSONArray("data");
                    JSONObject dataObj = res.optJSONObject("data");
                    if (arr == null && dataObj != null) {
                        arr = dataObj.optJSONArray("results");
                        if (arr == null) arr = dataObj.optJSONArray("items");
                    }
                    if (arr == null) arr = new JSONArray();

                    List<JSONObject> list = new ArrayList<>();
                    boolean safeMode = isSafeModeEnabled();
                    for (int i = 0; i < arr.length(); i++) {
                        JSONObject it = arr.getJSONObject(i);
                        if (safeMode && isAdultAnime(it)) {
                            continue;
                        }
                        list.add(it);
                    }

                    // TV: header "N judul" memakai total upstream (seluruh halaman) bila backend mengirimnya.
                    int upstreamTotal = dataObj != null && TvFocusHelper.isTv(MainActivity.this)
                            ? dataObj.optInt("total", 0) : 0;
                    final int count = Math.max(titleCount(dataObj, list), upstreamTotal);

                    int extractedTotalPages = 1;
                    boolean extractedHasNext = false;
                    boolean extractedHasPagingInfo = false;
                    if (dataObj != null) {
                        if (dataObj.has("total_pages")) {
                            extractedTotalPages = dataObj.optInt("total_pages", 1);
                            extractedHasPagingInfo = true;
                        }
                        if (dataObj.has("has_next")) {
                            extractedHasNext = dataObj.optBoolean("has_next", false);
                            extractedHasPagingInfo = true;
                        }
                    }
                    totalPages = extractedTotalPages;
                    hasNextPage = extractedHasNext;
                    hasPagingInfo = extractedHasPagingInfo;

                    if ("jadwal".equals(currentView)) {
                        if (dataObj != null) {
                            String curDay = dataObj.optString("current_day", "");
                            String dayName = dataObj.optString("day_name", "");
                            boolean isToday = dataObj.optBoolean("is_today", false);
                            if (!curDay.isEmpty()) currentScheduleActualDay = curDay;
                            runOnUiThread(() -> {
                                if (!dayName.isEmpty()) {
                                    tvSectionTitle.setText("Jadwal Rilis (" + dayName + (isToday ? " · Hari Ini" : "") + ")");
                                }
                                updateScheduleDayButtons();
                            });
                        }
                    }

                    if (canCache) {
                        tabDataCache.put(cacheKey, new TabCacheEntry(list, count, totalPages, hasNextPage, hasPagingInfo));
                    }

                    runOnUiThread(() -> {
                        if (fetchToken != currentFetchToken.get()) return;
                        renderAnimeData(list, count);
                        maybePrefetchNextPage();
                    });
                } else {
                    final String err = res.optString("error", "gagal memuat data");
                    runOnUiThread(() -> {
                        if (fetchToken != currentFetchToken.get()) return;
                        if (layoutLoadingState != null) layoutLoadingState.setVisibility(View.GONE);
                        if (pbLoading != null) pbLoading.setVisibility(View.GONE);
                        if (swipeRefreshLayout != null) swipeRefreshLayout.setRefreshing(false);
                        if (rvGrid != null) rvGrid.setAlpha(1.0f);
                        showCommandOutput("> tatap$ [ERROR] " + err, true);
                        if (adapter.getItemCount() == 0) {
                            if (layoutPagination != null) layoutPagination.setVisibility(View.GONE);
                            if (layoutEmptyState != null) {
                                layoutEmptyState.setVisibility(View.VISIBLE);
                                if (rvGrid != null) rvGrid.setVisibility(View.GONE);
                                tvEmptyTitle.setText("Gagal Memuat Data");
                                tvEmptyDesc.setText(err);
                            }
                        }
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (fetchToken != currentFetchToken.get()) return;
                    if (layoutLoadingState != null) layoutLoadingState.setVisibility(View.GONE);
                    if (pbLoading != null) pbLoading.setVisibility(View.GONE);
                    if (swipeRefreshLayout != null) swipeRefreshLayout.setRefreshing(false);
                    if (rvGrid != null) rvGrid.setAlpha(1.0f);
                    showCommandOutput("> tatap$ [ERROR] Gagal terhubung: " + e.getMessage(), true);
                    if (adapter.getItemCount() == 0) {
                        if (layoutPagination != null) layoutPagination.setVisibility(View.GONE);
                        if (layoutEmptyState != null) {
                            layoutEmptyState.setVisibility(View.VISIBLE);
                            if (rvGrid != null) rvGrid.setVisibility(View.GONE);
                            tvEmptyTitle.setText("Koneksi Terputus");
                            tvEmptyDesc.setText(e.getMessage());
                        }
                    }
                });
            }
        }).start();
    }

    /** Judul & endpoint untuk tab aktif di halaman tertentu. [0]=judul, [1]=endpoint tanpa safe_mode. */
    private String[] titleAndEndpointFor(int page) {
        String title;
        String endpoint;
        if ("musim".equals(currentView)) {
            title = "Tayang Musim Ini (Hal " + page + ")";
            endpoint = "/api/seasonal?which=now&page=" + page;
        } else if ("airing".equals(currentView)) {
            title = "Masih Tayang (Hal " + page + ")";
            endpoint = "/api/seasonal?which=airing&page=" + page;
        } else if ("katalog".equals(currentView)) {
            if (isCatalogFilterActive()) {
                StringBuilder ep = new StringBuilder("/api/browse?sort=").append(URLEncoder.encode(filterCatalogSort));
                if (!filterCatalogYear.isEmpty()) ep.append("&year=").append(URLEncoder.encode(filterCatalogYear));
                if (!filterCatalogSeason.isEmpty()) ep.append("&season=").append(URLEncoder.encode(filterCatalogSeason));
                if (!filterCatalogMonth.isEmpty()) ep.append("&month=").append(URLEncoder.encode(filterCatalogMonth));
                if (!filterCatalogType.isEmpty()) ep.append("&type=").append(URLEncoder.encode(filterCatalogType));
                if (!filterCatalogStatus.isEmpty()) ep.append("&status=").append(URLEncoder.encode(filterCatalogStatus));
                ep.append("&page=").append(page);
                endpoint = ep.toString();
                title = "Katalog Filter (Hal " + page + ")";
            } else {
                title = "Katalog Populer (Hal " + page + ")";
                endpoint = "/api/catalog?page=" + page;
            }
        } else if ("jadwal".equals(currentView)) {
            String dayLabel = getScheduleDayLabel(currentScheduleDay);
            title = "Jadwal Rilis (" + dayLabel + ")";
            endpoint = "/api/schedule?day=" + currentScheduleDay;
        } else if ("genre".equals(currentView)) {
            title = "Genre: " + currentGenre.toUpperCase().replace("-", " ") + " (Hal " + page + ")";
            endpoint = "/api/browse?genre=" + URLEncoder.encode(currentGenre) + "&page=" + page;
        } else if ("season_filter".equals(currentView)) {
            title = "Musim: " + currentSeasonName.toUpperCase() + " " + currentSeasonYear + " (Hal " + page + ")";
            endpoint = "/api/seasonal?season=" + URLEncoder.encode(currentSeasonName) + "&year=" + currentSeasonYear + "&page=" + page;
        } else if ("riwayat".equals(currentView)) {
            title = "Riwayat Tontonan";
            endpoint = "/api/history";
        } else if ("favorit".equals(currentView)) {
            title = "Anime Favorit";
            endpoint = "/api/bookmarks";
        } else {
            title = "Hasil Pencarian: " + currentSearchQuery + (page > 1 ? " (Hal " + page + ")" : "");
            endpoint = "/api/search?q=" + URLEncoder.encode(currentSearchQuery) + "&page=" + page + "&limit=24";
        }
        return new String[]{title, endpoint};
    }

    private static String withSafeMode(String endpoint, boolean safeModeActive) {
        return endpoint + (endpoint.contains("?") ? "&" : "?") + "safe_mode=" + (safeModeActive ? "1" : "0");
    }

    private String cacheKeyFor(int page, boolean safeModeActive) {
        return currentView + ":" + page + ":" + currentGenre + ":" + currentSeasonName + ":" + currentSeasonYear + ":" + currentScheduleDay + ":" + filterCatalogSort + ":" + filterCatalogYear + ":" + filterCatalogSeason + ":" + filterCatalogMonth + ":" + filterCatalogType + ":" + filterCatalogStatus + ":safe=" + (safeModeActive ? "1" : "0");
    }

    // Prefetch halaman berikutnya (data + poster) di latar setelah halaman aktif tampil,
    // supaya tombol "Berikutnya" langsung menampilkan isi dari tabDataCache tanpa menunggu.
    private final java.util.Set<String> prefetchInFlight = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<>());

    private void maybePrefetchNextPage() {
        if ("cari".equals(currentView) || "riwayat".equals(currentView) || "favorit".equals(currentView) || "jadwal".equals(currentView)) return;
        boolean canNext = hasPagingInfo ? (hasNextPage || totalPages > currentPage) : (adapter != null && adapter.getItemCount() > 0);
        if (!canNext) return;
        final int nextPage = currentPage + 1;
        final boolean safe = isSafeModeEnabled();
        final String key = cacheKeyFor(nextPage, safe);
        TabCacheEntry existing = tabDataCache.get(key);
        if ((existing != null && !existing.isExpired()) || !prefetchInFlight.add(key)) return;
        final String url = "http://127.0.0.1:8767" + withSafeMode(titleAndEndpointFor(nextPage)[1], safe);
        final android.content.Context appCtx = getApplicationContext();
        Thread t = new Thread(() -> {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setConnectTimeout(12000);
                conn.setReadTimeout(20000);
                StringBuilder sb = new StringBuilder();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                    String line;
                    while ((line = reader.readLine()) != null) sb.append(line);
                }
                JSONObject res = new JSONObject(sb.toString());
                if (!res.optBoolean("success")) return;
                JSONArray arr = res.optJSONArray("data");
                JSONObject dataObj = res.optJSONObject("data");
                if (arr == null && dataObj != null) {
                    arr = dataObj.optJSONArray("results");
                    if (arr == null) arr = dataObj.optJSONArray("items");
                }
                if (arr == null) return;
                List<JSONObject> list = new ArrayList<>();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject it = arr.getJSONObject(i);
                    if (safe && isAdultAnime(it)) continue;
                    list.add(it);
                }
                int tp = 1;
                boolean hn = false, hp = false;
                if (dataObj != null) {
                    if (dataObj.has("total_pages")) { tp = dataObj.optInt("total_pages", 1); hp = true; }
                    if (dataObj.has("has_next")) { hn = dataObj.optBoolean("has_next", false); hp = true; }
                }
                tabDataCache.put(key, new TabCacheEntry(list, titleCount(dataObj, list), tp, hn, hp));
                for (JSONObject it : list) {
                    ImageLoader.prefetch(appCtx, it.optString("poster", ""));
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
                prefetchInFlight.remove(key);
            }
        }, "TatapPrefetchPage");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /**
     * Jumlah judul untuk label "N judul": total seluruh halaman bila backend mengirim
     * {@code total} (Masih tayang), selain itu jumlah kartu di halaman ini tanpa baris header.
     */
    private static int titleCount(JSONObject dataObj, List<JSONObject> list) {
        if (dataObj != null && dataObj.has("seasonal_total") && dataObj.optInt("total", 0) > 0) {
            return dataObj.optInt("total", 0);
        }
        int n = 0;
        for (JSONObject it : list) {
            if (!it.optBoolean("is_header", false)) n++;
        }
        return n;
    }

    private void renderAnimeData(List<JSONObject> list, int count) {
        if (layoutLoadingState != null) layoutLoadingState.setVisibility(View.GONE);
        if (pbLoading != null) pbLoading.setVisibility(View.GONE);
        if (swipeRefreshLayout != null) swipeRefreshLayout.setRefreshing(false);
        if (rvGrid != null) rvGrid.setAlpha(1.0f);
        boolean koleksi = "riwayat".equals(currentView) || "favorit".equals(currentView);
        String ctx = tvBrowseChrome || phoneKit ? tvBrowseContext() : "";
        if (phoneKit && koleksi) ctx = "riwayat".equals(currentView) ? "riwayat tontonan" : "favorit";
        if (phoneKit && "jadwal".equals(currentView)) ctx = "tayang " + getScheduleDayLabel(currentScheduleDay).toLowerCase(java.util.Locale.ROOT);
        tvItemCount.setText(count + " judul" + (koleksi && count > 0 && TvFocusHelper.isTv(this) ? " · tahan OK untuk opsi" : "")
                + (ctx.isEmpty() ? "" : (phoneKit && koleksi ? " " : " · ") + ctx));
        adapter.setOptionsEnabled(koleksi);
        adapter.setData(list);
        boolean canNext;
        if (hasPagingInfo) {
            canNext = hasNextPage || (totalPages > currentPage);
        } else {
            canNext = list.size() >= 20;
        }
        if (list.isEmpty()) {
            canNext = false;
        }

        if (btnNextPage != null) {
            if (btnNextPage.hasFocus() && !canNext) {
                if (btnPrevPage != null && currentPage > 1) {
                    btnPrevPage.requestFocus();
                } else if (rvGrid != null) {
                    rvGrid.requestFocus();
                }
            }
            btnNextPage.setEnabled(canNext);
            btnNextPage.setAlpha(canNext ? 1.0f : 0.4f);
            if (TvFocusHelper.isTv(MainActivity.this)) {
                btnNextPage.setFocusable(canNext);
            }
        }
        if (btnPrevPage != null) {
            btnPrevPage.setEnabled(currentPage > 1);
            btnPrevPage.setAlpha(currentPage > 1 ? 1.0f : 0.4f);
            if (TvFocusHelper.isTv(MainActivity.this)) {
                btnPrevPage.setFocusable(currentPage > 1);
            }
        }
        if (tvPageIndicator != null) {
            if (totalPages > 1) {
                tvPageIndicator.setText("Hal " + currentPage + " / " + totalPages);
            } else {
                tvPageIndicator.setText("Hal " + currentPage);
            }
        }
        renderTvPageNumbers(canNext);

        if (list.isEmpty()) {
            if (layoutPagination != null && currentPage == 1) {
                layoutPagination.setVisibility(View.GONE);
            }
            if (layoutEmptyState != null) {
                layoutEmptyState.setVisibility(View.VISIBLE);
                if ("riwayat".equals(currentView)) {
                    tvEmptyTitle.setText("Belum Ada Riwayat Tontonan");
                    tvEmptyDesc.setText("Anime yang Anda tonton akan otomatis tercatat di sini.");
                } else if ("favorit".equals(currentView)) {
                    tvEmptyTitle.setText("Belum Ada Anime Favorit");
                    tvEmptyDesc.setText("Tandai anime favorit Anda dengan menekan tombol + Favorit pada halaman detail.");
                } else if ("jadwal".equals(currentView)) {
                    String dayLabel = getScheduleDayLabel(currentScheduleDay);
                    tvEmptyTitle.setText("Tidak Ada Jadwal Rilis");
                    tvEmptyDesc.setText("Tidak ada rilis anime untuk hari " + dayLabel + " yang tersedia di aplikasi.");
                } else {
                    tvEmptyTitle.setText("Tidak Ada Anime Ditemukan");
                    tvEmptyDesc.setText("Tidak ada judul anime yang cocok dengan filter atau pencarian ini.");
                }
            }
            if (rvGrid != null) rvGrid.setVisibility(View.GONE);
        } else {
            if (layoutPagination != null && !"riwayat".equals(currentView) && !"jadwal".equals(currentView) && !"favorit".equals(currentView)) {
                layoutPagination.setVisibility(View.VISIBLE);
            }
            if (layoutEmptyState != null) layoutEmptyState.setVisibility(View.GONE);
            if (rvGrid != null) {
                rvGrid.setVisibility(View.VISIBLE);
                if (!TvFocusHelper.isTv(MainActivity.this)) {
                    rvGrid.scheduleLayoutAnimation();
                }
                rvGrid.scrollToPosition(0);
                if (TvFocusHelper.isTv(MainActivity.this)) {
                    rvGrid.post(() -> {
                        RecyclerView.ViewHolder vh = rvGrid.findViewHolderForAdapterPosition(0);
                        if (vh != null && vh.itemView != null) {
                            vh.itemView.requestFocus();
                        } else {
                            rvGrid.requestFocus();
                        }
                    });
                }
            }
        }
    }

    // ---- Koleksi: hapus satu / beberapa judul dari Riwayat atau Favorit (ikut tersinkron).
    private static String collectionSlug(JSONObject o) {
        return o.optString("slug", o.optString("id", ""));
    }

    /** Opsi kartu (tombol titik tiga di HP, tahan OK di TV). */
    private void showCollectionOptions(JSONObject item) {
        final boolean hist = "riwayat".equals(currentView);
        if (!hist && !"favorit".equals(currentView)) return;
        if (collectionSlug(item).isEmpty()) return;
        String[] opts = {hist ? "Hapus dari riwayat" : "Hapus dari favorit", "Pilih beberapa untuk dihapus"};
        new AlertDialog.Builder(this)
                .setTitle(item.optString("title", collectionSlug(item)))
                .setItems(opts, (d, which) -> {
                    if (which == 0) {
                        java.util.List<JSONObject> one = new java.util.ArrayList<>();
                        one.add(item);
                        confirmRemoveCollection(one);
                    } else if (phoneKit) {
                        enterSelectionMode(item);
                    } else {
                        showCollectionPicker(item);
                    }
                })
                .setNegativeButton("Tutup", null)
                .show();
    }

    /** Daftar centang semua judul di tampilan ini; judul yang dibuka dari opsi sudah tercentang. */
    private void showCollectionPicker(JSONObject preselect) {
        final java.util.List<JSONObject> all = new java.util.ArrayList<>();
        for (JSONObject o : adapter.getItems()) if (!collectionSlug(o).isEmpty()) all.add(o);
        if (all.isEmpty()) return;
        String[] names = new String[all.size()];
        final boolean[] picked = new boolean[all.size()];
        String pre = preselect != null ? collectionSlug(preselect) : "";
        for (int i = 0; i < all.size(); i++) {
            names[i] = all.get(i).optString("title", collectionSlug(all.get(i)));
            picked[i] = collectionSlug(all.get(i)).equals(pre);
        }
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Pilih judul untuk dihapus")
                .setMultiChoiceItems(names, picked, (d, which, on) -> picked[which] = on)
                .setPositiveButton("Hapus", null)
                .setNeutralButton("Pilih semua", null)
                .setNegativeButton("Batal", null)
                .create();
        dlg.setOnShowListener(x -> {
            dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                boolean allOn = true;
                for (boolean b : picked) allOn &= b;
                for (int i = 0; i < picked.length; i++) {
                    picked[i] = !allOn;
                    dlg.getListView().setItemChecked(i, !allOn);
                }
            });
            dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                java.util.List<JSONObject> sel = new java.util.ArrayList<>();
                for (int i = 0; i < picked.length; i++) if (picked[i]) sel.add(all.get(i));
                if (sel.isEmpty()) {
                    Toast.makeText(this, "Belum ada judul yang dipilih", Toast.LENGTH_SHORT).show();
                    return;
                }
                dlg.dismiss();
                confirmRemoveCollection(sel);
            });
        });
        dlg.show();
    }

    private void confirmRemoveCollection(java.util.List<JSONObject> list) {
        final boolean hist = "riwayat".equals(currentView);
        String where = hist ? "riwayat" : "favorit";
        boolean one = list.size() == 1;
        new AlertDialog.Builder(this)
                .setTitle(one ? "Hapus dari " + where + "?" : "Hapus " + list.size() + " judul dari " + where + "?")
                .setMessage(one
                        ? list.get(0).optString("title", collectionSlug(list.get(0))) + (hist ? " hilang dari riwayat. Progres episode tetap tersimpan." : " hilang dari favorit.")
                        : "Juga terhapus di perangkat lain yang tersinkron.")
                .setPositiveButton("Hapus", (d, w) -> new Thread(() -> {
                    int ok = 0;
                    for (JSONObject o : list) {
                        try {
                            HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/"
                                    + (hist ? "history/" : "bookmarks/") + URLEncoder.encode(collectionSlug(o), "UTF-8").replace("+", "%20")).openConnection();
                            conn.setRequestMethod("DELETE");
                            conn.setConnectTimeout(3000);
                            if (conn.getResponseCode() < 300) ok++;
                            conn.disconnect();
                        } catch (Exception ignored) {}
                    }
                    final int done = ok;
                    runOnUiThread(() -> {
                        if (phoneKit) exitSelectionMode();
                        Toast.makeText(this, done + " judul dihapus dari " + where
                                + (done < list.size() ? " (" + (list.size() - done) + " gagal)" : ""), Toast.LENGTH_SHORT).show();
                        fetchData();
                    });
                }).start())
                .setNegativeButton("Batal", null)
                .show();
    }

    private void confirmAndClearHistory() {
        new AlertDialog.Builder(this)
                .setTitle("Hapus Riwayat?")
                .setMessage("Seluruh riwayat anime yang pernah Anda tonton akan dibersihkan.")
                .setPositiveButton("Hapus Semua", (d, w) -> clearWatchHistory())
                .setNegativeButton("Batal", null)
                .show();
    }

    private void clearWatchHistory() {
        showCommandOutput("> tatap$ Menghapus riwayat tontonan...", false);
        new Thread(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL("http://127.0.0.1:8767/api/history").openConnection();
                conn.setRequestMethod("DELETE");
                conn.setConnectTimeout(3000);
                conn.getResponseCode();
                conn.disconnect();

                getSharedPreferences("tatap_history", Context.MODE_PRIVATE).edit().clear().apply();

                runOnUiThread(() -> {
                    showCommandOutput("> tatap$ [OK] Seluruh riwayat tontonan berhasil dibersihkan", false);
                    if ("riwayat".equals(currentView)) {
                        fetchData();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> showCommandOutput("> tatap$ [ERROR] Gagal hapus riwayat: " + e.getMessage(), true));
            }
        }).start();
    }

    // Model & Adapter for Genre Dialog
    static class GenreItem {
        final String title;
        final String slug;
        GenreItem(String title, String slug) {
            this.title = title;
            this.slug = slug;
        }
    }

    interface OnGenreClickListener {
        void onGenreClick(String slug, String title);
    }

    static class GenreChipAdapter extends RecyclerView.Adapter<GenreChipAdapter.ViewHolder> {
        private final List<GenreItem> allGenres = new ArrayList<>();
        private final List<GenreItem> filteredList = new ArrayList<>();
        private final OnGenreClickListener listener;

        GenreChipAdapter(OnGenreClickListener listener) {
            this.listener = listener;
        }

        void setData(List<GenreItem> data) {
            allGenres.clear();
            filteredList.clear();
            if (data != null) {
                allGenres.addAll(data);
                filteredList.addAll(data);
            }
            notifyDataSetChanged();
        }

        void filter(String query) {
            filteredList.clear();
            if (query == null || query.trim().isEmpty()) {
                filteredList.addAll(allGenres);
            } else {
                String q = query.toLowerCase().trim();
                for (GenreItem item : allGenres) {
                    if (item.title.toLowerCase().contains(q) || item.slug.toLowerCase().contains(q)) {
                        filteredList.add(item);
                    }
                }
            }
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_genre_chip, parent, false);
            return new ViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            GenreItem item = filteredList.get(position);
            holder.tvName.setText(item.title);
            holder.itemView.setOnClickListener(v -> {
                if (listener != null) listener.onGenreClick(item.slug, item.title);
            });
        }

        @Override
        public int getItemCount() {
            return filteredList.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            TextView tvName;
            ViewHolder(@NonNull View itemView) {
                super(itemView);
                tvName = itemView.findViewById(R.id.tv_genre_name);
                TvFocusHelper.attachFocusScale(itemView, 1.08f, 4f);
            }
        }
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) {
            ImageLoader.trimMemory();
            if (TvFocusHelper.isTv(this)) {
                new Thread(() -> {
                    try {
                        Class<?> pyClass = Class.forName("com.chaquo.python.Python");
                        if ((Boolean) pyClass.getMethod("isStarted").invoke(null)) {
                            Object pyInstance = pyClass.getMethod("getInstance").invoke(null);
                            Object launcherMod = pyClass.getMethod("getModule", String.class).invoke(pyInstance, "server_launcher");
                            launcherMod.getClass().getMethod("callAttr", String.class, Object[].class).invoke(launcherMod, "trim_memory", new Object[]{});
                        }
                    } catch (Throwable ignored) {}
                }).start();
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        Palette.load(this);
        if (isFirstResume) {
            isFirstResume = false;
            return;
        }
        tabDataCache.remove("favorit_1");
        tabDataCache.remove("riwayat_1");
        if (tvHome != null && "beranda".equals(currentView)) {
            tvHome.load(true);
        } else if ("favorit".equals(currentView) || "riwayat".equals(currentView)) {
            fetchData();
        } else if (adapter != null) {
            adapter.notifyDataSetChanged();
        }
    }

    @Override
    protected void onDestroy() {
        if (tvHome != null) tvHome.release();
        if (tvSidebarAnimator != null) {
            tvSidebarAnimator.cancel();
            tvSidebarAnimator = null;
        }
        super.onDestroy();
    }
}
