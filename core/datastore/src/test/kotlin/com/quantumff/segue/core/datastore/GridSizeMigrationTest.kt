package com.quantumff.segue.core.datastore

import androidx.datastore.core.DataMigration
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.model.GridSize
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GridSizeMigrationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val albumSize = stringPreferencesKey("album_grid_size")
    private val artistSize = stringPreferencesKey("artist_grid_size")

    @Test
    fun `the data source reads the migrated sizes`() = runTest {
        // Seeds the names the way an earlier version stored them, then migrates on first read.
        val seed = object : DataMigration<Preferences> {
            override suspend fun shouldMigrate(currentData: Preferences) = true

            override suspend fun migrate(currentData: Preferences) =
                preferencesOf(albumSize to "ExtraSmall", artistSize to "Large")

            override suspend fun cleanUp() = Unit
        }
        val dataStore = PreferenceDataStoreFactory.create(
            migrations = listOf(seed) + UserPreferencesDataSource.MIGRATIONS,
            scope = backgroundScope,
        ) { File(tmp.root, "migrated.preferences_pb") }

        val prefs = UserPreferencesDataSource(dataStore).preferences.first()

        assertThat(prefs.albumGridSize).isEqualTo(GridSize(2))
        assertThat(prefs.artistGridSize).isEqualTo(GridSize(-1))
    }
}
