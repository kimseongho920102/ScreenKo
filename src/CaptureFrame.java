import java.awt.*;
import java.awt.event.*;
import java.awt.geom.Area;
import javax.swing.*;
final class CaptureFrame {
    static final int EDIT=0, LOCK=1, HIDDEN=2;
    static final int PAD=9, BAR=25;
    static final Color RED=new Color(245,53,72);
    final ScreenKo app;
    JDialog window;
    final JPanel canvas = new JPanel() {
        protected void paintComponent(Graphics g) {
            paintFrame((Graphics2D)g);
        }
    };
    Rectangle rect, desktop, initial;
    Point anchor;
    int edge, top;
    String status="대기";
    boolean locked;

    CaptureFrame(ScreenKo app) {
        this.app = app;
        createWindow(null);
        var mouse = new MouseAdapter() {
            public void mouseMoved(MouseEvent e) {
                canvas.setCursor(Cursor.getPredefinedCursor(cursor(e.isShiftDown()?0:hit(e.getPoint()))));
            }
            public void mousePressed(MouseEvent e) {
                if (locked || anchor!=null) return;
                if (SwingUtilities.isRightMouseButton(e)) { app.showSettings(); return; }
                if (!SwingUtilities.isLeftMouseButton(e)) return;
                edge = e.isShiftDown()?0:hit(e.getPoint());
                canvas.setCursor(Cursor.getPredefinedCursor(cursor(edge)));
                anchor = e.getLocationOnScreen();
                initial = new Rectangle(rect);
                app.beginEdit();
            }
            public void mouseDragged(MouseEvent e) {
                if (anchor == null) return;
                Point p = e.getLocationOnScreen();
                rect = adjust(initial,desktop,edge,p.x-anchor.x,p.y-anchor.y);
                layoutFrame();
            }
            public void mouseReleased(MouseEvent e) {
                if (anchor == null) return;
                mouseDragged(e);
                anchor = null;
                app.endEdit(new Rectangle(rect));
            }
        };
        canvas.addMouseListener(mouse);
        canvas.addMouseMotionListener(mouse);
    }

    void createWindow(GraphicsConfiguration config) {
        if (window!=null) window.dispose();
        window=new JDialog((Window)null,"ScreenKo · 캡처 프레임",Dialog.ModalityType.MODELESS,config);
        window.setUndecorated(true);
        window.setFocusableWindowState(false);
        window.setType(Window.Type.UTILITY);
        window.setAlwaysOnTop(true);
        window.setContentPane(canvas);
    }

    static Rectangle adjust(Rectangle r, Rectangle bounds, int edge, int dx, int dy) {
        int l=r.x, t=r.y, b=t+r.height, right=l+r.width;
        int maxX=bounds.x+bounds.width, maxY=bounds.y+bounds.height;
        if (edge==0) return new Rectangle(Math.clamp(l+dx,bounds.x,maxX-r.width),
                Math.clamp(t+dy,bounds.y,maxY-r.height),r.width,r.height);
        if ((edge&1)!=0) l=Math.clamp(l+dx,bounds.x,right-16);
        if ((edge&2)!=0) right=Math.clamp(right+dx,l+16,maxX);
        if ((edge&4)!=0) t=Math.clamp(t+dy,bounds.y,b-12);
        if ((edge&8)!=0) b=Math.clamp(b+dy,t+12,maxY);
        return new Rectangle(l,t,right-l,b-t);
    }

    int hit(Point p) {
        if (bar().contains(p)) return 0;
        int x=p.x-PAD, y=p.y-top;
        // Only the eight painted handles resize. The rest of the rim moves.
        int side=x<0 ? 1 : x>=rect.width ? 2 : 0;
        int end=y<0 ? 4 : y>=rect.height ? 8 : 0;
        if (side!=0 && end!=0) return side|end;
        if (Math.abs(x-rect.width/2)<=5) return end;
        if (Math.abs(y-rect.height/2)<=5) return side;
        return 0;
    }
    static int cursor(int edge) {
        return switch(edge) {
            case 1,2 -> Cursor.E_RESIZE_CURSOR;
            case 4,8 -> Cursor.N_RESIZE_CURSOR;
            case 5,10 -> Cursor.NW_RESIZE_CURSOR;
            case 6,9 -> Cursor.NE_RESIZE_CURSOR;
            default -> Cursor.MOVE_CURSOR;
        };
    }
    void hide() { window.setVisible(false); }
    void refresh() {
        if (app.region==null || app.mode.getSelectedIndex()==HIDDEN || app.picking) { hide(); return; }
        rect=new Rectangle(app.region);
        var config=ScreenKo.monitor(rect);
        if (config==null) { hide(); return; }
        desktop=config.getBounds();
        // A native shape created at the previous monitor's DPI can survive a window move.
        if (window.getGraphicsConfiguration().getDevice()!=config.getDevice()) createWindow(config);
        locked=app.mode.getSelectedIndex()==LOCK;
        layoutFrame();
        if (!window.isVisible()) window.setVisible(true);
        if (!WinClick.apply(window,window.getTitle(),locked,1f) && locked) {
            hide();
            app.state.setText("클릭 통과를 지원하지 않아 테두리를 숨겼습니다.");
        }
    }
    Rectangle bar() {
        int y=top>PAD ? 0 : top+rect.height+PAD;
        return new Rectangle(0,y,Math.min(218,rect.width+PAD*2),BAR);
    }
    void layoutFrame() {
        top=rect.y-desktop.y>=BAR+PAD ? BAR+PAD : PAD;
        int w=rect.width+2*PAD, h=rect.height+2*PAD+BAR;
        window.setBounds(rect.x-PAD,rect.y-top,w,h);
        int border=locked ? 3 : PAD;
        Area shape=new Area(new Rectangle(PAD-border,top-border,rect.width+2*border,rect.height+2*border));
        // Robot and the native window round fractional device coordinates independently.
        double scale=window.getGraphicsConfiguration().getDefaultTransform().getScaleX();
        int gap=scale==Math.rint(scale) ? 0 : 1;
        shape.subtract(new Area(new Rectangle(PAD-gap,top-gap,rect.width+2*gap,rect.height+2*gap)));
        shape.add(new Area(bar()));
        window.setShape(shape);
        canvas.repaint();
    }
    void status(String value) {
        if (!status.equals(value)) { status=value; canvas.repaint(); }
    }
    void paintFrame(Graphics2D g) {
        if (rect==null) return;
        int w=rect.width,h=rect.height;
        g.setColor(new Color(95,16,29));
        g.fillRect(0,top-PAD,w+2*PAD,h+2*PAD);
        g.setColor(RED);
        g.fillRect(PAD-3,top-3,w+6,h+6);
        if (!locked) {
            for (int x:new int[]{PAD-5,PAD+w/2,PAD+w+4})
                for (int y:new int[]{top-5,top+h/2,top+h+4}) {
                    g.setColor(RED);
                    g.fillRect(x-4,y-4,9,9);
                    g.setColor(Color.WHITE);
                    g.fillRect(x-2,y-2,5,5);
                }
        }
        Rectangle b=bar();
        g.setColor(ScreenKo.INK);
        g.fillRect(b.x,b.y,b.width,b.height);
        if (b.width<103) {
            g.setColor(Color.WHITE);
            for (int i=-1;i<=1;i++) g.fillOval(b.width/2+i*7-2,b.y+10,4,4);
            return;
        }
        g.setColor(RED);
        g.fillOval(9,b.y+9,8,8);
        g.setColor(Color.WHITE);
        g.setFont(ScreenKo.font(12).deriveFont(Font.BOLD));
        String action=locked ? "잠금" : edge!=0 && anchor!=null ? "크기 조절" : anchor!=null ? "이동 중" : "이동";
        g.drawString(action+"   "+w+" × "+h+(anchor==null ? "   "+status : ""),24,b.y+17);
    }
}

