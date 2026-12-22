import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;

public class EngineSmoke {
    public static void main(String[] args) throws Exception {
        var engine = new ScreenKo.Engine();
        try {
            var frame = new BufferedImage(700, 90, BufferedImage.TYPE_INT_RGB);
            var g = frame.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 700, 90);
            g.setFont(new Font("Arial", Font.PLAIN, 42));
            g.setColor(Color.BLACK);
            g.drawString("Where is the train station?", 15, 60);
            g.dispose();
            var bytes = new ByteArrayOutputStream();
            ImageIO.write(frame, "png", bytes);
            var result = engine.run("eng", bytes.toByteArray());
            System.out.println(String.join(" -> ", result));
            if (!result[0].contains("station") || !result[1].matches(".*[가-힣].*")) throw new AssertionError();
        } finally { engine.close(); }
    }
}
