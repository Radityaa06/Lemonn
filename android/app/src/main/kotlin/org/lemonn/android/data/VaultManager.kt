// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.data

import android.content.Context
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.webkit.MimeTypeMap
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class VaultFile(
    val id: String,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val file: File,
    val encrypted: Boolean,
)

/**
 * Private offline file vault stored strictly inside app-private filesDir/vault/.
 * - Protected by a salted SHA-256 PIN with brute-force lockout (5 fails -> 30s cooldown).
 * - File bytes are encrypted at rest with hardware-backed Android Keystore AES-256-GCM.
 * - Opening/sharing decrypts on-demand into cacheDir/vault_open/ and wipes temp files on lock/background.
 */
object VaultManager {
    private const val PREFS = "lemonn_vault_prefs"
    private const val KEY_HASH = "pin_hash"
    private const val KEY_SALT = "pin_salt"
    private const val KEY_FAILS = "pin_fails"
    private const val KEY_LOCK_UNTIL = "pin_lock_until"
    private const val VAULT_DIR = "vault"
    private const val OPEN_CACHE_DIR = "vault_open"
    private const val KEYSTORE_ALIAS = "lemonn_vault_aes_key_v1"
    private const val ENC_MAGIC = "LMNV" // 4-byte header marking AES-256-GCM encrypted blob
    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_MS = 30_000L

    private fun vaultDir(context: Context): File = File(context.filesDir, VAULT_DIR).apply { mkdirs() }
    private fun openCacheDir(context: Context): File = File(context.cacheDir, OPEN_CACHE_DIR).apply { mkdirs() }
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hasPin(context: Context): Boolean = !prefs(context).getString(KEY_HASH, null).isNullOrEmpty()

    internal fun hashPin(pin: String, saltBytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        md.update(saltBytes)
        md.update(pin.toByteArray(Charsets.UTF_8))
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun remainingLockoutSeconds(context: Context): Int {
        val until = prefs(context).getLong(KEY_LOCK_UNTIL, 0L)
        val remainMs = until - System.currentTimeMillis()
        return if (remainMs > 0L) ((remainMs + 999L) / 1000L).toInt() else 0
    }

    fun setPin(context: Context, pin: String) {
        require(pin.length in 4..8 && pin.all(Char::isDigit)) { "PIN must be 4–8 digits." }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val saltB64 = Base64.getEncoder().encodeToString(salt)
        val digest = hashPin(pin, salt)
        prefs(context).edit()
            .putString(KEY_SALT, saltB64)
            .putString(KEY_HASH, digest)
            .putInt(KEY_FAILS, 0)
            .putLong(KEY_LOCK_UNTIL, 0L)
            .apply()
    }

    fun verifyPin(context: Context, pin: String): Boolean {
        if (remainingLockoutSeconds(context) > 0) return false
        val p = prefs(context)
        val saltB64 = p.getString(KEY_SALT, null) ?: return false
        val savedHash = p.getString(KEY_HASH, null) ?: return false
        val salt = runCatching { Base64.getDecoder().decode(saltB64) }.getOrNull() ?: return false
        val ok = MessageDigest.isEqual(
            hashPin(pin, salt).toByteArray(Charsets.UTF_8),
            savedHash.toByteArray(Charsets.UTF_8),
        )
        if (ok) {
            p.edit().putInt(KEY_FAILS, 0).putLong(KEY_LOCK_UNTIL, 0L).apply()
        } else {
            val fails = p.getInt(KEY_FAILS, 0) + 1
            if (fails >= MAX_ATTEMPTS) {
                p.edit().putInt(KEY_FAILS, 0).putLong(KEY_LOCK_UNTIL, System.currentTimeMillis() + LOCKOUT_MS).apply()
            } else {
                p.edit().putInt(KEY_FAILS, fails).apply()
            }
        }
        return ok
    }

    fun remainingAttempts(context: Context): Int = (MAX_ATTEMPTS - prefs(context).getInt(KEY_FAILS, 0)).coerceIn(0, MAX_ATTEMPTS)

    private fun getOrCreateAesKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(KEYSTORE_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun isEncryptedFile(file: File): Boolean {
        if (!file.exists() || file.length() < 20L) return false
        return runCatching {
            file.inputStream().use { inp ->
                val hdr = ByteArray(4)
                inp.read(hdr) == 4 && String(hdr, Charsets.US_ASCII) == ENC_MAGIC
            }
        }.getOrDefault(false)
    }

    fun listFiles(context: Context): List<VaultFile> {
        val files = vaultDir(context).listFiles { f -> f.isFile }?.sortedByDescending { it.lastModified() }.orEmpty()
        return files.map { f ->
            val rawName = f.name.substringAfter("__", f.name)
            val ext = rawName.substringAfterLast('.', "").lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
            val enc = isEncryptedFile(f)
            val displaySize = if (enc) (f.length() - 32L).coerceAtLeast(0L) else f.length()
            VaultFile(
                id = f.name,
                displayName = rawName,
                sizeBytes = displaySize,
                mimeType = mime,
                file = f,
                encrypted = enc,
            )
        }
    }

    fun importFile(context: Context, uri: Uri, displayName: String): VaultFile {
        val safeName = displayName.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(80).ifEmpty { "file" }
        val fileName = "${System.currentTimeMillis()}__$safeName"
        val dest = File(vaultDir(context), fileName)
        val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Could not read selected file.")
        if (rawBytes.size > 40 * 1024 * 1024) {
            throw IllegalStateException("Vault supports files up to 40 MB for fast on-device encryption.")
        }

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateAesKey())
        val iv = cipher.iv // 12 bytes
        val encryptedBytes = cipher.doFinal(rawBytes)
        dest.outputStream().use { out ->
            out.write(ENC_MAGIC.toByteArray(Charsets.US_ASCII))
            out.write(iv.size)
            out.write(iv)
            out.write(encryptedBytes)
            out.flush()
        }
        val ext = safeName.substringAfterLast('.', "").lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        return VaultFile(fileName, safeName, rawBytes.size.toLong(), mime, dest, encrypted = true)
    }

    /**
     * Decrypts a vault file on-demand into cacheDir/vault_open/ so FileProvider can safely
     * serve Open/Share intents without ever exposing filesDir/vault/ directly.
     */
    fun decryptToTempForViewing(context: Context, vaultFile: VaultFile): File {
        val outFile = File(openCacheDir(context), vaultFile.displayName)
        if (!vaultFile.encrypted) {
            vaultFile.file.copyTo(outFile, overwrite = true)
            return outFile
        }
        vaultFile.file.inputStream().use { inp ->
            val magic = ByteArray(4)
            if (inp.read(magic) != 4 || String(magic, Charsets.US_ASCII) != ENC_MAGIC) {
                throw IllegalStateException("Invalid encrypted vault header.")
            }
            val ivLen = inp.read()
            if (ivLen !in 12..16) throw IllegalStateException("Invalid encryption IV.")
            val iv = ByteArray(ivLen)
            if (inp.read(iv) != ivLen) throw IllegalStateException("Corrupt encrypted vault file.")
            val ciphertext = inp.readBytes()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateAesKey(), GCMParameterSpec(128, iv))
            val plain = cipher.doFinal(ciphertext)
            outFile.writeBytes(plain)
        }
        return outFile
    }

    fun wipeTempOpenCache(context: Context) {
        runCatching { openCacheDir(context).deleteRecursively() }
    }

    fun deleteFile(context: Context, vaultFile: VaultFile): Boolean {
        return File(vaultDir(context), vaultFile.id).delete()
    }
}
