package eu.depau.loak.util

import dev.nucleusframework.application.NucleusWindow
import dev.nucleusframework.application.withFileKitDialogSettings
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.FileKitDialogSettings
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.dialogs.openFileSaver
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** The app's window, which file dialogs open over; the desktop entry point sets it. */
var fileDialogWindow: NucleusWindow? = null

private val dialogGate = Mutex()

/**
 * The native open dialog: FileKit's, since Nucleus windows aren't AWT ones and
 * `java.awt.FileDialog` can't open over them. On Linux it's the XDG portal's, so it works in the
 * Flatpak sandbox too, and the file it returns is readable there. Null if the user cancelled.
 */
suspend fun pickFile(): File? = showDialog { FileKit.openFilePicker(dialogSettings = it)?.file }

/** The native save dialog, suggesting [fileName]; the file the user chose, or null if cancelled. */
suspend fun pickSaveFile(fileName: String): File? = showDialog {
	val extension = fileName.substringAfterLast('.', "")
	FileKit.openFileSaver(
		suggestedName = if (extension.isEmpty()) fileName else fileName.substringBeforeLast('.'),
		extension = extension.ifEmpty { null },
		dialogSettings = it
	)?.file
}

/** One dialog at a time, modal to the app's window when there is one. */
private suspend fun <T> showDialog(show: suspend (FileKitDialogSettings) -> T): T = dialogGate.withLock {
	val window = fileDialogWindow
	if (window == null) show(FileKitDialogSettings()) else window.withFileKitDialogSettings { show(it) }
}
