package com.phaw.ai;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.hardware.display.*;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.util.DisplayMetrics;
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
    private static final int REQUEST_AUDIO=7302, REQUEST_IMAGE=7303, REQUEST_SCREEN_CAPTURE=7304;
    private static final String API="https://phaw-ai.phawshee903.workers.dev";
    private WebView webView;
    private boolean overlayPromptShown=false,screenCapturePending=false;
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech textToSpeech;
    private ValueCallback<Uri[]> fileChooserCallback;
    private MediaProjectionManager projectionManager;
    private MediaProjection mediaProjection;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newSingleThreadExecutor();

    @Override protected void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(23,17,31));getWindow().setNavigationBarColor(Color.rgb(16,13,22));
        textToSpeech=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS&&textToSpeech!=null){int r=textToSpeech.setLanguage(Locale.forLanguageTag("my-MM"));if(r==TextToSpeech.LANG_MISSING_DATA||r==TextToSpeech.LANG_NOT_SUPPORTED)textToSpeech.setLanguage(Locale.getDefault());}});
        webView=new WebView(this);webView.setBackgroundColor(Color.rgb(16,13,22));
        WebSettings settings=webView.getSettings();settings.setJavaScriptEnabled(true);settings.setDomStorageEnabled(true);settings.setDatabaseEnabled(true);settings.setLoadsImagesAutomatically(true);settings.setMediaPlaybackRequiresUserGesture(false);settings.setSupportZoom(false);settings.setAllowFileAccess(false);settings.setAllowContentAccess(true);
        webView.addJavascriptInterface(new NativeBridge(),"PhawNative");
        webView.setWebViewClient(new WebViewClient(){@Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){Uri uri=request.getUrl();if("phaw-ai.onrender.com".equalsIgnoreCase(uri.getHost())&&"https".equalsIgnoreCase(uri.getScheme()))return false;try{startActivity(new Intent(Intent.ACTION_VIEW,uri));}catch(Exception ignored){}return true;}});
        webView.setWebChromeClient(new WebChromeClient(){@Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> callback,FileChooserParams params){
            if(fileChooserCallback!=null)fileChooserCallback.onReceiveValue(null);fileChooserCallback=callback;
            Intent intent=new Intent(Intent.ACTION_GET_CONTENT);intent.addCategory(Intent.CATEGORY_OPENABLE);intent.setType("*/*");String[] accepted=params.getAcceptTypes();
            if(accepted!=null&&accepted.length>0){ArrayList<String> types=new ArrayList<>();for(String item:accepted){if(item!=null)for(String type:item.split(",")){String clean=type.trim();if(clean.contains("/")&&!types.contains(clean))types.add(clean);}}if(!types.isEmpty())intent.putExtra(Intent.EXTRA_MIME_TYPES,types.toArray(new String[0]));}
            try{startActivityForResult(Intent.createChooser(intent,"Phaw AI အတွက် ဖိုင်ရွေးပါ"),REQUEST_IMAGE);}catch(Exception e){fileChooserCallback=null;callback.onReceiveValue(null);return false;}return true;
        }});
        setContentView(webView);
        if(savedInstanceState==null)webView.loadUrl("https://phaw-ai.onrender.com/");else webView.restoreState(savedInstanceState);
        handleAction(getIntent());
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleAction(intent);}
    private void handleAction(Intent intent){if(intent==null)return;String action=intent.getAction();if("com.phaw.ai.SHARE_SCREEN_ONCE".equals(action)){intent.setAction(null);startScreenShareConsent();}else if("com.phaw.ai.REQUEST_MIC_PERMISSION".equals(action)){intent.setAction(null);requestAudioPermission();}}
    private class NativeBridge{
        @JavascriptInterface public void startListening(){runOnUiThread(()->{if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestAudioPermission();else beginSpeechRecognition();});}
        @JavascriptInterface public void speakText(String text){runOnUiThread(()->{if(textToSpeech!=null&&text!=null&&!text.trim().isEmpty())textToSpeech.speak(text,TextToSpeech.QUEUE_FLUSH,null,"phaw-answer");});}
        @JavascriptInterface public void stopSpeaking(){runOnUiThread(()->{if(textToSpeech!=null)textToSpeech.stop();});}
    }
    private void requestAudioPermission(){if(Build.VERSION.SDK_INT>=23&&checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_AUDIO);}
    private void beginSpeechRecognition(){
        if(!SpeechRecognizer.isRecognitionAvailable(this)){sendSpeechError("ဒီဖုန်းမှာ Speech Recognition ဝန်ဆောင်မှု မရှိသေးပါ။ Google Speech Services ကို စစ်ဆေးပါ။");return;}
        if(speechRecognizer!=null)speechRecognizer.destroy();speechRecognizer=SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener(){
            public void onReadyForSpeech(Bundle b){}public void onBeginningOfSpeech(){}public void onRmsChanged(float r){}public void onBufferReceived(byte[] b){}public void onEndOfSpeech(){sendSpeechError("အသံဖမ်းပြီး စာသားပြောင်းနေသည်...");}
            public void onError(int e){sendSpeechError(e==SpeechRecognizer.ERROR_NO_MATCH?"စကားသံ မကြားရပါ။ ထပ်စမ်းပါ။":"အသံဖမ်းမရပါ။ မိုက်ခရိုဖုန်းနဲ့ Speech Services ကိုစစ်ပါ။");}
            public void onResults(Bundle b){ArrayList<String>a=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);if(a!=null&&!a.isEmpty())webView.evaluateJavascript("window.PhawNativeSpeechResult("+JSONObject.quote(a.get(0))+")",null);else sendSpeechError("စကားသံကို စာသားပြောင်းမရပါ။");}
            public void onPartialResults(Bundle b){}public void onEvent(int e,Bundle b){}
        });
        Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"my-MM");i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,"my-MM");i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
        try{speechRecognizer.startListening(i);}catch(Exception e){sendSpeechError("အသံစနစ် စတင်မရပါ။");}
    }
    private void sendSpeechError(String message){runOnUiThread(()->{if(webView!=null)webView.evaluateJavascript("window.PhawNativeSpeechError("+JSONObject.quote(message)+")",null);});}
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grantResults){super.onRequestPermissionsResult(requestCode,permissions,grantResults);if(requestCode==REQUEST_AUDIO){if(grantResults.length>0&&grantResults[0]==PackageManager.PERMISSION_GRANTED)beginSpeechRecognition();else sendSpeechError("မိုက်ခရိုဖုန်းခွင့်ပြုချက် မရသေးပါ။");}}
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==REQUEST_IMAGE&&fileChooserCallback!=null){Uri[] result=null;if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null)result=new Uri[]{data.getData()};fileChooserCallback.onReceiveValue(result);fileChooserCallback=null;return;}
        if(requestCode==REQUEST_SCREEN_CAPTURE){if(resultCode==RESULT_OK&&data!=null){screenCapturePending=true;projectionManager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);mediaProjection=projectionManager.getMediaProjection(resultCode,data);captureOneScreenFrame();}else showScreenAnswer("မျက်နှာပြင်မျှဝေခွင့် မပေးထားပါ။");}
    }
    private void startScreenShareConsent(){
        if(screenCapturePending)return;
        projectionManager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
        new AlertDialog.Builder(this).setTitle("Phaw ကို မျက်နှာပြင်ပြမယ်").setMessage("လက်ရှိမြင်နေရတဲ့ Screen ကို တစ်ကြိမ်တည်း ဖမ်းယူပြီး Phaw ဆီ ပို့ပါမယ်။ Password၊ ကိုယ်ရေးကိုယ်တာအချက်အလက်တွေ မြင်နေရရင် အရင်ပိတ်ပါ။ Android ရဲ့ Screen sharing ခွင့်ပြုချက်ကို သင်ကိုယ်တိုင် အတည်ပြုရပါမယ်။").setNegativeButton("မလုပ်တော့",null).setPositiveButton("ဆက်လုပ်မယ်",(d,w)->startActivityForResult(projectionManager.createScreenCaptureIntent(),REQUEST_SCREEN_CAPTURE)).show();
    }
    private void captureOneScreenFrame(){
        try{
            DisplayMetrics dm=new DisplayMetrics();getWindowManager().getDefaultDisplay().getRealMetrics(dm);int width=dm.widthPixels,height=dm.heightPixels,density=dm.densityDpi;
            imageReader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,2);
            virtualDisplay=mediaProjection.createVirtualDisplay("PhawOneTimeScreenCapture",width,height,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,imageReader.getSurface(),null,handler);
            imageReader.setOnImageAvailableListener(reader->{Image image=null;try{
                image=reader.acquireLatestImage();if(image==null)return;Image.Plane plane=image.getPlanes()[0];ByteBuffer buffer=plane.getBuffer();int pixelStride=plane.getPixelStride(),rowStride=plane.getRowStride(),rowPadding=rowStride-pixelStride*width;
                Bitmap padded=Bitmap.createBitmap(width+rowPadding/pixelStride,height,Bitmap.Config.ARGB_8888);padded.copyPixelsFromBuffer(buffer);Bitmap bitmap=Bitmap.createBitmap(padded,0,0,width,height);padded.recycle();
                int max=1280;float scale=Math.min(1f,(float)max/Math.max(width,height));Bitmap small=Bitmap.createScaledBitmap(bitmap,Math.max(1,(int)(width*scale)),Math.max(1,(int)(height*scale)),true);bitmap.recycle();
                ByteArrayOutputStream out=new ByteArrayOutputStream();small.compress(Bitmap.CompressFormat.JPEG,68,out);small.recycle();String dataUrl="data:image/jpeg;base64,"+Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
                closeProjection();askAboutScreen(dataUrl);
            }catch(Exception e){closeProjection();showScreenAnswer("Screen ဖတ်မရပါ။ "+e.getMessage());}finally{if(image!=null)image.close();}},handler);
        }catch(Exception e){closeProjection();showScreenAnswer("Screen capture စတင်မရပါ။ "+e.getMessage());}
    }
    private void closeProjection(){screenCapturePending=false;try{if(virtualDisplay!=null)virtualDisplay.release();}catch(Exception ignored){}virtualDisplay=null;try{if(imageReader!=null)imageReader.close();}catch(Exception ignored){}imageReader=null;try{if(mediaProjection!=null)mediaProjection.stop();}catch(Exception ignored){}mediaProjection=null;}
    private void askAboutScreen(String dataUrl){
        new AlertDialog.Builder(this).setTitle("Phaw က Screen ကို ကြည့်နေပါတယ်").setMessage("လက်ရှိမျက်နှာပြင်ကို တစ်ကြိမ်တည်း ပို့ပြီး ရှင်းပြခိုင်းနေပါတယ်...").setCancelable(false).show();
        network.execute(()->{HttpURLConnection c=null;try{
            JSONObject textPart=new JSONObject();textPart.put("type","text");textPart.put("text","ဤပုံသည် အသုံးပြုသူ၏ လက်ရှိဖုန်းမျက်နှာပြင် screenshot ဖြစ်သည်။ မြင်ရသော app၊ စာသားနှင့် အခြေအနေကို တိတိကျကျဖော်ပြပါ။ မမြင်ရသောအရာကို မခန့်မှန်းပါနှင့်။ အသုံးပြုသူကို မြန်မာလို ဖြေပါ။");
            JSONObject imageUrl=new JSONObject();imageUrl.put("url",dataUrl);JSONObject imagePart=new JSONObject();imagePart.put("type","image_url");imagePart.put("image_url",imageUrl);
            JSONArray parts=new JSONArray();parts.put(textPart);parts.put(imagePart);JSONObject message=new JSONObject();message.put("role","user");message.put("content",parts);JSONArray messages=new JSONArray();messages.put(message);JSONObject body=new JSONObject();body.put("messages",messages);
            c=(HttpURLConnection)new URL(API).openConnection();c.setRequestMethod("POST");c.setConnectTimeout(20000);c.setReadTimeout(60000);c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}
            int status=c.getResponseCode();InputStream in=status<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)bytes.write(buf,0,n);JSONObject result=new JSONObject(new String(bytes.toByteArray(),"UTF-8"));if(status>=400)throw new Exception(result.optString("details",result.optString("error","Vision API error")));
            String answer=result.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content","Screen အဖြေမရပါ။");showScreenAnswer(answer);
        }catch(Exception e){showScreenAnswer("Screen ကို ခွဲခြမ်းစိတ်ဖြာမရပါ။ "+e.getMessage());}finally{if(c!=null)c.disconnect();}});
    }
    private void showScreenAnswer(String answer){runOnUiThread(()->{new AlertDialog.Builder(this).setTitle("Phaw AI — Screen အဖြေ").setMessage(answer).setPositiveButton("ပိတ်",null).show();if(textToSpeech!=null)textToSpeech.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"phaw-screen-answer");});}
    @Override protected void onResume(){super.onResume();if(Build.VERSION.SDK_INT>=23&&Settings.canDrawOverlays(this)){Intent i=new Intent(this,FloatingAssistantService.class);if(Build.VERSION.SDK_INT>=26)startForegroundService(i);else startService(i);}else if(!overlayPromptShown){overlayPromptShown=true;new AlertDialog.Builder(this).setTitle("Phaw AI Floating ခလုတ်").setMessage("အခြား App တွေပေါ်မှာ Phaw ခလုတ်ပြရန် ခွင့်ပြုချက်လိုပါတယ်။").setNegativeButton("နောက်မှ",null).setPositiveButton("ခွင့်ပြုမယ်",(d,w)->startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())))).show();}}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);if(webView!=null)webView.saveState(out);}
    @Override public void onBackPressed(){if(webView!=null&&webView.canGoBack())webView.goBack();else super.onBackPressed();}
    @Override protected void onDestroy(){closeProjection();if(speechRecognizer!=null){speechRecognizer.destroy();speechRecognizer=null;}if(textToSpeech!=null){textToSpeech.stop();textToSpeech.shutdown();textToSpeech=null;}if(fileChooserCallback!=null){fileChooserCallback.onReceiveValue(null);fileChooserCallback=null;}if(webView!=null){webView.removeJavascriptInterface("PhawNative");webView.destroy();}network.shutdownNow();super.onDestroy();}
}