import java.nio.file.*;
import java.nio.charset.StandardCharsets;
public class ScreenSample {
    public static void main(String[] args) throws Exception {
        var engine = new ScreenKo.Engine();
        long start = System.nanoTime();
        StringBuilder tokens = new StringBuilder();
        try {
            var result = engine.run("jpn", Files.readAllBytes(Path.of(System.getenv("SAMPLE"))), (source, token) -> {
                if(source != null || tokens.isEmpty())
                    System.out.println((source != null ? "OCR " : "First token ") + (System.nanoTime()-start)/1e9);
                if(token != null) tokens.append(token);
            });
            System.out.println("Total " + (System.nanoTime()-start)/1e9);
            if(!result[0].contains("嘘と判定") || !result[1].contains("거짓") || !tokens.toString().strip().equals(result[1]))
                throw new AssertionError(result[1]);
            Files.writeString(Path.of("../../results/translation.txt"),result[1], StandardCharsets.UTF_8);
        } finally { engine.close(); }
    }
}
