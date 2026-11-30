package com.waytrace.android.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

/**
 * 原生 SQLiteOpenHelper 实现的数据库层。
 *
 * 关键约束：**不使用 Room**。表名、列名、列顺序、时间单位（Unix 秒，REAL）全部与
 * iOS `waytrace16.sqlite` 保持一致，从而可以直接互换备份文件。
 */
class WaytraceDb private constructor(private val appContext: Context) :
    SQLiteOpenHelper(appContext, DB_NAME, null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        createSchema(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // schema 由 iOS 定义，Android 侧不自行演进，保持 1 个版本
    }

    private fun createSchema(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS track_chunks (
                id TEXT PRIMARY KEY,
                start_date REAL NOT NULL,
                end_date REAL NOT NULL,
                distance REAL NOT NULL,
                point_count INTEGER NOT NULL,
                min_lat REAL NOT NULL,
                max_lat REAL NOT NULL,
                min_lon REAL NOT NULL,
                max_lon REAL NOT NULL,
                mode_raw TEXT NOT NULL,
                points_data BLOB NOT NULL
            );
            """.trimIndent()
        )
        // 与 iOS 相同：trip_id 通过 ALTER 追加在最后，保证列顺序完全一致
        runCatching { db.execSQL("ALTER TABLE track_chunks ADD COLUMN trip_id TEXT;") }
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_chunks_start ON track_chunks(start_date);")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS stays (
                id TEXT PRIMARY KEY,
                arrival REAL NOT NULL,
                departure REAL,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                sample_count INTEGER NOT NULL,
                place_name TEXT,
                category_raw TEXT,
                street TEXT,
                city TEXT,
                region TEXT,
                country TEXT,
                country_code TEXT,
                is_landmark INTEGER NOT NULL,
                tag_state_raw INTEGER NOT NULL,
                custom_name TEXT,
                note TEXT,
                source_raw TEXT,
                time_zone_id TEXT,
                mood_raw TEXT
            );
            """.trimIndent()
        )
        runCatching { db.execSQL("ALTER TABLE stays ADD COLUMN mood_raw TEXT;") }
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_stays_arrival ON stays(arrival);")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS trips (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                start_date REAL NOT NULL,
                end_date REAL,
                notes TEXT NOT NULL,
                cover_emoji TEXT NOT NULL,
                activity_raw TEXT
            );
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_trips_start ON trips(start_date);")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS privacy_zones (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                radius REAL NOT NULL
            );
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS place_rules (
                id TEXT PRIMARY KEY,
                name TEXT NOT NULL,
                category_raw TEXT,
                latitude REAL NOT NULL,
                longitude REAL NOT NULL,
                is_active INTEGER NOT NULL,
                radius REAL NOT NULL,
                min_dwell_minutes INTEGER NOT NULL
            );
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS app_backup_state (
                key TEXT PRIMARY KEY,
                payload BLOB NOT NULL
            );
            """.trimIndent()
        )
    }

    // ---------------------------------------------------------------- 时间换算

    private fun toSeconds(millis: Long): Double = millis / 1000.0
    private fun toMillis(seconds: Double): Long = Math.round(seconds * 1000.0)

    // ---------------------------------------------------------------- 轨迹切片

    fun insertChunk(chunk: TrackChunk) {
        val values = ContentValues().apply {
            put("id", chunk.id)
            put("start_date", toSeconds(chunk.startDate))
            put("end_date", toSeconds(chunk.endDate))
            put("distance", chunk.distance)
            put("point_count", chunk.pointCount)
            put("min_lat", chunk.minLat)
            put("max_lat", chunk.maxLat)
            put("min_lon", chunk.minLon)
            put("max_lon", chunk.maxLon)
            put("mode_raw", chunk.modeRaw)
            put("trip_id", chunk.tripId)
            put("points_data", chunk.pointsData)
        }
        writableDatabase.insertWithOnConflict(TABLE_CHUNKS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteChunk(id: String) {
        writableDatabase.delete(TABLE_CHUNKS, "id = ?", arrayOf(id))
    }

    fun updateChunkMode(id: String, modeRaw: String) {
        val values = ContentValues().apply { put("mode_raw", modeRaw) }
        writableDatabase.update(TABLE_CHUNKS, values, "id = ?", arrayOf(id))
    }

    fun chunksBetween(fromMillis: Long, toMillis: Long): List<TrackChunk> {
        val sql = """
            SELECT id, start_date, end_date, distance, point_count, min_lat, max_lat, min_lon, max_lon,
                   mode_raw, trip_id, points_data
            FROM track_chunks
            WHERE end_date >= ? AND start_date <= ?
            ORDER BY start_date ASC
        """.trimIndent()
        return queryChunks(sql, arrayOf(toSeconds(fromMillis).toString(), toSeconds(toMillis).toString()))
    }

    fun allChunks(): List<TrackChunk> {
        val sql = """
            SELECT id, start_date, end_date, distance, point_count, min_lat, max_lat, min_lon, max_lon,
                   mode_raw, trip_id, points_data
            FROM track_chunks ORDER BY start_date ASC
        """.trimIndent()
        return queryChunks(sql, emptyArray())
    }

    private fun queryChunks(sql: String, args: Array<String>): List<TrackChunk> {
        val out = ArrayList<TrackChunk>()
        val cursor = runCatching { readableDatabase.rawQuery(sql, args) }.getOrNull() ?: return out
        cursor.use { c ->
            while (c.moveToNext()) {
                out.add(
                    TrackChunk(
                        id = c.getString(0),
                        startDate = toMillis(c.getDouble(1)),
                        endDate = toMillis(c.getDouble(2)),
                        distance = c.getDouble(3),
                        pointCount = c.getInt(4),
                        minLat = c.getDouble(5),
                        maxLat = c.getDouble(6),
                        minLon = c.getDouble(7),
                        maxLon = c.getDouble(8),
                        modeRaw = c.getString(9) ?: "unknown",
                        tripId = if (c.isNull(10)) null else c.getString(10),
                        pointsData = c.getBlob(11) ?: ByteArray(0)
                    )
                )
            }
        }
        return out
    }

    // ---------------------------------------------------------------- 停留

    fun upsertStay(stay: Stay) {
        writableDatabase.insertWithOnConflict(TABLE_STAYS, null, stayValues(stay), SQLiteDatabase.CONFLICT_REPLACE)
    }

    private fun stayValues(stay: Stay): ContentValues = ContentValues().apply {
        put("id", stay.id)
        put("arrival", toSeconds(stay.arrival))
        if (stay.departure == null) putNull("departure") else put("departure", toSeconds(stay.departure))
        put("latitude", stay.lat)
        put("longitude", stay.lon)
        put("sample_count", stay.sampleCount)
        put("place_name", stay.placeName)
        put("category_raw", stay.categoryRaw)
        put("street", stay.street)
        put("city", stay.city)
        put("region", stay.region)
        put("country", stay.country)
        put("country_code", stay.countryCode)
        put("is_landmark", if (stay.isLandmark) 1 else 0)
        put("tag_state_raw", stay.tagStateRaw)
        put("custom_name", stay.customName)
        put("note", stay.note)
        put("source_raw", stay.sourceRaw)
        put("time_zone_id", stay.timeZoneId)
        put("mood_raw", stay.moodRaw)
    }

    fun deleteStay(id: String) {
        writableDatabase.delete(TABLE_STAYS, "id = ?", arrayOf(id))
    }

    fun staysBetween(fromMillis: Long, toMillis: Long): List<Stay> {
        val sql = """
            SELECT $STAY_COLUMNS FROM stays
            WHERE (departure IS NULL OR departure >= ?) AND arrival <= ?
            ORDER BY arrival ASC
        """.trimIndent()
        return queryStays(sql, arrayOf(toSeconds(fromMillis).toString(), toSeconds(toMillis).toString()))
    }

    fun allStays(): List<Stay> {
        return queryStays("SELECT $STAY_COLUMNS FROM stays ORDER BY arrival ASC", emptyArray())
    }

    fun openStays(): List<Stay> {
        return queryStays("SELECT $STAY_COLUMNS FROM stays WHERE departure IS NULL ORDER BY arrival DESC", emptyArray())
    }

    private fun queryStays(sql: String, args: Array<String>): List<Stay> {
        val out = ArrayList<Stay>()
        val cursor = runCatching { readableDatabase.rawQuery(sql, args) }.getOrNull() ?: return out
        cursor.use { c ->
            while (c.moveToNext()) {
                out.add(
                    Stay(
                        id = c.getString(0),
                        arrival = toMillis(c.getDouble(1)),
                        departure = if (c.isNull(2)) null else toMillis(c.getDouble(2)),
                        lat = c.getDouble(3),
                        lon = c.getDouble(4),
                        sampleCount = c.getInt(5),
                        placeName = if (c.isNull(6)) null else c.getString(6),
                        categoryRaw = if (c.isNull(7)) null else c.getString(7),
                        street = if (c.isNull(8)) null else c.getString(8),
                        city = if (c.isNull(9)) null else c.getString(9),
                        region = if (c.isNull(10)) null else c.getString(10),
                        country = if (c.isNull(11)) null else c.getString(11),
                        countryCode = if (c.isNull(12)) null else c.getString(12),
                        isLandmark = c.getInt(13) != 0,
                        tagStateRaw = c.getInt(14),
                        customName = if (c.isNull(15)) null else c.getString(15),
                        note = if (c.isNull(16)) null else c.getString(16),
                        sourceRaw = if (c.isNull(17)) null else c.getString(17),
                        timeZoneId = if (c.isNull(18)) null else c.getString(18),
                        moodRaw = if (c.isNull(19)) null else c.getString(19)
                    )
                )
            }
        }
        return out
    }

    // ---------------------------------------------------------------- 旅程

    fun allTrips(): List<Trip> {
        val out = ArrayList<Trip>()
        val cursor = runCatching {
            readableDatabase.rawQuery(
                "SELECT id, title, start_date, end_date, notes, cover_emoji, activity_raw FROM trips ORDER BY start_date DESC",
                emptyArray()
            )
        }.getOrNull() ?: return out
        cursor.use { c ->
            while (c.moveToNext()) {
                out.add(
                    Trip(
                        id = c.getString(0),
                        title = c.getString(1) ?: "",
                        startDate = toMillis(c.getDouble(2)),
                        endDate = if (c.isNull(3)) null else toMillis(c.getDouble(3)),
                        notes = c.getString(4) ?: "",
                        coverEmoji = c.getString(5) ?: "🧭",
                        activityRaw = if (c.isNull(6)) null else c.getString(6)
                    )
                )
            }
        }
        return out
    }

    fun upsertTrip(trip: Trip) {
        val values = ContentValues().apply {
            put("id", trip.id)
            put("title", trip.title)
            put("start_date", toSeconds(trip.startDate))
            if (trip.endDate == null) putNull("end_date") else put("end_date", toSeconds(trip.endDate))
            put("notes", trip.notes)
            put("cover_emoji", trip.coverEmoji)
            put("activity_raw", trip.activityRaw)
        }
        writableDatabase.insertWithOnConflict("trips", null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** 删除旅程时一并解除轨迹关联，轨迹本身保留 */
    fun deleteTrip(id: String) {
        writableDatabase.delete("trips", "id = ?", arrayOf(id))
        val values = ContentValues().apply { putNull("trip_id") }
        writableDatabase.update("track_chunks", values, "trip_id = ?", arrayOf(id))
    }

    fun chunksForTrip(tripId: String): List<TrackChunk> {
        val sql = """
            SELECT id, start_date, end_date, distance, point_count, min_lat, max_lat, min_lon, max_lon,
                   mode_raw, trip_id, points_data
            FROM track_chunks WHERE trip_id = ? ORDER BY start_date ASC
        """.trimIndent()
        return queryChunks(sql, arrayOf(tripId))
    }

    fun updateChunkTrip(id: String, tripId: String?) {
        val values = ContentValues().apply {
            if (tripId == null) putNull("trip_id") else put("trip_id", tripId)
        }
        writableDatabase.update("track_chunks", values, "id = ?", arrayOf(id))
    }

    // ---------------------------------------------------------------- 地点规则

    fun activeRules(): List<PlaceRule> = queryRules("WHERE is_active = 1")

    /** 全部规则（含不活跃），地点管理页需要展示“不活跃”标签 */
    fun allRules(): List<PlaceRule> = queryRules("")

    private fun queryRules(where: String): List<PlaceRule> {
        val out = ArrayList<PlaceRule>()
        val cursor = runCatching {
            readableDatabase.rawQuery(
                "SELECT id, name, category_raw, latitude, longitude, is_active, radius, min_dwell_minutes " +
                    "FROM place_rules $where ORDER BY is_active DESC, name ASC",
                emptyArray()
            )
        }.getOrNull() ?: return out
        cursor.use { c ->
            while (c.moveToNext()) {
                out.add(
                    PlaceRule(
                        id = c.getString(0),
                        name = c.getString(1) ?: "",
                        categoryRaw = if (c.isNull(2)) null else c.getString(2),
                        lat = c.getDouble(3),
                        lon = c.getDouble(4),
                        isActive = c.getInt(5) != 0,
                        radius = c.getDouble(6),
                        minDwellMinutes = c.getInt(7)
                    )
                )
            }
        }
        return out
    }

    fun upsertRule(rule: PlaceRule) {
        val values = ContentValues().apply {
            put("id", rule.id)
            put("name", rule.name)
            put("category_raw", rule.categoryRaw)
            put("latitude", rule.lat)
            put("longitude", rule.lon)
            put("is_active", if (rule.isActive) 1 else 0)
            put("radius", rule.radius)
            put("min_dwell_minutes", rule.minDwellMinutes)
        }
        writableDatabase.insertWithOnConflict(TABLE_RULES, null, values, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun deleteRule(id: String) {
        writableDatabase.delete(TABLE_RULES, "id = ?", arrayOf(id))
    }

    // ---------------------------------------------------------------- 隐私区域

    fun privacyZones(): List<PrivacyZone> {
        val out = ArrayList<PrivacyZone>()
        val cursor = runCatching {
            readableDatabase.rawQuery("SELECT id, name, latitude, longitude, radius FROM privacy_zones", emptyArray())
        }.getOrNull() ?: return out
        cursor.use { c ->
            while (c.moveToNext()) {
                out.add(
                    PrivacyZone(
                        id = c.getString(0),
                        name = c.getString(1) ?: "",
                        lat = c.getDouble(2),
                        lon = c.getDouble(3),
                        radius = c.getDouble(4)
                    )
                )
            }
        }
        return out
    }

    fun savePrivacyZone(zone: PrivacyZone) {
        val values = ContentValues().apply {
            put("id", zone.id)
            put("name", zone.name)
            put("latitude", zone.lat)
            put("longitude", zone.lon)
            put("radius", zone.radius)
        }
        writableDatabase.insertWithOnConflict(
            "privacy_zones", null, values,
            android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    fun deletePrivacyZone(id: String) {
        writableDatabase.delete("privacy_zones", "id = ?", arrayOf(id))
    }

    // ---------------------------------------------------------------- 附加状态

    fun putBackupState(key: String, payload: ByteArray) {
        val values = ContentValues().apply {
            put("key", key)
            put("payload", payload)
        }
        runCatching {
            writableDatabase.insertWithOnConflict(TABLE_STATE, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun getBackupState(key: String): ByteArray? {
        val cursor = runCatching {
            readableDatabase.rawQuery("SELECT payload FROM app_backup_state WHERE key = ?", arrayOf(key))
        }.getOrNull() ?: return null
        cursor.use { c ->
            if (c.moveToNext() && !c.isNull(0)) return c.getBlob(0)
        }
        return null
    }

    // ---------------------------------------------------------------- 维护

    /** 覆盖式恢复前清空业务表（保留 app_backup_state 由调用方决定） */
    fun clearBusinessTables() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete(TABLE_CHUNKS, null, null)
            db.delete(TABLE_STAYS, null, null)
            db.delete("trips", null, null)
            db.delete(TABLE_RULES, null, null)
            db.delete("privacy_zones", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun tableCounts(): Map<String, Int> {
        val result = LinkedHashMap<String, Int>()
        for (table in listOf(TABLE_CHUNKS, TABLE_STAYS, "trips", TABLE_RULES, "privacy_zones")) {
            val cursor = runCatching { readableDatabase.rawQuery("SELECT COUNT(*) FROM $table", emptyArray()) }.getOrNull()
            if (cursor != null) {
                cursor.use { c -> result[table] = if (c.moveToNext()) c.getInt(0) else 0 }
            }
        }
        return result
    }

    /** 导出前把内存中的 WAL/事务落盘，保证拷出去的文件是完整的 */
    fun flushToDisk() {
        runCatching { writableDatabase.execSQL("PRAGMA wal_checkpoint(FULL);") }
        close()
        // 重新打开，避免调用方拿到已关闭的句柄
        runCatching { writableDatabase }
    }

    fun databaseFile(): File = appContext.getDatabasePath(DB_NAME)

    companion object {
        const val DB_NAME = "waytrace16.sqlite"
        private const val DB_VERSION = 1

        private const val TABLE_CHUNKS = "track_chunks"
        private const val TABLE_STAYS = "stays"
        private const val TABLE_RULES = "place_rules"
        private const val TABLE_STATE = "app_backup_state"

        private const val STAY_COLUMNS =
            "id, arrival, departure, latitude, longitude, sample_count, place_name, category_raw, street, " +
                "city, region, country, country_code, is_landmark, tag_state_raw, custom_name, note, " +
                "source_raw, time_zone_id, mood_raw"

        @Volatile
        private var instance: WaytraceDb? = null

        fun get(context: Context): WaytraceDb {
            return instance ?: synchronized(this) {
                instance ?: WaytraceDb(context).also { instance = it }
            }
        }
    }
}
