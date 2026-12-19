package eu.depau.loak.ui.theme

import androidx.compose.animation.core.snap
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ShapeDefaults
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import org.koin.compose.koinInject
import eu.depau.loak.domain.manager.PreferenceManager

internal val LocalEpaperMode = staticCompositionLocalOf { false }

// Material controls and the player title still reach the same end states, in one frame.
private object PaperMotion : MotionScheme {
	override fun <T> defaultSpatialSpec() = snap<T>()
	override fun <T> fastSpatialSpec() = snap<T>()
	override fun <T> slowSpatialSpec() = snap<T>()
	override fun <T> defaultEffectsSpec() = snap<T>()
	override fun <T> fastEffectsSpec() = snap<T>()
	override fun <T> slowEffectsSpec() = snap<T>()
}

@Composable
fun LoakTheme(
	colorScheme: ColorScheme? = null,
	content: @Composable () -> Unit
) {
	val preferenceManager = koinInject<PreferenceManager>()
	val accentSeed = LocalGenreAccent.current?.color
	// Apply the override to nested sheets and album palettes too, without replacing the
	// user's saved colors, dark mode or player styles.
	val epaper = preferenceManager.epaperMode
	val scheme = if (epaper) epaperColors
	else colorScheme ?: preferenceManager.theme.colorScheme(accentSeed)
	val motionScheme = if (epaper) PaperMotion else remember { MotionScheme.expressive() }
	val shapes = Shapes(
		extraSmall = ContinuousRoundedRectangle(ShapeDefaults.ExtraSmall.topStart),
		small = ContinuousRoundedRectangle(ShapeDefaults.Small.topStart),
		medium = ContinuousRoundedRectangle(ShapeDefaults.Medium.topStart),
		large = ContinuousRoundedRectangle(ShapeDefaults.Large.topStart),
		extraLarge = ContinuousRoundedRectangle(ShapeDefaults.ExtraLarge.topStart),
		largeIncreased = ContinuousRoundedRectangle(ShapeDefaults.LargeIncreased.topStart),
		extraLargeIncreased = ContinuousRoundedRectangle(ShapeDefaults.ExtraLargeIncreased.topStart),
		extraExtraLarge = ContinuousRoundedRectangle(ShapeDefaults.ExtraExtraLarge.topStart)
	)
	MaterialExpressiveTheme(
		colorScheme = scheme,
		motionScheme = motionScheme,
		typography = typography(),
		shapes = shapes,
	) {
		CompositionLocalProvider(LocalEpaperMode provides epaper, content = content)
	}
}
