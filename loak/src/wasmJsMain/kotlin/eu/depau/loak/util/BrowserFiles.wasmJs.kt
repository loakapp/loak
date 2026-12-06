@file:OptIn(ExperimentalWasmJsInterop::class)

package eu.depau.loak.util

import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import org.khronos.webgl.Int8Array
import org.khronos.webgl.toInt8Array
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import kotlin.js.JsAny
import kotlin.js.JsArray
import kotlin.js.JsBoolean
import kotlin.js.Promise

/** Saves [bytes] as a download called [fileName]: the browser's own way to save a file. */
fun downloadFile(fileName: String, bytes: ByteArray, mimeType: String) {
	val parts = JsArray<JsAny?>()
	parts[0] = bytes.toInt8Array()
	val url = URL.createObjectURL(Blob(parts, BlobPropertyBag(type = mimeType)))
	val anchor = document.createElement("a") as HTMLAnchorElement
	anchor.href = url
	anchor.download = fileName.substringAfterLast('/')
	anchor.style.display = "none"
	document.body?.appendChild(anchor)
	anchor.click()
	anchor.remove()
	// revoking at once can race the download; a moment later is safe
	window.setTimeout({ URL.revokeObjectURL(url); null }, 1000)
}

/** Whether the browser's share sheet takes such a file (Web Share; Chrome allows only some types). */
fun browserCanShareFile(fileName: String, mimeType: String): Boolean = canShareFileJs(fileName, mimeType)

/**
 * The browser's share sheet for [bytes] as [fileName]; false if the user closed it. A browser that
 * refuses (the click that started this was too long ago, as a slow password hash can make it)
 * gets a download instead.
 */
suspend fun shareFileInBrowser(fileName: String, bytes: ByteArray, mimeType: String): Boolean =
	try {
		shareFileJs(fileName, bytes.toInt8Array(), mimeType).await<JsBoolean>().toBoolean()
	} catch (e: CancellationException) {
		throw e
	} catch (_: Throwable) {
		downloadFile(fileName, bytes, mimeType)
		true
	}

@JsFun(
	"""(name, type) => {
	try {
		return !!navigator.canShare?.({ files: [new File([], name, { type })] });
	} catch (e) {
		return false;
	}
}"""
)
private external fun canShareFileJs(name: String, type: String): Boolean

@JsFun(
	"""(name, data, type) => navigator.share({ files: [new File([data], name, { type })] })
	.then(() => true, (e) => { if (e.name === 'AbortError') return false; throw e; })"""
)
private external fun shareFileJs(name: String, data: Int8Array, type: String): Promise<JsBoolean>
