package com.phaw.ai;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.hardware.display.*;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.*;
import android.os.*;
import android.content.pm.ServiceInfo;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.util.concurrent.*;

public class ScreenCaptureService extends Service {
    public static final String ACTION_RESULT="com.phaw.ai.SCREEN_ANALYSIS_RESULT";
    private static final String CHANNEL="phaw_screen_capture";
    private static final int NOTIFICATION=7305;
    private static final String API="https://phaw-ai.phawshee903.workers.dev";
    private MediaProjection projection;
    private VirtualDisplay display;
    private ImageReader reader;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private volatile boolean analysisRunning=false;

    @Override public void onCreate(){super.onCreate();NotificationChannel c=new NotificationChannel(CHANNEL,"Phaw Screen Share",NotificationManager.IMPORTANCE_LOW);getSystemService(NotificationManager.class).createNotificationChannel(c);}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        Notification n=new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_view).setContentTitle("Phaw AI").setContentText("သင်ခွင့်ပြုထားသော Screen ကို တစ်ကြိမ်ဖတ်နေသည်").setOngoing(true).build();
        if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFICATION,n,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);else startForeground(NOTIFICATION,n);
        try{
            int result=intent.getIntExtra("resultCode",Activity.RESULT_CANCELED);
            Intent data;
            if(Build.VERSION.SDK_INT>=33)data=intent.getParcelableExtra("resultData",Intent.class);else data=intent.getParcelableExtra("resultData");
            if(result!=Activity.RESULT_OK||data==null)throw new Exception("Screen permission data မရရှိပါ။");
            MediaProjectionManager manager=(MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
            projection=manager.getMediaProjection(result,data);
            projection.registerCallback(new MediaProjection.Callback(){@Override public void onStop(){releaseCaptureResources();if(!analysisRunning)stopSelf();}},handler);
            capture();
        }catch(Exception e){broadcast("Screen ဖမ်းယူမရပါ။ "+e.getMessage());stopSelf();}
        return START_NOT_STICKY;
    }
    private void capture()throws Exception{
        android.util.DisplayMetrics dm=getResources().getDisplayMetrics();int width=dm.widthPixels,height=dm.heightPixels,density=dm.densityDpi;
        reader=ImageReader.newInstance(width,height,PixelFormat.RGBA_8888,2);
        display=projection.createVirtualDisplay("PhawOneTimeScreenCapture",width,height,density,DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,handler);
        reader.setOnImageAvailableListener(r->{
            Image image=null;
            try{
                image=r.acquireLatestImage();if(image==null)return;
                Image.Plane plane=image.getPlanes()[0];ByteBuffer buffer=plane.getBuffer();int pixel=plane.getPixelStride(),row=plane.getRowStride();
                Bitmap padded=Bitmap.createBitmap(width+(row-pixel*width)/pixel,height,Bitmap.Config.ARGB_8888);padded.copyPixelsFromBuffer(buffer);
                Bitmap original=Bitmap.createBitmap(padded,0,0,width,height);padded.recycle();
                float scale=Math.min(1f,1280f/Math.max(width,height));Bitmap small=Bitmap.createScaledBitmap(original,Math.max(1,(int)(width*scale)),Math.max(1,(int)(height*scale)),true);original.recycle();
                ByteArrayOutputStream out=new ByteArrayOutputStream();small.compress(Bitmap.CompressFormat.JPEG,70,out);small.recycle();
                String url="data:image/jpeg;base64,"+Base64.encodeToString(out.toByteArray(),Base64.NO_WRAP);
                releaseCaptureResources();analyze(url);
            }catch(Exception e){broadcast("Screen ဖတ်မရပါ။ "+e.getMessage());finishCapture();}
            finally{if(image!=null)image.close();}
        },handler);
    }
    private void analyze(String imageUrl){
        analysisRunning=true;
        network.execute(()->{HttpURLConnection c=null;try{
            JSONObject text=new JSONObject();text.put("type","text");text.put("text","ဤပုံသည် အသုံးပြုသူ၏ လက်ရှိဖုန်းမျက်နှာပြင် screenshot ဖြစ်သည်။ မြင်ရသော app၊ စာသား၊ ခလုတ်များနှင့် အခြေအနေကို တိတိကျကျဖတ်ပြီး မြန်မာလိုရှင်းပြပါ။ မမြင်ရသောအရာကို မခန့်မှန်းပါနှင့်။");
            JSONObject url=new JSONObject();url.put("url",imageUrl);JSONObject image=new JSONObject();image.put("type","image_url");image.put("image_url",url);
            JSONArray parts=new JSONArray();parts.put(text);parts.put(image);JSONObject msg=new JSONObject();msg.put("role","user");msg.put("content",parts);JSONArray messages=new JSONArray();messages.put(msg);JSONObject body=new JSONObject();body.put("messages",messages);
            c=(HttpURLConnection)new URL(API).openConnection();c.setRequestMethod("POST");c.setConnectTimeout(20000);c.setReadTimeout(60000);c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes("UTF-8"));}
            int status=c.getResponseCode();InputStream in=status<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)bytes.write(buf,0,n);JSONObject result=new JSONObject(new String(bytes.toByteArray(),"UTF-8"));if(status>=400)throw new Exception(result.optString("details",result.optString("error","Vision API error")));
            String answer=result.getJSONArray("choices").getJSONObject(0).getJSONObject("message").optString("content","Screen အဖြေမရပါ။");broadcast(answer);
        }catch(Exception e){broadcast("Screen ကို ခွဲခြမ်းစိတ်ဖြာမရပါ။ "+e.getMessage());}finally{if(c!=null)c.disconnect();finishCapture();}});
    }
    private void broadcast(String message){Intent i=new Intent(ACTION_RESULT);i.setPackage(getPackageName());i.putExtra("answer",message);sendBroadcast(i);}
    private void releaseCaptureResources(){try{if(display!=null)display.release();}catch(Exception ignored){}display=null;try{if(reader!=null)reader.close();}catch(Exception ignored){}reader=null;}
    private void finishCapture(){analysisRunning=false;releaseCaptureResources();try{if(projection!=null)projection.stop();}catch(Exception ignored){}projection=null;stopSelf();}
    @Override public void onDestroy(){releaseCaptureResources();try{if(projection!=null)projection.stop();}catch(Exception ignored){}projection=null;network.shutdownNow();stopForeground(true);super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}