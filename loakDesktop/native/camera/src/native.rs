//! The system camera API through nokhwa: AVFoundation, Media Foundation or V4L2.

use nokhwa::utils::{
	ApiBackend, CameraFormat, CameraIndex, FrameFormat, RequestedFormat, RequestedFormatType,
};
use nokhwa::{Camera, native_api_backend, query};

use crate::{FAILED, Layout, NO_CAMERA, Shared};

/// The formats converted here; MJPEG would need a JPEG decoder, and every webcam also offers
/// one of these at the small sizes asked for.
const RAW: &[FrameFormat] = &[FrameFormat::YUYV, FrameFormat::NV12, FrameFormat::GRAY, FrameFormat::RAWRGB, FrameFormat::RAWBGR];

/// The size asked for: plenty to read a QR held up to the camera, cheap to convert and copy.
const WANTED: (i64, i64) = (640, 480);

fn cameras() -> Vec<nokhwa::utils::CameraInfo> {
	native_api_backend().and_then(|api: ApiBackend| query(api).ok()).unwrap_or_default()
}

pub fn present() -> bool {
	!cameras().is_empty()
}

/// The raw format closest to [WANTED], at the frame rate closest to 30 fps.
fn pick(formats: &[CameraFormat]) -> Option<CameraFormat> {
	formats.iter().filter(|f| RAW.contains(&f.format())).copied().min_by_key(|f| {
		let size = (f.width() as i64 - WANTED.0).abs() + (f.height() as i64 - WANTED.1).abs();
		(size, (f.frame_rate() as i64 - 30).abs())
	})
}

fn layout(format: FrameFormat) -> Layout {
	match format {
		FrameFormat::NV12 => Layout::Nv12,
		FrameFormat::GRAY => Layout::Gray,
		FrameFormat::RAWRGB => Layout::Rgb,
		FrameFormat::RAWBGR => Layout::Bgr,
		_ => Layout::Yuyv,
	}
}

/// Bytes per row of a frame of [len] bytes: some APIs pad rows (macOS aligns them).
fn stride(layout: Layout, len: usize, width: u32, height: u32) -> usize {
	let rows = match layout {
		Layout::Nv12 | Layout::I420 => height as usize + (height as usize).div_ceil(2),
		_ => height as usize,
	};
	(len / rows.max(1)).max(layout.packed_stride(width as usize))
}

#[cfg(target_os = "macos")]
fn authorize() -> Result<(), i32> {
	if nokhwa::nokhwa_check() {
		return Ok(());
	}
	let (sender, answer) = std::sync::mpsc::channel();
	nokhwa::nokhwa_initialize(move |granted| {
		let _ = sender.send(granted);
	});
	match answer.recv() {
		Ok(true) => Ok(()),
		_ => Err(crate::DENIED),
	}
}

pub fn capture(shared: &Shared) -> Result<(), i32> {
	#[cfg(target_os = "macos")]
	authorize()?;
	let info = cameras().into_iter().next().ok_or(NO_CAMERA)?;
	let index: CameraIndex = info.index().clone();
	// opening already sets a format: start from the one wanted, as macOS refuses most others
	// (only a frame rate range's top is accepted there), and settle for any raw one elsewhere
	let wanted = CameraFormat::new_from(WANTED.0 as u32, WANTED.1 as u32, FrameFormat::YUYV, 30);
	let mut camera = Camera::new(index.clone(), RequestedFormat::with_formats(RequestedFormatType::Closest(wanted), RAW))
		.or_else(|_| Camera::new(index, RequestedFormat::with_formats(RequestedFormatType::None, RAW)))
		.map_err(|_| FAILED)?;
	// macOS lists no formats: the one it opened with stays
	if let Some(best) = pick(&camera.compatible_camera_formats().unwrap_or_default()) {
		if best != camera.camera_format() {
			camera
				.set_camera_requset(RequestedFormat::with_formats(RequestedFormatType::Exact(best), RAW))
				.map_err(|_| FAILED)?;
		}
	}
	camera.open_stream().map_err(|_| FAILED)?;
	while !shared.stopped() {
		let frame = camera.frame().map_err(|_| FAILED)?;
		let (width, height) = (frame.resolution().width(), frame.resolution().height());
		let layout = layout(frame.source_frame_format());
		let data = frame.buffer();
		shared.publish(layout, data, width, height, stride(layout, data.len(), width, height));
	}
	let _ = camera.stop_stream();
	Ok(())
}

#[cfg(test)]
mod tests {
	use super::*;

	#[test]
	fn picks_the_raw_format_nearest_640x480_at_30_fps() {
		let formats = [
			CameraFormat::new_from(640, 480, FrameFormat::MJPEG, 30),
			CameraFormat::new_from(1280, 720, FrameFormat::YUYV, 30),
			CameraFormat::new_from(640, 480, FrameFormat::YUYV, 5),
			CameraFormat::new_from(640, 480, FrameFormat::YUYV, 25),
			CameraFormat::new_from(320, 240, FrameFormat::NV12, 30),
		];
		assert_eq!(pick(&formats), Some(formats[3]));
		assert_eq!(pick(&formats[..1]), None);
	}

	#[test]
	fn stride_takes_row_padding_from_the_frame_length() {
		assert_eq!(stride(Layout::Yuyv, 1344 * 2, 640, 2), 1344);
		assert_eq!(stride(Layout::Nv12, 704 * 3, 640, 2), 704);
		assert_eq!(stride(Layout::Yuyv, 10, 640, 2), 1280);
	}
}
