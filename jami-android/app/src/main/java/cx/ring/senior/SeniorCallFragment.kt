/*
 * Copyright (C) 2004-2026 Savoir-faire Linux Inc.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package cx.ring.senior

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import cx.ring.R
import cx.ring.client.CallActivity
import cx.ring.databinding.FragCallSeniorBinding
import cx.ring.mvp.BaseSupportFragment
import cx.ring.service.DRingService
import cx.ring.utils.ConversationPath
import cx.ring.utils.DeviceUtils
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import io.reactivex.rxjava3.disposables.CompositeDisposable
import net.jami.call.CallPresenter
import net.jami.call.CallView
import net.jami.model.Call.CallStatus
import net.jami.model.Conference
import net.jami.model.Conference.ParticipantInfo
import net.jami.model.Contact
import net.jami.model.ContactViewModel
import net.jami.model.Uri
import net.jami.services.DeviceRuntimeService
import net.jami.services.HardwareService
import net.jami.services.HardwareService.AudioOutput
import net.jami.services.HardwareService.AudioOutputType
import net.jami.services.HardwareService.AudioState
import net.jami.services.NotificationService
import javax.inject.Inject
import java.util.Locale
import kotlin.math.max

@AndroidEntryPoint
class SeniorCallFragment : BaseSupportFragment<CallPresenter, CallView>(), CallView {
    @Inject
    lateinit var mDeviceRuntimeService: DeviceRuntimeService

    private var binding: FragCallSeniorBinding? = null
    private val mCompositeDisposable = CompositeDisposable()
    private var mWakeLock: PowerManager.WakeLock? = null
    private var proximityWakeLock: PowerManager.WakeLock? = null
    private var proximitySensorManager: SensorManager? = null
    private var proximitySensor: Sensor? = null
    private var proximityNear = false
    private val proximityListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            val sensor = proximitySensor ?: return
            val value = event?.values?.firstOrNull() ?: return
            val maxRange = sensor.maximumRange
            val near = if (maxRange > 0f) value < maxRange else value == 0f
            if (near != proximityNear) {
                proximityNear = near
                updateProximityScreenOff()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }
    private var currentMicMuted = false
    private var currentSpeakerOn = false
    private var isHeld = false
    private var pendingAcceptIncoming = false
    private var micInitializedForCall = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var outgoingCall = false
    private var incomingCall = false
    private var wasConnected = false
    private var sawOutgoingRinging = false
    private var localHangup = false
    private var endingMessageShown = false
    private var closeScheduled = false
    private var noAnswerTimerStarted = false
    private var callStartedAt = 0L
    private var currentAccountId: String? = null
    private var currentContactId: String? = null
    private var currentContactUri: String? = null
    private var currentCallerName: String? = null
    private var missedRecorded = false
    private var callLogRecorded = false
    private var callLogTimestamp = 0L
    private val groupParticipantIds = ArrayList<String>()
    private var groupParticipantsStarted = false
    private var wasGroupCall = false
    private var lastStatusRes: Int? = null
    private var currentAudioState: AudioState? = null
    private var currentAudioHasVideo = false
    private val closeRunnable = Runnable { closeCallActivity() }
    private val noAnswerRunnable = Runnable { onNoAnswerTimeout() }

    override fun initPresenter(presenter: CallPresenter) {
        val args = requireArguments()
        presenter.wantVideo = false
        args.getStringArrayList(EXTRA_GROUP_PARTICIPANTS)?.let {
            groupParticipantIds.clear()
            groupParticipantIds.addAll(it)
        }
        args.getString(CallFragmentKeys.KEY_ACTION)?.let { action ->
            if (action == Intent.ACTION_CALL) {
                outgoingCall = true
                prepareCall(false)
            } else if (action == Intent.ACTION_VIEW || action == DRingService.ACTION_CALL_ACCEPT) {
                incomingCall = true
                val option = if (action == DRingService.ACTION_CALL_ACCEPT)
                    args.getString(CallPresenter.KEY_ACCEPT_OPTION) else null
                presenter.handleOption(option)
                presenter.initIncomingCall(
                    args.getString(NotificationService.KEY_CALL_ID)!!,
                    action == Intent.ACTION_VIEW
                )
            }
        }
    }

    fun handleAcceptIntent(option: String?, callId: String?, wantVideo: Boolean) {
        presenter.handleOption(option)
        presenter.wantVideo = false
        prepareCall(true)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        FragCallSeniorBinding.inflate(inflater, container, false).also { b ->
            binding = b
            b.seniorAccept.setOnClickListener {
                presenter.wantVideo = false
                prepareCall(true)
            }
            b.seniorDecline.setOnClickListener {
                localHangup = true
                cancelNoAnswerTimer()
                presenter.refuseCall()
            }
            b.seniorHangup.setOnClickListener {
                localHangup = true
                cancelNoAnswerTimer()
                presenter.hangupCall()
            }
            b.seniorCancel.setOnClickListener {
                localHangup = true
                cancelNoAnswerTimer()
                presenter.hangupCall()
            }
            b.seniorMic.setOnClickListener {
                currentMicMuted = !currentMicMuted
                presenter.isMicrophoneMuted = currentMicMuted
                presenter.muteMicrophoneToggled(currentMicMuted)
                renderMicButton()
            }
            b.seniorSpeaker.setOnClickListener { showAudioOutputChooser() }
            b.seniorEndOk.setOnClickListener { closeCallActivity() }
        }.root

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = binding ?: return
        val base = dp(24)
        ViewCompat.setOnApplyWindowInsetsListener(b.seniorCallRoot) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.updatePadding(
                left = base + bars.left,
                top = base + bars.top,
                right = base + bars.right,
                bottom = base + bars.bottom
            )
            insets
        }
        val powerManager = requireContext().getSystemService(Context.POWER_SERVICE) as PowerManager
        mWakeLock = powerManager
            .newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP or PowerManager.ON_AFTER_RELEASE,
                "opencom:seniorCallLock"
            ).apply {
                setReferenceCounted(false)
                if (!isHeld) acquire(WAKELOCK_TIMEOUT_MS)
            }
        val sensorManager = requireContext().getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (sensorManager != null && sensor != null) {
            proximitySensorManager = sensorManager
            proximitySensor = sensor
            proximityWakeLock = powerManager.newWakeLock(
                PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK,
                "opencom:seniorProximityLock"
            ).apply { setReferenceCounted(false) }
            sensorManager.registerListener(
                proximityListener,
                sensor,
                SensorManager.SENSOR_DELAY_NORMAL
            )
        }
        if (callLogTimestamp == 0L) callLogTimestamp = System.currentTimeMillis()
        currentMicMuted = false
        presenter.isMicrophoneMuted = false
        currentSpeakerOn = presenter.isSpeakerphoneOn()
        renderMicButton()
        renderSpeakerButton()
        b.seniorIncomingButtons.isVisible = false
        b.seniorActiveButtons.isVisible = false
        b.seniorOutgoingButtons.isVisible = false
        b.seniorEndOk.isVisible = false
        if (outgoingCall) callStartedAt = SystemClock.elapsedRealtime()
        super.onViewCreated(view, savedInstanceState)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun outputChoices(state: AudioState): List<AudioOutput> {
        val result = ArrayList<AudioOutput>()
        for (output in state.availableOutputs) {
            if (output.type == AudioOutputType.MUTE) continue
            if (result.none { sameAudioOutput(it, output) }) result.add(output)
        }
        if (result.isEmpty()) {
            // Legacy AudioManager path (API < 31) has no device list; offer the two
            // classic routes so the user can still switch between earpiece and speaker.
            result.add(HardwareService.OUTPUT_SPEAKERS)
            result.add(HardwareService.OUTPUT_INTERNAL)
        } else if (result.none { sameAudioOutput(it, state.output) }) {
            state.output.takeIf { it.type != AudioOutputType.MUTE }?.let { result.add(it) }
        }
        return result.sortedWith(compareBy<AudioOutput> {
            when (it.type) {
                AudioOutputType.SPEAKERS -> 0
                AudioOutputType.BLUETOOTH -> 1
                AudioOutputType.WIRED -> 2
                AudioOutputType.INTERNAL -> 3
                AudioOutputType.MUTE -> 4
            }
        }.thenBy { audioOutputLabel(it).lowercase() })
    }

    private fun showAudioOutputChooser() {
        val context = context ?: return
        val state = currentAudioState ?: AudioState(
            output = if (currentSpeakerOn) HardwareService.OUTPUT_SPEAKERS else HardwareService.OUTPUT_INTERNAL,
            availableOutputs = listOf(HardwareService.OUTPUT_SPEAKERS, HardwareService.OUTPUT_INTERNAL)
        )
        val outputs = outputChoices(state)
        if (outputs.size <= 1) {
            Toast.makeText(context, R.string.senior_audio_no_choice, Toast.LENGTH_LONG).show()
            return
        }
        fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(ContextCompat.getColor(context, R.color.senior_surface))
            }
            setPadding(dp(20), dp(14), dp(20), dp(14))
        }
        container.addView(TextView(context).apply {
            text = getString(R.string.senior_audio_dialog_title)
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(context, R.color.senior_text))
            gravity = Gravity.CENTER
        })
        container.addView(TextView(context).apply {
            text = getString(R.string.senior_audio_dialog_message)
            textSize = 22f
            setTextColor(ContextCompat.getColor(context, R.color.senior_text))
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val labels = outputs.map { audioOutputLabel(it) }
        val counts = labels.groupingBy { it }.eachCount()
        val seen = HashMap<String, Int>()
        var dialog: AlertDialog? = null
        for ((index, output) in outputs.withIndex()) {
            val base = labels[index]
            val label = if ((counts[base] ?: 1) > 1) {
                val n = (seen[base] ?: 0) + 1
                seen[base] = n
                "$base $n"
            } else base
            val isCurrent = sameAudioOutput(state.output, output)
            val text = if (isCurrent) getString(R.string.senior_audio_current, label) else label
            val button = MaterialButton(context).apply {
                this.text = text
                isAllCaps = false
                textSize = 24f
                setTextColor(Color.WHITE)
                backgroundTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context,
                        if (isCurrent) R.color.senior_green else R.color.senior_primary)
                )
                cornerRadius = dp(22)
                minimumHeight = dp(78)
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(10), dp(14), dp(10))
                contentDescription = text
                setOnClickListener {
                    currentSpeakerOn = output.type == AudioOutputType.SPEAKERS
                    currentAudioState = state.copy(output = output)
                    renderSpeakerButton()
                    updateProximityScreenOff()
                    presenter.selectAudioOutput(output)
                    dialog?.dismiss()
                }
            }
            container.addView(button, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) })
        }
        val cancel = MaterialButton(context).apply {
            text = getString(R.string.senior_add_dialog_cancel)
            isAllCaps = false
            textSize = 22f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.senior_neutral)
            )
            cornerRadius = dp(22)
            minimumHeight = dp(70)
            gravity = Gravity.CENTER
            setOnClickListener { dialog?.dismiss() }
        }
        container.addView(cancel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })

        val scroll = ScrollView(context).apply {
            addView(container, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val alert = MaterialAlertDialogBuilder(context)
            .setView(scroll)
            .show()
        val metrics = resources.displayMetrics
        val activityWidth = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            try {
                activity?.windowManager?.currentWindowMetrics?.bounds?.width()?.takeIf { it > 0 }
            } catch (_: Exception) {
                null
            }
        } else null
        val screenWidth = activityWidth ?: metrics.widthPixels
        val maxByScreen = (screenWidth - dp(24)).coerceAtLeast(1)
        val width = maxByScreen.coerceAtMost(dp(560)).coerceAtLeast(minOf(dp(280), maxByScreen))
        val maxHeight = (metrics.heightPixels * 0.82f).toInt()
        scroll.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST)
        )
        val measured = scroll.measuredHeight
        alert.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(width, if (measured > 0) measured.coerceAtMost(maxHeight) else ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        dialog = alert
    }

    private fun earpieceSelected(): Boolean {
        val output = currentAudioState?.output
        return if (output != null) output.type == AudioOutputType.INTERNAL else !currentSpeakerOn
    }

    private fun updateProximityScreenOff() {
        if (proximitySensor == null) return
        val activeCall = binding != null && wasConnected && !endingMessageShown && !closeScheduled
        val blankScreen = activeCall && earpieceSelected() && proximityNear
        if (blankScreen) {
            mWakeLock?.let { lock -> if (lock.isHeld) lock.release() }
            proximityWakeLock?.let { lock ->
                if (!lock.isHeld) lock.acquire(WAKELOCK_TIMEOUT_MS)
            }
        } else {
            proximityWakeLock?.let { lock -> if (lock.isHeld) lock.release() }
            mWakeLock?.let { lock -> if (!lock.isHeld) lock.acquire(WAKELOCK_TIMEOUT_MS) }
        }
    }

    private fun releaseProximityWakeLock() {
        proximityWakeLock?.let { lock -> if (lock.isHeld) lock.release() }
        proximitySensorManager?.unregisterListener(proximityListener)
        proximitySensorManager = null
        proximitySensor = null
        proximityNear = false
    }

    private fun renderMicButton() {
        val b = binding ?: return
        b.seniorMic.text = getString(
            if (currentMicMuted) R.string.senior_mic_muted else R.string.senior_mic_on
        )
        b.seniorMic.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(),
                if (currentMicMuted) R.color.senior_neutral else R.color.senior_green)
        )
    }

    private fun audioOutputLabel(output: AudioOutput): String {
        val explicitName = output.outputName?.trim().orEmpty()
        return when (output.type) {
            AudioOutputType.SPEAKERS -> getString(R.string.senior_audio_speaker)
            AudioOutputType.INTERNAL -> getString(R.string.senior_audio_earpiece)
            AudioOutputType.WIRED -> explicitName.ifEmpty { getString(R.string.senior_audio_headphones) }
            AudioOutputType.BLUETOOTH -> explicitName.ifEmpty { getString(R.string.senior_audio_bluetooth) }
            AudioOutputType.MUTE -> getString(R.string.senior_audio_headphones)
        }
    }

    private fun sameAudioOutput(a: AudioOutput, b: AudioOutput): Boolean {
        if (!a.outputId.isNullOrBlank() && !b.outputId.isNullOrBlank()) {
            return a.outputId == b.outputId
        }
        return a.type == b.type && a.outputName == b.outputName
    }

    private fun renderSpeakerButton() {
        val b = binding ?: return
        val output = currentAudioState?.output
        val label = output?.let { audioOutputLabel(it) }
            ?: getString(if (currentSpeakerOn) R.string.senior_audio_speaker else R.string.senior_audio_earpiece)
        b.seniorSpeaker.text = getString(R.string.senior_audio_button, label)
        b.seniorSpeaker.contentDescription = getString(R.string.senior_audio_button, label)
        b.seniorSpeaker.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(), R.color.senior_primary)
        )
    }

    private fun showIncomingControls() {
        val b = binding ?: return
        b.seniorIncomingButtons.isVisible = true
        b.seniorActiveButtons.isVisible = false
        b.seniorOutgoingButtons.isVisible = false
        b.seniorCallDuration.text = ""
        b.seniorCallStatus.text = getString(R.string.senior_incoming_call)
        updateProximityScreenOff()
    }

    private fun showActiveControls() {
        val b = binding ?: return
        wasConnected = true
        cancelNoAnswerTimer()
        b.seniorIncomingButtons.isVisible = false
        b.seniorOutgoingButtons.isVisible = false
        b.seniorActiveButtons.isVisible = true
        b.seniorCallStatus.text = getString(
            if (isHeld) R.string.senior_held else R.string.senior_connected
        )
        if (!micInitializedForCall) {
            micInitializedForCall = true
            currentMicMuted = false
            presenter.isMicrophoneMuted = false
            presenter.muteMicrophoneToggled(false)
        }
        renderMicButton()
        renderSpeakerButton()
        updateProximityScreenOff()
    }

    private fun showOutgoingControls() {
        val b = binding ?: return
        b.seniorIncomingButtons.isVisible = false
        b.seniorActiveButtons.isVisible = false
        b.seniorOutgoingButtons.isVisible = true
        b.seniorCallDuration.text = ""
        updateProximityScreenOff()
    }

    override fun initIncomingCallDisplay(hasVideo: Boolean) {
        showIncomingControls()
    }

    override fun initOutGoingCallDisplay(hasVideo: Boolean) {
        showOutgoingControls()
        if (binding?.seniorCallStatus?.text.isNullOrBlank()) {
            binding?.seniorCallStatus?.text = getString(R.string.senior_connecting)
        }
        requestGroupParticipants()
        if (outgoingCall && !wasConnected && !endingMessageShown && !noAnswerTimerStarted) {
            noAnswerTimerStarted = true
            mainHandler.postDelayed(noAnswerRunnable, NO_ANSWER_TIMEOUT_MS)
        }
    }

    private fun requestGroupParticipants() {
        if (groupParticipantsStarted || !outgoingCall || groupParticipantIds.isEmpty()) return
        groupParticipantsStarted = true
        val accountId = currentAccountId
            ?: ConversationPath.fromBundle(requireArguments())?.accountId
            ?: return
        val ids = ArrayList(groupParticipantIds)
        groupParticipantIds.clear()
        for (id in ids) {
            if (Regex("^[0-9a-f]{40}$").matches(id)) {
                presenter.addConferenceParticipant(accountId, Uri.fromId(id))
            }
        }
    }

    override fun initNormalStateDisplay() {
        showActiveControls()
    }

    override fun updateBottomSheetButtonStatus(
        isConference: Boolean,
        isSpeakerOn: Boolean,
        isMicrophoneMuted: Boolean,
        hasMultipleCamera: Boolean,
        canDial: Boolean,
        showExtensionBtn: Boolean,
        onGoingCall: Boolean,
        hasActiveCameraVideo: Boolean,
        hasActiveScreenShare: Boolean
    ) {
        currentMicMuted = isMicrophoneMuted
        currentSpeakerOn = isSpeakerOn
        renderMicButton()
        renderSpeakerButton()
        updateProximityScreenOff()
    }

    override fun updateAudioState(state: AudioState, hasVideo: Boolean) {
        currentAudioState = state
        currentAudioHasVideo = hasVideo
        currentSpeakerOn = state.output.type == AudioOutputType.SPEAKERS
        renderSpeakerButton()
        updateProximityScreenOff()
    }

    override fun updateTime(duration: Long) {
        val b = binding ?: return
        b.seniorCallDuration.text = if (duration <= 0) "" else String.format(
            Locale.ROOT, "%d:%02d:%02d",
            duration / 3600,
            duration % 3600 / 60,
            duration % 60
        )
    }

    override fun updateCallStatus(callState: CallStatus) {
        val b = binding ?: return
        if (endingMessageShown) return
        val detailCode = presenter.currentCallDetailCode()
        val elapsed = if (callStartedAt > 0L) SystemClock.elapsedRealtime() - callStartedAt else 0L
        val terminal = callState == CallStatus.HUNGUP || callState == CallStatus.BUSY ||
            callState == CallStatus.PEER_BUSY || callState == CallStatus.FAILURE ||
            callState == CallStatus.INACTIVE || callState == CallStatus.OVER
        val res = when (callState) {
            CallStatus.RINGING -> {
                if (outgoingCall) sawOutgoingRinging = true
                R.string.senior_ringing
            }
            CallStatus.CURRENT -> {
                wasConnected = true
                cancelNoAnswerTimer()
                requestGroupParticipants()
                R.string.senior_connected
            }
            CallStatus.HOLD -> R.string.senior_held
            CallStatus.BUSY -> R.string.senior_call_busy
            CallStatus.PEER_BUSY -> {
                cancelNoAnswerTimer()
                R.string.senior_call_no_answer
            }
            CallStatus.FAILURE -> {
                cancelNoAnswerTimer()
                if (outgoingCall && !wasConnected &&
                    (detailCode == 408 || detailCode == 480 || detailCode == 487 || detailCode == 503))
                    R.string.senior_call_no_answer
                else R.string.senior_call_failed
            }
            CallStatus.HUNGUP, CallStatus.OVER, CallStatus.INACTIVE -> {
                cancelNoAnswerTimer()
                when {
                    detailCode == 603 || detailCode == 606 -> R.string.senior_call_rejected
                    outgoingCall && !wasConnected && elapsed >= NO_ANSWER_CLASSIFY_MS ->
                        R.string.senior_call_no_answer
                    outgoingCall && !wasConnected -> R.string.senior_call_rejected
                    else -> R.string.senior_call_ended
                }
            }
            else -> R.string.senior_connecting
        }
        lastStatusRes = res
        b.seniorCallStatus.text = getString(res)
        if (terminal) {
            endingMessageShown = true
            recordCallLogOnce()
            hideCallButtons()
            updateProximityScreenOff()
        }
    }

    private fun hideCallButtons() {
        val b = binding ?: return
        b.seniorIncomingButtons.isVisible = false
        b.seniorActiveButtons.isVisible = false
        b.seniorOutgoingButtons.isVisible = false
        b.seniorEndOk.isVisible = endingMessageShown
        updateProximityScreenOff()
    }

    private fun cancelNoAnswerTimer() {
        mainHandler.removeCallbacks(noAnswerRunnable)
    }

    private fun onNoAnswerTimeout() {
        val b = binding ?: return
        if (!outgoingCall || wasConnected || localHangup || endingMessageShown) return
        endingMessageShown = true
        lastStatusRes = R.string.senior_call_no_answer
        b.seniorCallStatus.text = getString(R.string.senior_call_no_answer)
        b.seniorCallDuration.text = ""
        hideCallButtons()
        recordCallLogOnce()
        updateProximityScreenOff()
        presenter.hangupCall()
    }

    private fun closeCallActivity() {
        mainHandler.removeCallbacks(closeRunnable)
        mainHandler.removeCallbacks(noAnswerRunnable)
        if (activity != null) activity?.finishAndRemoveTask()
    }

    private fun resolveCallerName(accountId: String, vm: ContactViewModel?): String {
        if (vm == null) return getString(R.string.senior_unknown_caller)
        val rawId = vm.contact.uri.rawRingId
        val saved = SeniorSecureStore.getString(requireContext(), PREFS_CONTACT_NAMES, "$accountId:$rawId")
        if (!saved.isNullOrBlank()) return saved
        // Peer not saved as a confirmed contact on this device: show a simple generic label.
        if (vm.contact.status != Contact.Status.CONFIRMED) {
            return getString(R.string.senior_unknown_caller)
        }
        val name = vm.displayName.replace(Regex("[\\p{Cntrl}]"), " ").trim().take(60)
        if (name.isNotEmpty() && !Regex("^[0-9a-fA-F]{40}$").matches(name)) return name
        return getString(R.string.senior_contact_fallback, rawId.takeLast(4).uppercase())
    }

    override fun updateConfInfo(conf: Conference, info: List<ParticipantInfo>) {
        val b = binding ?: return
        // The daemon reports the local account as a conference participant with uri="".
        // Hide it so only the remote callers are listed.
        val remote = info.filter { !it.contact.contact.isUser }
        val activeRemote = remote.filter { !it.pending }
        val pendingRemote = remote.filter { it.pending }
        val vm = (activeRemote.ifEmpty { pendingRemote }).firstOrNull()?.contact
            ?: info.firstOrNull()?.contact
        val vms = (activeRemote + pendingRemote).map { it.contact }
            .distinctBy { it.contact.uri.rawRingId }
        val isGroup = conf.isConference || remote.size > 1 || vms.size > 1 ||
            groupParticipantsStarted || wasGroupCall
        if (isGroup) wasGroupCall = true
        val displayName = if (isGroup) {
            val names = vms.map { resolveCallerName(conf.accountId, it) }.distinct()
                .ifEmpty { listOf(getString(R.string.senior_unknown_caller)) }
            val shown = names.take(3).joinToString(", ")
            val extra = names.size - 3
            getString(
                R.string.senior_group_call_with,
                if (extra > 0) "$shown ${getString(R.string.senior_group_call_more, extra)}" else shown
            )
        } else {
            resolveCallerName(conf.accountId, vm)
        }
        currentAccountId = conf.accountId
        vm?.contact?.uri?.let { uri ->
            currentContactId = uri.rawRingId
            currentContactUri = uri.uri
        }
        currentCallerName = displayName
        b.seniorCallName.text = displayName
        // Keep the fragment arguments / activity intent in sync with the active conference so a
        // later ACTION_VIEW resume (returning from background) matches this call and does not
        // create a second call fragment.
        val first = info.firstOrNull()
        val conversationUri = conf.conversationId?.let { Uri(Uri.SWARM_SCHEME, it) }
            ?: first?.call?.conversationUri
            ?: first?.contact?.contact?.conversationUri?.blockingFirst()
        if (conversationUri != null && activity != null) {
            activity?.intent = Intent(Intent.ACTION_VIEW,
                ConversationPath.toUri(conf.accountId, conversationUri), context, CallActivity::class.java)
                .apply { putExtra(NotificationService.KEY_CALL_ID, conf.id) }
            arguments = Bundle().apply {
                putString(CallFragmentKeys.KEY_ACTION, Intent.ACTION_VIEW)
                putString(NotificationService.KEY_CALL_ID, conf.id)
            }
        }
    }

    override fun displayHoldOverlay(show: Boolean) {
        isHeld = show
        binding?.seniorCallStatus?.text = getString(
            if (show) R.string.senior_held else R.string.senior_connected
        )
    }

    override fun prepareCall(acceptIncomingCall: Boolean) {
        pendingAcceptIncoming = acceptIncomingCall
        if (!mDeviceRuntimeService.hasAudioPermission()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_PERMISSION_AUDIO)
        } else {
            initializeCall(acceptIncomingCall)
        }
    }

    private fun initializeCall(isIncoming: Boolean) {
        if (isIncoming) {
            presenter.acceptCall(false)
        } else {
            val args = arguments ?: return
            val conversation = ConversationPath.fromBundle(args)
            if (conversation == null) {
                activity?.finishAndRemoveTask()
                return
            }
            presenter.initOutGoing(
                conversation.accountId,
                conversation.conversationUri,
                args.getString(Intent.EXTRA_PHONE_NUMBER),
                false
            )
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PERMISSION_AUDIO) return
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        if (granted) {
            initializeCall(pendingAcceptIncoming)
        } else {
            Toast.makeText(requireContext(), R.string.senior_permission_denied, Toast.LENGTH_LONG).show()
            if (pendingAcceptIncoming) presenter.refuseCall() else activity?.finishAndRemoveTask()
        }
    }

    private fun callLogKind(): String {
        return if (incomingCall) {
            when {
                wasConnected -> SeniorCallLog.KIND_INCOMING
                localHangup -> SeniorCallLog.KIND_DECLINED
                else -> SeniorCallLog.KIND_MISSED
            }
        } else {
            when {
                wasConnected -> SeniorCallLog.KIND_OUTGOING
                lastStatusRes == R.string.senior_call_no_answer -> SeniorCallLog.KIND_NO_ANSWER
                localHangup -> SeniorCallLog.KIND_CANCELED
                lastStatusRes == R.string.senior_call_failed -> SeniorCallLog.KIND_FAILED
                lastStatusRes == R.string.senior_call_rejected -> SeniorCallLog.KIND_REJECTED
                else -> SeniorCallLog.KIND_CANCELED
            }
        }
    }

    private fun recordCallLogOnce() {
        if (callLogRecorded) return
        val ctx = context?.applicationContext ?: activity?.applicationContext ?: return
        val accountId = currentAccountId ?: return
        val contactId = currentContactId ?: currentContactUri?.let { Uri.fromString(it).rawRingId }
        val contactUri = currentContactUri ?: contactId?.let { Uri.fromId(it).uri }
        if (contactId.isNullOrBlank() && contactUri.isNullOrBlank()) return
        callLogRecorded = true
        val displayName = currentCallerName?.takeIf { it.isNotBlank() }
            ?: getString(R.string.senior_unknown_caller)
        val timestamp = callLogTimestamp.takeIf { it > 0L } ?: System.currentTimeMillis()
        SeniorCallLog.add(ctx, SeniorCallRecord(
            accountId = accountId,
            contactId = contactId,
            contactUri = contactUri,
            name = displayName,
            kind = callLogKind(),
            timestamp = timestamp
        ))
    }

    private fun recordMissedCallIfNeeded() {
        if (!incomingCall || wasConnected || localHangup || missedRecorded) return
        missedRecorded = true
        val ctx = context ?: return
        val accountId = currentAccountId ?: return
        val contactId = currentContactId ?: return
        SeniorSecureStore.putString(ctx, PREFS_MISSED_CALL, KEY_MISSED_ACCOUNT, accountId)
        SeniorSecureStore.putString(ctx, PREFS_MISSED_CALL, KEY_MISSED_ID, contactId)
        SeniorSecureStore.putString(ctx, PREFS_MISSED_CALL, KEY_MISSED_URI, currentContactUri ?: Uri.fromId(contactId).uri)
        currentCallerName?.let { SeniorSecureStore.putString(ctx, PREFS_MISSED_CALL, KEY_MISSED_NAME, it) }
        ctx.getSharedPreferences(PREFS_MISSED_CALL, Context.MODE_PRIVATE).edit()
            .putLong(KEY_MISSED_TIME, System.currentTimeMillis())
            .apply()
    }

    override fun finish(hangupReason: CallPresenter.HangupReason) {
        if (hangupReason == CallPresenter.HangupReason.ERROR) {
            Toast.makeText(context, R.string.call_error, Toast.LENGTH_SHORT).show()
        }
        recordCallLogOnce()
        recordMissedCallIfNeeded()
        cancelNoAnswerTimer()
        if (!localHangup && endingMessageShown) {
            if (closeScheduled) return
            closeScheduled = true
            hideCallButtons()
            mainHandler.postDelayed(closeRunnable, END_MESSAGE_DURATION_MS)
        } else {
            closeCallActivity()
        }
    }

    override fun onDestroyView() {
        mainHandler.removeCallbacks(closeRunnable)
        mainHandler.removeCallbacks(noAnswerRunnable)
        presenter.onCallViewDestroyed()
        mCompositeDisposable.clear()
        releaseProximityWakeLock()
        mWakeLock?.let {
            if (it.isHeld) it.release()
        }
        mWakeLock = null
        binding = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        super.onDestroy()
        mCompositeDisposable.dispose()
    }

    override fun displayLocalVideo(display: Boolean) {}
    override fun displayHangupButton(display: Boolean) {}
    override fun displayDialPadKeyboard() {}
    override fun resetBottomSheetState() {}
    override fun resetPreviewVideoSize(previewWidth: Int?, previewHeight: Int?, rot: Int) {}
    override fun goToConversation(accountId: String, conversationId: Uri) {}
    override fun goToAddContact(contact: Contact) {}
    override fun startScreenCapture() {}
    override fun startAddParticipant(conferenceId: String) {}
    override fun onUserLeave() {}
    override fun enterPipMode(accountId: String, callId: String?) {}
    override fun handleCallWakelock(isAudioOnly: Boolean) {}
    override fun goToContact(accountId: String, contact: Contact) {}
    override fun displayExtensionsButton(): Boolean = false
    override fun updateParticipantRecording(contacts: List<ContactViewModel>) {}
    override fun getMediaProjection(resultCode: Int, data: Any): Any? = null

    private object CallFragmentKeys {
        const val KEY_ACTION = "action"
    }

    companion object {
        val TAG = SeniorCallFragment::class.simpleName!!
        private const val REQUEST_PERMISSION_AUDIO = 2101
        private const val WAKELOCK_TIMEOUT_MS = 12L * 60L * 60L * 1000L
        private const val PREFS_CONTACT_NAMES = "senior_contact_names"
        private const val NO_ANSWER_TIMEOUT_MS = 30_000L
        private const val NO_ANSWER_CLASSIFY_MS = 25_000L
        private const val END_MESSAGE_DURATION_MS = 8_000L
        private const val PREFS_MISSED_CALL = "senior_missed_call"
        const val KEY_MISSED_ACCOUNT = "account"
        const val KEY_MISSED_ID = "contact_id"
        const val KEY_MISSED_URI = "contact_uri"
        const val KEY_MISSED_NAME = "name"
        const val KEY_MISSED_TIME = "time"

        const val EXTRA_GROUP_PARTICIPANTS = "senior_group_participants"

        fun newInstance(
            action: String,
            path: ConversationPath?,
            contactId: String?,
            hasVideo: Boolean,
            option: String? = null,
            groupParticipants: ArrayList<String>? = null
        ): SeniorCallFragment = SeniorCallFragment().apply {
            arguments = Bundle().apply {
                putString(CallFragmentKeys.KEY_ACTION, action)
                putString(CallPresenter.KEY_ACCEPT_OPTION, option)
                path?.toBundle(this)
                putString(Intent.EXTRA_PHONE_NUMBER, contactId)
                putBoolean("HAS_VIDEO", false)
                if (groupParticipants != null) {
                    putStringArrayList(EXTRA_GROUP_PARTICIPANTS, groupParticipants)
                }
            }
        }

        fun newInstance(
            action: String,
            confId: String?,
            hasVideo: Boolean,
            option: String? = null
        ): SeniorCallFragment = SeniorCallFragment().apply {
            arguments = Bundle().apply {
                putString(CallFragmentKeys.KEY_ACTION, action)
                putString(CallPresenter.KEY_ACCEPT_OPTION, option)
                putString(NotificationService.KEY_CALL_ID, confId)
                putBoolean("HAS_VIDEO", false)
            }
        }
    }
}
