package id.tatap.app;

import android.content.Context;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class AnimeAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
    public static final int VIEW_TYPE_ANIME = 0;
    public static final int VIEW_TYPE_HEADER = 1;

    private final Context context;
    private final List<JSONObject> items = new ArrayList<>();

    /** HP: kartu poster Figma (item_anime_card_phone). TV tetap item_anime_card. */
    private final boolean phone;

    public AnimeAdapter(Context context) {
        this.context = context;
        this.phone = !TvFocusHelper.isTv(context);
    }

    // Mode pilih Koleksi di HP: ketuk kartu untuk memilih, bilah bawah menghapus yang terpilih.
    public interface OnSelectionChanged { void onSelectionChanged(int count); }
    private boolean selectionMode = false;
    private final java.util.LinkedHashSet<String> selected = new java.util.LinkedHashSet<>();
    private OnSelectionChanged selectionListener;
    public void setOnSelectionChanged(OnSelectionChanged l) { selectionListener = l; }
    public boolean isSelectionMode() { return selectionMode; }

    public void setSelectionMode(boolean on, JSONObject first) {
        selectionMode = on;
        selected.clear();
        if (on && first != null) selected.add(slugOf(first));
        notifyDataSetChanged();
        if (selectionListener != null) selectionListener.onSelectionChanged(selected.size());
    }

    public void selectAll() {
        for (JSONObject o : items) if (!o.optBoolean("is_header", false)) selected.add(slugOf(o));
        notifyDataSetChanged();
        if (selectionListener != null) selectionListener.onSelectionChanged(selected.size());
    }

    public List<JSONObject> getSelectedItems() {
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject o : items) if (selected.contains(slugOf(o))) out.add(o);
        return out;
    }

    private static String slugOf(JSONObject o) {
        String s = o.optString("id", "");
        return s.isEmpty() ? o.optString("slug", "") : s;
    }

    /** Opsi kartu di Koleksi (hapus / pilih beberapa): lewat tekan lama, atau tombol titik tiga di HP. */
    public interface OnItemOptions { void onOptions(JSONObject item); }
    private OnItemOptions options;
    private boolean optionsEnabled = false;
    public void setOnItemOptions(OnItemOptions l) { options = l; }
    /** Nyalakan hanya di Riwayat/Favorit. */
    public void setOptionsEnabled(boolean on) { optionsEnabled = on; }
    public List<JSONObject> getItems() { return new ArrayList<>(items); }

    /** Intent ke halaman detail untuk satu item (dipakai kartu dan hero beranda TV). */
    public static Intent detailIntent(Context context, JSONObject item) {
        String epsCounter = item.optString("eps_counter", "");
        boolean isFinished = item.optBoolean("is_finished", false);
        if (!isFinished && !epsCounter.isEmpty()) {
            String[] parts = epsCounter.split("/");
            if (parts.length == 2 && !parts[1].equals("?")) {
                try {
                    int cur = Integer.parseInt(parts[0].trim());
                    int tot = Integer.parseInt(parts[1].trim());
                    if (tot > 0 && cur >= tot) isFinished = true;
                } catch (Exception ignored) {}
            }
        }
        String badge = item.optString("badge", "");
        String rawStatus = item.optString("status", isFinished ? "finished" : (badge.equalsIgnoreCase("ONGOING") ? "releasing" : ""));
        String status = (isFinished && (rawStatus.isEmpty() || rawStatus.equalsIgnoreCase("releasing"))) ? "finished" : rawStatus;
        org.json.JSONArray genresArr = item.optJSONArray("genres");
        String itemSlug = item.optString("id", item.optString("slug", ""));
        if (itemSlug.isEmpty()) itemSlug = item.optString("slug", "");
        String rawMode = item.optString("mode", "sub");
        if (!"dub".equalsIgnoreCase(rawMode)) rawMode = "sub";

        Intent intent = new Intent(context, DetailActivity.class);
        intent.putExtra("slug", itemSlug);
        intent.putExtra("mode", rawMode);
        intent.putExtra("title", item.optString("title", "Tanpa Judul"));
        intent.putExtra("poster", item.optString("poster", ""));
        intent.putExtra("banner", item.optString("banner", ""));
        intent.putExtra("poster_hd", item.optString("poster_hd", ""));
        intent.putExtra("type", item.optString("type", ""));
        intent.putExtra("eps", item.optString("eps", ""));
        intent.putExtra("sub", item.optString("sub", ""));
        intent.putExtra("eps_counter", epsCounter);
        intent.putExtra("synopsis", item.optString("synopsis", ""));
        intent.putExtra("score", item.optDouble("score", 0.0));
        intent.putExtra("studio", item.optString("studio", ""));
        intent.putExtra("season", item.optString("season", ""));
        intent.putExtra("year", item.optString("year", ""));
        intent.putExtra("status", status);
        intent.putExtra("source", item.optString("source", ""));
        intent.putExtra("genres", genresArr != null ? genresArr.toString() : "");
        return intent;
    }

    // Mode kartu ringkas untuk baris horizontal beranda TV: lebar & tinggi poster tetap, meta disembunyikan.
    private int compactWidthPx = 0;
    private int compactPosterHeightPx = 0;

    // Gaya kartu Jelajah TV (desain KitsuneTV): poster bersih tanpa badge, judul satu baris,
    // meta mono "★ 8.7 · TV · 12 eps". Hanya dinyalakan MainActivity untuk tab Jelajah di TV.
    private boolean browseStyle = false;

    public void setBrowseStyle(boolean on) { browseStyle = on; }

    // Gaya kartu beranda Klasik TV (desain KitsuneTV): hanya chip episode di poster, judul satu baris,
    // dan untuk riwayat meta mono "sisa mm:ss" + garis progres tontonan. Dinyalakan TvHomeRows.
    private boolean klasikStyle = false;

    /** @return true bila nilainya berubah (pemanggil perlu menggambar ulang). */
    public boolean setKlasikStyle(boolean on) {
        if (klasikStyle == on) return false;
        klasikStyle = on;
        return true;
    }

    private static String mmss(long sec) {
        return String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
    }

    private static String browseMeta(double score, String type, String eps, String epsCounter, String year) {
        StringBuilder m = new StringBuilder("★ ").append(score > 0 ? String.format(Locale.US, "%.1f", score) : "—");
        if (!type.isEmpty()) m.append(" · ").append(type.toUpperCase(Locale.ROOT));
        if (!epsCounter.isEmpty()) m.append(" · ").append(epsCounter);
        else if (!eps.isEmpty() && !eps.equals("0")) m.append(" · ").append(eps).append(" eps");
        else if (!year.isEmpty()) m.append(" · ").append(year);
        return m.toString();
    }

    public void setCompactCard(int widthPx, int posterHeightPx) {
        compactWidthPx = widthPx;
        compactPosterHeightPx = posterHeightPx;
    }

    public void setData(List<JSONObject> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    public boolean isHeader(int position) {
        if (position >= 0 && position < items.size()) {
            JSONObject item = items.get(position);
            return item != null && item.optBoolean("is_header", false);
        }
        return false;
    }

    @Override
    public int getItemViewType(int position) {
        return isHeader(position) ? VIEW_TYPE_HEADER : VIEW_TYPE_ANIME;
    }

    @NonNull
    @Override
    public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        if (viewType == VIEW_TYPE_HEADER) {
            View view = LayoutInflater.from(context).inflate(R.layout.item_lane_header, parent, false);
            return new HeaderViewHolder(view);
        } else {
            View view = LayoutInflater.from(context).inflate(
                    phone ? R.layout.item_anime_card_phone : R.layout.item_anime_card, parent, false);
            AnimeViewHolder vh = new AnimeViewHolder(view);
            if (compactWidthPx > 0) {
                ViewGroup.LayoutParams lp = view.getLayoutParams();
                lp.width = compactWidthPx;
                view.setLayoutParams(lp);
                View posterBox = (View) vh.ivPoster.getParent();
                ViewGroup.LayoutParams plp = posterBox.getLayoutParams();
                plp.height = compactPosterHeightPx;
                posterBox.setLayoutParams(plp);
                if (posterBox instanceof RatioFrameLayout) ((RatioFrameLayout) posterBox).setFixedHeight(true);
                if (!phone) vh.tvMeta.setVisibility(View.GONE);
            }
            if (phone) {
                View posterBox = (View) vh.ivPoster.getParent();
                posterBox.setClipToOutline(true);
            }
            return vh;
        }
    }

    @Override
    public void onBindViewHolder(@NonNull RecyclerView.ViewHolder rawHolder, int position) {
        JSONObject item = items.get(position);
        if (rawHolder instanceof HeaderViewHolder) {
            HeaderViewHolder holder = (HeaderViewHolder) rawHolder;
            String headerTitle = item.optString("header_title", item.optString("title", "SEKSI ANIME"));
            String lane = item.optString("lane", "");
            holder.tvTitle.setText(headerTitle);
            // Total judul seluruh halaman dari backend (field tambahan, bisa belum ada)
            int laneTotal = item.optInt("total", -1);
            String totalSuffix = laneTotal >= 0 ? " · " + laneTotal + " judul" : "";

            if ("seasonal".equalsIgnoreCase(lane)) {
                // header_title backend berupa teks kapital lama; tetap dikirim untuk APK lama, di sini diganti judul seksi biasa (sama dengan web).
                holder.tvTitle.setText("Musiman");
                holder.tvSubtitle.setText("Musim ini" + totalSuffix);
                holder.tvTitle.setTextColor(Palette.text);
                holder.viewIndicator.setBackgroundColor(Palette.accent);
            } else if ("long_running".equalsIgnoreCase(lane)) {
                holder.tvTitle.setText("Serial panjang");
                holder.tvSubtitle.setText("Tayang panjang" + totalSuffix);
                holder.tvTitle.setTextColor(Palette.text);
                holder.viewIndicator.setBackgroundColor(Palette.textMuted);
            } else {
                holder.tvSubtitle.setText("");
                holder.tvTitle.setTextColor(Palette.text);
                holder.viewIndicator.setBackgroundColor(Palette.accent);
            }
            return;
        }

        AnimeViewHolder holder = (AnimeViewHolder) rawHolder;
        String title = item.optString("title", "Tanpa Judul");
        String poster = item.optString("poster", "");
        String sub = item.optString("sub", "");
        String type = item.optString("type", "");
        String eps = item.optString("eps", "");
        String epsCounter = item.optString("eps_counter", "");
        String slug = item.optString("id", item.optString("slug", ""));
        double score = item.optDouble("score", 0.0);
        String duration = item.optString("duration", "");
        String badge = item.optString("badge", "");
        boolean isFinished = item.optBoolean("is_finished", false);
        boolean isLongRunning = item.optBoolean("is_long_running", false);

        if (!isFinished && !epsCounter.isEmpty()) {
            String[] parts = epsCounter.split("/");
            if (parts.length == 2 && !parts[1].equals("?")) {
                try {
                    int cur = Integer.parseInt(parts[0].trim());
                    int tot = Integer.parseInt(parts[1].trim());
                    if (tot > 0 && cur >= tot) {
                        isFinished = true;
                    }
                } catch (Exception ignored) {}
            }
        }

        holder.tvTitle.setText(title);

        // Format Format/Type Badge (TV, Movie, ONA)
        if (!type.isEmpty()) {
            holder.tvBadgeType.setVisibility(View.VISIBLE);
            holder.tvBadgeType.setText(type.toUpperCase());
        } else {
            holder.tvBadgeType.setVisibility(View.GONE);
        }

        // Format Score Badge (8.5)
        if (score > 0) {
            holder.tvBadgeScore.setVisibility(View.VISIBLE);
            holder.tvBadgeScore.setText(String.format(Locale.US, "%.1f", score));
        } else {
            holder.tvBadgeScore.setVisibility(View.GONE);
        }

        int episode = item.optInt("episode", 0);
        String playedAt = item.optString("played_at", "");

        // Format Subtitle / Status / History Badge (Flat Full Anime Style)
        if (episode > 0 && item.optBoolean("new_episode", false)) {
            // Episode terakhir sudah selesai dan episode berikutnya sudah tayang.
            holder.tvBadgeEp.setText("Ep " + (episode + 1) + " baru");
            holder.tvBadgeEp.setBackgroundResource(R.drawable.bg_badge_sub);
            holder.tvBadgeEp.setTextColor(0xFF8FD6A4);
        } else if (episode > 0) {
            holder.tvBadgeEp.setText("Ep " + episode);
            holder.tvBadgeEp.setBackgroundResource(R.drawable.bg_badge_sub);
            holder.tvBadgeEp.setTextColor(Palette.accent);
        } else if ("TAMAT".equalsIgnoreCase(badge) || isFinished) {
            holder.tvBadgeEp.setText("Tamat");
            holder.tvBadgeEp.setBackgroundResource(R.drawable.bg_badge_tamat);
            holder.tvBadgeEp.setTextColor(0xFFFFFFFF);
        } else if ("SERIAL PANJANG".equalsIgnoreCase(badge) || isLongRunning) {
            if (!epsCounter.isEmpty()) {
                holder.tvBadgeEp.setText("Ep " + epsCounter);
            } else if (!eps.isEmpty() && !eps.equals("0")) {
                holder.tvBadgeEp.setText(eps + " ep");
            } else if (!sub.isEmpty()) {
                holder.tvBadgeEp.setText(sub);
            } else {
                holder.tvBadgeEp.setText("Serial");
            }
            holder.tvBadgeEp.setBackgroundResource(R.drawable.bg_badge_long);
            holder.tvBadgeEp.setTextColor(0xFFFFFFFF);
        } else if (!epsCounter.isEmpty()) {
            holder.tvBadgeEp.setText("Ep " + epsCounter);
            holder.tvBadgeEp.setBackgroundResource(R.drawable.bg_badge_sub);
            holder.tvBadgeEp.setTextColor(0xFFD6D3CD);
        } else if (!sub.isEmpty()) {
            holder.tvBadgeEp.setText(sub);
            holder.tvBadgeEp.setBackgroundResource(R.drawable.bg_badge_sub);
            holder.tvBadgeEp.setTextColor(0xFFD6D3CD);
        } else if (!eps.isEmpty() && !eps.equals("0")) {
            holder.tvBadgeEp.setText(eps + " ep");
            holder.tvBadgeEp.setBackgroundResource(R.drawable.bg_badge_sub);
            holder.tvBadgeEp.setTextColor(0xFFD6D3CD);
        } else {
            holder.tvBadgeEp.setText("Anime");
            holder.tvBadgeEp.setBackgroundResource(R.drawable.bg_badge_sub);
            holder.tvBadgeEp.setTextColor(0xFFD6D3CD);
        }

        // Garis progres episode: riwayat pakai episode/eps, katalog pakai eps_counter "7/12".
        if (holder.pbEpProgress != null) {
            int cur = episode, tot = 0;
            try { tot = Integer.parseInt(eps.trim()); } catch (Exception ignored) {}
            if (cur <= 0 && !epsCounter.isEmpty()) {
                String[] p = epsCounter.split("/");
                if (p.length == 2) {
                    try { cur = Integer.parseInt(p[0].trim()); tot = Integer.parseInt(p[1].trim()); } catch (Exception ignored) { cur = 0; }
                }
            }
            if (cur > 0 && cur < tot) { // tamat sudah ditandai badge, garis hanya untuk yang masih berjalan
                holder.pbEpProgress.setProgress((int) (1000L * Math.min(cur, tot) / tot));
                holder.pbEpProgress.setVisibility(View.VISIBLE);
            } else {
                holder.pbEpProgress.setVisibility(View.GONE);
            }
        }

        // Format Meta Info
        StringBuilder metaStr = new StringBuilder();
        String scheduleTime = item.optString("time", "");
        if (!playedAt.isEmpty()) {
            metaStr.append("Diputar: ").append(playedAt.length() >= 16 ? playedAt.substring(5, 16) : playedAt);
        } else if (!scheduleTime.isEmpty()) {
            metaStr.append(scheduleTime);
            if (!type.isEmpty()) {
                metaStr.append(" · ").append(type);
            }
        } else {
            String season = item.optString("season", "");
            String year = item.optString("year", "");
            if (!season.isEmpty()) {
                String sTxt = season;
                if (!year.isEmpty() && !sTxt.contains(year)) {
                    sTxt += " " + year;
                }
                metaStr.append(sTxt);
            } else if (!year.isEmpty()) {
                metaStr.append(year);
            }
            if (!epsCounter.isEmpty()) {
                if (metaStr.length() > 0) metaStr.append(" · ");
                metaStr.append("Ep ").append(epsCounter);
            } else if (!eps.isEmpty() && !eps.equals("0")) {
                if (metaStr.length() > 0) metaStr.append(" · ");
                metaStr.append(eps).append(" ep");
            }
            if (!duration.isEmpty()) {
                if (metaStr.length() > 0) metaStr.append(" · ");
                metaStr.append(duration);
            }
            if (metaStr.length() == 0 && !type.isEmpty()) {
                metaStr.append(type);
            }
        }
        holder.tvMeta.setText(metaStr.length() > 0 ? metaStr.toString() : "KitsuneTV");
        applyBrowseStyle(holder, browseStyle && playedAt.isEmpty() && scheduleTime.isEmpty()
                ? browseMeta(score, type, eps, epsCounter, item.optString("year", "")) : null);
        if (klasikStyle) {
            applyKlasikStyle(holder, item);
        } else if (compactWidthPx > 0) {
            holder.tvMeta.setVisibility(View.GONE);
        }

        // TV: cover extraLarge AniList bila ada (±460 px), cover "large" (±230 px) terlalu kecil untuk layar besar.
        // Riwayat hanya menyimpan cover "medium" (±100 px): naikkan ke "large" agar tidak buram di TV.
        String posterHd = item.optString("poster_hd", "");
        if (TvFocusHelper.isTv(context)) {
            if (!posterHd.isEmpty()) poster = posterHd;
            else poster = poster.replace("/cover/medium/", "/cover/large/").replace("/cover/small/", "/cover/large/");
        } else if (phone) {
            // Kisi 2 kolom HP: poster ±470 px, cover "medium" (±100 px) tampak buram.
            poster = poster.replace("/cover/medium/", "/cover/large/").replace("/cover/small/", "/cover/large/");
        }
        ImageLoader.load(poster, holder.ivPoster);

        String synopsis = item.optString("synopsis", "");
        String studio = item.optString("studio", "");
        String season = item.optString("season", "");
        String year = item.optString("year", "");
        String rawStatus = item.optString("status", isFinished ? "finished" : (badge.equalsIgnoreCase("ONGOING") ? "releasing" : ""));
        final String status = (isFinished && (rawStatus.isEmpty() || rawStatus.equalsIgnoreCase("releasing"))) ? "finished" : rawStatus;
        String source = item.optString("source", "");
        org.json.JSONArray genresArr = item.optJSONArray("genres");
        String genresStr = genresArr != null ? genresArr.toString() : "";

        boolean withOptions = options != null && optionsEnabled;
        if (withOptions) {
            holder.itemView.setOnLongClickListener(v -> { options.onOptions(item); return true; });
        } else {
            holder.itemView.setOnLongClickListener(null);
            holder.itemView.setLongClickable(false);
        }
        if (holder.ivMore != null) {
            boolean showMore = withOptions && !TvFocusHelper.isTv(context);
            holder.ivMore.setVisibility(showMore ? View.VISIBLE : View.GONE);
            holder.ivMore.setOnClickListener(showMore ? v -> options.onOptions(item) : null);
            if (showMore) holder.tvBadgeScore.setVisibility(View.GONE);
        }
        holder.itemView.setOnClickListener(v -> {
            HapticHelper.performClick(v);
            context.startActivity(detailIntent(context, item));
        });
        if (phone) applyPhoneStyle(holder, item);
    }

    private static String mmss2(long sec) {
        return String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60);
    }

    /**
     * Kartu HP (Figma Phone): badge hijau "Ep N baru" kiri atas, chip "Ep N" kiri bawah dan garis
     * progres untuk riwayat; meta mono "sisa 09:12", "08:30 WIB" atau "★ 8.7 · TV · 10 eps".
     */
    private void applyPhoneStyle(AnimeViewHolder h, JSONObject item) {
        h.tvBadgeType.setVisibility(View.GONE);
        h.tvBadgeScore.setVisibility(View.GONE);
        h.tvTitle.setMaxLines(2);
        ViewGroup.LayoutParams tlp = h.tvTitle.getLayoutParams();
        if (tlp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
            tlp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            h.tvTitle.setLayoutParams(tlp);
        }
        h.tvMeta.setVisibility(View.VISIBLE);
        h.tvMeta.setTypeface(android.graphics.Typeface.MONOSPACE);
        h.tvMeta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);

        int episode = item.optInt("episode", 0);
        boolean newEp = episode > 0 && item.optBoolean("new_episode", false);
        if (h.tvBadgeNew != null) {
            h.tvBadgeNew.setVisibility(newEp ? View.VISIBLE : View.GONE);
            if (newEp) h.tvBadgeNew.setText("Ep " + (episode + 1) + " baru");
        }
        h.tvBadgeEp.setBackgroundResource(R.drawable.bg_ph_badge_ep);
        h.tvBadgeEp.setTextColor(0xFFFFFFFF);
        h.tvBadgeEp.setVisibility(episode > 0 ? View.VISIBLE : View.GONE);
        if (episode > 0) h.tvBadgeEp.setText("Ep " + episode);

        long pos = item.optLong("progress", 0);
        long dur = item.optLong("duration", 0);
        boolean partial = pos > 0 && dur > pos;
        if (h.pbEpProgress != null) {
            h.pbEpProgress.setVisibility(partial ? View.VISIBLE : View.GONE);
            if (partial) h.pbEpProgress.setProgress((int) (1000L * pos / dur));
        }

        String time = item.optString("time", "");
        String meta;
        if (partial) {
            meta = "sisa " + mmss2(dur - pos);
        } else if (episode > 0 && (newEp || item.has("played_at"))) {
            // Hanya item Riwayat (punya played_at); kartu Jadwal juga membawa "episode".
            meta = newEp ? "episode baru" : "lanjutkan";
        } else if (!time.isEmpty()) {
            meta = time.matches("\\d{1,2}[:.]\\d{2}") ? time.replace('.', ':') + " WIB" : time;
        } else {
            // "★ 8.7 · TV · 10 eps"; tanpa skor cukup "TV · 10 eps".
            double sc = item.optDouble("score", 0);
            String type = item.optString("type", "").toUpperCase(Locale.ROOT);
            String eps = item.optString("eps", ""), cnt = item.optString("eps_counter", "");
            StringBuilder m = new StringBuilder();
            if (sc > 0) m.append("★ ").append(String.format(Locale.US, "%.1f", sc));
            // Kartu baris Beranda (108dp) terlalu sempit untuk tipe; cukup skor dan jumlah episode.
            boolean narrow = compactWidthPx > 0 && sc > 0;
            if (!type.isEmpty() && !narrow) m.append(m.length() > 0 ? " · " : "").append(type);
            if (!eps.isEmpty() && !"0".equals(eps) && !"?".equals(eps)) m.append(m.length() > 0 ? " · " : "").append(eps).append(" eps");
            else if (!cnt.isEmpty()) m.append(m.length() > 0 ? " · " : "").append("Ep ").append(cnt);
            meta = m.toString();
        }
        h.tvMeta.setText(meta);
        h.tvMeta.setVisibility(meta.isEmpty() ? View.GONE : View.VISIBLE);

        // Mode pilih Koleksi
        boolean sel = selectionMode && selected.contains(slugOf(item));
        if (h.ivSelect != null) {
            h.ivSelect.setVisibility(selectionMode ? View.VISIBLE : View.GONE);
            h.ivSelect.setImageResource(sel ? R.drawable.bg_ph_select_on : R.drawable.bg_ph_select_off);
        }
        if (h.vSelectRing != null) h.vSelectRing.setVisibility(sel ? View.VISIBLE : View.GONE);
        if (selectionMode) {
            if (h.ivMore != null) h.ivMore.setVisibility(View.GONE);
            h.itemView.setOnLongClickListener(null);
            h.itemView.setOnClickListener(v -> {
                HapticHelper.performTick(v);
                String s = slugOf(item);
                if (!selected.remove(s)) selected.add(s);
                int p = h.getBindingAdapterPosition();
                if (p != RecyclerView.NO_POSITION) notifyItemChanged(p);
                if (selectionListener != null) selectionListener.onSelectionChanged(selected.size());
            });
        }
    }

    /** Kartu Klasik TV. Dipanggil setelah applyBrowseStyle(null), jadi hanya menimpa yang berbeda. */
    private void applyKlasikStyle(AnimeViewHolder h, JSONObject item) {
        h.tvBadgeType.setVisibility(View.GONE);
        h.tvBadgeScore.setVisibility(View.GONE);
        h.tvTitle.setMaxLines(1);
        ViewGroup.LayoutParams lp = h.tvTitle.getLayoutParams();
        if (lp.height != ViewGroup.LayoutParams.WRAP_CONTENT) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            h.tvTitle.setLayoutParams(lp);
        }
        // Riwayat: progress (detik) dari /api/history, duration bila backend menyertakannya.
        long pos = item.optLong("progress", 0);
        long dur = item.optLong("duration", 0);
        String meta = null;
        if (pos > 0 && dur > pos) {
            meta = "sisa " + mmss(dur - pos);
            if (h.pbEpProgress != null) {
                h.pbEpProgress.setProgress((int) (1000L * pos / dur));
                h.pbEpProgress.setVisibility(View.VISIBLE);
            }
        } else if (pos > 0) {
            meta = "di " + mmss(pos);
        }
        if (meta == null) {
            h.tvMeta.setVisibility(View.GONE);
            return;
        }
        h.tvMeta.setVisibility(View.VISIBLE);
        h.tvMeta.setText(meta);
        h.tvMeta.setTypeface(android.graphics.Typeface.MONOSPACE);
        h.tvMeta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11);
    }

    /** browseMeta != null: gaya Jelajah TV; null: kembalikan kartu biasa (holder bisa didaur ulang). */
    private void applyBrowseStyle(AnimeViewHolder h, String browseMeta) {
        boolean on = browseMeta != null;
        if (on) {
            h.tvBadgeType.setVisibility(View.GONE);
            h.tvBadgeScore.setVisibility(View.GONE);
            h.tvBadgeEp.setVisibility(View.GONE);
            if (h.pbEpProgress != null) h.pbEpProgress.setVisibility(View.GONE);
            h.tvMeta.setText(browseMeta);
        } else {
            h.tvBadgeEp.setVisibility(View.VISIBLE);
        }
        // Desain Jelajah TV: poster + teks tanpa latar & garis kartu (cincin fokus tetap ada).
        if (h.itemView instanceof com.google.android.material.card.MaterialCardView && TvFocusHelper.isTv(context)) {
            com.google.android.material.card.MaterialCardView c = (com.google.android.material.card.MaterialCardView) h.itemView;
            c.setTag(R.id.tag_frameless, on);
            c.setCardBackgroundColor(on ? android.content.res.ColorStateList.valueOf(android.graphics.Color.TRANSPARENT)
                    : androidx.core.content.ContextCompat.getColorStateList(context, R.color.bg_surface));
            if (!c.hasFocus()) c.setStrokeColor(on ? android.graphics.Color.TRANSPARENT : Palette.border);
        }
        h.tvTitle.setMaxLines(on ? 1 : 2);
        ViewGroup.LayoutParams lp = h.tvTitle.getLayoutParams();
        int want = on ? ViewGroup.LayoutParams.WRAP_CONTENT
                : context.getResources().getDimensionPixelSize(R.dimen.tv_card_title_height);
        if (lp.height != want) {
            lp.height = want;
            h.tvTitle.setLayoutParams(lp);
        }
        h.tvMeta.setTypeface(on ? android.graphics.Typeface.MONOSPACE : android.graphics.Typeface.SANS_SERIF);
        h.tvMeta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, on
                ? android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 11, context.getResources().getDisplayMetrics())
                : context.getResources().getDimension(R.dimen.text_caption));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    public static class HeaderViewHolder extends RecyclerView.ViewHolder {
        View viewIndicator;
        TextView tvTitle, tvSubtitle;

        public HeaderViewHolder(@NonNull View itemView) {
            super(itemView);
            viewIndicator = itemView.findViewById(R.id.view_lane_indicator);
            tvTitle = itemView.findViewById(R.id.tv_lane_title);
            tvSubtitle = itemView.findViewById(R.id.tv_lane_subtitle);
            itemView.setFocusable(false);
        }
    }

    public static class AnimeViewHolder extends RecyclerView.ViewHolder {
        ImageView ivPoster;
        TextView tvTitle, tvMeta, tvBadgeEp, tvBadgeScore, tvBadgeType;
        ImageView ivMore, ivSelect;
        TextView tvBadgeNew;
        View vSelectRing;
        android.widget.ProgressBar pbEpProgress;

        public AnimeViewHolder(@NonNull View itemView) {
            super(itemView);
            ivPoster = itemView.findViewById(R.id.iv_poster);
            tvTitle = itemView.findViewById(R.id.tv_title);
            tvMeta = itemView.findViewById(R.id.tv_meta);
            tvBadgeEp = itemView.findViewById(R.id.tv_badge_ep);
            tvBadgeScore = itemView.findViewById(R.id.tv_badge_score);
            tvBadgeType = itemView.findViewById(R.id.tv_badge_type);
            pbEpProgress = itemView.findViewById(R.id.pb_ep_progress);
            ivMore = itemView.findViewById(R.id.iv_more);
            ivSelect = itemView.findViewById(R.id.iv_select);
            tvBadgeNew = itemView.findViewById(R.id.tv_badge_new);
            vSelectRing = itemView.findViewById(R.id.v_select_ring);

            if (itemView instanceof com.google.android.material.card.MaterialCardView) {
                TvFocusHelper.attachCardFocus((com.google.android.material.card.MaterialCardView) itemView);
            } else {
                TvFocusHelper.attachFocusScale(itemView, 1.06f, 8f);
            }
        }
    }
}
