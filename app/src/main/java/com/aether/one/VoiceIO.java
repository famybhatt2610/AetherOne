package com.aether.one;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Ears and mouth, created LAZILY: nothing is allocated until the first time
 * you talk or the assistant speaks, which keeps launch memory minimal.
 *
 *  - active listening: one command (TALK / mic key)
 *  - passive listening: waits for the wake word
 *  - speech language: Auto, English (India / UK) or Hindi
 *  - replies containing Hindi (Devanagari) are spoken with a Hindi voice automatically
 * Main thread only.
 */
final class VoiceIO implements RecognitionListener, TextToSpeech.OnInitListener {

    interface Listener {
        void onListening();
        void onLevel(float db);
        void onPartial(String text);
        void onHeard(String text);
        void onWake(String rest);
        void onNothing();
        void onSpoken();
    }

    private static final Locale HINDI = new Locale("hi", "IN");

    private final Context ctx;
    private final Listener l;
    private final Handler h = new Handler(Looper.getMainLooper());
    private SpeechRecognizer sr;
    private TextToSpeech tts;
    private Boolean recogAvailable;
    private boolean ttsReady, ttsFailed, passive, busy, passiveWanted;
    private String wake = "jarvis", lang = "auto", pending;
    private Locale ttsLocale;

    private final Runnable restart = new Runnable() {
        @Override public void run() { if (passiveWanted && !busy) start(true); }
    };
    private final Runnable spokenCb = new Runnable() {
        @Override public void run() { h.removeCallbacks(this); l.onSpoken(); }
    };

    VoiceIO(Context c, Listener l) { this.ctx = c; this.l = l; }

    boolean canListen() {
        if (recogAvailable == null) recogAvailable = SpeechRecognizer.isRecognitionAvailable(ctx);
        return recogAvailable;
    }

    boolean isActive() { return busy && !passive; }

    void setWakeWord(String w) {
        String s = w == null ? "" : w.toLowerCase(Locale.ROOT).trim();
        wake = s.isEmpty() ? "jarvis" : s;
    }

    /** "auto", "en-IN", "en-GB" or "hi-IN". */
    void setLanguage(String tag) {
        lang = tag == null || tag.isEmpty() ? "auto" : tag;
        ttsLocale = null;
    }

    private Locale baseLocale() {
        switch (lang) {
            case "hi-IN": return HINDI;
            case "en-GB": return Locale.UK;
            case "en-IN": return new Locale("en", "IN");
            default: return Locale.getDefault();
        }
    }

    // ---------------------------------------------------------------- listening

    void listen() { passiveWanted = false; start(false); }

    void listenPassive() { passiveWanted = true; if (!busy) start(true); }

    void stopPassive() {
        passiveWanted = false;
        h.removeCallbacks(restart);
        if (busy && passive) cancel();
    }

    void cancel() {
        h.removeCallbacks(restart);
        if (sr != null) sr.cancel();
        busy = false;
    }

    private void start(boolean p) {
        if (!canListen()) return;
        if (sr == null) {
            sr = SpeechRecognizer.createSpeechRecognizer(ctx);
            sr.setRecognitionListener(this);
        }
        h.removeCallbacks(restart);
        if (busy) sr.cancel();
        passive = p;
        busy = true;
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        i.putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, ctx.getPackageName());
        if (!"auto".equals(lang)) i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang);
        try { sr.startListening(i); } catch (Exception e) { busy = false; if (!p) l.onNothing(); }
    }

    // ---------------------------------------------------------------- speaking

    void speak(String text) {
        if (text == null || text.trim().isEmpty() || ttsFailed) { h.post(spokenCb); return; }
        if (tts == null) tts = new TextToSpeech(ctx, this);
        // Safety net: never leave the HUD stuck in "speaking" if the TTS engine
        // is missing, slow to start or forgets to report that it finished.
        h.removeCallbacks(spokenCb);
        h.postDelayed(spokenCb, 6000 + text.length() * 90L);
        if (!ttsReady) { pending = text; return; }
        cancel();
        Locale want = hasDevanagari(text) ? HINDI : baseLocale();
        if (!want.equals(ttsLocale)) {
            int r = tts.setLanguage(want);
            if (r < TextToSpeech.LANG_AVAILABLE && want != HINDI) tts.setLanguage(Locale.US);
            ttsLocale = want;
        }
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u" + SystemClock.uptimeMillis());
    }

    void stopSpeaking() { h.removeCallbacks(spokenCb); if (tts != null) tts.stop(); }

    /** Frees the recognizer + TTS connection (called when the TV leaves the home screen for long). */
    void release() {
        cancel();
        if (sr != null) { sr.destroy(); sr = null; }
        h.removeCallbacks(spokenCb);
        if (tts != null) { tts.shutdown(); tts = null; ttsReady = false; ttsLocale = null; }
    }

    private static boolean hasDevanagari(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'ऀ' && c <= 'ॿ') return true;
        }
        return false;
    }

    @Override public void onInit(int status) {
        if (status != TextToSpeech.SUCCESS || tts == null) {
            ttsFailed = true;           // no usable voice engine on this TV
            pending = null;
            h.post(spokenCb);
            return;
        }
        tts.setPitch(0.92f);
        tts.setSpeechRate(1.02f);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onDone(String id) { h.post(spokenCb); }
            @Override public void onError(String id) { h.post(spokenCb); }
        });
        ttsReady = true;
        if (pending != null) { String p = pending; pending = null; speak(p); }
    }

    // ---------------------------------------------------------------- recognition callbacks

    @Override public void onReadyForSpeech(Bundle b) { if (!passive) l.onListening(); }
    @Override public void onBeginningOfSpeech() { }
    @Override public void onRmsChanged(float db) { if (!passive) l.onLevel(db); }
    @Override public void onBufferReceived(byte[] b) { }
    @Override public void onEndOfSpeech() { }
    @Override public void onEvent(int type, Bundle b) { }

    @Override public void onPartialResults(Bundle b) {
        String t = first(b);
        if (t != null && !passive) l.onPartial(t);
    }

    @Override public void onResults(Bundle b) {
        if (!busy) return;   // ignore results that arrive after we cancelled
        busy = false;
        String t = first(b);
        if (passive) {
            String rest = afterWake(t);
            if (rest != null) l.onWake(rest); else h.postDelayed(restart, 250);
        } else {
            if (t == null || t.trim().isEmpty()) l.onNothing(); else l.onHeard(t);
        }
    }

    @Override public void onError(int error) {
        if (!busy) return;   // errors after a deliberate cancel are expected
        busy = false;
        if (passive) {
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) return;
            h.postDelayed(restart, error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ? 1500 : 300);
        } else {
            l.onNothing();
        }
    }

    private String afterWake(String t) {
        if (t == null) return null;
        String lt = t.toLowerCase(Locale.ROOT);
        int i = lt.indexOf(wake);
        if (i < 0 && wake.equals("jarvis")) { i = lt.indexOf("जार्विस"); if (i >= 0) return t.substring(i + 7).trim(); }
        if (i < 0) return null;
        return t.substring(i + wake.length()).replaceFirst("^[\\s,.!?]+", "").trim();
    }

    private static String first(Bundle b) {
        if (b == null) return null;
        ArrayList<String> r = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return r != null && !r.isEmpty() ? r.get(0) : null;
    }
}
