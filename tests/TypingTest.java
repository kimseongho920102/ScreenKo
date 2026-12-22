import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.concurrent.*;
import javax.swing.*;

public class TypingTest {
    static final String LINE="Where is the train station?";
    static final CountDownLatch waiting=new CountDownLatch(1), done=new CountDownLatch(1);
    static ScreenKo app;
    static int requests;
    static JLabel text;
    static Timer blink;
    static void require(boolean ok,String detail){if(!ok)throw new AssertionError(detail);}

    static BufferedImage line(int width,int x){
        var image=new BufferedImage(450,85,BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(x,15,width,24);
        g.dispose();
        return image;
    }
    static void synthetic(){
        var blank=line(0,0);
        var cursor=line(2,120);
        var frame=new StableFrame(blank,0);
        require(!frame.observe(cursor,200),"single change");
        require(!frame.matches(blank),"single narrow letter ignored");
        require(!frame.observe(blank,600),"early");
        require(frame.observe(cursor,1000) && frame.matches(blank),"blinking cursor");
        require(!frame.observe(line(2,121),1200),"moved caret");
        require(!frame.observe(line(6,130),1600),"new character");
        require(!frame.observe(line(6,130),2000),"early confirmation");
        require(frame.observe(line(6,130),2200),"stable");
        var digit=line(8,80);
        digit.setRGB(81,20,0);
        require(!frame.observe(digit,2400) && !frame.matches(line(8,80)),"single pixel");
    }
    static void open(){
        var window=new JFrame("ScreenKo typing QA");
        window.setUndecorated(true);
        window.setAlwaysOnTop(true);
        window.setBounds(80,110,600,210);
        var panel=new JPanel(null);
        panel.setBackground(Color.WHITE);
        text=new JLabel("Where");
        text.setBounds(58,60,430,65);
        text.setFont(new Font("Arial",Font.PLAIN,30));
        text.setForeground(Color.BLACK);
        panel.add(text);
        var caret=new JPanel();
        caret.setBounds(492,80,2,25);
        caret.setBackground(Color.BLACK);
        caret.setVisible(false);
        panel.add(caret);
        window.setContentPane(panel);
        window.setVisible(true);
        blink=new Timer(400,e->caret.setVisible(!caret.isVisible()));
        app=new ScreenKo();
        app.device=new ScreenKo.Device("QA",1);
        app.quality.setSelectedIndex(1);
        app.resources.setSelectedItem(ScreenKo.Resource.ECO);
        app.language.setSelectedIndex(0);
        app.seconds.setValue(1);
        app.region=new Rectangle(120,165,480,85);
        app.state.addPropertyChangeListener("text",e->{
            String message=app.state.getText();
            System.out.println(message);
            if(message.contains("안정화")) waiting.countDown();
            if(message.startsWith("번역 중"))requests++;
            if(message.contains("번역 완료"))done.countDown();
        });
    }
    public static void main(String[] args){
        try {
            boolean slow=args.length>0 && args[0].equals("slow");
            synthetic();
            SwingUtilities.invokeAndWait(TypingTest::open);
            Thread.sleep(500);
            SwingUtilities.invokeAndWait(app::toggle);
            require(waiting.await(5,TimeUnit.SECONDS),"no wait");
            for(int i=7;i<=LINE.length();i+=slow ? 1 : 2){
                Thread.sleep(slow ? 235 : 140);
                String part=LINE.substring(0,i);
                SwingUtilities.invokeAndWait(()->text.setText(part));
            }
            SwingUtilities.invokeAndWait(()->{
                if(!slow) require(app.engine.p==null,"engine started mid-typing");
                require(requests==0,"partial translation");
                text.setText(LINE);
                blink.start();
            });
            require(done.await(60,TimeUnit.SECONDS),"no final translation");
            Thread.sleep(5500);
            SwingUtilities.invokeAndWait(()->{
                blink.stop();
                System.out.println(app.original.getText()+" -> "+app.translated.getText());
                System.out.println("OCR="+app.engine.ocrRequests+" TR="+app.engine.translationRequests);
                require(requests==1 && app.original.getText().contains("station"),"partial or duplicate");
                require(app.engine.translationRequests==1,"duplicate engine call");
                require(app.translations.size()==1,"cache");
                app.stop();
            });
            System.out.println("Typing and blink tests passed");
        } catch(Throwable e){e.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
