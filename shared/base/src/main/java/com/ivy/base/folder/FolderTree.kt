package com.ivy.base.folder

import kotlinx.serialization.Serializable

const val MaxFolderDepth = 4

@Suppress("DataClassDefaultValues")
@Serializable
data class Folder(
    val id: String,
    val name: String,
    val parentId: String? = null,
)

/**
 * Folders for categories or accounts. It only references items by id, so organizing
 * them never changes the items themselves. A `null` folder id means the top level.
 */
@Serializable
class FolderTree(
    val folders: List<Folder> = emptyList(),
    val itemFolders: Map<String, String> = emptyMap(),
) {
    fun folder(id: String?): Folder? = folders.firstOrNull { it.id == id }

    fun children(parentId: String?): List<Folder> = folders
        .filter { it.parentId == parentId }
        .sortedBy { it.name.lowercase() }

    fun folderOf(itemId: String): String? = folder(itemFolders[itemId])?.id

    /** From the top level down to [folderId]. */
    fun path(folderId: String?): List<Folder> {
        val path = mutableListOf<Folder>()
        var current = folder(folderId)
        while (current != null && current !in path) {
            path.add(0, current)
            current = folder(current.parentId)
        }
        return path
    }

    /** Where an item lives, e.g. "Trips / 2026". `null` when it isn't in a folder. */
    fun pathName(itemId: String): String? =
        path(folderOf(itemId)).joinToString(" / ") { it.name }.ifEmpty { null }

    fun depth(folderId: String?): Int = path(folderId).size

    fun isWithin(folderId: String?, ancestorId: String): Boolean =
        path(folderId).any { it.id == ancestorId }

    fun countItems(folderId: String, existingItemIds: Collection<String>): Int =
        existingItemIds.count { isWithin(folderOf(it), folderId) }

    fun canCreateIn(parentId: String?): Boolean = depth(parentId) < MaxFolderDepth

    fun canMoveFolder(folderId: String, targetId: String?): Boolean =
        !isWithin(targetId, folderId) && depth(targetId) + height(folderId) <= MaxFolderDepth

    fun create(id: String, name: String, parentId: String?): FolderTree =
        if (name.isBlank() || !canCreateIn(parentId)) {
            this
        } else {
            FolderTree(folders + Folder(id, name.trim(), parentId), itemFolders)
        }

    fun rename(folderId: String, name: String): FolderTree = if (name.isBlank()) {
        this
    } else {
        FolderTree(
            folders.map { if (it.id == folderId) it.copy(name = name.trim()) else it },
            itemFolders
        )
    }

    /** All folders, each one followed by its sub-folders. */
    fun allInOrder(parentId: String? = null): List<Folder> =
        children(parentId).flatMap { listOf(it) + allInOrder(it.id) }

    /** A `null` [targetId] moves the item outside all folders. */
    fun moveItem(itemId: String, targetId: String?): FolderTree =
        FolderTree(folders, itemFolders.moved(setOf(itemId), targetId))

    fun moveFolder(folderId: String, targetId: String?): FolderTree =
        if (!canMoveFolder(folderId, targetId)) {
            this
        } else {
            FolderTree(
                folders.map { if (it.id == folderId) it.copy(parentId = targetId) else it },
                itemFolders
            )
        }

    /** Everything inside the deleted folder moves one level up. */
    fun delete(folderId: String): FolderTree {
        val parentId = folder(folderId)?.parentId
        return FolderTree(
            folders = folders
                .filter { it.id != folderId }
                .map { if (it.parentId == folderId) it.copy(parentId = parentId) else it },
            itemFolders = itemFolders.moved(
                itemIds = itemFolders.filterValues { it == folderId }.keys,
                targetId = parentId
            )
        )
    }

    /**
     * Makes [itemIds] and [folderIds] the direct contents of [folderId].
     * Previous contents which aren't listed move one level up.
     */
    fun setContents(folderId: String, itemIds: Set<String>, folderIds: Set<String>): FolderTree {
        val parentId = folder(folderId)?.parentId
        val removedItems = itemFolders.filter { it.value == folderId && it.key !in itemIds }.keys
        val items = itemFolders
            .moved(removedItems, parentId)
            .moved(itemIds, folderId)
        val movable = folderIds.filter { canMoveFolder(it, folderId) }.toSet()
        return FolderTree(
            folders = folders.map {
                when {
                    it.id in movable -> it.copy(parentId = folderId)
                    it.parentId == folderId && it.id !in folderIds -> it.copy(parentId = parentId)
                    else -> it
                }
            },
            itemFolders = items
        )
    }

    private fun height(folderId: String): Int =
        1 + (children(folderId).maxOfOrNull { height(it.id) } ?: 0)

    private fun Map<String, String>.moved(
        itemIds: Set<String>,
        targetId: String?
    ): Map<String, String> = if (targetId == null) {
        this - itemIds
    } else {
        this + itemIds.associateWith { targetId }
    }
}
