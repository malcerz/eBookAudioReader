package pl.malcerz.ebookaudioreader;
import org.junit.Test;
import static org.junit.Assert.*;
import java.net.URI;
import org.json.JSONObject;

public class UpdateManifestTest {
    private JSONObject valid()throws Exception{
        return new JSONObject().put("schema",1).put("packageName","pl.malcerz.ebookaudioreader")
            .put("versionName","1.0.5").put("versionCode",1032).put("size",1000)
            .put("sha256","a".repeat(64)).put("url",UpdateManifest.REPO+"/releases/download/v1.0.5-build-32/eBookAudioReader-release.apk");
    }
    @Test public void acceptsValid()throws Exception{assertEquals(1032,new UpdateManifest(valid().toString(),"pl.malcerz.ebookaudioreader").code);}
    @Test(expected=IllegalArgumentException.class)public void rejectsOtherRepository()throws Exception{
        new UpdateManifest(valid().put("url","https://github.com/other/repo/releases/download/v1.0.5/eBookAudioReader-release.apk").toString(),"pl.malcerz.ebookaudioreader");
    }
    @Test(expected=IllegalArgumentException.class)public void rejectsWrongPackage()throws Exception{
        new UpdateManifest(valid().put("packageName","other").toString(),"pl.malcerz.ebookaudioreader");
    }
    @Test(expected=IllegalArgumentException.class)public void rejectsBadHash()throws Exception{
        new UpdateManifest(valid().put("sha256","abc").toString(),"pl.malcerz.ebookaudioreader");
    }
    @Test public void onlyTrustedHttpsRedirects()throws Exception{
        assertTrue(UpdateManifest.trusted(new URI("https://release-assets.githubusercontent.com/file")));
        assertFalse(UpdateManifest.trusted(new URI("http://github.com/file")));
        assertFalse(UpdateManifest.trusted(new URI("https://github.com.evil.example/file")));
        assertFalse(UpdateManifest.trusted(new URI("https://github.com:1234/file")));
    }
}
