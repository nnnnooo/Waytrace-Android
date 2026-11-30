package com.waytrace.android.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.waytrace.android.core.Prefs
import java.io.File

/**
 * 备份导出 / 恢复。
 *
 * 导出：把 `backup_exported_at` 写进 app_backup_state，落盘后整库复制成
 * `Waytrace16-Backup.sqlite`，可直接被 iOS 端读取。
 * 恢复：直接 ATTACH 备份库按列名搬运，覆盖或合并两种模式；
 * 收尾时执行与 iOS 相同的「过旧未闭合停留自动闭合」，避免跨天幽灵停留。
 */
object BackupManager {

    data class OpResult(val success: Boolean, val message: String)

    private const val STALE_THRESHOLD = 30 * 60 * 1000L

    // ------------------------------------------------------------ 导出

    fun export(context: Context, uri: Uri): OpResult {
        return try {
            Store.init(context)
            val db = Store.db()
            val epochSeconds = System.currentTimeMillis() / 1000.0
            db.putBackupState(
                "backup_exported_at",
                epochSeconds.toString().toByteArray(Charsets.US_ASCII)
            )
            // 省市县点亮状态一并写进 app_backup_state，iOS 读同一把键即可还原
            ChinaRegionsStore.writeToBackupState()
            // 偏好、护照印章、必去状态同样写进备份库（iOS 恢复时按同名键读取）
            UserPrefsBackup.syncToBackup()
            // 日历导出标记：换机恢复后避免同一批停留被重复写入系统日历
            com.waytrace.android.export.CalendarExport.syncToBackupState()
            // 优先用 SQLite VACUUM INTO 生成独立单文件快照（不带 WAL 依赖，最安全）；低版本兜底 flushToDisk 拷贝
            val snapshotFile = File(context.cacheDir, "waytrace-export-${System.currentTimeMillis()}.sqlite")
            val sourceFile = try {
                val escaped = snapshotFile.absolutePath.replace("'", "''")
                db.writableDatabase.execSQL("VACUUM INTO '$escaped'")
                if (snapshotFile.exists() && snapshotFile.length() > 0) snapshotFile else null
            } catch (_: Throwable) {
                null
            } ?: run {
                db.flushToDisk()
                db.databaseFile()
            }
            if (!sourceFile.exists()) return OpResult(false, "数据库文件不存在")

            val sizeKb = try {
                val output = context.contentResolver.openOutputStream(uri)
                    ?: return OpResult(false, "无法写入所选位置")
                output.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                }
                sourceFile.length() / 1024
            } finally {
                if (sourceFile == snapshotFile) runCatching { snapshotFile.delete() }
            }
            OpResult(true, "已导出备份（约 $sizeKb KB），可直接在 iPhone 上恢复")
        } catch (t: Throwable) {
            OpResult(false, "导出失败：${t.message ?: "未知错误"}")
        }
    }

    // ------------------------------------------------------------ 导入

    fun import(context: Context, uri: Uri, merge: Boolean): OpResult {
        var temp: File? = null
        return try {
            Store.init(context)
            val target = File(context.cacheDir, "waytrace-import-${System.currentTimeMillis()}.sqlite")
            temp = target
            val input = context.contentResolver.openInputStream(uri)
                ?: return OpResult(false, "无法读取所选文件")
            input.use { source ->
                target.outputStream().use { out -> source.copyTo(out) }
            }
            val result = importFromFile(context, target, merge)
            result
        } catch (t: Throwable) {
            OpResult(false, "恢复失败：${t.message ?: "未知错误"}")
        } finally {
            runCatching { temp?.delete() }
        }
    }

    private fun importFromFile(context: Context, file: File, merge: Boolean): OpResult {
        if (!file.exists() || file.length() < 1024) {
            return OpResult(false, "备份文件为空或已损坏")
        }

        var probe: SQLiteDatabase? = null
        var exportedAt: Long? = null
        var chunkCount = 0
        var stayCount = 0
        try {
            val opened = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
            probe = opened
            val tables = HashSet<String>()
            opened.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.let { tables.add(it) }
                }
            }
            if (!tables.contains("stays") && !tables.contains("track_chunks")) {
                return OpResult(false, "这不是漫迹的备份文件")
            }
            exportedAt = readExportedAt(opened)
            chunkCount = countOf(opened, "track_chunks")
            stayCount = countOf(opened, "stays")
        } catch (t: Throwable) {
            return OpResult(false, "无法打开备份文件：${t.message ?: "格式不兼容"}")
        } finally {
            runCatching { probe?.close() }
        }

        val db = Store.db()
        val writable = db.writableDatabase
        val path = file.absolutePath.replace("'", "''")
        writable.execSQL("ATTACH DATABASE '$path' AS backup")
        try {
            // 旧版 iOS 备份缺后加的列；不补会让下面整条 SELECT 失败（iOS 同样先 ALTER）
            ensureColumn(writable, "stays", "mood_raw")
            ensureColumn(writable, "trips", "activity_raw")
            ensureColumn(writable, "trips", "cover_emoji")
            ensureColumn(writable, "track_chunks", "trip_id")

            writable.beginTransaction()
            try {
                if (!merge) clearBusinessTablesIn(writable)
                val conflict = if (merge) "INSERT OR IGNORE" else "INSERT OR REPLACE"

                copyTable(
                    writable, "轨迹",
                    "$conflict INTO track_chunks (id, start_date, end_date, distance, point_count, min_lat, " +
                        "max_lat, min_lon, max_lon, mode_raw, points_data, trip_id) " +
                        "SELECT id, start_date, end_date, distance, point_count, min_lat, max_lat, min_lon, " +
                        "max_lon, mode_raw, points_data, trip_id FROM backup.track_chunks"
                )
                copyTable(
                    writable, "停留",
                    "$conflict INTO stays (id, arrival, departure, latitude, longitude, sample_count, place_name, " +
                        "category_raw, street, city, region, country, country_code, is_landmark, tag_state_raw, " +
                        "custom_name, note, source_raw, time_zone_id, mood_raw) " +
                        "SELECT id, arrival, departure, latitude, longitude, sample_count, place_name, " +
                        "category_raw, street, city, region, country, country_code, is_landmark, tag_state_raw, " +
                        "custom_name, note, source_raw, time_zone_id, mood_raw FROM backup.stays"
                )
                copyTable(
                    writable, "旅程",
                    "$conflict INTO trips (id, title, start_date, end_date, notes, cover_emoji, activity_raw) " +
                        "SELECT id, title, start_date, end_date, notes, cover_emoji, activity_raw FROM backup.trips"
                )
                copyTable(
                    writable, "地点规则",
                    "$conflict INTO place_rules (id, name, category_raw, latitude, longitude, is_active, radius, " +
                        "min_dwell_minutes) SELECT id, name, category_raw, latitude, longitude, is_active, radius, " +
                        "min_dwell_minutes FROM backup.place_rules"
                )
                copyTable(
                    writable, "隐私区域",
                    "$conflict INTO privacy_zones (id, name, latitude, longitude, radius) " +
                        "SELECT id, name, latitude, longitude, radius FROM backup.privacy_zones"
                )
                copyTable(
                    writable, "备份状态",
                    "$conflict INTO app_backup_state (key, payload) " +
                        "SELECT key, payload FROM backup.app_backup_state"
                )
                writable.setTransactionSuccessful()
            } finally {
                writable.endTransaction()
            }
        } catch (t: Throwable) {
            // 事务已回滚：覆盖模式下原始库仍在，不能报"恢复完成"
            return OpResult(false, "恢复失败，原有数据已保留：${t.message ?: "备份格式不兼容"}")
        } finally {
            runCatching { writable.execSQL("DETACH DATABASE backup") }
        }

        closeStaleOpenStays(exportedAt)
        Store.invalidateRules()
        Store.refresh()
        // 备份里若带省市县数据，按同一模式恢复（iOS 的 china_regions 键）
        ChinaRegionsStore.restoreFromBackupState(merge)
        // 偏好 / 护照 / 必去状态同样以备份库为准重新载入
        UserPrefsBackup.applyFromBackup()
        com.waytrace.android.export.CalendarExport.restoreFromBackupState(merge)
        MustSeeStore.load()
        PassportStore.load()

        val mode = if (merge) "合并" else "覆盖"
        return OpResult(
            true,
            "${mode}恢复完成：轨迹 $chunkCount 段、停留 $stayCount 处"
        )
    }

    /** 备份库缺列时补一列空 TEXT，避免旧备份在覆盖恢复时被整表跳过 */
    private fun ensureColumn(db: SQLiteDatabase, table: String, column: String) {
        val exists = db.rawQuery("PRAGMA backup.table_info($table)", null).use { cursor ->
            val names = HashSet<String>()
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0) names.add(cursor.getString(nameIdx))
            }
            names.contains(column)
        }
        if (!exists) {
            runCatching { db.execSQL("ALTER TABLE backup.$table ADD COLUMN $column TEXT") }
        }
    }

    /** 与 WaytraceDb.clearBusinessTables 等价，但在调用方已开启的事务内执行 */
    private fun clearBusinessTablesIn(db: SQLiteDatabase) {
        for (table in listOf("track_chunks", "stays", "trips", "place_rules", "privacy_zones")) {
            db.delete(table, null, null)
        }
    }

    /** 搬运失败必须抛出，让外层事务整体回滚，而不是留半库数据还报成功 */
    private fun copyTable(db: SQLiteDatabase, label: String, sql: String) {
        try {
            db.execSQL(sql)
        } catch (t: Throwable) {
            throw IllegalStateException("搬运${label}失败：${t.message ?: "备份格式不兼容"}", t)
        }
    }

    private fun countOf(db: SQLiteDatabase, table: String): Int {
        return runCatching {
            db.rawQuery("SELECT COUNT(*) FROM $table", null).use { cursor ->
                if (cursor.moveToNext()) cursor.getInt(0) else 0
            }
        }.getOrDefault(0)
    }

    /** 读取备份导出时间；旧备份没有该键时退化为库里最大的时间戳 */
    private fun readExportedAt(db: SQLiteDatabase): Long? {
        val stored = runCatching {
            db.rawQuery("SELECT payload FROM app_backup_state WHERE key = 'backup_exported_at'", null).use { cursor ->
                if (cursor.moveToNext() && !cursor.isNull(0)) cursor.getBlob(0) else null
            }
        }.getOrNull()
        if (stored != null) {
            val text = String(stored, Charsets.US_ASCII).trim()
            val seconds = text.toDoubleOrNull()
            if (seconds != null && seconds > 0) return Math.round(seconds * 1000.0)
        }

        val sql = """
            SELECT MAX(ts) FROM (
                SELECT MAX(arrival) AS ts FROM stays
                UNION ALL SELECT MAX(departure) AS ts FROM stays
                UNION ALL SELECT MAX(end_date) AS ts FROM track_chunks
            )
        """.trimIndent()
        val maxSeconds = runCatching {
            db.rawQuery(sql, null).use { cursor ->
                if (cursor.moveToNext() && !cursor.isNull(0)) cursor.getDouble(0) else 0.0
            }
        }.getOrDefault(0.0)
        if (maxSeconds > 0) return Math.round(maxSeconds * 1000.0)
        return null
    }

    /**
     * 与 iOS `closeStaleRestoredOpenStays` 等价：
     * 未开启记录，或备份时间距现在超过 30 分钟时，把 departure 为空的停留闭合，
     * 闭合点取 min(备份时间, 现在) 且不早于 arrival + 5 分钟。
     */
    private fun closeStaleOpenStays(exportedAt: Long?) {
        val now = System.currentTimeMillis()
        val trackingEnabled = Prefs.enabled
        val open = Store.db().openStays()
        if (open.isEmpty()) return

        for (stay in open) {
            val reference = exportedAt ?: stay.arrival
            val isStale = now - reference > STALE_THRESHOLD
            if (trackingEnabled && !isStale) continue

            val upperBound = minOf(exportedAt ?: (stay.arrival + 5 * 60 * 1000L), now)
            val departure = maxOf(stay.arrival + 5 * 60 * 1000L, upperBound)
            Store.db().upsertStay(stay.copy(departure = departure))
        }
    }

    fun defaultFileName(now: Long = System.currentTimeMillis()): String {
        return "Waytrace16-Backup.sqlite"
    }
}
