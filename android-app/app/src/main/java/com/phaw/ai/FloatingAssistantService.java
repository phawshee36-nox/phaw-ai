package com.phaw.ai;

import android.app.*;
import android.content.pm.ServiceInfo;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.provider.Settings;
import android.speech.*;
import android.speech.tts.TextToSpeech;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.Locale;

public class FloatingAssistantService extends Service {
    private static final String CHANNEL_ID="phaw_floating_assistant";
    private static final int NOTIFICATION_ID=7301;
    private static final String API="https://phaw-ai.phawshee903.workers.dev";
    private WindowManager wm;
    private View bubble,panel;
    private WindowManager.LayoutParams bubbleParams,panelParams;
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private boolean voiceOutput=true, listening=false;
    private final JSONArray voiceHistory=new JSONArray();
    private TextView answerView,voiceButton,speakerButton;
    private final ExecutorService network=Executors.newSingleThreadExecutor();

    @Override public void onCreate(){
        super.onCreate(); createNotificationChannel();
        if(Build.VERSION.SDK_INT>=34)startForeground(NOTIFICATION_ID,buildNotification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(NOTIFICATION_ID,buildNotification());
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        tts=new TextToSpeech(this,status->{if(status==TextToSpeech.SUCCESS&&tts!=null){int r=tts.setLanguage(Locale.forLanguageTag("my-MM"));if(r==TextToSpeech.LANG_MISSING_DATA||r==TextToSpeech.LANG_NOT_SUPPORTED)tts.setLanguage(new Locale("my"));}});
        showBubble();
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent!=null&&"STOP".equals(intent.getAction())){stopSelf();return START_NOT_STICKY;}
        if(bubble==null)showBubble();return START_STICKY;
    }
    private Notification buildNotification(){
        Intent open=new Intent(this,MainActivity.class);open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pi=PendingIntent.getActivity(this,1,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Intent stop=new Intent(this,FloatingAssistantService.class);stop.setAction("STOP");
        PendingIntent sp=PendingIntent.getService(this,2,stop,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL_ID):new Notification.Builder(this);
        return b.setSmallIcon(android.R.drawable.ic_dialog_info).setContentTitle("Phaw AI အသင့်ရှိနေပါတယ်").setContentText("Floating ခလုတ်ကိုနှိပ်ပြီး အသံနဲ့ တိုက်ရိုက်စကားပြောနိုင်ပါတယ်").setContentIntent(pi).setOngoing(true).addAction(android.R.drawable.ic_menu_close_clear_cancel,"ပိတ်မယ်",sp).build();
    }
    private void createNotificationChannel(){if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel(CHANNEL_ID,"Phaw AI Floating Assistant",NotificationManager.IMPORTANCE_LOW);getSystemService(NotificationManager.class).createNotificationChannel(c);}}
    private int dp(float n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private GradientDrawable bg(int color,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(18));d.setStroke(dp(1),stroke);return d;}
    private int overlayType(){return Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;}
    private void showBubble(){
        if(Build.VERSION.SDK_INT>=23&&!Settings.canDrawOverlays(this))return;if(bubble!=null)return;
        TextView b=new TextView(this);b.setText("✿");b.setTextColor(Color.WHITE);b.setTextSize(27);b.setGravity(Gravity.CENTER);
        GradientDrawable g=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{Color.rgb(108,67,141),Color.rgb(189,141,224)});g.setShape(GradientDrawable.OVAL);g.setStroke(dp(2),Color.rgb(220,185,245));b.setBackground(g);b.setElevation(dp(10));b.setContentDescription("Phaw AI voice assistant");
        int size=dp(56);bubbleParams=new WindowManager.LayoutParams(size,size,overlayType(),WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        bubbleParams.gravity=Gravity.END|Gravity.CENTER_VERTICAL;bubbleParams.x=dp(10);
        b.setOnTouchListener(new View.OnTouchListener(){int sx,sy;float dx,dy;boolean moved;
            public boolean onTouch(View v,MotionEvent e){switch(e.getAction()){
                case MotionEvent.ACTION_DOWN:sx=bubbleParams.x;sy=bubbleParams.y;dx=e.getRawX();dy=e.getRawY();moved=false;return true;
                case MotionEvent.ACTION_MOVE:int x=(int)(dx-e.getRawX()),y=(int)(e.getRawY()-dy);if(Math.abs(x)>dp(7)||Math.abs(y)>dp(7))moved=true;bubbleParams.x=Math.max(0,sx+x);bubbleParams.y=sy+y;try{wm.updateViewLayout(bubble,bubbleParams);}catch(Exception ignored){}return true;
                case MotionEvent.ACTION_UP:if(!moved)togglePanel();return true;
            }return false;}});
        bubble=b;try{wm.addView(bubble,bubbleParams);}catch(Exception e){bubble=null;}
    }
    private void togglePanel(){if(panel==null)showPanel();else hidePanel();}
    private TextView button(String label,int color){TextView v=new TextView(this);v.setText(label);v.setTextColor(Color.WHITE);v.setTextSize(14);v.setGravity(Gravity.CENTER);v.setPadding(dp(10),dp(12),dp(10),dp(12));v.setBackground(bg(color,Color.rgb(103,74,126)));return v;}
    private void showPanel(){
        if(panel!=null)return;
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(14),dp(14),dp(14),dp(14));root.setBackground(bg(Color.rgb(27,22,35),Color.rgb(168,121,213)));root.setElevation(dp(15));
        TextView title=new TextView(this);title.setText("✿  Phaw AI");title.setTextColor(Color.rgb(229,202,249));title.setTextSize(18);title.setPadding(0,0,0,dp(8));root.addView(title);
        answerView=new TextView(this);answerView.setText("Phaw နားထောင်ဖို့ အသင့်ပါ။ မိုက်ခလုတ်ကိုနှိပ်ပြီး ပြောပါ။");answerView.setTextColor(Color.WHITE);answerView.setTextSize(14);answerView.setMaxLines(5);answerView.setPadding(dp(10),dp(10),dp(10),dp(10));answerView.setBackground(bg(Color.rgb(42,34,52),Color.rgb(70,56,86)));root.addView(answerView,new LinearLayout.LayoutParams(-1,-2));
        LinearLayout row=new LinearLayout(this);row.setOrientation(LinearLayout.HORIZONTAL);row.setPadding(0,dp(10),0,0);
        voiceButton=button("🎙️  ပြောမယ်",Color.rgb(105,61,139));row.addView(voiceButton,new LinearLayout.LayoutParams(0,-2,1));speakerButton=button("🔊 ဖွင့်",Color.rgb(64,54,75));LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(0,-2,1);sp.leftMargin=dp(6);row.addView(speakerButton,sp);root.addView(row);
        LinearLayout row2=new LinearLayout(this);row2.setOrientation(LinearLayout.HORIZONTAL);row2.setPadding(0,dp(7),0,0);
        TextView open=button("စာ/ပုံ Chat",Color.rgb(64,54,75));row2.addView(open,new LinearLayout.LayoutParams(0,-2,1));
        TextView screen=button("စခရင်ကြည့်",Color.rgb(78,61,104));LinearLayout.LayoutParams scp=new LinearLayout.LayoutParams(0,-2,1);scp.leftMargin=dp(6);row2.addView(screen,scp);
        TextView close=button("ပိတ်",Color.rgb(104,49,64));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(58),-2);cp.leftMargin=dp(6);row2.addView(close,cp);root.addView(row2);
        voiceButton.setOnClickListener(v->startListening());speakerButton.setOnClickListener(v->{voiceOutput=!voiceOutput;speakerButton.setText(voiceOutput?"🔊 ဖွင့်":"🔇 ပိတ်");if(!voiceOutput&&tts!=null)tts.stop();});
        open.setOnClickListener(v->{hidePanel();Intent i=new Intent(this,MainActivity.class);i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(i);});
        screen.setOnClickListener(v->{hidePanel();Intent i=new Intent(this,MainActivity.class);i.setAction("com.phaw.ai.SHARE_SCREEN_ONCE");i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(i);});
        close.setOnClickListener(v->hidePanel());
        panel=root;panelParams=new WindowManager.LayoutParams(dp(285),-2,overlayType(),WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
        panelParams.gravity=Gravity.END|Gravity.CENTER_VERTICAL;panelParams.x=dp(76);panelParams.y=bubbleParams==null?0:bubbleParams.y;
        try{wm.addView(panel,panelParams);}catch(Exception e){panel=null;}
    }
    private void hidePanel(){if(panel!=null){try{wm.removeView(panel);}catch(Exception ignored){}panel=null;answerView=null;voiceButton=null;speakerButton=null;}}
    private void updateAnswer(String text){new Handler(Looper.getMainLooper()).post(()->{if(answerView!=null)answerView.setText(text);});}
    private void startListening(){
        if(checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)!=android.content.pm.PackageManager.PERMISSION_GRANTED){updateAnswer("မိုက်ခရိုဖုန်းခွင့်ပြုချက် တောင်းနေပါတယ်...");Intent permission=new Intent(this,MainActivity.class);permission.setAction("com.phaw.ai.REQUEST_MIC_PERMISSION");permission.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(permission);return;}
        if(!SpeechRecognizer.isRecognitionAvailable(this)){updateAnswer("ဖုန်းမှာ Google Speech Services မရှိသေးပါ။");return;}
        try{
            if(Build.VERSION.SDK_INT>=34)startForeground(NOTIFICATION_ID,buildNotification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE|ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            if(recognizer!=null){recognizer.destroy();recognizer=null;}
            recognizer=SpeechRecognizer.createSpeechRecognizer(this);
            recognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){listening=true;updateAnswer("နားထောင်နေပါတယ်...");}
                public void onBeginningOfSpeech(){} public void onRmsChanged(float r){} public void onBufferReceived(byte[] b){}
                public void onEndOfSpeech(){updateAnswer("အသံကို စာသားပြောင်းနေပါတယ်...");}
                public void onError(int e){listening=false;updateAnswer(e==SpeechRecognizer.ERROR_NO_MATCH?"စကားသံ မကြားရပါ။ ထပ်နှိပ်ပြီး ပြောပါ။":"အသံဖမ်းမရပါ။ မိုက်ခွင့်ပြုချက်နဲ့ Speech Services ကို စစ်ပါ။");}
                public void onResults(Bundle b){listening=false;ArrayList<String> a=b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);if(a!=null&&!a.isEmpty())askPhaw(a.get(0));else updateAnswer("စကားသံ မရရှိပါ။");}
                public void onPartialResults(Bundle b){} public void onEvent(int e,Bundle b){}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);i.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"my-MM");i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE,"my-MM");i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            recognizer.startListening(i);
        }catch(SecurityException e){updateAnswer("Android က နောက်ခံမိုက်ခရိုဖုန်းအသုံးပြုခွင့် မပေးသေးပါ။ Phaw AI App ကို အရင်ဖွင့်ပြီး ထပ်စမ်းပါ။");}
        catch(Exception e){updateAnswer("အသံစနစ် စတင်မရပါ။ "+e.getMessage());}
    }
    private void askPhaw(String text){
        updateAnswer("သင်: "+text+"\nPhaw စဉ်းစားနေပါတယ်...");
        network.execute(()->{
            HttpURLConnection c=null;
            try{
                JSONObject user=new JSONObject();user.put("role","user");user.put("content",text);
                voiceHistory.put(user);while(voiceHistory.length()>12)voiceHistory.remove(0);
                JSONObject body=new JSONObject();body.put("messages",voiceHistory);
                c=(HttpURLConnection)new URL(API).openConnection();c.setRequestMethod("POST");c.setConnectTimeout(20000);c.setReadTimeout(60000);c.setDoOutput(true);c.setRequestProperty("Content-Type","application/json");
                try(OutputStream out=c.getOutputStream()){out.write(body.toString().getBytes("UTF-8"));}
                int status=c.getResponseCode();InputStream in=status<400?c.getInputStream():c.getErrorStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)bytes.write(buf,0,n);
                JSONObject result=new JSONObject(new String(bytes.toByteArray(),"UTF-8"));
                if(status>=400)throw new Exception(result.optString("details",result.optString("error","API Error")));
                JSONArray choices=result.optJSONArray("choices");if(choices==null||choices.length()==0)throw new Exception("AI အဖြေမရရှိပါ");
                String answer=choices.getJSONObject(0).getJSONObject("message").optString("content","အဖြေမရရှိပါ");
                JSONObject assistant=new JSONObject();assistant.put("role","assistant");assistant.put("content",answer);voiceHistory.put(assistant);while(voiceHistory.length()>12)voiceHistory.remove(0);
                updateAnswer("သင်: "+text+"\n\nPhaw: "+answer);
                if(voiceOutput&&tts!=null)new Handler(Looper.getMainLooper()).post(()->{if(tts!=null)tts.speak(answer,TextToSpeech.QUEUE_FLUSH,null,"phaw-floating-answer");});
            }catch(Exception e){updateAnswer("ချိတ်ဆက်မှု အမှား: "+e.getMessage());}
            finally{if(c!=null)c.disconnect();}
        });
    }
    private void removeBubble(){if(bubble!=null){try{wm.removeView(bubble);}catch(Exception ignored){}bubble=null;}hidePanel();}
    @Override public void onDestroy(){removeBubble();if(recognizer!=null){recognizer.destroy();recognizer=null;}if(tts!=null){tts.stop();tts.shutdown();tts=null;}network.shutdownNow();super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}