package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import eu.depau.loak.domain.backup.BackupFormat
import eu.depau.loak.util.pickFile
import eu.depau.loak.util.pickSaveFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberBackupFiles(): BackupFiles = DesktopBackupFiles

/** The native dialogs (the XDG portal on Linux); one at a time, the size bound before reading. */
private object DesktopBackupFiles : BackupFiles {
	override suspend fun open(): ByteArray? {
		val file = pickFile() ?: return null
		val bytes = withContext(Dispatchers.IO) {
			try {
				// one byte past the bound tells a file that's too large without reading all of it
				file.inputStream().use { it.readNBytes(BackupFormat.maxFileBytes + 1) }
			} catch (e: Exception) {
				throw BackupFileException(BackupFileReason.Unreadable)
			}
		}
		if (bytes.size > BackupFormat.maxFileBytes) throw BackupFileException(BackupFileReason.TooLarge)
		return bytes
	}

	override suspend fun save(fileName: String, bytes: ByteArray): Boolean {
		val file = pickSaveFile(fileName) ?: return false
		withContext(Dispatchers.IO) {
			try {
				file.writeBytes(bytes)
			} catch (e: Exception) {
				throw BackupFileException(BackupFileReason.Unwritable)
			}
		}
		return true
	}
}
