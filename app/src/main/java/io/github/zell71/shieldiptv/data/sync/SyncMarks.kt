package io.github.zell71.shieldiptv.data.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

/** What this TV remembers of its last sync: each part's fingerprint, and when it last changed here. */
object SyncMarks {
    const val PREFS = "sync"
    const val BASE = "base_"
    const val SEEN = "seen_"
    const val STAMP = "stamp_"

    /** Forgets the last sync, so the next one treats this TV as new and takes the saved profile. */
    fun clear(prefs: SharedPreferences) {
        val marks = prefs.all.keys.filter { it.startsWith(BASE) || it.startsWith(SEEN) || it.startsWith(STAMP) }
        // Written straight away: if the app closed first, the next sync would upload empty lists over everyone's.
        prefs.edit().apply { marks.forEach { remove(it) } }.commit()
    }

    /**
     * A database that has just been made, or was started again, holds nothing. Without this the marks from
     * before would make that look like you had removed every playlist, on every TV.
     */
    class ClearOnNewDatabase(private val context: Context) : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) = clear()
        override fun onDestructiveMigration(db: SupportSQLiteDatabase) = clear()

        private fun clear() = clear(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
    }
}
