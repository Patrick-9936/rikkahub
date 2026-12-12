package me.rerere.rikkahub.data.repository

import me.rerere.rikkahub.data.db.dao.SshHostDao
import me.rerere.rikkahub.data.db.entity.SshHostEntity
import me.rerere.rikkahub.data.ssh.SshSecretCipher

/**
 * Read/write boundary for saved SSH hosts. The DAO and the Room schema still carry plain
 * columns — encryption happens here, so nothing in the database, a DB snapshot or a cloud
 * backup ever holds a readable password / private key / passphrase.
 */
class SshHostRepository(
    private val dao: SshHostDao,
    private val cipher: SshSecretCipher = SshSecretCipher(),
) {
    suspend fun getAll(): List<SshHostEntity> = dao.getAll().mapNotNull { load(it) }

    suspend fun getByName(name: String): SshHostEntity? = load(dao.getByName(name))

    suspend fun upsert(host: SshHostEntity) {
        dao.upsert(host.encrypted())
    }

    suspend fun deleteByName(name: String) = dao.deleteByName(name)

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
