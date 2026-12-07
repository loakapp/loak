package eu.depau.loak.ui.screens.backup

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import eu.depau.loak.domain.manager.PermissionManager

/**
 * Off until the QR transfer is fixed (camera orientation and quality, codes too dense to scan
 * and drawn too small): its entries are hidden, and backups go through the file only.
 */
internal const val backupQrEnabled = false

/** A camera that reads one QR code; every platform decodes on the device, nothing is uploaded. */
internal interface BackupQrScanner {
	/**
	 * Shows the camera and returns the scanned payload, or null when the user cancels or the
	 * camera cannot be used (none, or permission refused). What it reads is returned as text:
	 * it is never treated as a link, and never opened.
	 */
	suspend fun scan(): String?

	/**
	 * What the camera sees while [scan] runs, drawn by the scan screen; null where the scanner
	 * shows the camera over the app itself.
	 */
	val preview: (@Composable (Modifier) -> Unit)? get() = null

	/** Where the user lets Lo'ak use the camera after refusing it; null where there's nowhere to send them. */
	fun settings(permissions: PermissionManager): (() -> Unit)? = permissions::openPermissionsSettings
}

/**
 * This platform's QR scanner, or null where it has none: the QR is still shown there, and
 * restoring goes through the file instead.
 */
@Composable
internal expect fun rememberBackupQrScanner(): BackupQrScanner?
