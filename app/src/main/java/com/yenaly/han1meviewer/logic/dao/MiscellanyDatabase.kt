package com.yenaly.han1meviewer.logic.dao

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.yenaly.han1meviewer.logic.downloadlist.DownloadListDao
import com.yenaly.han1meviewer.logic.downloadlist.DownloadListItem
import com.yenaly.han1meviewer.logic.entity.HKeyframeEntity
import com.yenaly.han1meviewer.util.ext.applicationContext

/**
 * 这是各种 有数据库需求的小功能 的聚集地，
 * 如果这个功能需要数据库就放到这里。
 *
 * @project Han1meViewer
 * @author Yenaly Liew
 * @time 2023/11/12 012 12:28
 */
@Database(
    entities = [HKeyframeEntity::class, DownloadListItem::class],
    version = 2, exportSchema = false
)
abstract class MiscellanyDatabase : RoomDatabase() {

    abstract val hKeyframeDao: HKeyframeDao

    abstract val downloadListDao: DownloadListDao

    object Migration1To2 : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS download_list (
                    videoId TEXT NOT NULL, version TEXT NOT NULL, versionLabel TEXT,
                    title TEXT NOT NULL, chineseTitle TEXT, sourceUrl TEXT NOT NULL,
                    coverUrl TEXT NOT NULL, author TEXT, description TEXT, tags TEXT NOT NULL,
                    uploadDate TEXT, addedAt TEXT NOT NULL, exportedAt TEXT,
                    PRIMARY KEY(sourceUrl, version)
                )
                """.trimIndent()
            )
        }
    }

    companion object {
        val instance by lazy {
            Room.databaseBuilder(
                applicationContext,
                MiscellanyDatabase::class.java,
                "miscellany.db"
            ).addMigrations(Migration1To2).build()
        }
    }
}