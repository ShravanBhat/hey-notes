package io.github.heynotes

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/** Android starts this at boot when Hey Notes is the default assistant. */
class AssistantService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startForegroundService(Intent(this, ListenService::class.java))
        }
    }
}

class AssistantSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        object : VoiceInteractionSession(this) {
            override fun onShow(args: Bundle?, showFlags: Int) {
                super.onShow(args, showFlags)
                startAssistantActivity(Intent(context, MainActivity::class.java))
                hide()
            }
        }
}

/** Android requires an assistant to declare a recognizer. This one declines requests. */
class StubRecognitionService : RecognitionService() {
    override fun onStartListening(intent: Intent, callback: Callback) = callback.error(SpeechRecognizer.ERROR_CLIENT)
    override fun onCancel(callback: Callback) = Unit
    override fun onStopListening(callback: Callback) = Unit
}
