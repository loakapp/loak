package eu.depau.loak.domain.models.settings

/** Only the choice travels with a backup. Auto is resolved on the receiving device. */
enum class EpaperMode {
	Auto, On, Off;

	fun enabled(detected: Boolean) = when (this) {
		Auto -> detected
		On -> true
		Off -> false
	}
}

/**
 * Android has no public panel-type flag. Match known reader IDs, not screen size, grayscale,
 * a generic chipset, or a name like "Page" without its vendor. Color panels count too.
 * Build IDs: https://github.com/koreader/android-luajit-launcher/blob/master/app/src/main/java/org/koreader/launcher/device/DeviceInfo.kt
 */
internal fun isEpaperReader(manufacturer: String, brand: String, model: String, device: String): Boolean {
	val maker = manufacturer.trim().lowercase()
	val label = brand.trim().lowercase()
	val id = model.trim().lowercase()
	return when {
		maker == "onyx" || maker == "boox" || label == "onyx" || label == "boox" -> {
			id in booxModels || device.trim().lowercase() in booxDevices
		}
		maker == "haoqing" -> id in setOf("m6", "m6c", "m7", "m103", "p6", "s6")
		label == "lenovo" -> id == "lenovo sp101fu"
		label == "hisense" -> id == "hitv205n"
		else -> false
	}
}

private val booxModels = setOf(
	"go6", "go6_2", "go7", "go103", "go103_2lumi", "gocolor7", "gocolor7_2",
	"noteair2", "noteair2p", "noteair3", "noteair3c", "noteair4c", "noteair5c",
	"nova3color", "novaair", "novaair2", "novaairc", "novapro",
	"page", "palma", "palma2", "palma2_pro_c", "poke4", "poke4lite", "poke5p",
	"poke5s", "poke6", "tabultra", "tabultrac"
)

private val booxDevices = setOf(
	"leaf", "leaf2", "leaf2_p", "leaf5c", "note", "note3", "note5", "noteair", "notemax",
	"nova", "nova2", "nova3", "poke3", "tabxc"
)
