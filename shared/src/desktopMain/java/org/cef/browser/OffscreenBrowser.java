package org.cef.browser;

import java.awt.Canvas;
import java.awt.Component;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import org.cef.CefClient;
import org.cef.callback.CefDragData;
import org.cef.handler.CefRenderHandler;
import org.cef.handler.CefScreenInfo;

/** A windowless browser that hands each frame to its caller and takes input from it, so Compose draws it
 * like its own content and can lay anything over it. In JCEF's package only to extend its package-private base. */
public class OffscreenBrowser extends CefBrowser_N implements CefRenderHandler {
    public interface Frames { void paint(ByteBuffer frame, int width, int height); }

    private final Frames frames;
    private final IntConsumer cursor;
    private final Component source = new Canvas();
    private volatile Rectangle view = new Rectangle(0, 0, 1, 1);
    private volatile double scale = 1.0;

    public OffscreenBrowser(CefClient client, String url, Frames frames, IntConsumer cursor) {
        super(client, url, null, null, null, null);
        this.frames = frames;
        this.cursor = cursor;
    }

    /** The source of the AWT events built for the browser; never shown. */
    public Component eventSource() { return source; }

    /** The view is width x height in DIP at density pixels each. */
    public void resize(int width, int height, double density) {
        Rectangle next = new Rectangle(0, 0, Math.max(1, width), Math.max(1, height));
        if (next.equals(view) && density == scale) return;
        view = next;
        scale = density;
        wasResized(next.width, next.height);
    }

    private boolean focused;

    // CefClient.onGotFocus sets the focus again, which windowless CEF answers with another onGotFocus.
    @Override public void setFocus(boolean enable) {
        if (enable == focused) return;
        focused = enable;
        super.setFocus(enable);
    }

    public void mouse(MouseEvent e) { sendMouseEvent(e); }
    public void wheel(MouseWheelEvent e) { sendMouseWheelEvent(e); }
    public void key(KeyEvent e) { sendKeyEvent(e); }

    @Override public void createImmediately() { createBrowser(getClient(), 0, getUrl(), true, false, null, getRequestContext()); }
    @Override public Component getUIComponent() { return source; }
    @Override public CefRenderHandler getRenderHandler() { return this; }
    @Override protected CefBrowser_N createDevToolsBrowser(CefClient client, String url, CefRequestContext context, CefBrowser_N parent, Point inspectAt) { return null; }

    @Override public Rectangle getViewRect(CefBrowser browser) { return view; }
    @Override public boolean getScreenInfo(CefBrowser browser, CefScreenInfo info) {
        info.Set(scale, 32, 8, false, view, view);
        return true;
    }
    @Override public Point getScreenPoint(CefBrowser browser, Point viewPoint) { return viewPoint; }
    @Override public void onPopupShow(CefBrowser browser, boolean show) {}
    @Override public void onPopupSize(CefBrowser browser, Rectangle size) {}
    @Override public void onPaint(CefBrowser browser, boolean popup, Rectangle[] dirtyRects, ByteBuffer buffer, int width, int height) {
        if (!popup) frames.paint(buffer, width, height);
    }
    @Override public void addOnPaintListener(Consumer<CefPaintEvent> listener) {}
    @Override public void setOnPaintListener(Consumer<CefPaintEvent> listener) {}
    @Override public void removeOnPaintListener(Consumer<CefPaintEvent> listener) {}
    @Override public boolean onCursorChange(CefBrowser browser, int cursorType) {
        cursor.accept(cursorType);
        return true;
    }
    @Override public boolean startDragging(CefBrowser browser, CefDragData dragData, int mask, int x, int y) { return false; }
    @Override public void updateDragCursor(CefBrowser browser, int operation) {}
    @Override public CompletableFuture<BufferedImage> createScreenshot(boolean nativeResolution) {
        return CompletableFuture.failedFuture(new UnsupportedOperationException());
    }
}
