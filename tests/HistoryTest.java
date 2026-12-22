import java.nio.file.*;
import javax.swing.*;

public class HistoryTest {
    static void check(boolean ok,String reason) {
        if(!ok) throw new AssertionError(reason);
    }
    static void pair(ScreenKo ui,int n) {
        check(ui.original.getText().equals("question-"+n) && ui.translated.getText().equals("답변-"+n),"pair "+n);
    }
    static void finish(ScreenKo ui,int n) {
        ui.finishReading("question-"+n,"답변-"+n);
    }
    static void test() throws Exception {
        ScreenKo ui=new ScreenKo();
        ui.readSettings();
        check(ui.history.size()==0 && ui.translated.getText().isEmpty(),"fresh session");
        ui.loaded=true;
        ui.save();
        var before=new java.util.Properties();
        try(var in=Files.newInputStream(ui.settings)){before.load(in);}
        finish(ui,1);
        finish(ui,1);
        ui.finishReading("","");
        check(ui.history.size()==1,"blank or duplicate");
        pair(ui,1);
        ui.startPreview("question-2","");
        ui.appendPreview("답");
        ui.output.back.doClick(0);
        pair(ui,1);
        ui.appendPreview("변-2");
        pair(ui,1);
        ui.output.latest.doClick(0);
        pair(ui,2);
        ui.output.back.doClick(0);
        finish(ui,2);
        finish(ui,3);
        check(ui.history.unread()==2 && ui.output.unread.getText().contains("2"),"new count");
        pair(ui,1);
        ui.source.forward.doClick(0);
        pair(ui,2);
        ui.output.forward.doClick(0);
        check(ui.history.live(),"next to live");
        pair(ui,3);
        ui.startPreview("partial","not saved");
        ui.discardPreview();
        pair(ui,3);
        ui.compact.setSelected(true);
        ui.output.apply();
        check(!ui.output.footer.isVisible(),"compact");
        ui.output.frame.getRootPane().getActionMap().get("LEFT").actionPerformed(null);
        check(ui.output.footer.isVisible(),"compact back");
        for(int n=4;n<=51;n++)finish(ui,n);
        check(ui.history.size()==50 && ui.history.position()==1,"limit");
        pair(ui,2);
        finish(ui,52);
        check(ui.history.size()==50 && ui.history.position()==0 && !ui.output.back.isEnabled(),"expired");
        pair(ui,2);
        ui.output.forward.doClick(0);
        pair(ui,3);
        ui.output.latest.doClick(0);
        pair(ui,52);
        ui.region=new java.awt.Rectangle(10,10,400,50);
        ui.updateArea();
        check(ui.original.getText().isEmpty(),"different area");
        ui.source.back.doClick(0);
        pair(ui,52);
        ui.source.latest.doClick(0);
        finish(ui,53);
        ui.finishReading("blank output","");
        pair(ui,53);
        ui.compact.setSelected(false);
        ui.save();
        var after=new java.util.Properties();
        try(var in=Files.newInputStream(ui.settings)){after.load(in);}
        check(before.equals(after),"history changed persisted settings");
        try(var files=Files.list(ScreenKo.HOME)){
            check(files.allMatch(p->p.equals(ui.settings) || Files.isDirectory(p)),"unexpected saved data");
        }
        check(ui.engine.translationRequests==0,"navigation requested translation");
        System.out.println("History OK: sync, streaming, freeze, duplicates, empty OCR, 50-item limit, settings");
    }
    public static void main(String[] args) throws Exception {
        try{
            SwingUtilities.invokeAndWait(()->{
                try{test();}catch(Exception e){throw new RuntimeException(e);}
            });
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
