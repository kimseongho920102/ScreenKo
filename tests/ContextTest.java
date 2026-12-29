import java.util.List;
import java.util.concurrent.TimeUnit;
import javax.swing.SwingUtilities;

public class ContextTest {
    static void check(boolean ok,String why){if(!ok) throw new AssertionError(why);}
    static ScreenKo ui;
    static void buffer(){
        var c=new TranslationContext();
        for(int i=1;i<=5;i++) c.accept("q"+i,"a"+i,i);
        var src=TranslationContext.Mode.SOURCE;
        var dlg=TranslationContext.Mode.DIALOGUE;
        check(c.snapshot(src,6).reference("q6").equals("q3\nq4\nq5"),"three sources");
        check(c.snapshot(src,6).reference("q5").equals("q2\nq3\nq4"),"no self");
        c.accept("q5","new",7);
        c.accept("","",8);
        check(c.snapshot(dlg,9).reference("q6").equals("q3 => a3\nq4 => a4\nq5 => new"),"paired");
        check(c.snapshot(src,7+TranslationContext.EXPIRE_MS).reference("q6").isEmpty(),"expiry");
        c.accept("x"+"🙂".repeat(120),"번역",400000);
        check(c.snapshot(src,400001).reference("y").equals("🙂".repeat(120)),"code points");
        c.clear();
        check(c.snapshot(dlg,400002).reference("y").isEmpty(),"clear");
    }
    static void change(TranslationContext.Mode mode,int calls) throws Exception {
        SwingUtilities.invokeAndWait(()->{
            ui.strategy.setSelectedItem(mode);
            check(ui.busy,"retry started");
        });
        ui.worker.submit(()->{}).get(180,TimeUnit.SECONDS);
        SwingUtilities.invokeAndWait(()->{
            check(!ui.busy && ui.strategy.isEnabled() && !ui.running,"paused controls");
            check(ui.engine.ocrRequests==0 && ui.engine.translationRequests==calls,"request counts");
            check(ui.translated.getText().matches("(?s).*[가-힣].*"),ui.state.getText());
            System.out.println(mode+" "+ui.translated.getText());
        });
    }
    public static void main(String[] args){
        try{
            buffer();
            SwingUtilities.invokeAndWait(()->{
                for(String key:new String[]{"Button.font","CheckBox.font","ComboBox.font","Spinner.font","Label.font"})
                    javax.swing.UIManager.put(key,ScreenKo.font(14));
                ui=new ScreenKo();
                ui.device=new ScreenKo.Device("test",2);
                ui.quality.setSelectedIndex(1);
                check(!ui.strategy.isEnabled(),"low");
                ui.quality.setSelectedIndex(2);
                ui.language.setSelectedIndex(0);
                ui.strategy.setSelectedItem(TranslationContext.Mode.BASIC);
                ui.finishReading("We're in the baseball equipment room.","야구 장비실에 있어.");
                ui.finishReading("We need something to hit with.","칠 도구가 필요해.");
                ui.finishReading("Look over there.","저기 봐.");
                String now="I see a bat.";
                ui.finishReading(now,"테스트");
                ui.retryLayout=new OcrLayout(now,List.of(now),List.of());
                System.out.println("Window "+ui.frame.getSize());
            });
            change(TranslationContext.Mode.SOURCE,1);
            change(TranslationContext.Mode.DIALOGUE,2);
            change(TranslationContext.Mode.BASIC,3);
            change(TranslationContext.Mode.SOURCE,3);
            SwingUtilities.invokeAndWait(()->{
                int size=ui.history.size();
                ui.resetContext.doClick(0);
                check(ui.history.size()==size && ui.context.snapshot(ui.selectedStrategy(),ScreenKo.millis())
                        .reference("other").isEmpty(),"reset without history loss");
                ui.finishReading("test","테스트");
                ui.language.setSelectedIndex(1);
                check(ui.retryLayout==null && ui.context.snapshot(ui.selectedStrategy(),ScreenKo.millis())
                        .reference("other").isEmpty(),"language reset");
                ui.region=new java.awt.Rectangle(0,0,500,80);
                ui.finishReading("example","영역");
                ui.updateArea();
                check(ui.context.snapshot(ui.selectedStrategy(),ScreenKo.millis()).reference("other").isEmpty(),"area reset");
                ui.engine.close();
            });
            System.out.println("Context OK");
        }catch(Throwable e){e.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
