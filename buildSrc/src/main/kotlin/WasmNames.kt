import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Rewrites the wasm module [file] keeping only the function names of its `name` section
 * (binaryen's `-g` keeps all of them: locals, types, globals, fields), so browser stack traces
 * name Kotlin functions for about half of what the whole section costs.
 */
fun keepOnlyFunctionNames(file: File) {
	val b = file.readBytes()
	val out = ByteArrayOutputStream().apply { write(b, 0, 8) }
	var i = 8
	while (i < b.size) {
		val start = i
		val id = b[i++].toInt()
		val (size, bodyStart) = uleb(b, i)
		val end = bodyStart + size
		val (nameLength, nameStart) = uleb(b, bodyStart)
		if (id == 0 && String(b, nameStart, nameLength) == "name") {
			val body = ByteArrayOutputStream().apply { write(b, bodyStart, nameStart + nameLength - bodyStart) }
			var j = nameStart + nameLength
			while (j < end) {
				val (subSize, subStart) = uleb(b, j + 1)
				// 0: the module's name, 1: function names
				if (b[j] <= 1) body.write(b, j, subStart + subSize - j)
				j = subStart + subSize
			}
			out.write(0)
			out.write(encodeUleb(body.size()))
			body.writeTo(out)
		} else {
			out.write(b, start, end - start)
		}
		i = end
	}
	file.writeBytes(out.toByteArray())
}

private fun uleb(b: ByteArray, from: Int): Pair<Int, Int> {
	var result = 0
	var shift = 0
	var i = from
	while (true) {
		val x = b[i++].toInt()
		result = result or ((x and 0x7f) shl shift)
		if (x and 0x80 == 0) return result to i
		shift += 7
	}
}

private fun encodeUleb(value: Int): ByteArray {
	val out = ByteArrayOutputStream()
	var v = value
	do {
		val x = v and 0x7f
		v = v ushr 7
		out.write(if (v != 0) x or 0x80 else x)
	} while (v != 0)
	return out.toByteArray()
}
