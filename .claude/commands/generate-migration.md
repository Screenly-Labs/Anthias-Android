Generate a Room database migration for the anthias-android project. Run this after changing any `@Entity` class.

## Step 1 — Read current version

Read `app/src/main/kotlin/io/screenly/anthias/android/backend/database/AppDatabase.kt` and extract the current version number N.

## Step 2 — Snapshot the old schema

Read `app/schemas/io.screenly.anthias.android.backend.database.AppDatabase/{N}.json`. This is the baseline.

## Step 3 — Bump version and generate new schema

Edit `AppDatabase.kt`: change `version = {N}` to `version = {N+1}`.

Run:
```
./gradlew :app:kspDebugKotlin
```

This regenerates the schema. Read the new file at `app/schemas/io.screenly.anthias.android.backend.database.AppDatabase/{N+1}.json`.

## Step 4 — Diff the schemas and write SQL

Compare every table in old vs new schema. For each difference write the appropriate SQL:

**Added column** (only valid in SQLite if nullable OR has a default):
```sql
ALTER TABLE `table` ADD COLUMN `col` TYPE [NOT NULL DEFAULT value];
```
If the new column is NOT NULL, use `NOT NULL DEFAULT <sensible_value>`.

**Dropped column, changed type, or changed nullability** — SQLite cannot ALTER columns, so recreate the table:
```sql
CREATE TABLE `table_new` ( <exact createSql from new schema, replacing ${TABLE_NAME} with the table name> );
INSERT INTO `table_new` SELECT <columns, using COALESCE(col, default) for any newly NOT NULL columns that could have NULLs> FROM `table`;
DROP TABLE `table`;
ALTER TABLE `table_new` RENAME TO `table`;
```

**New table**: use the `createSql` from the new schema (replace `${TABLE_NAME}` with the table name).

**Dropped table**:
```sql
DROP TABLE `table`;
```

Write all statements to `app/src/main/assets/migrations/{N}_{N+1}.sql`, one statement per line, each ending with `;`.

Rules:
- Copy `createSql` from the schema JSON verbatim — it is the authoritative Room definition. Replace `${TABLE_NAME}` with the actual table name.
- Do NOT add `DEFAULT` clauses to `CREATE TABLE` statements (Room omits them by design).
- Preserve all existing data. Never drop a table that should keep its rows.
- For a NOT NULL column added to a table that already has rows, use either `ALTER TABLE ... ADD COLUMN ... NOT NULL DEFAULT <value>` or the table-recreation path with `COALESCE`.

## Step 5 — Wire the migration in AppDatabase.kt

Add `FileMigration(context, {N}, {N+1})` to the `addMigrations(...)` call.

If there is no `addMigrations(...)` yet, add one:
```kotlin
).addMigrations(
    FileMigration(context, {N}, {N+1}),
)
.apply {
```

If one already exists, append to the list.

Make sure `import io.screenly.anthias.android.backend.database.migrations.FileMigration` is present.

## Step 6 — Verify

Run:
```
./gradlew :app:kspDebugKotlin
```

Confirm `BUILD SUCCESSFUL`. Report what changed and what SQL was generated.
