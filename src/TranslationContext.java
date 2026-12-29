import java.util.ArrayDeque;
import java.util.List;

/** Only completed readings enter this buffer. The worker receives an immutable snapshot. */
final class TranslationContext {
    enum Mode {
        BASIC("기본 번역","현재 원문만 번역합니다."),
        SOURCE("문맥 중심 (실험적)","직전 원문 3건을 참고해 단어의 뜻과 이름을 파악합니다."),
        DIALOGUE("대화 중심 (실험적)","직전 원문과 번역 3쌍을 참고해 말투와 대화 흐름을 파악합니다.");
        final String label, hint;
        Mode(String label,String hint){this.label=label;this.hint=hint;}
        public String toString(){return label;}
    }
    static final long EXPIRE_MS=300_000;
    record Turn(String source,String translation) {}
    record Snapshot(Mode mode,List<Turn> turns) {
        String reference(String current) {
            if(mode==Mode.BASIC) return "";
            var lines=new ArrayDeque<String>();
            for(var turn:turns.reversed()){
                if(OcrText.equivalent(turn.source(),current)) continue;
                String line=tail(turn.source());
                if(mode==Mode.DIALOGUE) line+=" => "+tail(turn.translation());
                lines.addFirst(line);
                if(lines.size()==3) break;
            }
            return String.join("\n",lines);
        }
    }
    static final Snapshot BASIC=new Snapshot(Mode.BASIC,List.of());
    private final ArrayDeque<Turn> turns=new ArrayDeque<>();
    private long last;
    private static String tail(String text){
        String line=text.replaceAll("\\s+"," ").strip();
        int n=line.codePointCount(0,line.length());
        return n<=120 ? line : line.substring(line.offsetByCodePoints(0,n-120));
    }
    void clear(){turns.clear();}
    void expire(long now){if(now-last>=EXPIRE_MS) clear();}
    void accept(String source,String result,long now){
        if(source.isBlank() || result.isBlank()) return;
        expire(now);
        if(!turns.isEmpty() && OcrText.equivalent(turns.getLast().source(),source)) turns.removeLast();
        turns.addLast(new Turn(source,result));
        if(turns.size()>4) turns.removeFirst(); // Current reading plus its three predecessors.
        last=now;
    }
    Snapshot snapshot(Mode mode,long now){
        expire(now);
        return mode==Mode.BASIC ? BASIC : new Snapshot(mode,List.copyOf(turns));
    }
}
