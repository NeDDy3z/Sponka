//! JNI for `com.xnotes.paint.PaintNative`. Every call comes from the session's one Kotlin thread.

use crate::{Session, Surface, argb_to_rgb, view_affine};
use jni::JNIEnv;
use jni::objects::{JByteArray, JFloatArray, JObject, JString};
use jni::sys::{jboolean, jbyteArray, jfloat, jint, jlong, jstring, JNI_FALSE, JNI_TRUE};
use ndk::native_window::NativeWindow;
use procraft_engine::document::LayerId;
use procraft_engine::geom::Vec2;
use procraft_engine::input::Sample;
use procraft_engine::selection::Mask;
use procraft_gpu::{Gpu, StrokeTool, wgpu};
use raw_window_handle::{AndroidDisplayHandle, AndroidNdkWindowHandle, RawDisplayHandle, RawWindowHandle};
use std::ffi::c_void;
use std::fmt::Write;

struct Handle {
    session: Session,
    /// Outlives the surface made on it: [`Handle::let_go`] drops the surface first.
    window: Option<NativeWindow>,
}

impl Handle {
    fn let_go(&mut self) {
        self.session.surface = None;
        self.window = None;
    }
}

fn handle<'a>(h: jlong) -> Option<&'a mut Handle> {
    // SAFETY: `h` is the pointer `create` handed out and `destroy` has not freed yet; calls are serialized.
    unsafe { (h as *mut Handle).as_mut() }
}

fn session<'a>(h: jlong) -> Option<&'a mut Session> {
    handle(h).map(|x| &mut x.session)
}

fn flag(b: bool) -> jboolean {
    if b { JNI_TRUE } else { JNI_FALSE }
}

fn text(env: &mut JNIEnv, s: &JString) -> String {
    env.get_string(s).map(Into::into).unwrap_or_default()
}

fn bytes(env: &mut JNIEnv, data: Option<Vec<u8>>) -> jbyteArray {
    env.byte_array_from_slice(&data.unwrap_or_default()).map_or(std::ptr::null_mut(), JByteArray::into_raw)
}

fn create_surface(instance: &wgpu::Instance, window: &NativeWindow) -> Option<wgpu::Surface<'static>> {
    let target = wgpu::SurfaceTargetUnsafe::RawHandle {
        raw_display_handle: Some(RawDisplayHandle::Android(AndroidDisplayHandle::new())),
        raw_window_handle: RawWindowHandle::AndroidNdk(AndroidNdkWindowHandle::new(window.ptr().cast::<c_void>())),
    };
    // SAFETY: the window is live, and the handle drops the surface before the window.
    unsafe { instance.create_surface_unsafe(target) }.ok()
}

/// A GPU that can draw to `window`: Vulkan first, then OpenGL ES, as ProCraft's core tries them.
fn gpu_for(window: &NativeWindow) -> Option<(Gpu, wgpu::Surface<'static>)> {
    for i in 0..Gpu::backend_count() {
        let Some(instance) = Gpu::instance_after(i) else { continue };
        let Some(surface) = create_surface(&instance, window) else { continue };
        match Gpu::for_surface(instance, &surface) {
            Ok(gpu) => return Some((gpu, surface)),
            Err(e) => log::warn!("no GPU on backend {i}: {e}"),
        }
    }
    None
}

macro_rules! jni_fn {
    ($name:ident ( $env:ident $(, $arg:ident : $ty:ty)* ) $(-> $ret:ty)? $body:block) => {
        #[unsafe(no_mangle)]
        #[allow(non_snake_case, unused_mut, unused_variables)]
        pub extern "system" fn $name<'l>(mut $env: JNIEnv<'l>, _this: JObject<'l> $(, $arg: $ty)*) $(-> $ret)? $body
    };
}

jni_fn!(Java_com_xnotes_paint_PaintNative_create(env, width: jint, height: jint) -> jlong {
    android_logger::init_once(android_logger::Config::default().with_tag("spkp").with_max_level(log::LevelFilter::Info));
    let session = Session::new(width.max(1) as u32, height.max(1) as u32);
    Box::into_raw(Box::new(Handle { session, window: None })) as jlong
});

jni_fn!(Java_com_xnotes_paint_PaintNative_destroy(env, h: jlong) {
    if h != 0 {
        // SAFETY: made by `create`, freed once here.
        let mut handle = unsafe { Box::from_raw(h as *mut Handle) };
        handle.let_go();
    }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_loadLayer(env, h: jlong, name: JString<'l>, visible: jboolean, opacity: jfloat, blend: JString<'l>, alpha_lock: jboolean, clipped: jboolean, png: JByteArray<'l>) -> jboolean {
    let (name, blend) = (text(&mut env, &name), text(&mut env, &blend));
    let png = env.convert_byte_array(&png).unwrap_or_default();
    flag(session(h).is_some_and(|s| s.load_layer(&name, visible == JNI_TRUE, opacity, &blend, alpha_lock == JNI_TRUE, clipped == JNI_TRUE, &png)))
});

jni_fn!(Java_com_xnotes_paint_PaintNative_clearHistory(env, h: jlong) {
    if let Some(s) = session(h) { s.clear_history() }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_setWindow(env, h: jlong, surface: JObject<'l>, width: jint, height: jint) {
    let Some(handle) = handle(h) else { return };
    handle.let_go();
    if surface.is_null() {
        return;
    }
    // SAFETY: a live `android.view.Surface` from the JVM's own env.
    let Some(window) = (unsafe { NativeWindow::from_surface(env.get_raw(), surface.as_raw()) }) else { return };
    let size = (width.max(1) as u32, height.max(1) as u32);
    let made = match handle.session.gpu() {
        Some(gpu) => create_surface(&gpu.instance, &window),
        None => gpu_for(&window).and_then(|(gpu, surface)| match handle.session.attach(gpu) {
            Ok(()) => Some(surface),
            Err(e) => {
                log::error!("the canvas couldn't be made: {e}");
                None
            }
        }),
    };
    if let Some(surface) = made {
        handle.session.surface = Some(Surface { surface, config: None, size });
        handle.window = Some(window);
    }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_setView(env, h: jlong, pan_x: jfloat, pan_y: jfloat, zoom: jfloat) {
    if let Some(s) = session(h) { s.to_screen = view_affine(pan_x, pan_y, zoom) }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_render(env, h: jlong) -> jboolean {
    flag(session(h).is_some_and(Session::render))
});

jni_fn!(Java_com_xnotes_paint_PaintNative_setTool(env, h: jlong, tool: jint, brush: JString<'l>, argb: jint, size: jfloat, opacity: jfloat, stabilization: jfloat) {
    let brush = text(&mut env, &brush);
    let Some(s) = session(h) else { return };
    let t = &mut s.tool;
    t.tool = match tool {
        1 => StrokeTool::Erase,
        2 => StrokeTool::Smudge,
        _ => StrokeTool::Paint,
    };
    if t.brush.name != brush {
        t.brush = crate::brush_named(&brush);
    }
    t.color = argb_to_rgb(argb);
    t.size = size.max(0.5);
    t.opacity = opacity.clamp(0.0, 1.0);
    t.stabilization = stabilization.clamp(0.0, 1.0);
});

jni_fn!(Java_com_xnotes_paint_PaintNative_brushes(env) -> jstring {
    let mut out = String::new();
    for (set, b) in crate::brushes() {
        let _ = writeln!(out, "{set}\t{}", b.name.replace(['\t', '\n'], " "));
    }
    env.new_string(out).map_or(std::ptr::null_mut(), JString::into_raw)
});

jni_fn!(Java_com_xnotes_paint_PaintNative_brushPreview(env, h: jlong, brush: JString<'l>, argb: jint, width: jint, height: jint) -> jbyteArray {
    let brush = crate::brush_named(&text(&mut env, &brush));
    let data = session(h).and_then(|s| s.brush_preview(&brush, argb_to_rgb(argb), width.max(1) as u32, height.max(1) as u32));
    bytes(&mut env, data)
});

fn points(env: &mut JNIEnv, xy: &JFloatArray) -> Vec<Vec2> {
    let n = env.get_array_length(xy).unwrap_or(0).max(0) as usize;
    let mut buf = vec![0.0f32; n];
    if env.get_float_array_region(xy, 0, &mut buf).is_err() {
        return Vec::new();
    }
    buf.chunks_exact(2).map(|p| Vec2::new(p[0], p[1])).collect()
}

jni_fn!(Java_com_xnotes_paint_PaintNative_snapStroke(env, h: jlong) -> jboolean {
    flag(session(h).is_some_and(|s| s.snap_stroke()))
});

jni_fn!(Java_com_xnotes_paint_PaintNative_strokePath(env, h: jlong, xy: JFloatArray<'l>) {
    let pts = points(&mut env, &xy);
    if let Some(s) = session(h) { s.stroke_path(&pts); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_fillPolygon(env, h: jlong, xy: JFloatArray<'l>, argb: jint) {
    let pts = points(&mut env, &xy);
    if let Some(s) = session(h) { s.fill_polygon(&pts, argb_to_rgb(argb), (argb as u32 >> 24) as f32 / 255.0); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_selectPolygon(env, h: jlong, xy: JFloatArray<'l>) {
    let pts = points(&mut env, &xy);
    if let Some(s) = session(h) {
        let mask = (pts.len() >= 3).then(|| Mask::polygon(s.doc.width(), s.doc.height(), &pts));
        s.select(mask);
    }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_selectRect(env, h: jlong, x0: jfloat, y0: jfloat, x1: jfloat, y1: jfloat) {
    if let Some(s) = session(h) {
        let mask = Mask::rect(s.doc.width(), s.doc.height(), Vec2::new(x0, y0), Vec2::new(x1, y1));
        s.select(Some(mask));
    }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_deselect(env, h: jlong) {
    if let Some(s) = session(h) { s.select(None) }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_hasSelection(env, h: jlong) -> jboolean {
    flag(session(h).is_some_and(|s| s.has_selection()))
});

jni_fn!(Java_com_xnotes_paint_PaintNative_clearSelected(env, h: jlong) {
    if let Some(s) = session(h) { s.clear_selected(); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_transformBegin(env, h: jlong) -> jboolean {
    flag(session(h).is_some_and(|s| s.transform_begin()))
});

jni_fn!(Java_com_xnotes_paint_PaintNative_transformSet(env, h: jlong, m: JFloatArray<'l>) {
    let mut buf = [0.0f32; 9];
    if env.get_float_array_region(&m, 0, &mut buf).is_ok() && let Some(s) = session(h) {
        s.transform_set(buf);
    }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_transformEnd(env, h: jlong, commit: jboolean) {
    if let Some(s) = session(h) { s.transform_end(commit == JNI_TRUE) }
});

fn sample(x: f32, y: f32, pressure: f32, tilt: f32, time_ms: jlong) -> Sample {
    Sample { tilt, ..Sample::at(Vec2::new(x, y), pressure.clamp(0.0, 1.0), time_ms as f64) }
}

jni_fn!(Java_com_xnotes_paint_PaintNative_strokeBegin(env, h: jlong, x: jfloat, y: jfloat, pressure: jfloat, tilt: jfloat, time_ms: jlong) {
    if let Some(s) = session(h) { s.stroke_begin(sample(x, y, pressure, tilt, time_ms)) }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_strokeMove(env, h: jlong, x: jfloat, y: jfloat, pressure: jfloat, tilt: jfloat, time_ms: jlong) {
    if let Some(s) = session(h) { s.stroke_move(sample(x, y, pressure, tilt, time_ms)) }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_strokeEnd(env, h: jlong) {
    if let Some(s) = session(h) { s.stroke_end() }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_undo(env, h: jlong) -> jboolean {
    flag(session(h).is_some_and(Session::undo))
});

jni_fn!(Java_com_xnotes_paint_PaintNative_redo(env, h: jlong) -> jboolean {
    flag(session(h).is_some_and(Session::redo))
});

jni_fn!(Java_com_xnotes_paint_PaintNative_canUndo(env, h: jlong) -> jboolean {
    flag(session(h).is_some_and(|s| s.can_undo()))
});

jni_fn!(Java_com_xnotes_paint_PaintNative_canRedo(env, h: jlong) -> jboolean {
    flag(session(h).is_some_and(|s| s.can_redo()))
});

jni_fn!(Java_com_xnotes_paint_PaintNative_fill(env, h: jlong, x: jfloat, y: jfloat, argb: jint) {
    if let Some(s) = session(h) { s.fill(x, y, argb_to_rgb(argb)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_pick(env, h: jlong, x: jfloat, y: jfloat) -> jint {
    session(h).and_then(|s| s.pick(x, y)).map_or(0, |[r, g, b, a]| {
        (u32::from(a) << 24 | u32::from(r) << 16 | u32::from(g) << 8 | u32::from(b)) as jint
    })
});

jni_fn!(Java_com_xnotes_paint_PaintNative_layers(env, h: jlong) -> jstring {
    let mut out = String::new();
    if let Some(s) = session(h) {
        for l in s.doc.layers() {
            let name = l.name.replace(['\t', '\n'], " ");
            let _ = writeln!(
                out,
                "{}\t{}\t{}\t{}\t{}\t{}\t{}",
                l.id.0,
                name,
                u8::from(l.visible),
                l.opacity,
                crate::blend_name(l.blend),
                u8::from(l.alpha_lock),
                u8::from(l.clipped),
            );
        }
    }
    env.new_string(out).map_or(std::ptr::null_mut(), JString::into_raw)
});

jni_fn!(Java_com_xnotes_paint_PaintNative_selectedLayer(env, h: jlong) -> jint {
    session(h).map_or(0, |s| s.doc.current().0 as jint)
});

fn id(i: jint) -> LayerId {
    LayerId(i as u64)
}

jni_fn!(Java_com_xnotes_paint_PaintNative_selectLayer(env, h: jlong, layer: jint) {
    if let Some(s) = session(h) { s.stroke_end(); s.doc.set_current(id(layer)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_addLayer(env, h: jlong, name: JString<'l>) -> jint {
    let name = text(&mut env, &name);
    let Some(s) = session(h) else { return 0 };
    let mut made = LayerId(0);
    s.change_layers("Add layer", |d| {
        made = d.add_layer();
        d.rename(made, &name);
        true
    });
    made.0 as jint
});

jni_fn!(Java_com_xnotes_paint_PaintNative_deleteLayer(env, h: jlong, layer: jint) {
    if let Some(s) = session(h) {
        if s.doc.layers().len() > 1 { s.change_layers("Delete layer", |d| d.delete_layer(id(layer))); }
    }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_moveLayer(env, h: jlong, layer: jint, delta: jint) {
    if let Some(s) = session(h) { s.move_layer(id(layer), delta); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_setLayerVisible(env, h: jlong, layer: jint, visible: jboolean) {
    if let Some(s) = session(h) { s.change_layers("Show layer", |d| d.set_visible(id(layer), visible == JNI_TRUE)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_setLayerOpacity(env, h: jlong, layer: jint, opacity: jfloat) {
    if let Some(s) = session(h) { s.change_layers("Layer opacity", |d| d.set_opacity(id(layer), opacity.clamp(0.0, 1.0))); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_setLayerBlend(env, h: jlong, layer: jint, blend: JString<'l>) {
    let blend = crate::blend_of(&text(&mut env, &blend));
    if let Some(s) = session(h) { s.change_layers("Blend mode", |d| d.set_blend(id(layer), blend)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_setLayerAlphaLock(env, h: jlong, layer: jint, on: jboolean) {
    if let Some(s) = session(h) { s.change_layers("Alpha lock", |d| d.set_alpha_lock(id(layer), on == JNI_TRUE)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_setLayerClipped(env, h: jlong, layer: jint, on: jboolean) {
    if let Some(s) = session(h) { s.change_layers("Clipping mask", |d| d.set_clipped(id(layer), on == JNI_TRUE)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_renameLayer(env, h: jlong, layer: jint, name: JString<'l>) {
    let name = text(&mut env, &name);
    if let Some(s) = session(h) { s.change_layers("Rename layer", |d| d.rename(id(layer), &name)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_duplicateLayer(env, h: jlong, layer: jint) {
    if let Some(s) = session(h) { s.duplicate_layer(id(layer)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_mergeDown(env, h: jlong, layer: jint) {
    if let Some(s) = session(h) { s.merge_down(id(layer)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_clearLayer(env, h: jlong, layer: jint) {
    if let Some(s) = session(h) { s.clear_layer(id(layer)); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_flipLayer(env, h: jlong, layer: jint, horizontal: jboolean) {
    if let Some(s) = session(h) { s.flip_layer(id(layer), horizontal == JNI_TRUE); }
});

jni_fn!(Java_com_xnotes_paint_PaintNative_layerThumbnail(env, h: jlong, layer: jint, max_side: jint) -> jbyteArray {
    let data = session(h).and_then(|s| s.layer_thumbnail(id(layer), max_side.max(1) as u32));
    bytes(&mut env, data)
});

jni_fn!(Java_com_xnotes_paint_PaintNative_readLayer(env, h: jlong, layer: jint) -> jlong {
    session(h).and_then(|s| s.read_layer(id(layer))).map_or(0, |px| Box::into_raw(Box::new(px)) as jlong)
});

jni_fn!(Java_com_xnotes_paint_PaintNative_encodeLayer(env, pixels: jlong, width: jint, height: jint) -> jbyteArray {
    if pixels == 0 {
        return bytes(&mut env, None);
    }
    // SAFETY: made by `readLayer`, freed once here.
    let px = unsafe { Box::from_raw(pixels as *mut Vec<u8>) };
    let data = crate::encode_png(&px, width.max(1) as u32, height.max(1) as u32);
    drop(px);
    bytes(&mut env, data)
});

jni_fn!(Java_com_xnotes_paint_PaintNative_thumbnail(env, h: jlong, max_side: jint) -> jbyteArray {
    let data = session(h).and_then(|s| s.thumbnail(max_side.max(1) as u32));
    bytes(&mut env, data)
});

jni_fn!(Java_com_xnotes_paint_PaintNative_changes(env, h: jlong) -> jlong {
    session(h).map_or(0, |s| s.changes() as jlong)
});
