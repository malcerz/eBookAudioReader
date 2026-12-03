package pl.czytacz.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import pl.czytacz.CzytaczApp
import pl.czytacz.tts.*
import pl.malcerz.ebookaudioreader.UiLanguage.tr
import kotlinx.coroutines.delay

@Composable
internal fun AzureSection(app:CzytaczApp,settings:TtsSettings,update:(TtsSettings)->Unit){
    var key by remember{mutableStateOf("")}
    var saved by remember{mutableStateOf(AzureCredentials.hasKey(app))}
    var region by remember{mutableStateOf(settings.azureRegion)}
    var limit by remember{mutableStateOf(settings.azureLimit.toString())}
    var used by remember{mutableStateOf(AzureUsage.used(app))}
    var status by remember{mutableStateOf("")}
    LaunchedEffect(Unit){while(true){used=AzureUsage.used(app);delay(1000)}}
    HorizontalDivider(Modifier.padding(vertical=8.dp))
    Text("Microsoft Azure Speech",style=MaterialTheme.typography.titleMedium)
    Text(tr("Wymaga internetu i własnego zasobu Azure Speech. Czytany tekst jest wysyłany do Microsoft. Koszty zależą od planu konta. W F0 standardowe głosy mają miesięczny darmowy limit; sprawdź swój plan w portalu Azure.","Requires internet and your own Azure Speech resource. Spoken text is sent to Microsoft. Costs depend on your account plan. F0 has a monthly free quota for standard voices; verify your plan in Azure Portal."),style=MaterialTheme.typography.bodySmall)
    OutlinedTextField(value=key,onValueChange={key=it},label={Text(tr("Klucz API Azure","Azure API key"))},singleLine=true,
        visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Password),modifier=Modifier.fillMaxWidth(),
        supportingText={Text(if(saved)tr("Klucz zapisany w Android Keystore","Key stored using Android Keystore") else tr("Nie zapisano klucza","No saved key"))})
    OutlinedTextField(value=region,onValueChange={region=it},label={Text(tr("Region (np. westeurope)","Region (e.g. westeurope)"))},singleLine=true,modifier=Modifier.fillMaxWidth())
    OutlinedTextField(value=limit,onValueChange={limit=it.filter{ch->ch.isDigit()}.take(9)},label={Text(tr("Lokalny limit znaków / miesiąc (0 = bez limitu)","Local characters/month limit (0 = unlimited)"))},singleLine=true,
        keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),modifier=Modifier.fillMaxWidth())
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Button(onClick={
            try{
                val r=AzureConfig.region(region)
                val n=limit.toIntOrNull()?.takeIf{it in 0..100000000}?:error("Invalid limit")
                if(key.isNotBlank()){AzureCredentials.save(app,key);key="";saved=true}
                app.speech.releaseEngine()
                update(settings.copy(azureRegion=r,azureLimit=n))
                region=r;limit=n.toString()
                status=tr("Zapisano ustawienia. Użyj Odsłuchaj próbkę.","Settings saved. Use Play sample.")
            }catch(e:Exception){status=tr("Sprawdź klucz, region i limit.","Check the key, region and limit.")}
        }){Text(tr("Zapisz","Save"))}
        OutlinedButton(onClick={app.speech.releaseEngine();AzureCredentials.clear(app);key="";saved=false;status=tr("Usunięto klucz.","Key removed.")}){Text(tr("Usuń klucz","Remove key"))}
    }
    if(status.isNotEmpty())Text(status,style=MaterialTheme.typography.bodySmall)
    Text(tr("Polskie głosy standardowe","Standard Polish voices"),style=MaterialTheme.typography.titleSmall)
    AzureConfig.voices.forEach{voice->
        val name=voice.removePrefix("pl-PL-").removeSuffix("Neural")
        val gender=if(name=="Marek")tr("męski","male") else tr("żeński","female")
        Row(Modifier.fillMaxWidth().clickable{app.speech.releaseEngine();update(settings.copy(azureVoice=voice))},verticalAlignment=Alignment.CenterVertically){
            RadioButton(selected=settings.azureVoice==voice,onClick={app.speech.releaseEngine();update(settings.copy(azureVoice=voice))})
            Text("$name · $gender")
        }
    }
    Text(tr("Znaki wysłane / zarezerwowane w tym miesiącu: ","Characters submitted / reserved this month: ")+used+
        if(settings.azureLimit>0)" / "+settings.azureLimit else "",style=MaterialTheme.typography.bodySmall)
    if(settings.azureLimit>0)LinearProgressIndicator(progress={(used.toFloat()/settings.azureLimit).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth())
    Text(tr("Licznik lokalny UTC, nie saldo konta Azure. Liczy też próby zakończone błędem oraz syntezę do bufora. Nie obejmuje innych aplikacji. Benchmark wyłączony, aby nie zużywał limitu.","Local UTC counter, not Azure account balance. Includes failed requests and buffered synthesis. Does not include other apps. Benchmark disabled to avoid consuming quota."),style=MaterialTheme.typography.bodySmall)
}
