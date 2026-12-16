package com.suriya.wellness.data.db

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import org.robolectric.RuntimeEnvironment
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** A phone with the M4 build has a version 1 database; the update must open it and keep its data. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @Test
    fun `version 1 database upgrades and keeps surface settings`() {
        val context = RuntimeEnvironment.getApplication()
        val file = context.getDatabasePath("migration-test.db").apply { parentFile?.mkdirs(); delete() }

        // Build the v1 database exactly as the exported schema describes it.
        val schema = Json.parseToJsonElement(File("schemas/com.suriya.wellness.data.db.VrotDatabase/1.json").readText())
            .jsonObject.getValue("database").jsonObject
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.getValue("entities").jsonArray.forEach { entity ->
                val e = entity.jsonObject
                val table = e.getValue("tableName").jsonPrimitive.content
                db.execSQL(e.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            db.execSQL("INSERT INTO shortform_surface_setting (ruleId, mode, dailyBypassLimit) VALUES ('yt_shorts', 'BLOCK', 2)")
            db.version = 1
        }

        val room = Room.databaseBuilder(context, VrotDatabase::class.java, file.name).allowMainThreadQueries().build()
        val row = runBlocking { room.shortformDao().surfaceSetting("yt_shorts") }!!
        assertEquals(2, row.dailyBypassLimit)
        assertNull(row.pendingJson)
        assertEquals(2, room.openHelper.readableDatabase.version)
        room.close()
    }
}
