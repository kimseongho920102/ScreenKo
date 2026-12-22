import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

record OcrLayout(String source, List<String> paragraphs, List<Rectangle> boxes) {
    static OcrLayout parse(String[] reply) {
        String text=reply[0];
        String[] fields=reply[1].split(";",-1);
        var boxes=new ArrayList<Rectangle>();
        for(int i=1;i<fields.length;i++){
            String[] xy=fields[i].split(",");
            int x=Integer.parseInt(xy[0]), y=Integer.parseInt(xy[1]);
            int w=Integer.parseInt(xy[2])-x, h=Integer.parseInt(xy[3])-y;
            if(w>0 && h>0) boxes.add(new Rectangle(x,y,w,h));
        }
        var parts=new ArrayList<String>();
        int start=0, line=0, pos=-1;
        if(!fields[0].isEmpty()) for(String field:fields[0].split(",")){
            int boundary=Integer.parseInt(field);
            while(line<boundary){
                pos=text.indexOf('\n',pos+1);
                if(pos<0) return new OcrLayout(text,List.of(text),boxes);
                line++;
            }
            parts.add(text.substring(start,pos));
            start=pos+1;
        }
        parts.add(text.substring(start));
        return new OcrLayout(text,parts,boxes);
    }
}
