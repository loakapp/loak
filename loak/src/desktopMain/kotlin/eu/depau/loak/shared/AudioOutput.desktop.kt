package eu.depau.loak.shared

import dev.nucleusframework.rodio.PlaybackCallback
import dev.nucleusframework.rodio.RodioPlayer
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The rodio output, opened on first use and reopened after a failed open. Without an
 * audio device (a box with no sound card, a sound server that isn't running)
 * `RodioPlayer()` throws, which used to crash the app at startup. Until a device
 * opens, the output reads as idle and paused, and starting a source throws, which the
 * player reports like any source that failed to start.
 *
 * Every call into rodio blocks its caller: opening a device takes as long as the device
 * does, and a stream that stops feeding the sink parks the render callback inside the
 * library — and then parks the next call that needs the same lock, for tens of seconds.
 * Issued from the UI thread (a slider drag, a media key, the progress tick) one of those
 * froze the whole window; issued from the player's own loops, one parked long enough to
 * stop the app from noticing that playback had stopped. So every call hops onto
 * [dispatcher], and the reads and source starts the player steers by are bounded: a call
 * that doesn't come back in time reads as "no answer" ([null]) or fails the start, and the
 * caller carries on. The parked call keeps its thread until it returns — there is no way
 * to answer it — which is why nothing issues one of those in a loop.
 */
internal class AudioOutput(private val callback: PlaybackCallback) {
	/** The engine is driven from here; [Dispatchers.IO] so one parked call can't starve the UI. */
	private val dispatcher = Dispatchers.IO

	/**
	 * Creates and closes the players. rodio keeps a player's output stream in a thread-local of
	 * the thread that created it: the stream plays only while that thread lives, and only that
	 * thread can release it. Created on [dispatcher], whose idle threads exit after a minute, the
	 * stream died with its thread — the sink was never pulled again, and the next source change
	 * waited forever for it to drain, holding the lock every player shares.
	 */
	private val owner = Executors.newSingleThreadExecutor { Thread(it, "rodio-output").apply { isDaemon = true } }

	/** Holds the calls that ran past their timeout, so abandoning one doesn't cancel the rest. */
	private val calls = CoroutineScope(SupervisorJob() + dispatcher)

	/** The read that is still parked, if any (see [read]). */
	@Volatile
	private var pendingRead: Deferred<*>? = null

	@Volatile
	private var player: RodioPlayer? = null

	/** Remembered so an output opened later still has the volume the user set. */
	@Volatile
	private var volume = 1f

	/**
	 * Where the source now playing starts in its song. A remote stream rodio can't seek is taken
	 * from the server at an offset instead, so rodio's own position starts at 0 there; the offset
	 * is added back to every position this class reports, and taken off every seek, to keep
	 * "position" meaning "position in the song" for the player above.
	 */
	@Volatile
	private var startOffsetMs = 0L

	/**
	 * Creates the player outside the lock: a `RodioPlayer()` that parks (a device being torn
	 * down makes it wait for the native lock, for tens of seconds) must not hold the monitor
	 * that [close] needs — the player drops a dead output from its watchdog, and the UI thread
	 * closes it on exit. Two starts racing can create two players; the loser is dropped.
	 */
	private fun open(): RodioPlayer {
		player?.let { return it }
		val created = try {
			owner.submit(Callable { RodioPlayer() }).get()
		} catch (e: ExecutionException) {
			// the native library itself can't load (libasound missing): not fatal either
			val cause = e.cause ?: e
			throw if (cause is LinkageError) IllegalStateException("No audio output", cause) else cause
		}
		created.setCallback(callback)
		created.setVolume(volume)
		synchronized(this) {
			val existing = player
			if (existing != null) {
				owner.execute { created.close() }
				return existing
			}
			player = created
			return created
		}
	}

	/**
	 * Runs [block] on the engine, but returns [null] if it hasn't answered within [timeoutMs]
	 * instead of waiting for it. The call itself keeps running on its own coroutine and applies
	 * late (a queued pause still pauses once the lock it waited for is free) — only the caller's
	 * wait is bounded.
	 */
	private suspend fun <T> callWithin(timeoutMs: Long, block: () -> T): T? =
		withTimeoutOrNull(timeoutMs) { calls.async { block() }.await() }

	/** Takes a remote stream, optionally asked of the server [startAtMs] into the song. */
	suspend fun playUrl(url: String, loop: Boolean, startAtMs: Long = 0L) {
		startSource(STREAM_TIMED_OUT) { it.playUrl(url, loop) }
		startOffsetMs = startAtMs
	}

	/** Takes a local file: it is seekable, so it starts at the beginning and [seekToMs] moves it. */
	suspend fun playFile(path: String, loop: Boolean) {
		startSource(OUTPUT_TIMED_OUT) { it.playFile(path, loop) }
		startOffsetMs = 0L
	}

	suspend fun playRadio(url: String) {
		startSource(STREAM_TIMED_OUT) { it.playRadio(url) }
		startOffsetMs = 0L
	}

	/**
	 * Bumped by every start, by every start given up on and by [close]: a start that comes back
	 * to a newer one than its own drops the source it took.
	 */
	private val generation = AtomicInteger()

	/** Held by a start from taking its source until it has checked it may keep it. */
	private val startLock = Any()

	/**
	 * Hands [block] a source, failing the start with [timeoutMessage] if the output doesn't take
	 * it in time. A start parked in the native library (a server slow to answer, a stalled stream
	 * holding the engine's lock) does come back in the end and takes its source: by then the
	 * player has failed it, or moved on to another song, so it drops that source instead of
	 * playing a song the UI doesn't show. Starts take [startLock] so a newer start can't take its
	 * source between an older one's taking and dropping its own.
	 */
	private suspend fun startSource(timeoutMessage: String, block: (RodioPlayer) -> Unit) {
		val mine = generation.incrementAndGet()
		val started = callWithin(START_TIMEOUT_MS) {
			synchronized(startLock) {
				if (generation.get() != mine) return@synchronized
				val player = open()
				block(player)
				if (generation.get() != mine) player.clear()
			}
		}
		if (started == null) {
			generation.compareAndSet(mine, mine + 1)
			throw IllegalStateException(timeoutMessage)
		}
	}

	suspend fun play() = withContext(dispatcher) { player?.play() }

	suspend fun pause() = withContext(dispatcher) { player?.pause() }

	suspend fun clear(): Unit = withContext(dispatcher) {
		startOffsetMs = 0L
		player?.clear()
	}

	suspend fun seekToMs(ms: Long) {
		// the caller speaks in song positions; rodio's own source may have started at an offset
		val target = (ms - startOffsetMs).coerceAtLeast(0L)
		// bounded like a read: a seek takes the engine's lock, and one parked in it must not
		// hold the coroutine that owns the load (the source still gets the seek when it unparks)
		callWithin(ENGINE_TIMEOUT_MS, { player?.seekToMs(target) })
	}

	suspend fun setVolume(value: Float) {
		volume = value
		withContext(dispatcher) { player?.setVolume(value) }
	}

	/** The song's position, not rodio's: a source that started at an offset counts from there. */
	suspend fun getPositionMs(): Long? = read { player?.getPositionMs()?.plus(startOffsetMs) ?: 0L }

	suspend fun isSeekable(): Boolean = read { player?.isSeekable() ?: false } ?: false

	suspend fun isPaused(): Boolean? = read { player?.isPaused() ?: true }

	suspend fun isEmpty(): Boolean? = read { player?.isEmpty() ?: true }

	/**
	 * Reads the engine, at most one call at a time. A read that ran past its timeout is parked
	 * inside the library and will not come back until whatever holds the lock lets go, so the
	 * next one would only queue up behind it (enough of those and the app's other IO starves):
	 * report "no answer" instead until the parked call returns, which it does by itself.
	 */
	private suspend fun <T> read(block: () -> T): T? {
		pendingRead?.let { if (it.isActive) return null }
		val call = calls.async { block() }
		pendingRead = call
		return withTimeoutOrNull(ENGINE_TIMEOUT_MS) { call.await() }
	}

	/** Drops the output. Doesn't wait for a wedged callback, so it is safe to call from anywhere. */
	@Synchronized
	fun close() {
		player?.let { owner.execute { it.close() } }
		player = null
		generation.incrementAndGet()
		startOffsetMs = 0L
	}

	private companion object {
		/** Reads, and the seek, wait on the engine's lock; a healthy engine answers in microseconds. */
		const val ENGINE_TIMEOUT_MS = 2_000L

		/** A start opens a file or a connection, but a healthy one never takes this long. */
		const val START_TIMEOUT_MS = 10_000L

		/** A stream mostly parks the start on the server, or on a stalled stream before it. */
		const val STREAM_TIMED_OUT = "the stream didn't start in time"
		const val OUTPUT_TIMED_OUT = "the audio output is not responding"
	}
}
