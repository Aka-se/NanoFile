package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.LayoutMode
import com.example.model.MountedFolder
import com.example.model.SortOption
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.folioDataStore by preferencesDataStore(name = "folio_prefs")

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val MOUNTED_FOLDERS = stringSetPreferencesKey("mounted_folders")
        val PINNED_FOLDERS = stringSetPreferencesKey("pinned_folders")
        val RECENT_FOLDERS = stringPreferencesKey("recent_folders")
        val SORT_OPTION = stringPreferencesKey("sort_option")
        val LAYOUT_MODE = stringPreferencesKey("layout_mode")
        val LAST_LOCATION_ID = stringPreferencesKey("last_location_id")
        val SHOW_HIDDEN_FILES = booleanPreferencesKey("show_hidden_files")
        val NODE_COLOR_TAGS = stringSetPreferencesKey("node_color_tags")
    }

    val mountedFolders: Flow<List<MountedFolder>> = context.folioDataStore.data.map { prefs ->
        prefs[Keys.MOUNTED_FOLDERS].orEmpty().mapNotNull { entry ->
            val sep = entry.indexOf('|')
            if (sep <= 0) null else MountedFolder(
                uriString = entry.substring(0, sep),
                displayName = entry.substring(sep + 1)
            )
        }.sortedBy { it.displayName }
    }

    val pinnedFolderIds: Flow<Set<String>> = context.folioDataStore.data.map { prefs ->
        prefs[Keys.PINNED_FOLDERS] ?: emptySet()
    }

    val recentFolderIds: Flow<List<String>> = context.folioDataStore.data.map { prefs ->
        prefs[Keys.RECENT_FOLDERS]
            ?.split('\n')
            ?.filter { it.isNotBlank() }
            ?: emptyList()
    }

    val sortOption: Flow<SortOption> = context.folioDataStore.data.map { prefs ->
        prefs[Keys.SORT_OPTION]?.let { name ->
            SortOption.entries.firstOrNull { it.name == name }
        } ?: SortOption.NEWEST
    }

    val layoutMode: Flow<LayoutMode> = context.folioDataStore.data.map { prefs ->
        prefs[Keys.LAYOUT_MODE]?.let { name ->
            LayoutMode.entries.firstOrNull { it.name == name }
        } ?: LayoutMode.GRID
    }

    val lastLocationId: Flow<String?> = context.folioDataStore.data.map { prefs ->
        prefs[Keys.LAST_LOCATION_ID]
    }

    val showHiddenFiles: Flow<Boolean> = context.folioDataStore.data.map { prefs ->
        prefs[Keys.SHOW_HIDDEN_FILES] ?: false
    }

    val nodeColorTags: Flow<Map<String, String>> = context.folioDataStore.data.map { prefs ->
        buildMap {
            prefs[Keys.NODE_COLOR_TAGS].orEmpty().forEach { raw ->
                val sep = raw.lastIndexOf('|')
                if (sep > 0 && sep < raw.lastIndex) {
                    put(raw.substring(0, sep), raw.substring(sep + 1))
                }
            }
        }
    }

    suspend fun addMountedFolder(uriString: String, displayName: String) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.MOUNTED_FOLDERS].orEmpty()
                .filterNot { it.startsWith("$uriString|") }
                .toMutableSet()
            current.add("$uriString|$displayName")
            prefs[Keys.MOUNTED_FOLDERS] = current
        }
    }

    suspend fun removeMountedFolder(uriString: String) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.MOUNTED_FOLDERS].orEmpty()
                .filterNot { it.startsWith("$uriString|") }
                .toSet()
            prefs[Keys.MOUNTED_FOLDERS] = current
        }
    }

    suspend fun setDefaultPinsIfUnset(defaultPins: Set<String>) {
        context.folioDataStore.edit { prefs ->
            if (Keys.PINNED_FOLDERS !in prefs) {
                prefs[Keys.PINNED_FOLDERS] = defaultPins
            }
        }
    }

    suspend fun togglePin(folderId: String) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.PINNED_FOLDERS].orEmpty().toMutableSet()
            if (!current.add(folderId)) {
                current.remove(folderId)
            }
            prefs[Keys.PINNED_FOLDERS] = current
        }
    }

    suspend fun recordRecentFolder(folderId: String) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.RECENT_FOLDERS]
                ?.split('\n')
                ?.filter { it.isNotBlank() && it != folderId }
                .orEmpty()
            val updated = (listOf(folderId) + current).take(8)
            prefs[Keys.RECENT_FOLDERS] = updated.joinToString("\n")
            prefs[Keys.LAST_LOCATION_ID] = folderId
        }
    }

    suspend fun setSortOption(option: SortOption) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.SORT_OPTION] = option.name
        }
    }

    suspend fun setLayoutMode(mode: LayoutMode) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.LAYOUT_MODE] = mode.name
        }
    }

    suspend fun setShowHiddenFiles(show: Boolean) {
        context.folioDataStore.edit { prefs ->
            prefs[Keys.SHOW_HIDDEN_FILES] = show
        }
    }

    suspend fun setNodeColorTag(nodeId: String, tagName: String?) {
        context.folioDataStore.edit { prefs ->
            val current = prefs[Keys.NODE_COLOR_TAGS].orEmpty()
                .filterNot { it.startsWith("$nodeId|") }
                .toMutableSet()
            if (!tagName.isNullOrBlank()) {
                current.add("$nodeId|$tagName")
            }
            prefs[Keys.NODE_COLOR_TAGS] = current
        }
    }
}
