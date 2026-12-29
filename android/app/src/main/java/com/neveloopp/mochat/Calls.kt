package com.neveloopp.mochat

import android.app.*
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.neveloopp.mochat.data.Repository
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import org.webrtc.*
import java.util.UUID

data class Call(val id: String, val chatId: String, val peerId: String, val name: String, val video: Boolean, val incoming: Boolean, val status: String)

/** Llamadas 1 a 1. La senalizacion viaja como mensajes Signal; el audio y video van cifrados con DTLS-SRTP. */
object Calls {
    val call = MutableStateFlow<Call?>(null)
    val remote = MutableStateFlow<VideoTrack?>(null)
    val local = MutableStateFlow<VideoTrack?>(null)
    val egl: EglBase by lazy { EglBase.create() }
    private lateinit var app: Context
    private lateinit var repository: Repository
    private val main = Handler(Looper.getMainLooper())
    private var pc: PeerConnection? = null
    private var capturer: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var audio: AudioTrack? = null
    private var offer: String? = null
    private val pending = mutableListOf<IceCandidate>()
    private var ready = false
    private var ringtone: Ringtone? = null
    private val factory by lazy {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
        PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory()
    }

    fun init(context: Context, source: Repository) { app = context.applicationContext; repository = source }

    private fun signal(target: Call, action: String, extra: JSONObject = JSONObject()) =
        repository.signalCall(target.chatId, target.peerId, extra.put("id", target.id).put("action", action).put("video", target.video))

    private fun screen() = Intent(app, CallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private val timeout = Runnable { if (call.value?.status != "connected") hangup() }

    fun start(chatId: String, peerId: String, name: String, video: Boolean) {
        if (call.value != null) return
        val next = Call(UUID.randomUUID().toString(), chatId, peerId, name, video, false, "calling")
        call.value = next
        main.postDelayed(timeout, 45_000)
        val connection = connect(next) ?: return hangup()
        connection.createOffer(sdp { description ->
            connection.setLocalDescription(sdp(), description)
            signal(next, "offer", JSONObject().put("sdp", description.description))
        }, MediaConstraints())
    }

    fun accept() {
        val current = call.value ?: return
        val sdpText = offer ?: return
        stopRinging()
        call.value = current.copy(status = "connecting")
        val connection = connect(current) ?: return hangup()
        connection.setRemoteDescription(sdp(set = {
            flush()
            connection.createAnswer(sdp { answer ->
                connection.setLocalDescription(sdp(), answer)
                signal(current, "answer", JSONObject().put("sdp", answer.description))
            }, MediaConstraints())
        }), SessionDescription(SessionDescription.Type.OFFER, sdpText))
    }

    fun onSignal(chatId: String, peerId: String, name: String, content: JSONObject, at: Long) {
        main.post {
            val id = content.optString("id")
            val current = call.value
            when (content.optString("action")) {
                "offer" -> {
                    val next = Call(id, chatId, peerId, name, content.optBoolean("video"), true, "ringing")
                    if (System.currentTimeMillis() - at > 60_000) notify(next, "Llamada perdida", false)
                    else if (current != null) signal(next, "end")
                    else {
                        offer = content.optString("sdp")
                        pending.clear()
                        call.value = next
                        ring(next)
                    }
                }
                "answer" -> if (current?.id == id && current.peerId == peerId && !current.incoming) {
                    call.value = current.copy(status = "connecting")
                    pc?.setRemoteDescription(sdp(set = { flush() }), SessionDescription(SessionDescription.Type.ANSWER, content.optString("sdp")))
                }
                "ice" -> if (current?.id == id && current.peerId == peerId) {
                    val candidate = IceCandidate(content.optString("mid"), content.optInt("line"), content.optString("candidate"))
                    if (ready) pc?.addIceCandidate(candidate) else pending.add(candidate)
                }
                "end" -> if (current?.id == id && current.peerId == peerId) close()
            }
        }
    }

    private fun flush() = main.post {
        ready = true
        pending.forEach { pc?.addIceCandidate(it) }
        pending.clear()
    }.let {}

    fun hangup() {
        call.value?.let { signal(it, "end") }
        close()
    }

    private fun connect(target: Call): PeerConnection? {
        val config = PeerConnection.RTCConfiguration(listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()))
        config.sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        val connection = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onIceCandidate(candidate: IceCandidate?) {
                candidate?.let { signal(target, "ice", JSONObject().put("mid", it.sdpMid).put("line", it.sdpMLineIndex).put("candidate", it.sdp)) }
            }
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) {
                main.post {
                    if (call.value?.id != target.id) return@post
                    if (state == PeerConnection.IceConnectionState.CONNECTED) call.value = call.value?.copy(status = "connected")
                    if (state == PeerConnection.IceConnectionState.FAILED) {
                        android.widget.Toast.makeText(app, "No se pudo conectar la llamada (falta un servidor TURN)", android.widget.Toast.LENGTH_LONG).show()
                        hangup()
                    }
                }
            }
            override fun onTrack(transceiver: RtpTransceiver?) { (transceiver?.receiver?.track() as? VideoTrack)?.let { remote.value = it } }
            override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {}
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
            override fun onAddStream(stream: MediaStream?) {}
            override fun onRemoveStream(stream: MediaStream?) {}
            override fun onDataChannel(channel: DataChannel?) {}
            override fun onRenegotiationNeeded() {}
        }) ?: return null
        pc = connection
        audio = factory.createAudioTrack("audio", factory.createAudioSource(MediaConstraints())).also { connection.addTrack(it, listOf("mochat")) }
        if (target.video) runCatching {
            val cameras = Camera2Enumerator(app)
            val name = cameras.deviceNames.firstOrNull { cameras.isFrontFacing(it) } ?: cameras.deviceNames.first()
            val camera = cameras.createCapturer(name, null)
            val source = factory.createVideoSource(false)
            helper = SurfaceTextureHelper.create("camara", egl.eglBaseContext)
            camera.initialize(helper, app, source.capturerObserver)
            camera.startCapture(960, 540, 30)
            capturer = camera
            local.value = factory.createVideoTrack("video", source).also { connection.addTrack(it, listOf("mochat")) }
        }
        val manager = app.getSystemService(AudioManager::class.java)
        manager.mode = AudioManager.MODE_IN_COMMUNICATION
        manager.isSpeakerphoneOn = target.video
        return connection
    }

    fun mute(value: Boolean) { audio?.setEnabled(!value) }
    fun camera(value: Boolean) { local.value?.setEnabled(value) }
    fun flip() { capturer?.switchCamera(null) }
    fun speaker(value: Boolean) { app.getSystemService(AudioManager::class.java).isSpeakerphoneOn = value }

    private fun ring(next: Call) {
        main.postDelayed(timeout, 45_000)
        ringtone = RingtoneManager.getRingtone(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.also { it.play() }
        notify(next, if (next.video) "Videollamada entrante" else "Llamada entrante", true)
        if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) app.startActivity(screen())
    }

    private fun notify(target: Call, text: String, ringing: Boolean) {
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("calls", "Llamadas", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(app, 1, if (ringing) screen() else Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val note = Notification.Builder(app, "calls").setSmallIcon(R.drawable.ic_mark).setContentTitle(target.name).setContentText(text)
            .setCategory(Notification.CATEGORY_CALL).setContentIntent(open).setAutoCancel(true)
        if (ringing) note.setFullScreenIntent(open, true).setOngoing(true)
        manager.notify(if (ringing) 7 else target.id.hashCode(), note.build())
    }

    private fun stopRinging() {
        ringtone?.stop()
        ringtone = null
        app.getSystemService(NotificationManager::class.java).cancel(7)
    }

    private fun close() {
        main.removeCallbacks(timeout)
        stopRinging()
        call.value = null
        remote.value = null
        local.value = null
        runCatching { capturer?.stopCapture(); capturer?.dispose() }
        capturer = null
        helper?.dispose()
        helper = null
        pc?.close()
        pc = null
        audio = null
        offer = null
        ready = false
        pending.clear()
        app.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_NORMAL
    }

    private fun sdp(set: () -> Unit = {}, created: (SessionDescription) -> Unit = {}) = object : SdpObserver {
        override fun onCreateSuccess(description: SessionDescription?) { description?.let { main.post { created(it) } } }
        override fun onSetSuccess() { main.post { set() } }
        override fun onCreateFailure(error: String?) { main.post { hangup() } }
        override fun onSetFailure(error: String?) { main.post { hangup() } }
    }
}
