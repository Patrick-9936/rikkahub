package me.rerere.workspace

/**
 * Snapshot of a background command as reported to the model.
 *
 * 3.1.2 replaced the fork's in-process registry ([WorkspaceBackgroundCommand] +
 * `BackgroundShellManager` own the process now), so only the payload shape stays here for the
 * legacy `workspace_background_*` tool wrappers in `app`.
 */
data class BackgroundStatus(
    val id: String,
    val command: String,
    val cwd: String,
    val running: Boolean,
    val exitCode: Int?,
    val startedAtMillis: Long,
    val stdout: String,
    val stderr: String,
    val droppedStdout: Long,
    val droppedStderr: Long,
)
