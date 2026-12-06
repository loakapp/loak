package eu.depau.loak.domain.manager

import eu.depau.loak.domain.models.DomainSong
import kotlinx.io.Sink
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID

/**
 * iOS: writes the original to a temporary file, then hands it to the share sheet so the user can
 * pick "Save to Files" (or any share target); the file goes once the sheet closes.
 */
actual class ExportManager {
	/** In a folder of its own, so the receiver sees [fileName] whatever other exports are pending. */
	actual suspend fun prepareTarget(song: DomainSong, fileName: String): ExportTarget? {
		val folder = Path(NSTemporaryDirectory(), NSUUID().UUIDString)
		SystemFileSystem.createDirectories(folder)
		return ExportTarget(Path(folder, fileName))
	}

	actual suspend fun openSink(target: ExportTarget): Sink = SystemFileSystem.sink(target.path).buffered()

	actual suspend fun commit(target: ExportTarget, sink: Sink, success: Boolean) {
		sink.close()
		try {
			if (success) presentShareSheet(NSURL.fileURLWithPath(target.path.toString()))
		} finally {
			SystemFileSystem.delete(target.path, mustExist = false)
			target.path.parent?.let { SystemFileSystem.delete(it, mustExist = false) }
		}
	}
}

actual class ExportTarget(val path: Path)
