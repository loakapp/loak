package eu.depau.loak.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Keep the paper and text at the two endpoints. Reserve gray for separating layered
// surfaces, inactive tracks and selected rows where white-on-white would lose state.
internal val epaperColors = lightColorScheme(
	primary = Color.Black, onPrimary = Color.White, inversePrimary = Color.White,
	secondary = Color.Black, onSecondary = Color.White,
	tertiary = Color.Black, onTertiary = Color.White,
	primaryContainer = Color(0xFFD0D0D0), onPrimaryContainer = Color.Black,
	secondaryContainer = Color(0xFFD0D0D0), onSecondaryContainer = Color.Black,
	tertiaryContainer = Color(0xFFD0D0D0), onTertiaryContainer = Color.Black,
	primaryFixed = Color(0xFFD0D0D0), primaryFixedDim = Color(0xFFB0B0B0),
	onPrimaryFixed = Color.Black, onPrimaryFixedVariant = Color.Black,
	secondaryFixed = Color(0xFFD0D0D0), secondaryFixedDim = Color(0xFFB0B0B0),
	onSecondaryFixed = Color.Black, onSecondaryFixedVariant = Color.Black,
	tertiaryFixed = Color(0xFFD0D0D0), tertiaryFixedDim = Color(0xFFB0B0B0),
	onTertiaryFixed = Color.Black, onTertiaryFixedVariant = Color.Black,
	background = Color.White, onBackground = Color.Black,
	surface = Color.White, onSurface = Color.Black, surfaceTint = Color.Transparent,
	surfaceVariant = Color(0xFFD0D0D0), onSurfaceVariant = Color.Black,
	inverseSurface = Color.Black, inverseOnSurface = Color.White,
	surfaceBright = Color.White, surfaceDim = Color(0xFFD0D0D0),
	surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
	surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF0F0F0),
	surfaceContainerHighest = Color(0xFFD0D0D0),
	outline = Color.Black, outlineVariant = Color.Black, scrim = Color.Black,
	error = Color.Black, onError = Color.White,
	errorContainer = Color.Black, onErrorContainer = Color.White
)

val ColorScheme.positive: Color
	@Composable
	get() = if (isSystemInDarkTheme()) Color(0xFF50C660) else Color(0xFF238636)

val ColorScheme.warning: Color
	@Composable
	get() = if (isSystemInDarkTheme()) Color(0xFFEFB55F) else Color(0xFFAC8132)

val ColorScheme.red: Color
	@Composable
	get() = if (isSystemInDarkTheme()) Color(0xFFEF5F5F) else Color(0xFFAC3232)

val ColorScheme.purple: Color
	@Composable
	get() = if (isSystemInDarkTheme()) Color(0xFF955FEF) else Color(0xFF674699)

val ColorScheme.blue: Color
	@Composable
	get() = if (isSystemInDarkTheme()) Color(0xFF5F99EF) else Color(0xFF445FAA)

val ColorScheme.pink: Color
	@Composable
	get() = if (isSystemInDarkTheme()) Color(0xFFEF5F91) else Color(0xFFAA4474)
