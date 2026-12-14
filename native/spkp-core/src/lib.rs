//! Sponka's painting session: a document, ProCraft's GPU canvas and the glue the app needs
//! (strokes, layers, undo, fill, pick, pixels in and out). The calls follow how ProCraft's own
//! `crates/core` drives `procraft-engine` and `procraft-gpu`.

#[cfg(target_os = "android")]
mod android;

use procraft_engine::brush::Brush;
use procraft_engine::document::{BlendMode, Document, LayerId};
use procraft_engine::fill::{self, Flood};
use procraft_engine::geom::{Affine, Vec2};
use procraft_engine::input::{Pointer, Sample};
use procraft_engine::stroke::StrokeBuilder;
use procraft_gpu::{Canvas, Gpu, StrokeStyle, StrokeTool, Target, wgpu};

pub const PROCRAFT_VERSION: &str = "0.0.9-beta (00cab1f)";

/// How far a fill spreads into colours unlike the one tapped, 0..1.
const FILL_THRESHOLD: f32 = 0.12;
/// Colour around the canvas, sRGB 0..1.
const SURROUND: [f32; 3] = [0.16, 0.16, 0.17];

const BLENDS: [(&str, BlendMode); 7] = [
    ("normal", BlendMode::Normal),
    ("multiply", BlendMode::Multiply),
    ("screen", BlendMode::Screen),
    ("overlay", BlendMode::Overlay),
    ("darken", BlendMode::Darken),
    ("lighten", BlendMode::Lighten),
    ("add", BlendMode::Add),
];

pub fn blend_of(name: &str) -> BlendMode {
    BLENDS.iter().find(|(n, _)| *n == name).map_or(BlendMode::Normal, |(_, b)| *b)
}

pub fn blend_name(mode: BlendMode) -> &'static str {
    BLENDS.iter().find(|(_, b)| *b == mode).map_or("normal", |(n, _)| n)
}

#[derive(Clone, Copy)]
pub struct ToolSettings {
    pub erase: bool,
    pub color: [f32; 3],
    pub size: f32,
    pub opacity: f32,
}

pub struct Surface {
    pub surface: wgpu::Surface<'static>,
    pub config: Option<wgpu::SurfaceConfiguration>,
    pub size: (u32, u32),
}

pub struct Session {
    pub doc: Document,
    gpu: Option<Gpu>,
    canvas: Option<Canvas>,
    /// Layer pixels read before there was a GPU to put them on.
    pending: Vec<(LayerId, Vec<u8>)>,
    loaded: usize,
    pub surface: Option<Surface>,
    pub to_screen: Affine,
    pub tool: ToolSettings,
    stroke: Option<StrokeBuilder>,
    changes: u64,
}

impl Session {
    pub fn new(width: u32, height: u32) -> Session {
        let mut doc = Document::new(width, height);
        // The file's own background layer is what shows; erased pixels are clear.
        doc.background_visible = false;
        Session {
            doc,
            gpu: None,
            canvas: None,
            pending: Vec::new(),
            loaded: 0,
            surface: None,
            to_screen: Affine::IDENTITY,
            tool: ToolSettings { erase: false, color: [0.0; 3], size: 12.0, opacity: 1.0 },
            stroke: None,
            changes: 0,
        }
    }

    pub fn gpu(&self) -> Option<&Gpu> {
        self.gpu.as_ref()
    }

    /// Adds a layer on top from `png`, premultiplied RGBA8 the canvas's size; false when it is not.
    pub fn load_layer(&mut self, name: &str, visible: bool, opacity: f32, blend: &str, png: &[u8]) -> bool {
        let Some(px) = decode_png(png, self.doc.width(), self.doc.height()) else { return false };
        // The first one takes the place of the layer a new document starts with.
        let id = if self.loaded == 0 { self.doc.current() } else { self.doc.add_layer() };
        self.loaded += 1;
        self.doc.rename(id, name);
        self.doc.set_visible(id, visible);
        self.doc.set_opacity(id, opacity);
        self.doc.set_blend(id, blend_of(blend));
        match (&self.gpu, &mut self.canvas) {
            (Some(gpu), Some(canvas)) => canvas.upload_layer(gpu, id, &px).is_ok(),
            _ => {
                self.pending.push((id, px));
                true
            }
        }
    }

    /// Puts the document on `gpu`, with the layers read so far.
    pub fn attach(&mut self, gpu: Gpu) -> Result<(), String> {
        let mut canvas = Canvas::unfilled(&gpu, &self.doc).map_err(|e| e.to_string())?;
        for (id, px) in self.pending.drain(..) {
            canvas.upload_layer(&gpu, id, &px).map_err(|e| e.to_string())?;
        }
        canvas.fill_rest(&gpu, &self.doc);
        self.canvas = Some(canvas);
        self.gpu = Some(gpu);
        Ok(())
    }

    pub fn clear_history(&mut self) {
        if let Some(c) = &mut self.canvas {
            c.forget_history();
        }
    }

    pub fn changes(&self) -> u64 {
        self.changes
    }

    /// Draws a frame to the surface, if there is one; true while the canvas wants more frames.
    pub fn render(&mut self) -> bool {
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return false };
        let Some(s) = &mut self.surface else {
            canvas.render(gpu, &mut self.doc, None);
            return canvas.wants_frame();
        };
        if s.config.is_none() {
            s.config = configure(gpu, &s.surface, s.size);
        }
        let Some(config) = &s.config else { return false };
        let frame = match s.surface.get_current_texture() {
            wgpu::CurrentSurfaceTexture::Success(f) | wgpu::CurrentSurfaceTexture::Suboptimal(f) => f,
            wgpu::CurrentSurfaceTexture::Outdated | wgpu::CurrentSurfaceTexture::Lost => {
                s.config = None;
                return true;
            }
            _ => return true,
        };
        let view = frame.texture.create_view(&wgpu::TextureViewDescriptor::default());
        canvas.render(
            gpu,
            &mut self.doc,
            Some(Target {
                view: &view,
                format: config.format,
                size: (config.width, config.height),
                to_screen: self.to_screen,
                surround: SURROUND,
                grid: None,
                selection: None,
                backdrop: None,
                convert: None,
                lut: None,
                crisp_from: 1.0,
                look: None,
                traced: false,
            }),
        );
        gpu.queue.present(frame);
        canvas.wants_frame()
    }

    pub fn stroke_begin(&mut self, sample: Sample) {
        let Some(canvas) = &mut self.canvas else { return };
        let t = self.tool;
        let brush = Brush::round_pen();
        let tool = if t.erase { StrokeTool::Erase } else { StrokeTool::Paint };
        let style = StrokeStyle::for_brush(&brush, tool, t.color, t.opacity, false);
        canvas.begin_stroke(self.doc.current(), style);
        canvas.brush_across(t.size);
        self.stroke = Some(StrokeBuilder::new(brush, t.size, Pointer::Stylus));
        self.stroke_move(sample);
    }

    pub fn stroke_move(&mut self, sample: Sample) {
        let (Some(canvas), Some(builder)) = (&mut self.canvas, &mut self.stroke) else { return };
        let added = builder.add(&[sample]);
        if builder.take_turned() {
            canvas.replace_stamps(&builder.placed_stamps());
        } else {
            canvas.add_stamps(&added);
        }
    }

    pub fn stroke_end(&mut self) {
        let (Some(canvas), Some(mut builder)) = (&mut self.canvas, self.stroke.take()) else { return };
        canvas.name_next_step(if self.tool.erase { "Erase" } else { "Paint stroke" });
        match canvas.laid_count().and_then(|n| Some((n, builder.finish_changed(n)?))) {
            Some((n, (from, rest))) if from == n => canvas.end_with(&rest),
            _ => canvas.replace_stamps(&builder.finish()),
        }
        canvas.end_stroke();
        self.changes += 1;
    }

    pub fn undo(&mut self) -> bool {
        self.step(true)
    }

    pub fn redo(&mut self) -> bool {
        self.step(false)
    }

    fn step(&mut self, back: bool) -> bool {
        self.stroke_end();
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return false };
        if back && !canvas.can_undo() || !back && !canvas.can_redo() {
            return false;
        }
        if back { canvas.undo() } else { canvas.redo() }
        // The render applies the step, putting the document back as it was too.
        canvas.render(gpu, &mut self.doc, None);
        self.changes += 1;
        true
    }

    pub fn can_undo(&self) -> bool {
        self.canvas.as_ref().is_some_and(Canvas::can_undo)
    }

    pub fn can_redo(&self) -> bool {
        self.canvas.as_ref().is_some_and(Canvas::can_redo)
    }

    /// A layer change as one undo step, the way ProCraft's core records them.
    pub fn change_layers(&mut self, name: &str, f: impl FnOnce(&mut Document) -> bool) -> bool {
        self.stroke_end();
        let before = self.doc.clone();
        if !f(&mut self.doc) {
            return false;
        }
        if let Some(canvas) = &mut self.canvas {
            canvas.name_next_step(name);
            canvas.record_document(before);
        }
        self.changes += 1;
        true
    }

    pub fn move_layer(&mut self, id: LayerId, delta: i32) -> bool {
        let Some(at) = self.doc.layers().iter().position(|l| l.id == id) else { return false };
        let to = at as i64 + i64::from(delta);
        if to < 0 || to >= self.doc.layers().len() as i64 {
            return false;
        }
        self.change_layers("Move layer", |d| d.move_layer(id, to as usize))
    }

    /// Fills the area of the current layer joined to canvas point `(x, y)` with `color`.
    pub fn fill(&mut self, x: f32, y: f32, color: [f32; 3]) -> bool {
        self.stroke_end();
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return false };
        let (w, h) = (self.doc.width(), self.doc.height());
        if x < 0.0 || y < 0.0 || x >= w as f32 || y >= h as f32 {
            return false;
        }
        let id = self.doc.current();
        canvas.render(gpu, &mut self.doc, None);
        let Ok(mut px) = canvas.read_layer(gpu, id) else { return false };
        let Some(flood) = Flood::new(w, h, &px, (x as u32, y as u32)) else { return false };
        let mut mask = flood.mask(FILL_THRESHOLD);
        if flood.colour[3] == 0 {
            fill::under_edges(&mut mask, &px);
        }
        let alpha_lock = self.doc.layer(id).is_some_and(|l| l.alpha_lock);
        fill::pour(&mut px, &mask, flood.colour, color, alpha_lock);
        canvas.name_next_step("Fill");
        canvas.write_layer(id, px);
        self.changes += 1;
        true
    }

    /// The colour shown at canvas point `(x, y)`, straight RGBA; None off the canvas.
    pub fn pick(&mut self, x: f32, y: f32) -> Option<[u8; 4]> {
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return None };
        if x < 0.0 || y < 0.0 || x >= self.doc.width() as f32 || y >= self.doc.height() as f32 {
            return None;
        }
        canvas.render_finished(gpu, &mut self.doc);
        let [r, g, b, a] = canvas.read_composite_pixel(gpu, x as u32, y as u32)?;
        Some([unpremultiply(r, a), unpremultiply(g, a), unpremultiply(b, a), a])
    }

    /// The layer's pixels as a PNG of premultiplied RGBA8, as ProCraft keeps them.
    pub fn export_layer(&mut self, id: LayerId) -> Option<Vec<u8>> {
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else {
            return self.pending.iter().find(|(i, _)| *i == id).and_then(|(_, px)| encode_png(px, self.doc.width(), self.doc.height()));
        };
        canvas.render_finished(gpu, &mut self.doc);
        let px = canvas.read_layer(gpu, id).ok()?;
        encode_png(&px, self.doc.width(), self.doc.height())
    }

    /// The whole picture at most `max_side` pixels across, as a PNG of straight RGBA8.
    pub fn thumbnail(&mut self, max_side: u32) -> Option<Vec<u8>> {
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return None };
        canvas.render_finished(gpu, &mut self.doc);
        let mut t = canvas.composite_thumbnail(gpu, &mut self.doc, max_side).ok()?;
        for p in t.rgba.chunks_exact_mut(4) {
            let a = p[3];
            for c in &mut p[..3] {
                *c = unpremultiply(*c, a);
            }
        }
        encode_png(&t.rgba, t.width, t.height)
    }
}

/// `screen = canvas * zoom + pan`.
pub fn view_affine(pan_x: f32, pan_y: f32, zoom: f32) -> Affine {
    Affine::scale(zoom).then(Affine::translate(Vec2::new(pan_x, pan_y)))
}

pub fn argb_to_rgb(argb: i32) -> [f32; 3] {
    let c = argb as u32;
    [((c >> 16) & 255) as f32 / 255.0, ((c >> 8) & 255) as f32 / 255.0, (c & 255) as f32 / 255.0]
}

fn unpremultiply(c: u8, a: u8) -> u8 {
    if a == 0 { 0 } else { ((u32::from(c) * 255 + u32::from(a) / 2) / u32::from(a)).min(255) as u8 }
}

/// Configures `surface` the way ProCraft's core does: an 8-bit, non-sRGB format, mailbox if offered.
pub fn configure(gpu: &Gpu, surface: &wgpu::Surface<'_>, size: (u32, u32)) -> Option<wgpu::SurfaceConfiguration> {
    let caps = surface.get_capabilities(&gpu.adapter);
    let format = [wgpu::TextureFormat::Bgra8Unorm, wgpu::TextureFormat::Rgba8Unorm]
        .into_iter()
        .find(|f| caps.formats.contains(f))
        .or_else(|| caps.formats.iter().copied().find(|f| !f.is_srgb()))?;
    let present_mode = if caps.present_modes.contains(&wgpu::PresentMode::Mailbox) {
        wgpu::PresentMode::Mailbox
    } else {
        wgpu::PresentMode::Fifo
    };
    let alpha_mode = if caps.alpha_modes.contains(&wgpu::CompositeAlphaMode::Opaque) {
        wgpu::CompositeAlphaMode::Opaque
    } else {
        wgpu::CompositeAlphaMode::Auto
    };
    let config = wgpu::SurfaceConfiguration {
        usage: wgpu::TextureUsages::RENDER_ATTACHMENT,
        format,
        width: size.0.max(1),
        height: size.1.max(1),
        present_mode,
        desired_maximum_frame_latency: 1,
        alpha_mode,
        view_formats: Vec::new(),
        color_space: wgpu::SurfaceColorSpace::Auto,
    };
    surface.configure(&gpu.device, &config);
    Some(config)
}

fn decode_png(png: &[u8], width: u32, height: u32) -> Option<Vec<u8>> {
    let mut decoder = png::Decoder::new(std::io::Cursor::new(png));
    decoder.set_transformations(png::Transformations::EXPAND | png::Transformations::STRIP_16);
    let mut reader = decoder.read_info().ok()?;
    let mut buf = vec![0; reader.output_buffer_size()?];
    let info = reader.next_frame(&mut buf).ok()?;
    if info.width != width || info.height != height {
        return None;
    }
    buf.truncate(info.buffer_size());
    match info.color_type {
        png::ColorType::Rgba => Some(buf),
        png::ColorType::Rgb => Some(buf.chunks_exact(3).flat_map(|p| [p[0], p[1], p[2], 255]).collect()),
        png::ColorType::GrayscaleAlpha => Some(buf.chunks_exact(2).flat_map(|p| [p[0], p[0], p[0], p[1]]).collect()),
        png::ColorType::Grayscale => Some(buf.iter().flat_map(|&g| [g, g, g, 255]).collect()),
        png::ColorType::Indexed => None,
    }
}

fn encode_png(rgba: &[u8], width: u32, height: u32) -> Option<Vec<u8>> {
    let mut out = Vec::new();
    let mut enc = png::Encoder::new(&mut out, width, height);
    enc.set_color(png::ColorType::Rgba);
    enc.set_depth(png::BitDepth::Eight);
    enc.set_compression(png::Compression::Fast);
    enc.write_header().ok()?.write_image_data(rgba).ok()?;
    Some(out)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn session(w: u32, h: u32) -> Option<Session> {
        let gpu = Gpu::for_canvases().ok()?;
        let mut s = Session::new(w, h);
        let white = encode_png(&vec![255; (w * h * 4) as usize], w, h)?;
        let clear = encode_png(&vec![0; (w * h * 4) as usize], w, h)?;
        assert!(s.load_layer("Background", true, 1.0, "normal", &white));
        assert!(s.load_layer("Layer 1", true, 0.5, "multiply", &clear));
        s.attach(gpu).ok()?;
        s.clear_history();
        Some(s)
    }

    #[test]
    fn png_round_trip_keeps_pixels() {
        let px: Vec<u8> = (0..4 * 4 * 4).map(|i| (i * 7 % 256) as u8).collect();
        let png = encode_png(&px, 4, 4).unwrap_or_default();
        assert_eq!(decode_png(&png, 4, 4), Some(px));
        assert_eq!(decode_png(&png, 5, 4), None);
    }

    #[test]
    fn blend_names_round_trip() {
        for (name, mode) in BLENDS {
            assert_eq!(blend_of(name), mode);
            assert_eq!(blend_name(mode), name);
        }
        assert_eq!(blend_of("bogus"), BlendMode::Normal);
    }

    #[test]
    fn layers_load_and_export() {
        let Some(mut s) = session(32, 16) else { return eprintln!("no GPU here, skipped") };
        let layers = s.doc.layers().to_vec();
        assert_eq!(layers.len(), 2);
        assert_eq!(layers[1].name, "Layer 1");
        assert_eq!(layers[1].blend, BlendMode::Multiply);
        let png = s.export_layer(layers[0].id).unwrap_or_default();
        assert_eq!(decode_png(&png, 32, 16), Some(vec![255; 32 * 16 * 4]));
        assert!(!s.can_undo());
    }

    #[test]
    fn fill_then_undo_restores_pixels() {
        let Some(mut s) = session(16, 16) else { return eprintln!("no GPU here, skipped") };
        let top = s.doc.current();
        assert!(s.fill(3.0, 3.0, [1.0, 0.0, 0.0]));
        let filled = decode_png(&s.export_layer(top).unwrap_or_default(), 16, 16).unwrap_or_default();
        assert_eq!(filled.get(..4), Some(&[255, 0, 0, 255][..]));
        assert_eq!(s.pick(8.0, 8.0).map(|p| p[0]), Some(255));
        assert!(s.undo());
        let back = decode_png(&s.export_layer(top).unwrap_or_default(), 16, 16).unwrap_or_default();
        assert_eq!(back, vec![0; 16 * 16 * 4]);
    }

    #[test]
    fn stroke_paints_and_layer_ops_undo() {
        let Some(mut s) = session(64, 64) else { return eprintln!("no GPU here, skipped") };
        let top = s.doc.current();
        s.tool = ToolSettings { erase: false, color: [0.0, 0.0, 1.0], size: 8.0, opacity: 1.0 };
        for (i, x) in [10.0, 20.0, 30.0, 40.0].into_iter().enumerate() {
            let sample = Sample::at(Vec2::new(x, 32.0), 1.0, i as f64 * 16.0);
            if i == 0 { s.stroke_begin(sample) } else { s.stroke_move(sample) }
        }
        s.stroke_end();
        let px = decode_png(&s.export_layer(top).unwrap_or_default(), 64, 64).unwrap_or_default();
        let at = (32 * 64 + 25) * 4;
        assert!(px.get(at + 3).is_some_and(|&a| a > 0), "the stroke left no paint");

        let before = s.doc.layers().len();
        assert!(s.change_layers("Add layer", |d| { d.add_layer(); true }));
        assert_eq!(s.doc.layers().len(), before + 1);
        assert!(s.undo());
        assert_eq!(s.doc.layers().len(), before);
    }
}
