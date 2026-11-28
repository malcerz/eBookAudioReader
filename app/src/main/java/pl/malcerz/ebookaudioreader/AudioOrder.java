package pl.malcerz.ebookaudioreader;
import java.util.Locale;
final class AudioOrder {
    private AudioOrder(){}
    static boolean supported(String name,String mime){
        String n=name.toLowerCase(Locale.ROOT);
        return (mime!=null&&mime.startsWith("audio/"))||n.matches(".*\\.(mp3|m4a|m4b|aac|ogg|opus|flac|wav|mp4|amr)$");
    }
    static int compare(String a,String b){
        int i=0,j=0;
        while(i<a.length()&&j<b.length()){
            char x=Character.toLowerCase(a.charAt(i)),y=Character.toLowerCase(b.charAt(j));
            if(x>='0'&&x<='9'&&y>='0'&&y<='9'){
                int ae=i,be=j;
                while(ae<a.length()&&a.charAt(ae)>='0'&&a.charAt(ae)<='9')ae++;
                while(be<b.length()&&b.charAt(be)>='0'&&b.charAt(be)<='9')be++;
                int az=i,bz=j;while(az<ae-1&&a.charAt(az)=='0')az++;while(bz<be-1&&b.charAt(bz)=='0')bz++;
                int c=Integer.compare(ae-az,be-bz);if(c!=0)return c;
                c=a.substring(az,ae).compareTo(b.substring(bz,be));if(c!=0)return c;
                i=ae;j=be;continue;
            }
            if(x!=y)return Character.compare(x,y);i++;j++;
        }
        int c=Integer.compare(a.length()-i,b.length()-j);return c!=0?c:a.compareTo(b);
    }
}
