import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.swing.*;

public class ResourceTest {
    static void require(boolean condition,String message){
        if(!condition) throw new AssertionError(message);
    }
    static BufferedImage sample(int offset,boolean digit,boolean newLine){
        var image=new BufferedImage(720,320,BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0,0,720,320);
        g.setColor(Color.BLACK);
        g.setFont(new Font("Arial",Font.PLAIN,31));
        g.drawString("Where is the train station?",35,160);
        g.drawString(digit ? "I need 3 tickets." : "I need 2 tickets.",35,260);
        if(newLine)g.drawString("Hello",40,60);
        // A low-contrast moving patch, distinct from a standalone capital I.
        g.setColor(new Color(200,210,215));
        g.fillOval(530+offset,49,11,11);
        g.dispose();
        return image;
    }
    static void matching(){
        require(OcrText.equivalent("Where is the train station?","Where  is the train station ?"),"space");
        require(OcrText.equivalent("Please follow the yellow line.","Please folIow the yellow line."),"glyph");
        require(OcrText.equivalent("こちらが本日のおすすめです！","こちらが本日のおすすめです!"),"full width");
        for(String[] pair:new String[][]{
                {"I need 2 tickets.","I need 3 tickets."},{"Go!","Go ?"},
                {"今日は学校に行きます。","今日は学校に行きません。"},
                {"You can enter the room.","You cannot enter the room."},
                {"Please do not leave.","Please do  not leave."},
                {"我今天可以去火车站吗？","我今天不可以去火车站吗？"},
                {"The train goes east.","The train goes west."}}){
            require(!OcrText.equivalent(pair[0],pair[1]),"false match "+pair[0]);
        }
        var parsed=OcrLayout.parse(new String[]{"a\nb\nc\nd","2,3;25,50,200,90"});
        require(parsed.paragraphs().equals(List.of("a\nb","c","d")),"context");
    }
    static void motion(OcrLayout layout){
        var start=sample(0,false,false);
        var background=new BackgroundMotion(start,layout.boxes());
        var prev=start;
        for(int i=1;i<=4;i++){
            var next=sample(i,false,false);
            background.observe(prev,next);
            prev=next;
        }
        require(background.backgroundOnly(prev),"moving background");
        background.observe(prev,sample(5,true,false));
        require(!background.backgroundOnly(prev),"digit on text line");
        var other=new BackgroundMotion(start,layout.boxes());
        other.observe(start,sample(1,false,true));
        for(int i=1;i<=3;i++)other.observe(sample(i,false,true),sample(i+1,false,true));
        require(!other.backgroundOnly(sample(4,false,true)),"new text elsewhere");
        var shade=new BackgroundMotion(start,layout.boxes());
        var shifted=sample(0,false,false);
        var g=shifted.createGraphics();
        g.setColor(new Color(240,240,240));
        g.fillRect(48,48,24,24);
        g.dispose();
        shade.observe(start,shifted);
        require(shade.backgroundOnly(shifted),"uniform shift");
        shifted.setRGB(55,55,Color.BLACK.getRGB());
        require(!shade.backgroundOnly(shifted),"new edge");
    }
    public static void main(String[] args){
        try {
            matching();
            var ref=new java.util.concurrent.atomic.AtomicReference<ScreenKo>();
            SwingUtilities.invokeAndWait(()->ref.set(new ScreenKo()));
            ScreenKo app=ref.get();
            var engine=app.engine;
            try {
                engine.setProfile("low",ScreenKo.Resource.ECO);
                var first=engine.recognize("eng",sample(0,false,false));
                System.out.println(first);
                require(first.paragraphs().size()==2 && first.boxes().size()>=2,"OCR layout");
                motion(first);
                String before=app.translateParts(0,first,"eng","low");
                require(engine.translationRequests==2,"two initial blocks");
                engine.close();
                var next=engine.recognize("eng",sample(0,true,false));
                String after=app.translateParts(0,next,"eng","low");
                System.out.println(before+" -> "+after);
                require(engine.translationRequests==3 && !before.equals(after),"changed block");
                var jitter=new OcrLayout("Where  is the train station ?",List.of("Where  is the train station ?"),List.of());
                require(app.translateParts(0,jitter,"eng","low").equals(before.split("\n")[0]),"similar reuse");
                require(engine.translationRequests==3,"redundant request");
                require(app.cachedText(new ScreenKo.TranslationKey("normal","eng",first.paragraphs().getFirst()))==null,"model key");
                require(app.cachedText(new ScreenKo.TranslationKey("low","jpn",first.paragraphs().getFirst()))==null,"language key");
                System.out.println("Resource tests passed, translation calls 2 + 1 + 0");
            } finally {engine.close();}
        } catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
