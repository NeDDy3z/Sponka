//! Sponka's painting session: a document, ProCraft's GPU canvas and the glue the app needs
//! (strokes, layers, undo, fill, pick, pixels in and out). The calls follow how ProCraft's own
//! `crates/core` drives `procraft-engine` and `procraft-gpu`.

#[cfg(target_os = "android")]
mod android;

use procraft_engine::brush::Brush;
use procraft_engine::document::{BlendMode, Document, LayerId};
use procraft_engine::fill::{self, Flood};
use procraft_engine::geom::{Affine, IRect, Vec2};
use procraft_engine::input::{Pointer, Sample};
use procraft_engine::selection::Mask;
use procraft_engine::stroke::{InputSettings, StrokeBuilder};
use procraft_engine::{library, preview, quickshape};
use procraft_gpu::{Canvas, Gpu, Resample, StrokeStyle, StrokeTool, Target, wgpu};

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

#[derive(Clone)]
pub struct ToolSettings {
    pub tool: StrokeTool,
    pub brush: Brush,
    pub color: [f32; 3],
    pub size: f32,
    pub opacity: f32,
    pub stabilization: f32,
}

/// Every stock brush of ProCraft's library, with the name of the set it is in.
pub fn brushes() -> Vec<(&'static str, Brush)> {
    library::library().into_iter().flat_map(|s| s.brushes.into_iter().map(move |b| (s.name, b))).collect()
}

/// The library brush called `name`, or the round pen.
pub fn brush_named(name: &str) -> Brush {
    brushes().into_iter().map(|(_, b)| b).find(|b| b.name == name).unwrap_or_else(Brush::round_pen)
}

/// A transform under way: the selection cut onto a layer of its own, put back on the one under it at the end.
struct Lifted {
    layer: LayerId,
    under: LayerId,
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
    /// The stroke's builder as it began and its input, for snapping it to a shape.
    stroke_start: Option<StrokeBuilder>,
    stroke_samples: Vec<Sample>,
    snapped: bool,
    selection: Option<Mask>,
    lifted: Option<Lifted>,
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
            tool: ToolSettings {
                tool: StrokeTool::Paint,
                brush: Brush::round_pen(),
                color: [0.0; 3],
                size: 12.0,
                opacity: 1.0,
                stabilization: 0.0,
            },
            stroke: None,
            stroke_start: None,
            stroke_samples: Vec::new(),
            snapped: false,
            selection: None,
            lifted: None,
            changes: 0,
        }
    }

    pub fn gpu(&self) -> Option<&Gpu> {
        self.gpu.as_ref()
    }

    /// Adds a layer on top from `png`, premultiplied RGBA8 the canvas's size; false when it is not.
    #[allow(clippy::too_many_arguments)]
    pub fn load_layer(&mut self, name: &str, visible: bool, opacity: f32, blend: &str, alpha_lock: bool, clipped: bool, png: &[u8]) -> bool {
        let Some(px) = decode_png(png, self.doc.width(), self.doc.height()) else { return false };
        // The first one takes the place of the layer a new document starts with.
        let id = if self.loaded == 0 { self.doc.current() } else { self.doc.add_layer() };
        self.loaded += 1;
        self.doc.rename(id, name);
        self.doc.set_visible(id, visible);
        self.doc.set_opacity(id, opacity);
        self.doc.set_blend(id, blend_of(blend));
        self.doc.set_alpha_lock(id, alpha_lock);
        self.doc.set_clipped(id, clipped);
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

    fn builder(&self) -> StrokeBuilder {
        let t = &self.tool;
        StrokeBuilder::new(t.brush.clone(), t.size, Pointer::Stylus)
            .with_input(InputSettings { stabilization: t.stabilization, ..InputSettings::default() })
    }

    fn begin(&mut self) -> bool {
        let Some(canvas) = &mut self.canvas else { return false };
        let t = &self.tool;
        let style = StrokeStyle::for_brush(&t.brush, t.tool, t.color, t.opacity, false);
        canvas.begin_stroke(self.doc.current(), style);
        canvas.brush_across(t.size);
        true
    }

    pub fn stroke_begin(&mut self, sample: Sample) {
        if !self.begin() {
            return;
        }
        let builder = self.builder();
        self.stroke_start = Some(builder.clone());
        self.stroke = Some(builder);
        self.stroke_samples.clear();
        self.snapped = false;
        self.stroke_move(sample);
    }

    pub fn stroke_move(&mut self, sample: Sample) {
        if self.snapped {
            return;
        }
        let (Some(canvas), Some(builder)) = (&mut self.canvas, &mut self.stroke) else { return };
        self.stroke_samples.push(sample);
        let added = builder.add(&[sample]);
        if builder.take_turned() {
            canvas.replace_stamps(&builder.placed_stamps());
        } else {
            canvas.add_stamps(&added);
        }
    }

    pub fn stroke_end(&mut self) {
        let (Some(canvas), Some(mut builder)) = (&mut self.canvas, self.stroke.take()) else { return };
        canvas.name_next_step(match self.tool.tool {
            _ if self.snapped => "Shape",
            StrokeTool::Erase => "Erase",
            StrokeTool::Smudge => "Smudge",
            _ => "Paint stroke",
        });
        if !self.snapped {
            match canvas.laid_count().and_then(|n| Some((n, builder.finish_changed(n)?))) {
                Some((n, (from, rest))) if from == n => canvas.end_with(&rest),
                _ => canvas.replace_stamps(&builder.finish()),
            }
        }
        canvas.end_stroke();
        self.stroke_start = None;
        self.snapped = false;
        self.changes += 1;
    }

    /// Redraws the open stroke as the shape it is closest to (QuickShape); false when it is like none.
    pub fn snap_stroke(&mut self) -> bool {
        let (Some(canvas), Some(start)) = (&mut self.canvas, &self.stroke_start) else { return false };
        if self.snapped || self.stroke.is_none() {
            return false;
        }
        let line = start.shape_line(&self.stroke_samples);
        let Some(shape) = quickshape::recognise(&line).into_iter().next() else { return false };
        let stamps = path_stamps(start.clone(), &shape.outline());
        canvas.replace_drawn_with_shape(&stamps, None);
        self.snapped = true;
        true
    }

    /// Strokes `points` (canvas pixels) with the current brush along exactly that path, as one step.
    pub fn stroke_path(&mut self, points: &[Vec2]) -> bool {
        self.stroke_end();
        if points.len() < 2 || !self.begin() {
            return false;
        }
        let stamps = path_stamps(self.builder(), points);
        let Some(canvas) = &mut self.canvas else { return false };
        canvas.replace_stamps(&stamps);
        canvas.name_next_step("Shape");
        canvas.end_stroke();
        self.changes += 1;
        true
    }

    /// Paints `color` at `alpha` over the current layer inside the polygon `points`, as one step.
    pub fn fill_polygon(&mut self, points: &[Vec2], color: [f32; 3], alpha: f32) -> bool {
        let mask = Mask::polygon(self.doc.width(), self.doc.height(), points);
        self.paint_mask(&mask, color, alpha.clamp(0.0, 1.0), "Shape fill")
    }

    fn paint_mask(&mut self, mask: &Mask, color: [f32; 3], alpha: f32, name: &str) -> bool {
        self.stroke_end();
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return false };
        let id = self.doc.current();
        canvas.render(gpu, &mut self.doc, None);
        let Ok(mut px) = canvas.read_layer(gpu, id) else { return false };
        let alpha_lock = self.doc.layer(id).is_some_and(|l| l.alpha_lock);
        let src = color.map(|c| c * 255.0);
        for (p, &m) in px.chunks_exact_mut(4).zip(&mask.data) {
            let k = alpha * f32::from(m) / 255.0 * if alpha_lock { f32::from(p[3]) / 255.0 } else { 1.0 };
            if k == 0.0 {
                continue;
            }
            // source over, premultiplied; an alpha locked layer keeps its alpha
            for (c, s) in p[..3].iter_mut().zip(src) {
                *c = (s * k + f32::from(*c) * (1.0 - k)).round() as u8;
            }
            if !alpha_lock {
                p[3] = (255.0 * k + f32::from(p[3]) * (1.0 - k)).round() as u8;
            }
        }
        canvas.name_next_step(name);
        canvas.write_layer(id, px);
        self.changes += 1;
        true
    }

    /// Keeps painting inside `mask`; None selects everything.
    pub fn select(&mut self, mask: Option<Mask>) {
        self.stroke_end();
        if let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) {
            canvas.set_selection(gpu, mask.as_ref().map(|m| m.data.as_slice()));
        }
        self.selection = mask.filter(|m| !m.is_empty());
    }

    pub fn has_selection(&self) -> bool {
        self.selection.is_some()
    }

    /// Clears what is selected on the current layer, as one step.
    pub fn clear_selected(&mut self) -> bool {
        self.stroke_end();
        let Some(mask) = self.selection.clone() else { return false };
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return false };
        let id = self.doc.current();
        canvas.render(gpu, &mut self.doc, None);
        let Ok(mut px) = canvas.read_layer(gpu, id) else { return false };
        for (p, &m) in px.chunks_exact_mut(4).zip(&mask.data) {
            let keep = 1.0 - f32::from(m) / 255.0;
            for c in p.iter_mut() {
                *c = (f32::from(*c) * keep).round() as u8;
            }
        }
        canvas.name_next_step("Clear selection");
        canvas.write_layer(id, px);
        self.changes += 1;
        true
    }

    /// Lifts the selection (or the whole current layer) onto a layer of its own to move it about.
    // shortcut: ProCraft transforms whole layers, so the selection is cut aside first; that leaves cut, move and merge as three undo steps.
    pub fn transform_begin(&mut self) -> bool {
        self.stroke_end();
        if self.lifted.is_some() {
            return false;
        }
        let under = self.doc.current();
        let layer = match self.selection.clone() {
            None => under,
            Some(mask) => {
                let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return false };
                canvas.render(gpu, &mut self.doc, None);
                let Ok(mut rest) = canvas.read_layer(gpu, under) else { return false };
                let mut cut = vec![0u8; rest.len()];
                for ((p, q), &m) in rest.chunks_exact_mut(4).zip(cut.chunks_exact_mut(4)).zip(&mask.data) {
                    let k = f32::from(m) / 255.0;
                    for (c, d) in p.iter_mut().zip(q.iter_mut()) {
                        *d = (f32::from(*c) * k).round() as u8;
                        *c -= *d;
                    }
                }
                let before = self.doc.clone();
                let layer = self.doc.add_layer();
                self.doc.rename(layer, "Selection");
                // shown as it was on its layer, and merged back the same way
                if let Some((opacity, blend)) = self.doc.layer(under).map(|l| (l.opacity, l.blend)) {
                    self.doc.set_opacity(layer, opacity);
                    self.doc.set_blend(layer, blend);
                }
                let full = IRect::new(0, 0, self.doc.width() as i32, self.doc.height() as i32);
                canvas.name_next_step("Cut selection");
                canvas.write_layer_parts_and_document(vec![(under, full, rest), (layer, full, cut)], before);
                canvas.set_selection(gpu, None);
                layer
            }
        };
        let Some(canvas) = &mut self.canvas else { return false };
        canvas.begin_transform(layer);
        self.lifted = Some(Lifted { layer, under });
        self.changes += 1;
        true
    }

    /// Redraws the lifted pixels moved by `m` (canvas to canvas, row-major 3 x 3).
    pub fn transform_set(&mut self, m: [f32; 9]) {
        let (Some(canvas), Some(_)) = (&mut self.canvas, &self.lifted) else { return };
        if let Some(inv) = invert3(m) {
            canvas.set_transform(inv, Resample::Bilinear);
        }
    }

    /// Ends the move: kept, or put back as it was; a cut selection goes back onto its layer.
    pub fn transform_end(&mut self, commit: bool) {
        let (Some(canvas), Some(lifted)) = (&mut self.canvas, self.lifted.take()) else { return };
        canvas.name_next_step("Transform");
        canvas.end_transform(commit);
        if lifted.layer != lifted.under {
            let before = self.doc.clone();
            canvas.name_next_step("Paste selection");
            canvas.merge_down(lifted.layer, lifted.under, before, None);
            self.doc.finish_merge_down(lifted.layer);
        }
        self.selection = None;
        self.changes += 1;
    }

    pub fn transforming(&self) -> bool {
        self.lifted.is_some()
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

    /// A copy of `id` just above it, made current.
    pub fn duplicate_layer(&mut self, id: LayerId) -> bool {
        self.stroke_end();
        let before = self.doc.clone();
        if !self.doc.set_current(id) {
            return false;
        }
        let Some(pairs) = self.doc.duplicate_chosen() else { return false };
        let Some(canvas) = &mut self.canvas else { return false };
        canvas.name_next_step("Duplicate layer");
        canvas.duplicate_layers(pairs, before);
        self.changes += 1;
        true
    }

    /// Blends `id` into the layer under it.
    pub fn merge_down(&mut self, id: LayerId) -> bool {
        self.stroke_end();
        let Some(lower) = self.doc.below(id) else { return false };
        let Some(canvas) = &mut self.canvas else { return false };
        let before = self.doc.clone();
        canvas.name_next_step("Merge down");
        canvas.merge_down(id, lower, before, None);
        self.doc.finish_merge_down(id);
        self.changes += 1;
        true
    }

    pub fn clear_layer(&mut self, id: LayerId) -> bool {
        self.stroke_end();
        let Some(canvas) = &mut self.canvas else { return false };
        canvas.name_next_step("Clear layer");
        canvas.clear_layer(id);
        self.changes += 1;
        true
    }

    pub fn flip_layer(&mut self, id: LayerId, horizontal: bool) -> bool {
        self.stroke_end();
        let Some(canvas) = &mut self.canvas else { return false };
        canvas.name_next_step("Flip layer");
        canvas.flip_layers(vec![id], horizontal);
        self.changes += 1;
        true
    }

    /// The layer at most `max_side` pixels across, as a PNG of straight RGBA8.
    pub fn layer_thumbnail(&mut self, id: LayerId, max_side: u32) -> Option<Vec<u8>> {
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return None };
        canvas.render_finished(gpu, &mut self.doc);
        let t = canvas.layer_thumbnail(gpu, &mut self.doc, id, max_side).ok()?;
        straight_png(t.rgba, t.width, t.height)
    }

    /// `brush`'s sample stroke in `color`, fitted into `width` x `height`, as a PNG of straight RGBA8.
    pub fn brush_preview(&self, brush: &Brush, color: [f32; 3], width: u32, height: u32) -> Option<Vec<u8>> {
        let gpu = self.gpu.as_ref()?;
        let (cw, ch) = (preview::CANVAS.0 as u32, preview::CANVAS.1 as u32);
        let mut doc = Document::new(cw, ch);
        doc.background_visible = false;
        let mut canvas = Canvas::new(gpu, &doc).ok()?;
        let id = doc.current();
        canvas.begin_stroke(id, StrokeStyle::for_brush(brush, StrokeTool::Paint, color, 1.0, false));
        let size = preview::diameter(brush);
        canvas.brush_across(size);
        let mut builder = StrokeBuilder::new(brush.clone(), size, Pointer::Stylus);
        builder.add(&preview::samples(brush));
        canvas.replace_stamps(&builder.finish());
        canvas.end_stroke();
        canvas.render_finished(gpu, &mut doc);
        let px = canvas.read_layer(gpu, id).ok()?;
        straight_png(preview::fit(&px, width, height), width, height)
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
        let px = self.read_layer(id)?;
        encode_png(&px, self.doc.width(), self.doc.height())
    }

    /// The layer's premultiplied RGBA8 pixels; [`encode_png`] turns them into what [`Session::export_layer`] gives.
    pub fn read_layer(&mut self, id: LayerId) -> Option<Vec<u8>> {
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return None };
        canvas.render_finished(gpu, &mut self.doc);
        canvas.read_layer(gpu, id).ok()
    }

    /// The whole picture at most `max_side` pixels across, as a PNG of straight RGBA8.
    pub fn thumbnail(&mut self, max_side: u32) -> Option<Vec<u8>> {
        let (Some(gpu), Some(canvas)) = (&self.gpu, &mut self.canvas) else { return None };
        canvas.render_finished(gpu, &mut self.doc);
        let t = canvas.composite_thumbnail(gpu, &mut self.doc, max_side).ok()?;
        straight_png(t.rgba, t.width, t.height)
    }
}

/// The stamps of `builder` walking exactly through `points`, a closed outline back to its start.
fn path_stamps(builder: StrokeBuilder, points: &[Vec2]) -> Vec<procraft_engine::stroke::Stamp> {
    let mut b = builder.exact_path();
    let samples: Vec<Sample> = points.iter().enumerate().map(|(i, &p)| Sample::at(p, 1.0, i as f64 * 4.0)).collect();
    b.add(&samples);
    b.finish()
}

/// Premultiplied RGBA8 as a PNG of straight RGBA8.
fn straight_png(mut rgba: Vec<u8>, width: u32, height: u32) -> Option<Vec<u8>> {
    for p in rgba.chunks_exact_mut(4) {
        let a = p[3];
        for c in &mut p[..3] {
            *c = unpremultiply(*c, a);
        }
    }
    encode_png(&rgba, width, height)
}

fn invert3(m: [f32; 9]) -> Option<[f32; 9]> {
    let [a, b, c, d, e, f, g, h, i] = m;
    let det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
    if det.abs() < 1e-9 {
        return None;
    }
    let k = 1.0 / det;
    Some([
        (e * i - f * h) * k,
        (c * h - b * i) * k,
        (b * f - c * e) * k,
        (f * g - d * i) * k,
        (a * i - c * g) * k,
        (c * d - a * f) * k,
        (d * h - e * g) * k,
        (b * g - a * h) * k,
        (a * e - b * d) * k,
    ])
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
    // Checked before the buffer is made, so a header claiming a huge picture can't exhaust memory.
    if reader.info().width != width || reader.info().height != height {
        return None;
    }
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

pub fn encode_png(rgba: &[u8], width: u32, height: u32) -> Option<Vec<u8>> {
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
        assert!(s.load_layer("Background", true, 1.0, "normal", false, false, &white));
        assert!(s.load_layer("Layer 1", true, 0.5, "multiply", false, false, &clear));
        s.attach(gpu).ok()?;
        s.clear_history();
        Some(s)
    }

    fn draw(s: &mut Session, points: &[(f32, f32)]) {
        for (i, &(x, y)) in points.iter().enumerate() {
            let sample = Sample::at(Vec2::new(x, y), 1.0, i as f64 * 16.0);
            if i == 0 { s.stroke_begin(sample) } else { s.stroke_move(sample) }
        }
        s.stroke_end();
    }

    fn pixels(s: &mut Session, id: LayerId) -> Vec<u8> {
        let (w, h) = (s.doc.width(), s.doc.height());
        decode_png(&s.export_layer(id).unwrap_or_default(), w, h).unwrap_or_default()
    }

    fn alpha(px: &[u8], w: u32, x: u32, y: u32) -> u8 {
        px.get(((y * w + x) * 4 + 3) as usize).copied().unwrap_or(0)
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
        s.tool.color = [0.0, 0.0, 1.0];
        s.tool.size = 8.0;
        draw(&mut s, &[(10.0, 32.0), (20.0, 32.0), (30.0, 32.0), (40.0, 32.0)]);
        let px = pixels(&mut s, top);
        let at = (32 * 64 + 25) * 4;
        assert!(px.get(at + 3).is_some_and(|&a| a > 0), "the stroke left no paint");

        let before = s.doc.layers().len();
        assert!(s.change_layers("Add layer", |d| { d.add_layer(); true }));
        assert_eq!(s.doc.layers().len(), before + 1);
        assert!(s.undo());
        assert_eq!(s.doc.layers().len(), before);
    }

    #[test]
    fn every_library_brush_paints() {
        let Some(mut s) = session(96, 96) else { return eprintln!("no GPU here, skipped") };
        let top = s.doc.current();
        let all = brushes();
        assert!(all.len() > 50);
        for (set, brush) in all {
            let name = brush.name.clone();
            s.tool.brush = brush;
            s.tool.size = 20.0;
            draw(&mut s, &[(10.0, 48.0), (30.0, 40.0), (50.0, 56.0), (80.0, 48.0)]);
            assert!(pixels(&mut s, top).chunks_exact(4).any(|p| p[3] > 0), "{set} / {name} left no paint");
            s.clear_layer(top);
        }
        assert!(s.brush_preview(&brush_named("Graphite"), [0.0; 3], 120, 40).is_some_and(|p| p.len() > 100));
    }

    #[test]
    fn smudge_moves_paint() {
        let Some(mut s) = session(64, 64) else { return eprintln!("no GPU here, skipped") };
        let top = s.doc.current();
        assert!(s.fill_polygon(&[Vec2::new(0.0, 0.0), Vec2::new(32.0, 0.0), Vec2::new(32.0, 64.0), Vec2::new(0.0, 64.0)], [1.0, 0.0, 0.0], 1.0));
        let before = pixels(&mut s, top);
        s.tool.tool = StrokeTool::Smudge;
        s.tool.size = 16.0;
        draw(&mut s, &[(20.0, 32.0), (30.0, 32.0), (40.0, 32.0), (50.0, 32.0)]);
        assert_ne!(pixels(&mut s, top), before);
    }

    #[test]
    fn shapes_fill_stroke_and_snap() {
        let Some(mut s) = session(64, 64) else { return eprintln!("no GPU here, skipped") };
        let top = s.doc.current();
        let square = [Vec2::new(16.0, 16.0), Vec2::new(48.0, 16.0), Vec2::new(48.0, 48.0), Vec2::new(16.0, 48.0)];
        assert!(s.fill_polygon(&square, [0.0, 1.0, 0.0], 1.0));
        let px = pixels(&mut s, top);
        assert_eq!(alpha(&px, 64, 32, 32), 255);
        assert_eq!(alpha(&px, 64, 4, 4), 0);
        assert!(s.stroke_path(&[Vec2::new(4.0, 4.0), Vec2::new(60.0, 4.0)]));
        assert!(alpha(&pixels(&mut s, top), 64, 32, 4) > 0);
        s.clear_layer(top);

        let wobbly: Vec<(f32, f32)> = (0..=40)
            .map(|i| {
                let a = i as f32 / 40.0 * std::f32::consts::TAU;
                let r = 20.0 + if i % 2 == 0 { 1.0 } else { -1.0 };
                (32.0 + r * a.cos(), 32.0 + r * a.sin())
            })
            .collect();
        for (i, &(x, y)) in wobbly.iter().enumerate() {
            let sample = Sample::at(Vec2::new(x, y), 1.0, i as f64 * 16.0);
            if i == 0 { s.stroke_begin(sample) } else { s.stroke_move(sample) }
        }
        assert!(s.snap_stroke());
        s.stroke_end();
        assert!(alpha(&pixels(&mut s, top), 64, 52, 32) > 0);
    }

    #[test]
    fn layer_extras_undo() {
        let Some(mut s) = session(32, 32) else { return eprintln!("no GPU here, skipped") };
        let top = s.doc.current();
        let half = [Vec2::new(0.0, 0.0), Vec2::new(16.0, 0.0), Vec2::new(16.0, 32.0), Vec2::new(0.0, 32.0)];
        assert!(s.fill_polygon(&half, [1.0, 0.0, 0.0], 1.0));
        let painted = pixels(&mut s, top);
        assert!(s.flip_layer(top, true));
        let flipped = pixels(&mut s, top);
        assert_eq!(alpha(&flipped, 32, 2, 2), 0);
        assert_eq!(alpha(&flipped, 32, 30, 2), 255);
        assert!(s.undo());
        assert_eq!(pixels(&mut s, top), painted);

        let n = s.doc.layers().len();
        assert!(s.duplicate_layer(top));
        assert_eq!(s.doc.layers().len(), n + 1);
        let copy = s.doc.current();
        assert_eq!(pixels(&mut s, copy), painted);
        assert!(s.merge_down(copy));
        assert_eq!(s.doc.layers().len(), n);
        assert!(s.undo());
        assert_eq!(s.doc.layers().len(), n + 1);

        assert!(s.clear_layer(top));
        assert_eq!(alpha(&pixels(&mut s, top), 32, 2, 2), 0);
        assert!(s.undo());
        assert_eq!(pixels(&mut s, top), painted);
        assert!(s.layer_thumbnail(top, 16).is_some());
    }

    #[test]
    fn transform_moves_only_the_selection() {
        let Some(mut s) = session(32, 32) else { return eprintln!("no GPU here, skipped") };
        let top = s.doc.current();
        let all = [Vec2::new(0.0, 0.0), Vec2::new(32.0, 0.0), Vec2::new(32.0, 32.0), Vec2::new(0.0, 32.0)];
        assert!(s.fill_polygon(&all, [0.0, 0.0, 1.0], 1.0));
        let n = s.doc.layers().len();
        s.select(Some(Mask::rect(32, 32, Vec2::new(0.0, 0.0), Vec2::new(8.0, 8.0))));
        assert!(s.transform_begin());
        s.transform_set([1.0, 0.0, 16.0, 0.0, 1.0, 16.0, 0.0, 0.0, 1.0]);
        s.transform_end(true);
        assert_eq!(s.doc.layers().len(), n);
        let px = pixels(&mut s, top);
        assert_eq!(alpha(&px, 32, 2, 2), 0, "the cut stayed");
        // merged back, the layer's 50 % opacity is in its pixels, the moved part laid over paint
        assert!(alpha(&px, 32, 20, 20) > 128, "the moved part is missing");
        assert_eq!(alpha(&px, 32, 12, 2), 128, "outside the selection changed");
    }
}
