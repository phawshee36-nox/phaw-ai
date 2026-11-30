package com.phaw.ai;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.webkit.JavascriptInterface;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.graphics.Color;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final int REQUEST_AUDIO = 7302;
    private static final int REQUEST_IMAGE = 7303;
    private WebView webView;
    private boolean overlayPromptShown = false;
    private SpeechRecognizer speechRecognizer;
    private TextToSpeech textToSpeech;
    private ValueCallback<Uri[]> fileChooserCallback;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(23, 17, 31));
        getWindow().setNavigationBarColor(Color.rgb(16, 13, 22));
        getWindow().getDecorView().setSystemUiVisibility(0);

        textToSpeech = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS && textToSpeech != null) {
                int result = textToSpeech.setLanguage(Locale.forLanguageTag("my-MM"));
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    textToSpeech.setLanguage(Locale.getDefault());
                }
            }
        });

        webView = new WebView(this);
        webView.setBackgroundColor(Color.rgb(16, 13, 22));
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setLoadsImagesAutomatically(true);
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setSupportZoom(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(true);
        webView.addJavascriptInterface(new NativeBridge(), "PhawNative");
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                if ("phaw-ai.onrender.com".equalsIgnoreCase(uri.getHost()) && "https".equalsIgnoreCase(uri.getScheme())) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (Exception ignored) {}
                return true;
            }
        });
        webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileChooserCallback != null) fileChooserCallback.onReceiveValue(null);
                fileChooserCallback = callback;
                Intent intent = new Intent(Intent.ACTION_GET_CONTENT);
                intent.addCategory(Intent.CATEGORY_OPENABLE);
                intent.setType("*/*");
                String[] accepted = params.getAcceptTypes();
                if (accepted != null && accepted.length > 0) {
                    java.util.ArrayList<String> mimeTypes = new java.util.ArrayList<>();
                    for (String item : accepted) {
                        if (item == null) continue;
                        for (String type : item.split(",")) {
                            String clean = type.trim();
                            if (clean.contains("/") && !mimeTypes.contains(clean)) mimeTypes.add(clean);
                        }
                    }
                    if (!mimeTypes.isEmpty()) intent.putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes.toArray(new String[0]));
                }
                try { startActivityForResult(Intent.createChooser(intent, "Phaw AI အတွက် ပုံရွေးပါ"), REQUEST_IMAGE); }
                catch (Exception e) { fileChooserCallback = null; callback.onReceiveValue(null); return false; }
                return true;
            }
        });
        setContentView(webView);
        if (savedInstanceState == null) webView.loadUrl("https://phaw-ai.onrender.com/");
        else webView.restoreState(savedInstanceState);
    }

    private class NativeBridge {
        @JavascriptInterface public void startListening() {
            runOnUiThread(() -> {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_AUDIO);
                } else beginSpeechRecognition();
            });
        }
        @JavascriptInterface public void speakText(String text) {
            runOnUiThread(() -> {
                if (textToSpeech != null && text != null && !text.trim().isEmpty()) {
                    textToSpeech.speak(text, TextToSpeech.QUEUE_FLUSH, null, "phaw-answer");
                }
            });
        }
        @JavascriptInterface public void stopSpeaking() {
            runOnUiThread(() -> { if (textToSpeech != null) textToSpeech.stop(); });
        }
    }

    private void beginSpeechRecognition() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            sendSpeechError("ဒီဖုန်းမှာ Speech Recognition ဝန်ဆောင်မှု မရှိသေးပါ။ Google Speech Services ကို စစ်ဆေးပါ။");
            return;
        }
        if (speechRecognizer != null) speechRecognizer.destroy();
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this);
        speechRecognizer.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle params) {}
            @Override public void onBeginningOfSpeech() {}
            @Override public void onRmsChanged(float rmsdB) {}
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() { sendSpeechStatus("အသံဖမ်းပြီး စာသားပြောင်းနေသည်..."); }
            @Override public void onError(int error) {
                String message = error == SpeechRecognizer.ERROR_NO_MATCH ? "စကားသံ မကြားရပါ။ ထပ်စမ်းပါ။" : "အသံဖမ်းမရပါ။ မိုက်ခရိုဖုန်းနှင့် Google Speech Services ကို စစ်ဆေးပါ။";
                sendSpeechError(message);
            }
            @Override public void onResults(Bundle results) {
                ArrayList<String> matches = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (matches != null && !matches.isEmpty()) {
                    String value = matches.get(0);
                    webView.evaluateJavascript("window.PhawNativeSpeechResult(" + org.json.JSONObject.quote(value) + ")", null);
                } else sendSpeechError("စကားသံကို စာသားပြောင်းမရပါ။");
            }
            @Override public void onPartialResults(Bundle partialResults) {}
            @Override public void onEvent(int eventType, Bundle params) {}
        });
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "my-MM");
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "my-MM");
        intent.putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        intent.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
        try { speechRecognizer.startListening(intent); }
        catch (Exception e) { sendSpeechError("အသံစနစ် စတင်မရပါ။ ထပ်စမ်းပါ။"); }
    }

    private void sendSpeechError(String message) {
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript("window.PhawNativeSpeechError(" + org.json.JSONObject.quote(message) + ")", null);
        });
    }
    private void sendSpeechStatus(String message) {
        runOnUiThread(() -> {
            if (webView != null) webView.evaluateJavascript("window.PhawNativeSpeechError(" + org.json.JSONObject.quote(message) + ")", null);
        });
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_AUDIO) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) beginSpeechRecognition();
            else sendSpeechError("မိုက်ခရိုဖုန်း ခွင့်ပြုချက် မရသေးပါ။ App Settings မှာ ခွင့်ပြုပါ။");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_IMAGE && fileChooserCallback != null) {
            Uri[] result = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null) result = new Uri[]{data.getData()};
            fileChooserCallback.onReceiveValue(result);
            fileChooserCallback = null;
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Settings.canDrawOverlays(this)) {
            startFloatingAssistant();
        } else if (!overlayPromptShown) {
            overlayPromptShown = true;
            new AlertDialog.Builder(this)
                .setTitle("Phaw AI Floating ခလုတ်")
                .setMessage("တခြား App တွေသုံးနေချိန်မှာပါ Phaw အဝိုင်းလေးကို မျက်နှာပြင်ပေါ်မှာ ပြထားနိုင်ဖို့ “Display over other apps” ခွင့်ပြုချက်လိုပါတယ်။ ခွင့်ပြုမလား။")
                .setNegativeButton("နောက်မှ", (dialog, which) -> dialog.dismiss())
                .setPositiveButton("ခွင့်ပြုမယ်", (dialog, which) -> {
                    Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName()));
                    startActivity(intent);
                }).show();
        }
    }

    private void startFloatingAssistant() {
        Intent intent = new Intent(this, FloatingAssistantService.class);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent);
        else startService(intent);
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (webView != null) webView.saveState(outState);
    }
    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack(); else super.onBackPressed();
    }
    @Override protected void onDestroy() {
        if (speechRecognizer != null) { speechRecognizer.destroy(); speechRecognizer = null; }
        if (textToSpeech != null) { textToSpeech.stop(); textToSpeech.shutdown(); textToSpeech = null; }
        if (fileChooserCallback != null) { fileChooserCallback.onReceiveValue(null); fileChooserCallback = null; }
        if (webView != null) { webView.removeJavascriptInterface("PhawNative"); webView.destroy(); }
        super.onDestroy();
    }
}