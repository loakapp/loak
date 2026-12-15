package eu.depau.loak.di

import eu.depau.loak.util.LoakHttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.io.Buffer
import kotlinx.io.IOException
import kotlinx.io.readByteArray
import kotlinx.io.writeString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Sends the user's feedback. While crash reports are on, through the SDK, with its device
 * context. While they're off the SDK isn't running, and starting it would report crashes too,
 * so the report goes straight to Sentry's envelope endpoint holding only what the user chose to
 * send, the app's version and the platform. An error report ([error], the stack trace the user
 * asked to send from an error screen) always goes that way.
 */
internal suspend fun sendFeedback(
	message: String,
	email: String?,
	screenshotPng: ByteArray?,
	logs: String?,
	error: String?,
	platform: PlatformType,
) {
	if (error == null && isSentryEnabled()) return sendSentryFeedback(message, email, screenshotPng, logs)
	postFeedbackEnvelope(
		message, email, platform, listOfNotNull(
			screenshotPng?.let { Attachment("screenshot.png", "image/png", it) },
			logs?.let { Attachment("logs.txt", "text/plain", it.encodeToByteArray()) },
			error?.let { Attachment("error.txt", "text/plain", it.encodeToByteArray()) },
		)
	)
}

private class Attachment(val name: String, val type: String, val bytes: ByteArray)

private val ENVELOPE_URL = Url(SENTRY_DSN).let {
	// the key in the query, as the browser SDK sends it: no preflight on the web
	"https://${it.host}/api${it.encodedPath}/envelope/?sentry_key=${it.user}&sentry_version=7"
}

@OptIn(ExperimentalUuidApi::class)
private suspend fun postFeedbackEnvelope(
	message: String,
	email: String?,
	platform: PlatformType,
	attachments: List<Attachment>,
) {
	val id = Uuid.random().toHexString()
	val event = buildJsonObject {
		put("event_id", id)
		put("timestamp", Clock.System.now().toEpochMilliseconds() / 1000.0)
		put("platform", "other")
		put("level", "info")
		put("release", LOAK_VERSION)
		put("dist", SENTRY_BUILD_COMMIT)
		put("environment", SENTRY_ENVIRONMENT)
		putJsonObject("tags") { put("app.platform", platform.name) }
		// Sentry derives the sender's city from its IP address unless the feedback already has a
		// location; an empty one isn't enough for feedback
		putJsonObject("user") { putJsonObject("geo") { put("city", "[REDACTED]") } }
		putJsonObject("contexts") {
			putJsonObject("feedback") {
				put("message", message)
				email?.let { put("contact_email", it) }
				put("source", "custom")
			}
		}
	}
	val body = Buffer()
	fun item(header: JsonObject, payload: ByteArray) {
		body.writeString("$header\n")
		body.write(payload)
		body.writeString("\n")
	}
	body.writeString("${buildJsonObject { put("event_id", id) }}\n")
	item(buildJsonObject { put("type", "feedback") }, event.toString().encodeToByteArray())
	attachments.forEach {
		item(buildJsonObject {
			put("type", "attachment")
			put("length", it.bytes.size)
			put("filename", it.name)
			put("content_type", it.type)
		}, it.bytes)
	}
	val response: HttpResponse = LoakHttpClient().use { client ->
		client.post(ENVELOPE_URL) {
			contentType(ContentType.Text.Plain)
			setBody(body.readByteArray())
		}
	}
	if (!response.status.isSuccess()) throw IOException("Sentry answered ${response.status}")
}
