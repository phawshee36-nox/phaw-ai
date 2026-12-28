package com.phaw.ai;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.hardware.display.*;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraCharacteristics;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.provider.MediaStore;
import android.widget.Toast;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.*;
import android.webkit.*;
import android.graphics.Color;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.*;
import android.util.Base64;
import org.json.*;

public class MainActivity extends Activity {
    private static final int REQUEST_AUDIO=7302, REQUEST_IMAGE=7303, REQUEST_SCREEN_CAPTURE=7304, REQUEST_CAMERA=7306;
    private static final String API="https://phaw-ai.phawshee903.workers.dev";
    private WebView webView;
    private boolean overlayPromptShown=false,screenCapturePending=false,startVoiceAfterLoad=false,webPageReady=false;
    private boolean wakeWordEnabled=false,activityResumed=false,pendingWakePermission=false,pendingTorchAction=false;
    private SpeechRecognizer speechRecognizer;
    private PermissionRequest pendingMediaPermission;
    private TextToSpeech textToSpeech;
    private ValueCallback<Uri[]> fileChooserCallback;
    private MediaProjectionManager projectionManager;
    private OfflineModelManager offlineModelManager;
    private volatile String burmeseTtsStatus="မြန်မာ TTS စစ်ဆေးနေသည်...";
    private volatile boolean burmeseTtsAvailable=false;
    private volatile boolean ttsServiceAvailable=false;
    private String pendingSpeechLanguage="auto";
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private final BroadcastReceiver screenResultReceiver=new BroadcastReceiver(){@Override public void onReceive(Context context,Intent intent){screenCapturePending=false;String answer=intent.getStringExtra("answer");showScreenAnswer(answer==null?"Screen အဖြေမရရှိပါ။":answer);}};
    private boolean receiverRegistered=false;
    private boolean offlineSmokePromptSent=false;

    @Override protected void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(23,17,31));getWindow().setNavigationBarColor(Color.rgb(16,13,22));
        final boolean runOfflineSmokeTest=BuildConfig.DEBUG&&getIntent()!=null&&getIntent().getBooleanExtra("phaw_test_offline",false);
        final boolean runCloudTtsSmokeTest=BuildConfig.DEBUG&&getIntent()!=null&&getIntent().getBooleanExtra("phaw_test_cloud_tts",false);
        textToSpeech=new TextToSpeech(this,status->{
            if(status==TextToSpeech.SUCCESS&&textToSpeech!=null){
                ttsServiceAvailable=true;
                burmeseTtsAvailable=selectTtsVoice("my");
                if(!burmeseTtsAvailable&&burmeseTtsStatus.equals("မြန်မာ TTS စစ်ဆေးနေသည်..."))burmeseTtsStatus="မြန်မာ TTS voice data မရှိသေးပါ။ TTS Settings မှ Myanmar voice ထည့်သွင်းပါ။";
            }else{
                ttsServiceAvailable=false;
                burmeseTtsAvailable=false;
                burmeseTtsStatus="Android TTS service မစတင်နိုင်ပါ။ ဖုန်း Settings > Text-to-speech output မှ engine ကို ရွေးပြီး ပြန်စမ်းပါ။";
            }
            publishTtsStatus();
        });
        webView=new WebView(this);webView.setBackgroundColor(Color.rgb(16,13,22));
        WebSettings settings=webView.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);settings.setDatabaseEnabled(true);settings.setLoadsImagesAutomatically(true);settings.setMediaPlaybackRequiresUserGesture(false);settings.setSupportZoom(false);settings.setAllowFileAccess(false);settings.setAllowContentAccess(true);
        webView.addJavascriptInterface(new NativeBridge(),"PhawNative");
        offlineModelManager=new OfflineModelManager(this,new OfflineModelManager.Listener(){
            @Override public void onStatus(String message){
                if(runOfflineSmokeTest){
                    Log.i("PhawOfflineTest","STATUS:"+message);
                    if(!offlineSmokePromptSent&&message.contains("Offline AI အဆင်သင့်ဖြစ်ပါပြီ")){
                        offlineSmokePromptSent=true;
                        handler.postDelayed(()->{if(offlineModelManager!=null)offlineModelManager.send("Reply briefly in Burmese: Phaw offline test.",null);},1200);
                    }
                }
                if(webView!=null)webView.evaluateJavascript("window.PhawOfflineStatus&&window.PhawOfflineStatus("+JSONObject.quote(message)+")",null);
            }
            @Override public void onAnswer(String message){
                if(runOfflineSmokeTest)Log.i("PhawOfflineTest","ANSWER:"+message);
                if(webView!=null)webView.evaluateJavascript("window.PhawOfflineAnswer&&window.PhawOfflineAnswer("+JSONObject.quote(message)+")",null);
            }
        });
        webView.setWebViewClient(new WebViewClient(){@Override public void onPageFinished(WebView view,String url){super.onPageFinished(view,url);webPageReady=true;view.evaluateJavascript("window.PhawTtsStatus&&window.PhawTtsStatus("+JSONObject.quote(burmeseTtsStatus)+")",null);if(offlineModelManager!=null&&!offlineModelManager.isModelDownloaded())view.evaluateJavascript("window.PhawOfflineStatus&&window.PhawOfflineStatus("+JSONObject.quote("Offline AI မော်ဒယ်ကို တစ်ကြိမ်ဒေါင်းလုဒ်လုပ်ရန် လိုအပ်သည်။")+ ")",null);runPendingNativeVoice();}@Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){Uri uri=request.getUrl();if(("phaw-ai.onrender.com".equalsIgnoreCase(uri.getHost())||"phaw-ai-v18-production.onrender.com".equalsIgnoreCase(uri.getHost())||"phaw-ai-v18-preview.onrender.com".equalsIgnoreCase(uri.getHost()))&&"https".equalsIgnoreCase(uri.getScheme()))return false;try{startActivity(new Intent(Intent.ACTION_VIEW,uri));}catch(Exception ignored){}return true;}});
        webView.setWebChromeClient(new WebChromeClient(){@Override public void onPermissionRequest(PermissionRequest request){runOnUiThread(()->{boolean audio=false;for(String resource:request.getResources())if(PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource))audio=true;if(!audio){request.deny();return;}if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED){request.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});}else{if(pendingMediaPermission!=null)pendingMediaPermission.deny();pendingMediaPermission=request;requestAudioPermission();}});}@Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> callback,FileChooserParams params){
            if(fileChooserCallback!=null)fileChooserCallback.onReceiveValue(null);fileChooserCallback=callback;
            Intent intent=new Intent(Intent.ACTION_GET_CONTENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("*/*");String[] accepted=params.getAcceptTypes();
            if(accepted!=null&&accepted.length>0){ArrayList<String> types=new ArrayList<>();for(String item:accepted){if(item!=null)for(String type:item.split(",")){String clean=type.trim();if(clean.contains("/")&&!types.contains(clean))types.add(clean);}}if(!types.isEmpty())intent.putExtra(Intent.EXTRA_MIME_TYPES,types.toArray(new String[0]));}
            try{startActivityForResult(Intent.createChooser(intent,"Phaw AI အတွက် ဖိုင်ရွေးပါ"),REQUEST_IMAGE);}catch(Exception e){fileChooserCallback=null;callback.onReceiveValue(null);return false;}return true;
        }});
        setContentView(webView);
        if(runOfflineSmokeTest)offlineModelManager.downloadAndLoad();
        else if(offlineModelManager.isModelDownloaded())offlineModelManager.downloadAndLoad();
        if(runCloudTtsSmokeTest)runCloudTtsSmokeTest();
        if(savedInstanceState==null)webView.loadUrl(getString(R.string.phaw_web_url));else webView.restoreState(savedInstanceState);
        if(Build.VERSION.SDK_INT>=33)registerReceiver(screenResultReceiver,new IntentFilter(ScreenCaptureService.ACTION_RESULT),Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screenResultReceiver,new IntentFilter(ScreenCaptureService.ACTION_RESULT));
        receiverRegistered=true;
        handleAction(getIntent());
    }
    private void runCloudTtsSmokeTest(){
        network.execute(()->{
            String[][] tests={{"my","မင်္ဂလာပါ။ Phaw AI အသံစမ်းသပ်မှု ဖြစ်ပါတယ်။","my-MM-NilarNeural"},{"en","Hello. This is the Phaw AI voice test.","en-US-JennyNeural"}};
            for(String[] test:tests){
                HttpURLConnection connection=null;
                try{
                    connection=(HttpURLConnection)new URL(API+"/").openConnection();
                    connection.setRequestMethod("POST");
                    connection.setConnectTimeout(20000);
                    connection.setReadTimeout(45000);
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type","application/json; charset=utf-8");
                    JSONObject payload=new JSONObject();
                    payload.put("action","speech:synthesize");
                    payload.put("text",test[1]);
                    payload.put("language",test[0]);
                    byte[] request=payload.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    try(OutputStream output=connection.getOutputStream()){output.write(request);}
                    int code=connection.getResponseCode();
                    String contentType=connection.getHeaderField("Content-Type");
                    String voice=connection.getHeaderField("X-Phaw-Voice");
                    InputStream stream=code>=200&&code<300?connection.getInputStream():connection.getErrorStream();
                    byte[] audio=new byte[0];
                    if(stream!=null)try(InputStream input=stream;ByteArrayOutputStream output=new ByteArrayOutputStream()){
                        byte[] buffer=new byte[8192];int count;
                        while((count=input.read(buffer))!=-1)output.write(buffer,0,count);
                        audio=output.toByteArray();
                    }
                    String responseText=new String(audio,java.nio.charset.StandardCharsets.UTF_8);
                    if(code==403&&(responseText.contains("1010")||responseText.contains("Sorry, you have been blocked"))){
                        Log.w("PhawCloudTtsTest","BLOCKED:"+test[0]+" Cloudflare edge blocked this hosted runner.");
                        continue;
                    }
                    boolean valid=code==200&&contentType!=null&&contentType.toLowerCase(Locale.ROOT).startsWith("audio/mpeg")&&test[2].equals(voice)&&audio.length>256;
                    Log.i("PhawCloudTtsTest",(valid?"PASS:":"FAIL:")+test[0]+" HTTP="+code+" voice="+voice+" bytes="+audio.length+" contentType="+contentType);
                }catch(Exception error){
                    Log.e("PhawCloudTtsTest","FAIL:"+test[0]+" "+error.getMessage(),error);
                }finally{if(connection!=null)connection.disconnect();}
            }
        });
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleAction(intent);}
    private void handleAction(Intent intent){if(intent==null)return;String action=intent.getAction();if("com.phaw.ai.SHARE_SCREEN_ONCE".equals(action)){intent.setAction(null);startScreenShareConsent();}else if("com.phaw.ai.REQUEST_MIC_PERMISSION".equals(action)){intent.setAction(null);requestAudioPermission();}else if("com.phaw.ai.START_VOICE_CHAT".equals(action)){intent.setAction(null);startVoiceAfterLoad=true;runPendingNativeVoice();}}
    private void runPendingNativeVoice(){if(startVoiceAfterLoad&&webPageReady&&webView!=null){startVoiceAfterLoad=false;webView.evaluateJavascript("window.startNativeVoiceFromAssistant && window.startNativeVoiceFromAssistant()",null);}}
    private void publishTtsStatus(){
        if(webView!=null)webView.post(()->webView.evaluateJavascript("window.PhawTtsStatus&&window.PhawTtsStatus("+JSONObject.quote(burmeseTtsStatus)+")",null));
    }
    private void openTtsSettings(){
        try{startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));}
        catch(Exception error){burmeseTtsStatus="ဒီဖုန်းမှာ TTS language data screen ကို ဖွင့်မရပါ။";publishTtsStatus();}
    }
    private boolean selectTtsVoice(String language){
        if(textToSpeech==null)return false;
        Locale locale="en".equals(language)?Locale.forLanguageTag("en-US"):Locale.forLanguageTag("my-MM");
        Set<Voice> available=textToSpeech.getVoices();
        Voice selected=null;
        if(available!=null){
            for(Voice voice:available){
                if(!locale.getLanguage().equalsIgnoreCase(voice.getLocale().getLanguage()))continue;
                String name=voice.getName()==null?"":voice.getName();
                if("my".equals(language)&&name.toLowerCase(Locale.ROOT).contains("nilar")){selected=voice;break;}
                Set<String> features=voice.getFeatures();
                if(selected==null&&(features==null||!features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)))selected=voice;
            }
        }
        if(selected!=null){
            textToSpeech.setVoice(selected);
            if("my".equals(language)){
                burmeseTtsAvailable=true;
                burmeseTtsStatus=selected.getName().toLowerCase(Locale.ROOT).contains("nilar")
                    ?"Microsoft Nilar Neural voice ကို အသုံးပြုနေသည်။"
                    :"မြန်မာ voice အသုံးပြုနိုင်သည် · "+selected.getName()+" (Nilar Neural မဟုတ်ပါ)";
            }
            return true;
        }
        int result=textToSpeech.setLanguage(locale);
        boolean supported=result!=TextToSpeech.LANG_MISSING_DATA&&result!=TextToSpeech.LANG_NOT_SUPPORTED;
        if("my".equals(language)){
            burmeseTtsAvailable=supported;
            burmeseTtsStatus=supported?"မြန်မာ TTS language ရရှိသည်။ Nilar Neural voice ကို မတွေ့ပါ။":"မြန်မာ TTS voice data မရှိသေးပါ။";
        }
        return supported;
    }
    private class NativeBridge{
        @JavascriptInterface public void startListening(String language){runOnUiThread(()->{pendingSpeechLanguage="en".equals(language)?"en":"my".equals(language)?"my":"auto";if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestAudioPermission();else beginSpeechRecognition(pendingSpeechLanguage);});}
        @JavascriptInterface public void speakText(String text){runOnUiThread(()->{if(!ttsServiceAvailable||textToSpeech==null||text==null||text.trim().isEmpty()){if(webView!=null)webView.evaluateJavascript("window.PhawTtsStatus&&window.PhawTtsStatus("+JSONObject.quote(burmeseTtsStatus)+")",null);return;}boolean isBurmese=text.matches("(?s).*[\\u1000-\\u109F\\uAA60-\\uAA7F].*");if(!selectTtsVoice(isBurmese?"my":"en")){String message=isBurmese?"ဒီဖုန်းမှာ မြန်မာ TTS voice data မရှိပါ။":"ဒီဖုန်းမှာ English TTS voice data မရှိပါ။";if(webView!=null)webView.evaluateJavascript("window.PhawTtsStatus&&window.PhawTtsStatus("+JSONObject.quote(message)+")",null);return;}int result=textToSpeech.speak(text,TextToSpeech.QUEUE_FLUSH,null,"phaw-answer");if(result==TextToSpeech.ERROR){burmeseTtsStatus="Android TTS အသံထုတ်မရပါ။ TTS engine နှင့် Myanmar voice data ကို စစ်ဆေးပါ။";publishTtsStatus();}});}
        @JavascriptInterface public boolean isBurmeseTtsAvailable(){return burmeseTtsAvailable;}
        @JavascriptInterface public void stopSpeaking(){runOnUiThread(()->{if(textToSpeech!=null)textToSpeech.stop();});}
        @JavascriptInterface public void stopListening(){runOnUiThread(()->stopSpeechRecognizer());}
        @JavascriptInterface public void downloadOfflineModel(){if(offlineModelManager!=null)offlineModelManager.downloadAndLoad();}
        @JavascriptInterface public void sendOfflineMessage(String text,String contextJson){if(offlineModelManager!=null)offlineModelManager.send(text==null?"":text,contextJson);}
        @JavascriptInterface public boolean isOfflineModelDownloaded(){return offlineModelManager!=null&&offlineModelManager.isModelDownloaded();}
        @JavascriptInterface public String getBurmeseTtsStatus(){return burmeseTtsStatus;}
        @JavascriptInterface public void installBurmeseTtsData(){runOnUiThread(()->openTtsSettings());}
        // Version 1.8: invoke the Android system consent prompt before any screen capture.
        @JavascriptInterface public void requestScreenCapture(){runOnUiThread(()->startScreenShareConsent());}
        @JavascriptInterface public void setWakeWordEnabled(boolean enabled){runOnUiThread(()->{wakeWordEnabled=enabled;if(!enabled){stopSpeechRecognizer();notifyWakeState(false,"Hey Phaw နားထောင်စနစ် ပိတ်ထားသည်။");return;}if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){pendingWakePermission=true;notifyWakeState(false,"မိုက်ခရိုဖုန်းခွင့်ပြုချက် တောင်းနေသည်...");requestAudioPermission();}else{notifyWakeState(true,"Hey Phaw ဖွင့်ထားသည်။ App ဖွင့်ထားချိန်မှာသာ နားထောင်မည်။");if(activityResumed)startWakeWordListening();}});}
        @JavascriptInterface public void performDeviceAction(String action,String payload){runOnUiThread(()->confirmDeviceAction(action,payload));}
    }
    private void confirmDeviceAction(String action,String payload){
        String title="Phaw AI — ဖုန်းလုပ်ဆောင်ချက်";
        String description;
        switch(action){
            case "camera":description="Camera ကို ဖွင့်မယ်။";break;
            case "flashlight_on":description="ဖုန်းရဲ့ Flashlight ကို ဖွင့်မယ်။";break;
            case "flashlight_off":description="ဖုန်းရဲ့ Flashlight ကို ပိတ်မယ်။";break;
            case "maps":description="Maps ကို ဖွင့်မယ်။ "+(payload==null?"":payload);break;
            case "browser":description="Browser ကို ဖွင့်မယ်။";break;
            case "youtube":description="YouTube ကို ဖွင့်မယ်။";break;
            case "settings":description="ဖုန်း Settings ကို ဖွင့်မယ်။";break;
            case "gallery":description="Gallery ကို ဖွင့်မယ်။";break;
            case "calendar":description="Calendar ကို ဖွင့်မယ်။";break;
            case "dialer":description="ဖုန်းခေါ်ဆိုရန် Dialer ကို ဖွင့်မယ်။ "+(payload==null?"":payload)+"\nPhaw က ဖုန်းခေါ်ဆိုမှုကို အလိုအလျောက် မစတင်ပါ။";break;
            default:notifyDeviceAction("ဒီလုပ်ဆောင်ချက်ကို ခွင့်မပြုထားပါ။");return;
        }
        new AlertDialog.Builder(this).setTitle(title).setMessage(description)
            .setNegativeButton("မလုပ်တော့",(d,w)->notifyDeviceAction("လုပ်ဆောင်ချက်ကို ပယ်ဖျက်လိုက်ပါပြီ။"))
            .setPositiveButton("အတည်ပြုမယ်",(d,w)->executeDeviceAction(action,payload)).show();
    }
    private void executeDeviceAction(String action,String payload){
        try{
            Intent intent;
            switch(action){
                case "camera":intent=new Intent(MediaStore.ACTION_IMAGE_CAPTURE);break;
                case "browser":intent=new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com"));break;
                case "maps":{
                    String query=payload==null?"":payload.trim();
                    intent=new Intent(Intent.ACTION_VIEW,Uri.parse("geo:0,0?q="+Uri.encode(query)));
                    break;
                }
                case "dialer":{
                    String number=payload==null?"":payload.replaceAll("[^0-9+*#]","");
                    intent=new Intent(Intent.ACTION_DIAL);
                    if(!number.isEmpty())intent.setData(Uri.parse("tel:"+Uri.encode(number)));
                    break;
                }
                case "settings":intent=new Intent(Settings.ACTION_SETTINGS);break;
                case "gallery":intent=new Intent(Intent.ACTION_PICK,MediaStore.Images.Media.EXTERNAL_CONTENT_URI);break;
                case "calendar":intent=new Intent(Intent.ACTION_MAIN);intent.addCategory(Intent.CATEGORY_APP_CALENDAR);break;
                case "youtube":{
                    intent=getPackageManager().getLaunchIntentForPackage("com.google.android.youtube");
                    if(intent==null)intent=new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.youtube.com"));
                    break;
                }
                case "flashlight_on":setFlashlight(true);return;
                case "flashlight_off":setFlashlight(false);return;
                default:throw new IllegalArgumentException("Unsupported action");
            }
            if(intent.resolveActivity(getPackageManager())==null)throw new Exception("ဒီလုပ်ဆောင်ချက်အတွက် App မတွေ့ပါ။");
            notifyDeviceAction("အတည်ပြုပြီးပါပြီ။ ဖွင့်နေသည်...");
            startActivity(intent);
        }catch(Exception e){notifyDeviceAction("လုပ်ဆောင်မရပါ။ "+e.getMessage());}
    }
    private void setFlashlight(boolean enabled){
        if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            pendingTorchAction=enabled;requestPermissions(new String[]{Manifest.permission.CAMERA},REQUEST_CAMERA);return;
        }
        try{
            CameraManager manager=(CameraManager)getSystemService(CAMERA_SERVICE);
            for(String id:manager.getCameraIdList()){
                CameraCharacteristics c=manager.getCameraCharacteristics(id);
                Boolean flash=c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
                Integer facing=c.get(CameraCharacteristics.LENS_FACING);
                if(Boolean.TRUE.equals(flash)&&(facing==null||facing==CameraCharacteristics.LENS_FACING_BACK)){
                    manager.setTorchMode(id,enabled);
                    notifyDeviceAction(enabled?"Flashlight ဖွင့်ပြီးပါပြီ။":"Flashlight ပိတ်ပြီးပါပြီ။");
                    return;
                }
            }
            throw new Exception("ဒီဖုန်းမှာ Flashlight မတွေ့ပါ။");
        }catch(Exception e){notifyDeviceAction("Flashlight အသုံးပြုမရပါ။ "+e.getMessage());}
    }
    private void notifyDeviceAction(String message){
        runOnUiThread(()->{Toast.makeText(this,message,Toast.LENGTH_SHORT).show();if(webView!=null)webView.evaluateJavascript("window.PhawDeviceActionResult&&window.PhawDeviceActionResult("+JSONObject.quote(message)+")",null);});
    }
    private void requestAudioPermission(){if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_AUDIO);}
    private void beginSpeechRecognition(String language){startSpeechRecognition(false,language);}
    private void startWakeWordListening(){
        if(!wakeWordEnabled||!activityResumed||checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)return;
        startSpeechRecognition(true,"my");
    }
    private void startSpeechRecognition(boolean wakeMode,String language){
        if(!SpeechRecognizer.isRecognitionAvailable(this)){
            if(wakeMode){wakeWordEnabled=false;notifyWakeState(false,"ဒီဖုန်းမှာ Speech Recognition ဝန်ဆောင်မှု မရှိပါ။ Hey Phaw ကို ဖွင့်မရပါ။");}
            else sendSpeechError("ဒီဖုန်းမှာ Speech Recognition ဝန်ဆောင်မှု မရှိသေးပါ။ Google Speech Services ကို စစ်ဆေးပါ။");
            return;
        }
        stopSpeechRecognizer();
        speechRecognizer=SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener(){
            public void onReadyForSpeech(Bundle b){}
            public void onBeginningOfSpeech(){}
            public void onRmsChanged(float r){}
            public void onBufferReceived(byte[] b){}
            public void onEndOfSpeech(){if(!wakeMode)sendSpeechError("အသံဖမ်းပြီး စာသားပြောင်းနေသည်...");}
            public void onError(int e){
                if(wakeMode&&wakeWordEnabled&&activityResumed){
                    if(e==SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED||e==SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE||e==SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS){
                        wakeWordEnabled=false;notifyWakeState(false,"ဖုန်းရဲ့ Speech Service မှာ မြန်မာဘာသာနားထောင်မှု မရနိုင်ပါ။ Hey Phaw ကို ဖွင့်မရပါ။");
                    }else{handler.postDelayed(()->startWakeWordListening(),900);}
                }else if(!wakeMode){
                    sendSpeechError(e==SpeechRecognizer.ERROR_NO_MATCH?"စကားသံ မကြားရပါ။ ထပ်စမ်းပါ။":"အသံဖမ်းမရပါ။ မိုက်ခရိုဖုန်းနဲ့ Speech Services ကိုစစ်ပါ။");
                    if(wakeWordEnabled&&activityResumed)handler.postDelayed(()->startWakeWordListening(),1300);
                }
            }
            public void onResults(Bundle b){
                ArrayList<String>a=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                String spoken=a!=null&&!a.isEmpty()?a.get(0).trim():"";
                if(wakeMode){
                    if(isWakePhrase(spoken)){
                        String command=removeWakePhrase(spoken);
                        if(command.isEmpty()){
                            if(webView!=null)webView.evaluateJavascript("window.PhawWakeWordDetected&&window.PhawWakeWordDetected()",null);
                            handler.postDelayed(()->{if(wakeWordEnabled&&activityResumed)startSpeechRecognition(false,"my");},350);
                        }else{
                            if(webView!=null)webView.evaluateJavascript("window.PhawWakeWordDetected&&window.PhawWakeWordDetected()",null);
                            sendSpeechResult(command);
                            if(wakeWordEnabled&&activityResumed)handler.postDelayed(()->startWakeWordListening(),1400);
                        }
                    }else if(wakeWordEnabled&&activityResumed){handler.postDelayed(()->startWakeWordListening(),500);}
                }else{
                    if(!spoken.isEmpty())sendSpeechResult(spoken);else sendSpeechError("စကားသံကို စာသားပြောင်းမရပါ။");
                    if(wakeWordEnabled&&activityResumed)handler.postDelayed(()->startWakeWordListening(),1400);
                }
            }
            public void onPartialResults(Bundle b){}
            public void onEvent(int e,Bundle b){}
        });
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        String recognitionLocale="my".equals(language)?"my-MM":"en".equals(language)?"en-US":null;
        if(recognitionLocale!=null){i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,recognitionLocale);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,recognitionLocale);}
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
        try{speechRecognizer.startListening(i);}
        catch(Exception e){if(wakeMode&&wakeWordEnabled&&activityResumed)handler.postDelayed(()->startWakeWordListening(),1200);else sendSpeechError("အသံစနစ် စတင်မရပါ။");}
    }
    private boolean isWakePhrase(String value){
        String v=value.toLowerCase(Locale.ROOT).replaceAll("[,!?;:]+"," ").replaceAll("\\s+"," ").trim();
        return v.contains("hey phaw")||v.contains("heyphaw")||v.contains("ဟေး ဖော")||v.contains("ဟေးဖော");
    }
    private String removeWakePhrase(String value){
        return value.replaceFirst("(?i)hey\\s*phaw|ဟေး\\s*ဖော|ဟေးဖော","").replaceFirst("^[\\s,၊:]+","").trim();
    }
    private void sendSpeechResult(String value){
        if(webView!=null)webView.evaluateJavascript("window.PhawNativeSpeechResult("+JSONObject.quote(value)+")",null);
    }
    private void notifyWakeState(boolean enabled,String message){
        if(webView!=null)webView.evaluateJavascript("window.PhawNativeWakeState&&window.PhawNativeWakeState("+enabled+","+JSONObject.quote(message)+")",null);
    }
    private void stopSpeechRecognizer(){
        if(speechRecognizer!=null){try{speechRecognizer.cancel();speechRecognizer.destroy();}catch(Exception ignored){}speechRecognizer=null;}
    }
    private void sendSpeechError(String message){runOnUiThread(()->{if(webView!=null)webView.evaluateJavascript("window.PhawNativeSpeechError("+JSONObject.quote(message)+")",null);});}
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==REQUEST_CAMERA){if(grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED)setFlashlight(pendingTorchAction);else notifyDeviceAction("Flashlight အတွက် Camera ခွင့်ပြုချက် မရပါ။");return;}if(requestCode==REQUEST_AUDIO){boolean granted=grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED;if(pendingMediaPermission!=null){PermissionRequest pending=pendingMediaPermission;pendingMediaPermission=null;if(granted)pending.grant(new String[]{PermissionRequest.RESOURCE_AUDIO_CAPTURE});else pending.deny();}else if(pendingWakePermission){pendingWakePermission=false;if(granted){notifyWakeState(true,"Hey Phaw ဖွင့်ထားသည်။ App ဖွင့်ထားချိန်မှာသာ နားထောင်မည်။");if(activityResumed)startWakeWordListening();}else{wakeWordEnabled=false;notifyWakeState(false,"မိုက်ခရိုဖုန်းခွင့်ပြုချက် မရသေးပါ။");}}else if(granted)beginSpeechRecognition(pendingSpeechLanguage);else sendSpeechError("မိုက်ခရိုဖုန်းခွင့်ပြုချက် မရသေးပါ။");}}
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==REQUEST_IMAGE&&fileChooserCallback!=null){Uri[] result=null;if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null)result=new Uri[]{data.getData()};fileChooserCallback.onReceiveValue(result);fileChooserCallback=null;return;}
        if(requestCode==REQUEST_SCREEN_CAPTURE){if(resultCode==RESULT_OK&&data!=null){screenCapturePending=true;Intent capture=new Intent(this,ScreenCaptureService.class);capture.putExtra("resultCode",resultCode);capture.putExtra("resultData",data);if(Build.VERSION.SDK_INT>=26)startForegroundService(capture);else startService(capture);}else showScreenAnswer("မျက်နှာပြင်မျှဝေခွင့် မပေးထားပါ။");}
    }
    private void startScreenShareConsent(){
        if(screenCapturePending)return;
        projectionManager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        new AlertDialog.Builder(this).setTitle("Phaw ကို မျက်နှာပြင်ပြမယ်").setMessage("လက်ရှိမြင်နေရတဲ့ Screen ကို တစ်ကြိမ်တည်း ဖမ်းယူပြီး Phaw ဆီ ပို့ပါမယ်။ Password၊ ကိုယ်ရေးကိုယ်တာအချက်အလက်တွေ မြင်နေရရင် အရင်ပိတ်ပါ။ Android ရဲ့ Screen sharing ခွင့်ပြုချက်ကို သင်ကိုယ်တိုင် အတည်ပြုရပါမယ်။").setNegativeButton("မလုပ်တော့",null).setPositiveButton("ဆက်လုပ်မယ်",(d,w)->startActivityForResult(projectionManager.createScreenCaptureIntent(),REQUEST_SCREEN_CAPTURE)).show();
    }
    private void showScreenAnswer(String answer){runOnUiThread(()->{if(webView!=null&&webPageReady){webView.evaluateJavascript("window.PhawScreenCaptureResult&&window.PhawScreenCaptureResult("+JSONObject.quote(answer)+")",null);}else{new AlertDialog.Builder(this).setTitle("Phaw AI — Screen အဖြေ").setMessage(answer).setPositiveButton("ပိတ်",null).show();if(textToSpeech!=null)textToSpeech.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"phaw-screen-answer");}});}
    @Override protected void onResume(){super.onResume();activityResumed=true;if(wakeWordEnabled)startWakeWordListening();if(Build.VERSION.SDK_INT>=23&&Settings.canDrawOverlays(this)){Intent i=new Intent(this,FloatingAssistantService.class);if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);}else if(!overlayPromptShown){overlayPromptShown=true;new AlertDialog.Builder(this).setTitle("Phaw AI Floating ခလုတ်").setMessage("အခြား App တွေပေါ်မှာ Phaw ခလုတ်ပြရန် ခွင့်ပြုချက်လိုပါတယ်။").setNegativeButton("နောက်မှ",null).setPositiveButton("ခွင့်ပြုမယ်",(d,w)->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())))).show();}}
    @Override protected void onPause(){activityResumed=false;stopSpeechRecognizer();super.onPause();}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);if(webView!=null)webView.saveState(out);}
    @Override public void onBackPressed(){if(webView!=null&&webView.canGoBack())webView.goBack();else super.onBackPressed();}
    @Override protected void onDestroy(){if(receiverRegistered){try{unregisterReceiver(screenResultReceiver);}catch(Exception ignored){}receiverRegistered=false;}if(pendingMediaPermission!=null){pendingMediaPermission.deny();pendingMediaPermission=null;}stopSpeechRecognizer();if(offlineModelManager!=null){offlineModelManager.close();offlineModelManager=null;}if(textToSpeech!=null){textToSpeech.stop();textToSpeech.shutdown();textToSpeech=null;}if(fileChooserCallback!=null){fileChooserCallback.onReceiveValue(null);fileChooserCallback=null;}if(webView!=null){webView.removeJavascriptInterface("PhawNative");webView.destroy();}network.shutdownNow();super.onDestroy();}
}