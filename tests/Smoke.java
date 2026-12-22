import java.awt.*;
import java.io.IOException;
import javax.swing.*;
import java.util.Arrays;
public class Smoke {
    public static void main(String[] args) throws Exception {
        if (ScreenKo.nextDelay(5000, 1340)!=3660 || ScreenKo.nextDelay(5000, 5000)!=0
                || ScreenKo.nextDelay(5000, 7300)!=0) throw new AssertionError("cadence");
        String intel = "  Vulkan0: Intel(R) Iris(R) Xe Graphics (16232 MiB, 15464 MiB free)";
        String nvidia = "  Vulkan1: NVIDIA GeForce RTX 4070 (12288 MiB, 9500 MiB free)";
        if (ScreenKo.selectDevice("").level()!=1 || ScreenKo.selectDevice(intel).level()!=2
                || ScreenKo.selectDevice(intel+"\n"+nvidia).level()!=3
                || ScreenKo.selectDevice(nvidia.replace("9500","2800")).level()!=1)
            throw new AssertionError("GPU selection");
        System.out.println(ScreenKo.detectDevice());
        if (!Arrays.equals(ScreenKo.Engine.decode("OK  "),new String[]{"",""})) throw new AssertionError();
        if (!Arrays.equals(ScreenKo.Engine.decode("OK SGk= 7JWI64WV"),new String[]{"Hi","안녕"})) throw new AssertionError();
        try { ScreenKo.Engine.decode("ERR YmFk"); throw new AssertionError(); }
        catch (IOException e) { if (!"bad".equals(e.getMessage())) throw e; }
        SwingUtilities.invokeAndWait(() -> {
            ScreenKo ui = new ScreenKo();
            try {
                ui.frame.pack();
                ui.frame.setSize(690,510);
                ui.frame.validate();
                if (!ui.seconds.getValue().equals(5) || ui.language.getItemCount()!=4
                        || ui.timer.isRepeats() || ui.quality.getItemCount()!=4) throw new AssertionError();
                ui.device = ScreenKo.selectDevice(intel);
                for (var policy:ScreenKo.Resource.values()) {
                    ui.resources.setSelectedItem(policy);
                    if(ui.selectedLevel()!=2) throw new AssertionError("resource changed model");
                    boolean standard=policy==ScreenKo.Resource.STANDARD;
                    if(ui.idle.getInitialDelay()!=(standard?180000:45000)) throw new AssertionError("idle");
                    ui.running=true;
                    ui.schedule(System.nanoTime()-8000000000L);
                    if(ui.timer.getInitialDelay()!=(standard?0:2000)) throw new AssertionError("rest");
                    ui.timer.stop();
                    ui.running=false;
                }
                ui.seconds.setValue(60);
                if(ui.idle.getInitialDelay()!=120000) throw new AssertionError("long interval");
                ui.seconds.setValue(5);
                for (int i=0; i<4; i++) {
                    ui.quality.setSelectedIndex(i);
                    if (ui.selectedLevel()!=(i==0 ? 2 : i)) throw new AssertionError();
                }
                ui.frame.setVisible(true);
                ui.region = ui.frame.getBounds();
                ui.capture();
                if (ui.busy || !ui.state.getText().contains("겹칩니다")) throw new AssertionError();
                ui.stop();
                if (ui.timer.isRunning() || !ui.language.isEnabled()) throw new AssertionError();
                System.out.println("Button bounds " + ui.start.getBounds());
                System.out.println("Smoke tests passed");
            } finally { ui.frame.dispose(); }
        });
    }
}
