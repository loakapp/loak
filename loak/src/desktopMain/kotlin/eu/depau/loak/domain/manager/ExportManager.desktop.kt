package eu.depau.loak.domain.manager

import eu.depau.loak.domain.models.DomainSong
import eu.depau.loak.util.pickSaveFile
import kotlinx.io.Sink
import kotlinx.io.asSink
import kotlinx.io.buffered
import java.io.File

/** Desktop: the native save dialog (the XDG portal on Linux), then the original streamed into the file. */
actual class ExportManager {
	actual suspend fun prepareTarget(song: DomainSong, fileName: String): ExportTarget? =
		pickSaveFile(fileName)?.let(::ExportTarget)

	actual suspend fun openSink(target: ExportTarget): Sink = target.file.outputStream().asSink().buffered()

	actual suspend fun commit(target: ExportTarget, sink: Sink, success: Boolean) {
		sink.close()
		if (!success) target.file.delete()
	}
}

actual class ExportTarget(val file: File)
