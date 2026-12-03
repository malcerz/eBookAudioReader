package pl.malcerz.ebookaudioreader;
import org.json.JSONObject;
import java.net.URI;
import java.util.Locale;

final class UpdateManifest {
    static final String REPO="https://github.com/malcerz/eBookAudioReader";
    static final String LATEST=REPO+"/releases/latest/download/update.json";
    static final long MAX_APK=512L*1024*1024;
    final String name,url,sha256;
    final long code,size;
    UpdateManifest(String json,String packageName)throws Exception{
        JSONObject o=new JSONObject(json);
        if(o.getInt("schema")!=1||!packageName.equals(o.getString("packageName")))throw new IllegalArgumentException("Invalid update package");
        name=o.getString("versionName");code=o.getLong("versionCode");size=o.getLong("size");
        url=o.getString("url");sha256=o.getString("sha256").toLowerCase(Locale.ROOT);
        if(name.isBlank()||name.length()>64||code<=0||size<=0||size>MAX_APK||!sha256.matches("[0-9a-f]{64}")
            ||!url.matches(java.util.regex.Pattern.quote(REPO)+"/releases/download/v[0-9][A-Za-z0-9._-]{0,80}/eBookAudioReader-release\\.apk"))
            throw new IllegalArgumentException("Invalid update manifest");
    }
    static boolean trusted(URI uri){
        String host=uri.getHost();
        return "https".equalsIgnoreCase(uri.getScheme())&&uri.getUserInfo()==null&&(uri.getPort()==-1||uri.getPort()==443)
            &&host!=null&&(host.equalsIgnoreCase("github.com")||host.equalsIgnoreCase("release-assets.githubusercontent.com")
            ||host.equalsIgnoreCase("objects.githubusercontent.com"));
    }
}
