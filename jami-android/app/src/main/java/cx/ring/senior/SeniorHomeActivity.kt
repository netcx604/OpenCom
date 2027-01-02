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
import android.app.ActivityManager
import android.app.NotificationManager
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.InputType
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.util.Base64
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import cx.ring.BuildConfig
import cx.ring.R
import cx.ring.application.JamiApplication
import cx.ring.client.CallActivity
import cx.ring.databinding.ActivitySeniorHomeBinding
import cx.ring.fragments.CallFragment
import cx.ring.service.DaemonKeepAlive
import cx.ring.utils.AndroidFileUtils
import cx.ring.utils.ConversationPath
import cx.ring.utils.DeviceUtils
import cx.ring.utils.NetworkUtils
import dagger.hilt.android.AndroidEntryPoint
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import net.jami.daemon.Blob
import net.jami.model.Account
import net.jami.model.AccountConfig
import net.jami.model.ConfigKey
import net.jami.model.Call.CallStatus
import net.jami.model.Contact
import net.jami.model.Conversation
import net.jami.model.Uri
import net.jami.services.AccountService
import net.jami.services.CallService
import net.jami.services.ContactService
import net.jami.services.ConversationFacade
import net.jami.services.HardwareService
import net.jami.services.NotificationService
import net.jami.services.PreferencesService
import net.jami.utils.QRCodeUtils
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@AndroidEntryPoint
class SeniorHomeActivity : AppCompatActivity() {
    @Inject lateinit var mAccountService: AccountService
    @Inject lateinit var mContactService: ContactService
    @Inject lateinit var mConversationFacade: ConversationFacade
    @Inject lateinit var mPreferencesService: PreferencesService
    @Inject lateinit var mCallService: CallService
    @Inject lateinit var mHardwareService: HardwareService

    private var binding: ActivitySeniorHomeBinding? = null
    private val mDisposable = CompositeDisposable()
    private val callsDisposable = CompositeDisposable()
    private val labelDisposables = CompositeDisposable()
    private val handler = Handler(Looper.getMainLooper())
    private var lastConnectivityRefreshAt = 0L
    private var creatingAccount = false
    private var accountCreationFailed = false
    private var renderedKey: String? = null
    private var lastLaunchedIncomingCallId: String? = null
    private val removingContacts = HashSet<String>()
    private val contactDisplayNames = HashMap<String, String>()
    private var permissionRequestInFlight = false
    private var namePromptShown = false
    private var renderedMissedKey: String? = null
    private var renderedHistoryKey: String? = null
    private var nearbyDiscovery: SeniorNearbyDiscovery? = null
    private var renderedNearbyKey: String? = null
    private val nearbyRequestSent = HashSet<String>()
    private var renderedOutgoingKey: String? = null
    private val shortIdRequestsInProgress = HashSet<String>()
    private val shortIdAttempts = HashMap<String, Int>()
    private val shortIdNextTry = HashMap<String, Long>()
    private val shortIdDisabledAccounts = HashSet<String>()
    private val audioConfiguredAccounts = HashSet<String>()
    private val profileInitializedAccounts = HashSet<String>()
    private val publicIncomingDisabledAccounts = HashSet<String>()
    private var pendingBackupPassword: String? = null
    private var contactVisibleLimit = 30
    private var pendingVisibleLimit = 20
    private var compactHomeLayout = false

    private val refreshRunnable = object : Runnable {
        override fun run() {
            refreshUi()
            handler.postDelayed(this, 1000L)
        }
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            permissionRequestInFlight = false
            // Local-network permission may have just been granted; restart discovery so the
            // UDP socket is created under the new permission state.
            if (nearbyDiscovery != null) {
                nearbyDiscovery?.stop()
                startNearbyDiscovery()
            }
            refreshUi()
        }

    private val qrScanLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val id = result.data?.getStringExtra(SeniorQrScanActivity.EXTRA_CONTACT_ID) ?: return@registerForActivityResult
                showAddContactDialog(prefixedId = id)
            }
        }

    private val nfcScanLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val data = result.data ?: return@registerForActivityResult
                val id = data.getStringExtra(SeniorNfcActivity.EXTRA_CONTACT_ID) ?: return@registerForActivityResult
                val name = data.getStringExtra(SeniorNfcActivity.EXTRA_CONTACT_NAME)
                showAddContactDialog(prefixedId = id, prefilledName = name)
            }
        }

    private val backupCreateLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) {
                pendingBackupPassword = null
                return@registerForActivityResult
            }
            val uri = result.data?.data ?: run { pendingBackupPassword = null; return@registerForActivityResult }
            val password = pendingBackupPassword ?: return@registerForActivityResult
            pendingBackupPassword = null
            exportAccountBackup(uri, password)
        }

    private val backupOpenLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode != RESULT_OK) return@registerForActivityResult
            val uri = result.data?.data ?: return@registerForActivityResult
            val importDir = File(cacheDir, "tmp/imports").apply { mkdirs() }
            mDisposable.add(
                AndroidFileUtils.getCacheFile(this, uri, importDir, MAX_BACKUP_FILE_BYTES)
                    .observeOn(DeviceUtils.uiScheduler)
                    .subscribe({ file ->
                        if (!file.name.endsWith(".jac", ignoreCase = true)) {
                            file.delete()
                            showSeniorMessageDialog(
                                getString(R.string.senior_backup_import_error_title),
                                getString(R.string.senior_backup_invalid_file),
                                R.color.senior_red
                            )
                        } else {
                            showBackupPasswordDialog(export = false, importFile = file) { password ->
                                confirmImportAccountBackup(file, password)
                            }
                        }
                    }, { e ->
                        Log.e(TAG, "Cannot read backup file", e)
                        showSeniorMessageDialog(
                            getString(R.string.senior_backup_import_error_title),
                            getString(R.string.senior_backup_invalid_file),
                            R.color.senior_red
                        )
                    })
            )
        }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SeniorFontScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!BuildConfig.SENIOR_MODE) {
            finish()
            return
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // Connection mode (FCM push vs. persistent foreground service) is chosen in
        // JamiApplicationNoPush based on Google Play services/Firebase availability.
        SeniorSecureStore.migrate(this)
        JamiApplication.instance?.startDaemon(this)
        binding = ActivitySeniorHomeBinding.inflate(layoutInflater)
        setContentView(binding!!.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding!!.seniorRoot) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            // Keep the senior controls in a comfortable phone-width column on tablets /
            // very wide screens instead of stretching buttons across the whole display.
            val sidePadding = ((resources.displayMetrics.widthPixels - dp(560)) / 2).coerceAtLeast(0)
            // Apply top/bottom insets to the fixed header/footer instead of the root
            // LinearLayout. Root padding is not reliably subtracted from a weighted
            // ScrollView child and can push the bottom button row off-screen.
            v.updatePadding(
                left = bars.left + sidePadding,
                top = 0,
                right = bars.right + sidePadding,
                bottom = 0
            )
            val b = binding ?: return@setOnApplyWindowInsetsListener insets
            val side = dp(if (compactHomeLayout) 12 else 20)
            b.seniorHeader.updatePadding(
                left = side,
                top = bars.top + dp(if (compactHomeLayout) 4 else 16),
                right = side,
                bottom = 0
            )
            (b.seniorAddContact.parent as? View)?.updatePadding(
                left = side,
                top = dp(if (compactHomeLayout) 4 else 8),
                right = side,
                bottom = bars.bottom + dp(if (compactHomeLayout) 8 else 16)
            )
            insets
        }

        applyCompactHomeLayoutIfNeeded()
        ViewCompat.requestApplyInsets(binding!!.seniorRoot)
        binding!!.seniorAddContact.setOnClickListener { showAddContactNearbyDialog() }
        binding!!.seniorGroupCall.setOnClickListener { showGroupCallDialog() }
        binding!!.seniorRemoveContact.setOnClickListener { showContactPicker() }
        binding!!.seniorCallHistory.setOnClickListener {
            mAccountService.currentAccount?.let { showCallHistoryDialog(it) }
        }
        binding!!.seniorShowId.setOnClickListener { showMyIdDialog() }
        binding!!.seniorHelp.setOnClickListener {
            startActivity(Intent(this, SeniorHelpActivity::class.java))
        }
        binding!!.seniorNameButton.setOnClickListener { showChangeOwnNameDialog(false) }
        binding!!.seniorRetryButton.setOnClickListener {
            accountCreationFailed = false
            maybeCreateAccount()
            refreshUi()
        }
        binding!!.seniorPermissionButton.setOnClickListener { performNextSetupAction() }
        binding!!.seniorNotificationButton.setOnClickListener { openNotificationSettings() }

        mDisposable.add(
            mAccountService.observableAccountList
                .observeOn(DeviceUtils.uiScheduler)
                .subscribe({ accounts ->
                    if (accounts.isEmpty()) {
                        maybeCreateAccount()
                    } else {
                        val current = mAccountService.currentAccount
                        val account = accounts.firstOrNull { it.accountId == current?.accountId } ?: accounts.first()
                        if (current?.accountId != account.accountId) {
                            mAccountService.currentAccount = account
                        }
                        renderedKey = null
                    }
                    refreshUi()
                }, { e ->
                    Log.e(TAG, "Cannot observe accounts", e)
                })
        )
        mDisposable.add(
            mAccountService.observableAccountList
                .switchMap { accounts ->
                    val current = mAccountService.currentAccount
                    val account = accounts.firstOrNull { it.accountId == current?.accountId } ?: accounts.firstOrNull()
                    account?.getPendingSubject() ?: Observable.empty<List<Conversation>>()
                }
                .observeOn(DeviceUtils.uiScheduler)
                .subscribe({ pending ->
                    renderedKey = null
                    Log.i(TAG, "Pending requests changed (${pending.size}); refreshing UI")
                    if (!isFinishing && !isDestroyed) refreshUi()
                }, { e ->
                    Log.w(TAG, "Cannot observe pending requests", e)
                })
        )
        mDisposable.add(
            mAccountService.nameRegistrationResults
                .observeOn(DeviceUtils.uiScheduler)
                .subscribe({ (accountId, state, _) ->
                    shortIdRequestsInProgress.remove(accountId)
                    when (state) {
                        NAME_REG_SUCCESS -> {
                            shortIdNextTry.remove(accountId)
                            shortIdAttempts.remove(accountId)
                            renderedKey = null
                            refreshUi()
                        }
                        NAME_REG_ALREADY_TAKEN, NAME_REG_INVALID_NAME -> {
                            shortIdAttempts[accountId] = (shortIdAttempts[accountId] ?: 0) + 1
                            shortIdNextTry[accountId] = System.currentTimeMillis() + 300L
                            refreshUi()
                        }
                        NAME_REG_INVALID_CREDENTIALS -> {
                            shortIdDisabledAccounts.add(accountId)
                            Log.w(TAG, "Short ID registration not possible (credentials missing)")
                        }
                        else -> {
                            shortIdNextTry[accountId] = System.currentTimeMillis() + 30_000L
                            Log.w(TAG, "Short ID registration failed with state $state")
                        }
                    }
                }, { e -> Log.w(TAG, "Short ID registration observer error", e) })
        )
        if (SeniorLanguage.saved(this) == null) {
            handler.post { if (!isFinishing && !isDestroyed) showLanguageDialog(true) }
        } else {
            SeniorLanguage.apply(this)
            requestMissingPermissions()
        }
    }

    private fun showLanguageDialog(firstRun: Boolean) {
        if (isFinishing || isDestroyed) return
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_language_title))
        addDialogText(container, "Bitte wählen Sie Ihre Sprache.\nPlease choose your language.", 8)
        addDialogButton(container, "Deutsch", R.color.senior_primary, 86f, 28f) {
            dialog?.dismiss()
            SeniorLanguage.set(this, SeniorLanguage.GERMAN)
        }
        addDialogButton(container, "English", R.color.senior_primary, 86f, 28f) {
            dialog?.dismiss()
            SeniorLanguage.set(this, SeniorLanguage.ENGLISH)
        }
        if (!firstRun) {
            addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 68f, 22f) {
                dialog?.dismiss()
            }
        }
        dialog = showSeniorDialog(container)
        dialog?.setCancelable(!firstRun)
        dialog?.setCanceledOnTouchOutside(!firstRun)
    }

    private fun applyCompactHomeLayoutIfNeeded() {
        val b = binding ?: return
        compactHomeLayout = true
        val side = dp(12)
        b.seniorTitle.textSize = 28f
        // On narrow screens keep the centered title clear of the Hilfe button in the corner.
        if (resources.configuration.screenWidthDp < 360) {
            b.seniorTitle.setPadding(0, 0, dp(80), 0)
        }
        b.seniorSubtitle.textSize = 20f
        b.seniorSubtitle.setPadding(side, 0, side, 0)
        b.seniorStatus.textSize = 19f
        (b.seniorStatus.parent as? View)?.setPadding(side, 0, side, 0)
        b.seniorPermissionButton.textSize = 21f
        b.seniorPermissionButton.minHeight = dp(60)
        b.seniorPermissionButton.setPadding(dp(12), dp(8), dp(12), dp(8))
        val lpPermission = b.seniorPermissionButton.layoutParams as? LinearLayout.LayoutParams
        lpPermission?.let {
            it.marginStart = side
            it.marginEnd = side
            it.topMargin = dp(4)
            b.seniorPermissionButton.layoutParams = it
        }
        b.seniorNameButton.textSize = 21f
        b.seniorNotificationButton.textSize = 21f
        b.seniorRetryButton.textSize = 22f
        b.seniorAddContact.textSize = 23f
        b.seniorGroupCall.textSize = 19f
        b.seniorRemoveContact.textSize = 19f
        b.seniorCallHistory.textSize = 18f
        b.seniorShowId.textSize = 18f
        b.seniorHelp.textSize = 20f
        b.seniorCallHistory.maxLines = 2
        b.seniorShowId.maxLines = 2
        b.seniorHelp.maxLines = 1
        b.seniorCallHistory.setPadding(dp(8), dp(2), dp(8), dp(2))
        b.seniorShowId.setPadding(dp(8), dp(2), dp(8), dp(2))
        b.seniorHelp.setPadding(dp(10), dp(4), dp(10), dp(4))
        b.seniorAddContact.cornerRadius = dp(18)
        b.seniorGroupCall.cornerRadius = dp(16)
        b.seniorRemoveContact.cornerRadius = dp(16)
        b.seniorCallHistory.cornerRadius = dp(16)
        b.seniorShowId.cornerRadius = dp(16)
        b.seniorHelp.cornerRadius = dp(18)
        b.seniorHelp.minimumHeight = dp(52)
        b.seniorHelp.layoutParams?.let { lp ->
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            b.seniorHelp.layoutParams = lp
        }
        fun setButtonMinHeight(v: View, heightDp: Int, topMarginDp: Int) {
            val lp = v.layoutParams as? LinearLayout.LayoutParams ?: return
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            lp.topMargin = dp(topMarginDp)
            v.layoutParams = lp
            if (v is MaterialButton) v.minimumHeight = dp(heightDp)
        }
        setButtonMinHeight(b.seniorNameButton, 60, 4)
        setButtonMinHeight(b.seniorNotificationButton, 60, 4)
        setButtonMinHeight(b.seniorRetryButton, 60, 4)
        setButtonMinHeight(b.seniorAddContact, 64, 0)
        setButtonMinHeight(b.seniorGroupCall, 48, 4)
        setButtonMinHeight(b.seniorRemoveContact, 48, 4)
        setButtonMinHeight(b.seniorCallHistory, 48, 0)
        setButtonMinHeight(b.seniorShowId, 48, 0)
        (b.seniorCallHistory.parent as? View)?.let { row ->
            val rowLp = row.layoutParams as? LinearLayout.LayoutParams ?: return@let
            rowLp.topMargin = dp(4)
            row.layoutParams = rowLp
        }
        (b.seniorAddContact.parent as? LinearLayout)?.setPadding(side, dp(4), side, dp(8))
        (b.seniorEmptyHint.parent as? View)?.setPadding(side, dp(8), side, dp(8))
        b.seniorEmptyHint.textSize = 21f
    }

    override fun onStart() {
        super.onStart()
        startNearbyDiscovery()
        handler.post { resumeActiveCallIfNeeded() }
        callsDisposable.add(
            mCallService.callsUpdates
                .observeOn(DeviceUtils.uiScheduler)
                .subscribe({ call ->
                    if (call.isIncoming && call.isRinging && call.id != null &&
                        call.id != lastLaunchedIncomingCallId) {
                        lastLaunchedIncomingCallId = call.id
                        startActivity(Intent(Intent.ACTION_VIEW)
                            .setClass(this, CallActivity::class.java)
                            .putExtra(NotificationService.KEY_CALL_ID, call.id)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_USER_ACTION))
                    }
                }, { e -> Log.w(TAG, "Call updates error", e) })
        )
    }

    private fun resumeActiveCallIfNeeded() {
        if (isFinishing || isDestroyed) return
        // Ignore a conference that is only in HOLD/ACTIVE_DETACHED while the daemon is still
        // tearing it down after a local hangup; resuming it would open a ghost call screen.
        val conference = mCallService.activeConference()?.takeIf { it.state == CallStatus.CURRENT }
        val callId = if (conference != null) {
            conference.call?.id ?: conference.id
        } else {
            mCallService.incomingRingingCall()?.id
        } ?: return
        startActivity(Intent(Intent.ACTION_VIEW)
            .setClass(this, CallActivity::class.java)
            .putExtra(NotificationService.KEY_CALL_ID, callId)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_USER_ACTION))
    }

    override fun onStop() {
        callsDisposable.clear()
        stopNearbyDiscovery()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        DaemonKeepAlive.schedule(this)
        handler.removeCallbacks(refreshRunnable)
        handler.post(refreshRunnable)
        val now = SystemClock.elapsedRealtime()
        if ((lastConnectivityRefreshAt == 0L || now - lastConnectivityRefreshAt >= CONNECTIVITY_REFRESH_THROTTLE_MS) &&
            mPreferencesService.hasNetworkConnected() && !mCallService.hasActiveCalls()) {
            lastConnectivityRefreshAt = now
            Log.i(TAG, "Refreshing DHT proxy listeners on resume")
            mHardwareService.connectivityChanged(true)
        }
    }

    override fun onPause() {
        handler.removeCallbacks(refreshRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        nearbyDiscovery?.stop()
        nearbyDiscovery = null
        mDisposable.dispose()
        labelDisposables.dispose()
        binding = null
        super.onDestroy()
    }

    private fun refreshUi() {
        val b = binding ?: return
        refreshPermissionButton()
        val account = mAccountService.currentAccount
        if (account == null) {
            b.seniorProgress.isVisible = creatingAccount
            b.seniorRetryButton.isVisible = accountCreationFailed
            b.seniorStatus.text = getString(
                when {
                    creatingAccount -> R.string.senior_status_creating
                    accountCreationFailed -> R.string.senior_status_error
                    else -> R.string.senior_status_preparing
                }
            )
            b.seniorStatus.setTextColor(getColor(
                if (accountCreationFailed) R.color.senior_red else R.color.senior_orange
            ))
            b.seniorAddContact.isEnabled = false
            b.seniorShowId.isEnabled = false
            b.seniorNameButton.isVisible = false
            clearCallHistoryView()
            clearContacts()
            return
        }

        b.seniorRetryButton.isVisible = false
        val readyStates = setOf(
            AccountConfig.RegistrationState.REGISTERED,
            AccountConfig.RegistrationState.READY
        )
        val ready = account.registrationState in readyStates
        b.seniorProgress.isVisible = !ready
        b.seniorStatus.text = getString(
            if (ready) R.string.senior_status_ready else R.string.senior_status_connecting
        )
        b.seniorStatus.setTextColor(getColor(
            if (ready) R.color.senior_green else R.color.senior_orange
        ))
        b.seniorAddContact.isEnabled = ready
        b.seniorShowId.isEnabled = !account.username.isNullOrBlank()
        val ownNameMissing = getOwnName().isNullOrBlank()
        b.seniorNameButton.isVisible = false
        if (ready && ownNameMissing && !namePromptShown && essentialSetupReady() &&
            !getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
                .getBoolean(KEY_NAME_PROMPT_DONE, false)) {
            namePromptShown = true
            getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_NAME_PROMPT_DONE, true).apply()
            handler.post { if (!isFinishing && !isDestroyed) showChangeOwnNameDialog(true) }
        }
        if (ready && profileInitializedAccounts.add(account.accountId)) {
            try {
                mAccountService.updateProfile(account.accountId, ownNameForProfile(), "", "")
            } catch (e: Exception) {
                Log.w(TAG, "Cannot update senior profile", e)
            }
        }
        if (ready && publicIncomingDisabledAccounts.add(account.accountId) &&
            account.config[ConfigKey.DHT_PUBLIC_IN] != AccountConfig.FALSE_STR) {
            try {
                val details = HashMap(account.details)
                details[ConfigKey.DHT_PUBLIC_IN.key] = AccountConfig.FALSE_STR
                mAccountService.setAccountDetails(account.accountId, details)
                Log.i(TAG, "Incoming calls restricted to confirmed contacts")
            } catch (e: Exception) {
                Log.w(TAG, "Cannot disable incoming calls from unknown peers", e)
            }
        }
        if (ready) {
            configureSeniorAudioOnce(account)
            ensureShortId(account)
        }
        storeNfcContact(account)
        refreshNearbyPeers(account)
        refreshMissedCall(account)
        refreshCallHistory(account)
        refreshOutgoingRequests(account)
        refreshContactsAndRequests(account)
        refreshEmptyHint()
    }

    private fun refreshEmptyHint() {
        val b = binding ?: return
        val hasCards = b.seniorInvitationsContainer.childCount > 0 ||
            b.seniorContactsContainer.childCount > 0 ||
            b.seniorOutgoingContainer.childCount > 0 ||
            b.seniorNearbyContainer.childCount > 0 ||
            b.seniorMissedContainer.childCount > 0
        b.seniorEmptyHint.isVisible = !hasCards
    }

    private fun micPermissionGranted(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun notificationsEnabled(): Boolean =
        NotificationManagerCompat.from(this).areNotificationsEnabled()

    private fun canRequestNotificationPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED &&
            !getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
                .getBoolean(KEY_NOTIF_PERMISSION_ASKED, false)

    private fun localNetworkPermissionMissing(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_LOCAL_NETWORK) !=
            PackageManager.PERMISSION_GRANTED

    private fun bluetoothIsOff(): Boolean {
        if (!SeniorNearbyDiscovery.hasBluetooth(this)) return false
        if (!SeniorNearbyDiscovery.hasRequiredPermissions(this)) return false
        val manager = getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return false
        return try {
            manager.adapter?.isEnabled == false
        } catch (e: SecurityException) {
            false
        }
    }

    private fun essentialSetupReady(): Boolean =
        micPermissionGranted() && notificationsEnabled() && !localNetworkPermissionMissing() &&
            SeniorNearbyDiscovery.hasRequiredPermissions(this) && !bluetoothIsOff()

    private fun micPermissionNeedsSettings(): Boolean =
        !micPermissionGranted() &&
            getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
                .getBoolean(KEY_MIC_PERMISSION_ASKED, false) &&
            !shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO)

    private fun nearbyPermissionNeedsSettings(): Boolean {
        if (SeniorNearbyDiscovery.hasRequiredPermissions(this)) return false
        if (!SeniorNearbyDiscovery.hasBluetooth(this)) return false
        if (!getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
                .getBoolean(KEY_NEARBY_PERMISSION_ASKED, false)) return false
        val missing = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE
            ).filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION).filter {
                ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
            }
        }
        return missing.isNotEmpty() && missing.none { shouldShowRequestPermissionRationale(it) }
    }

    private fun openAppSettings() {
        try {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(android.net.Uri.fromParts("package", packageName, null))
            )
        } catch (e: Exception) {
            Log.w(TAG, "Cannot open app settings", e)
        }
    }

    private fun nextSetupLabel(): Int? = when {
        !micPermissionGranted() -> R.string.senior_grant_mic
        !notificationsEnabled() -> if (canRequestNotificationPermission())
            R.string.senior_notifications_button else R.string.senior_notifications_open_settings
        localNetworkPermissionMissing() -> R.string.senior_grant_network
        !SeniorNearbyDiscovery.hasRequiredPermissions(this) -> R.string.senior_grant_bluetooth
        bluetoothIsOff() -> R.string.senior_nearby_bluetooth_on
        mAccountService.currentAccount != null && getOwnName().isNullOrBlank() &&
            getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
                .getBoolean(KEY_NAME_PROMPT_DONE, false) -> R.string.senior_name_button
        // Keep the background connection alive on Doze/OEM power management. Without these
        // settings MIUI/EMUI stop the app after hours and calls/contact requests never arrive.
        !batteryOptimizationIgnored() || isBackgroundRestricted() ->
            R.string.senior_battery_optimization_button
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !fullScreenIntentAllowed() ->
            R.string.senior_fullscreen_intent_button
        oemBackgroundNeedsSetup() -> R.string.senior_background_button
        else -> null
    }

    private fun refreshPermissionButton() {
        val b = binding ?: return
        // One guided button at a time instead of several permission/name buttons at once.
        b.seniorNameButton.isVisible = false
        b.seniorNotificationButton.isVisible = false
        val label = nextSetupLabel()
        b.seniorPermissionButton.isVisible = label != null
        if (label != null) b.seniorPermissionButton.text = getString(label)
    }

    private fun performNextSetupAction() {
        when {
            !micPermissionGranted() -> {
                if (micPermissionNeedsSettings()) openAppSettings() else requestMissingPermissions()
            }
            !notificationsEnabled() -> {
                if (canRequestNotificationPermission()) requestMissingPermissions()
                else openNotificationSettings()
            }
            localNetworkPermissionMissing() -> requestMissingPermissions()
            !SeniorNearbyDiscovery.hasRequiredPermissions(this) -> {
                if (nearbyPermissionNeedsSettings()) openAppSettings() else requestMissingPermissions()
            }
            bluetoothIsOff() -> openBluetoothSettings()
            mAccountService.currentAccount != null && getOwnName().isNullOrBlank() ->
                showChangeOwnNameDialog(false)
            !batteryOptimizationIgnored() || isBackgroundRestricted() ->
                requestIgnoreBatteryOptimization()
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !fullScreenIntentAllowed() ->
                openFullScreenIntentSettings()
            oemBackgroundNeedsSetup() -> showBackgroundReliabilityDialog()
        }
    }

    private fun batteryOptimizationIgnored(): Boolean = try {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(packageName) ?: true
    } catch (e: Exception) {
        Log.w(TAG, "Cannot read battery optimization state", e)
        true
    }

    private fun isBackgroundRestricted(): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            (getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isBackgroundRestricted == true
        } else false
    } catch (e: Exception) {
        false
    }

    private fun fullScreenIntentAllowed(): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            (getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.canUseFullScreenIntent() ?: true
        } else true
    } catch (e: Exception) {
        true
    }

    private fun isXiaomiDevice(): Boolean {
        val names = listOf(Build.MANUFACTURER, Build.BRAND).map { it.orEmpty().lowercase(Locale.ROOT) }
        return names.any { it.contains("xiaomi") || it.contains("redmi") || it.contains("poco") }
    }

    private fun isHuaweiDevice(): Boolean {
        val names = listOf(Build.MANUFACTURER, Build.BRAND).map { it.orEmpty().lowercase(Locale.ROOT) }
        return names.any { it.contains("huawei") || it.contains("honor") }
    }

    private fun oemBackgroundNeedsSetup(): Boolean {
        if (!isXiaomiDevice() && !isHuaweiDevice()) return false
        return !getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE)
            .getBoolean(KEY_OEM_BACKGROUND_CONFIRMED, false)
    }

    private fun requestIgnoreBatteryOptimization() {
        getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_BATTERY_OPTIMIZATION_ASKED, true).apply()
        if (isBackgroundRestricted()) {
            // Android 13+ "Restricted" background usage is configured in the app details.
            openAppSettings()
            return
        }
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(android.net.Uri.parse("package:$packageName"))
            )
            return
        } catch (e: Exception) {
            Log.w(TAG, "Direct battery optimization request unavailable", e)
        }
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (e: Exception) {
            Log.w(TAG, "Cannot open battery optimization settings", e)
            openAppSettings()
        }
    }

    private fun openFullScreenIntentSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
                        .setData(android.net.Uri.parse("package:$packageName"))
                )
                return
            } catch (e: Exception) {
                Log.w(TAG, "Full-screen intent settings unavailable", e)
            }
        }
        openNotificationSettings()
    }

    private fun startFirstAvailableOemIntent(intents: List<Intent>): Boolean {
        for (intent in intents) {
            try {
                startActivity(intent)
                return true
            } catch (e: Exception) {
                Log.w(TAG, "OEM settings screen unavailable: ${intent.component ?: intent.action}", e)
            }
        }
        return false
    }

    private fun openOemAutostartSettings() {
        val opened = when {
            isXiaomiDevice() -> startFirstAvailableOemIntent(listOf(
                Intent().setComponent(ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )),
                Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
                Intent("miui.intent.action.APP_PERM_EDITOR")
                    .putExtra("extra_pkgname", packageName)
            ))
            isHuaweiDevice() -> startFirstAvailableOemIntent(listOf(
                Intent().setComponent(ComponentName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                )),
                Intent().setComponent(ComponentName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"
                )),
                Intent().setComponent(ComponentName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.optimize.process.ProtectActivity"
                )),
                Intent().setComponent(ComponentName(
                    "com.hihonor.systemmanager",
                    "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                )),
                Intent().setComponent(ComponentName(
                    "com.hihonor.systemmanager",
                    "com.hihonor.systemmanager.appcontrol.activity.StartupAppControlActivity"
                ))
            ))
            else -> false
        }
        if (!opened) openAppSettings()
    }

    private fun openOemBatterySettings() {
        if (isXiaomiDevice()) {
            val opened = startFirstAvailableOemIntent(listOf(
                Intent().setComponent(ComponentName(
                    "com.miui.powerkeeper",
                    "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
                ))
                    .putExtra("package_name", packageName)
                    .putExtra("package_label", getString(R.string.app_name)),
                Intent("miui.intent.action.APP_PERM_EDITOR")
                    .putExtra("extra_pkgname", packageName)
            ))
            if (opened) return
        }
        requestIgnoreBatteryOptimization()
    }

    private fun showBackgroundReliabilityDialog() {
        if (isFinishing || isDestroyed) return
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_background_dialog_title))
        val status = ArrayList<String>()
        status.add(getString(
            if (batteryOptimizationIgnored() && !isBackgroundRestricted())
                R.string.senior_background_battery_ok
            else R.string.senior_background_battery_bad
        ))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            status.add(getString(
                if (fullScreenIntentAllowed()) R.string.senior_background_fullscreen_ok
                else R.string.senior_background_fullscreen_bad
            ))
        }
        addDialogText(container, status.joinToString("\n"), 9)
        val messageRes = when {
            isXiaomiDevice() -> R.string.senior_background_dialog_message_miui
            isHuaweiDevice() -> R.string.senior_background_dialog_message_huawei
            else -> R.string.senior_background_dialog_message_other
        }
        addDialogText(container, getString(messageRes), 9)
        if (!batteryOptimizationIgnored() || isBackgroundRestricted()) {
            addDialogButton(container, getString(R.string.senior_background_open_battery), R.color.senior_orange, 72f, 23f) {
                dialog?.dismiss()
                openOemBatterySettings()
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && !fullScreenIntentAllowed()) {
            addDialogButton(container, getString(R.string.senior_fullscreen_intent_button), R.color.senior_primary, 72f, 23f) {
                dialog?.dismiss()
                openFullScreenIntentSettings()
            }
        }
        if (isXiaomiDevice() || isHuaweiDevice()) {
            addDialogButton(container, getString(
                if (isXiaomiDevice()) R.string.senior_background_open_autostart
                else R.string.senior_background_open_app_start
            ), R.color.senior_primary, 72f, 23f) {
                dialog?.dismiss()
                openOemAutostartSettings()
            }
        }
        addDialogButton(container, getString(R.string.senior_background_done), R.color.senior_green, 78f, 25f) {
            getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_OEM_BACKGROUND_CONFIRMED, true).apply()
            dialog?.dismiss()
            refreshUi()
        }
        addDialogButton(container, getString(R.string.senior_background_later), R.color.senior_neutral, 64f, 21f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun openNotificationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        } catch (e: Exception) {
            Log.w(TAG, "Cannot open notification settings", e)
        }
    }

    private fun openBluetoothSettings() {
        try {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            } catch (ignored: Exception) {
                Log.w(TAG, "Cannot open Bluetooth settings", e)
            }
        }
    }

    private fun requestMissingPermissions() {
        val needed = ArrayList<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_LOCAL_NETWORK)
            != PackageManager.PERMISSION_GRANTED) {
            needed.add(Manifest.permission.ACCESS_LOCAL_NETWORK)
        }
        if (SeniorNearbyDiscovery.hasBluetooth(this)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                for (permission in arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.BLUETOOTH_ADVERTISE
                )) {
                    if (ContextCompat.checkSelfPermission(this, permission) != PackageManager.PERMISSION_GRANTED) {
                        needed.add(permission)
                    }
                }
            } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
                needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
            }
        }
        if (needed.isNotEmpty() && !permissionRequestInFlight) {
            val editor = getSharedPreferences(PREFS_SETTINGS, Context.MODE_PRIVATE).edit()
            if (needed.contains(Manifest.permission.POST_NOTIFICATIONS)) {
                editor.putBoolean(KEY_NOTIF_PERMISSION_ASKED, true)
            }
            if (needed.contains(Manifest.permission.RECORD_AUDIO)) {
                editor.putBoolean(KEY_MIC_PERMISSION_ASKED, true)
            }
            if (needed.any {
                    it == Manifest.permission.BLUETOOTH_SCAN ||
                        it == Manifest.permission.BLUETOOTH_CONNECT ||
                        it == Manifest.permission.BLUETOOTH_ADVERTISE ||
                        it == Manifest.permission.ACCESS_FINE_LOCATION
                }) {
                editor.putBoolean(KEY_NEARBY_PERMISSION_ASKED, true)
            }
            editor.apply()
            permissionRequestInFlight = true
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    private fun maybeCreateAccount() {
        if (creatingAccount || mAccountService.currentAccount != null) return
        creatingAccount = true
        accountCreationFailed = false
        val d = mAccountService.getAccountTemplate(AccountConfig.ACCOUNT_TYPE_JAMI)
            .flatMapObservable { template ->
                val details = HashMap(template)
                details[ConfigKey.ACCOUNT_ALIAS.key] = "OpenCom"
                details[ConfigKey.ACCOUNT_UPNP_ENABLE.key] = AccountConfig.TRUE_STR
                details[ConfigKey.ACCOUNT_PEER_DISCOVERY.key] = AccountConfig.TRUE_STR
                details[ConfigKey.ACCOUNT_DISCOVERY.key] = AccountConfig.TRUE_STR
                details[ConfigKey.ACCOUNT_PUBLISH.key] = AccountConfig.TRUE_STR
                details[ConfigKey.PROXY_ENABLED.key] =
                    if (NetworkUtils.hasValidatedInternet(this@SeniorHomeActivity)) AccountConfig.TRUE_STR else AccountConfig.FALSE_STR
                details[ConfigKey.DHT_PUBLIC_IN.key] = AccountConfig.FALSE_STR
                details[ConfigKey.VIDEO_ENABLED.key] = AccountConfig.FALSE_STR
                addPushDetailsIfAvailable(details)
                val defaultRingtone = File(filesDir, "ringtones/default.opus")
                if (defaultRingtone.exists()) {
                    details[ConfigKey.RINGTONE_PATH.key] = defaultRingtone.absolutePath
                }
                mAccountService.addAccount(details)
            }
            .take(1)
            .observeOn(DeviceUtils.uiScheduler)
            .subscribe({ account ->
                creatingAccount = false
                accountCreationFailed = false
                mAccountService.currentAccount = account
                applyPushConfigToAccounts()
                renderedKey = null
                refreshUi()
            }, { e ->
                creatingAccount = false
                accountCreationFailed = true
                Log.e(TAG, "Cannot create senior account", e)
                Toast.makeText(this, R.string.senior_error_creating, Toast.LENGTH_LONG).show()
                refreshUi()
            })
        mDisposable.add(d)
    }

    private fun addPushDetailsIfAvailable(details: MutableMap<String, String>) {
        val app = JamiApplication.instance ?: return
        if (!app.isPushAvailable || !mPreferencesService.settings.enablePushNotifications) return
        val token = app.pushToken ?: return
        details[ConfigKey.PROXY_PUSH_TOKEN.key] = token.first
        details[ConfigKey.PROXY_PUSH_TOPIC.key] = token.second
        details[ConfigKey.PROXY_PUSH_PLATFORM.key] = app.pushPlatform
    }

    private fun applyPushConfigToAccounts() {
        val app = JamiApplication.instance ?: return
        val token = app.pushToken ?: return
        if (mPreferencesService.settings.enablePushNotifications) {
            mAccountService.setPushNotificationConfig(token.first, token.second, app.pushPlatform)
        }
    }

    private fun clearContacts() {
        val b = binding ?: return
        labelDisposables.clear()
        b.seniorInvitationsContainer.removeAllViews()
        b.seniorContactsContainer.removeAllViews()
        b.seniorEmptyHint.isVisible = true
        b.seniorAddContact.isVisible = true
        b.seniorRemoveContact.isVisible = false
        b.seniorGroupCall.isVisible = false
        contactDisplayNames.clear()
        renderedKey = null
    }

    private fun refreshContactsAndRequests(account: Account) {
        val b = binding ?: return
        val pending = try {
            account.getPending().filter { it.request != null }
        } catch (e: Exception) {
            emptyList()
        }
        removingContacts.removeAll { id -> account.contacts[id] == null }
        val contacts = try {
            account.contacts.values
                .filter {
                    !it.isBlocked && !it.isUser && it.status == Contact.Status.CONFIRMED &&
                        it.uri.rawRingId !in removingContacts
                }
                .sortedWith(compareBy<Contact> { sortNameFor(account, it).lowercase() }
                    .thenBy { it.uri.rawRingId })
        } catch (e: Exception) {
            emptyList()
        }
        val hasContacts = contacts.isNotEmpty()
        b.seniorAddContact.isVisible = !hasContacts
        b.seniorRemoveContact.isVisible = hasContacts
        b.seniorGroupCall.isVisible = contacts.size >= 2
        val pendingShown = pending.take(pendingVisibleLimit)
        val contactsShown = contacts.take(contactVisibleLimit)
        val key = pendingShown.joinToString("|") { it.uri.uri } + "#" +
            contactsShown.joinToString("|") { it.uri.uri + ":" + it.status + ":" + sortNameFor(account, it) } +
            "#$pendingVisibleLimit:$contactVisibleLimit:${pending.size}:${contacts.size}"
        if (key == renderedKey) return
        renderedKey = key
        labelDisposables.clear()
        b.seniorInvitationsContainer.removeAllViews()
        b.seniorContactsContainer.removeAllViews()

        for (conversation in pendingShown) {
            addPendingRequestCard(account, conversation)
        }
        val hiddenPending = pending.drop(pendingShown.size)
        if (hiddenPending.isNotEmpty()) addPendingOverflowCard(account, hiddenPending)
        for (contact in contactsShown) {
            addContactButton(account, contact)
        }
        val hiddenContacts = contacts.size - contactsShown.size
        if (hiddenContacts > 0) {
            val more = bigButton(
                getString(R.string.senior_contacts_show_more, hiddenContacts),
                R.color.senior_primary, 70f, 22f
            )
            more.setOnClickListener {
                contactVisibleLimit += 30
                renderedKey = null
                refreshUi()
            }
            b.seniorContactsContainer.addView(more, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) })
        }
        b.seniorEmptyHint.isVisible = pending.isEmpty() && contacts.isEmpty()
    }

    private fun sortNameFor(account: Account, contact: Contact): String {
        val id = contact.uri.rawRingId
        return getSavedContactName(account.accountId, id)
            ?: contactDisplayNames[id]
            ?: displayNameForContact(account.accountId, contact, null)
    }

    private fun addPendingRequestCard(account: Account, conversation: Conversation) {
        val b = binding ?: return
        val rawId = conversation.request?.from?.rawRingId ?: conversation.uri.rawRingId
        val fallbackName = getString(R.string.senior_contact_fallback, rawId.takeLast(4).uppercase())
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBackground(R.color.senior_surface, 20)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        val title = TextView(this).apply {
            text = getString(R.string.senior_pending_title, fallbackName)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_text))
            gravity = Gravity.CENTER
        }
        labelDisposables.add(
            mConversationFacade.observeConversation(conversation)
                .observeOn(DeviceUtils.uiScheduler)
                .subscribe({ model ->
                    title.text = getString(R.string.senior_pending_title, cleanDisplayName(model.title, fallbackName))
                }, {})
        )
        val accept = bigButton(getString(R.string.senior_accept), R.color.senior_green, 84f)
        accept.setOnClickListener {
            showPairCodeAcceptDialog(account, conversation, rawId)
        }
        val decline = bigButton(getString(R.string.senior_decline), R.color.senior_neutral, 70f, 24f)
        decline.setOnClickListener {
            mConversationFacade.discardRequest(account.accountId, conversation.uri)
            renderedKey = null
            refreshUi()
        }
        card.addView(title)
        card.addView(accept, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        card.addView(decline, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        b.seniorInvitationsContainer.addView(card)
    }

    private fun addPendingOverflowCard(account: Account, remaining: List<Conversation>) {
        val b = binding ?: return
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBackground(R.color.senior_surface, 20)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_pending_more_title, remaining.size)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_orange))
            gravity = Gravity.CENTER
        })
        val more = bigButton(getString(R.string.senior_pending_show_more), R.color.senior_primary, 74f, 23f)
        more.setOnClickListener {
            pendingVisibleLimit += 20
            renderedKey = null
            refreshUi()
        }
        card.addView(more, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        val declineRest = bigButton(getString(R.string.senior_pending_decline_rest), R.color.senior_neutral, 70f, 22f)
        declineRest.setOnClickListener {
            for (conversation in remaining) {
                mConversationFacade.discardRequest(account.accountId, conversation.uri)
            }
            renderedKey = null
            refreshUi()
        }
        card.addView(declineRest, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        b.seniorInvitationsContainer.addView(card)
    }

    private fun contactButtonLabel(name: String): CharSequence {
        val action = getString(R.string.senior_contact_call_action)
        val builder = SpannableStringBuilder()
        builder.append(name)
        builder.setSpan(StyleSpan(Typeface.BOLD), 0, name.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        builder.append("\n")
        val start = builder.length
        builder.append(action)
        builder.setSpan(RelativeSizeSpan(0.72f), start, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        builder.setSpan(StyleSpan(Typeface.NORMAL), start, builder.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        return builder
    }

    private fun setContactButtonLabel(button: MaterialButton, name: String) {
        button.text = contactButtonLabel(name)
        button.contentDescription = getString(R.string.senior_call_contact, name)
    }

    private fun addContactButton(account: Account, contact: Contact) {
        val b = binding ?: return
        val button = layoutInflater.inflate(R.layout.item_senior_contact, b.seniorContactsContainer, false) as MaterialButton
        button.setOnClickListener { confirmCallContact(account, contact) }
        button.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(if (compactHomeLayout) 8 else 16) }
        if (compactHomeLayout) {
            button.minimumHeight = dp(64)
            button.textSize = 22f
            button.setPadding(dp(16), dp(4), dp(16), dp(4))
            button.iconSize = dp(28)
            button.iconPadding = dp(10)
            button.cornerRadius = dp(18)
        }
        button.setOnLongClickListener {
            showRenameContactDialog(account, contact)
            true
        }
        b.seniorContactsContainer.addView(button)
        val initialName = getSavedContactName(account.accountId, contact.uri.rawRingId)
            ?: contactDisplayNames[contact.uri.rawRingId]
            ?: displayNameForContact(account.accountId, contact, null)
        setContactButtonLabel(button, initialName)
        contactDisplayNames[contact.uri.rawRingId] = initialName
        labelDisposables.add(
            mContactService.observeContact(account.accountId, contact, false)
                .observeOn(DeviceUtils.uiScheduler)
                .subscribe({ vm ->
                    val name = displayNameForContact(account.accountId, contact, vm.displayName)
                    contactDisplayNames[contact.uri.rawRingId] = name
                    setContactButtonLabel(button, name)
                }, {
                    val name = displayNameForContact(account.accountId, contact, null)
                    contactDisplayNames[contact.uri.rawRingId] = name
                    setContactButtonLabel(button, name)
                })
        )
    }

    private fun bigButton(label: String, colorRes: Int, heightDp: Float, textSizeSp: Float = 28f): MaterialButton {
        val effectiveHeight = if (compactHomeLayout) (heightDp * 0.82f).coerceAtLeast(52f) else heightDp
        val effectiveTextSize = if (compactHomeLayout) (textSizeSp * 0.9f).coerceAtLeast(18f) else textSizeSp
        return MaterialButton(this).apply {
            text = label
            isAllCaps = false
            textSize = effectiveTextSize
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(getColor(colorRes))
            cornerRadius = dp(if (compactHomeLayout) 20 else 24)
            minimumHeight = dp(effectiveHeight.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(if (compactHomeLayout) 12 else 16), dp(if (compactHomeLayout) 8 else 12), dp(if (compactHomeLayout) 12 else 16), dp(if (compactHomeLayout) 8 else 12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun roundedBackground(colorRes: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(getColor(colorRes))
    }

    private fun roundedColorBackground(color: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(color)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    // ---- Outgoing contact requests -----------------------------------------------------------

    private fun outgoingKey(accountId: String, id: String): String = "$accountId|$id"

    private fun outgoingPrefs() = getSharedPreferences(PREFS_OUTGOING, Context.MODE_PRIVATE)

    private fun recordOutgoingRequest(accountId: String, id: String, name: String?) {
        val displayName = name?.trim().orEmpty()
            .ifEmpty { getString(R.string.senior_contact_fallback, id.takeLast(4).uppercase()) }
        val encoded = Base64.encodeToString(displayName.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        SeniorSecureStore.putString(this, PREFS_OUTGOING, "${outgoingKey(accountId, id)}|name", encoded)
        outgoingPrefs().edit()
            .putLong("${outgoingKey(accountId, id)}|sent", System.currentTimeMillis())
            .putInt("${outgoingKey(accountId, id)}|attempts", 0)
            .apply()
        renderedOutgoingKey = null
        renderedKey = null
    }

    private fun clearOutgoingRequest(accountId: String, id: String) {
        val prefix = outgoingKey(accountId, id)
        SeniorSecureStore.remove(this, PREFS_OUTGOING, "$prefix|name")
        outgoingPrefs().edit()
            .remove("$prefix|sent")
            .remove("$prefix|attempts")
            .apply()
        renderedOutgoingKey = null
    }

    private fun outgoingName(encoded: String?): String {
        if (encoded.isNullOrBlank()) return getString(R.string.senior_nearby_unknown_device)
        return try {
            String(Base64.decode(encoded, Base64.NO_WRAP), Charsets.UTF_8)
        } catch (e: Exception) {
            getString(R.string.senior_nearby_unknown_device)
        }
    }

    private fun refreshOutgoingRequests(account: Account) {
        val b = binding ?: return
        val prefs = outgoingPrefs()
        val prefix = "${account.accountId}|"
        val now = System.currentTimeMillis()
        val entries = ArrayList<Pair<String, String>>()
        val keys = prefs.all.keys.toList()
        for (key in keys) {
            if (!key.startsWith(prefix) || !key.endsWith("|name")) continue
            val base = key.removeSuffix("|name")
            val id = base.removePrefix(prefix)
            val current = try { account.contacts[id] } catch (e: Exception) { null }
            if (current?.status == Contact.Status.CONFIRMED) {
                clearOutgoingRequest(account.accountId, id)
                contactDisplayNames[id] = outgoingName(SeniorSecureStore.getString(this, PREFS_OUTGOING, "$base|name"))
                continue
            }
            if (current == null && removingContacts.contains(id)) {
                clearOutgoingRequest(account.accountId, id)
                continue
            }
            val name = outgoingName(SeniorSecureStore.getString(this, PREFS_OUTGOING, "$base|name"))
            val sent = prefs.getLong("$base|sent", 0L)
            val attempts = prefs.getInt("$base|attempts", 0)
            if (now - sent >= OUTGOING_RETRY_MS && attempts < OUTGOING_MAX_AUTO_RETRIES) {
                prefs.edit()
                    .putLong("$base|sent", now)
                    .putInt("$base|attempts", attempts + 1)
                    .apply()
                sendTrustRequestWithName(account.accountId, id)
            }
            entries.add(id to name)
        }
        entries.sortBy { it.second.lowercase() }
        val key = entries.joinToString("|") { it.first + ":" + it.second }
        if (key == renderedOutgoingKey) return
        renderedOutgoingKey = key
        b.seniorOutgoingContainer.removeAllViews()
        b.seniorOutgoingContainer.isVisible = entries.isNotEmpty()
        for ((id, name) in entries) {
            addOutgoingRequestCard(account, id, name)
        }
    }

    private fun addOutgoingRequestCard(account: Account, id: String, name: String) {
        val b = binding ?: return
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBackground(R.color.senior_surface, 20)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_outgoing_title, name)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_orange))
            gravity = Gravity.CENTER
        })
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_outgoing_message, name)
            textSize = 21f
            setTextColor(getColor(R.color.senior_text))
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
        })
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_pair_code_sender, pairCode(account.username, id))
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_primary))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        })
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_pair_code_sender_hint)
            textSize = 19f
            setTextColor(getColor(R.color.senior_neutral))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
        val resend = bigButton(getString(R.string.senior_outgoing_resend), R.color.senior_primary, 78f, 24f)
        resend.setOnClickListener {
            val prefs = outgoingPrefs()
            val base = outgoingKey(account.accountId, id)
            prefs.edit()
                .putLong("$base|sent", System.currentTimeMillis())
                .putInt("$base|attempts", 0)
                .apply()
            sendTrustRequestWithName(account.accountId, id)
            Toast.makeText(this, R.string.senior_outgoing_resent, Toast.LENGTH_LONG).show()
        }
        card.addView(resend, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        val cancel = bigButton(getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 66f, 22f)
        cancel.setOnClickListener {
            clearOutgoingRequest(account.accountId, id)
            saveContactName(account.accountId, id, null)
            removingContacts.add(id)
            mAccountService.removeContact(account.accountId, id, false)
            renderedKey = null
            renderedOutgoingKey = null
            refreshUi()
        }
        card.addView(cancel, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        b.seniorOutgoingContainer.addView(card)
    }

    // ---- Short ID (registered name) ----------------------------------------------------------

    private fun shortIdCandidate(accountId: String, attempt: Int): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("$accountId:$attempt".toByteArray(Charsets.UTF_8))
        val alphabet = "abcdefghjkmnpqrstuvwxyz23456789"
        val length = when {
            attempt < 5 -> 5
            attempt < 9 -> 6
            else -> 7
        }
        val sb = StringBuilder(length)
        var index = 0
        while (sb.length < length && index < digest.size) {
            val value = digest[index].toInt() and 0xFF
            if (value < (256 / alphabet.length) * alphabet.length) {
                sb.append(alphabet[value % alphabet.length])
            }
            index++
        }
        while (sb.length < length) sb.append('x')
        return sb.toString()
    }

    private fun ensureShortId(account: Account) {
        if (account.registeredName.isNotBlank()) return
        if (account.accountId in shortIdDisabledAccounts) return
        if (account.hasPassword()) return
        if (account.registeringUsername || account.accountId in shortIdRequestsInProgress) return
        val next = shortIdNextTry[account.accountId] ?: 0L
        if (System.currentTimeMillis() < next) return
        val attempt = shortIdAttempts[account.accountId] ?: 0
        if (attempt >= 10) return
        val code = shortIdCandidate(account.accountId, attempt)
        shortIdRequestsInProgress.add(account.accountId)
        shortIdNextTry[account.accountId] = System.currentTimeMillis() + 15_000L
        mAccountService.registerName(account, code, AccountService.ACCOUNT_SCHEME_NONE, "")
    }

    private fun configureSeniorAudioOnce(account: Account) {
        // Never reconfigure codecs while a call is running; wait until the call ends.
        if (mCallService.hasActiveCalls()) return
        if (audioConfiguredAccounts.add(account.accountId)) {
            mAccountService.configureSeniorAudioCodec(account.accountId)
        }
    }

    private fun storeNfcContact(account: Account) {
        val id = account.username?.trim()?.lowercase()?.takeIf { Regex("^[0-9a-f]{40}$").matches(it) } ?: return
        val name = ownNameForProfile()
        val prefs = getSharedPreferences(SeniorNfcHceService.PREFS_NFC_CONTACT, Context.MODE_PRIVATE)
        val savedId = SeniorSecureStore.getString(this, SeniorNfcHceService.PREFS_NFC_CONTACT, SeniorNfcHceService.KEY_ACCOUNT_ID)
        val savedName = SeniorSecureStore.getString(this, SeniorNfcHceService.PREFS_NFC_CONTACT, SeniorNfcHceService.KEY_NAME)
        if (savedId != id || savedName != name) {
            SeniorSecureStore.putString(this, SeniorNfcHceService.PREFS_NFC_CONTACT, SeniorNfcHceService.KEY_ACCOUNT_ID, id)
            SeniorSecureStore.putString(this, SeniorNfcHceService.PREFS_NFC_CONTACT, SeniorNfcHceService.KEY_NAME, name)
        }
    }

    private fun startNearbyDiscovery() {
        if (nearbyDiscovery == null) {
            nearbyDiscovery = SeniorNearbyDiscovery(
                applicationContext,
                ownIdProvider = { mAccountService.currentAccount?.username },
                ownNameProvider = { getOwnName()?.takeIf { it.isNotBlank() } ?: "" }
            )
        }
        nearbyDiscovery?.start()
    }

    private fun stopNearbyDiscovery() {
        nearbyDiscovery?.stop()
        renderedNearbyKey = null
        val b = binding ?: return
        b.seniorNearbyContainer.removeAllViews()
        b.seniorNearbyContainer.isVisible = false
    }

    private fun refreshNearbyPeers(account: Account) {
        val b = binding ?: return
        val discovery = nearbyDiscovery ?: return
        discovery.ensureRunning()
        val peers = discovery.peers().filter { peer ->
            account.contacts[peer.id] == null && peer.id !in nearbyRequestSent
        }.take(20)
        val bluetoothOff = peers.isEmpty() && discovery.state() == SeniorNearbyDiscovery.State.BLUETOOTH_OFF
        val key = peers.joinToString("|") { it.id + ":" + it.name } + "#" + (if (bluetoothOff) "bt_off" else "")
        if (key == renderedNearbyKey) return
        renderedNearbyKey = key
        b.seniorNearbyContainer.removeAllViews()
        b.seniorNearbyContainer.isVisible = peers.isNotEmpty() || bluetoothOff
        for (peer in peers) {
            addNearbyPeerCard(account, peer)
        }
        if (bluetoothOff) {
            addBluetoothOffCard()
        }
    }

    private fun addBluetoothOffCard() {
        val b = binding ?: return
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBackground(R.color.senior_surface, 20)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_nearby_bluetooth_off)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_orange))
            gravity = Gravity.CENTER
        })
        val enable = bigButton(getString(R.string.senior_nearby_bluetooth_on), R.color.senior_primary, 78f, 24f)
        enable.setOnClickListener { openBluetoothSettings() }
        card.addView(enable, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        b.seniorNearbyContainer.addView(card)
    }

    private fun addNearbyPeerCard(account: Account, peer: SeniorNearbyDiscovery.Peer) {
        val b = binding ?: return
        val displayName = peer.name.takeIf { it.isNotBlank() }
            ?: getString(R.string.senior_nearby_unknown_device)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBackground(R.color.senior_surface, 20)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_nearby_peer_title, displayName)
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_green))
            gravity = Gravity.CENTER
        })
        val add = bigButton(getString(R.string.senior_add_contact), R.color.senior_primary, 84f, 26f)
        add.setOnClickListener { confirmAddNearbyPeer(account, peer) }
        card.addView(add, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        b.seniorNearbyContainer.addView(card)
    }

    private fun confirmAddNearbyPeer(account: Account, peer: SeniorNearbyDiscovery.Peer) {
        val displayName = peer.name.takeIf { it.isNotBlank() }
            ?: getString(R.string.senior_nearby_unknown_device)
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_nearby_confirm_title))
        addDialogText(container, getString(R.string.senior_nearby_confirm_message, displayName))
        addDialogButton(container, getString(R.string.senior_add_dialog_confirm), R.color.senior_primary, 82f, 26f) {
            dialog?.dismiss()
            addNearbyPeer(account, peer)
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 72f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun addNearbyPeer(account: Account, peer: SeniorNearbyDiscovery.Peer) {
        val id = peer.id
        if (!Regex("^[0-9a-f]{40}$").matches(id)) return
        val savedName = peer.name.takeIf { it.isNotBlank() }
        saveContactName(account.accountId, id, savedName)
        removingContacts.remove(id)
        nearbyRequestSent.add(id)
        mAccountService.addContact(account.accountId, id)
        sendTrustRequestWithName(account.accountId, id)
        recordOutgoingRequest(account.accountId, id, savedName)
        Toast.makeText(this, R.string.senior_contact_request_sent, Toast.LENGTH_LONG).show()
        renderedNearbyKey = null
        renderedKey = null
        refreshUi()
    }

    private fun launchNfcAdd() {
        val adapter = NfcAdapter.getDefaultAdapter(this)
        if (adapter == null) {
            Toast.makeText(this, R.string.senior_nfc_unavailable, Toast.LENGTH_LONG).show()
            return
        }
        if (!adapter.isEnabled) {
            showNfcDisabledDialog()
            return
        }
        nfcScanLauncher.launch(Intent(this, SeniorNfcActivity::class.java))
    }

    private fun showNfcDisabledDialog() {
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_nfc_disabled_title))
        addDialogText(container, getString(R.string.senior_nfc_disabled_message))
        addDialogButton(container, getString(R.string.senior_nfc_open_settings), R.color.senior_primary, 78f, 24f) {
            dialog?.dismiss()
            try {
                startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
            } catch (e: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                } catch (ignored: Exception) {
                    Log.w(TAG, "Cannot open NFC settings", e)
                }
            }
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 72f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun confirmCallContact(account: Account, contact: Contact) {
        val name = contactDisplayNames[contact.uri.rawRingId]
            ?: displayNameForContact(account.accountId, contact, null)
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_call_confirm_title))
        addDialogText(container, getString(R.string.senior_call_confirm_message, name))
        addDialogButton(container, getString(R.string.senior_call_confirm_button), R.color.senior_green, 84f, 27f) {
            dialog?.dismiss()
            callContact(account, contact)
        }
        addDialogButton(container, getString(R.string.senior_remove_cancel), R.color.senior_neutral, 72f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun refreshMissedCall(account: Account?) {
        val b = binding ?: return
        val prefs = getSharedPreferences(PREFS_MISSED_CALL, Context.MODE_PRIVATE)
        val id = SeniorSecureStore.getString(this, PREFS_MISSED_CALL, SeniorCallFragment.KEY_MISSED_ID)
        val time = prefs.getLong(SeniorCallFragment.KEY_MISSED_TIME, 0L)
        if (id.isNullOrBlank() || time == 0L) {
            if (renderedMissedKey != null) {
                renderedMissedKey = null
                b.seniorMissedContainer.removeAllViews()
                b.seniorMissedContainer.isVisible = false
            }
            return
        }
        val accountId = SeniorSecureStore.getString(this, PREFS_MISSED_CALL, SeniorCallFragment.KEY_MISSED_ACCOUNT)
        val uri = SeniorSecureStore.getString(this, PREFS_MISSED_CALL, SeniorCallFragment.KEY_MISSED_URI)
        val name = SeniorSecureStore.getString(this, PREFS_MISSED_CALL, SeniorCallFragment.KEY_MISSED_NAME)
            ?.takeIf { it.isNotBlank() } ?: getString(R.string.senior_unknown_caller)
        val key = "$accountId:$id:$time:$name"
        if (key == renderedMissedKey) return
        renderedMissedKey = key
        b.seniorMissedContainer.removeAllViews()
        b.seniorMissedContainer.isVisible = true
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBackground(R.color.senior_surface, 20)
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(16) }
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_missed_call_title, name)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_red))
            gravity = Gravity.CENTER
        })
        val canCallBack = account != null && !accountId.isNullOrBlank()
        if (canCallBack) {
            val callback = bigButton(getString(R.string.senior_callback), R.color.senior_green, 82f, 26f)
            callback.setOnClickListener {
                clearMissedCall()
                callMissedBack(account!!, id, uri)
            }
            card.addView(callback, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) })
        }
        val ok = bigButton(getString(R.string.senior_ok), R.color.senior_neutral, 66f, 22f)
        ok.setOnClickListener {
            clearMissedCall()
            renderedKey = null
            refreshUi()
        }
        card.addView(ok, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(8) })
        b.seniorMissedContainer.addView(card)
    }

    private fun clearMissedCall() {
        SeniorSecureStore.clear(this, PREFS_MISSED_CALL)
        renderedMissedKey = null
        val b = binding ?: return
        b.seniorMissedContainer.removeAllViews()
        b.seniorMissedContainer.isVisible = false
    }

    private fun callMissedBack(account: Account, id: String, uriString: String?) {
        val contact = account.getContact(id)
        if (contact != null) {
            callContact(account, contact)
            return
        }
        val raw = uriString?.takeIf { it.isNotBlank() }
        val target = if (raw != null) {
            try { Uri.fromString(raw) } catch (_: Exception) { Uri.fromId(id) }
        } else Uri.fromId(id)
        callTarget(account, target)
    }

    private fun clearCallHistoryView() {
        val b = binding ?: return
        renderedHistoryKey = null
        b.seniorCallHistory.isVisible = false
    }

    private fun historyNameFor(account: Account, record: SeniorCallRecord): String {
        val id = record.contactId
        if (!id.isNullOrBlank()) {
            getSavedContactName(account.accountId, id)?.takeIf { it.isNotBlank() }?.let { return it }
            contactDisplayNames[id]?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return record.name.takeIf { it.isNotBlank() }
            ?: getString(R.string.senior_unknown_caller)
    }

    private fun historyTimeLabel(timestamp: Long): String {
        val now = java.util.Calendar.getInstance()
        val then = java.util.Calendar.getInstance().apply { timeInMillis = timestamp }
        val sameDay = now.get(java.util.Calendar.YEAR) == then.get(java.util.Calendar.YEAR) &&
            now.get(java.util.Calendar.DAY_OF_YEAR) == then.get(java.util.Calendar.DAY_OF_YEAR)
        val pattern = if (sameDay) "HH:mm" else "dd.MM. HH:mm"
        return SimpleDateFormat(pattern, Locale.GERMANY).format(Date(timestamp))
    }

    private fun historyStatus(record: SeniorCallRecord): Pair<Int, Int> = when (record.kind) {
        SeniorCallLog.KIND_MISSED -> R.string.senior_history_missed to R.color.senior_red
        SeniorCallLog.KIND_INCOMING -> R.string.senior_history_incoming to R.color.senior_green
        SeniorCallLog.KIND_OUTGOING -> R.string.senior_history_outgoing to R.color.senior_green
        SeniorCallLog.KIND_DECLINED -> R.string.senior_history_declined to R.color.senior_orange
        SeniorCallLog.KIND_NO_ANSWER -> R.string.senior_history_no_answer to R.color.senior_orange
        SeniorCallLog.KIND_REJECTED -> R.string.senior_history_rejected to R.color.senior_orange
        SeniorCallLog.KIND_FAILED -> R.string.senior_history_failed to R.color.senior_red
        else -> R.string.senior_history_canceled to R.color.senior_neutral
    }

    private fun refreshCallHistory(account: Account) {
        val b = binding ?: return
        val records = SeniorCallLog.list(this, account.accountId)
        val key = records.take(12).joinToString("|") {
            "${it.timestamp}:${it.kind}:${it.contactId}:${historyNameFor(account, it)}"
        }
        if (key == renderedHistoryKey) return
        renderedHistoryKey = key
        // Keep the home screen uncluttered: history opens from a secondary button/dialog.
        b.seniorCallHistory.isVisible = records.isNotEmpty()
    }

    private fun showCallHistoryDialog(account: Account) {
        val records = SeniorCallLog.list(this, account.accountId)
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_history_title))
        if (records.isEmpty()) {
            addDialogText(container, getString(R.string.senior_history_empty))
        } else {
            for (record in records.take(12)) {
                addCallHistoryCard(container, account, record) {
                    dialog?.dismiss()
                    confirmCallHistory(account, record)
                }
            }
        }
        addDialogButton(container, getString(R.string.senior_id_dialog_close), R.color.senior_neutral, 68f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun addCallHistoryCard(
        parent: LinearLayout,
        account: Account,
        record: SeniorCallRecord,
        onClick: () -> Unit
    ) {
        val name = historyNameFor(account, record)
        val (statusRes, colorRes) = historyStatus(record)
        val statusText = getString(
            R.string.senior_history_entry,
            getString(statusRes),
            historyTimeLabel(record.timestamp)
        )
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = roundedBackground(R.color.senior_background, 18)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            isClickable = true
            isFocusable = true
            contentDescription = getString(R.string.senior_call_contact, name)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            setOnClickListener { onClick() }
        }
        card.addView(TextView(this).apply {
            text = name
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_text))
            gravity = Gravity.CENTER
        })
        card.addView(TextView(this).apply {
            text = statusText
            textSize = 20f
            setTextColor(getColor(colorRes))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
        parent.addView(card)
    }

    private fun confirmCallHistory(account: Account, record: SeniorCallRecord) {
        val id = record.contactId?.takeIf { Regex("^[0-9a-f]{40}$").matches(it) }
        val contact = id?.let {
            try { account.contacts[it] } catch (e: Exception) { null }
        }
        if (contact != null && contact.status == Contact.Status.CONFIRMED && !contact.isBlocked) {
            confirmCallContact(account, contact)
            return
        }
        val target = historyTarget(record, id) ?: return
        val name = historyNameFor(account, record)
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_history_call_confirm_title))
        addDialogText(container, getString(R.string.senior_history_call_confirm_message, name))
        addDialogButton(container, getString(R.string.senior_call_confirm_button), R.color.senior_green, 84f, 27f) {
            dialog?.dismiss()
            callTarget(account, target)
        }
        addDialogButton(container, getString(R.string.senior_remove_cancel), R.color.senior_neutral, 72f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun historyTarget(record: SeniorCallRecord, id: String?): Uri? {
        val raw = record.contactUri?.takeIf { it.isNotBlank() }
        if (raw != null) {
            try {
                return Uri.fromString(raw)
            } catch (_: Exception) {
                // Fall through to the ID.
            }
        }
        val validId = id ?: record.contactId?.takeIf { Regex("^[0-9a-f]{40}$").matches(it) }
        return validId?.let { Uri.fromId(it) }
    }

    private fun callTarget(account: Account, target: Uri) {
        val intent = Intent(Intent.ACTION_CALL)
            .setClass(this, CallActivity::class.java)
            .putExtras(ConversationPath.toBundle(account.accountId, target))
            .putExtra(Intent.EXTRA_PHONE_NUMBER, target.uri)
            .putExtra(CallFragment.KEY_HAS_VIDEO, false)
        startActivity(intent)
    }

    private fun callContact(account: Account, contact: Contact) {
        val conversationUri = try {
            contact.conversationUri.blockingFirst()
        } catch (e: Exception) {
            contact.uri
        }
        val intent = Intent(Intent.ACTION_CALL)
            .setClass(this, CallActivity::class.java)
            .putExtras(ConversationPath.toBundle(account.accountId, conversationUri))
            .putExtra(Intent.EXTRA_PHONE_NUMBER, contact.uri.uri)
            .putExtra(CallFragment.KEY_HAS_VIDEO, false)
        startActivity(intent)
    }

    private fun showGroupCallDialog() {
        val account = mAccountService.currentAccount ?: return
        val contacts = try {
            account.contacts.values
                .filter {
                    !it.isBlocked && !it.isUser && it.status == Contact.Status.CONFIRMED
                }
                .sortedWith(compareBy<Contact> { sortNameFor(account, it).lowercase() }
                    .thenBy { it.uri.rawRingId })
        } catch (e: Exception) {
            emptyList()
        }
        if (contacts.size < 2) return

        val selected = LinkedHashSet<String>()
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_group_call_title))
        addDialogText(container, getString(R.string.senior_group_call_message))
        val statusView = TextView(this).apply {
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_primary))
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        container.addView(statusView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val rows = ArrayList<Pair<String, MaterialButton>>()
        for (contact in contacts) {
            val id = contact.uri.rawRingId
            if (!Regex("^[0-9a-f]{40}$").matches(id)) continue
            val name = sortNameFor(account, contact)
            val button = bigButton(name, R.color.senior_neutral, 68f, 23f)
            button.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            button.tag = name
            rows.add(id to button)
            container.addView(button)
        }
        val confirm = addDialogButton(
            container,
            getString(R.string.senior_group_call_confirm, 0),
            R.color.senior_green,
            80f,
            25f
        ) {
            if (selected.size < 2) return@addDialogButton
            val chosen = contacts.filter { selected.contains(it.uri.rawRingId) }
            if (chosen.size < 2) return@addDialogButton
            dialog?.dismiss()
            startGroupCall(account, chosen)
        }
        confirm.isEnabled = false
        addDialogButton(
            container,
            getString(R.string.senior_add_dialog_cancel),
            R.color.senior_neutral,
            70f,
            22f
        ) {
            dialog?.dismiss()
        }
        fun update() {
            updateGroupSelection(account, rows, selected, statusView, confirm)
        }
        for ((id, button) in rows) {
            button.setOnClickListener {
                if (selected.contains(id)) {
                    selected.remove(id)
                } else if (selected.size >= GROUP_MAX_PARTICIPANTS) {
                    Toast.makeText(
                        this,
                        getString(R.string.senior_group_call_max, GROUP_MAX_PARTICIPANTS),
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                } else {
                    selected.add(id)
                }
                update()
            }
        }
        update()
        dialog = showSeniorDialog(container)
    }

    private fun updateGroupSelection(
        account: Account,
        rows: List<Pair<String, MaterialButton>>,
        selected: Set<String>,
        statusView: TextView,
        confirm: MaterialButton? = null
    ) {
        statusView.text = getString(R.string.senior_group_call_selected, selected.size)
        confirm?.let {
            it.isEnabled = selected.size >= 2
            it.text = getString(R.string.senior_group_call_confirm, selected.size)
        }
        for ((id, button) in rows) {
            val contact = account.contacts[id]
            val name = if (contact != null) sortNameFor(account, contact) else (button.tag as? String ?: id.takeLast(4))
            val isSelected = selected.contains(id)
            button.backgroundTintList = ColorStateList.valueOf(
                getColor(if (isSelected) R.color.senior_green else R.color.senior_neutral)
            )
            button.text = if (isSelected) "$name ✓" else name
        }
    }

    private fun startGroupCall(account: Account, contacts: List<Contact>) {
        if (contacts.size < 2) return
        val first = contacts.first()
        val conversationUri = try {
            first.conversationUri.blockingFirst()
        } catch (e: Exception) {
            first.uri
        }
        val additional = ArrayList<String>()
        for (contact in contacts.drop(1)) {
            val id = contact.uri.rawRingId
            if (Regex("^[0-9a-f]{40}$").matches(id)) additional.add(id)
        }
        val intent = Intent(Intent.ACTION_CALL)
            .setClass(this, CallActivity::class.java)
            .putExtras(ConversationPath.toBundle(account.accountId, conversationUri))
            .putExtra(Intent.EXTRA_PHONE_NUMBER, first.uri.uri)
            .putExtra(CallFragment.KEY_HAS_VIDEO, false)
            .putStringArrayListExtra(SeniorCallFragment.EXTRA_GROUP_PARTICIPANTS, additional)
        startActivity(intent)
    }

    // ---- Senior-friendly dialog helpers -------------------------------------------------------

    private fun seniorDialogWidthPx(): Int {
        val rootWidth = binding?.root?.width?.takeIf { it > 0 }
        val wmWidth = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                windowManager.currentWindowMetrics.bounds.width().takeIf { it > 0 }
            } catch (_: Exception) {
                null
            }
        } else null
        val screenWidth = rootWidth ?: wmWidth ?: resources.displayMetrics.widthPixels
        val maxByScreen = (screenWidth - dp(24)).coerceAtLeast(1)
        return maxByScreen.coerceAtMost(dp(560)).coerceAtLeast(minOf(dp(280), maxByScreen))
    }

    private fun dialogContainer(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = roundedBackground(R.color.senior_surface, 24)
        setPadding(dp(20), dp(14), dp(20), dp(14))
    }

    private fun addDialogTitle(container: LinearLayout, text: String) {
        container.addView(TextView(this).apply {
            this.text = text
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_text))
            gravity = Gravity.CENTER
        })
    }

    private fun addDialogText(container: LinearLayout, text: String, topMarginDp: Int = 12) {
        container.addView(TextView(this).apply {
            this.text = text
            textSize = 22f
            setTextColor(getColor(R.color.senior_text))
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topMarginDp) })
    }

    private fun addDialogEdit(
        container: LinearLayout,
        hint: String,
        inputType: Int,
        prefill: String = "",
        topMarginDp: Int = 12
    ): EditText {
        val edit = EditText(this).apply {
            this.hint = hint
            this.inputType = inputType
            textSize = 24f
            setSingleLine(true)
            setText(prefill)
            setTextColor(getColor(R.color.senior_text))
            setHintTextColor(getColor(R.color.senior_neutral))
            background = roundedColorBackground(Color.parseColor("#E8EEF7"), 14)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        container.addView(edit, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topMarginDp) })
        return edit
    }

    private fun addDialogButton(
        container: LinearLayout,
        label: String,
        colorRes: Int,
        heightDp: Float = 76f,
        textSizeSp: Float = 24f,
        onClick: () -> Unit
    ): MaterialButton {
        val button = bigButton(label, colorRes, heightDp, textSizeSp)
        button.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) }
        button.setOnClickListener { onClick() }
        container.addView(button)
        return button
    }

    private fun addDialogButtonRow(
        container: LinearLayout,
        leftLabel: String,
        leftColorRes: Int,
        onLeft: () -> Unit,
        rightLabel: String,
        rightColorRes: Int,
        onRight: () -> Unit
    ) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }
        val left = bigButton(leftLabel, leftColorRes, 56f, 20f).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { onLeft() }
        }
        val right = bigButton(rightLabel, rightColorRes, 56f, 20f).apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(10)
            }
            setOnClickListener { onRight() }
        }
        row.addView(left)
        row.addView(right)
        container.addView(row)
    }

    private fun showSeniorDialog(container: LinearLayout): AlertDialog {
        val scroll = ScrollView(this).apply {
            addView(container, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setView(scroll)
            .show()
        val metrics = resources.displayMetrics
        val width = seniorDialogWidthPx()
        // Large system fonts can make dialogs taller than the screen. Cap the window height and
        // let the ScrollView handle the rest so no button gets clipped below the navigation bar.
        val maxHeight = (metrics.heightPixels * 0.82f).toInt()
        scroll.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST)
        )
        val measuredHeight = scroll.measuredHeight
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(
                width,
                if (measuredHeight > 0) measuredHeight.coerceAtMost(maxHeight)
                else ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        return dialog
    }

    // ---- Add contact --------------------------------------------------------------------------

    private fun showAddContactNearbyDialog() {
        if (mAccountService.currentAccount == null) return
        startNearbyDiscovery()
        nearbyDiscovery?.ensureRunning()
        val container = dialogContainer()
        addDialogTitle(container, getString(R.string.senior_nearby_add_title))
        addDialogText(container, getString(R.string.senior_nearby_add_message))
        val statusView = TextView(this).apply {
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_orange))
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }
        container.addView(statusView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        val peersContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        container.addView(peersContainer)

        var alert: AlertDialog? = null
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)) {
            addDialogButton(container, getString(R.string.senior_add_method_nfc), R.color.senior_green, 82f, 24f) {
                alert?.dismiss()
                launchNfcAdd()
            }
        }
        addDialogButton(container, getString(R.string.senior_nearby_more_methods), R.color.senior_primary, 72f, 23f) {
            alert?.dismiss()
            showMoreAddContactMethodsDialog()
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 68f, 22f) {
            alert?.dismiss()
        }

        val scroll = ScrollView(this).apply {
            addView(container, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        val dialog = MaterialAlertDialogBuilder(this)
            .setView(scroll)
            .show()
        alert = dialog
        val metrics = resources.displayMetrics
        val width = seniorDialogWidthPx()
        val maxHeight = (metrics.heightPixels * 0.82f).toInt()
        fun relayout() {
            scroll.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST)
            )
            val measuredHeight = scroll.measuredHeight
            dialog.window?.apply {
                setBackgroundDrawableResource(android.R.color.transparent)
                setLayout(
                    width,
                    if (measuredHeight > 0) measuredHeight.coerceAtMost(maxHeight)
                    else ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
        }
        var rendered = ""
        val updateRunnable = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                val account = mAccountService.currentAccount
                if (account == null) {
                    dialog.dismiss()
                    return
                }
                val discovery = nearbyDiscovery
                discovery?.ensureRunning()
                val state = discovery?.state() ?: SeniorNearbyDiscovery.State.UNSUPPORTED
                val peers = try {
                    discovery?.peers()?.filter { peer ->
                        account.contacts[peer.id] == null && peer.id !in nearbyRequestSent
                    }.orEmpty().take(20)
                } catch (e: Exception) {
                    emptyList()
                }
                val key = "$state#" + peers.joinToString("|") { it.id + ":" + it.name }
                if (key != rendered) {
                    rendered = key
                    peersContainer.removeAllViews()
                    when {
                        state == SeniorNearbyDiscovery.State.PERMISSION_REQUIRED -> {
                            statusView.text = getString(R.string.senior_nearby_permission_missing)
                            val allow = bigButton(
                                getString(R.string.senior_nearby_allow_permission),
                                R.color.senior_orange, 78f, 24f
                            )
                            allow.layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { topMargin = dp(12) }
                            allow.setOnClickListener {
                                dialog.dismiss()
                                requestMissingPermissions()
                            }
                            peersContainer.addView(allow)
                        }
                        state == SeniorNearbyDiscovery.State.BLUETOOTH_OFF -> {
                            statusView.text = getString(R.string.senior_nearby_bluetooth_off)
                            val enable = bigButton(
                                getString(R.string.senior_nearby_bluetooth_on),
                                R.color.senior_primary, 78f, 24f
                            )
                            enable.layoutParams = LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.WRAP_CONTENT
                            ).apply { topMargin = dp(12) }
                            enable.setOnClickListener {
                                dialog.dismiss()
                                openBluetoothSettings()
                            }
                            peersContainer.addView(enable)
                        }
                        state == SeniorNearbyDiscovery.State.UNSUPPORTED -> {
                            statusView.text = getString(R.string.senior_nearby_unsupported)
                        }
                        peers.isEmpty() -> {
                            statusView.text = getString(R.string.senior_nearby_searching)
                        }
                        else -> {
                            statusView.text = getString(R.string.senior_nearby_found)
                            for (peer in peers) {
                                val displayName = peer.name.takeIf { it.isNotBlank() }
                                    ?: getString(R.string.senior_nearby_unknown_device)
                                val add = bigButton(
                                    getString(R.string.senior_nearby_add_peer_button, displayName),
                                    R.color.senior_green, 84f, 25f
                                )
                                add.layoutParams = LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.WRAP_CONTENT
                                ).apply {
                                    topMargin = dp(12)
                                    bottomMargin = dp(2)
                                }
                                add.setOnClickListener {
                                    dialog.dismiss()
                                    confirmAddNearbyPeer(account, peer)
                                }
                                peersContainer.addView(add)
                            }
                        }
                    }
                    relayout()
                }
                handler.postDelayed(this, 700L)
            }
        }
        dialog.setOnDismissListener {
            handler.removeCallbacks(updateRunnable)
        }
        updateRunnable.run()
    }

    private fun showMoreAddContactMethodsDialog() {
        if (mAccountService.currentAccount == null) return
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_more_methods_title))
        addDialogText(container, getString(R.string.senior_more_methods_message))
        addDialogButton(container, getString(R.string.senior_add_method_qr), R.color.senior_primary, 84f, 26f) {
            dialog?.dismiss()
            qrScanLauncher.launch(Intent(this, SeniorQrScanActivity::class.java))
        }
        addDialogButton(container, getString(R.string.senior_add_method_id), R.color.senior_primary, 78f, 24f) {
            dialog?.dismiss()
            showAddContactDialog()
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 70f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun showAddContactDialog(prefixedId: String? = null, prefilledName: String? = null) {
        val account = mAccountService.currentAccount ?: return
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_add_dialog_title))
        addDialogText(container, getString(R.string.senior_add_dialog_message))
        val edit = addDialogEdit(
            container,
            getString(R.string.senior_add_dialog_hint),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            prefixedId.orEmpty()
        )
        val nameEdit = addDialogEdit(
            container,
            getString(R.string.senior_add_dialog_name_hint),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS,
            prefilledName.orEmpty()
        )
        var confirmButton: MaterialButton? = null
        confirmButton = addDialogButton(container, getString(R.string.senior_add_dialog_confirm), R.color.senior_primary, 82f, 26f) {
            val button = confirmButton ?: return@addDialogButton
            val input = edit.text?.toString().orEmpty().trim().lowercase().removePrefix("jami:")
            val directId = normalizeContactId(input)
            if (Regex("^[0-9a-f]{40}$").matches(directId)) {
                addContactAndRequest(account, directId, nameEdit.text?.toString(), null, dialog)
                return@addDialogButton
            }
            val shortInput = input.removePrefix("@").trim()
            if (!Regex("^[a-z0-9_-]{3,24}$").matches(shortInput)) {
                edit.error = getString(R.string.senior_invalid_id)
                return@addDialogButton
            }
            edit.error = null
            if (!button.isEnabled) return@addDialogButton
            button.isEnabled = false
            button.text = getString(R.string.senior_looking_up_id)
            mDisposable.add(
                mAccountService.findRegistrationByName("", "", shortInput)
                    .observeOn(DeviceUtils.uiScheduler)
                    .subscribe({ result ->
                        button.isEnabled = true
                        button.text = getString(R.string.senior_add_dialog_confirm)
                        if (result.state == AccountService.LookupState.Success) {
                            val resolved = result.address?.trim()?.lowercase()
                            if (resolved != null && Regex("^[0-9a-f]{40}$").matches(resolved)) {
                                addContactAndRequest(account, resolved, nameEdit.text?.toString(), shortInput, dialog)
                            } else {
                                edit.error = getString(R.string.senior_short_id_not_found)
                            }
                        } else if (result.state == AccountService.LookupState.NotFound ||
                            result.state == AccountService.LookupState.Invalid) {
                            edit.error = getString(R.string.senior_short_id_not_found)
                        } else {
                            edit.error = getString(R.string.senior_short_id_lookup_error)
                        }
                    }, { e ->
                        Log.w(TAG, "Short ID lookup failed", e)
                        button.isEnabled = true
                        button.text = getString(R.string.senior_add_dialog_confirm)
                        edit.error = getString(R.string.senior_short_id_lookup_error)
                    })
            )
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 72f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun ownNameForProfile(): String =
        getOwnName()?.takeIf { it.isNotBlank() } ?: "OpenCom"

    private fun addContactAndRequest(
        account: Account,
        id: String,
        enteredName: String?,
        lookupShortId: String?,
        dialog: AlertDialog?
    ) {
        if (!Regex("^[0-9a-f]{40}$").matches(id)) return
        val name = enteredName?.trim()?.takeIf { it.isNotEmpty() }
        saveContactName(account.accountId, id, name)
        removingContacts.remove(id)
        mAccountService.addContact(account.accountId, id)
        sendTrustRequestWithName(account.accountId, id)
        recordOutgoingRequest(account.accountId, id, name ?: lookupShortId)
        Toast.makeText(this, R.string.senior_contact_request_sent, Toast.LENGTH_LONG).show()
        dialog?.dismiss()
        renderedKey = null
        renderedOutgoingKey = null
        refreshUi()
    }

    private fun sendTrustRequestWithName(accountId: String, id: String) {
        val safeName = ownNameForProfile().replace("\r", " ").replace("\n", " ")
        val vcard = "BEGIN:VCARD\r\nVERSION:2.1\r\nFN:$safeName\r\nEND:VCARD\r\n"
        val blob = try {
            Blob.fromString(vcard)
        } catch (e: Exception) {
            Log.w(TAG, "Cannot build vCard payload", e)
            Blob()
        }
        Log.i(TAG, "Trust request queued for ${id.take(8)}...")
        mAccountService.sendTrustRequest(accountId, Uri.fromId(id), blob)
    }

    private fun contactNameKey(accountId: String, contactId: String): String = "$accountId:$contactId"

    private fun getSavedContactName(accountId: String, contactId: String): String? =
        SeniorSecureStore.getString(this, PREFS_CONTACT_NAMES, contactNameKey(accountId, contactId))

    private fun saveContactName(accountId: String, contactId: String, name: String?) {
        val key = contactNameKey(accountId, contactId)
        val safe = name?.replace(Regex("[\\p{Cntrl}]"), " ")?.trim()?.take(60)
        if (safe.isNullOrBlank()) SeniorSecureStore.remove(this, PREFS_CONTACT_NAMES, key)
        else SeniorSecureStore.putString(this, PREFS_CONTACT_NAMES, key, safe)
    }

    private fun getOwnName(): String? =
        SeniorSecureStore.getString(this, PREFS_SETTINGS, KEY_OWN_NAME)

    private fun saveOwnName(name: String?) {
        val safe = name?.replace(Regex("[\\p{Cntrl}]"), " ")?.trim()?.take(60)
        if (safe.isNullOrBlank()) SeniorSecureStore.remove(this, PREFS_SETTINGS, KEY_OWN_NAME)
        else SeniorSecureStore.putString(this, PREFS_SETTINGS, KEY_OWN_NAME, safe)
    }

    private fun looksLikeJamiId(value: String): Boolean =
        Regex("^[0-9a-fA-F]{40}$").matches(value.trim())

    private fun cleanDisplayName(raw: String?, fallback: String): String {
        val cleaned = raw?.replace(Regex("[\\p{Cntrl}]"), " ")?.trim().orEmpty().take(60)
        return cleaned.ifEmpty { fallback }
    }

    private fun pairCode(ownId: String?, peerId: String): String {
        val values = listOf(ownId.orEmpty().trim().lowercase(), peerId.trim().lowercase()).sorted()
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("opencom-pair:${values[0]}:${values[1]}".toByteArray(Charsets.UTF_8))
        val value = ((digest[0].toInt() and 0xFF) shl 16) or
            ((digest[1].toInt() and 0xFF) shl 8) or (digest[2].toInt() and 0xFF)
        val raw = String.format(Locale.ROOT, "%06d", value % 1_000_000)
        return raw.substring(0, 3) + " " + raw.substring(3)
    }

    private fun showPairCodeAcceptDialog(account: Account, conversation: Conversation, peerId: String) {
        val code = pairCode(account.username, peerId)
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_pair_code_title))
        addDialogText(container, getString(R.string.senior_pair_code_message))
        container.addView(TextView(this).apply {
            text = code
            textSize = 48f
            typeface = Typeface.MONOSPACE
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(getColor(R.color.senior_primary))
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(14), dp(10), dp(14))
            setBackgroundColor(Color.parseColor("#E8EEF7"))
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        addDialogButton(container, getString(R.string.senior_pair_code_accept), R.color.senior_green, 84f, 24f) {
            dialog?.dismiss()
            mConversationFacade.acceptRequest(conversation)
            renderedKey = null
            refreshUi()
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 68f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun displayNameForContact(accountId: String, contact: Contact, profileName: String?): String {
        val saved = getSavedContactName(accountId, contact.uri.rawRingId)
        if (!saved.isNullOrBlank()) return saved
        val cleanProfile = profileName?.replace(Regex("[\\p{Cntrl}]"), " ")?.trim().orEmpty().take(60)
        if (cleanProfile.isNotEmpty() && !looksLikeJamiId(cleanProfile)) return cleanProfile
        return getString(R.string.senior_contact_fallback, contact.uri.rawRingId.takeLast(4).uppercase())
    }

    private fun showRenameContactDialog(account: Account, contact: Contact) {
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_rename_title))
        val edit = addDialogEdit(
            container,
            getString(R.string.senior_rename_hint),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS,
            getSavedContactName(account.accountId, contact.uri.rawRingId).orEmpty()
        )
        addDialogButton(container, getString(R.string.senior_rename_save), R.color.senior_primary, 78f, 25f) {
            saveContactName(account.accountId, contact.uri.rawRingId, edit.text?.toString())
            renderedKey = null
            refreshUi()
            dialog?.dismiss()
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 70f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    // ---- Manage/remove contacts ---------------------------------------------------------------

    private fun showContactPicker(limit: Int = 50) {
        val account = mAccountService.currentAccount ?: return
        val contacts = account.contacts.values
            .filter {
                !it.isBlocked && !it.isUser && it.status == Contact.Status.CONFIRMED &&
                    it.uri.rawRingId !in removingContacts
            }
            .sortedWith(compareBy<Contact> { sortNameFor(account, it).lowercase() }
                .thenBy { it.uri.rawRingId })
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_select_contact_title))
        addDialogButton(container, getString(R.string.senior_add_contact), R.color.senior_primary, 78f, 25f) {
            dialog?.dismiss()
            showAddContactNearbyDialog()
        }
        for (contact in contacts.take(limit)) {
            val id = contact.uri.rawRingId
            val name = contactDisplayNames[id]
                ?: displayNameForContact(account.accountId, contact, null)
            addDialogButton(container, name, R.color.senior_primary, 82f, 26f) {
                dialog?.dismiss()
                showContactManageDialog(account, contact)
            }
        }
        if (contacts.size > limit) {
            addDialogButton(container, getString(R.string.senior_contacts_show_more, contacts.size - limit), R.color.senior_primary, 74f, 23f) {
                dialog?.dismiss()
                showContactPicker(limit + 50)
            }
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 72f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun showContactManageDialog(account: Account, contact: Contact) {
        val name = contactDisplayNames[contact.uri.rawRingId]
            ?: displayNameForContact(account.accountId, contact, null)
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_contact_manage_title, name))
        addDialogButton(container, getString(R.string.senior_rename_contact), R.color.senior_primary, 78f, 25f) {
            dialog?.dismiss()
            showRenameContactDialog(account, contact)
        }
        addDialogButton(container, getString(R.string.senior_remove_contact), R.color.senior_red, 78f, 25f) {
            dialog?.dismiss()
            confirmRemoveContact(account, contact)
        }
        addDialogButton(container, getString(R.string.senior_remove_cancel), R.color.senior_neutral, 70f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun confirmRemoveContact(account: Account, contact: Contact) {
        val name = contactDisplayNames[contact.uri.rawRingId]
            ?: displayNameForContact(account.accountId, contact, null)
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_remove_contact_title))
        addDialogText(container, getString(R.string.senior_remove_contact_message, name))
        addDialogButton(container, getString(R.string.senior_remove_confirm), R.color.senior_red, 82f, 26f) {
            val id = contact.uri.rawRingId
            removingContacts.add(id)
            contactDisplayNames.remove(id)
            saveContactName(account.accountId, id, null)
            clearOutgoingRequest(account.accountId, id)
            mAccountService.removeContact(account.accountId, contact.uri.uri, false)
            renderedKey = null
            refreshUi()
            dialog?.dismiss()
        }
        addDialogButton(container, getString(R.string.senior_remove_cancel), R.color.senior_neutral, 72f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun normalizeContactId(raw: String): String {
        var id = raw.trim().lowercase()
        if (id.startsWith("jami:")) id = id.removePrefix("jami:")
        if (id.contains("@")) id = id.substringBefore("@")
        return id.filter { it.isLetterOrDigit() }
    }

    // ---- My ID / QR / own name ----------------------------------------------------------------

    private fun showMyIdDialog() {
        val account = mAccountService.currentAccount ?: return
        val fullId = account.username?.takeIf { it.isNotBlank() } ?: return
        val shortId = account.registeredName.trim().takeIf { it.isNotEmpty() }
        val displayId = shortId ?: fullId
        val shortPending = shortId == null && (account.registeringUsername ||
            account.accountId in shortIdRequestsInProgress)
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(
            if (shortId != null) R.string.senior_id_dialog_title_short else R.string.senior_id_dialog_title
        ))

        val qrInput = account.uri ?: "jami:$fullId"
        val qr = QRCodeUtils.encodeStringAsQRCodeData(qrInput, Color.BLACK, Color.WHITE)
        if (qr != null) {
            val bitmap = Bitmap.createBitmap(qr.width, qr.height, Bitmap.Config.ARGB_8888)
            bitmap.setPixels(qr.data, 0, qr.width, 0, 0, qr.width, qr.height)
            val qrImage = ImageView(this).apply {
                setImageBitmap(bitmap)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setBackgroundColor(Color.WHITE)
                setPadding(dp(8), dp(8), dp(8), dp(8))
                contentDescription = getString(R.string.senior_qr_show_title)
            }
            container.addView(qrImage, LinearLayout.LayoutParams(dp(180), dp(180)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(8)
            })
        }
        addDialogText(container, getString(R.string.senior_qr_show_hint), 8)
        val ownName = getOwnName()?.takeIf { it.isNotBlank() }
        val nameView = TextView(this).apply {
            text = if (ownName != null)
                getString(R.string.senior_own_name_label, ownName)
            else getString(R.string.senior_own_name_none)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(if (ownName != null) R.color.senior_green else R.color.senior_orange))
            gravity = Gravity.CENTER
        }
        container.addView(nameView, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        if (shortId != null) {
            addDialogText(container, getString(R.string.senior_short_id_label), 10)
            val shortView = TextView(this).apply {
                text = shortId
                textSize = 54f
                typeface = Typeface.MONOSPACE
                setTypeface(Typeface.MONOSPACE, Typeface.BOLD)
                setTextColor(getColor(R.color.senior_primary))
                setTextIsSelectable(true)
                setPadding(dp(8), dp(14), dp(8), dp(14))
                setBackgroundColor(Color.parseColor("#E8EEF7"))
                gravity = Gravity.CENTER
            }
            container.addView(shortView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4) })
            addDialogText(container, getString(R.string.senior_short_id_explanation), 8)
        } else {
            if (shortPending) {
                addDialogText(container, getString(R.string.senior_short_id_pending), 8)
            }
            addDialogText(container, getString(R.string.senior_id_dialog_explanation), 8)
            val idView = TextView(this).apply {
                text = fullId
                textSize = 21f
                typeface = Typeface.MONOSPACE
                setTextColor(getColor(R.color.senior_text))
                setTextIsSelectable(true)
                setPadding(dp(8), dp(12), dp(8), dp(12))
                setBackgroundColor(Color.parseColor("#E8EEF7"))
                gravity = Gravity.CENTER
            }
            container.addView(idView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) })
        }

        addDialogButton(container, getString(R.string.senior_change_name), R.color.senior_primary, 66f, 23f) {
            dialog?.dismiss()
            showChangeOwnNameDialog()
        }
        addDialogButtonRow(
            container,
            getString(R.string.senior_id_dialog_copy), R.color.senior_primary,
            {
                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("OpenCom-Nummer", displayId))
                Toast.makeText(this, R.string.senior_id_copied, Toast.LENGTH_SHORT).show()
            },
            getString(R.string.senior_id_dialog_share), R.color.senior_primary,
            {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, getString(R.string.senior_share_id_text, displayId))
                }
                startActivity(Intent.createChooser(share, getString(R.string.senior_share_chooser)))
            }
        )
        addDialogButton(container, getString(R.string.senior_helper_settings), R.color.senior_primary, 72f, 23f) {
            dialog?.dismiss()
            showHelperSettingsDialog()
        }
        addDialogButton(container, getString(R.string.senior_id_dialog_close), R.color.senior_neutral, 72f, 24f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun showHelperSettingsDialog() {
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_helper_settings_title))
        addDialogText(container, getString(R.string.senior_helper_settings_message), 8)
        addDialogButton(container, getString(R.string.senior_language_change), R.color.senior_primary, 72f, 23f) {
            dialog?.dismiss()
            showLanguageDialog(false)
        }
        addDialogButton(container, getString(R.string.senior_background_settings), R.color.senior_primary, 72f, 23f) {
            dialog?.dismiss()
            showBackgroundReliabilityDialog()
        }
        addDialogButton(container, getString(R.string.senior_device_change), R.color.senior_primary, 72f, 23f) {
            dialog?.dismiss()
            showDeviceChangeDialog()
        }
        addDialogButton(container, getString(R.string.senior_help_back), R.color.senior_neutral, 68f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    // ---- Backup / device change ---------------------------------------------------------------

    private fun showSeniorProgressDialog(message: String): AlertDialog {
        val container = dialogContainer()
        container.addView(android.widget.ProgressBar(this).apply {
            isIndeterminate = true
        }, LinearLayout.LayoutParams(dp(56), dp(56)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(8)
        })
        addDialogText(container, message)
        val dialog = MaterialAlertDialogBuilder(this)
            .setView(container)
            .setCancelable(false)
            .show()
        val width = seniorDialogWidthPx()
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        return dialog
    }

    private fun showSeniorMessageDialog(
        title: String,
        message: String,
        titleColorRes: Int,
        onOk: (() -> Unit)? = null
    ) {
        if (isFinishing || isDestroyed) return
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        container.addView(TextView(this).apply {
            text = title
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(titleColorRes))
            gravity = Gravity.CENTER
        })
        addDialogText(container, message)
        addDialogButton(container, getString(R.string.senior_ok), R.color.senior_primary, 78f, 25f) {
            dialog?.dismiss()
            onOk?.invoke()
        }
        dialog = showSeniorDialog(container)
    }

    private fun showDeviceChangeDialog() {
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_backup_title))
        addDialogText(container, getString(R.string.senior_backup_message))
        container.addView(TextView(this).apply {
            text = getString(R.string.senior_backup_warning)
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_red))
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(12) })
        addDialogButton(container, getString(R.string.senior_backup_export), R.color.senior_primary, 82f, 25f) {
            val account = mAccountService.currentAccount
            if (account == null) return@addDialogButton
            if (account.hasPassword()) {
                dialog?.dismiss()
                showSeniorMessageDialog(
                    getString(R.string.senior_backup_export_error_title),
                    getString(R.string.senior_backup_no_password),
                    R.color.senior_red
                )
                return@addDialogButton
            }
            dialog?.dismiss()
            showBackupPasswordDialog(export = true) { password ->
                try {
                    pendingBackupPassword = password
                    backupCreateLauncher.launch(
                        Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType("application/octet-stream")
                            .putExtra(Intent.EXTRA_TITLE, "OpenCom-Sicherung.jac")
                    )
                } catch (e: Exception) {
                    pendingBackupPassword = null
                    Log.w(TAG, "Cannot open backup save dialog", e)
                    showSeniorMessageDialog(
                        getString(R.string.senior_backup_export_error_title),
                        getString(R.string.senior_backup_export_error_message),
                        R.color.senior_red
                    )
                }
            }
        }
        addDialogButton(container, getString(R.string.senior_backup_import), R.color.senior_primary, 82f, 25f) {
            dialog?.dismiss()
            try {
                backupOpenLauncher.launch(
                    Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE)
                        .setType("*/*")
                )
            } catch (e: Exception) {
                Log.w(TAG, "Cannot open backup file picker", e)
                showSeniorMessageDialog(
                    getString(R.string.senior_backup_import_error_title),
                    getString(R.string.senior_backup_import_error_message),
                    R.color.senior_red
                )
            }
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 68f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun showBackupPasswordDialog(
        export: Boolean,
        importFile: File? = null,
        onConfirm: (String) -> Unit
    ) {
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(
            if (export) R.string.senior_backup_password_export_title else R.string.senior_backup_password_import_title
        ))
        addDialogText(container, getString(
            if (export) R.string.senior_backup_password_export_message else R.string.senior_backup_password_import_message
        ))
        val edit = addDialogEdit(
            container,
            getString(R.string.senior_backup_password_hint),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        )
        var dismissed = false
        addDialogButton(container, getString(
            if (export) R.string.senior_backup_export else R.string.senior_backup_import_button
        ), R.color.senior_green, 82f, 25f) {
            val password = edit.text?.toString().orEmpty()
            if (password.length < 8) {
                edit.error = getString(if (export) R.string.senior_backup_password_too_short else R.string.senior_backup_password_required)
                return@addDialogButton
            }
            dismissed = true
            dialog?.dismiss()
            onConfirm(password)
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 68f, 22f) {
            dismissed = true
            dialog?.dismiss()
            importFile?.delete()
        }
        dialog = showSeniorDialog(container)
        dialog.setOnDismissListener {
            if (!dismissed) importFile?.delete()
        }
    }

    private fun dismissProgressAndShow(progress: AlertDialog, title: String, message: String, colorRes: Int) {
        try {
            progress.dismiss()
        } catch (_: Exception) {
        }
        handler.postDelayed({
            if (!isFinishing && !isDestroyed) showSeniorMessageDialog(title, message, colorRes)
        }, 180L)
    }

    private fun exportAccountBackup(target: android.net.Uri, password: String) {
        val account = mAccountService.currentAccount ?: return
        val progress = showSeniorProgressDialog(getString(R.string.senior_backup_exporting))
        val dir = File(cacheDir, "tmp/backups").apply { mkdirs() }
        val dest = File(dir, "opencom-backup-${System.currentTimeMillis()}.jac")
        if (dest.exists()) dest.delete()
        mDisposable.add(
            mAccountService.exportToFile(
                account.accountId,
                dest.absolutePath,
                AccountService.ACCOUNT_SCHEME_PASSWORD,
                password
            )
                .observeOn(DeviceUtils.uiScheduler)
                .subscribe({
                    mDisposable.add(
                        AndroidFileUtils.moveToUri(contentResolver, dest, target)
                            .observeOn(DeviceUtils.uiScheduler)
                            .subscribe({
                                dismissProgressAndShow(
                                    progress,
                                    getString(R.string.senior_backup_done_title),
                                    getString(R.string.senior_backup_done_message),
                                    R.color.senior_green
                                )
                            }, { e ->
                                Log.e(TAG, "Cannot write backup file", e)
                                dest.delete()
                                dismissProgressAndShow(
                                    progress,
                                    getString(R.string.senior_backup_export_error_title),
                                    getString(R.string.senior_backup_export_error_message),
                                    R.color.senior_red
                                )
                            })
                    )
                }, { e ->
                    Log.e(TAG, "Cannot export account backup", e)
                    dest.delete()
                    dismissProgressAndShow(
                        progress,
                        getString(R.string.senior_backup_export_error_title),
                        getString(R.string.senior_backup_export_error_message),
                        R.color.senior_red
                    )
                })
        )
    }

    private fun confirmImportAccountBackup(file: File, password: String) {
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        var accepted = false
        addDialogTitle(container, getString(R.string.senior_backup_import_confirm_title))
        addDialogText(container, getString(R.string.senior_backup_import_confirm_message))
        addDialogButton(container, getString(R.string.senior_backup_import_button), R.color.senior_green, 82f, 25f) {
            accepted = true
            dialog?.dismiss()
            importAccountBackup(file, password)
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 68f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
        dialog.setOnDismissListener {
            if (!accepted) file.delete()
        }
    }

    private fun importAccountBackup(file: File, password: String) {
        val oldAccountId = mAccountService.currentAccount?.accountId
        val progress = showSeniorProgressDialog(getString(R.string.senior_backup_importing))
        val defaultRingtone = File(filesDir, "ringtones/default.opus")
        mDisposable.add(
            mAccountService.getAccountTemplate(AccountConfig.ACCOUNT_TYPE_JAMI)
                .flatMapObservable { template ->
                    val details = HashMap(template)
                    details[ConfigKey.ACCOUNT_ALIAS.key] = "OpenCom"
                    details[ConfigKey.ACCOUNT_UPNP_ENABLE.key] = AccountConfig.TRUE_STR
                    details[ConfigKey.ACCOUNT_PEER_DISCOVERY.key] = AccountConfig.TRUE_STR
                    details[ConfigKey.ACCOUNT_DISCOVERY.key] = AccountConfig.TRUE_STR
                    details[ConfigKey.ACCOUNT_PUBLISH.key] = AccountConfig.TRUE_STR
                    details[ConfigKey.PROXY_ENABLED.key] =
                        if (NetworkUtils.hasValidatedInternet(this@SeniorHomeActivity)) AccountConfig.TRUE_STR else AccountConfig.FALSE_STR
                    details[ConfigKey.DHT_PUBLIC_IN.key] = AccountConfig.FALSE_STR
                    details[ConfigKey.VIDEO_ENABLED.key] = AccountConfig.FALSE_STR
                    addPushDetailsIfAvailable(details)
                    if (defaultRingtone.exists()) {
                        details[ConfigKey.RINGTONE_PATH.key] = defaultRingtone.absolutePath
                    }
                    details[ConfigKey.ARCHIVE_PATH.key] = file.absolutePath
                    details[ConfigKey.ARCHIVE_PASSWORD.key] = password
                    mAccountService.addAccount(details)
                }
                .filter { it.registrationState != AccountConfig.RegistrationState.INITIALIZING }
                .firstOrError()
                .timeout(60, TimeUnit.SECONDS)
                .observeOn(DeviceUtils.uiScheduler)
                .subscribe({ account ->
                    if (account.registrationState == AccountConfig.RegistrationState.ERROR_GENERIC ||
                        account.username.isNullOrBlank()) {
                        file.delete()
                        try {
                            mAccountService.removeAccount(account.accountId)
                        } catch (e: Exception) {
                            Log.w(TAG, "Cannot remove failed import account", e)
                        }
                        dismissProgressAndShow(
                            progress,
                            getString(R.string.senior_backup_import_error_title),
                            getString(R.string.senior_backup_import_error_message),
                            R.color.senior_red
                        )
                        return@subscribe
                    }
                    mAccountService.currentAccount = account
                    applyPushConfigToAccounts()
                    if (!oldAccountId.isNullOrBlank() && oldAccountId != account.accountId) {
                        try {
                            mAccountService.removeAccount(oldAccountId)
                        } catch (e: Exception) {
                            Log.w(TAG, "Cannot remove old account after import", e)
                        }
                    }
                    contactDisplayNames.clear()
                    removingContacts.clear()
                    contactVisibleLimit = 30
                    pendingVisibleLimit = 20
                    renderedKey = null
                    renderedHistoryKey = null
                    renderedOutgoingKey = null
                    renderedNearbyKey = null
                    renderedMissedKey = null
                    file.delete()
                    refreshUi()
                    dismissProgressAndShow(
                        progress,
                        getString(R.string.senior_backup_imported_title),
                        getString(R.string.senior_backup_imported_message),
                        R.color.senior_green
                    )
                }, { e ->
                    Log.e(TAG, "Cannot import account backup", e)
                    file.delete()
                    dismissProgressAndShow(
                        progress,
                        getString(R.string.senior_backup_import_error_title),
                        getString(R.string.senior_backup_import_error_message),
                        R.color.senior_red
                    )
                })
        )
    }

    private fun showChangeOwnNameDialog(firstRun: Boolean = false) {
        val account = mAccountService.currentAccount
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(if (firstRun) R.string.senior_first_name_title else R.string.senior_change_name_title))
        addDialogText(container, getString(if (firstRun) R.string.senior_first_name_message else R.string.senior_change_name_message))
        val edit = addDialogEdit(
            container,
            getString(R.string.senior_change_name_hint),
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS,
            getOwnName().orEmpty()
        )
        addDialogButton(container, getString(R.string.senior_rename_save), R.color.senior_primary, 78f, 25f) {
            val newName = edit.text?.toString()?.trim().orEmpty()
            saveOwnName(newName.ifBlank { null })
            if (account != null) {
                try {
                    mAccountService.updateProfile(account.accountId, newName.ifBlank { "OpenCom" }, "", "")
                } catch (e: Exception) {
                    Log.w(TAG, "Cannot update own name", e)
                }
            }
            Toast.makeText(this, R.string.senior_name_saved, Toast.LENGTH_SHORT).show()
            dialog?.dismiss()
            refreshUi()
        }
        addDialogButton(container,
            getString(if (firstRun) R.string.senior_first_name_later else R.string.senior_add_dialog_cancel),
            R.color.senior_neutral, 70f, 22f) {
            dialog?.dismiss()
            refreshUi()
        }
        dialog = showSeniorDialog(container)
    }

    companion object {
        private const val TAG = "SeniorHomeActivity"
        private const val PREFS_CONTACT_NAMES = "senior_contact_names"
        private const val PREFS_SETTINGS = "ring_settings"
        private const val PREFS_MISSED_CALL = "senior_missed_call"
        private const val PREFS_OUTGOING = "senior_outgoing_requests"
        private const val KEY_OWN_NAME = "senior_own_name"
        private const val KEY_NAME_PROMPT_DONE = "senior_name_prompt_done"
        private const val KEY_NOTIF_PERMISSION_ASKED = "senior_notif_permission_asked"
        private const val KEY_MIC_PERMISSION_ASKED = "senior_mic_permission_asked"
        private const val KEY_NEARBY_PERMISSION_ASKED = "senior_nearby_permission_asked"
        private const val KEY_BATTERY_OPTIMIZATION_ASKED = "senior_battery_optimization_asked"
        private const val KEY_OEM_BACKGROUND_CONFIRMED = "senior_oem_background_confirmed"
        private const val OUTGOING_RETRY_MS = 20_000L
        private const val CONNECTIVITY_REFRESH_THROTTLE_MS = 10_000L
        private const val GROUP_MAX_PARTICIPANTS = 8
        private const val MAX_BACKUP_FILE_BYTES = 32L * 1024L * 1024L
        private const val OUTGOING_MAX_AUTO_RETRIES = 3
        private const val NAME_REG_SUCCESS = 0
        private const val NAME_REG_INVALID_NAME = 1
        private const val NAME_REG_INVALID_CREDENTIALS = 2
        private const val NAME_REG_ALREADY_TAKEN = 3
    }
}
