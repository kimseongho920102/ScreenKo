import java.awt.*;
import java.awt.image.BufferedImage;
import java.awt.event.*;
import javax.swing.*;

final class DesktopTray {
    final ScreenKo app;
    TrayIcon icon;
    final MenuItem toggle = new MenuItem("번역 시작");
    final CheckboxMenuItem output=new CheckboxMenuItem("번역 창 표시");
    final CheckboxMenuItem source=new CheckboxMenuItem("원문 창 표시");
    final CheckboxMenuItem pass=new CheckboxMenuItem("번역 창 클릭 통과");
    final CheckboxMenuItem[] modes=new CheckboxMenuItem[3];

    static BufferedImage logo(boolean active) {
        BufferedImage im=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
        var g=im.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(active?ScreenKo.TEAL:ScreenKo.INK); g.fillRoundRect(0,0,64,64,16,16);
        g.setStroke(new BasicStroke(5));g.setColor(Color.WHITE);
        g.drawRoundRect(12,14,40,34,8,8);
        g.drawLine(21,27,42,27);g.drawLine(21,36,34,36);
        g.setColor(active?new Color(89,233,196):CaptureFrame.RED);
        g.fillOval(40,39,20,20); g.dispose();
        return im;
    }
    static MenuItem action(String name,Runnable run) {
        MenuItem item=new MenuItem(name);
        item.addActionListener(e->run.run());
        return item;
    }
    DesktopTray(ScreenKo app) {
        this.app=app;
        if(!SystemTray.isSupported()) return;
        PopupMenu menu=new PopupMenu();
        menu.setFont(ScreenKo.font(14));
        menu.add(action("설정 열기",app::showSettings));
        toggle.addActionListener(e->app.start.doClick());
        menu.add(toggle);
        menu.add(action("영역 다시 선택",app::choose));
        menu.addSeparator();
        output.addItemListener(e->app.output.display(output.getState()));
        source.addItemListener(e->app.source.display(source.getState()));
        pass.addItemListener(e->{app.pass.setSelected(pass.getState()); app.output.apply(); sync();});
        pass.setEnabled(WinClick.available);
        menu.add(output); menu.add(source); menu.add(pass);
        Menu frame=new Menu("캡처 테두리");
        for(int i=0;i<modes.length;i++) {
            int index=i;
            modes[i]=new CheckboxMenuItem(app.mode.getItemAt(i));
            modes[i].addItemListener(e->{app.mode.setSelectedIndex(index); sync();});
            frame.add(modes[i]);
        }
        menu.add(frame);
        menu.addSeparator();
        menu.add(action("ScreenKo 종료",app::quit));
        icon=new TrayIcon(logo(false),"ScreenKo",menu);
        icon.setImageAutoSize(true);
        icon.addActionListener(e->app.showSettings());
        try { SystemTray.getSystemTray().add(icon); }
        catch (AWTException | SecurityException ex) { icon=null; }
    }
    boolean installed(){return icon!=null;}
    void sync() {
        if(icon==null) return;
        toggle.setLabel(app.running?"번역 일시 정지":"번역 시작");
        toggle.setEnabled(app.start.isEnabled()&&!app.picking);
        output.setState(app.output.visible.isSelected());
        source.setState(app.source.visible.isSelected());
        pass.setState(app.pass.isSelected());
        for(int i=0;i<modes.length;i++) modes[i].setState(i==app.mode.getSelectedIndex());
        icon.setImage(logo(app.running));
        icon.setToolTip("ScreenKo · "+app.state.getText());
    }
    void remove() {
        if(icon!=null) SystemTray.getSystemTray().remove(icon);
        icon=null;
    }
}
