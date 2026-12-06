//! Camera pixel formats to the RGBA the app draws and decodes.

/// How a frame's bytes are laid out. Strides are bytes per row of the (first) plane.
#[derive(Clone, Copy, Debug, PartialEq)]
pub enum Layout {
	/// Packed 4:2:2, Y0 U Y1 V.
	Yuyv,
	/// A Y plane, then interleaved U V at half resolution.
	Nv12,
	/// A Y plane, then U and V planes at half resolution.
	I420,
	Gray,
	Rgb,
	Bgr,
	/// 4 bytes a pixel, the 4th ignored.
	Rgbx,
	Bgrx,
}

impl Layout {
	/// The stride of a frame with tightly packed rows.
	pub fn packed_stride(self, width: usize) -> usize {
		match self {
			Layout::Yuyv => width * 2,
			Layout::Nv12 | Layout::I420 | Layout::Gray => width,
			Layout::Rgb | Layout::Bgr => width * 3,
			Layout::Rgbx | Layout::Bgrx => width * 4,
		}
	}

	/// The bytes a frame of this size and stride takes.
	fn size(self, stride: usize, height: usize) -> usize {
		match self {
			Layout::Nv12 | Layout::I420 => stride * height + stride * height.div_ceil(2),
			_ => stride * height,
		}
	}
}

/// BT.601 limited range, the one webcams send.
fn yuv(y: u8, u: u8, v: u8) -> [u8; 4] {
	let c = (y as i32 - 16).max(0) * 298;
	let d = u as i32 - 128;
	let e = v as i32 - 128;
	let clamp = |x: i32| ((x + 128) >> 8).clamp(0, 255) as u8;
	[clamp(c + 409 * e), clamp(c - 100 * d - 208 * e), clamp(c + 516 * d), 255]
}

/// Converts [src] into [out] (resized to width × height × 4), or returns false when [src]
/// is too short for the size given: a torn or truncated frame, dropped.
pub fn to_rgba(layout: Layout, src: &[u8], width: usize, height: usize, stride: usize, out: &mut Vec<u8>) -> bool {
	if width == 0 || height == 0 || stride < layout.packed_stride(width) || src.len() < layout.size(stride, height) {
		return false;
	}
	out.resize(width * height * 4, 0);
	let chroma = stride * height;
	for (row, line) in out.chunks_exact_mut(width * 4).enumerate() {
		let s = &src[row * stride..];
		for (x, px) in line.chunks_exact_mut(4).enumerate() {
			let rgba = match layout {
				Layout::Yuyv => {
					let pair = &s[(x / 2) * 4..];
					yuv(pair[(x % 2) * 2], pair[1], pair[3])
				}
				Layout::Nv12 => {
					let uv = chroma + (row / 2) * stride + (x / 2) * 2;
					yuv(s[x], src[uv], src[uv + 1])
				}
				Layout::I420 => {
					let half = stride / 2;
					let at = (row / 2) * half + x / 2;
					let v_plane = chroma + half * height.div_ceil(2);
					yuv(s[x], src[chroma + at], src[v_plane + at])
				}
				Layout::Gray => [s[x], s[x], s[x], 255],
				Layout::Rgb => [s[x * 3], s[x * 3 + 1], s[x * 3 + 2], 255],
				Layout::Bgr => [s[x * 3 + 2], s[x * 3 + 1], s[x * 3], 255],
				Layout::Rgbx => [s[x * 4], s[x * 4 + 1], s[x * 4 + 2], 255],
				Layout::Bgrx => [s[x * 4 + 2], s[x * 4 + 1], s[x * 4], 255],
			};
			px.copy_from_slice(&rgba);
		}
	}
	true
}

#[cfg(test)]
mod tests {
	use super::*;

	const WHITE: [u8; 4] = [255, 255, 255, 255];
	const BLACK: [u8; 4] = [0, 0, 0, 255];

	fn pixels(out: &[u8]) -> Vec<[u8; 4]> {
		out.chunks_exact(4).map(|p| p.try_into().unwrap()).collect()
	}

	#[test]
	fn yuyv_keeps_each_pixels_own_luma() {
		// one row: white then black, sharing neutral chroma
		let mut out = Vec::new();
		assert!(to_rgba(Layout::Yuyv, &[235, 128, 16, 128], 2, 1, 4, &mut out));
		assert_eq!(pixels(&out), [WHITE, BLACK]);
	}

	#[test]
	fn yuv_colours_come_out_right() {
		// BT.601 limited-range red, green and blue
		assert_eq!(yuv(81, 90, 240), [255, 0, 0, 255]);
		assert_eq!(yuv(145, 54, 34), [0, 255, 1, 255]);
		assert_eq!(yuv(41, 240, 110), [0, 0, 255, 255]);
	}

	#[test]
	fn nv12_reads_chroma_from_the_half_size_plane_past_the_stride() {
		// 2×2 frame with 4-byte rows (2 bytes of padding): Y plane then one U V pair
		let src = [235, 16, 0, 0, 16, 235, 0, 0, 128, 128, 0, 0];
		let mut out = Vec::new();
		assert!(to_rgba(Layout::Nv12, &src, 2, 2, 4, &mut out));
		assert_eq!(pixels(&out), [WHITE, BLACK, BLACK, WHITE]);
	}

	#[test]
	fn i420_reads_separate_chroma_planes() {
		let src = [235, 16, 16, 235, 128, 128];
		let mut out = Vec::new();
		assert!(to_rgba(Layout::I420, &src, 2, 2, 2, &mut out));
		assert_eq!(pixels(&out), [WHITE, BLACK, BLACK, WHITE]);
	}

	#[test]
	fn bgrx_swaps_to_rgba_and_skips_row_padding() {
		let src = [1, 2, 3, 0, 9, 9, 9, 9, 4, 5, 6, 0, 9, 9, 9, 9];
		let mut out = Vec::new();
		assert!(to_rgba(Layout::Bgrx, &src, 1, 2, 8, &mut out));
		assert_eq!(pixels(&out), [[3, 2, 1, 255], [6, 5, 4, 255]]);
	}

	#[test]
	fn short_frames_are_dropped() {
		let mut out = Vec::new();
		assert!(!to_rgba(Layout::Yuyv, &[235, 128, 16], 2, 1, 4, &mut out));
		assert!(!to_rgba(Layout::Nv12, &[0; 5], 2, 2, 2, &mut out));
		assert!(!to_rgba(Layout::Rgb, &[0; 6], 2, 1, 5, &mut out));
	}
}
