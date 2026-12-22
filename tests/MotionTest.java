import java.awt.*;
import javax.swing.*;

/** Exercise the real capture path with animation outside two text lines. */
public class MotionTest {
    static ScreenKo app;
    static final Rectangle area=new Rectangle(100,120,720,320);
    static final JLabel image=new JLabel();
    static Timer animation;
    static boolean digit;
    static int position;

    static void show(){
        JFrame window=new JFrame("ScreenKo motion QA");
        window.setUndecorated(true);
        window.setAlwaysOnTop(true);
        window.setBounds(area);
        image.setIcon(new ImageIcon(ResourceTest.sample(0,false,false)));
        window.setContentPane(image);
        window.setVisible(true);
        app=new ScreenKo();
        app.engine.setProfile("low",ScreenKo.Resource.ECO);
        animation=new Timer(85,e->{
            position=(position+1)%7;
            image.setIcon(new ImageIcon(ResourceTest.sample(position,digit,false)));
        });
    }

    static ScreenKo.Reading capture() throws Exception {
        return app.readStable(app.epoch,area,app.previous,"eng","low",ScreenKo.Resource.ECO);
    }
    public static void main(String[] args){
        try {
            SwingUtilities.invokeAndWait(MotionTest::show);
            Thread.sleep(500);
            var initial=capture();
            System.out.println("Initial "+initial.layout()+" TR="+app.engine.translationRequests);
            app.previous=initial.image();
            app.previousLayout=initial.layout();
            app.lastRead=ScreenKo.millis();
            ResourceTest.require(initial.layout().paragraphs().size()==2,"layout");
            SwingUtilities.invokeAndWait(animation::start);
            Thread.sleep(300);
            long before=app.engine.ocrRequests;
            for(int i=0;i<3;i++)ResourceTest.require(capture().layout()==null,"motion");
            System.out.println("Background-only extra OCR="+(app.engine.ocrRequests-before));
            ResourceTest.require(app.engine.ocrRequests==before,"background OCR");
            SwingUtilities.invokeAndWait(()->{
                animation.stop();
                image.setIcon(new ImageIcon(ResourceTest.sample(4,false,false)));
            });
            Thread.sleep(300);
            app.lastRead-=BackgroundMotion.REFRESH_MS;
            var scan=capture();
            System.out.println("Recheck "+scan.layout()+" TR="+app.engine.translationRequests);
            ResourceTest.require(scan.layout()!=null && app.engine.ocrRequests>before,"periodic scan");
            ResourceTest.require(app.engine.translationRequests==2,"cache on scan");
            app.lastRead=ScreenKo.millis();
            SwingUtilities.invokeAndWait(()->{digit=true;animation.start();});
            Thread.sleep(300);
            var changed=capture();
            System.out.println(changed.translation());
            ResourceTest.require(changed.source().contains("3") && app.engine.translationRequests==3,"number update");
            System.out.println("Motion tests passed");
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
        finally{if(app!=null)app.engine.close();}
        System.exit(0);
    }
}
