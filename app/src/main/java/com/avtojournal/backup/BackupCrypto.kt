package com.avtojournal.backup

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Копия защищена паролем: [wrong] = false — пароль не задан, true — не подошёл. */
class BackupPasswordException(val wrong: Boolean) :
    Exception(if (wrong) "Пароль не подходит" else "Копия защищена паролем")

/**
 * Пароль на файл копии. Формат:
 *   «AVJENC1\n» | соль 16 | iv 16 | проверка пароля 16 | AES-256-CTR(zip) | HMAC-SHA256 32
 * Ключи — из пароля через PBKDF2 (120 000 повторов): без пароля файл не открыть, подмену видно по HMAC.
 * Работает потоком, чтобы большая копия с фото не занимала память.
 */
object BackupCrypto {
    val MAGIC: ByteArray = "AVJENC1\n".toByteArray(Charsets.US_ASCII)
    private const val ITER = 120_000
    private const val TAG = 32

    fun isEncrypted(head: ByteArray): Boolean = head.size >= MAGIC.size && head.copyOf(MAGIC.size).contentEquals(MAGIC)

    private class Keys(val enc: SecretKeySpec, val mac: SecretKeySpec)

    private fun derive(password: String, salt: ByteArray): Keys {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val k = f.generateSecret(PBEKeySpec(password.toCharArray(), salt, ITER, 512)).encoded
        return Keys(SecretKeySpec(k.copyOfRange(0, 32), "AES"), SecretKeySpec(k.copyOfRange(32, 64), "HmacSHA256"))
    }

    private fun check(mac: SecretKeySpec): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(mac) }.doFinal("avtojournal-check".toByteArray()).copyOf(16)

    /** Всё, что пишут в возвращённый поток, уходит в [out] зашифрованным; закрытие дописывает подпись. */
    fun encrypt(out: OutputStream, password: String): OutputStream {
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val iv = ByteArray(16).also(rnd::nextBytes)
        val keys = derive(password, salt)
        val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, keys.enc, IvParameterSpec(iv)) }
        val mac = Mac.getInstance("HmacSHA256").apply { init(keys.mac) }
        val header = MAGIC + salt + iv + check(keys.mac)
        out.write(header)
        mac.update(header)
        return EncOut(out, cipher, mac)
    }

    /**
     * Расшифровка. [input] — начиная с первого байта файла. Неверный пароль — сразу [BackupPasswordException];
     * подпись проверяется, когда поток дочитан до конца (повреждение → [BackupException]).
     */
    fun decrypt(input: InputStream, password: String): InputStream {
        val header = ByteArray(MAGIC.size + 48)
        readFully(input, header)
        if (!isEncrypted(header)) throw BackupException("Это не файл резервной копии АвтоЖурнала")
        val salt = header.copyOfRange(8, 24)
        val iv = header.copyOfRange(24, 40)
        val keys = derive(password, salt)
        if (!MessageDigest.isEqual(check(keys.mac), header.copyOfRange(40, 56))) throw BackupPasswordException(wrong = true)
        val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.DECRYPT_MODE, keys.enc, IvParameterSpec(iv)) }
        val mac = Mac.getInstance("HmacSHA256").apply { init(keys.mac); update(header) }
        return DecIn(input, cipher, mac)
    }

    private fun readFully(input: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = input.read(buf, off, buf.size - off)
            if (n < 0) throw BackupException("Файл повреждён или имеет неверный формат")
            off += n
        }
    }

    private class EncOut(private val out: OutputStream, private val cipher: Cipher, private val mac: Mac) : OutputStream() {
        private var closed = false
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, off: Int, len: Int) {
            if (len == 0) return
            val ct = cipher.update(b, off, len) ?: return
            mac.update(ct)
            out.write(ct)
        }
        override fun flush() = out.flush()
        override fun close() {
            if (closed) return
            closed = true
            val fin = cipher.doFinal()
            if (fin.isNotEmpty()) { mac.update(fin); out.write(fin) }
            out.write(mac.doFinal())
            out.close()
        }
    }

    /** Отдаёт расшифрованное, придерживая последние 32 байта (подпись) до конца файла. */
    private class DecIn(private val src: InputStream, private val cipher: Cipher, private val mac: Mac) : InputStream() {
        private var hold = ByteArray(0)
        private var out = ByteArray(0)
        private var pos = 0
        private var done = false
        private val chunk = ByteArray(64 * 1024)

        private fun fill(): Boolean {
            while (pos >= out.size) {
                if (done) return false
                val n = src.read(chunk)
                if (n < 0) {
                    done = true
                    if (hold.size < TAG) throw BackupException("Файл повреждён или имеет неверный формат")
                    val ct = hold.copyOfRange(0, hold.size - TAG)
                    val tag = hold.copyOfRange(hold.size - TAG, hold.size)
                    mac.update(ct)
                    out = (cipher.update(ct) ?: ByteArray(0)) + cipher.doFinal()
                    pos = 0
                    hold = ByteArray(0)
                    if (!MessageDigest.isEqual(mac.doFinal(), tag)) throw BackupException("Файл копии повреждён или изменён")
                    if (out.isEmpty()) return false
                } else if (n > 0) {
                    val all = hold + chunk.copyOf(n)
                    if (all.size <= TAG) { hold = all; continue }
                    val ct = all.copyOfRange(0, all.size - TAG)
                    hold = all.copyOfRange(all.size - TAG, all.size)
                    mac.update(ct)
                    out = cipher.update(ct) ?: ByteArray(0)
                    pos = 0
                }
            }
            return true
        }

        override fun read(): Int = if (!fill()) -1 else out[pos++].toInt() and 0xff

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!fill()) return -1
            val n = minOf(len, out.size - pos)
            System.arraycopy(out, pos, b, off, n)
            pos += n
            return n
        }

        override fun close() = src.close()
    }
}
