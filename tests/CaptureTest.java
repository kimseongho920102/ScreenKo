import java.awt.*;
import javax.swing.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;

public class CaptureTest {
    static final Rectangle region=new Rectangle(120,165,480,85);
    static final AtomicReference<ScreenKo> instance=new AtomicReference<>();
    static final CountDownLatch translated=new CountDownLatch(1);
    static final CountDownLatch unchanged=new CountDownLatch(1);
    static final JFrame sample=new JFrame("ScreenKo test");
    public static void main(String[] args)throws Exception {
        try {
            SwingUtilities.invokeAndWait(()->{
                sample.setUndecorated(true);
                sample.setAlwaysOnTop(true);
                sample.setBounds(80,110,600,210);
                var panel=new JPanel(null);
                panel.setBackground(Color.WHITE);
                var label=new JLabel("Where is the train station?");
                label.setBounds(58,60,460,65);
                label.setFont(new Font("Arial",Font.PLAIN,30));
                label.setForeground(Color.BLACK);
                panel.add(label);sample.setContentPane(panel);
                sample.setVisible(true);
                var app=new ScreenKo();
                instance.set(app);
                app.device=new ScreenKo.Device("Test",1);
                app.quality.setSelectedIndex(1);
                app.language.setSelectedIndex(0);
                app.seconds.setValue(1);
                app.idle.setInitialDelay(1500);
                app.region=new Rectangle(region);
                app.mode.setSelectedIndex(0);
                app.outline.refresh();
                app.state.addPropertyChangeListener("text",e->{
                    String text=app.state.getText();
                    System.out.println(text);
                    if(text.contains("번역 완료"))translated.countDown();
                    if(text.contains("화면 변화 없음"))unchanged.countDown();
                });
            });
            Thread.sleep(600);
            var pic=RegionPicker.capture(region);
            for(int x=0;x<pic.getWidth();x++) for(int y=0;y<pic.getHeight();y++){
                int color=pic.getRGB(x,y);
                if(color==CaptureFrame.RED.getRGB() || ((x<3 || x>=pic.getWidth()-3 || y<3 || y>=pic.getHeight()-3) && color!=Color.WHITE.getRGB())) throw new AssertionError("border: "+x+","+y+" "+Integer.toHexString(color));
            }
            var app=instance.get();
            SwingUtilities.invokeAndWait(app::toggle);
            if(!translated.await(35,TimeUnit.SECONDS))throw new AssertionError("no translation");
            if(!unchanged.await(8,TimeUnit.SECONDS))throw new AssertionError("no skip");
            Thread.sleep(2400);
            SwingUtilities.invokeAndWait(()->{
                if(app.engine.p!=null) throw new AssertionError("idle process retained");
                if(!app.original.getText().contains("station"))throw new AssertionError(app.original.getText());
                System.out.println(app.translated.getText());
                app.stop();
            });
            System.out.println("Capture, translation, duplicate and idle tests passed");
        } catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}

