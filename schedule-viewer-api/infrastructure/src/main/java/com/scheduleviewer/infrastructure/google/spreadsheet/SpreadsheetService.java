package com.scheduleviewer.infrastructure.google.spreadsheet;

import com.google.api.services.sheets.v4.Sheets;
import com.google.api.services.sheets.v4.SheetsScopes;
import com.google.api.services.sheets.v4.model.ValueRange;
import com.scheduleviewer.infrastructure.google.GoogleAuthService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Google Spreadsheet 読み込みサービス
 * <p>.NET版の SheetReader に相当</p>
 */
@Service
public class SpreadsheetService {

    private static final Logger log = LoggerFactory.getLogger(SpreadsheetService.class);
    private static final List<String> SCOPES = List.of(SheetsScopes.SPREADSHEETS);

    /** Tasks一覧スプレッドシートID */
    public static final String TASK_SHEET_ID  = "1tc5uFTh09PBVVnV2OYmGZ3svY6C-6SwCAF6KIUO8l9c";

    /** サムネイル一覧スプレッドシートID */
    public static final String THUMB_SHEET_ID = "191fTeVKET2K5yZ6trFewRV3_8GJ80s8qC92-NtgNvv0";

    private final GoogleAuthService authService;

    /** タイトル→サムネイルURLの遅延ロードキャッシュ */
    private record Thumbnails(Map<String, String> all, Map<String, String> programs) {}
    private volatile Thumbnails thumbnailCache;

    /** タイトル→概要の遅延ロードキャッシュ */
    private volatile Map<String, String> captionCache = null;

    /** タイトル→各話サムネイルURLの遅延ロードキャッシュ */
    private volatile Map<String, String> episodeThumbnailCache = null;

    /** ゲームタイトル・実績名・画像URLのキャッシュ */
    private volatile List<AchievementRow> achievementCache = null;

    public SpreadsheetService(GoogleAuthService authService) {
        this.authService = authService;
    }

    /**
     * スプレッドシートの指定範囲を読み込む
     *
     * @param sheetId    スプレッドシートID
     * @param sheetRange 範囲 (例: "タスク一覧!A:B")
     * @return セルの値リスト
     */
    /** OAuth認証URLを取得する。認証済みの場合は null を返す。 */
    public String getAuthUrl() throws Exception {
        return getAuthUrl(false);
    }

    /** OAuth認証URLを取得し、必要に応じて保存済みCredentialを置き換える。 */
    public String getAuthUrl(boolean forceReauthorization) throws Exception {
        return authService.startAuthFlowAndGetUrl(
                SCOPES, "token_Sheets", null, forceReauthorization);
    }

    public List<List<Object>> read(String sheetId, String sheetRange) {
        return read(sheetId, sheetRange, true);
    }

    private List<List<Object>> read(String sheetId, String sheetRange, boolean interactive) {
        try {
            var credential = interactive ? authService.authorize(SCOPES, "token_Sheets")
                    : authService.loadCredential(SCOPES, "token_Sheets");
            if (credential == null) return Collections.emptyList();
            var service = new Sheets.Builder(
                    authService.newTransport(),
                    authService.getJsonFactory(),
                    credential)
                    .setApplicationName(authService.getApplicationName())
                    .build();

            var response = service.spreadsheets().values()
                    .get(sheetId, sheetRange)
                    .execute();

            var values = response.getValues();
            if (values == null) return Collections.emptyList();

            // List<List<Object>> に変換
            return values.stream()
                    .map(row -> (List<Object>) row)
                    .toList();

        } catch (Exception e) {
            log.error("スプレッドシート読み込み失敗: sheetId={}, range={}", sheetId, sheetRange, e);
            return Collections.emptyList();
        }
    }

    /** Tasks一覧を読み込む */
    public List<List<Object>> readTasks() {
        return read(TASK_SHEET_ID, "タスク一覧!A:B");
    }

    /** サムネイル一覧を読み込む (A=ジャンル, B=タイトル, C=画像URL) */
    public List<List<Object>> readThumbnails() {
        return read(THUMB_SHEET_ID, "サムネイル!A:C", false);
    }

    /**
     * タイトルでサムネイルURLを検索する (部分一致、遅延ロード)
     * @return 画像URL。見つからなければ null
     */
    public String findThumbnailByTitle(String title) {
        return searchByTitle(thumbnails().all(), title);
    }

    public Map<String, String> animeTitleImages() {
        return thumbnails().programs();
    }

    private synchronized Thumbnails thumbnails() {
        if (thumbnailCache != null) return thumbnailCache;
        var all = new HashMap<String, String>();
        var programs = new HashMap<String, String>();
        for (var row : readThumbnails()) {
            if (row.size() < 3 || row.get(1) == null || row.get(2) == null) continue;
            String name = row.get(1).toString().trim();
            String url = row.get(2).toString().trim();
            all.put(name, url);
            if ("番組".equals(row.get(0))) programs.put(name, url);
        }
        var result = new Thumbnails(Map.copyOf(all), Map.copyOf(programs));
        if (!all.isEmpty()) thumbnailCache = result;
        return result;
    }

    /** サムネイルキャッシュを破棄して再読み込みさせる */
    public synchronized void reloadThumbnails() {
        thumbnailCache = null;
    }

    /** 取得(番組)シートを読み込む */
    public List<List<Object>> readAnimePrograms() {
        return read(THUMB_SHEET_ID, "'取得(番組)'!A:Z");
    }

    /**
     * タイトルで概要を検索する (ヘッダー行からタイトル列・概要列を自動検出、遅延ロード)
     * @return 概要テキスト。見つからなければ null
     */
    public String findCaptionByTitle(String title) {
        if (captionCache == null) {
            synchronized (this) {
                if (captionCache == null) {
                    captionCache = loadCaptionCache();
                }
            }
        }
        return searchByTitle(captionCache, title);
    }

    private Map<String, String> loadCaptionCache() {
        var rows = readAnimePrograms();
        if (rows.isEmpty()) return Collections.emptyMap();

        // 1行目をヘッダーとしてタイトル列・概要列のインデックスを特定
        var headers = rows.get(0);
        int titleIdx   = -1;
        int captionIdx = -1;
        for (int i = 0; i < headers.size(); i++) {
            String h = headers.get(i).toString().trim();
            if (h.equals("タイトル"))  titleIdx   = i;
            if (h.equals("概要"))      captionIdx = i;
        }
        if (titleIdx < 0 || captionIdx < 0) {
            log.warn("取得(番組)シートでタイトル列または概要列が見つかりません headers={}", headers);
            return Collections.emptyMap();
        }

        Map<String, String> cache = new ConcurrentHashMap<>();
        final int ti = titleIdx, ci = captionIdx;
        for (int r = 1; r < rows.size(); r++) {
            var row = rows.get(r);
            if (row.size() > ti && row.size() > ci
                    && row.get(ti) != null && row.get(ci) != null) {
                String t = row.get(ti).toString().trim();
                String c = row.get(ci).toString().trim();
                if (!t.isEmpty() && !c.isEmpty()) cache.put(t, c);
            }
        }
        log.info("概要キャッシュ構築: {}件", cache.size());
        return cache;
    }

    /** 概要キャッシュを破棄して再読み込みさせる */
    public void reloadCaptions() {
        captionCache = null;
    }

    /** 各話サムネイルシートを読み込む (A=名称, B=URL) */
    public List<List<Object>> readEpisodeThumbnails() {
        return read(THUMB_SHEET_ID, "'サムネイル(アニメ各話)'!A:B", false);
    }

    /**
     * タイトルで各話サムネイルURLを検索する (完全一致優先、遅延ロード)
     * @return 画像URL。見つからなければ null
     */
    public String findEpisodeThumbnailByTitle(String title) {
        return searchByTitle(episodeThumbnails(), title);
    }

    public java.util.Set<String> episodeNames() {
        return episodeThumbnails().keySet();
    }

    private synchronized Map<String, String> episodeThumbnails() {
        if (episodeThumbnailCache != null) return episodeThumbnailCache;
        var cache = new HashMap<String, String>();
        var rows = readEpisodeThumbnails();
        // URL未設定でも登録済みの話として集計する。
        for (int i = 1; i < rows.size(); i++) {
            var row = rows.get(i);
            if (row.isEmpty() || row.get(0) == null) continue;
            String key = row.get(0).toString().trim();
            String url = row.size() > 1 && row.get(1) != null ? row.get(1).toString().trim() : "";
            if (!key.isEmpty() && (!url.isEmpty() || !cache.containsKey(key))) cache.put(key, url);
        }
        if (cache.isEmpty()) return Map.of();
        episodeThumbnailCache = Map.copyOf(cache);
        return episodeThumbnailCache;
    }

    /** 各話サムネイルキャッシュを破棄して再読み込みさせる */
    public synchronized void reloadEpisodeThumbnails() {
        episodeThumbnailCache = null;
    }

    /** 実績シートを読み込む (A=ゲームタイトル, B=実績名, C=画像URL) */
    public List<List<Object>> readAchievements() {
        return read(THUMB_SHEET_ID, "実績!A:C", false);
    }

    /**
     * イベント題名と詳細の両方に一致するSteam実績画像を取得する。
     * シート側またはカレンダー側に括弧の閉じ忘れがあっても照合できるよう、
     * 括弧を除去してから部分一致させる。
     */
    public String findAchievementImage(String eventTitle, String eventDescription) {
        return findAchievement(eventTitle, eventDescription).map(Achievement::imageUrl).orElse(null);
    }

    public Optional<Achievement> findAchievement(String eventTitle, String eventDescription) {
        if (eventDescription == null || eventDescription.isBlank()) return Optional.empty();
        var rows = achievementCache;
        if (rows == null) {
            synchronized (this) {
                rows = achievementCache;
                if (rows == null) achievementCache = rows = loadAchievementCache();
            }
        }
        String title = normalizeAchievementText(eventTitle);
        String description = normalizeAchievementText(eventDescription);
        for (var row : rows) {
            if (row.matches(title, description)) return Optional.of(row.value());
            // 件名が欠落した場合は、先頭に明記されたゲーム名だけを表示する。
            if (title.isEmpty() && eventDescription.stripLeading().startsWith("【" + row.value().gameTitle() + "】"))
                return Optional.of(new Achievement(row.value().gameTitle(), null, null));
        }
        return Optional.empty();
    }

    private List<AchievementRow> loadAchievementCache() {
        var rows = readAchievements();
        if (rows.size() <= 1) return Collections.emptyList();

        List<AchievementRow> cache = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            var row = rows.get(i);
            if (row.size() < 2 || row.get(0) == null || row.get(1) == null) {
                continue;
            }

            String gameTitle = row.get(0).toString().trim();
            String achievementName = row.get(1).toString().trim();
            String imageUrl = row.size() > 2 && row.get(2) != null ? row.get(2).toString().trim() : "";
            if (!gameTitle.isEmpty() && !achievementName.isEmpty()) {
                cache.add(new AchievementRow(new Achievement(gameTitle, achievementName, imageUrl.isEmpty() ? null : imageUrl)));
            }
        }
        log.info("Steam実績画像キャッシュ構築: {}件", cache.size());
        return List.copyOf(cache);
    }

    /** Steam実績画像キャッシュを破棄して再読み込みさせる */
    public void reloadAchievements() {
        achievementCache = null;
    }

    static boolean achievementMatches(
            String eventTitle,
            String eventDescription,
            String gameTitle,
            String achievementName) {
        return new AchievementRow(new Achievement(gameTitle, achievementName, null))
                .matches(normalizeAchievementText(eventTitle), normalizeAchievementText(eventDescription));
    }

    private static String normalizeAchievementText(String value) {
        if (value == null) return "";
        return Normalizer.normalize(value, Normalizer.Form.NFKC)
                .replace('_', ' ')
                .replaceAll("[\\[\\]【】()（）]", "")
                .replaceAll("\\s+", " ")
                .trim()
                .toLowerCase(Locale.ROOT);
    }

    public record Achievement(String gameTitle, String achievementName, String imageUrl) {}

    // 月別集計でイベントごとにシート全件を再正規化しない。
    private record AchievementRow(Achievement value, String game, String name) {
        AchievementRow(Achievement value) {
            this(value, normalizeAchievementText(value.gameTitle()), normalizeAchievementText(value.achievementName()));
        }

        boolean matches(String title, String description) {
            return !game.isEmpty() && !name.isEmpty() && title.contains(name) && description.contains(game);
        }
    }

    /**
     * 「登録(番組)」シートに1行追加する。
     * ヘッダー行の列名を自動検出し、対応する列にデータをマッピングする。
     * ヘッダーが存在しない場合は 日付/タイトル/話数/サブタイトル/視聴先/概要 の順で追記する。
     */
    public void appendAnimeToRegisterSheet(String date, String title, int episode,
                                            String subtitle, String service, String summary) throws Exception {
        var credential = authService.authorize(SCOPES, "token_Sheets");
        var sheetsService = new Sheets.Builder(
                authService.newTransport(),
                authService.getJsonFactory(),
                credential)
                .setApplicationName(authService.getApplicationName())
                .build();

        // ヘッダー行を読んで列インデックスを検出
        var headerResp = sheetsService.spreadsheets().values()
                .get(THUMB_SHEET_ID, "'取得(番組)'!1:1")
                .execute();
        var headerValues = headerResp.getValues();

        List<Object> row;

        String fullTitle = title + " 第" + episode + "話";

        if (headerValues == null || headerValues.isEmpty()) {
            // ヘッダーなし: デフォルト順で追記
            row = List.of(date, fullTitle, subtitle, service, summary);
        } else {
            // ヘッダーあり: 列名でマッピング
            var headers = headerValues.get(0);
            Map<String, Integer> colIdx = new HashMap<>();
            for (int i = 0; i < headers.size(); i++) {
                colIdx.put(headers.get(i).toString().trim(), i);
            }
            int maxCol = colIdx.values().stream().mapToInt(i -> i).max().orElse(5) + 1;
            row = new ArrayList<>(Collections.nCopies(maxCol, ""));

            setCell(row, colIdx, "日付",         date);
            setCell(row, colIdx, "視聴日",        date);
            setCell(row, colIdx, "タイトル",      fullTitle);  // "シリーズ 第X話" 形式
            setCell(row, colIdx, "サブタイトル",  subtitle);
            setCell(row, colIdx, "視聴先",        service);
            setCell(row, colIdx, "概要",          summary);
        }

        var body = new ValueRange().setValues(List.of(row));
        sheetsService.spreadsheets().values()
                .append(THUMB_SHEET_ID, "'取得(番組)'!A:Z", body)
                .setValueInputOption("USER_ENTERED")
                .execute();

        log.info("登録(番組)シートに追記: date={}, title={} 第{}話", date, title, episode);
    }

    private static void setCell(List<Object> row, Map<String, Integer> colIdx, String colName, Object value) {
        Integer idx = colIdx.get(colName);
        if (idx != null && idx < row.size()) {
            row.set(idx, value);
        }
    }

    /** 完全一致 → 前方一致 → 部分一致の順で検索する共通ロジック。_ / 全角スペース / 半角スペースは同一視する */
    private String searchByTitle(Map<String, String> cache, String title) {
        String norm = normalizeTitle(title);
        return cache.entrySet().stream()
                .filter(e -> normalizeTitle(e.getKey()).equals(norm))
                .map(Map.Entry::getValue)
                .findFirst()
                .or(() -> cache.entrySet().stream()
                        .filter(e -> { String k = normalizeTitle(e.getKey());
                                       return k.startsWith(norm) || norm.startsWith(k); })
                        .map(Map.Entry::getValue)
                        .findFirst())
                .or(() -> cache.entrySet().stream()
                        .filter(e -> { String k = normalizeTitle(e.getKey());
                                       return k.contains(norm) || norm.contains(k); })
                        .map(Map.Entry::getValue)
                        .findFirst())
                .orElse(null);
    }

    /** _ と全角スペースを半角スペースに統一する */
    private static String normalizeTitle(String s) {
        return s.replace('_', ' ').replace('\u3000', ' ');
    }
}
