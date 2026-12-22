import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Area;
import java.nio.file.Files;
import javax.swing.*;

final class WinClick {
    static final boolean available;
    static {
        boolean ok = false;
        var dll = ScreenKo.HOME.resolve("app/ScreenKoWindow.dll");
        if (Files.isRegularFile(dll)) {
            try { System.load(dll.toString()); ok = true; }
            catch (UnsatisfiedLinkError ignored) { }
        }
        available = ok;
    }
    private static native boolean set(String title, boolean pass);
    static boolean apply(Window w, String title, boolean pass, float opacity) {
        if (pass && !available) return false;
        if (w.getGraphicsConfiguration().getDevice().isWindowTranslucencySupported(
                GraphicsDevice.WindowTranslucency.TRANSLUCENT)) {
            w.setOpacity(pass ? Math.min(.99f,opacity) : opacity);
        }
        return available && set(title,pass);
    }
}


