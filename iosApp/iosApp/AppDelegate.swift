//
//  AppDelegate.swift
//  iosApp
//
//  Created by paige (original Navic author) on 2026.01.01.
//

import BackgroundTasks
import ComposeApp
import SwiftUI

// One identifier for every channel: iOS keys it to the Info.plist's
// BGTaskSchedulerPermittedIdentifiers, not to the bundle id.
private let librarySyncTaskId = "eu.depau.loak.library-sync"

/// (Re)submits the daily library-sync request. Safe to call repeatedly: a fresh submission
/// replaces the pending one, so nothing stacks up.
private func scheduleLibrarySync() {
	let request = BGProcessingTaskRequest(identifier: librarySyncTaskId)
	request.requiresExternalPower = true
	request.requiresNetworkConnectivity = true
	// ~24 h out, so each run schedules the next day's
	request.earliestBeginDate = Date(timeIntervalSinceNow: 24 * 60 * 60)
	do {
		try BGTaskScheduler.shared.submit(request)
	} catch {
		// Not fatal: the app pulls daily in the foreground too, and launch submits again
		print("library-sync submission failed: \(error)")
	}
}

struct ComposeView: UIViewControllerRepresentable {
	func makeUIViewController(context: Context) -> some UIViewController {
		MainViewControllerKt.MainViewController()
	}
	func updateUIViewController(
		_ uiViewController: UIViewControllerType,
		context: Context
	) { }
}

@main
struct ComposeApp: App {
	init() {
		KoinInitKt.doInitKoin()
		SentrySetupKt.initializeSentry()
		// BGTaskScheduler requires registration to complete before launch finishes
		BGTaskScheduler.shared.register(
			forTaskWithIdentifier: librarySyncTaskId, using: nil
		) { task in
			scheduleLibrarySync()
			// The completion may race the expiration handler; finish the task only once
			var finished = false
			func finish(_ success: Bool) {
				guard !finished else { return }
				finished = true
				task.setTaskCompleted(success: success)
			}
			var cancelSync: (() -> Void)?
			task.expirationHandler = {
				cancelSync?()
				finish(false)
			}
			// a Kotlin (Boolean) -> Unit reaches Swift taking a KotlinBoolean
			cancelSync = BackgroundLibrarySyncKt.runBackgroundLibrarySync { success in
				finish(success.boolValue)
			}
		}
		scheduleLibrarySync()
	}

	var body: some Scene {
		WindowGroup {
			ComposeView().ignoresSafeArea()
				// loak://restore: a backup QR code the Camera app read
				.onOpenURL { url in MainViewControllerKt.openBackupLink(link: url.absoluteString) }
		}
	}
}
