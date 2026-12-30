---
name: check-migration
description: Check whether the database migrations on the current branch are safe for people who already have the app, compared with origin's default branch (main or master). Lists tables and columns added, changed and dropped, finds data that is deleted or cut, and ends with a SAFE / SAFE WITH NOTES / NOT SAFE verdict. Use when asked to "check the migration", "is this migration safe", "is it destructive", or before a release or pull request that touches Room.
---

# Check the migration against origin

**Goal:** answer one question with proof: *when someone updates from any released version to this branch, do they keep their data?*

**Read only.** Do not edit code, commit, push, or install anything on a phone. Report problems and let the user decide.

## Words used here

| Word | Meaning |
|---|---|
| **Constructive** | Only adds: new tables, new columns with a default or null, new indexes. Old rows stay as they are. |
| **Destructive** | Drops a table or column, deletes rows, or lets Room wipe the database. |
| **Rebuild** | Creates a new table, copies rows, drops the old one, renames. Safe only if every wanted row and column is copied. |
| **Truncating** | SQLite has no `TRUNCATE`. Look for `DELETE` without `WHERE`, `clearAllTables()`, a copy that leaves out rows or columns, and values that are shortened (`substr`, `CAST`). |

## The databases

| Database | Class | Built in |
|---|---|---|
| Chats, messages, models, images | `core/database/TinyModelsDatabase.kt`, SQL and the list of steps in `core/database/Migrations.kt` | `di/DatabaseModule.kt` |
| Games | `data/games/GamesDatabase.kt` | `di/GamesModule.kt` |
| Documents | `data/documents/DocumentsDatabase.kt` | `di/DocumentsModule.kt` |

This list can be out of date. Step 1 finds every `@Database`, so trust that result and check each one. `exportSchema` is `false`, so there are no schema JSON files to compare: read the entities and the SQL.

## Step 1: What changed

Compare from the point where the branch left origin, with uncommitted edits included.

```bash
git fetch -q origin
BASE=$(git symbolic-ref --short refs/remotes/origin/HEAD); MB=$(git merge-base "$BASE" HEAD)
echo "branch $(git branch --show-current) | base $BASE | split at $(git rev-parse --short "$MB")"
for f in $( (git grep -lE '^@Database' "$MB" -- 'app/src/main/*.kt' | sed 's/^[^:]*://'; git grep --untracked -lE '^@Database' -- 'app/src/main/*.kt') | sort -u); do
  v() { grep -oE 'version = [0-9]+' | head -1; }
  echo "$(basename "$f"): split [$(git show "$MB:$f" 2>/dev/null | v)] origin [$(git show "$BASE:$f" 2>/dev/null | v)] here [$(cat "$f" 2>/dev/null | v)]"
done
echo "== files with entities, DAOs, migrations or builders that changed"
{ git diff --name-only "$MB" -- app/src/main; git ls-files -o --exclude-standard app/src/main; } | sort -u | while read -r f; do
  { cat "$f" 2>/dev/null; git show "$MB:$f" 2>/dev/null; } | grep -qE '@Entity|@Database|@Dao|: Migration\(|databaseBuilder|TypeConverter' && echo "$f"
done
true
```

Read the result like this:

- **Empty `split`, filled `here`:** a new database file. It starts empty, so nothing old can be lost.
- **Filled `split`, empty `here`:** a database was removed or renamed. Its data is orphaned: **NOT SAFE** unless it is copied somewhere.
- **`here` is higher:** a real migration. Do every step below.
- **Same version:** no migration runs. Then no entity may have changed at all; see step 2.
- **`here` is lower than `origin`:** a downgrade. **NOT SAFE.**
- **`origin` is higher than `split`:** origin moved on. If both sides used the same new version number for different SQL, one side must be renumbered before merging: **NOT SAFE** until then.

## Step 2: Entities against the version

```bash
MB=$(git merge-base "$(git symbolic-ref --short refs/remotes/origin/HEAD)" HEAD)
{ git diff --name-only "$MB" -- app/src/main; git ls-files -o --exclude-standard app/src/main; } | sort -u | while read -r f; do
  { cat "$f" 2>/dev/null; git show "$MB:$f" 2>/dev/null; } | grep -qE '^ *@(Entity|Database)' && { echo "##### $f"; git diff "$MB" -- "$f"; }
done
true
```

Read each `@Entity` class before and after, and list every table, column, type, null rule, default, primary key, foreign key and index that differs.

- An entity changed but the version did not: Room refuses to open the database and the app **crashes at start**. **NOT SAFE.**
- The version went up but no entity changed: ask why.
- A new query in a DAO needs no migration.

## Step 3: Read the migration SQL

```bash
MB=$(git merge-base "$(git symbolic-ref --short refs/remotes/origin/HEAD)" HEAD)
echo "== lines changed in migrations"; git diff "$MB" -- '*Migration*.kt' ':!*/androidTest/*' ':!*/test/*' | grep -E '^[-+]' | grep -vE '^(\+\+\+|---)'
echo "== risky words added on this branch"
{ git diff "$MB" -- app/src/main; git ls-files -o --exclude-standard app/src/main | while read -r f; do sed 's/^/+/' "$f"; done; } |
  grep -nE '^\+' | grep -iE 'DROP +(TABLE|COLUMN|INDEX)|DELETE +FROM|TRUNCATE|clearAllTables|deleteDatabase|fallbackToDestructive|RENAME +(TO|COLUMN)|REPLACE +INTO|INSERT OR (REPLACE|IGNORE)'
true
```

- **An already released migration must never be edited.** Phones that ran the old text will not run it again. A `-` line inside an old `MIGRATION_x_y` is **NOT SAFE** unless it is only a comment.
- A `DELETE FROM` in a DAO is a normal user action. Inside a `migrate()` it is data loss. Say which one it is.
- `ADD COLUMN ... NOT NULL` needs a `DEFAULT`, or it fails on a table that has rows.
- For each **rebuild**, compare the column lists of the old table, the `INSERT INTO ... SELECT` and the new table, one by one. Name every column that is not copied, every `WHERE` or `JOIN` that can leave rows out, and every index or foreign key that is not made again.
- Column type, null rule, primary key and default in the SQL must match the entity. Room checks this after the migration and crashes on a difference.

To be sure about a new migration, build once and compare with the SQL that Room itself writes in `app/build/generated/ksp/debug/`, file `*Database_Impl.kt`, function `createAllTables`. Look at the file's date first: an old build proves nothing.

## Step 4: Can everyone get here

```bash
F=app/src/main/java/com/ai/tinymodels/core/database/TinyModelsDatabase.kt
for t in $(git tag --sort=creatordate); do echo "$t: $(git show "$t:$F" 2>/dev/null | grep -oE 'version = [0-9]+')"; done
echo "here: $(grep -oE 'version = [0-9]+' $F)"
echo "== written"; grep -ohE ': *Migration\([0-9]+, *[0-9]+\)|= object : Migration\([0-9]+, *[0-9]+\)' app/src/main/java/com/ai/tinymodels/core/database/Migrations.kt | grep -oE '[0-9]+, *[0-9]+' | sort -n | tr '\n' ';'; echo
echo "== used by the app (Migrations.ALL)"; sed -n '/val ALL:/,/^    )/p' app/src/main/java/com/ai/tinymodels/core/database/Migrations.kt | grep -oE 'MIGRATION_[0-9]+_[0-9]+' | tr '\n' ' '; echo
echo "== wipe rules"; git grep -nE 'fallbackToDestructive|databaseBuilder|WIPED_VERSIONS.*=' -- 'app/src/main/*.kt'
```

- Walk from **every released version** to `here`, one step at a time. Each step must be both written and listed in `Migrations.ALL`.
- Only `Migrations.WIPED_VERSIONS` (1, 2 and 3, never released) may start empty. A released version in that list is **NOT SAFE**.
- Plain `fallbackToDestructiveMigration(` must not come back: it turns any missing step into a **silent wipe** of all chats. Without it a missing step is a crash. Either way a gap from a released version is **NOT SAFE**.
- Because of this, an older app installed over a newer database crashes and does not wipe it. That is expected.

## Step 5: Data outside Room

```bash
MB=$(git merge-base "$(git symbolic-ref --short refs/remotes/origin/HEAD)" HEAD)
D() { git diff "$MB" -- app/src/main | grep -E "^$1" | grep -E 'PreferencesKey\(|preferencesDataStore|getSharedPreferences\(|const val PREFS_|const val NAME' | cut -c1-160; }
echo "== removed or renamed keys"; D '-'; echo "== added keys"; D '[+]'
echo "== stored enums and formats that lost or changed a value"; git diff "$MB" -- app/src/main/java/com/ai/tinymodels/domain app/src/main/java/com/ai/tinymodels/data | grep -E '^-.*(enum class|[A-Z_]{3,}\(")'
echo "== backup rules"; git diff --stat "$MB" -- app/src/main/res/xml/backup_rules.xml app/src/main/res/xml/data_extraction_rules.xml
true
```

- A removed or renamed key loses that setting. A key kept with a new type can crash.
- Enum names and game kinds are saved as text. A removed or renamed value must still be read without a crash.
- A new database or file that holds private data must be in **both** backup rule files.
- A saved file moved to a new folder needs code that moves the old one.

## Step 6: Run the migration tests

These run on the computer, without a phone. **Always run them**, even when no migration changed.

```bash
./gradlew :app:testDebugUnitTest --tests '*Migration*' -Pandroid.experimental.disableJdkImageTransform=true 2>&1 | grep -E 'FAILED|BUILD|error:'
python3 -I - <<'PY'
import glob, xml.etree.ElementTree as E
for p in sorted(glob.glob('app/build/test-results/testDebugUnitTest/*Migration*.xml')):
    r = E.parse(p).getroot(); print(r.get('name').split('.')[-1], 'tests', r.get('tests'), 'failed', int(r.get('failures')) + int(r.get('errors')))
    for c in r.iter('testcase'):
        f = c.find('failure')
        if f is not None: print('  FAILED:', c.get('name'), '|', (f.get('message') or '')[:600])
PY
echo "== versions tested"; grep -n 'private val released' app/src/test/java/com/ai/tinymodels/core/database/MigrationRunTest.kt
echo "== phone tests, not run here"; git grep -lE 'Migration' -- 'app/src/androidTest/*.kt'
```

`MigrationRunTest` fills a real SQLite database as each released app left it, runs `Migrations.ALL`, lets Room compare the result with today's entities, and checks that every old row is unchanged.

- Any failure is **NOT SAFE**. The message shows what Room expected and what it found.
- Every version from step 4 must be in its `released` list. A missing one is not proven: report it.
- A new migration that moves or changes data also needs its own rows in `fill()` and `rows()`. If it has none, say so.
- `androidTest` files need a phone. Say they were not run unless the user asked for it.

## The report

Use simple English and exactly these parts. Write "None" instead of leaving a part out. Link each claim to its file and line.

1. **Verdict** in one line, first: **SAFE**, **SAFE WITH NOTES** or **NOT SAFE**, and why.
2. **Versions:** one row per database: name, version on origin, version here, migration needed or not.
3. **Is it constructive?** Yes or no, for each new migration.
4. **Tables:** added, changed (with columns), dropped.
5. **Data deleted or cut:** drops, deletes, wipes, columns or rows not copied.
6. **Every released version:** can it reach this version, step by step.
7. **Other saved data:** settings, stored names, files, backup rules.
8. **Not checked:** what was not run or could not be proven.
9. **What to do next:** only real actions, most important first.

### How to choose the verdict

| Verdict | When |
|---|---|
| **NOT SAFE** | A released version can lose data, crash at start or miss a step; an old migration was edited; version numbers collide. |
| **SAFE WITH NOTES** | Nobody loses data now, but something deserves attention: no test for a new migration, a risky wipe rule that is not reached, data dropped on purpose. |
| **SAFE** | Only additions or no migration at all, every released version can get here, and nothing in the notes. |

Say which problems this branch **adds** and which were **already on origin**. If something could not be proven, do not write SAFE.
