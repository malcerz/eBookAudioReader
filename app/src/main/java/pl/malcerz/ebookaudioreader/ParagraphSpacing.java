package pl.malcerz.ebookaudioreader;
final class ParagraphSpacing {
    private ParagraphSpacing(){}
    static float extra(float lineStep){return lineStep*.1f;}
    // Consume a paragraph separator including any blank lines; never change text offsets.
    static int skip(String text,int pos,int limit){
        int end=Math.min(text.length(),limit);
        while(pos<end){
            char c=text.charAt(pos);
            if(c!='\n'&&c!='\r'&&c!=' '&&c!='\t')break;
            pos++;
        }
        return pos;
    }
}
