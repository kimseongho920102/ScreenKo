import java.util.ArrayList;

// Accessed only on Swing's event thread. No images, files or preferences.
final class TranslationHistory {
    record Entry(String source, String translation, int language) {}
    static final int LIMIT = 50;
    private final ArrayList<Entry> entries = new ArrayList<>(LIMIT);
    private long newest, selected, viewedAt;

    boolean live() { return selected == 0; }
    int size() { return entries.size(); }
    int position() { return live() ? size() : (int)Math.max(0, size() - (newest - selected)); }
    long unread() { return live() ? 0 : newest - viewedAt; }
    Entry latest() { return entries.isEmpty() ? null : entries.getLast(); }
    Entry current() { return position()==0 ? null : entries.get(position()-1); }

    void add(Entry entry) {
        if(entry.source().isBlank() || entry.translation().isBlank() || entry.equals(latest())) return;
        if(size()==LIMIT) entries.removeFirst();
        entries.add(entry);
        newest++;
    }

    // Position zero means the text still on screen has left the rolling history.
    void select(int position) {
        if(position<1 || position>size()) return;
        if(live()) viewedAt=newest;
        selected=newest-size()+position;
    }
    void follow() { selected=0; }
}
