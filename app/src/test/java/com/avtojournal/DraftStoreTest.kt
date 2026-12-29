package com.avtojournal

import com.avtojournal.data.Draft
import com.avtojournal.data.DraftStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Files

/** V41: черновик переживает перезапуск; испорченный файл не мешает остальным. */
class DraftStoreTest {
    @Test
    fun survivesRestart() {
        val dir = Files.createTempDirectory("drafts").toFile()
        val s = DraftStore(dir)
        val a = Draft("a", "car", savedAt = 1, title = "Покупка: фильтр", amount = 350.0, newPhotos = listOf("1.jpg"), state = "{\"x\":\"«»\"}")
        s.save(a); s.save(Draft("b", "car", recordId = "b", savedAt = 2))
        s.save(a.copy(savedAt = 3, amount = 400.0))
        assertEquals(listOf("a", "b"), DraftStore(dir).all.value.map { it.id })
        assertEquals(a.copy(savedAt = 3, amount = 400.0), DraftStore(dir).get("a"))
        // ничего не изменилось — время прежнее, файл не переписываем
        s.save(a.copy(savedAt = 9, amount = 400.0))
        assertEquals(3L, s.get("a")!!.savedAt)
        java.io.File(dir, "bad.json").writeText("{обрыв")
        s.remove("b")
        assertNull(DraftStore(dir).get("b"))
        assertEquals(1, DraftStore(dir).all.value.size)
        s.clear()
        assertEquals(0, DraftStore(dir).all.value.size)
    }
}
