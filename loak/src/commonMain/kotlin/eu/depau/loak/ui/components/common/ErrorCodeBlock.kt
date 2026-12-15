package eu.depau.loak.ui.components.common

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_report_error
import eu.depau.loak.ui.components.sheets.reportErrorAction
import org.jetbrains.compose.resources.stringResource
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.Check
import eu.depau.loak.icons.outlined.Copy
import kotlin.time.Duration.Companion.seconds

/** [onReport]: before the feedback sheet opens, offered while crash reports are off. */
@Composable
fun ErrorCodeBlock(error: Throwable, onReport: () -> Unit = {}) {

	@Suppress("DEPRECATION")
	val clipboard = LocalClipboardManager.current
	var copied by remember { mutableStateOf(false) }

	LaunchedEffect(copied) {
		if (copied) {
			delay(2.seconds)
			copied = false
		}
	}

	val report = reportErrorAction(error)
	Column(horizontalAlignment = Alignment.End) {
		// above the trace, which can run longer than the screen
		if (report != null) {
			TextButton(onClick = { onReport(); report() }) {
				Text(stringResource(Res.string.action_report_error))
			}
		}
		Box {
			SelectionContainer(
				Modifier
					.background(
						MaterialTheme.colorScheme.surfaceContainer,
						MaterialTheme.shapes.extraSmall
					)
					.padding(8.dp)
					.horizontalScroll(rememberScrollState())
			) {
				Text(
					error.stackTraceToString(),
					fontFamily = FontFamily.Monospace,
					fontSize = 10.sp,
					lineHeight = 10.sp,
					color = MaterialTheme.colorScheme.onSurface,
					modifier = Modifier.padding(end = 48.dp)
				)
			}
			IconButton(
				modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
				onClick = {
					clipboard.setText(AnnotatedString(error.stackTraceToString()))
					copied = true
				},
				content = {
					Icon(
						if (copied) Icons.Outlined.Check else Icons.Outlined.Copy,
						null
					)
				},
				colors = IconButtonDefaults.iconButtonColors(MaterialTheme.colorScheme.surfaceContainerHighest)
			)
		}
	}
}
