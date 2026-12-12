package me.rerere.rikkahub.data.repository

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.db.dao.SshHostDao
import me.rerere.rikkahub.data.db.entity.SshHostEntity
import me.rerere.rikkahub.data.ssh.SshSecretCipher
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "SshHostRepository"

/**
 * Read/write boundary for saved SSH hosts. The DAO and the Room schema still carry plain
 * columns — encryption happens here, so nothing in the database, a DB snapshot or a cloud
 * backup ever holds a readable password / private key / passphrase.
 */
class SshHostRepository(
    private val dao: SshHostDao,
    private val cipher: SshSecretCipher = SshSecretCipher(),
) {
    private val legacySweepDone = AtomicBoolean(false)

    suspend fun getAll(): List<SshHostEntity> {
        encryptLegacyRowsOnce()
        return dao.getAll().mapNotNull { load(it) }
    }

    suspend fun getByName(name: String): SshHostEntity? = load(dao.getByName(name))

    suspend fun upsert(host: SshHostEntity) {
        dao.upsert(host.encrypted())
    }

    suspend fun deleteByName(name: String) = dao.deleteByName(name)

    /**
     * One-shot sweep over the whole table, so rows written before encryption existed no longer
     * wait for a read to be re-encrypted (an unread host would otherwise sit in the DB — and in
     * any backup taken from it — as plaintext). [getAll] is the only way the host list is
     * reached, so the first call after process start is the entry point.
     *
     * Idempotent: only rows without the cipher prefix are touched, and a failure of one row
     * neither aborts the sweep nor the read that triggered it.
     */
    private suspend fun encryptLegacyRowsOnce() {
        if (!legacySweepDone.compareAndSet(false, true)) return
        withContext(Dispatchers.IO) {
            val stored = runCatching { dao.getAll() }.getOrElse { e ->
                // A failed read does not mean the sweep ran: let the next getAll retry it.
                legacySweepDone.set(false)
                Log.w(TAG, "legacy SSH host sweep skipped", e)
                return@withContext
            }
            stored.filter { it.hasLegacyPlaintext() }.forEach { host ->
                runCatching { dao.upsert(host.encrypted()) }
                    .onFailure { Log.w(TAG, "re-encrypting SSH host '${host.name}' failed", it) }
            }
        }
    }

    /**
     * Decrypts the secrets of [stored] before handing it to the caller. A row written by an
     * older build (legacy plaintext) is re-written encrypted in place, so the first read
     * after the upgrade is also the migration. Best effort: a failed rewrite must never
     * break reading the host.
     */
    private suspend fun load(stored: SshHostEntity?): SshHostEntity? {
        if (stored == null) return null
        if (stored.hasLegacyPlaintext()) {
            runCatching { dao.upsert(stored.encrypted()) }
        }
        return stored.decrypted()
    }

    private fun SshHostEntity.hasLegacyPlaintext(): Boolean =
        listOf(password, privateKey, passphrase)
            .any { !it.isNullOrEmpty() && !cipher.isEncrypted(it) }

    private fun SshHostEntity.encrypted(): SshHostEntity = copy(
        password = cipher.encrypt(password),
        privateKey = cipher.encrypt(privateKey),
        passphrase = cipher.encrypt(passphrase),
    )

    private fun SshHostEntity.decrypted(): SshHostEntity = copy(
        password = cipher.decrypt(password),
        privateKey = cipher.decrypt(privateKey),
        passphrase = cipher.decrypt(passphrase),
    )
}
