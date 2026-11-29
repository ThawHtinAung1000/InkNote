# InkNote

InkNote is a native Android blogging application built around offline writing. Users can create and manage messages on their device, attach a photo, share a message by email, and publish selected messages to a connected online account.

The project is developed in **Android Studio using Java and XML layouts**, with **SQLite as the local source of truth**.

> **Status:** In development. This README describes the agreed requirements and design scope. It does not indicate that every feature or screen is already implemented.

## Project goals

- Make writing, reading, editing, searching, and deleting available without an internet connection.
- Keep message data and attached images on the device.
- Provide a clear, accessible interface for phones and tablets.
- Keep saving, sharing, and online publishing as separate user actions.
- Develop the application incrementally, using the existing shared components for each new screen.

## Features

### Required features

| Feature | Expected behaviour |
| --- | --- |
| Offline writing | Create a blog message without internet access. |
| Message list | Display locally stored messages, newest first with a stable ordering. |
| Individual view | Open and read the complete message. |
| Editing | Update an existing message while preserving its identity and creation date. |
| Search | Search message text and titles where present, then display matching messages. |
| Single deletion | Delete one chosen message. |
| Group deletion | Select and delete a chosen group of messages. |
| Local persistence | Store messages and metadata in on-device SQLite. |
| Photo attachment | Attach an image from the gallery or camera. |
| Email sharing | Pass one message's text and optional image through Android's standard Share mechanism so an email app can be selected. |
| Online publishing | Upload one message or a selected group to a supported personal account on a mainstream public platform. |

Firebase, cloud databases, remote backup, and automatic cloud synchronisation are outside the project scope. User-initiated online publishing is a separate assignment requirement.

### Additional design features

- Local draft autosave for new messages.
- Favourites and tags.
- Sorting and search filters.
- Word count and estimated reading time.
- Trash, restore, undo, and permanent deletion.
- Upload queue and per-message upload outcomes.
- Upload history.
- Light, dark, and system-default appearance.

These additions should reuse the existing models and services where appropriate. Add database tables and migrations when a feature is implemented, rather than creating unused speculative structures.

## Technology

| Area | Technology or approach |
| --- | --- |
| IDE | Android Studio |
| Application language | Java |
| UI | XML layouts, AndroidX, Material Components for Android Views |
| View access | View Binding |
| Screen state | ViewModel and LiveData |
| Message lists | RecyclerView |
| Persistence | SQLite with SQLiteOpenHelper |
| Models | Java POJOs with constructors and accessors |
| Background operations | Shared I/O executor |
| Retained images | App-managed local files with metadata in SQLite |
| Image sharing | FileProvider content URIs and temporary read access |
| Diagnostics | Reusable logger with sanitised messages |

Use the SDK, JDK, Android Gradle Plugin, and dependency versions configured in the actual project. Preserve its existing package names and Gradle script format.

## Architecture

UI components observe screen state through a ViewModel. The ViewModel invokes a service on the I/O executor. Services validate input and coordinate persistence through the database access layer.

| Layer | Responsibility |
| --- | --- |
| Activity / Fragment | Render UI, collect input, handle navigation, and launch Android system flows. |
| ViewModel | Expose screen state, invoke services, and manage asynchronous work. |
| Service | Apply validation and coordinate message, database, and attachment operations. |
| DAO / existing repository | Own SQL, bound arguments, cursor mapping, and database transactions. |
| SQLiteOpenHelper | Create and configure the database and apply data-preserving migrations. |
| Model | Represent messages, attachments, and feature-specific data as Java POJOs. |
| Utilities | Provide focused helpers such as logging, execution, and file handling. |

Keep SQL out of Activities, Fragments, ViewModels, and adapters. If the existing code uses a repository, keep a clear responsibility for it; do not add another layer that only duplicates DAO or service methods.

Database, file, and network operations must run off the main thread. Long-lived services and ViewModels must not retain Activity views or Fragment bindings.

### Local data

The initial domain includes a message model, such as `BlogPost`, and attachment metadata, such as `PostAttachment`. Follow the names and fields already established in the source code.

Data-handling rules:

- A title is optional; the message body must be nonblank when completing a message.
- Preserve the user's formatting and support Myanmar and other Unicode text.
- Keep creation and update times consistent.
- Bind user input instead of concatenating it into SQL.
- Treat literal search characters such as `%` and `_` correctly.
- Delete only the selected IDs during grouped operations.
- Use transactions where database changes must succeed together.
- Preserve existing messages during database upgrades.
- Coordinate image-file cleanup separately from database transactions.

## Screen reference

The design contains **18 numbered screen references**. These do not require 18 separate Android Activities.

| No. | Screen | Purpose |
| --- | --- | --- |
| 01 | Welcome | Introduce the app and enter the local library. |
| 02 | Library Home | List messages, filter drafts/favourites, and start writing. |
| 03 | Search and Filters | Find local messages and narrow the results. |
| 04 | New Message | Write a message and save a local draft. |
| 05 | Edit Message | Update an existing local message. |
| 06 | Message Details | Read a message and access edit, share, upload, or delete actions. |
| 07 | Attach Photo | Choose a gallery image or take a photo. |
| 08 | Select Multiple Messages | Select messages for group deletion or publishing. |
| 09 | Share Message by Email | Preview content and open the Android Sharesheet. |
| 10 | Connected Publishing Account | Authorise or disconnect the external publishing account. |
| 11 | Review Single Upload | Review one message and its destination before publishing. |
| 12 | Review Batch Upload | Validate and review a group of separate posts. |
| 13 | Upload Queue | View pending work and individual upload outcomes. |
| 14 | Upload History | Review previous publishing attempts. |
| 15 | Upload Result Details | Inspect a confirmed or uncertain publishing result. |
| 16 | Tags and Favourites | Organise and retrieve messages. |
| 17 | Trash and Restore | Restore messages or permanently delete them. |
| 18 | Settings and Appearance | Change appearance and writing preferences. |

Screens 07 and 09 are bottom sheets or related UI flows. Screen 08 is a selection state of the library. Use the numbers to identify design references, not as text in the finished app.

## UI and accessibility

The visual direction uses a calm lavender theme, readable text, softly rounded surfaces, and generous spacing.

| Theme role | Light appearance |
| --- | --- |
| Primary | `#6750A4` |
| Background | `#FAF8FF` |
| Surface | `#FFFFFF` |
| Main text | `#201B2A` |
| Secondary text | `#655F71` |
| Error | `#B3261E` |

Design goals include:

- At least 48dp touch targets.
- Clear labels and logical screen-reader focus.
- Sufficient contrast and status indicators that do not rely on colour alone.
- Support for large text, including 200% system font scaling.
- Phone, landscape, tablet, and split-screen layouts.
- Controls that remain visible when the keyboard opens.
- Clear saving feedback, error recovery, Cancel, and Undo.
- A navigation rail and list/detail arrangement where the available window size permits.

## Getting started

1. Clone or download the repository.
2. Open its root directory in Android Studio. This is the directory containing the Gradle wrapper and settings file.
3. Allow Gradle to sync.
4. Install any Android SDK components requested by the project configuration.
5. Select the project-compatible Gradle JDK in Android Studio.
6. Start an emulator or connect an Android device with USB debugging enabled.
7. Select the `app` run configuration and click **Run**.

No account is required for local writing. Online publishing requires a separately configured integration.

### Build from the command line

Run commands from the Android project root.

**Windows PowerShell**

```powershell
.\gradlew.bat assembleDebug
```

**Linux / macOS**

```bash
./gradlew assembleDebug
```

For the standard `app` module and debug variant, the generated APK is normally located at:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Sharing and publishing

### Email sharing

Share one message through the standard Android Sharesheet. Include the text and the attached image, when present.

Use a readable content URI with temporary permission for the receiving application. Keep the email address, subject editing, and final Send action in the chosen email app.

Opening the chooser or email application does not confirm that an email was sent.

### Online publishing

LinkedIn is the example destination in the design. A working implementation requires a supported personal-account flow, authorised API access, and the necessary permissions.

- Connect an account only when the user requests the publishing feature.
- Review the destination and outgoing content before uploading.
- Treat a group as separate posts, with an outcome for each message.
- Preserve device copies when publishing fails.
- Mark Published only after a confirmed platform response.
- Treat an uncertain result as Check status and verify the account before retrying.
- Editing or deleting a device copy does not automatically alter an online post.
- Do not hardcode credentials, tokens, or confidential client secrets.

Any alternative or custom platform must meet the assignment's approval requirements.

### LinkedIn app sharing (debug)

The default debug flow needs **no backend, client secret, OAuth callback, or Postman token**:

1. Open **Uploads → Share to LinkedIn** and choose a saved blog. Alternatively, open a saved
   blog in the editor and choose **Share to LinkedIn**.
2. Edit the plain-text preview and optionally append a public HTTP(S) blog URL. The counter
   includes the URL and uses a conservative 3,000 UTF-16-unit limit. Long blogs remain intact;
   prepare an excerpt manually. Punctuation, Burmese, emoji, quotes and paragraphs are handed
   over as literal text, without the Posts API's commentary escaping.
3. Press **Open LinkedIn**. InkNote attempts Android `ACTION_SEND` with `text/plain` in the
   installed LinkedIn Android app. LinkedIn controls its receiving screen, signed-in account,
   audience, link preview and final **Post** action. The receiving app/version determines how
   it accepts or displays shared text.
4. If LinkedIn cannot handle the intent, Android's sharing chooser opens. Choose LinkedIn if
   available. You can also use **Choose a sharing app**, or explicitly **Copy prepared text**
   and **Open LinkedIn website**. The website receives no private blog text in its URL:
   paste the copied text into a new LinkedIn post yourself.

Opening a sharing screen is **not publication confirmation**. InkNote does not claim a connected
account, mark a blog Published, or insert a LinkedIn publication receipt for this flow. Check
LinkedIn's feed yourself. Returning/cancelling keeps the preview; rotation and Android saved-state
restoration preserve its text and URL. No sharing action is repeated automatically. Original
blogs and their timestamps remain unchanged by preparation or handoff.

The existing API client remains available under the collapsed **Advanced: Postman / API testing**
section. With the advanced section collapsed, opening Uploads or preparing a normal share does not read an API token or call LinkedIn.
The feature remains debug-only as requested; release uses the inactive bridge.

Native-sharing files: `LinkedInShareContent.java`, `LinkedInShareIntents.java`,
`LinkedInShareViewModel.java`, `LinkedInShareFragment.java`, `LinkedInUploadsViewModel.java`,
`LinkedInUploadsController.java`, `LinkedInTokenSettings.java`, and the updated
`LinkedInFeature.java` in `app/src/debug/java/wlv/ac/uk/inknote/linkedin/`.
Layouts are `fragment_linkedin_share.xml` and `linkedin_advanced.xml`; strings and debug-only
screen overlays are in `strings_linkedin_share.xml`. No new database migration or production
dependency was needed.

Tests capture outgoing intents without launching LinkedIn, cover missing/denied handlers and
chooser fallback, preserve literal text, check long excerpts, simulate cancellation/process
restoration, and exercise Uploads → saved-blog selection → editable preview → rotation. The UI
test verifies that the original disposable blog and publication-receipt count are unchanged.
The actual installed LinkedIn app, account sign-in, posting UI and final publishing remain manual
checks; no real posts are created by implementation or tests.

Verification for the native-sharing update on 2026-11-29: **40 JVM tests** and **26 selected
device tests** passed on the Pixel 6a API 37 emulator. This includes the editor → preview →
rotation case with a 100,000-character blog, intent fallback, duplicate-tap prevention, and
unchanged original data/receipt counts. Debug and release builds passed; debug lint passed
with warnings. All outbound LinkedIn intents in tests were captured or simulated.

[Android sharing guidance](https://developer.android.com/training/sharing/send)
and [LinkedIn's post limit](https://www.linkedin.com/help/linkedin/answer/a528176).

### Debug-only LinkedIn token testing

The optional advanced API tools implement single-post publishing using an externally generated **member access token**.
There is no backend, embedded client secret, callback, native OAuth or PKCE flow. Release builds
use an inert bridge; the LinkedIn client, storage, screens and INTERNET permission exist only in
`src/debug`. No implementation step publishes a real post.

1. In the LinkedIn developer app, enable **Sign In with LinkedIn using OpenID Connect** and
   **Share on LinkedIn**. Generate the access token externally in Postman with
   `openid profile w_member_social` scopes. Import the access token, not the ID token or client secret.
2. Run the debug app. Open the library's **Uploads** tab (upload icon), then expand
   **Advanced: Postman / API testing**. Paste the token into the masked **Access token** field.
3. Optionally enter the actual expiry as an ISO timestamp with a timezone, such as
   `2026-12-31T23:59:00+06:30`. Leave it empty for **Expiry unknown**; InkNote never infers a lifetime.
   The API version is editable and defaults to `202610`, verified active in LinkedIn's migration
   documentation on 2026-11-29. Version support changes; review it before future testing.
4. Press **Validate connection**. The app calls `GET /v2/userinfo`, stores `sub`, and displays the
   returned name. Profile validation does **not** establish `w_member_social` permission.
   Leaving the token input empty reuses the encrypted token. **Remove connection** deletes it.
5. In the advanced section, select **Choose a blog for an API test post**. Review the validated
   account and edit the API preview. Long content is never truncated: prepare an excerpt until
   the budget fits. A previously saved API preview resumes separately from subsequent edits to
   the local blog. The normal editor **Share to LinkedIn** action uses Android sharing instead.
6. Optionally supply a public HTTP(S) blog URL, link-card title and description. Without a URL,
   the request is text-only. Link cards do not scrape thumbnails. This creates a **public feed
   post**, not a native LinkedIn article. Attached local photos are not uploaded by this flow.
7. Press **Publish publicly to LinkedIn**. Only HTTP **201** confirms publication. The app stores
   `x-restli-id`, member identifier, account name and device UTC publication time in SQLite.
   The published preview shows the receipt and prevents repeated submission.

The preview and local blog survive failures. HTTP 401 requires a replacement token; 403 explains
the missing product/scopes; 429 requires waiting and a manual attempt. A lost connection, timeout,
5xx, unexpected successful status, or interrupted process after submission produces **Outcome
unknown**. No retry or background upload is scheduled. Check the actual LinkedIn feed before
using **I checked LinkedIn — allow another attempt** and pressing Publish again. Even then, a
duplicate remains possible if the prior outcome cannot be established. A receipt-storage error
after HTTP 201 also blocks another attempt.

Tokens use an Android Keystore AES-256-GCM key, fresh generated IVs, authenticated ciphertext,
and atomic writes to app-private `noBackupFilesDir`. This directory is excluded from cloud
backup and device transfer by Android. Tokens are never stored in SQLite, source, BuildConfig,
resources, APK assets, logs, autofill or saved UI state. The token screen disables screenshots
and clears the input when validation begins or the view is destroyed. A lost/inaccessible
Keystore key requires removing the connection and importing a token again. The system clipboard
used to paste a token is controlled by Android; this app does not read it automatically.

Schema **3 → 4** only adds `linkedin_previews` and `linkedin_publications`; existing blog,
formatting, tags and attachment rows are unchanged. Deleting a local blog removes its preview
and retains its publication receipt with a null local post reference. Editing/deleting local
content never edits or deletes LinkedIn posts.

Mocked JVM tests are in `app/src/testDebug`; device tests cover real SQLite migration,
receipts and Keystore encryption with isolated test files and a unique test key.
No test needs a real token or calls LinkedIn.

Official references checked for this implementation:
[Posts API](https://learn.microsoft.com/en-us/linkedin/marketing/community-management/shares/posts-api?view=li-lms-2026-10),
[commentary escaping](https://learn.microsoft.com/en-us/linkedin/marketing/community-management/shares/little-text-format?view=li-lms-2026-10),
[3,000-character limit](https://www.linkedin.com/help/linkedin/answer/a528176),
[OpenID userinfo](https://learn.microsoft.com/en-us/linkedin/consumer/integrations/self-serve/sign-in-with-linkedin-v2),
[active API versions](https://learn.microsoft.com/en-us/linkedin/marketing/integrations/migrations?view=li-lms-2026-10),
[Android Keystore](https://developer.android.com/privacy-and-security/keystore).
The counter conservatively budgets UTF-16 units **after** escaping literal little-text syntax;
this may allow a shorter excerpt than LinkedIn's composer, especially with emoji or punctuation.
Unicode, Burmese, quotes, paragraphs and newlines are preserved through UTF-8 JSON serialization.
Live permission checks, posting, actual feed rendering and backup/restore remain manual checks.

Earlier API-only verification on 2026-11-29: `testDebugUnitTest` passed **33 tests** (23 LinkedIn mocks);
the selected `connectedDebugAndroidTest` suite passed **17 tests** on the Pixel 6a API 37
emulator, including four new LinkedIn device tests. `assembleDebug`, `assembleRelease`
and `lintDebug` passed. Lint reports warnings, including older dependency/custom-check
warnings; it reports no errors. An earlier windowed emulator run was interrupted during an
editor recreation test; the complete selected suite passed on the headless rerun.

Files changed for this integration:

- `app/src/debug/java/wlv/ac/uk/inknote/linkedin/`: `LinkedInApi.java`,
  `LinkedInSession.java`, `LinkedInPublisher.java`, `LinkedInStore.java`,
  `LinkedInRuntime.java`, `LinkedInFeature.java`, `LinkedInSettingsViewModel.java`,
  `LinkedInPreviewViewModel.java`, `LinkedInPreviewFragment.java`.
- Debug-only `AndroidManifest.xml`, `res/layout/linkedin_settings.xml`,
  `res/layout/fragment_linkedin_preview.xml`, `res/values/strings_linkedin_debug.xml`.
- `app/src/release/java/wlv/ac/uk/inknote/linkedin/LinkedInFeature.java` (inert bridge).
- Main `InkNoteDbHelper.java`, `EditorFragment.java`, `PublishingAccountFragment.java`,
  `res/layout/fragment_editor.xml`, `res/layout/fragment_publishing_account.xml`,
  `res/values/strings_linkedin_entry.xml`.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, and this README.
- Mocked JVM tests: `LinkedInApiTest.java`, `LinkedInPublisherTest.java` in `app/src/testDebug`.
- Device tests: `LinkedInStoreTest.java`, `LinkedInDebugScreenTest.java`;
  existing `EditorDatabaseTest.java` and `LibraryDatabaseTest.java` now assert the current
  schema version while retaining their migration checks.



## Logging

Use the shared logger to record sanitised operation names, outcomes, counts, and failures where useful.

Do not log message bodies, titles, search text, images, private paths, credentials, access tokens, or sensitive account information. Keep release logging limited and avoid recording the same exception repeatedly across layers.

## Verification

Run the relevant checks as tests and features are added. For the standard debug variant:

**Windows PowerShell**

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat connectedDebugAndroidTest
```

**Linux / macOS**

```bash
./gradlew testDebugUnitTest
./gradlew connectedDebugAndroidTest
```

Device tests require a running emulator or connected device. Successful task execution alone does not prove that tests exist for every feature.

### Manual checks

- Create, view, edit, search, and delete messages with internet access disabled.
- Restart the application and confirm that saved messages remain available.
- Check Myanmar text, long messages, empty input, and literal wildcard searches.
- Confirm that group deletion affects only selected messages.
- Attach gallery and camera images; verify cancellation and missing-image recovery.
- Restart the app and confirm retained images remain readable.
- Share text and an image to an installed email app.
- Verify single and batch publishing with a configured test account.
- Test failed, partially completed, and uncertain uploads without losing local content.
- Check restore and permanent deletion where Trash is implemented.
- Check rotation, large text, dark mode, tablet layouts, and keyboard overlap.
- Verify that a database migration preserves existing data.

## Development workflow

1. Establish the shared models, database helper, persistence layer, services, utilities, and application wiring.
2. Implement each supplied screen using those existing components.
3. Add only the queries, resources, migrations, and navigation needed for that screen.
4. Connect UI actions to real SQLite-backed services.
5. Verify the completed behaviour and record the actual result.
6. Continue with the next supplied screen.

The screen list is a design reference; implementation may follow dependency order. Keep each increment buildable and avoid references to missing screens, resources, or classes.

