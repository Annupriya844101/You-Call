package com.youcall.app

import android.content.Context
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoTrack

/**
 * WebRTC audio peer. Signalling is supplied by CallSignaling; this class owns
 * the microphone track and peer connection for the lifetime of one call.
 */
class YouCallAudioPeer(
    context: Context,
    private val onLocalSdp: (SessionDescription) -> Unit,
    private val onLocalIce: (IceCandidate) -> Unit,
    private val onState: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val factory: PeerConnectionFactory
    private val audioSource: AudioSource
    private val audioTrack: AudioTrack
    private val peer: PeerConnection
    private val appliedCandidates = mutableSetOf<String>()

    init {
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appContext).createInitializationOptions()
        )
        factory = PeerConnectionFactory.builder().createPeerConnectionFactory()
        audioSource = factory.createAudioSource(MediaConstraints())
        audioTrack = factory.createAudioTrack("you-call-audio", audioSource)
        val config = PeerConnection.RTCConfiguration(
            listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer())
        ).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        peer = factory.createPeerConnection(config, object : PeerConnection.Observer {
            override fun onSignalingChange(state: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                onState("ICE: " + state.name.lowercase())
            }
            override fun onStandardizedIceConnectionChange(state: PeerConnection.IceConnectionState) {}
            override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
                onState("Connection: " + state.name.lowercase())
            }
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
            override fun onIceCandidate(candidate: IceCandidate) { onLocalIce(candidate) }
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
            override fun onAddStream(stream: org.webrtc.MediaStream) {}
            override fun onRemoveStream(stream: org.webrtc.MediaStream) {}
            override fun onDataChannel(channel: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: org.webrtc.RtpReceiver, streams: Array<out org.webrtc.MediaStream>) {}
        }) ?: error("Could not create WebRTC peer")
        peer.addTrack(audioTrack, listOf("you-call-audio-stream"))
    }

    fun createOffer() {
        peer.createOffer(object : SdpObserver {
            override fun onCreateSuccess(desc: SessionDescription) {
                peer.setLocalDescription(object : SdpObserver {
                    override fun onSetSuccess() { onLocalSdp(desc) }
                    override fun onSetFailure(error: String) { onState("Local SDP failed: $error") }
                    override fun onCreateSuccess(desc: SessionDescription) {}
                    override fun onCreateFailure(error: String) {}
                }, desc)
            }
            override fun onSetSuccess() {}
            override fun onCreateFailure(error: String) { onState("Offer failed: $error") }
            override fun onSetFailure(error: String) {}
        }, MediaConstraints())
    }

    fun acceptOffer(offer: String) {
        val remote = SessionDescription(SessionDescription.Type.OFFER, offer)
        peer.setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() {
                peer.createAnswer(object : SdpObserver {
                    override fun onCreateSuccess(desc: SessionDescription) {
                        peer.setLocalDescription(object : SdpObserver {
                            override fun onSetSuccess() { onLocalSdp(desc) }
                            override fun onSetFailure(error: String) { onState("Local answer failed: $error") }
                            override fun onCreateSuccess(desc: SessionDescription) {}
                            override fun onCreateFailure(error: String) {}
                        }, desc)
                    }
                    override fun onSetSuccess() {}
                    override fun onCreateFailure(error: String) { onState("Answer failed: $error") }
                    override fun onSetFailure(error: String) {}
                }, MediaConstraints())
            }
            override fun onSetFailure(error: String) { onState("Remote offer failed: $error") }
            override fun onCreateSuccess(desc: SessionDescription) {}
            override fun onCreateFailure(error: String) {}
        }, remote)
    }

    fun acceptAnswer(answer: String) {
        peer.setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() { onState("Remote answer applied") }
            override fun onSetFailure(error: String) { onState("Remote answer failed: $error") }
            override fun onCreateSuccess(desc: SessionDescription) {}
            override fun onCreateFailure(error: String) {}
        }, SessionDescription(SessionDescription.Type.ANSWER, answer))
    }

    fun addRemoteCandidate(candidate: IceCandidate) {
        val key = candidate.sdpMid + ":" + candidate.sdpMLineIndex + ":" + candidate.sdp
        if (appliedCandidates.add(key)) peer.addIceCandidate(candidate)
    }

    fun setMuted(muted: Boolean) { audioTrack.setEnabled(!muted) }

    fun close() {
        try { audioTrack.setEnabled(false); peer.close(); audioSource.dispose(); factory.dispose() } catch (_: Exception) {}
    }
}
