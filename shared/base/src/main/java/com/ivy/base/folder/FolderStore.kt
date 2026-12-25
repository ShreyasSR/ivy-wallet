package com.ivy.base.folder

import com.ivy.base.legacy.SharedPrefs
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class FolderKind(val prefsKey: String) {
    Categories(SharedPrefs.CATEGORY_FOLDERS),
    Accounts(SharedPrefs.ACCOUNT_FOLDERS),
}

class FolderStore(private val sharedPrefs: SharedPrefs) {
    private val json = Json { ignoreUnknownKeys = true }

    fun load(kind: FolderKind): FolderTree {
        val stored = sharedPrefs.getString(kind.prefsKey, null) ?: return FolderTree()
        return runCatching { json.decodeFromString<FolderTree>(stored) }.getOrDefault(FolderTree())
    }

    fun save(kind: FolderKind, tree: FolderTree) {
        sharedPrefs.putString(kind.prefsKey, json.encodeToString(tree))
    }
}
