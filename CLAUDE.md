# CLAUDE.md

## Build

```bash
./gradlew :app:compileDebugKotlin   # Kotlin-Compile-Check
./gradlew assembleDebug             # Debug-APK
./gradlew assembleRelease           # Release-APK
./gradlew installDebug              # Bauen + installieren
./gradlew test                      # Unit-Tests
./gradlew connectedDebugAndroidTest # Instrumentation-Tests
./gradlew lint && ./gradlew clean
```

Gezielte PDF-Tests:
```bash
./gradlew testDebugUnitTest --tests "info.meuse24.pdf_scanner.util.PdfEditorTest" --tests "info.meuse24.pdf_scanner.util.PdfEditorRealIntegrationTest"
./gradlew --% connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=info.meuse24.pdf_scanner.ImportAndPdfEditorInstrumentedTest
./gradlew --% connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=info.meuse24.pdf_scanner.util.SearchableAndRoundTripInstrumentedTest
```

Build-Umgebung: Android Studio Meerkat+, JDK 17+, `compileSdk 37`, Gradle 9.6.0, Java/Kotlin toolchain 11.
Release-Signierung optional (`keystore.properties` + JKS); CI läuft ohne Keystore.

ADB: `C:/Users/guent/AppData/Local/Android/Sdk/platform-tools/adb.exe`
```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n info.meuse24.pdf_scanner/.MainActivity
```

Hilt-Cache-Workaround (fehlende generierte Klassen): `./gradlew installDebug --no-build-cache --rerun-tasks`

## Projekt

**App:** M24 PDF-Scanner („PDF Scan") | **Paket:** `info.meuse24.pdf_scanner` | **Min SDK:** 29 | **Target SDK:** 36 | **Version:** 2.8.4 (Code 20)

### Schichtübersicht

**`domain/model/`** — führende, frameworkfreie Modelle: `Document`, `Folder`, `BusinessCard`, `PdfMetadata`, `PdfPageSetup`, persistente Settings (`AppSettings`, `AppSortOrder`, `ThemeMode`) und OCR-Domain-Typen (`OcrPipelineStatus`, `OcrResultStats`, `OcrUsage`, `OcrScript`, `OcrThresholds`, `OcrQuality`).

**`domain/gateway/`** — frameworkfreie Ports für externe Dienste und Plattformzugriff: Dispatcher, Resources, Storage, Downloads, Dokumentdateien, Searchable-PDF, OCR-Text-Extraktion, QR-Scanning und Review-Prompt-Policy. Implementierungen liegen außerhalb der Domain.

**`domain/common/`** — pure Kotlin-Helper wie Page-Range-Normalisierung, eindeutige Dateinamen, lokale IPv4-Auswahl (`LocalNetworkAddress`) und die PC-Sync-Abschaltentscheidung (`LocalSyncShutdownPolicy`).

**`domain/usecase/`** — alle fachlichen Operationen (Import/Export, OCR-TXT-Export, Trash/Restore/Purge, OCR/Searchable, AutoTags/RetroTag, Merge/Split/Reorder/Rotate/Delete/Duplicate, Redact/Highlight/Annotate, Grayscale, Folders, Favorites, BusinessCard/vCard, ImagesToPdf, Append).
`AutoTagUseCase` ist aktiv und über `AppSettings.autoTaggingEnabled` abschaltbar: `MakeSearchableUseCase` und der stille OCR-Backfill speichern Tags nur bei aktivierter Option; `RetroTagUseCase` ergänzt Tags für vorhandene OCR-Dokumente.

**`domain/workflow/`** — dünne Workflow-Guards um UseCases: prüfen Datei-Existenz, Verschlüsselung, leere Inputs; mappen Fehler via `WorkflowErrorMapper`.

**`domain/pdf/`** — Clean-Architecture-Ports: `PdfStructureOps`, `PdfRenderingOps`, `PdfSecurityOps`, `PdfTextOps`, `PdfAnnotationOps`, `PdfMetadataOps`, `PdfImageRenderer`, `PdfExceptions`.

**`util/PdfEditor.kt`** implementiert die PDF-Ports. `PdfEditorMarkupOps.kt` gruppiert Markierungen und Beschriftungen nach Seite. `PdfEditorAnnotationOps.kt` zeichnet die einzelnen Elemente.

**PDF beschriften** – `AnnotateScreen.kt` verbindet Vorschau und Gesten mit den Bedienelementen in `AnnotateControls.kt`. `AnnotationSession` verwaltet Auswahl und Änderungen. Eine Ziehbewegung erzeugt erst beim Loslassen einen Eintrag in `AnnotationHistory`. Der Verlauf hält bis zu 100 Schritte pro Seite im Speicher. Die gespeicherte PDF enthält nur das Ergebnis.

**PDF-Import** – `HomeImportCoordinator` wartet bei einem SHA-256-Treffer auf die Entscheidung. `ImportFileUseCase` nutzt die bereits kopierte Datei bei Zustimmung weiter und entfernt sie bei Abbruch. Kopie bearbeiten, PC-Upload und Backup-Wiederherstellung bleiben ohne Rückfrage.

`SearchablePdfBuilder` implementiert `SearchablePdfGenerator`: Phase1 PdfRenderer+OCR, Phase2 PdfBox. AR/ZH/JA/KO: OCR-Text ja, Searchable-PDF-Textlayer **nein** (Arabisch ohne dediziertes OCR-Modell; CJK mit TTC/OTC-Font-Problem).

**`data/local/`** — Room DB v9 (`pdf_scanner_db`), `ScanRecord` + `FolderEntity` + FTS4, Migrationen 1–9.
`ScanRecord`-Felder: `extracted_text`, `ocr_confidence`, `ocr_language`, `ocr_page_text_json`, `deleted_at`, `folder_id`, `is_favorite`.

**`ui/`** — Compose-Screens nach Feature gegliedert: `home/`, `viewer/`, `documentaction/`, `annotate/`, `redact/`, `pageedit/`, `split/`, `reorder/`, `append/`, `imagestopdf/`, `ocr/`, `trash/`, `folders/`, `businesscard/`, `settings/`, `signature/`, `qrscan/`, `lock/`, `tile/`, `widget/`.

**`ui/navigation/`** — `AppNavigation` (Shell + Gradient), `AppNavHost` (zerlegte NavGraphs), `AppDrawerContent`, `AppBarTitle`, `Screen`.

**`di/`** — Hilt-Module: `DatabaseModule`, `RepositoryModule`, `PdfOperationsModule`, `AppProvidersModule`.

**`util/`** — Android-/PdfBox-/ML-Kit-Implementierungen hinter Domain-Ports: `OcrPipeline`, `OcrManager` (alle OCR-Skripte GMS-unbundled), `OcrModelInstaller`, `MlKitOcrDocumentTextExtractor`, `QrCodeScanner`, `FileUtil`, `PlayReviewPromptManager`, `PdfPageBitmapRenderer` (Mutex, OOM-Fallback), `PdfPageBitmapCache` (Byte-Budget), `AppLockManager` (ProcessLifecycle-Gate, BiometricPrompt), `PdfDocumentIntents`, `PdfPrintHelper`.

`PDFBoxResourceLoader.init(this)` muss in `PdfScannerApp.onCreate()` aufgerufen werden.

## Architektur-Regeln

- **Schichten:** ViewModel → UseCase/Workflow → Repository; keine Fachlogik in `MainActivity`.
- **Domain-Grenze:** `domain/` darf keine Android-/AndroidX-, UI-, Data- oder Util-Implementierungstypen importieren. Plattformzugriff läuft über `domain/gateway`-Ports; PDF-Operationen über `domain/pdf`.
- **Clean-Architecture-Status:** `domain/model/Document`, `OcrInfo`, `PdfMetadata`, Settings- und OCR-Modelle sind führend. `ScanArtifactPersister` für Datei-/Thumbnail-/DB-Persistenz; `DocumentWorkflowGuard` für Single-Document-Guards. Neue UseCases sollen diesen Boilerplate nicht duplizieren.
- **ML Kit:** Interfaces mit ML-Kit-Signaturen bleiben außerhalb von `domain` in `util`; Domain sieht nur frameworkfreie OCR-Ports und Modelle.
- **Externe Einstiegspunkte** (Shortcuts, QS-Tile, Widget, `ACTION_SEND`, `ACTION_SEND_MULTIPLE`, `ACTION_VIEW`) ausschließlich über `AppEntryActionViewModel`.
- **App-Lock** = UI-Gate (puffert Actions, umgeht sie nicht). Nicht als DB-/PDF-Verschlüsselung darstellen.
- **PC-Sync** (`util/sync/`, Ktor CIO + `LocalSyncService` als `dataSync`-Foreground-Service): Ob ein Lauf endet, entscheidet ausschließlich `evaluateLocalSyncShutdown` in `domain/common/` — keine zweite Zeitlogik im Service. Nur autorisierte Requests halten den Lauf über `LocalSyncActivityTracker` am Leben; Idle-Dauer kommt aus `AppSettings.localSyncIdleTimeoutMinutes` (5/10/20/30/60, Standard 20, keine Option „nie"), darüber die feste Obergrenze `LocalSyncTimeout.MAX_SESSION_RUNTIME_MINUTES`. Details und Fehleranalyse: `docs/pcsync.md`.
- **Keine Literal-Strings** in Kotlin — nur `context.getString(R.string.*)` / `stringResource()`.
- **Neue Strings** in alle 10 Locales: `values/`, `-de`, `-es`, `-fr`, `-pt`, `-zh-rCN`, `-ar`, `-ja`, `-ru`, `-hi`. Feature-Strings in `strings_<feature>.xml`.
- **Privacy-/Help-/Info-Texte** gegen `docs/privacy-policy.html` und reale Datenflüsse prüfen.
- **Fehler HomeScreen:** `viewModel.reportError(String)` → `_error: StateFlow` → AlertDialog.
- **Fehler Edit-Screens:** eigener `_error: StateFlow<String?>` im ViewModel → AlertDialog.
- **Erfolg HomeScreen:** `_success: StateFlow<String?>` → Toast + `clearSuccess()`.
- **Settings:** eigener `_success: StateFlow<String?>` → Snackbar + `clearSuccess()`; AutoTag-Switch persistiert über `AppSettingsRepository`.
- **Erfolg Edit-Screens:** meist `_success: StateFlow<Boolean>` → `LaunchedEffect` → `onNavigateBack()`.
- **Aktions-Screens** nutzen `ActionScreenContent` aus `ui/components/`; Dokument-Aktionen via `ScanAction` in `DocumentEditSheet`.
- **PDF öffnen** → `Screen.Viewer`; externer Viewer nur als explizite Aktion im Viewer.
- **Löschen** = Soft-Delete in Papierkorb; endgültige Dateilöschung nur via Purge/Retention.
- PDFs in `context.filesDir/scans/`; FileProvider-Authority: `${applicationId}.fileprovider`.
- Import via `ActivityResultContracts.OpenDocument()` (MIME `application/pdf`); sofort nach `filesDir/scans/` kopiert.
- Der Offline-Lesemodus verwendet PDF.js 6.5.438. Der Archiv-Viewer übergibt die Seite (ab 1), externe PDFs nutzen den lokalen Leseverlauf. Farbmodus und Wachhalteoption stehen in den Reader-Einstellungen.
- `ACTION_VIEW` für PDFs → `AppEntryAction.OpenPdf` → interne Reader-Route. `ACTION_SEND` für PDFs und externe Bild-Intents führen zum Import. Eigene FileProvider-URIs werden an externen Einstiegspunkten abgewiesen.
- Decoder-Reihenfolge: `EXTRA_STREAM` (Liste) → `EXTRA_STREAM` (einzeln) → `ClipData` → `intent.data`; MIME aus Intent, `ClipData.Description`, bei `content://` zusätzlich `ContentResolver.getType(uri)`.
- `ACTION_SEND_MULTIPLE` unterstützt absichtlich nur Bilder; mehrere PDFs werden nicht implizit gemerged.
- Doppelte Dateinamen: `domain/common/resolveUniqueFilename()` (`_2`, `_3`, …).
- Export: `MediaStore.Downloads` IS_PENDING-Pattern; bei Fehler `resolver.delete()`.
- OCR-TXT-Export: `ExportOcrTextUseCase` schreibt gespeicherten OCR-Text via `DownloadsStorage`; Home-Bulk-Export lädt vollständige Records gezielt per `DocumentRepository.getScansByIds()`, nicht über `ScanListItem`.
- Backup: `allowBackup=false`; `backup_rules.xml` + `data_extraction_rules.xml` schließen `filesDir/scans/` und DB-Dateien aus.
- **OCR:** Domain nutzt `OcrDocumentTextExtractor`/`SearchablePdfGenerator`; ML-Kit-Implementierungen nutzen `OcrPipeline`, Latin-only im Automatikmodus. Alle Modelle inkl. Latin sind GMS-unbundled und durchlaufen dieselbe `ModuleInstallClient`-Verfügbarkeits-/Downloadkette mit Status-UI. `com.google.mlkit.vision.DEPENDENCIES = "ocr"` fordert das Latin-Modell bereits bei der App-Installation zum Hintergrund-Preload an; fehlt es trotzdem, wird es beim ersten OCR-Lauf nachgeladen.
- **AutoTags:** Scoring-basiertes lokales Keyword-Matching mit vorkompilierten Regexen; Tags als kommaseparierte Keys (`invoice`, `contract`, `insurance`, `certificate`, `bank`, `delivery`). Listenqueries laden nur `tags`, nicht `extracted_text`; automatische Vergabe respektiert `AppSettings.autoTaggingEnabled`.
- **Viewer:** `PdfPageBitmapRenderer` (Mutex, ±1 Seiten rendern); Fit-width-Cache byte-budgetiert; Zoom-Renderings nicht gecacht; `CancellationException` nicht schlucken; `onCleared()` schließt File-Descriptors. Die lokale Seitensuche nutzt nur exakt ausgerichtete OCR-Seitentexte (`pageTexts.size == pageCount`) und springt per `scrollToPageRequests`; Smart-Actions erkennen IBAN, Euro-Beträge und Datumswerte lokal.
- **OCR-Seitenindex:** `toOcrPageTextJson()` und der PDF-Extraktionspfad müssen leere Seiteneinträge erhalten. Sonst stimmt der Listenindex nicht mehr mit dem PDF-Seitenindex überein; Altbestände mit abweichender Anzahl werden im Viewer bewusst nicht durchsucht.

## Mehrfachauswahl

- Checkbox (rechts) → Auswahlmodus; Back/✕ beendet.
- **SelectionTitleBar** (ab 1 Auswahl): ✕ · „X ausgewählt" · SelectAll.
- **BulkActionBar**: Teilen · Ordner · OCR-Menü · Mehr-Menü mit PDF-Export, OCR-TXT-Export, Merge und Löschen (rot).
  - Share: `ACTION_SEND` (1) vs. `ACTION_SEND_MULTIPLE` (mehrere).
  - Delete: `confirm_delete_single` vs. `confirm_delete_multi` — immer mit Dialog.
  - OCR: `ExtractTextUseCase` — Einzel → OCR-Review-Screen; >1 → kombiniertes Result-Sheet.
  - OCR-TXT-Export: nur Dokumente mit gespeichertem OCR-Text werden geschrieben; keine OCR-Nacherkennung beim Export.
  - MakeSearchable: `MakeSearchableUseCase` — überspringt bereits durchsuchbare; Button immer aktiv (Klick ohne Kandidaten → `reportError(searchable_nothing_to_do)`).

## Tests

**Muster:** `UnconfinedTestDispatcher` + reale Workflow-Instanzen mit Fake-`PdfEditor`-Subklassen; `StateFlow.first { !it }` für IO-Synchronisierung.

**JVM-Unit-Tests (`test/`):**
- `domain/usecase/`: Delete/Trash/Restore/Purge/Append/MakeSearchable/ImportFile/AutoTag/RetroTag/ExportOcrText/CreatePdfFromImages
- `domain/workflow/`: alle Workflow-Guards (Merge/Split/Reorder/Rotate/Delete/Extract/Duplicate/PageNumbers/Watermark/Compress/Protect/Unlock/Signature/Searchable/Redact/Highlight/Annotate)
- `ui/`: HomeViewModel, SplitVM, ReorderVM, AppendVM, DocumentEditVM, TrashVM, ImagesToPdfVM, OcrReviewVM, QrScanVM, PdfViewerVM, AnnotateInteractionHelpers, AnnotationHistoryTest, PdfViewportMath
- `ui/entry/`: `AppEntryActionCodecTest`
- `ui/navigation/`: `AppNavigationTest`
- `util/`: PdfEditorTest (PDF-Core-Helper und echte PdfBox-Pfade), PdfEditorRealIntegrationTest (echte PDFs), BusinessCardParser, VCardBuilder, PdfPageBitmapCache
- `domain/common` und `domain/model`: Page-/Filename-Helper und OCR-/Settings-Modelle

**Instrumentation-Tests (`androidTest/`):**
- `AnnotationEditorTest` prüft Gesten, Größe, Textformatierung, Duplizieren, Wiederholen und Datumsstempel.
- `ImportAndPdfEditorInstrumentedTest`: PdfRenderer-Pfade, content://-Import, Highlight/Annotate/RemoveTextLayer/Grayscale/Redact
- `SearchableAndRoundTripInstrumentedTest`: SearchablePdfBuilder, MakeSearchable, Export/Import-Roundtrips, ExportAsJpg
- `AppDatabaseMigrationTest`: Room-Migrationen bis v8

**PDF-Teststrategie:** Neue Bugs → Regressionstest in JVM- oder Instrumentation-Schicht; bevorzugt kleines reproduzierbares Fixture statt Fakes.
Testabhängigkeiten: `junit:4.13.2`, `kotlinx-coroutines-test:1.11.0`, `mockito-core:5.23.0`

## Tech Stack

| Bibliothek | Version |
|---|---|
| Kotlin | 2.4.10 |
| AGP | 9.5.3 |
| KSP | 2.3.10 |
| Hilt | 2.60.1 |
| Room | 2.8.4 |
| Navigation Compose | 2.10.0 |
| ML Kit Document Scanner | 16.0.0 |
| ML Kit Barcode Scanning | 18.3.1 (GMS unbundled) |
| ML Kit Text Recognition (Latin) | 19.0.1 (GMS unbundled) |
| ML Kit Text (HI/ZH/JA/KO) | 16.0.1 (GMS unbundled) |
| ML Kit Translate | 17.0.3 (Runtime gebündelt, Sprachmodelle on-demand) |
| PdfBox-Android | 2.0.27.0 |
| Compose BOM | 2026.08.00 |

Versionen in `gradle/libs.versions.toml`. Gradle-Besonderheiten:
- `android.disallowKotlinSourceSets=false` with `android.suppressUnsupportedOptionWarnings` (KSP + AGP 9), `ksp.workers.max=1` (KSP Worker-Race-Workaround)
- `org.gradle.caching=true`, `org.gradle.parallel=true`, `org.gradle.configuration-cache=true`
- Bei Cache-Problemen: `--no-configuration-cache`

APK-Größe (siehe Abschlussbericht `apk-size-optimization-report.md`): Latin-OCR und Barcode sind GMS-unbundled (Modelle via Play Services, `DEPENDENCIES="ocr,barcode"`-Preload); BouncyCastle-PQC-Ressourcen (`org/bouncycastle/pqc/crypto/{picnic,sike}/**`) via `packaging.excludes` entfernt; `localeFilters` auf die 10 Locales; `NotoSansCJKjp-VF.ttf` bewusst NICHT in `noCompress` (36→21 MB komprimiert), die kleinen Noto-Fallback-Fonts bleiben unkomprimiert.

## Schrift & Design

- **DM Sans** (body/title) + **Space Grotesk** (display/headline) via GMS Downloadable Fonts; Zertifikate in `res/values/font_certs.xml`.
- Gradient-Hintergrund: `primaryContainer(18%) → surface(0%) → secondaryContainer(10%)`.
- Adaptives Icon: `ic_launcher_foreground.xml` → `@drawable/app_icon`; legacy `mipmap-*` PNGs aus `app_icon.png`.
