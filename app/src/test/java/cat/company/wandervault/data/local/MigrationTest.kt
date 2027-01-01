package cat.company.wandervault.data.local

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDateTime
import java.time.ZonedDateTime

/**
 * Creates the database as each old version of the app did, from the exported schema files, and opens
 * it with the current version. Room checks the resulting tables against the entities when it opens it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MigrationTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    @Before
    fun deleteDatabase() {
        context.deleteDatabase(DATABASE)
    }

    @Test
    fun `there is one migration for every version`() {
        assertEquals(
            (1 until schema(CURRENT_VERSION).getInt("version")).map { it to it + 1 },
            WanderVaultDatabase.ALL_MIGRATIONS.map { it.startVersion to it.endVersion },
        )
    }

    @Test
    fun `every old version can be upgraded and keeps its data`() {
        for (version in 1 until CURRENT_VERSION) {
            context.deleteDatabase(DATABASE)
            val tables = createDatabase(version) { database ->
                schema(version).getJSONArray("entities").objects().forEach { database.insertRow(it) }
            }

            openCurrent { database ->
                tables.forEach { table ->
                    assertEquals("rows in $table from version $version", 1, database.int("SELECT COUNT(*) FROM $table"))
                }
                assertEquals("title", database.string("SELECT title FROM trips"))
                database.query("PRAGMA foreign_key_check").use { assertEquals("version $version", 0, it.count) }
            }
        }
    }

    @Test
    fun `transport moves from the destination to a leg of its own`() {
        createDatabase(5) {
            it.execSQL("INSERT INTO destinations (id, tripId, name, position, transport) VALUES (7, 1, 'Rome', 0, 'TRAIN')")
            it.execSQL("INSERT INTO destinations (id, tripId, name, position) VALUES (8, 1, 'Paris', 1)")
        }

        openCurrent { database ->
            assertEquals(
                "7 TRAIN",
                database.string(
                    "SELECT t.destinationId || ' ' || l.type FROM transport_legs l JOIN transports t ON t.id = l.transportId",
                ),
            )
            assertEquals(2, database.int("SELECT COUNT(*) FROM destinations"))
        }
    }

    @Test
    fun `documents take the trip of their folder`() {
        createDatabase(14) {
            it.execSQL("INSERT INTO trips (id, title, isFavorite) VALUES (3, 'Italy', 1)")
            it.execSQL("INSERT INTO trip_document_folders (id, tripId, name) VALUES (4, 3, 'Tickets')")
            it.execSQL("INSERT INTO trip_documents (folderId, name, uri, mimeType) VALUES (4, 'a.pdf', 'file:///a', 'x')")
        }

        openCurrent { database ->
            assertEquals("3 4 a.pdf", database.string("SELECT tripId || ' ' || folderId || ' ' || name FROM trip_documents"))
            assertEquals(1, database.int("SELECT isFavorite FROM trips"))
        }
    }

    @Test
    fun `dates without a timezone get the one of the phone`() {
        createDatabase(18) {
            it.execSQL(
                "INSERT INTO destinations (id, tripId, name, position, arrivalDateTime) VALUES (1, 1, 'Rome', 0, '$DATE_TIME')",
            )
        }

        openCurrent { database ->
            val arrival = ZonedDateTime.parse(database.string("SELECT arrivalDateTime FROM destinations"))
            assertEquals(LocalDateTime.parse(DATE_TIME), arrival.toLocalDateTime())
            assertNull(database.string("SELECT departureDateTime FROM destinations"))
        }
    }

    /** Creates the tables of [version], lets [fill] add data to them and returns their names. */
    private fun createDatabase(version: Int, fill: (SQLiteDatabase) -> Unit): List<String> {
        val schema = schema(version)
        val entities = schema.getJSONArray("entities").objects()
        val file = context.getDatabasePath(DATABASE).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
            for (entity in entities) {
                val statements = listOf(entity) + (entity.optJSONArray("indices")?.objects() ?: emptyList())
                statements.forEach { database.execSQL(it.getString("createSql").forTable(entity)) }
            }
            schema.getJSONArray("setupQueries").let { queries ->
                repeat(queries.length()) { database.execSQL(queries.getString(it)) }
            }
            fill(database)
            database.version = version
        }
        return entities.map { it.getString("tableName") }
    }

    /** Adds a row that has a value in every column and refers to the first row of other tables. */
    private fun SQLiteDatabase.insertRow(entity: JSONObject) {
        val values = entity.getJSONArray("fields").objects().associate { field ->
            val column = field.getString("columnName")
            column to when {
                field.getString("affinity") == "INTEGER" -> "1"
                column == "type" || column == "transport" -> "'TRAIN'"
                column.endsWith("DateTime") || column.endsWith("At") || column == "dateTime" -> "'$DATE_TIME'"
                else -> "'$column'"
            }
        }
        execSQL(
            "INSERT INTO `${'$'}{TABLE_NAME}` (${values.keys.joinToString { "`$it`" }}) VALUES (${values.values.joinToString()})"
                .forTable(entity),
        )
    }

    private fun openCurrent(check: (SupportSQLiteDatabase) -> Unit) {
        val database = Room.databaseBuilder(context, WanderVaultDatabase::class.java, DATABASE)
            .addMigrations(*WanderVaultDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            check(database.openHelper.writableDatabase)
        } finally {
            database.close()
        }
    }

    private fun schema(version: Int): JSONObject =
        JSONObject(File("schemas/${WanderVaultDatabase::class.java.name}/$version.json").readText())
            .getJSONObject("database")

    private fun String.forTable(entity: JSONObject) = replace("\${TABLE_NAME}", entity.getString("tableName"))

    private fun JSONArray.objects(): List<JSONObject> = List(length()) { getJSONObject(it) }

    private fun SupportSQLiteDatabase.string(sql: String): String? = query(sql).use {
        it.moveToFirst()
        it.getString(0)
    }

    private fun SupportSQLiteDatabase.int(sql: String): Int = string(sql)!!.toInt()

    private companion object {
        const val DATABASE = "migration-test.db"
        const val CURRENT_VERSION = 26
        const val DATE_TIME = "2024-06-01T12:00:00"
    }
}
