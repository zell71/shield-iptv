package io.github.zell71.shieldiptv.data.db

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fails for anyone who raises DB_VERSION without a migration, which would leave people unable to open the app. */
class MigrationsTest {
    @Test fun everyVersionHasAWayToTheNext() {
        val steps = ALL_MIGRATIONS.sortedBy { it.startVersion }.map { it.startVersion to it.endVersion }
        assertEquals((FIRST_KEPT_DB_VERSION until DB_VERSION).map { it to it + 1 }, steps)
    }

    @Test fun everyVersionsLayoutIsSaved() {
        (FIRST_KEPT_DB_VERSION..DB_VERSION).forEach {
            assertTrue("commit version $it's file", File("schemas/${AppDatabase::class.java.name}/$it.json").exists())
        }
    }
}
