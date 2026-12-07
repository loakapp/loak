package eu.depau.loak.ui.screens.backup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldLabelScope
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import eu.depau.loak.di.LocalNavStack
import eu.depau.loak.di.LocalPlatformContext
import eu.depau.loak.di.PlatformType
import eu.depau.loak.domain.backup.BackupFormat
import eu.depau.loak.domain.backup.BackupQr
import eu.depau.loak.domain.backup.BackupManager
import eu.depau.loak.domain.backup.BackupPart
import eu.depau.loak.domain.backup.BackupSnapshot
import eu.depau.loak.domain.backup.BackupReadException
import eu.depau.loak.domain.backup.BackupReadReason
import eu.depau.loak.domain.manager.LoginFailureException
import eu.depau.loak.domain.manager.PermissionManager
import eu.depau.loak.domain.manager.SessionManager
import eu.depau.loak.generated.resources.Res
import eu.depau.loak.generated.resources.action_back
import eu.depau.loak.generated.resources.action_backup_choose_other_file
import eu.depau.loak.generated.resources.action_backup_replace_restore
import eu.depau.loak.generated.resources.action_backup_restore
import eu.depau.loak.generated.resources.action_backup_try_again
import eu.depau.loak.generated.resources.action_backup_unlock
import eu.depau.loak.generated.resources.action_backup_use_file_instead
import eu.depau.loak.generated.resources.action_cancel
import eu.depau.loak.generated.resources.action_hide_password
import eu.depau.loak.generated.resources.action_open_settings
import eu.depau.loak.generated.resources.action_show_password
import eu.depau.loak.generated.resources.count_backup_integrations
import eu.depau.loak.generated.resources.error_backup_file_failed
import eu.depau.loak.generated.resources.error_backup_file_invalid
import eu.depau.loak.generated.resources.error_backup_wrong_code
import eu.depau.loak.generated.resources.error_backup_wrong_password
import eu.depau.loak.generated.resources.info_backup_replaces_account
import eu.depau.loak.generated.resources.info_backup_restore_failed
import eu.depau.loak.generated.resources.info_backup_restore_wizard
import eu.depau.loak.generated.resources.info_backup_review
import eu.depau.loak.generated.resources.info_backup_review_unchecked
import eu.depau.loak.generated.resources.info_backup_scan
import eu.depau.loak.generated.resources.info_backup_scan_failed
import eu.depau.loak.generated.resources.info_backup_scan_invalid
import eu.depau.loak.generated.resources.info_backup_signin_failed
import eu.depau.loak.generated.resources.info_backup_code
import eu.depau.loak.generated.resources.info_backup_password
import eu.depau.loak.generated.resources.label_backup_code
import eu.depau.loak.generated.resources.label_backup_password
import eu.depau.loak.generated.resources.label_backup_working
import eu.depau.loak.generated.resources.notice_local_network_denied
import eu.depau.loak.generated.resources.option_device_name
import eu.depau.loak.generated.resources.subtitle_backup_choose_file
import eu.depau.loak.generated.resources.subtitle_backup_camera_unavailable
import eu.depau.loak.generated.resources.subtitle_backup_review_needs_server
import eu.depau.loak.generated.resources.subtitle_backup_review_server
import eu.depau.loak.generated.resources.subtitle_backup_review_server_headers
import eu.depau.loak.generated.resources.subtitle_backup_scan_qr
import eu.depau.loak.generated.resources.subtitle_local_network_denied
import eu.depau.loak.generated.resources.subtitle_local_network_denied_web
import eu.depau.loak.generated.resources.title_backup_choose_file
import eu.depau.loak.generated.resources.title_backup_code
import eu.depau.loak.generated.resources.title_backup_password
import eu.depau.loak.generated.resources.title_backup_restore_failed
import eu.depau.loak.generated.resources.title_backup_restore_to_device
import eu.depau.loak.generated.resources.title_backup_restore_wizard
import eu.depau.loak.generated.resources.title_backup_review
import eu.depau.loak.generated.resources.title_backup_scan_failed
import eu.depau.loak.generated.resources.title_backup_scan_invalid
import eu.depau.loak.generated.resources.title_backup_scan_qr
import eu.depau.loak.generated.resources.title_backup_signin_failed
import eu.depau.loak.generated.resources.title_backup_this_device
import eu.depau.loak.generated.resources.title_restore_backup
import eu.depau.loak.icons.Icons
import eu.depau.loak.icons.outlined.ChevronForward
import eu.depau.loak.icons.outlined.Error
import eu.depau.loak.icons.outlined.FactCheck
import eu.depau.loak.icons.outlined.FolderOpen
import eu.depau.loak.icons.outlined.Lock
import eu.depau.loak.icons.outlined.Password
import eu.depau.loak.icons.outlined.QrCodeScanner
import eu.depau.loak.icons.outlined.SettingsBackupRestore
import eu.depau.loak.icons.outlined.Smartphone
import eu.depau.loak.icons.outlined.Visibility
import eu.depau.loak.icons.outlined.VisibilityOff
import eu.depau.loak.icons.outlined.Warning
import eu.depau.loak.ui.components.common.SegmentedListItem
import eu.depau.loak.ui.components.common.SegmentedListItemDefaults
import eu.depau.loak.ui.components.dialogs.DialogButton
import eu.depau.loak.ui.components.dialogs.FormDialog
import eu.depau.loak.ui.components.sheets.redactInFeedbackScreenshot
import eu.depau.loak.ui.navigation.Screen
import eu.depau.loak.ui.screens.settings.DeviceNameDialog
import eu.depau.loak.ui.screens.settings.SettingsScaffold
import eu.depau.loak.ui.screens.settings.components.SettingsGroup
import eu.depau.loak.ui.screens.settings.components.SettingsNavItem
import eu.depau.loak.ui.screens.setup.WizardButton
import eu.depau.loak.ui.screens.setup.WizardScaffold
import eu.depau.loak.util.Logger
import eu.depau.loak.util.instanceHost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Why a chosen file could not be used. */
private enum class FileError { Unreadable, Invalid }

/** What the camera gave: nothing yet, a failure, or a code that isn't a Lo'ak backup. */
private enum class ScanState { Scanning, Failed, Invalid }

/** The parts that only make sense with the sign-in they were made under. */
private val libraryParts = setOf(BackupPart.DOWNLOADS, BackupPart.HISTORY)

/**
 * Opens the file chooser and takes the backup from there: straight to Review, or to the
 * password page when the file is protected. A dismissed chooser ([BackupFiles.open] returning
 * null) leaves the user where they are; it is not a failure.
 *
 * [leave] runs before the next page is pushed, so a page that opened the chooser (the
 * scanner) can get out of the way.
 */
@Composable
private fun rememberChooseBackupFile(
	leave: () -> Unit,
	onError: (FileError) -> Unit
): () -> Unit {
	val backStack = LocalNavStack.current
	val session = koinInject<BackupSession>()
	val files = rememberBackupFiles()
	val scope = rememberCoroutineScope()
	return {
		scope.launch {
			val bytes = try {
				files.open()
			} catch (e: CancellationException) {
				throw e
			} catch (e: Throwable) {
				// a BackupFileException is the file's fault; anything else is the chooser's
				if (e !is BackupFileException) Logger.e("BackupRestore", "File chooser failed", e)
				onError(FileError.Unreadable)
				null
			} ?: return@launch
			try {
				if (BackupFormat.isProtected(bytes)) {
					session.selectFile(bytes)
					leave()
					backStack.add(Screen.Backup.Password)
				} else {
					session.decoded(withContext(Dispatchers.Default) { BackupFormat.decode(bytes) })
					leave()
					backStack.add(Screen.Backup.Review)
				}
			} catch (e: CancellationException) {
				throw e
			} catch (_: Throwable) {
				session.clear()
				onError(FileError.Invalid)
			}
		}
	}
}

/**
 * Where a restore starts: a QR code shown by Lo'ak on the other device, or a file it saved.
 * The wizard's look on a fresh install, a settings page when signed in.
 */
@Composable
fun BackupRestoreScreen() {
	val backStack = LocalNavStack.current
	val scanner = rememberBackupQrScanner()
	var fileError by remember { mutableStateOf<FileError?>(null) }
	val chooseFile = rememberChooseBackupFile(
		leave = {},
		onError = { fileError = it }
	)
	val scan = dropUnlessResumed { backStack.add(Screen.Backup.Scan) }
	val fileErrorText = fileError?.let {
		stringResource(
			if (it == FileError.Invalid) Res.string.error_backup_file_invalid
			else Res.string.error_backup_file_failed
		)
	}

	if (backStack.any { it is Screen.Login }) {
		WizardScaffold(
			title = stringResource(Res.string.title_backup_restore_wizard),
			icon = Icons.Outlined.SettingsBackupRestore,
			description = stringResource(Res.string.info_backup_restore_wizard),
			actions = {
				TextButton(onClick = dropUnlessResumed { backStack.removeLastOrNull() }) {
					Text(stringResource(Res.string.action_back))
				}
				Spacer(Modifier.weight(1f))
			}
		) {
			RestoreOption(
				icon = Icons.Outlined.QrCodeScanner,
				title = stringResource(Res.string.title_backup_scan_qr),
				subtitle = stringResource(
					if (scanner == null) Res.string.subtitle_backup_camera_unavailable
					else Res.string.subtitle_backup_scan_qr
				),
				enabled = scanner != null,
				onClick = scan
			)
			RestoreOption(
				icon = Icons.Outlined.FolderOpen,
				title = stringResource(Res.string.title_backup_choose_file),
				subtitle = stringResource(Res.string.subtitle_backup_choose_file),
				onClick = chooseFile
			)
			fileErrorText?.let {
				BackupBanner(text = it, tone = BackupBannerTone.Error, icon = Icons.Outlined.Error)
			}
		}
	} else {
		SettingsScaffold(stringResource(Res.string.title_restore_backup)) {
			SettingsGroup {
				SettingsNavItem(
					onClick = scan,
					enabled = scanner != null,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 2),
					leadingContent = { Icon(Icons.Outlined.QrCodeScanner, null) },
					supportingContent = {
						Text(
							stringResource(
								if (scanner == null) Res.string.subtitle_backup_camera_unavailable
								else Res.string.subtitle_backup_scan_qr
							)
						)
					}
				) { Text(stringResource(Res.string.title_backup_scan_qr)) }
				SettingsNavItem(
					onClick = chooseFile,
					shapes = SegmentedListItemDefaults.segmentedShapes(index = 1, count = 2),
					leadingContent = { Icon(Icons.Outlined.FolderOpen, null) },
					supportingContent = { Text(stringResource(Res.string.subtitle_backup_choose_file)) }
				) { Text(stringResource(Res.string.title_backup_choose_file)) }
			}
			fileErrorText?.let {
				BackupBanner(text = it, tone = BackupBannerTone.Error, icon = Icons.Outlined.Error)
			}
		}
	}
}

/** One of the two ways in, as the setup wizard's big choice. */
@Composable
private fun RestoreOption(
	icon: ImageVector,
	title: String,
	subtitle: String,
	onClick: () -> Unit,
	enabled: Boolean = true
) {
	Surface(
		onClick = onClick,
		enabled = enabled,
		shape = MaterialTheme.shapes.extraLarge,
		color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
		modifier = Modifier.fillMaxWidth()
	) {
		Row(
			modifier = Modifier.padding(16.dp),
			horizontalArrangement = Arrangement.spacedBy(16.dp),
			verticalAlignment = Alignment.CenterVertically
		) {
			Box(
				modifier = Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
				contentAlignment = Alignment.Center
			) {
				Icon(icon, null, Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
			}
			Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
				Text(title, style = MaterialTheme.typography.titleMedium)
				Text(
					subtitle,
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			Icon(Icons.Outlined.ChevronForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
		}
	}
}

/**
 * The camera, over a dark page. The scanner itself is the platform's; a scan that reads
 * nothing (cancelled, or no camera UI) just goes back, and a code that isn't a Lo'ak backup
 * says so with a way on from here.
 */
@Composable
fun BackupScanScreen() {
	val backStack = LocalNavStack.current
	val session = koinInject<BackupSession>()
	val scanner = rememberBackupQrScanner()
	var attempt by remember { mutableIntStateOf(0) }
	var state by remember { mutableStateOf(ScanState.Scanning) }
	var fileError by remember { mutableStateOf<FileError?>(null) }
	val chooseFile = rememberChooseBackupFile(
		leave = { backStack.removeLastOrNull() },
		onError = { fileError = it }
	)

	LaunchedEffect(attempt, scanner) {
		val camera = scanner ?: run {
			backStack.removeLastOrNull()
			return@LaunchedEffect
		}
		state = ScanState.Scanning
		val text = try {
			camera.scan()
		} catch (e: CancellationException) {
			throw e
		} catch (_: Throwable) {
			state = ScanState.Failed
			null
		}
		// null: the scan was cancelled, which is not a failure
		if (text == null) {
			if (state == ScanState.Scanning) backStack.removeLastOrNull()
			return@LaunchedEffect
		}
		val next = try {
			session.open(text)
		} catch (e: CancellationException) {
			throw e
		} catch (_: Throwable) {
			state = ScanState.Invalid
			null
		} ?: return@LaunchedEffect
		backStack.removeLastOrNull()
		backStack.add(next)
	}

	Column(
		modifier = Modifier
			.fillMaxSize()
			.background(MaterialTheme.colorScheme.scrim)
			.padding(horizontal = 20.dp, vertical = 24.dp),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(24.dp)
	) {
		Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
			TextButton(onClick = dropUnlessResumed { backStack.removeLastOrNull() }) {
				Text(
					stringResource(Res.string.action_back),
					color = MaterialTheme.colorScheme.inverseOnSurface
				)
			}
		}
		if (state == ScanState.Scanning) scanner?.preview?.invoke(Modifier.weight(1f).fillMaxWidth())
		Text(
			stringResource(Res.string.info_backup_scan),
			style = MaterialTheme.typography.bodyLarge,
			color = MaterialTheme.colorScheme.inverseOnSurface,
			modifier = Modifier.padding(top = 24.dp)
		)
		when (state) {
			ScanState.Scanning -> Unit
			ScanState.Failed -> {
				BackupBanner(
					text = stringResource(Res.string.info_backup_scan_failed),
					tone = BackupBannerTone.Error,
					icon = Icons.Outlined.Error,
					title = stringResource(Res.string.title_backup_scan_failed)
				)
				ScanActions(
					onRetry = { attempt++ },
					onOpenSettings = scanner?.settings(koinInject<PermissionManager>())
				)
			}
			ScanState.Invalid -> BackupBanner(
				text = stringResource(Res.string.info_backup_scan_invalid),
				tone = BackupBannerTone.Error,
				icon = Icons.Outlined.Error,
				title = stringResource(Res.string.title_backup_scan_invalid)
			)
		}
		fileError?.let { error ->
			BackupBanner(
				text = stringResource(
					if (error == FileError.Invalid) Res.string.error_backup_file_invalid
					else Res.string.error_backup_file_failed
				),
				tone = BackupBannerTone.Error,
				icon = Icons.Outlined.Error
			)
		}
		TextButton(onClick = chooseFile) {
			Text(
				stringResource(Res.string.action_backup_use_file_instead),
				color = MaterialTheme.colorScheme.inverseOnSurface
			)
		}
	}
}

/** What to do about a camera that can't be used: try again, or let the user allow it where they can. */
@Composable
private fun ScanActions(onRetry: () -> Unit, onOpenSettings: (() -> Unit)?) {
	Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		TextButton(onClick = onRetry) {
			Text(stringResource(Res.string.action_backup_try_again), color = MaterialTheme.colorScheme.inverseOnSurface)
		}
		if (onOpenSettings != null) {
			TextButton(onClick = onOpenSettings) {
				Text(stringResource(Res.string.action_open_settings), color = MaterialTheme.colorScheme.inverseOnSurface)
			}
		}
	}
}

/**
 * A protected file's password, or the code shown next to a sealed QR code. Nothing is read
 * until it opens the backup; one that doesn't says so and leaves the backup chosen, so another
 * one can be tried.
 */
@Composable
fun BackupPasswordScreen() {
	val backStack = LocalNavStack.current
	val session = koinInject<BackupSession>()
	val scope = rememberCoroutineScope()
	val password = remember { TextFieldState() }
	var passwordShown by remember { mutableStateOf(false) }
	var failure by remember { mutableStateOf<BackupReadReason?>(null) }
	var working by remember { mutableStateOf(false) }
	val bytes = session.fileBytes
	val link = session.lockedLink
	if (bytes == null && link == null) {
		LaunchedEffect(Unit) {
			if (backStack.lastOrNull() == Screen.Backup.Password) backStack.removeLastOrNull()
		}
		return
	}
	val isCode = link != null
	val inSetup = backStack.any { it is Screen.Login }
	val unlock: () -> Unit = {
		scope.launch {
			working = true
			failure = null
			try {
				val passphrase = password.text.toString()
				session.decoded(withContext(Dispatchers.Default) {
					if (link != null) BackupQr.decode(link, passphrase) else BackupFormat.decode(bytes!!, passphrase)
				})
				// the password page has no meaning once the backup is open
				backStack.removeLastOrNull()
				backStack.add(Screen.Backup.Review)
			} catch (e: CancellationException) {
				throw e
			} catch (e: BackupReadException) {
				failure = e.reason
			} catch (_: Throwable) {
				failure = BackupReadReason.Corrupted
			}
			working = false
		}
	}
	val content: @Composable ColumnScope.() -> Unit = {
		val label: @Composable TextFieldLabelScope.() -> Unit = {
			Text(stringResource(if (isCode) Res.string.label_backup_code else Res.string.label_backup_password))
		}
		val leadingIcon = @Composable { Icon(Icons.Outlined.Password, null) }
		val supportingText: (@Composable () -> Unit)? = if (failure != null) {
			{
				Text(stringResource(when {
					failure != BackupReadReason.UnlockFailed -> Res.string.error_backup_file_invalid
					isCode -> Res.string.error_backup_wrong_code
					else -> Res.string.error_backup_wrong_password
				}))
			}
		} else null
		if (isCode) {
			// the code is on the other device's screen anyway: typed as shown, the dash put in
			OutlinedTextField(
				state = password,
				modifier = Modifier.fillMaxWidth().redactInFeedbackScreenshot(),
				isError = failure != null,
				label = label,
				leadingIcon = leadingIcon,
				inputTransformation = BackupCodeInput,
				outputTransformation = BackupCodeDash,
				lineLimits = TextFieldLineLimits.SingleLine,
				keyboardOptions = KeyboardOptions(
					capitalization = KeyboardCapitalization.Characters,
					autoCorrectEnabled = false,
					keyboardType = KeyboardType.Ascii
				),
				supportingText = supportingText,
				enabled = !working
			)
		} else {
			OutlinedSecureTextField(
				state = password,
				modifier = Modifier.fillMaxWidth().redactInFeedbackScreenshot(),
				isError = failure != null,
				label = label,
				leadingIcon = leadingIcon,
				trailingIcon = {
					IconButton(onClick = { passwordShown = !passwordShown }) {
						Icon(
							if (passwordShown) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
							stringResource(
								if (passwordShown) Res.string.action_hide_password
								else Res.string.action_show_password
							)
						)
					}
				},
				textObfuscationMode = if (passwordShown) TextObfuscationMode.Visible
				else TextObfuscationMode.RevealLastTyped,
				keyboardOptions = KeyboardOptions(
					autoCorrectEnabled = false,
					keyboardType = KeyboardType.Password
				),
				supportingText = supportingText,
				enabled = !working
			)
		}
		if (failure != null && !isCode) {
			TextButton(
				onClick = dropUnlessResumed { backStack.removeLastOrNull() },
				modifier = Modifier.align(Alignment.Start)
			) { Text(stringResource(Res.string.action_backup_choose_other_file)) }
		}
	}
	val title = stringResource(if (isCode) Res.string.title_backup_code else Res.string.title_backup_password)

	if (inSetup) {
		WizardScaffold(
			title = title,
			icon = Icons.Outlined.Lock,
			description = stringResource(if (isCode) Res.string.info_backup_code else Res.string.info_backup_password),
			actions = {
				TextButton(onClick = dropUnlessResumed { backStack.removeLastOrNull() }) {
					Text(stringResource(Res.string.action_back))
				}
				Spacer(Modifier.weight(1f))
				WizardButton(
					text = stringResource(Res.string.action_backup_unlock),
					enabled = !working && password.text.isNotEmpty(),
					onClick = unlock
				)
			}
		) {
			content()
		}
	} else {
		SettingsScaffold(title) {
			content()
			Button(
				onClick = unlock,
				enabled = !working && password.text.isNotEmpty(),
				modifier = Modifier.fillMaxWidth()
			) { Text(stringResource(Res.string.action_backup_unlock)) }
		}
	}
}

/**
 * What the backup holds, what of it to restore, and the one button that changes anything.
 * The incoming sign-in is checked before any changes are made.
 */
@Composable
fun BackupReviewScreen() {
	val backStack = LocalNavStack.current
	val session = koinInject<BackupSession>()
	val manager = koinInject<BackupManager>()
	val sessionManager = koinInject<SessionManager>()
	val permissionManager = koinInject<PermissionManager>()
	val scope = rememberCoroutineScope()
	val snapshot = session.snapshot
	if (snapshot == null) {
		LaunchedEffect(Unit) {
			if (backStack.lastOrNull() == Screen.Backup.Review) backStack.removeLastOrNull()
		}
		return
	}
	val inSetup = backStack.any { it is Screen.Login }
	val available = BackupPart.entries.filter { it in snapshot.parts }
	// the download list is the one thing never restored unless asked for
	var checked by rememberSaveable {
		mutableStateOf(available.filter { it != BackupPart.DOWNLOADS }.map { it.name })
	}
	val selected = available.filter { it.name in checked }.toSet()
	// the download list and local plays belong to the sign-in they were made under
	val libraryAllowed = manager.canRestoreLibraryData(snapshot, selected)
	val effective = selected.filter { it !in libraryParts || libraryAllowed }.toSet()
	val replaces = BackupPart.SERVER in effective && manager.replacesAccount(snapshot)
	var restoring by remember { mutableStateOf(false) }
	var signInFailed by remember { mutableStateOf(false) }
	var restoreFailed by remember { mutableStateOf(false) }
	var networkDenied by remember { mutableStateOf(false) }
	var renaming by rememberSaveable { mutableStateOf(false) }
	var deviceName by remember { mutableStateOf(sessionManager.deviceName) }

	val restore: () -> Unit = {
		scope.launch {
			restoring = true
			signInFailed = false
			restoreFailed = false
			try {
				val url = snapshot.origin?.url ?: snapshot.server?.url
				if (BackupPart.SERVER in effective && url != null &&
					!permissionManager.requestLocalNetworkPermission(url)
				) {
					networkDenied = true
					restoring = false
					return@launch
				}
				manager.restore(snapshot, effective)
				session.clear()
				if (inSetup) {
					// the wizard takes it from here: Connected, then the library syncs
					backStack.clear()
					backStack.add(Screen.Login)
				} else {
					backStack.removeAll { it is Screen.Backup }
				}
			} catch (e: CancellationException) {
				throw e
			} catch (_: LoginFailureException) {
				signInFailed = true
				restoring = false
			} catch (_: Throwable) {
				restoreFailed = true
				restoring = false
			}
		}
	}
	// back to where the flow started: the wizard's first page, or Backup & transfer
	val leave: () -> Unit = {
		session.clear()
		backStack.removeAll { it is Screen.Backup }
	}

	val failureTitle = when {
		signInFailed -> stringResource(Res.string.title_backup_signin_failed)
		restoreFailed -> stringResource(Res.string.title_backup_restore_failed)
		else -> null
	}
	val failureText = when {
		signInFailed -> stringResource(Res.string.info_backup_signin_failed)
		restoreFailed -> stringResource(Res.string.info_backup_restore_failed)
		else -> null
	}
	val label = stringResource(
		when {
			signInFailed || restoreFailed -> Res.string.action_backup_try_again
			replaces -> Res.string.action_backup_replace_restore
			else -> Res.string.action_backup_restore
		}
	)
	val enabled = effective.isNotEmpty() && !restoring
	val content: @Composable () -> Unit = {
		if (replaces) {
			BackupBanner(
				text = stringResource(Res.string.info_backup_replaces_account),
				tone = BackupBannerTone.Error,
				icon = Icons.Outlined.Warning
			)
		}
		if (failureText != null) {
			BackupBanner(
				text = failureText,
				tone = BackupBannerTone.Error,
				icon = Icons.Outlined.Error,
				title = failureTitle
			)
		}
		SettingsGroup(title = { Text(stringResource(Res.string.title_backup_restore_to_device)) }) {
			available.forEachIndexed { index, part ->
				val on = part in effective
				SegmentedListItem(
					onClick = {
						checked = if (part.name in checked) checked - part.name else checked + part.name
					},
					enabled = part !in libraryParts || libraryAllowed,
					shapes = SegmentedListItemDefaults.segmentedShapes(
						index = index,
						count = available.size
					),
					leadingContent = { Icon(part.icon, null) },
					trailingContent = { Checkbox(checked = on, onCheckedChange = null) },
					supportingContent = { Text(reviewSubtitle(snapshot, part, libraryAllowed)) }
				) { Text(part.title()) }
			}
		}
		SettingsGroup(title = { Text(stringResource(Res.string.title_backup_this_device)) }) {
			// this device's name is never part of a backup; the row only renames it
			SegmentedListItem(
				onClick = { renaming = true },
				shapes = SegmentedListItemDefaults.segmentedShapes(index = 0, count = 1),
				leadingContent = { Icon(Icons.Outlined.Smartphone, null) },
				trailingContent = { Icon(Icons.Outlined.ChevronForward, null) },
				supportingContent = { Text(deviceName) }
			) { Text(stringResource(Res.string.option_device_name)) }
		}
		Text(
			stringResource(Res.string.info_backup_review_unchecked),
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			modifier = Modifier.padding(horizontal = 12.dp)
		)
	}

	if (inSetup) {
		WizardScaffold(
			title = stringResource(Res.string.title_backup_review),
			icon = Icons.Outlined.FactCheck,
			description = stringResource(Res.string.info_backup_review),
			actions = {
				TextButton(onClick = dropUnlessResumed { leave() }, enabled = !restoring) {
					Text(stringResource(Res.string.action_back))
				}
				Spacer(Modifier.weight(1f))
				WizardButton(text = label, onClick = restore, enabled = enabled)
			}
		) { content() }
	} else {
		SettingsScaffold(stringResource(Res.string.title_backup_review)) {
			content()
			Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
				TextButton(onClick = dropUnlessResumed { leave() }, enabled = !restoring) {
					Text(stringResource(Res.string.action_cancel))
				}
				Button(
					onClick = restore,
					enabled = enabled,
					colors = if (replaces) ButtonDefaults.buttonColors(
						containerColor = MaterialTheme.colorScheme.error,
						contentColor = MaterialTheme.colorScheme.onError
					) else ButtonDefaults.buttonColors()
				) {
					Text(if (restoring) stringResource(Res.string.label_backup_working) else label)
				}
			}
		}
	}

	if (renaming) {
		DeviceNameDialog(onDismiss = { renaming = false }, onSaved = { deviceName = it })
	}

	if (networkDenied) {
		val isWeb = LocalPlatformContext.current.platformType == PlatformType.Web
		FormDialog(
			onDismissRequest = { networkDenied = false },
			icon = { Icon(Icons.Outlined.Error, null) },
			title = { Text(stringResource(Res.string.notice_local_network_denied)) },
			content = {
				Text(
					stringResource(
						if (isWeb) Res.string.subtitle_local_network_denied_web
						else Res.string.subtitle_local_network_denied
					)
				)
			},
			buttons = {
				if (!isWeb) DialogButton(
					onClick = {
						networkDenied = false
						permissionManager.openPermissionsSettings()
					}
				) { Text(stringResource(Res.string.action_open_settings)) }
			}
		)
	}
}

/** What a row on Review says about what the backup holds of [part]. */
@Composable
private fun reviewSubtitle(snapshot: BackupSnapshot, part: BackupPart, libraryAllowed: Boolean) =
	when {
		part in libraryParts && !libraryAllowed -> stringResource(Res.string.subtitle_backup_review_needs_server)
		part == BackupPart.SERVER -> {
			val url = snapshot.origin?.url ?: snapshot.server?.url.orEmpty()
			val username = snapshot.origin?.username ?: snapshot.server?.username.orEmpty()
			val headers = snapshot.server?.headers?.isNotBlank() == true
			stringResource(
				if (headers) Res.string.subtitle_backup_review_server_headers
				else Res.string.subtitle_backup_review_server,
				username,
				instanceHost(url)
			)
		}
		part == BackupPart.INTEGRATIONS -> {
			val group = snapshot.integrations
			val count = listOf("audioMuseUrl", "lidarrUrl", "koitoUrl", "listenBrainzUsername", "lastFmUsername")
				.count { (group?.get(it) as? JsonPrimitive)?.content?.isNotBlank() == true }
			if (count == 0) part.subtitle()
			else pluralStringResource(Res.plurals.count_backup_integrations, count, count)
		}
		else -> part.subtitle()
	}

/** The code as the QR page shows it: letters and digits, uppercase, [BackupQr.codeLength] at most. */
private val BackupCodeInput = InputTransformation {
	val typed = asCharSequence().toString()
	val clean = typed.filter { it.isLetterOrDigit() }.uppercase().take(BackupQr.codeLength)
	if (clean != typed) replace(0, length, clean)
}

/** The dash between the code's halves, drawn only: it isn't part of what's typed. */
private val BackupCodeDash = OutputTransformation {
	if (length > BackupQr.codeLength / 2) insert(BackupQr.codeLength / 2, "-")
}
