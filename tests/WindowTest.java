import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.*;

public class WindowTest {
    static void drag(Component c,int x,int y,int button,int mods){
        Point p=c.getLocationOnScreen();
        for(int id:new int[]{MouseEvent.MOUSE_PRESSED,MouseEvent.MOUSE_DRAGGED,MouseEvent.MOUSE_RELEASED}){
            int dx=id==MouseEvent.MOUSE_PRESSED?0:30, dy=id==MouseEvent.MOUSE_PRESSED?0:15;
            c.dispatchEvent(new MouseEvent(c,id,System.currentTimeMillis(),mods,x,y,p.x+x+dx,p.y+y+dy,
                    1,false,id==MouseEvent.MOUSE_DRAGGED?0:button));
        }
    }
    static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void render(JFrame frame,String name) {
        var im=new BufferedImage(frame.getWidth(),frame.getHeight(),BufferedImage.TYPE_INT_RGB);
        var g=im.createGraphics();
        frame.printAll(g);g.dispose();
        try{ImageIO.write(im,"png",Path.of("../../build/"+name+".png").toFile());}
        catch(Exception ex){throw new AssertionError(ex);}
    }
    public static void main(String[] args)throws Exception{
        Rectangle r=new Rectangle(40,60,460,100), desktop=new Rectangle(0,0,1200,800);
        require(CaptureFrame.adjust(r,desktop,0,-70,30).equals(new Rectangle(0,90,460,100)),"move");
        for(int edge:new int[]{1,2,4,8,5,6,9,10}){
            Rectangle a=CaptureFrame.adjust(r,desktop,edge,15,14);
            require(!a.equals(r) && desktop.contains(a),"resize "+edge);
            Rectangle b=CaptureFrame.adjust(r,desktop,edge,2000,2000);
            require(b.width>=16 && b.height>=12 && desktop.contains(b),"clamp");
        }
        var a=new BufferedImage(1024,678,BufferedImage.TYPE_INT_RGB);
        var b=new BufferedImage(1024,678,BufferedImage.TYPE_INT_RGB);
        require(ScreenKo.identical(a,b),"duplicates");
        long t=System.nanoTime();
        for(int i=0;i<30;i++) require(ScreenKo.identical(a,b),"pixels");
        long u=System.nanoTime();
        for(int i=0;i<30;i++) ScreenKo.png(a);
        long v=System.nanoTime();
        System.out.printf("duplicate check %.3f ms / PNG %.3f ms%n",(u-t)/3e7,(v-u)/3e7);
        b.setRGB(1023,677,0x010101);
        require(!ScreenKo.identical(a,b),"last pixel");
        try {
            SwingUtilities.invokeAndWait(()->{
                for(String k:new String[]{"Button.font","CheckBox.font","ComboBox.font","Spinner.font","Label.font"})
                    UIManager.put(k,ScreenKo.font(14));
                ScreenKo ui=new ScreenKo();
                try{
                    ui.open();ui.loaded=false;
                    ui.device=new ScreenKo.Device("Intel(R) Iris(R) Xe Graphics",2);
                    ui.showProfile();
                    require(ui.tray.installed(),"tray");
                    require(ui.output.frame.isShowing() && !ui.source.frame.isShowing(),"initial visibility");
                    ui.source.display(true);
                    ui.language.setSelectedIndex(1);
                    ui.sourceFont();
                    require(ui.original.getFont().canDisplay('気'),"Japanese font");
                    ui.region=new Rectangle(650,410,400,170);
                    ui.updateArea();ui.outline.refresh();
                    require(ui.outline.window.isShowing(),"frame missing");
                    require(!ui.outline.window.getShape().contains(32,60),"center hit");
                    ui.mode.setSelectedIndex(1);
                    require(ui.outline.window.isShowing(),"locked not visible: "+ui.state.getText());
                    ui.mode.setSelectedIndex(2);
                    require(!ui.outline.window.isShowing(),"hide");
                    ui.mode.setSelectedIndex(0);
                    ui.pass.doClick();
                    require(ui.output.passing,"click-through");
                    ui.pass.doClick();
                    ui.translated.setText("오늘 날씨가 정말 좋네요. 내일도 맑을까요?");
                    ui.original.setText("今日はいい天気ですね。明日も晴れるかな？");
                    render(ui.frame,"settings");render(ui.output.frame,"output");render(ui.source.frame,"source");
                    ui.frame.dispatchEvent(new java.awt.event.WindowEvent(ui.frame,java.awt.event.WindowEvent.WINDOW_CLOSING));
                    require(!ui.frame.isVisible() && ui.output.frame.isVisible(),"tray close");
                    ui.showSettings();
                    require(ui.frame.isShowing(),"restore");
                    ui.beginEdit();ui.endEdit(new Rectangle(ui.region));
                    require(!ui.original.getText().isEmpty() && !ui.translated.getText().isEmpty(),"click cleared text");
                    var outline=ui.outline;
                    int top=outline.top;
                    for(Point line:new Point[]{new Point(50,top-4),new Point(4,top+30),
                            new Point(414,top+30),new Point(50,top+174)})
                        require(outline.hit(line)==0,"rim move "+line);
                    drag(outline.canvas,50,top-4,1,0);
                    require(ui.region.equals(new Rectangle(680,425,400,170)) && !ui.editing,"rim drag");
                    drag(outline.canvas,413,top+85,1,0);
                    require(ui.region.equals(new Rectangle(680,425,430,170)),"handle resize");
                    drag(outline.canvas,4,top-5,1,MouseEvent.SHIFT_DOWN_MASK);
                    require(ui.region.equals(new Rectangle(710,440,430,170)),"shift move");
                    ui.compact.doClick();
                    var expected=ui.output.frame.getBounds();
                    expected.translate(30,15);
                    drag(ui.translated,20,10,3,0);
                    require(expected.equals(ui.output.frame.getBounds()),"compact body move");
                    ui.compact.doClick();
                    ui.beginEdit();ui.endEdit(new Rectangle(410,210,345,80));
                    require(!ui.editing && ui.region.width==345,"edit");
                    require(ui.original.getText().isEmpty() && ui.translated.getText().isEmpty(),"stale text");
                    for(int width:new int[]{16,60,84,85,400}){
                        ui.beginEdit();ui.endEdit(new Rectangle(410,210,width,12));
                        var o=ui.outline;
                        Rectangle bar=o.bar();
                        Point grip=new Point(bar.width/2,bar.y+bar.height/2);
                        require(o.window.getShape().contains(grip) && o.hit(grip)==0,"missing grip "+width);
                    }
                    System.out.println("Window tests passed");
                }finally{
                    if(ui.tray!=null)ui.tray.remove();
                    ui.outline.window.dispose();
                    for(JFrame w:ui.windows())w.dispose();
                }
            });
        }catch(Throwable e){e.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
