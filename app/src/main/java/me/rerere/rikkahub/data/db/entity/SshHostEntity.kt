package me.rerere.rikkahub.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A saved SSH host the LLM (or user) can reference by name.
 *
 * Secrets (password, privateKey, passphrase) are encrypted at rest by
 * [me.rerere.rikkahub.data.repository.SshHostRepository] with a Keystore-backed AES/GCM key
 * before they reach Room, so the columns hold ciphertext (see
 * [me.rerere.rikkahub.data.ssh.SshSecretCipher]). Rows written before that hardening are
 * plaintext and are re-encrypted the first time they are read or saved again.
 */
@Entity(tableName = "ssh_hosts")
data class SshHostEntity(
    /** Display name; also the lookup key from the LLM. */
    @PrimaryKey val name: String,
    val host: String,
    val port: Int = 22,
    val user: String,
    val password: String? = null,
    val privateKey: String? = null,
    val passphrase: String? = null,
    val createdAtMs: Long,
)
