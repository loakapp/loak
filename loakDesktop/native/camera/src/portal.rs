//! The XDG camera portal: access is asked for over D-Bus, frames come from the PipeWire
//! remote the portal opens, where only the camera nodes are visible.

use std::cell::Cell;
use std::os::fd::OwnedFd;
use std::rc::Rc;
use std::sync::Arc;
use std::time::{Duration, Instant};

use ashpd::desktop::camera::Camera;
use ashpd::desktop::ResponseError;
use pipewire as pw;
use pw::properties::properties;
use pw::spa;
use spa::param::format::{FormatProperties, MediaSubtype, MediaType};
use spa::param::video::{VideoFormat, VideoInfoRaw};
use spa::pod::Pod;

use crate::{DENIED, FAILED, Layout, NO_CAMERA, Shared};

/// How long to wait for the first frame before giving up on a camera that never starts.
const FIRST_FRAME_TIMEOUT: Duration = Duration::from_secs(15);

/// Inside a sandbox the portal is the only way to a camera; outside one, V4L2 is the fallback.
fn sandboxed() -> bool {
	std::path::Path::new("/.flatpak-info").exists()
}

/// Whether the portal sees a camera; None when there is no camera portal to ask (and so
/// V4L2 should be), which inside a sandbox means no camera.
pub fn present() -> Option<bool> {
	match async_io::block_on(async { Camera::new().await?.is_present().await }) {
		Ok(present) => Some(present),
		Err(_) if sandboxed() => Some(false),
		Err(_) => None,
	}
}

/// Captures through the portal, or None when there's no camera portal and V4L2 should be used.
pub fn capture(shared: &Arc<Shared>) -> Option<Result<(), i32>> {
	let remote = async_io::block_on(async {
		let camera = Camera::new().await?;
		if !camera.is_present().await? {
			return Ok(None);
		}
		camera.request_access(Default::default()).await?.response()?;
		camera.open_pipe_wire_remote(Default::default()).await.map(Some)
	});
	match remote {
		Ok(Some(fd)) => Some(stream(shared, fd)),
		Ok(None) => Some(Err(NO_CAMERA)),
		Err(ashpd::Error::Response(ResponseError::Cancelled)) => Some(Err(DENIED)),
		Err(ashpd::Error::Response(_)) | Err(ashpd::Error::Portal(_)) => Some(Err(DENIED)),
		Err(_) if sandboxed() => Some(Err(FAILED)),
		Err(_) => None,
	}
}

fn layout(format: VideoFormat) -> Option<Layout> {
	Some(match format {
		VideoFormat::YUY2 => Layout::Yuyv,
		VideoFormat::NV12 => Layout::Nv12,
		VideoFormat::I420 => Layout::I420,
		VideoFormat::GRAY8 => Layout::Gray,
		VideoFormat::RGB => Layout::Rgb,
		VideoFormat::BGR => Layout::Bgr,
		VideoFormat::RGBx | VideoFormat::RGBA => Layout::Rgbx,
		VideoFormat::BGRx | VideoFormat::BGRA => Layout::Bgrx,
		_ => return None,
	})
}

/// The formats offered to the camera: raw only, near 640×480 (see native.rs).
fn format_param() -> Vec<u8> {
	let object = spa::pod::object!(
		spa::utils::SpaTypes::ObjectParamFormat,
		spa::param::ParamType::EnumFormat,
		spa::pod::property!(FormatProperties::MediaType, Id, MediaType::Video),
		spa::pod::property!(FormatProperties::MediaSubtype, Id, MediaSubtype::Raw),
		spa::pod::property!(
			FormatProperties::VideoFormat,
			Choice,
			Enum,
			Id,
			VideoFormat::YUY2,
			VideoFormat::YUY2,
			VideoFormat::NV12,
			VideoFormat::I420,
			VideoFormat::GRAY8,
			VideoFormat::RGB,
			VideoFormat::BGR,
			VideoFormat::RGBx,
			VideoFormat::BGRx,
			VideoFormat::RGBA,
			VideoFormat::BGRA
		),
		spa::pod::property!(
			FormatProperties::VideoSize,
			Choice,
			Range,
			Rectangle,
			spa::utils::Rectangle { width: 640, height: 480 },
			spa::utils::Rectangle { width: 1, height: 1 },
			spa::utils::Rectangle { width: 4096, height: 4096 }
		),
		spa::pod::property!(
			FormatProperties::VideoFramerate,
			Choice,
			Range,
			Fraction,
			spa::utils::Fraction { num: 30, denom: 1 },
			spa::utils::Fraction { num: 0, denom: 1 },
			spa::utils::Fraction { num: 1000, denom: 1 }
		),
	);
	spa::pod::serialize::PodSerializer::serialize(std::io::Cursor::new(Vec::new()), &spa::pod::Value::Object(object))
		.expect("a fixed pod serializes")
		.0
		.into_inner()
}

/// The buffer types this stream maps (MAP_BUFFERS): plain memory, memfd and DMA-BUF.
fn buffers_param() -> Vec<u8> {
	let types = (1 << spa::sys::SPA_DATA_MemPtr) | (1 << spa::sys::SPA_DATA_MemFd) | (1 << spa::sys::SPA_DATA_DmaBuf);
	let object = spa::pod::Object {
		type_: spa::utils::SpaTypes::ObjectParamBuffers.as_raw(),
		id: spa::param::ParamType::Buffers.as_raw(),
		properties: vec![spa::pod::Property {
			key: spa::sys::SPA_PARAM_BUFFERS_dataType,
			flags: spa::pod::PropertyFlags::empty(),
			value: spa::pod::Value::Choice(spa::pod::ChoiceValue::Int(spa::utils::Choice(
				spa::utils::ChoiceFlags::empty(),
				spa::utils::ChoiceEnum::Flags { default: types as i32, flags: vec![types as i32] },
			))),
		}],
	};
	spa::pod::serialize::PodSerializer::serialize(std::io::Cursor::new(Vec::new()), &spa::pod::Value::Object(object))
		.expect("a fixed pod serializes")
		.0
		.into_inner()
}

/// The negotiated format, or None until it's one [layout] converts.
#[derive(Clone, Copy, Default)]
struct Negotiated {
	format: Option<(Layout, u32, u32)>,
}

fn stream(shared: &Arc<Shared>, remote: OwnedFd) -> Result<(), i32> {
	pw::init();
	let mainloop = pw::main_loop::MainLoopRc::new(None).map_err(|_| FAILED)?;
	let context = pw::context::ContextRc::new(&mainloop, None).map_err(|_| FAILED)?;
	let core = context.connect_fd_rc(remote, None).map_err(|_| FAILED)?;
	let stream = pw::stream::StreamBox::new(
		&core,
		"loak-camera",
		properties! {
			*pw::keys::MEDIA_TYPE => "Video",
			*pw::keys::MEDIA_CATEGORY => "Capture",
			*pw::keys::MEDIA_ROLE => "Camera",
		},
	)
	.map_err(|_| FAILED)?;

	// the outcome, set by the callbacks below; the main loop quits once there is one
	let outcome = Rc::new(Cell::new(None::<Result<(), i32>>));
	let got_frame = Rc::new(Cell::new(false));

	let _listener = stream
		.add_local_listener_with_user_data(Negotiated::default())
		.state_changed({
			let (outcome, mainloop) = (outcome.clone(), mainloop.clone());
			move |_, _, _, new| {
				if let pw::stream::StreamState::Error(_) = new {
					outcome.set(Some(Err(FAILED)));
					mainloop.quit();
				}
			}
		})
		.param_changed(|stream, negotiated, id, param| {
			let Some(param) = param else { return };
			if id != spa::param::ParamType::Format.as_raw() {
				return;
			}
			let mut info = VideoInfoRaw::default();
			if info.parse(param).is_err() {
				return;
			}
			negotiated.format = layout(info.format()).map(|l| (l, info.size().width, info.size().height));
			// say which buffers we can map: a V4L2 camera hands out DMA-BUFs, which a stream
			// that doesn't list them refuses, and the link then fails to allocate (EINVAL)
			let buffers = buffers_param();
			if let Some(pod) = Pod::from_bytes(&buffers) {
				let _ = stream.update_params(&mut [pod]);
			}
		})
		.process({
			let (shared, got_frame) = (shared.clone(), got_frame.clone());
			move |stream, negotiated| {
				let Some((layout, width, height)) = negotiated.format else { return };
				let Some(mut buffer) = stream.dequeue_buffer() else { return };
				let Some(data) = buffer.datas_mut().first_mut() else { return };
				let (offset, size, stride, corrupted) = {
					let chunk = data.chunk();
					let corrupted = chunk.flags().contains(spa::buffer::ChunkFlags::CORRUPTED);
					(chunk.offset() as usize, chunk.size() as usize, chunk.stride(), corrupted)
				};
				// the camera is alive either way, even through a run of bad frames
				got_frame.set(true);
				// a frame the driver says is damaged (V4L2's error flag: USB packets lost, so
				// it's short and its rows shifted) would show torn; the next one comes 33 ms on
				if corrupted {
					return;
				}
				let Some(bytes) = data.data() else { return };
				let Some(frame) = bytes.get(offset..offset + size) else { return };
				let stride = if stride > 0 { stride as usize } else { layout.packed_stride(width as usize) };
				shared.publish(layout, frame, width, height, stride);
			}
		})
		.register()
		.map_err(|_| FAILED)?;

	let param = format_param();
	let mut params = [Pod::from_bytes(&param).ok_or(FAILED)?];
	stream
		.connect(
			spa::utils::Direction::Input,
			None,
			pw::stream::StreamFlags::AUTOCONNECT | pw::stream::StreamFlags::MAP_BUFFERS,
			&mut params,
		)
		.map_err(|_| FAILED)?;

	// polls for the app closing the camera, and for a camera that never sends a frame
	let started = Instant::now();
	let timer = mainloop.loop_().add_timer({
		let (outcome, mainloop, got_frame, shared) = (outcome.clone(), mainloop.clone(), got_frame.clone(), shared.clone());
		move |_| {
			if shared.stopped() {
				outcome.set(Some(Ok(())));
				mainloop.quit();
			} else if !got_frame.get() && started.elapsed() > FIRST_FRAME_TIMEOUT {
				outcome.set(Some(Err(FAILED)));
				mainloop.quit();
			}
		}
	});
	timer.update_timer(Some(Duration::from_millis(100)), Some(Duration::from_millis(100))).into_result().map_err(|_| FAILED)?;

	mainloop.run();
	let _ = stream.disconnect();
	outcome.take().unwrap_or(Ok(()))
}
