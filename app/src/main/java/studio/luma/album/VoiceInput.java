package studio.luma.album;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.speech.*;
import java.util.List;

final class VoiceInput implements RecognitionListener {
    static final int PERMISSION=12;
    private final OrbitAssistant owner;
    private final SpeechRecognizer speech;
    private boolean closed;

    VoiceInput(MainActivity a,OrbitAssistant owner) {
        this.owner=owner;
        speech=Build.VERSION.SDK_INT>=31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(a)
            ?SpeechRecognizer.createOnDeviceSpeechRecognizer(a):SpeechRecognizer.createSpeechRecognizer(a);
        speech.setRecognitionListener(this);
    }
    void start() {
        Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE,"zh-CN")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,true);
        speech.startListening(intent);
    }
    void close() {
        closed=true;
        speech.cancel();
        speech.destroy();
    }
    private String first(Bundle result) {
        List<String> list=result.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
        return list==null || list.isEmpty()?"":list.get(0);
    }
    @Override public void onResults(Bundle result) {
        if(!closed)owner.voiceResult(first(result),true);
    }
    @Override public void onPartialResults(Bundle result) {
        if(!closed)owner.voiceResult(first(result),false);
    }
    @Override public void onError(int error) {
        if(!closed)owner.voiceResult("",true);
    }
    @Override public void onReadyForSpeech(Bundle b){}
    @Override public void onBeginningOfSpeech(){}
    @Override public void onEndOfSpeech(){}
    @Override public void onBufferReceived(byte[] b){}
    @Override public void onRmsChanged(float db){}
    @Override public void onEvent(int type,Bundle b){}
}
