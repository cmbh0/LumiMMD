package com.lumi.mmd.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Optional, explicit save. One app-private record, excluded from Android backups. */
internal class MarketVault(context: Context, private val getKey: (Boolean) -> SecretKey = ::deviceKey) {
    private val record = AtomicFile(File(context.noBackupFilesDir, "market-session.v1"))

    fun clear() = synchronized(lock) { record.delete() }

    fun load(): MarketSession? = synchronized(lock) {
        if (!record.baseFile.exists()) return null
        runCatching { decode(record.readFully(), getKey(false)) }.getOrNull()
    }

    fun save(account: MarketAccount) = synchronized(lock) {
        val encrypted = encode(account.session, getKey(true))
        val stream = record.startWrite()
        try {
            stream.write(encrypted)
            record.finishWrite(stream)
        } catch (e: Exception) {
            record.failWrite(stream)
            throw e
        }
    }

    companion object {
        private val lock = Any()
        private const val ALIAS = "lumi.market.cn.v1"
        private const val AES = "AES/GCM/NoPadding"

        private fun deviceKey(create: Boolean): SecretKey {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
            check(create)
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                .apply { init(spec) }.generateKey()
        }

        internal fun encode(session: MarketSession, key: SecretKey): ByteArray {
            val cipher = Cipher.getInstance(AES)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            check(cipher.iv.size == 12)
            return cipher.iv + session.seal(cipher)
        }

        internal fun decode(data: ByteArray, key: SecretKey): MarketSession? {
            require(data.size in 29..65536)
            val cipher = Cipher.getInstance(AES)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, 12))
            return MarketSession.unseal(cipher, data)
        }
    }
}
