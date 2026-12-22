import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.BitSet;
import java.util.List;

/** Short-lived motion evidence. Never mask a known text line or a newly static tile. */
final class BackgroundMotion {
    static final int REFRESH_MS=30000;
    private static final int TILE=24;
    private final int width, height, columns;
    private final BufferedImage reference;
    private final BitSet text=new BitSet(), changed=new BitSet(), moving=new BitSet(), twice=new BitSet();
    private boolean eligible=true;

    BackgroundMotion(BufferedImage reference, List<Rectangle> boxes){
        this.reference=reference;
        width=reference.getWidth();
        height=reference.getHeight();
        columns=(width+TILE-1)/TILE;
        for(Rectangle b:boxes){
            int margin=Math.max(6,b.height/2);
            int left=Math.max(0,b.x-margin)/TILE;
            int right=Math.min(width-1,b.x+b.width+margin)/TILE;
            for(int y=Math.max(0,b.y-margin)/TILE;y<=(Math.min(height-1,b.y+b.height+margin))/TILE;y++)
                text.set(y*columns+left,y*columns+right+1);
        }
        eligible=!text.isEmpty();
    }

    void observe(BufferedImage a,BufferedImage b){
        if(!eligible) return;
        if(a.getType()!=BufferedImage.TYPE_INT_RGB || b.getType()!=a.getType()
                || b.getWidth()!=width || b.getHeight()!=height){eligible=false;return;}
        int[] p=((DataBufferInt)a.getRaster().getDataBuffer()).getData();
        int[] q=((DataBufferInt)b.getRaster().getDataBuffer()).getData();
        if(p.length!=width*height || q.length!=p.length){eligible=false;return;}
        var active=new BitSet();
        for(int i=0;i<p.length;i++){
            int x=p[i], y=q[i];
            if(x==y) continue;
            int tile=(i/width/TILE)*columns+(i%width/TILE);
            if(text.get(tile)){eligible=false;return;}
            // Outside the OCR boxes, tolerate very small per-channel fluctuations.
            if(Math.abs((x&255)-(y&255))<=6 && Math.abs((x>>8&255)-(y>>8&255))<=6
                    && Math.abs((x>>16&255)-(y>>16&255))<=6) continue;
            active.set(tile);
        }
        changed.or(active);
        if(a!=reference){
            // Count movement between recent samples, not the difference from the last OCR.
            var repeated=(BitSet)active.clone();
            repeated.and(moving);
            twice.or(repeated);
            moving.or(active);
        }
        // A scene transition should always be read.
        if(changed.cardinality()*3>columns*((height+TILE-1)/TILE)) eligible=false;
    }

    boolean backgroundOnly(BufferedImage latest){
        if(!eligible) return false;
        for(int tile=changed.nextSetBit(0);tile>=0;tile=changed.nextSetBit(tile+1)){
            if(!twice.get(tile) && !sameStructure(latest,tile)) return false;
        }
        return true;
    }

    // Compare local contrast after a small uniform brightness shift. Any new
    // edge or colour change should trigger a full scan even far from old text.
    private boolean sameStructure(BufferedImage latest,int tile){
        int[] p=((DataBufferInt)reference.getRaster().getDataBuffer()).getData();
        int[] q=((DataBufferInt)latest.getRaster().getDataBuffer()).getData();
        int left=tile%columns*TILE, top=tile/columns*TILE;
        int min=18,max=-18;
        for(int y=top;y<Math.min(height,top+TILE);y++){
            for(int x=left;x<Math.min(width,left+TILE);x++){
                int i=y*width+x;
                for(int shift=0;shift<=16;shift+=8){
                    int delta=(p[i]>>shift&255)-(q[i]>>shift&255);
                    if(Math.abs(delta)>18) return false;
                    min=Math.min(min,delta);
                    max=Math.max(max,delta);
                    if(max-min>6) return false;
                }
            }
        }
        return true;
    }
}
