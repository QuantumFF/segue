package com.quantumff.segue.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MigrationTest {
    @get:Rule
    val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), SegueDatabase::class.java)

    @Test
    fun `3 to 5 drops the album feed and keeps the queue it was growing`() {
        helper.createDatabase(DB_NAME, 3).use { db ->
            db.execSQL("INSERT INTO queue_items VALUES ('s1', 0, 'a'), ('s1', 1, 'b')")
            db.execSQL(
                "INSERT INTO album_feed VALUES ('s1', 'Albums', NULL, 'Name', 1, NULL, NULL, 0, 'InOrder', 7, 3, 42)",
            )
        }

        helper.runMigrationsAndValidate(
            DB_NAME,
            5,
            true,
            SegueMigrations.MIGRATION_3_4,
            SegueMigrations.MIGRATION_4_5,
        ).use { db ->
            db.query("SELECT COUNT(*) FROM sqlite_master WHERE name = 'album_feed'").use { cursor ->
                cursor.moveToFirst()
                assertThat(cursor.getInt(0)).isEqualTo(0)
            }
            db.query("SELECT COUNT(*) FROM queue_items").use { cursor ->
                cursor.moveToFirst()
                assertThat(cursor.getInt(0)).isEqualTo(2)
            }
        }
    }

    @Test
    fun `5 to 6 keeps the queue snapshot, with no queue source`() {
        helper.createDatabase(DB_NAME, 5).use { db ->
            db.execSQL("INSERT INTO queue_state VALUES ('s1', 1, 500, 10)")
            db.execSQL("INSERT INTO queue_items VALUES ('s1', 0, 'a'), ('s1', 1, 'b')")
        }

        helper.runMigrationsAndValidate(DB_NAME, 6, true, SegueMigrations.MIGRATION_5_6).use { db ->
            db.query(
                "SELECT currentIndex, positionMillis, updatedAt, sourceKind, sourceId, sourceName, sourceShuffled " +
                    "FROM queue_state",
            ).use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getInt(0)).isEqualTo(1)
                assertThat(cursor.getLong(1)).isEqualTo(500)
                assertThat(cursor.getLong(2)).isEqualTo(10)
                assertThat(cursor.isNull(3)).isTrue()
                assertThat(cursor.isNull(4)).isTrue()
                assertThat(cursor.isNull(5)).isTrue()
                assertThat(cursor.getInt(6)).isEqualTo(0)
            }
            db.query("SELECT COUNT(*) FROM queue_items").use { cursor ->
                cursor.moveToFirst()
                assertThat(cursor.getInt(0)).isEqualTo(2)
            }
        }
    }

    @Test
    fun `6 to 7 adds the song added date and sort keys, the song sort indexes, and a full resync`() {
        helper.createDatabase(DB_NAME, 6).use { db ->
            db.execSQL(
                "INSERT INTO songs (serverId, id, title, sortName, album, artist, artists, albumArtists, " +
                    "durationSeconds, explicitStatus) VALUES ('s1', 'so', 'T', 't', 'OK Computer', 'Radiohead', " +
                    "'[]', '[]', 1, '')",
            )
            db.execSQL("INSERT INTO sync_metadata VALUES ('s1', 7, 100, 200)")
        }

        helper.runMigrationsAndValidate(DB_NAME, 7, true, SegueMigrations.MIGRATION_6_7).use { db ->
            db.query(
                "SELECT title, createdAt, artistSortName, albumSortName FROM songs WHERE id = 'so'",
            ).use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("T")
                // The server's added date only comes with the resync.
                assertThat(cursor.isNull(1)).isTrue()
                // The sort keys are filled right away, so the artist and album sorts work before it.
                assertThat(cursor.getString(2)).isEqualTo("radiohead")
                assertThat(cursor.getString(3)).isEqualTo("ok computer")
            }
            db.query("SELECT artistsLastModified, lastFullSyncAt, lastSyncAt FROM sync_metadata").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getLong(0)).isEqualTo(7)
                assertThat(cursor.isNull(1)).isTrue()
                assertThat(cursor.getLong(2)).isEqualTo(200)
            }
            db.query("SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = 'songs'").use { cursor ->
                val names = buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                assertThat(names).containsAtLeast(
                    "index_songs_serverId_artistSortName_albumSortName_albumId_discNumber_track",
                    "index_songs_serverId_albumSortName_albumId_discNumber_track",
                    "index_songs_serverId_createdAt_albumId_discNumber_track",
                    "index_songs_serverId_year_albumSortName_albumId_discNumber_track",
                    "index_songs_serverId_playCount",
                )
            }
        }
    }

    @Test
    fun `7 to 8 keeps the downloads and adds an empty table for their lyrics`() {
        helper.createDatabase(DB_NAME, 7).use { db ->
            db.execSQL(
                "INSERT INTO downloads (serverId, songId, state, bytesDownloaded, filePath, updatedAt) " +
                    "VALUES ('s1', 'so', 'Completed', 10, '/f', 5)",
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 8, true, SegueMigrations.MIGRATION_7_8).use { db ->
            db.query("SELECT state, filePath FROM downloads WHERE songId = 'so'").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("Completed")
                assertThat(cursor.getString(1)).isEqualTo("/f")
            }
            db.query("SELECT COUNT(*) FROM lyrics").use { cursor ->
                cursor.moveToFirst()
                assertThat(cursor.getInt(0)).isEqualTo(0)
            }
            db.execSQL("INSERT INTO lyrics VALUES ('s1', 'so', '[]')")
        }
    }

    @Test
    fun `8 to 9 keeps the albums, adds empty release types and forgets the last full sync`() {
        helper.createDatabase(DB_NAME, 8).use { db ->
            db.execSQL(
                "INSERT INTO albums (serverId, id, name, sortName, artistId, artists, songCount, durationSeconds, " +
                    "createdAt, isCompilation, discTitles, explicitStatus) " +
                    "VALUES ('s1', 'al', 'B', 'b', 'ar', '[]', 1, 1, 5, 0, '[]', '')",
            )
            db.execSQL("INSERT INTO sync_metadata VALUES ('s1', 7, 100, 200)")
        }

        helper.runMigrationsAndValidate(DB_NAME, 9, true, SegueMigrations.MIGRATION_8_9).use { db ->
            db.query("SELECT name, artistId, releaseTypes FROM albums WHERE id = 'al'").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("B")
                assertThat(cursor.getString(1)).isEqualTo("ar")
                assertThat(cursor.getString(2)).isEqualTo("[]")
            }
            // Only the server knows the release types, so the next sync is a full one.
            db.query("SELECT lastFullSyncAt, lastSyncAt FROM sync_metadata").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.isNull(0)).isTrue()
                assertThat(cursor.getLong(1)).isEqualTo(200)
            }
        }
    }

    @Test
    fun `9 to 10 keeps the library, fills the albums' artist sort key and forgets the last full sync`() {
        helper.createDatabase(DB_NAME, 9).use { db ->
            db.execSQL(
                "INSERT INTO albums (serverId, id, name, sortName, artist, artists, songCount, durationSeconds, " +
                    "isCompilation, discTitles, explicitStatus) VALUES " +
                    "('s1', 'al', 'Kid A', 'kid a', 'Radiohead', '[]', 1, 1, 0, '[]', ''), " +
                    "('s1', 'no', 'Untitled', 'untitled', NULL, '[]', 1, 1, 0, '[]', '')",
            )
            db.execSQL("INSERT INTO sync_metadata VALUES ('s1', 7, 100, 200)")
        }

        helper.runMigrationsAndValidate(DB_NAME, 10, true, SegueMigrations.MIGRATION_9_10).use { db ->
            db.query("SELECT name, artist, sortName, artistSortName FROM albums ORDER BY id").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("Kid A")
                assertThat(cursor.getString(1)).isEqualTo("Radiohead")
                assertThat(cursor.getString(2)).isEqualTo("kid a")
                // Filled right away, so the artist sort works before the resync.
                assertThat(cursor.getString(3)).isEqualTo("radiohead")
                assertThat(cursor.moveToNext()).isTrue()
                assertThat(cursor.isNull(3)).isTrue()
            }
            // The resync folds the accents out of every sort key.
            db.query("SELECT lastFullSyncAt, lastSyncAt FROM sync_metadata").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.isNull(0)).isTrue()
                assertThat(cursor.getLong(1)).isEqualTo(200)
            }
        }
    }

    @Test
    fun `10 to 11 keeps the favorites and adds an empty table for those waiting to be sent`() {
        helper.createDatabase(DB_NAME, 10).use { db ->
            db.execSQL(
                "INSERT INTO artists (serverId, id, name, sortName, albumCount, starredAt) " +
                    "VALUES ('s1', 'ar', 'A', 'a', 2, 5)",
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 11, true, SegueMigrations.MIGRATION_10_11).use { db ->
            db.query("SELECT starredAt FROM artists WHERE id = 'ar'").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getLong(0)).isEqualTo(5)
            }
            db.query("SELECT COUNT(*) FROM pending_stars").use { cursor ->
                cursor.moveToFirst()
                assertThat(cursor.getInt(0)).isEqualTo(0)
            }
            db.execSQL(
                "INSERT INTO pending_stars (serverId, kind, itemId, starredAt, serverStarredAt) " +
                    "VALUES ('s1', 'Song', 'so', 7, NULL)",
            )
        }
    }

    @Test
    fun `11 to 12 keeps the downloads, with no failed attempts counted`() {
        helper.createDatabase(DB_NAME, 11).use { db ->
            db.execSQL(
                "INSERT INTO downloads (serverId, songId, state, bytesDownloaded, totalBytes, filePath, " +
                    "failureReason, updatedAt) VALUES ('s1', 'so', 'Completed', 5, 5, '/f', NULL, 7)",
            )
        }

        helper.runMigrationsAndValidate(DB_NAME, 12, true, SegueMigrations.MIGRATION_11_12).use { db ->
            db.query("SELECT state, filePath, attempts FROM downloads").use { cursor ->
                assertThat(cursor.moveToFirst()).isTrue()
                assertThat(cursor.getString(0)).isEqualTo("Completed")
                assertThat(cursor.getString(1)).isEqualTo("/f")
                assertThat(cursor.getInt(2)).isEqualTo(0)
            }
        }
    }

    private companion object {
        const val DB_NAME = "migration-test.db"
    }
}
