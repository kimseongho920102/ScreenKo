import java.awt.*;
import javax.swing.*;

/** Run on an interactive desktop. Capture only the white test panel and its frame. */
public class MonitorTest {
    static ScreenKo app;
    static JFrame panel;

    static void check(GraphicsConfiguration config) throws Exception {
        Rectangle b=config.getBounds();
        SwingUtilities.invokeAndWait(()->{
            panel=new JFrame("ScreenKo QA",config);
            panel.setUndecorated(true);
            panel.setAlwaysOnTop(true);
            panel.getContentPane().setBackground(Color.WHITE);
            panel.setBounds(b.x,b.y,560,310);
            panel.setVisible(true);
        });
        for(int offset:new int[]{80,80,81,2,2,80}){
            Rectangle region=new Rectangle(b.x+offset,b.y+offset,401,91);
            SwingUtilities.invokeAndWait(()->{
                app.beginEdit();
                app.endEdit(region);
                app.outline.window.toFront();
            });
            new Robot(config.getDevice()).waitForIdle();
            Thread.sleep(1000);
            var image=RegionPicker.capture(region);
            for(int y=0;y<image.getHeight();y++) for(int x=0;x<image.getWidth();x++){
                if(image.getRGB(x,y)!=Color.WHITE.getRGB())
                    throw new AssertionError("contamination "+region+" at "+x+","+y);
            }
            var strip=RegionPicker.capture(new Rectangle(region.x,region.y+region.height,region.width,9));
            boolean red=false;
            for(int y=0;y<strip.getHeight();y++) for(int x=0;x<strip.getWidth();x++)
                if(strip.getRGB(x,y)==CaptureFrame.RED.getRGB()) red=true;
            if(!red) throw new AssertionError("missing border "+region);
        }
        SwingUtilities.invokeAndWait(()->{app.outline.hide();panel.dispose();});
        System.out.println("6 clean captures with border "+b+" scale="+config.getDefaultTransform().getScaleX());
    }

    public static void main(String[] args){
        try {
            SwingUtilities.invokeAndWait(()->{app=new ScreenKo();app.mode.setSelectedIndex(0);});
            for(var device:GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices())
                check(device.getDefaultConfiguration());
        } catch(Throwable failure){failure.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
