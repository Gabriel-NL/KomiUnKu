# KomiUnKu · Versioning implementation guide

Start with the daily merge tests. Add the cleanup UI last, once restoration from a compilation alone passes. This guide describes proposed code. No application changes or device tests were performed.

## 1. Decide what survives

**Only the user can delete historical files.** Compilation, restoration, opening the app and changing folders never purge reports. Squashing changes the summary. It keeps the underlying daily records available even after the user explicitly removes their standalone files.

Use one timeline for the selected library. A version represents the end of an edited day or a restore boundary. A day without edits needs no daily file. The first registration on December 23 still makes both December and that calendar year eligible on January 1.

| Record | Contents | Can Clear Older entries remove it? |
|---|---|---|
| Daily | First before and last after per manga and field for that day | Yes, if covered |
| Monthly | Full daily records, restore events and a net summary | Yes, if covered by the year |
| Yearly | Full monthly histories and a net summary | No |
| Restore backup | Current day and complete affected metadata before applying changes | No |
| Restored changes | One net transition, including additions and removals | No |
| Cover asset | Immutable image bytes referenced by version records | No |

Within one active day, A → B → C becomes A → C. A → B → A removes that field from the summary. Keep the day file and its identity even if its net summary becomes empty. Crossing midnight closes the day. After a restore, start a fresh segment on the next edit even on the same date. Preserve the earlier segment.

## 2. Files and timestamps

Use the selected Main Folder. Suggested layout for a library registered on December 23.

```text
Constants/
  Versioning.xml
Versioning/
  Daily/
    2026-12-23 10-42-18.xml
    2026-12-24 09-15-32.xml
  Monthly/
    December2026 AllChanges compilation.xml
  Yearly/
    2026 AllChanges compilation.xml
  Restorations/
    2026-12-29 restore backup 15-30-00.xml
    2026-12-29 15-30-01 Restored changes.xml
  Covers/
    582/2026-12-23 10-42-18.webp
```

Keep timestamps **both in the filename and inside the XML**. Use the first edit time for the filename and retain the last change time inside. Use ISO timestamps with offsets and a fixed registration zone for day boundaries. Use an English month formatter for stable filenames across language changes. Append milliseconds and a unique ID on collision. Never overwrite a sealed record.

Example initial `Constants/Versioning.xml` before any compilation.

```xml
<Versioning schema="1" libraryID="example-library">
  <FirstRegistration>2026-12-23T10:42:18-03:00</FirstRegistration>
  <TimeZone>America/Fortaleza</TimeZone>
  <LastVersionID>0</LastVersionID>
  <LastMonthlyCompilation/>
  <LastYearlyCompilation/>
</Versioning>
```

Preserve the first app registration in app-private preferences as well. Write it once when first known, then mirror it into Constants when a root is available. If adopting an existing root, preserve its original registration and identity. Keep compilation progress per root. For an older installation with no reliable registration record, use the first observed date and explain that earlier activity cannot be reconstructed. If Constants disappears but reports exist, rebuild the index from verified reports before allocating IDs.

## 3. Implement the daily merge first

All existing source references below are relative to `app/src/main/java/com/gabriel/komiunku/` and refer to the inspected files before edits. Work from the highest line down in each file. Create each new Kotlin file from **line 1**. Proposed helper names below are design contracts.

Create `BackEnd/Versioning/Changes.kt` from line 1.

```kotlin
package com.gabriel.komiunku.BackEnd.Versioning

import java.time.Instant

// ========== MODELS ==========

data class FieldKey(val mangaID: Long, val field: String)

data class Change(
    val key: FieldKey,
    val before: List<String>?,
    val after: List<String>?,
    val changedAt: Instant,
)

// ========== CHANGES ==========

fun squash(ordered: List<Change>): List<Change> {
    val merged = linkedMapOf<FieldKey, Change>()
    for (change in ordered) {
        val prior = merged[change.key]
        if (prior != null) {
            require(prior.after == change.before) { "Discontinuous version history" }
        }
        val initial = if (prior == null) { change.before } else { prior.before }
        merged[change.key] = change.copy(before = initial)
    }
    return merged.values.filter { it.before != it.after }
}

fun reverse(ordered: List<Change>): List<Change> =
    ordered.asReversed().map { it.copy(before = it.after, after = it.before) }
```

Use null for absent values, an empty list for an explicitly empty collection and a one-element list for scalar text. Sort normalized tag sets before comparing. Preserve meaningful order for other collections. Use stable manga IDs and field keys. Keep original XML outside the changed fields intact.

Create `BackEnd/Versioning/VersionXml.kt` from line 1. Implement reading, writing and round-trip validation for these records. A simplified daily record follows.

```xml
<Version schema="1" libraryID="example-library" id="12" previousID="11" type="DAILY">
  <CreatedAt>2026-12-23T10:42:18-03:00</CreatedAt>
  <UpdatedAt>2026-12-23T14:20:15-03:00</UpdatedAt>
  <Manga id="582">
    <Change field="OfficialName" at="2026-12-23T14:20:15-03:00">
      <Before><Value>Berserk</Value></Before>
      <After><Value>Berserk Deluxe</Value></After>
    </Change>
  </Manga>
</Version>
```

Use DOM text nodes or an XML serializer to escape user text. Represent null with an explicit missing attribute. Reject DOCTYPE declarations, duplicate IDs, invalid field keys, unknown schemas and foreign library IDs. The existing `ComicInfoManager.parseRoot` at line 16 requires a ComicInfo root, so give version documents their own parser.

## 4. Connect confirmed edits to history

Create `BackEnd/Versioning/VersionStore.kt` from line 1. Share a lock per library across edits, conversion, compilation, restore and cleanup. Use the existing Storage Access Framework directory helper at `BackEnd/MainFolderManager.kt` lines 32–56 for top-level folders. Resolve nested children through their actual document URIs. Perform file work on IO.

1. Before writing, compare the current parsed fields with the proposed values. Skip unchanged drafts, cancelled dialogs and ordinary scans. For covers, keep the old and new image assets before publication. Store relative asset references. Preserve a missing custom cover as a distinct state.
2. Prepare a durable pending record containing the operation ID, prior daily contents, intended changes and recovery data. Write staged files, close and reopen them, then verify their parsed data. Keep recovery data until both the save and history publication succeed.
3. Apply the edit and read the saved XML back. Derive the final changes from the saved values. Update SQLite and the active version using the same operation ID. A filesystem write and a SQLite transaction cannot commit atomically together. On restart, reconcile the pending operation exactly once before accepting more edits. Stop on an unexpected third state.
4. Keep the latest committed edit timestamp even if the day’s net changes later cancel out. A local edit affects Oldest Updates and the local history feed. It never sends an Android notification.

### Existing integration points

| File | Operation using original lines |
|---|---|
| `ui/ViewModels/LibraryViewModel.kt` | Before 236 recover interrupted operations and check overdue periods. At 145–163 wrap only confirmed XML and cover saves. Leave line 161 as a read-only refresh. At 141–142 pass the pending edit through standalone conversion. Keep lines 85–105 as editor entry points. |
| `BackEnd/ComicInfoManager.kt` | At 148 retain the existing rollback callback. Insert preparation after the updated bytes are validated and before 148. Coordinate recovery at 102–123 with the version journal. Reuse the writers at 24, 47 and 75 for restoration. |
| `BackEnd/PackageConversion.kt` | Before 125 and 75 reconcile the same operation ID on recovery and normal publication. Before 53 capture legacy title, aliases, tags and cover. Record only the user's actual edit, excluding generated folder and archive names. |
| `BackEnd/Database/MangaRepository.kt` | Replace timestamp assignments at 96 and 87 with the maximum of the latest known file change and the persisted successful edit time. Add the optional edit time to the registration function beginning at 59. Read the saved timestamp before updating it. |
| `ui/ViewModels/LibraryViewModel.kt` | At 375 and 166 use the same effective timestamp in the catalogue so a rescan cannot undo the visible update order. |

Never version reading position, read flags, anonymous mode, settings or CBZ bytes. Keep chapter IDs and locations unchanged during metadata restoration. Use a separate operation type for restoration so its writes do not create duplicate daily edits.

## 5. Compile closed calendar periods

Create `BackEnd/Versioning/CompilationPlanner.kt` from line 1. Inject the current instant for predictable calendar tests.

```kotlin
package com.gabriel.komiunku.BackEnd.Versioning

import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

// ========== CALENDAR ==========

fun closedMonths(first: Instant, now: Instant, zone: ZoneId): List<YearMonth> {
    val current = YearMonth.from(now.atZone(zone))
    return generateSequence(YearMonth.from(first.atZone(zone))) { it.plusMonths(1) }
        .takeWhile { it < current }
        .toList()
}

fun closedYears(first: Instant, now: Instant, zone: ZoneId): IntRange =
    first.atZone(zone).year until now.atZone(zone).year
```

Create `BackEnd/Versioning/CompilationStore.kt` from line 1. On launch, folder selection and the first write after a date boundary, check for overdue periods. In `ui/Screens/SettingsScreen.kt` insert a root initialization request after line 240, after the selected folder is saved. Use a background scheduler for automatic checks while closed if available. Calendar eligibility begins at local midnight on day 1. Catch up on next access if execution was delayed.

- Generate missing months in ascending order, then completed years. December 23 registration means December and that year both qualify on January 1. Never wait 30 or 365 days.
- For every period record the actual covered interval, library ID, ordered source IDs and checksums, complete history, and a separately calculated net summary. Include restore transitions exactly once. Backup snapshots are recovery material, never transitions.
- The monthly history contains every sealed day and restore segment. The yearly history embeds each month's records, including the full daily histories. A reference to another filename alone would break after cleanup.
- Distinguish a verified period with zero edits from one with missing inputs. Mark gaps incomplete. Never authorize deletion from an incomplete compilation.
- Reopen the staged compilation. Compare each embedded record with its source, recompute the summary, verify cover references and publish only after all checks pass. Update Constants last.
- On later runs recognize months already covered by a verified year. Do not recreate monthly files the user deliberately cleared. Preserve a cleanup receipt listing removed report IDs. Do not use a high-water date alone as proof of coverage.

```xml
<Compilation schema="1" type="MONTHLY" period="2026-12" libraryID="example-library">
  <CreatedAt>2027-01-01T00:05:00-03:00</CreatedAt>
  <Coverage start="2026-12-23" endExclusive="2027-01-01"/>
  <Manifest><!-- Ordered IDs and checksums --></Manifest>
  <SquashedChanges><!-- First before and final after per field --></SquashedChanges>
  <History><!-- Complete original version records, including net-zero days --></History>
</Compilation>
```

## 6. Restore from any level

Create `BackEnd/Versioning/RestorePlanner.kt` from line 1. Build a timeline keyed by library and version ID. Collapse identical copies from daily, monthly and yearly files. Block conflicting copies. A compilation is a container, never an additional edit.

1. Offer Daily, Monthly and Yearly targets. Daily lists embedded days even after cleanup. Monthly and yearly target the end of the selected period. Allow the user to prefer compilations while original files exist.
2. Resolve the target and check coverage, live metadata, permissions and cover assets. Show the affected titles and fields. Never delete or restore CBZ files.
3. Before the first reversal, write and verify `{date} restore backup {time}.xml`. Include the current day's records plus complete current metadata and cover references for every affected manga, including titles untouched today.
4. From V5 to the end of V3, reverse V5 then V4. Leave V3 applied. For forward traversal apply After values chronologically. Use complete summaries only for intervals entirely inside the requested range. Descend into embedded records for partial intervals. Never apply a covered ID twice.
5. Compute the net result in memory using `squash(reverse(interval))` for backward travel. Check each expected starting value against the live field. Block conflicting external edits and explain the affected title. Write each affected manga once and reimport it.
6. Record a new `{DateTime} Restored changes.xml` with its own ID, source ID, target ID, timestamp and squashed changes. Preserve all traversed files. Record the restoration as the newest operation. Restoring V5 after V6 restored V3 can reverse the V6 transition. Never reuse an old ID.
7. If interrupted, use the verified backup and pending operation journal to finish or roll back the whole batch before allowing another change. Show an error if any recovery input is missing.

## 7. Settings and cleanup

Create `ui/Components/VersioningSection.kt` from line 1. In `ui/Screens/SettingsScreen.kt` insert `VersioningSection()` after line 34 and import `com.gabriel.komiunku.ui.Components.VersioningSection` after line 17. Follow the existing expandable section at line 82. Load the index off the UI thread and refresh it when the selected root changes.

```text
v Versioning
  First registration       23/12/2026 10:42:18
  Last monthly compilation December 2026
  Last yearly compilation  2026

  [ Restore version ]
  [ Clear Older entries ]
```

Create `ui/Components/VersionCleanupDialog.kt` and `BackEnd/Versioning/CleanupPlanner.kt` from line 1 each. Use a scrollable dialog with only eligible actions.

```text
Clear Older entries                            X
------------------------------------------------
[ Delete daily entries from December 2026 ]  8 files
[ Delete daily entries from 2026          ]  8 files
[ Delete monthly entries from 2026        ]  1 file
[ Delete monthly and daily entries from 2026 ] 9 files
```

| Action | Show only when |
|---|---|
| Month → daily | A verified monthly compilation covers every selected daily file and at least one exists |
| Year → daily | A verified yearly compilation covers every selected daily file and at least one exists |
| Year → monthly | A verified yearly compilation covers every selected month and at least one exists |
| Year → both | Both yearly actions above qualify |

If no operation qualifies, show “No older entries available for cleanup.” A missing month hides the month-specific action. A complete year can independently authorize its own daily cleanup.

**Every deletion requires a second popup.** Display the exact period, report types, file count, total bytes and surviving compilation. Use Cancel and Delete. Dismissing either dialog leaves all files untouched.

After confirmation acquire the same library lock and revalidate the exact selected URIs, IDs, contents and covering compilation. If anything changed, abort and refresh eligibility. Never expand a previously confirmed selection. Remove only the listed daily or monthly files. Preserve yearly reports, restore files, Constants, cover assets and active segments. Record each successful removal. On partial failure report what remains and rebuild the list. Never resume destructive work automatically after a restart.

## 8. Verification before enabling deletion

Create `app/src/test/java/com/gabriel/komiunku/VersioningTest.kt` from line 1. Start with pure Kotlin tests using fixed instants and simulated document failures.

- [ ] A → B → C keeps A and C. A → B → A removes the net change. Missing, empty and explicitly cleared values stay distinct.
- [ ] Register December 23. No compilation on December 31. On January 1 generate December and the year once. Reopen February 15 and catch up January only.
- [ ] Change A → B Monday and B → A Tuesday. The monthly summary is empty. Restoring Monday from the yearly file alone must still produce B.
- [ ] Compare restoration using originals, monthly only and yearly only. Results must match for a date inside a month and for the complete period.
- [ ] Restore V5 → V3, edit again that afternoon, then restore V5. Verify the backup, both daily segments, restore records and original history survive.
- [ ] A missing, incomplete, corrupted or foreign compilation cannot authorize deletion. Cancel and outside taps remove zero files.
- [ ] Replace a file between preview and confirmation. Cleanup aborts. Simulate denied deletion halfway through and verify the remaining actions.
- [ ] Restart after cleanup. Deleted daily and monthly files stay removed. Individual daily targets remain accessible from the surviving year.
- [ ] On a disposable Android folder, interrupt a save and a multi-manga restore. Verify recovery preserves history, cover data, chapter files and anonymous mode.

Run from the project root after implementing the Kotlin changes.

```powershell
.\gradlew.bat --offline :app:testDebugUnitTest :app:assembleDebug
```

A successful build does not verify provider permissions, background scheduling or deletion recovery. Check those separately before using a real library.
