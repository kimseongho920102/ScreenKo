import java.util.regex.Pattern;

final class OcrText {
    // Keep scores, prices, identifiers and negative expressions on exact matching.
    private static final Pattern EXACT=Pattern.compile(
            "[\\p{N}零〇一二三四五六七八九十百千万億不無没沒有非未否别別勿莫]|ない|なく|ません|ぬ|ず|禁止|不可|"
            +"(?i:\\b(?:no|not|never|none|neither|nor|without|cannot|nothing|nobody)\\b|n['’]t\\b)");

    static boolean equivalent(String a,String b){
        if(a.equals(b)) return true;
        if(Math.min(a.length(),b.length())<12 || EXACT.matcher(a).find() || EXACT.matcher(b).find()) return false;
        String x=normalize(a), y=normalize(b);
        if(x.equals(y)) return true;
        if(x.length()!=y.length() || x.length()<20) return false;
        // Only allow one capital I / lowercase l OCR substitution inside a lowercase word.
        int changes=0;
        for(int i=0;i<x.length();i++){
            char p=x.charAt(i),q=y.charAt(i);
            if(p==q) continue;
            if(++changes>1 || i==0 || i==x.length()-1 || !(p=='I' && q=='l' || p=='l' && q=='I')
                    || !asciiLower(x.charAt(i-1)) || !asciiLower(x.charAt(i+1))) return false;
        }
        return true;
    }

    private static boolean asciiLower(char c){return c>='a' && c<='z';}
    private static final Pattern SPACES=Pattern.compile("[ \\t　]+");
    private static final Pattern PUNCT=Pattern.compile(" +(?=[,.?!、。])");
    private static final Pattern CJK=Pattern.compile("(?<=[\\p{IsHan}ぁ-ヿ]) +(?=[\\p{IsHan}ぁ-ヿ])");
    private static String normalize(String text){
        String s=SPACES.matcher(text.strip().replace('，',',').replace('？','?').replace('！','!')).replaceAll(" ");
        return CJK.matcher(PUNCT.matcher(s).replaceAll("")).replaceAll("");
    }
}
