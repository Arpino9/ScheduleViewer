# ScheduleViewer アニメ実績バッジ画面 実装段取り

作成: 2026-12-29（コードベース調査に基づく提案。読み取りのみ、変更なし）
仕様: spec-draft.md / 判定データ形式: mock-data.json（モック検証済み、完走48作品）

## 1. 現状マップ

### リポジトリ構成（Arpino9/ScheduleViewer、デフォルトブランチ master）
- `ScheduleViewer.Web/` — Blazor WebAssembly（.NET 9）。画面は実質 `Pages/Home.razor` 1枚（約1,300行、@code内包）＋ `Services/ScheduleViewerApiClient.cs`（753行）＋ `Models/`（DTO/record群）＋ `Components/`（LoadingState/ErrorState/EmptyState等の小部品）＋ `wwwroot/css/app.css`（31KB）
- `schedule-viewer-api/` — Spring Boot 3.3.5 / Java 21 のREST API。multi-module（domain / infrastructure / api）。`api/src/main/resources/static/` に旧静的フロント（index.html + app.js）も同居
- `ScheduleViewer.Domain/` `ScheduleViewer.Infrastructure/` `ScheduleViewer.WPF/` — 既存WPFデスクトップアプリ（移行元、維持中）
- テスト: `ScheduleViewer.Web.Tests/`（xUnit、bUnit系の描画テスト含む）、`ScheduleViewerTest/`（WPF側）、Java側は各モジュールの `src/test`（JUnit + Mockito）
- `_schedule-viewer-api/` — schedule-viewer-api の重複コピーらしきディレクトリがルートに存在（search_codeで二重ヒットする）。触らないのが無難
- `schedule-viewer-api/CLAUDE.md` にAPI構成・シート構成・作業履歴が詳しく書かれている。実装者（Codex含む）はまずこれを読むべき

### デプロイ / ワークフロー（.github/workflows/ 3本）
| ワークフロー | トリガー | 内容 |
|---|---|---|
| azure-static-web-apps-zealous-dune-09e3c0c10.yml | push/PR → master | ScheduleViewer.Web を Azure Static Web Apps へ。PRでプレビュー環境が作られる |
| master_schedule-viewer-api-arpino9.yml | push/PR（paths: schedule-viewer-api/**） | Maven build（**-DskipTests**）→ Azure Web App `schedule-viewer-api-arpino9` へJARデプロイ |
| dotnet-desktop.yml（.NET CI） | push/PR → **main** | windows-latest で dotnet build + test。ただし対象が main ブランチで、実運用は master のため**現状ほぼ発火していない可能性が高い** |

注意点:
- JavaテストはCIで実行されない（-DskipTests）。C#テストも上記の通り発火条件がずれている。つまり**テストはローカル（Windows PC）か手動実行が前提**で、PRの自動チェックは「Blazorがビルドできる（SWAプレビュー）」「Javaがコンパイルできる」程度
- Blazor側のAPI接続先は `wwwroot/appsettings.json` の ApiBaseUrl（既定 http://localhost:9080/）。Azure AD認証（MSAL）は設定で有効化可能。HttpClientタイムアウト20秒

### 既存のアニメ視聴履歴まわり
- タブ構成: Home.razor の `Tabs` 配列で5タブ（スケジュール / タスク / 健康 / 本 / アニメ）。`SelectTabAsync` でタブごとに遅延ロード。アニメタブは「選択日の視聴記録」表示で、全期間の一覧画面は無い
- アニメタブ描画: Home.razor 289〜337行付近。`animeItems`（List<AnimeRecord>）をカード表示。タイトル/各話サムネイル、話数、サブタイトル、概要、キャスト、放送日、公式/Wikipediaリンク
- PR #59/#60 の実装箇所: `ScheduleViewer.Web/Models/PixivDictionary.cs` / `NiconicoDictionary.cs`（タイトルから記事URLを生成する静的クラス）＋ Home.razor の media-links 内リンク。テストは `ScheduleViewer.Web.Tests/PixivDictionaryTests.cs` 等。PR #59/#60/#61/#62 ともマージ済み（2026-12-17〜28）
- データ取得: `ScheduleViewerApiClient.GetAnimeAsync(date)` が
  1. `GET api/calendar/anime?date=` でその日のアニメイベント取得
  2. イベントごとに並行して `api/anime?title=`（Annict検索）、`api/spreadsheet/thumbnail?title=`（作品サムネイル）、`api/spreadsheet/episode-thumbnail?title=`（各話サムネイル）を叩いて AnimeRecord に合成
  - タイトル正規化・話数抽出（`GetAnimeMatchTitle` / `GetPart` / `NormalizeAnimeTitle`）はこのクラス内にある。再利用可能

### データ取得経路（Java API側）
- カレンダー: `CalendarService`（infrastructure/google/calendar/）が起動時に `@PostConstruct` で全件取得→インメモリキャッシュ（`calendarEvents`）。トークン（token_Calendar）が無ければスキップ。`POST /api/calendar/reload` は202即時返却＋仮想スレッドで再読込。アニメ判定は `CalendarEventsEntity.isProgram()`＝説明に【視聴先】を含むこと。`findAnimeByDate(date)` は日付指定のみで、**全期間のアニメイベントを返すメソッドは無い**（search(q) はキーワード検索・上限なしに撤廃済み）
- Sheets: `SpreadsheetService`（infrastructure/google/spreadsheet/、404行）が「ゲーム＆CDリスト」（THUMB_SHEET_ID）を読み、4種の遅延ロードキャッシュを持つ: thumbnailCache（サムネイル B:C）、captionCache（取得(番組)）、episodeThumbnailCache（サムネイル(アニメ各話) A:B、名称→URLのMap）、achievementCache（実績シート、Steam実績画像用）。reload系エンドポイントでキャッシュ破棄
- AchievementImageUrl: `CalendarController.withAchievementImages()` が全カレンダーGET応答に、SpreadsheetService.findAchievementImage（Steam実績シート照合）の結果を付与する。Blazor側は ScheduleRecord.AchievementImageUrl として表示。**アニメ実績とは別物（Steam実績）**なので名前の混同に注意
- 認証: `GoogleAuthService.authorize()` は保存済みCredentialがあれば返し、無ければローカルでは対話的OAuth（LocalServerReceiver）を開始、Azure（Webコールバックモード）では例外を投げる。`SpreadsheetService.read()` は例外を握って空リストを返す
  - PR #56レビュー指摘の現状: CalendarController経由のGETは毎回 findAchievementImage を呼び、初回は achievementCache 構築で Sheets 読み込み（＝authorize）が走る。Azure上では未認証時に例外→read()が空リスト→キャッシュ空で応答は返る（ブロックはしない）。ローカル実行時は対話的OAuthが起動し得る。**実績バッジ用にシート全件を読む新エンドポイントを作る場合も同じ性質**なので、未認証時は空/エラーを明示的に返す設計にすること（hasToken("token_Sheets") で事前判定するのが既存パターン）

## 2. 実装案

### 推奨案: Java APIに集計エンドポイント新設 ＋ Blazorに新タブ
判定に必要な材料（カレンダー全件キャッシュ、シート各話キャッシュ）は両方ともJava API側に既にある。集計をAPI側で完結させ、Blazorは表示に専念するのが最も素直。

**Java側（schedule-viewer-api）**
1. `CalendarService` に全期間アニメイベント取得メソッド追加（例: `findAllAnime()`。calendarEvents から isProgram() でフィルタするだけ）
2. `SpreadsheetService` に集計用アクセサ追加: episodeThumbnailCache のキー集合（名称一覧）と thumbnailCache をそのまま公開するメソッド。現状は「タイトルで1件検索」しか無いので、全件取得口が要る
3. 新規 `AnimeAchievementService`（infrastructure、または api 配下）: 判定ロジック本体
   - カレンダーイベントから「作品名＋話数＋視聴日」をパース（タイトル末尾 第〇話、説明に【視聴先】。視聴先が dアニメストア 以外の扱いは未決定事項参照）
   - シート各話名称を同じ形式でパースし、作品ごとに登録話集合を作る
   - 名寄せ正規化: NFKC＋小文字化＋空白/アンダースコア除去（モック検証で有効だった方式。既存の normalizeAchievementText が近いので流用・拡張）。既知の別名（ZEXALⅡ⇔ZEXAL_II、恋する小惑星⇔恋する小惑星（アステロイド））は別名テーブルを定数で持つ
   - 完走判定（登録話集合 ⊆ 視聴済み話集合）、解除日（最後に欠けていた話の視聴日）、ステータス（見てる/一時中断3ヶ月/視聴中止1年/見たい/判定不能）、レアリティ（〜13 bronze / 14〜26 silver / 27〜49 gold / 50+ platinum）
   - 特殊実績13件（一気見、長編制覇、累計話数、完走作品数、年間完走、再視聴）
   - 応答形式は mock-data.json と同形（summary / works[] / achievements[]）にすると、モックで検証済みの表示仕様をそのまま移植できる
4. 新規コントローラー `AnimeAchievementController`: `GET /api/anime/achievements`。Sheets未認証時は hasToken 判定で 503 か空応答＋状態フラグを返す（対話的OAuthをGETで起動しない）。集計結果のキャッシュは、CalendarService/SpreadsheetService のキャッシュ世代に紐付けるか、単純に毎回集計（1,300件＋2,600行程度なら集計自体は軽い。シート読み込みは既存キャッシュに乗る）

**Blazor側（ScheduleViewer.Web）**
5. `Models/` に DTO追加（AnimeAchievementDto / WorkDto / AchievementDto 等、mock-data.json 対応）
6. `ScheduleViewerApiClient` に `GetAnimeAchievementsAsync()` 追加
7. Home.razor に新タブ「実績」追加: Tabs配列に1要素、SelectTabAsync に遅延ロード分岐、表示セクション追加。既存タブと同じく日付非依存（全期間）なので、selectedDate とは切り離す
   - バッジグリッド＋ステータス切替＋特殊実績リスト＋詳細モーダルは、Home.razor が既に1,300行あるため、**Components/ に分離するのが推奨**（例: `Components/AchievementBadgeGrid.razor`、`AchievementDetailDialog.razor`。Exercise系コンポーネントが分離の前例）。CSSは app.css に追記、またはコンポーネントCSS（ExerciseEditor.razor.css の前例あり）
   - 詳細モーダルに PixivDictionary/NiconicoDictionary リンクを再利用
8. 「全て再読込」ボタン（Reload()）に実績データの再取得も組み込むかは任意

**テスト**
- Java: 判定ロジックは純粋関数に寄せて JUnit テスト（SpreadsheetServiceTest の achievementMatches テストが前例。staticメソッド＋直接assert）。名寄せ・完走判定・ステータス境界（3ヶ月/1年）・特殊実績条件をモック検証の実例（バカテス13話、分割登録、邪神ちゃん第3話欠け等）で固定する
- C#: ScheduleViewer.Web.Tests に DTOデシリアライズ契約テスト（ScheduleViewerApiClientContractTests の前例）と、バッジ表示の描画テスト（ExerciseRenderingTests の前例）
- CIでテストが回らない現状（上記）があるので、テスト追加と合わせて dotnet-desktop.yml の対象ブランチ修正（main→master）と Java側 -DskipTests 解除を検討する価値あり。ただしこれは別PRに分けるのが安全

### 代替案A: Blazor側で集計
既存エンドポイントの組み合わせ（calendar/search 等）＋シート全件取得エンドポイントだけ新設し、判定はC#で書く。
- 利点: Java変更が最小。C#の方が岡島の手に馴染む可能性
- 欠点: カレンダー全件をブラウザに送ることになる（search は上限撤廃済みだが全イベント転送は重い）。名寄せ・判定をC#に新規実装し、将来WPF等で再利用しにくい。シート全件取得口は結局Java側に要る

### 代替案B: GAS/定期バッチで集計JSONを生成し、静的表示
既存GAS自動登録の延長で、集計結果をシートかDriveに書き出し、ScheduleViewerはそれを読むだけ。
- 利点: API変更ほぼなし
- 欠点: 鮮度がバッチ間隔に縛られる。判定ロジックがGASとモック検証コードに分散する。本実装としては筋が悪い

→ 推奨案（Java集計＋Blazor表示）を推す。材料が揃っている場所で集計するのが一番部品が少なく、mock-data.json の形をそのままAPI契約にできる。

## 3. 段取り（ステップ順）

1. **API契約の確定**: mock-data.json の形式をそのまま `GET /api/anime/achievements` の応答仕様として固定。未決定事項（下記）を先に潰す
2. **Java: 材料の取得口** — CalendarService.findAllAnime()、SpreadsheetService の全件アクセサ追加＋単体テスト
3. **Java: 判定サービス＋コントローラー** — AnimeAchievementService（純粋ロジック分離）＋ AnimeAchievementController＋JUnitテスト。ローカル起動（localhost:9080）で実データ応答を mock-data.json と突き合わせ（完走48作品等が一致するか）
4. **Blazor: DTO＋ApiClient＋実績タブ** — 表示実装。SWAのPRプレビューで見た目確認
5. **PR分割**: Java側PRとBlazor側PRを分ける（デプロイワークフローが別々で、paths条件も違うため）。Java PR → マージ・Azureデプロイ確認 → Blazor PR の順だと、プレビュー環境から本番APIを叩いて確認できる。逆順だとBlazorプレビューが404になる
6. **仕上げ**: Reload連携、CLAUDE.md へのエンドポイント追記、（任意）CIテスト実行の是正を別PRで

### 作業分担案
- **Museが実装する場合**: コネクタの push-files（snapshot push）でブランチにコミット→PR作成（call-tool、要承認）。制約: UTF-8テキストのみ・削除不可・ローカルgit履歴なし。Muse環境には dotnet SDK / Java が無いため**ローカルビルド・テスト実行はできない**。検証はActions（SWAプレビュー、Javaコンパイル）とCodex自動レビュー頼みになる。Java判定ロジックのようにテストで固めたい部分は、テストコードも一緒にpushして岡島のPCで実行してもらうか、CI是正PRを先に入れてActionsでテストを回す形が現実的
- **Codexに任せる場合**: 渡す仕様は「spec-draft.md の決定事項＋mock-data.json（API契約）＋本書の現状マップ＋schedule-viewer-api/CLAUDE.md を読むこと」を1つのIssue/PR説明にまとめる。Codexはブランチ作業＋自動レビューの既存運用（PR #59〜62の実績）があり、ローカルビルド環境も岡島のPC側にある。判定ロジックの正しさは「mock-data.json と同じ集計結果になること」を受け入れ条件に明記すると検証しやすい
- **規模感**: Java側 新規2〜3ファイル＋既存2ファイル小改修＋テスト1〜2ファイル、約600〜900行。Blazor側 新規DTO1〜2ファイル＋ApiClient追記＋Home.razor改修＋コンポーネント2ファイル＋CSS、約700〜1,000行。合計で中規模PR×2本程度

## 4. 未決定事項
1. 視聴先が dアニメストア 以外の記録（他サービス）を判定対象に含めるか。現行の isProgram() は【視聴先】の有無だけで、モック検証は dアニメストア マーカーで抽出した
2. 実績タブの置き場所: 独立タブ「実績」か、アニメタブ内の切替（日別/実績）か
3. Sheets未認証・カレンダー未読込時の表示（エラー表示か、認証パネルへの誘導か）。既存タブは ErrorState＋再試行ボタン方式
4. 集計キャッシュの鮮度: 毎回集計か、reload連動か。シートに話が追加された直後（GAS自動登録後）にバッジが未解除へ戻る挙動の見え方
5. 判定不能2作品（ステラのまほうOVA、ガヴリールドロップアウトOVA）と見たい17作品の表示位置（モックでは小セクション/タブ内）
6. 別名テーブル（ZEXALⅡ等）の持ち方: コード定数か、シート側に別名列を作るか
7. CI是正（dotnet-desktop.yml の main→master、Java -DskipTests 解除）を今回やるか別件にするか
8. 旧静的フロント（api/src/main/resources/static/）とWPFへの展開は対象外でよいか
