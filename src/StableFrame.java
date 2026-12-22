import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** Compare consecutive captures without encoding them or running OCR. Worker thread only. */
final class StableFrame {
    static final int SAMPLE_MS=200, QUIET_MS=600, LIMIT_MS=3000;
    private BufferedImage image;
    private long changed;
    private Rectangle possibleCaret, blinking;

    StableFrame(BufferedImage first, long now) {
        image=first;
        changed=now;
    }

    BufferedImage image(){ return image; }

    boolean observe(BufferedImage next, long now) {
        if(!ScreenKo.identical(image,next)){
            Rectangle line=caret(image,next);
            if(line!=null && line.equals(possibleCaret)){
                blinking=line;
            } else {
                // A single thin change might be a letter or a digit. Require a repeat.
                changed=now;
                blinking=null;
            }
            possibleCaret=line;
            image=next;
        }
        return now-changed>=QUIET_MS;
    }

    boolean matches(BufferedImage other) {
        return ScreenKo.identical(image,other) || (blinking!=null && blinking.equals(caret(image,other)));
    }

    // A blinking insertion caret changes only a narrow, nearly solid vertical strip.
    // Abort at the first wider change, even on very large frames.
    static Rectangle caret(BufferedImage a, BufferedImage b) {
        if(b==null || a.getWidth()!=b.getWidth() || a.getHeight()!=b.getHeight()
                || a.getType()!=BufferedImage.TYPE_INT_RGB || b.getType()!=a.getType()) return null;
        int w=a.getWidth(), h=a.getHeight();
        int[] p=((DataBufferInt)a.getRaster().getDataBuffer()).getData();
        int[] q=((DataBufferInt)b.getRaster().getDataBuffer()).getData();
        if(p.length!=w*h || q.length!=p.length) return null;
        int left=w,right=-1,top=h,bottom=-1,count=0;
        for(int i=0;i<p.length;i++){
            if(p[i]==q[i]) continue;
            int x=i%w,y=i/w;
            left=Math.min(left,x);
            right=Math.max(right,x);
            top=Math.min(top,y);
            bottom=y;
            if(right-left>=3 || bottom-top>=72) return null;
            count++;
        }
        int width=right-left+1,height=bottom-top+1;
        return height>=8 && count*5>=width*height*4 ? new Rectangle(left,top,width,height) : null;
    }
}
