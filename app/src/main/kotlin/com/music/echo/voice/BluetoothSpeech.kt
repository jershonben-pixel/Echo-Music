package echo.music.iad1tya.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import java.io.File

/**
 * La voz de Capuchino debe salir por la misma salida que la musica.
 * TextToSpeech no permite elegir dispositivo, asi que con Bluetooth
 * conectado se sintetiza a un archivo y se reproduce con MediaPlayer
 * indicando ese dispositivo Bluetooth como salida preferida.
 */
object BluetoothSpeech {
    private const val BT_ID = "capuchino-bt-file"
    private var player: MediaPlayer? = null
    private var pending: Pending? = null
    private class Pending(val engine: TextToSpeech, val text: String, val id: String, val file: File, val device: AudioDeviceInfo, val onDone: () -> Unit)
    private fun attributes(): AudioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private fun params(): Bundle = Bundle().apply {
        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
    }
    private fun bluetoothOutput(context: Context): AudioDeviceInfo? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val devices = try { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).toList() } catch (e: Exception) { emptyList() }
        for (type in listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_SPEAKER, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID)) {
            devices.firstOrNull { it.type == type }?.let { return it }
        }
        return null
    }
    private fun prepareRoute(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            if (am.mode != AudioManager.MODE_IN_CALL) am.mode = AudioManager.MODE_NORMAL
            try { am.stopBluetoothSco() } catch (e: Exception) {}
            try { @Suppress("DEPRECATION") am.isBluetoothScoOn = false } catch (e: Exception) {}
            try { @Suppress("DEPRECATION") am.isSpeakerphoneOn = false } catch (e: Exception) {}
        } catch (e: Exception) {}
    }
    fun speak(context: Context, engine: TextToSpeech?, text: String, id: String, onDone: () -> Unit): Int {
        if (engine == null) return TextToSpeech.ERROR
        stopPlayer(); prepareRoute(context)
        try { engine.setAudioAttributes(attributes()) } catch (e: Exception) {}
        val device = bluetoothOutput(context)
        if (device == null) return engine.speak(text, TextToSpeech.QUEUE_FLUSH, params(), id)
        val file = File(context.cacheDir, "capuchino-bt.wav")
        try { if (file.exists()) file.delete() } catch (e: Exception) {}
        pending = Pending(engine, text, id, file, device, onDone)
        val result = try { engine.synthesizeToFile(text, params(), file, BT_ID) } catch (e: Exception) { TextToSpeech.ERROR }
        if (result != TextToSpeech.SUCCESS) { pending = null; return engine.speak(text, TextToSpeech.QUEUE_FLUSH, params(), id) }
        return TextToSpeech.SUCCESS
    }
    fun handleDone(utteranceId: String?): Boolean {
        if (utteranceId != BT_ID) return false
        val p = pending ?: return true
        pending = null
        if (!play(p)) fallback(p)
        return true
    }
    fun handleError(utteranceId: String?): Boolean {
        if (utteranceId != BT_ID) return false
        val p = pending ?: return true
        pending = null; fallback(p); return true
    }
    private fun fallback(p: Pending) {
        val result = try { p.engine.speak(p.text, TextToSpeech.QUEUE_FLUSH, params(), p.id) } catch (e: Exception) { TextToSpeech.ERROR }
        if (result != TextToSpeech.SUCCESS) p.onDone()
    }
    private fun play(p: Pending): Boolean {
        if (!p.file.exists() || p.file.length() == 0L) return false
        return try {
            val mp = MediaPlayer(); player = mp
            mp.setAudioAttributes(attributes())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) mp.setPreferredDevice(p.device)
            mp.setDataSource(p.file.absolutePath); mp.setVolume(1.0f, 1.0f)
            mp.setOnCompletionListener { stopPlayer(); p.onDone() }
            mp.setOnErrorListener { _, _, _ -> stopPlayer(); fallback(p); true }
            mp.prepare(); mp.start(); true
        } catch (e: Exception) { stopPlayer(); false }
    }
    private fun stopPlayer() {
        try { player?.stop() } catch (e: Exception) {}
        try { player?.release() } catch (e: Exception) {}
        player = null
    }
}
