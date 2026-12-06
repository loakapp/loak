//! The desktop camera Lo'ak scans backup QR codes with: a C interface (called through JNA)
//! over a capture thread that keeps only the latest frame, as RGBA.
//!
//! Linux asks the camera portal first (what a Flatpak can use, and the only route to
//! cameras that PipeWire alone drives) and falls back to V4L2 outside a sandbox; macOS and
//! Windows use the system camera API, through nokhwa.

use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};

mod convert;
mod native;
#[cfg(target_os = "linux")]
mod portal;

pub use convert::{Layout, to_rgba};

/// No new frame since the last call; the camera may still be starting (or asking).
const WAITING: i32 = 0;
/// A new frame was copied out.
const FRAME: i32 = 1;
/// A new frame doesn't fit the buffer given: its size is written, call again with more room.
const RESIZE: i32 = 2;
/// The user (or a system setting) refused the camera.
pub const DENIED: i32 = -1;
/// There is no camera.
pub const NO_CAMERA: i32 = -2;
/// The camera couldn't be opened or stopped sending.
pub const FAILED: i32 = -3;

/// What the capture thread and the app share.
pub struct Shared {
	stop: AtomicBool,
	state: Mutex<State>,
}

#[derive(Default)]
struct State {
	frame: Vec<u8>,
	width: u32,
	height: u32,
	fresh: bool,
	error: i32,
}

impl Shared {
	pub fn stopped(&self) -> bool {
		self.stop.load(Ordering::Relaxed)
	}

	/// Converts a captured frame into the latest one; frames too short for their size are dropped.
	pub fn publish(&self, layout: Layout, src: &[u8], width: u32, height: u32, stride: usize) {
		let mut state = self.state.lock().unwrap();
		if to_rgba(layout, src, width as usize, height as usize, stride, &mut state.frame) {
			state.width = width;
			state.height = height;
			state.fresh = true;
		}
	}

	fn fail(&self, error: i32) {
		self.state.lock().unwrap().error = error;
	}
}

/// Whether this machine has a camera at all (no permission asked).
#[unsafe(no_mangle)]
pub extern "C" fn loak_camera_present() -> bool {
	#[cfg(target_os = "linux")]
	if let Some(present) = portal::present() {
		return present;
	}
	native::present()
}

/// Starts the camera, asking for permission where the system does. Never null: the outcome
/// comes from [loak_camera_frame]. Release it with [loak_camera_close].
#[unsafe(no_mangle)]
pub extern "C" fn loak_camera_open() -> *const Shared {
	let shared = Arc::new(Shared { stop: AtomicBool::new(false), state: Mutex::default() });
	let thread = shared.clone();
	std::thread::Builder::new()
		.name("loak-camera".into())
		.spawn(move || {
			if let Err(error) = capture(&thread) {
				thread.fail(error);
			}
		})
		.map_err(|_| shared.fail(FAILED))
		.ok();
	Arc::into_raw(shared)
}

fn capture(shared: &Arc<Shared>) -> Result<(), i32> {
	#[cfg(target_os = "linux")]
	if let Some(result) = portal::capture(shared) {
		return result;
	}
	native::capture(shared)
}

/// Copies the latest frame into [buffer] ([capacity] bytes, RGBA) if it is new: returns
/// [FRAME], [WAITING], [RESIZE] (the size needed written to [width] and [height]) or a
/// negative error, after which no more frames come.
///
/// # Safety
/// [camera] comes from [loak_camera_open] and isn't closed; [buffer] holds [capacity] bytes.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn loak_camera_frame(
	camera: *const Shared,
	buffer: *mut u8,
	capacity: usize,
	width: *mut u32,
	height: *mut u32,
) -> i32 {
	let mut state = unsafe { &*camera }.state.lock().unwrap();
	if state.error != 0 {
		return state.error;
	}
	if !state.fresh {
		return WAITING;
	}
	unsafe {
		*width = state.width;
		*height = state.height;
	}
	if state.frame.len() > capacity {
		return RESIZE;
	}
	unsafe { std::ptr::copy_nonoverlapping(state.frame.as_ptr(), buffer, state.frame.len()) };
	state.fresh = false;
	FRAME
}

/// Stops the camera. The capture thread ends on its own once a pending permission request
/// is answered, so this never blocks.
///
/// # Safety
/// [camera] comes from [loak_camera_open], and isn't used after.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn loak_camera_close(camera: *const Shared) {
	let shared = unsafe { Arc::from_raw(camera) };
	shared.stop.store(true, Ordering::Relaxed);
}
