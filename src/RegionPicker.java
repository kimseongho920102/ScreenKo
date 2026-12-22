import java.awt.*;
import java.awt.event.*;
import javax.swing.*;

final class RegionPicker {
    static Rectangle pick() {
        var env = GraphicsEnvironment.getLocalGraphicsEnvironment();
        var loop = Toolkit.getDefaultToolkit().getSystemEventQueue().createSecondaryLoop();
        var windows = new java.util.ArrayList<JDialog>();
        Rectangle[] result = {null};
        java.util.function.Consumer<Rectangle> finish = selection -> {
            result[0] = selection;
            windows.forEach(Window::dispose);
            loop.exit();
        };
        try {
            int i = 0;
            for (var device : env.getScreenDevices()) {
                windows.add(overlay(device, ++i, finish));
            }
            windows.forEach(w -> w.setVisible(true));
            loop.enter();
        } catch (AWTException ex) {
            JOptionPane.showMessageDialog(null,"화면을 읽지 못했습니다. "+ex.getMessage());
        } finally {
            windows.forEach(Window::dispose);
        }
        return result[0];
    }

    static java.awt.image.BufferedImage capture(Rectangle rect) throws AWTException {
        for (var device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            if (device.getDefaultConfiguration().getBounds().contains(rect)) {
                var versions = new Robot(device).createMultiResolutionScreenCapture(rect).getResolutionVariants();
                return (java.awt.image.BufferedImage) versions.getLast();
            }
        }
        throw new AWTException("모니터 구성이 변경됐습니다. 영역을 다시 선택하세요.");
    }

    static JDialog overlay(GraphicsDevice device, int index,
                           java.util.function.Consumer<Rectangle> finish) throws AWTException {
        var config = device.getDefaultConfiguration();
        var desktop = config.getBounds();
        var snapshot = capture(desktop);
        var dialog = new JDialog((Window)null, "ScreenKo · 영역 선택 "+index,
                Dialog.ModalityType.MODELESS, config);
        dialog.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        dialog.addWindowListener(new WindowAdapter() {
            public void windowClosing(WindowEvent e) { finish.accept(null); }
        });
        dialog.setUndecorated(true);
        dialog.setAlwaysOnTop(true);
        dialog.setBounds(desktop);
        dialog.setCursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR));
        class Drag extends MouseAdapter {
            Point start;
            Rectangle box, result;
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isRightMouseButton(e)) finish.accept(null);
                else start = e.getPoint();
            }
            public void mouseDragged(MouseEvent e) {
                if (start == null) return;
                box = new Rectangle(start);
                box.add(Math.clamp(e.getX(),0,desktop.width),Math.clamp(e.getY(),0,desktop.height));
                dialog.repaint();
            }
            public void mouseReleased(MouseEvent e) {
                mouseDragged(e);
                if (box != null && box.width >= 16 && box.height >= 12) {
                    result = new Rectangle(box);
                    result.translate(desktop.x, desktop.y);
                    finish.accept(result);
                } else {
                    box = null;
                    dialog.repaint();
                }
            }
        }
        var drag = new Drag();
        var panel = new JComponent() {
            protected void paintComponent(Graphics g) {
                g.drawImage(snapshot,0,0,getWidth(),getHeight(),null);
                var b = drag.box;
                g.setColor(new Color(10,22,41,120));
                if (b == null) g.fillRect(0,0,getWidth(),getHeight());
                else {
                    g.fillRect(0,0,getWidth(),b.y);
                    g.fillRect(0,b.y+b.height,getWidth(),getHeight()-b.y-b.height);
                    g.fillRect(0,b.y,b.x,b.height);
                    g.fillRect(b.x+b.width,b.y,getWidth()-b.x-b.width,b.height);
                    g.setColor(new Color(55,240,196));
                    g.drawRect(b.x,b.y,b.width,b.height);
                }
                g.setFont(new Font("Malgun Gothic",Font.BOLD,16));
                {
                    int x = getWidth()/2, y = 32;
                    String s = b==null ? "드래그하여 번역할 영역 선택     ·     Esc 취소" : b.width+" × "+b.height;
                    int w = g.getFontMetrics().stringWidth(s);
                    g.setColor(new Color(16,32,52));
                    g.fillRoundRect(x-w/2-20,y,w+40,46,18,18);
                    g.setColor(Color.WHITE);
                    g.drawString(s,x-w/2,y+29);
                }
            }
        };
        panel.addMouseListener(drag);
        panel.addMouseMotionListener(drag);
        panel.registerKeyboardAction(e -> finish.accept(null),KeyStroke.getKeyStroke("ESCAPE"),JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setContentPane(panel);
        return dialog;
    }
}
