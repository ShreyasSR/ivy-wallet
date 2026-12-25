package com.ivy.base.folder

import io.kotest.matchers.shouldBe
import org.junit.Test

class FolderTreeTest {
    private val fourLevels = FolderTree()
        .create("a", "A", null)
        .create("b", "B", "a")
        .create("c", "C", "b")
        .create("d", "D", "c")

    @Test
    fun `allows four levels only`() {
        fourLevels.depth("d") shouldBe MaxFolderDepth
        fourLevels.create("e", "E", "d") shouldBe fourLevels
    }

    @Test
    fun `refuses moves which create a cycle or exceed the depth`() {
        fourLevels.canMoveFolder("a", "c") shouldBe false
        fourLevels.create("x", "X", null).canMoveFolder("a", "x") shouldBe false
        fourLevels.create("x", "X", null).canMoveFolder("b", "x") shouldBe true
    }

    @Test
    fun `moves an item between folders and outside`() {
        val inB = fourLevels.moveItem("item", "b")
        val inC = inB.moveItem("item", "c")

        inB.folderOf("item") shouldBe "b"
        inC.folderOf("item") shouldBe "c"
        inC.moveItem("item", null).folderOf("item") shouldBe null
    }

    @Test
    fun `counts items in nested folders`() {
        val tree = fourLevels.setContents("d", setOf("item"), emptySet())

        tree.countItems("a", listOf("item", "other")) shouldBe 1
    }

    @Test
    fun `deleting a folder moves its contents up`() {
        val tree = fourLevels.setContents("b", setOf("item"), setOf("c")).delete("b")

        tree.folderOf("item") shouldBe "a"
        tree.folder("c")?.parentId shouldBe "a"
    }

    @Test
    fun `unticked contents move up`() {
        val tree = fourLevels
            .setContents("a", setOf("item"), setOf("b"))
            .setContents("a", emptySet(), emptySet())

        tree.folderOf("item") shouldBe null
        tree.folder("b")?.parentId shouldBe null
    }
}
