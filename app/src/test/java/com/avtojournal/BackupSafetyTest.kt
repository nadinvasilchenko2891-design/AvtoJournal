package com.avtojournal

import com.avtojournal.backup.BackupCrypto
import com.avtojournal.backup.BackupException
import com.avtojournal.backup.BackupPasswordException
import com.avtojournal.data.Tombstone
import com.avtojournal.data.Tombstones
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/** Пароль на копию и «надгробия» удалённых записей. */
class BackupSafetyTest {

    private fun lock(data: ByteArray, pass: String): ByteArray {
        val out = ByteArrayOutputStream()
        BackupCrypto.encrypt(out, pass).use { s ->
            // пишем кусками разного размера, как ZipOutputStream
            var i = 0
            while (i < data.size) { val n = minOf(777, data.size - i); s.write(data, i, n); i += n }
        }
        return out.toByteArray()
    }

    private fun unlock(file: ByteArray, pass: String): ByteArray =
        BackupCrypto.decrypt(ByteArrayInputStream(file), pass).use { it.readBytes() }

    @Test
    fun crypto_roundTrip_bigAndSmall() {
        for (size in listOf(0, 1, 31, 32, 33, 65_535, 300_000)) {
            val data = Random(size).nextBytes(size)
            val file = lock(data, "пароль 123")
            assertTrue(BackupCrypto.isEncrypted(file))
            assertEquals(8 + 48 + size + 32, file.size)
            assertArrayEquals("size=$size", data, unlock(file, "пароль 123"))
        }
    }

    @Test
    fun crypto_wrongPassword_isDetectedAtOnce() {
        val file = lock("секретные данные".toByteArray(), "верный")
        try {
            BackupCrypto.decrypt(ByteArrayInputStream(file), "неверный")
            fail("должен не подойти")
        } catch (e: BackupPasswordException) {
            assertTrue(e.wrong)
        }
    }

    @Test
    fun crypto_tampered_isDetected() {
        val file = lock(Random(1).nextBytes(10_000), "p")
        file[5000] = (file[5000].toInt() xor 1).toByte()
        try {
            unlock(file, "p")
            fail("подмена должна обнаружиться")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("повреждён"))
        }
    }

    @Test
    fun crypto_dataIsNotReadable() {
        val text = "Skoda Octavia AA1234BB ".repeat(50).toByteArray()
        val file = lock(text, "p")
        assertFalse(String(file, Charsets.ISO_8859_1).contains("Octavia"))
        assertFalse(BackupCrypto.isEncrypted("PK\u0003\u0004 zip".toByteArray()))
    }

    @Test
    fun tombstones_mergeKeepsLatest() {
        val m = Tombstones.merge(
            listOf(Tombstone("a", "record", 100), Tombstone("b", "record", 50)),
            listOf(Tombstone("a", "record", 80), Tombstone("b", "record", 70), Tombstone("c", "tire", 10)),
        )
        assertEquals(100L, m["a"]!!.deletedAt)
        assertEquals(70L, m["b"]!!.deletedAt)
        assertEquals(3, m.size)
    }

    @Test
    fun tombstones_aliveOnlyIfChangedAfterDeletion() {
        val m = mapOf("a" to Tombstone("a", "record", 100))
        assertTrue(Tombstones.alive(m, "x", 1))            // не удаляли
        assertFalse(Tombstones.alive(m, "a", 90))          // старая версия — не возвращаем
        assertFalse(Tombstones.alive(m, "a", 100))
        assertTrue(Tombstones.alive(m, "a", 120))          // поправили после удаления на другом телефоне
        assertFalse(Tombstones.alive(m, "a", null))        // фото не меняются — удалено навсегда
        assertTrue(Tombstones.shouldDeleteLocal(m["a"]!!, 90))
        assertFalse(Tombstones.shouldDeleteLocal(m["a"]!!, 150))
    }

    @Test
    fun demo_datesShiftedToToday() {
        val src = """{"exportedAt":1796637600000,"records":[{"date":1796551200000,"odometer":120000,"cost":1500.5,"note":"1796551200000"}]}"""
        val out = com.avtojournal.backup.DemoCar.shiftJson(src, 1800000000000)
        val delta = 1800000000000 - 1796637600000
        assertTrue(out, out.contains("\"exportedAt\":1800000000000"))
        assertTrue(out, out.contains("\"date\":${1796551200000 + delta}"))
        assertTrue(out.contains("\"odometer\":120000"))
        assertTrue(out.contains("1500.5"))
        assertTrue("строки не трогаем", out.contains("\"note\":\"1796551200000\""))
    }
}
