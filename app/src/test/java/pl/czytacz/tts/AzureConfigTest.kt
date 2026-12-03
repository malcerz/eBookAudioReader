package pl.czytacz.tts
import org.junit.Test
import org.junit.Assert.*
class AzureConfigTest {
    @Test fun xmlEscapesText(){
        val xml=AzureConfig.ssml("A < B & \"C\"", "pl-PL-MarekNeural",1.25f,1f)
        assertTrue(xml.contains("A &lt; B &amp; &quot;C&quot;"))
        assertTrue(xml.contains("rate='25%'"))
    }
    @Test(expected=IllegalArgumentException::class) fun regionRejectsHostInjection(){AzureConfig.region("evil.com/path")}
    @Test(expected=IllegalArgumentException::class) fun unknownVoiceRejected(){AzureConfig.ssml("test","unknown",1f,1f)}
}
