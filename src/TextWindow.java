import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class TextWindow {
    final JFrame frame;
    final JTextArea text;
    final JPanel header, footer;
    final JCheckBox visible, pinned;
    final ScreenKo app;
    final boolean output;
    final JLabel grip, position, unread;
    final JButton back, forward, latest;
    boolean passing;

    TextWindow(ScreenKo owner,boolean output,JTextArea text) {
        app=owner;
        this.output=output;
        this.text=text;
        String name=output?"번역":"원문";
        frame=new JFrame("ScreenKo · "+name);
        frame.setUndecorated(true);
        frame.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
        frame.setMinimumSize(new Dimension(340,115));
        frame.setSize(510,output?230:185);
        visible=new JCheckBox(name+" 창",output);
        pinned=new JCheckBox("항상 위",output);
        visible.addActionListener(e->display(visible.isSelected()));
        pinned.addActionListener(e->frame.setAlwaysOnTop(pinned.isSelected()));
        frame.setAlwaysOnTop(output);
        Color bg=output?new Color(19,30,47):Color.WHITE;
        Color fg=output?Color.WHITE:ScreenKo.INK;
        JPanel body=new JPanel(new BorderLayout());
        body.setBorder(BorderFactory.createLineBorder(output?new Color(63,91,112):new Color(185,201,213)));
        header=new JPanel(new BorderLayout());
        header.setBorder(new EmptyBorder(6,13,5,6));
        header.setBackground(bg);
        JLabel title=ScreenKo.label(output?"한국어 번역":"인식한 원문",13,output?new Color(95,226,201):ScreenKo.TEAL);
        header.add(title);
        JButton copy=small("복사",fg), settings=small("설정",fg), hide=small("닫기",fg);
        copy.addActionListener(e->{
            if (!text.getText().isBlank()) Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new StringSelection(text.getText()),null);
        });
        settings.addActionListener(e->app.showSettings());
        hide.addActionListener(e->display(false));
        header.add(ScreenKo.row(copy,settings,hide),BorderLayout.EAST);
        body.add(header,BorderLayout.NORTH);
        text.setBackground(bg);
        text.setForeground(fg);
        text.setMargin(new Insets(8,15,8,15));
        text.setSelectionColor(new Color(139,223,211));
        text.setSelectedTextColor(ScreenKo.INK);
        var scroll=ScreenKo.scroll(text);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(9,0));
        body.add(scroll);
        footer=new JPanel(new BorderLayout());
        footer.setBackground(bg);
        grip=ScreenKo.label(" // ",13,output?Color.LIGHT_GRAY:ScreenKo.MUTED);
        grip.setCursor(Cursor.getPredefinedCursor(Cursor.SE_RESIZE_CURSOR));
        var controls=new JPanel(new FlowLayout(FlowLayout.LEFT,4,0));
        controls.setOpaque(false);
        position=ScreenKo.label("0 / 0",12,fg);
        unread=ScreenKo.label("",12,output?new Color(95,226,201):ScreenKo.TEAL);
        back=navigation("이전","LEFT",-1,fg);
        forward=navigation("다음","RIGHT",1,fg);
        latest=navigation("최신","END",0,fg);
        for(var item:new Component[]{back,position,forward,latest,unread}) controls.add(item);
        footer.add(controls,BorderLayout.WEST);
        footer.add(grip,BorderLayout.EAST);
        refreshHistory();
        body.add(footer,BorderLayout.SOUTH);
        frame.setContentPane(body);
        var drag=new MouseAdapter() {
            Point start;
            Rectangle bounds;
            public void mousePressed(MouseEvent e) {
                if (passing || (e.getSource()==text ? !SwingUtilities.isRightMouseButton(e)
                        : !SwingUtilities.isLeftMouseButton(e))) return;
                start=e.getLocationOnScreen(); bounds=frame.getBounds();
            }
            public void mouseDragged(MouseEvent e) {
                if(start==null) return;
                int x=e.getXOnScreen()-start.x, y=e.getYOnScreen()-start.y;
                if(e.getSource()==grip) frame.setSize(Math.max(340,bounds.width+x),Math.max(115,bounds.height+y));
                else frame.setLocation(bounds.x+x,bounds.y+y);
            }
            public void mouseReleased(MouseEvent e) {
                if(start==null) return;
                mouseDragged(e);
                start=null;
                if(!bounds.equals(frame.getBounds())) app.save();
            }
        };
        for (Component c:new Component[]{header,title,footer,grip,text}) {
            if(c!=grip && c!=text) c.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
            c.addMouseListener(drag); c.addMouseMotionListener(drag);
        }
        title.setToolTipText("제목을 끌거나 본문을 마우스 오른쪽 버튼으로 끌어 이동합니다.");
        frame.addWindowListener(new WindowAdapter(){
            public void windowClosing(WindowEvent e){display(false);}
        });
    }
    JButton navigation(String label,String key,int step,Color fg){
        var button=small(label,fg);
        button.addActionListener(e->app.navigate(step));
        button.setToolTipText(label+" · Alt + "+key);
        var root=frame.getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke("alt "+key),key);
        root.getActionMap().put(key,new AbstractAction(){
            public void actionPerformed(ActionEvent e){ if(button.isEnabled()) app.navigate(step); }
        });
        return button;
    }
    void refreshHistory(){
        var history=app.history;
        int index=history.position();
        boolean live=history.live();
        back.setEnabled(index>1 || (live && index>0 && app.pendingResult()));
        forward.setEnabled(!live);
        latest.setEnabled(!live);
        position.setText(!live && index==0 ? "목록 밖" : index+" / "+history.size());
        unread.setText(live ? "실시간" : history.unread()>0 ? "새 번역 "+history.unread()+"개" : "이력 보기");
        footer.setVisible(!output || !app.compact.isSelected() || !live);
    }
    static JButton small(String label,Color fg) {
        var b=ScreenKo.button(label,ScreenKo.INK);
        b.setContentAreaFilled(false);
        b.setForeground(fg);
        b.setFont(ScreenKo.font(12));
        b.setBorder(new EmptyBorder(4,5,4,5));
        return b;
    }
    void display(boolean show) {
        visible.setSelected(show);
        if (show) app.avoidOverlap(frame);
        frame.setVisible(show);
        if (show) { apply(); frame.toFront(); }
        app.syncTray();
    }
    void apply() {
        frame.setAlwaysOnTop(pinned.isSelected());
        if(!output) return;
        text.setFont(ScreenKo.font((int)app.size.getValue()));
        boolean compact=app.compact.isSelected();
        header.setVisible(!compact);
        refreshHistory();
        if (!frame.isShowing()) return;
        boolean pass=app.pass.isSelected();
        passing=WinClick.apply(frame,frame.getTitle(),pass,app.opacity.getValue()/100f) && pass;
        if(pass && !passing) {
            app.pass.setSelected(false);
            app.state.setText("클릭 통과를 사용할 수 없습니다.");
        }
    }
}
