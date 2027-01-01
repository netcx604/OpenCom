/*
 * Copyright (C) 2004-2026 Savoir-faire Linux Inc.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 */
package cx.ring.senior

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import cx.ring.BuildConfig
import cx.ring.R
import cx.ring.databinding.ActivitySeniorHelpBinding
import dagger.hilt.android.AndroidEntryPoint
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.schedulers.Schedulers
import net.jami.model.Account
import net.jami.model.Contact
import net.jami.services.AccountService
import net.jami.services.ConversationFacade
import net.jami.services.HelpRequest
import javax.inject.Inject

@AndroidEntryPoint
class SeniorHelpActivity : AppCompatActivity() {
    @Inject lateinit var mAccountService: AccountService
    @Inject lateinit var mConversationFacade: ConversationFacade

    private var binding: ActivitySeniorHelpBinding? = null
    private var helperNameView: TextView? = null
    private var helperButton: MaterialButton? = null
    private var sendingHelp = false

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
        binding = ActivitySeniorHelpBinding.inflate(layoutInflater)
        setContentView(binding!!.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding!!.seniorHelpRoot) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.updatePadding(left = bars.left, top = bars.top, right = bars.right, bottom = bars.bottom)
            insets
        }
        binding!!.seniorHelpBack.setOnClickListener { finish() }
        binding!!.seniorHelpRequest.setOnClickListener { onHelpRequestClicked() }
        buildHelpContent()
        refreshHelperCard()
    }

    override fun onResume() {
        super.onResume()
        refreshHelperCard()
    }

    private fun buildHelpContent() {
        val content = binding?.seniorHelpContent ?: return
        content.removeAllViews()
        // Keep the helper contact at the top so it is easy to find and configure.
        addHelperCard(content)
        addHelpSection(content, R.string.senior_help_call_title, R.string.senior_help_call_text)
        addHelpSection(content, R.string.senior_help_incoming_title, R.string.senior_help_incoming_text)
        addHelpSection(content, R.string.senior_help_active_title, R.string.senior_help_active_text)
        addHelpSection(content, R.string.senior_help_add_title, R.string.senior_help_add_text)
        addHelpSection(content, R.string.senior_help_contact_request_title, R.string.senior_help_contact_request_text)
        addHelpSection(content, R.string.senior_help_id_title, R.string.senior_help_id_text)
        addHelpSection(content, R.string.senior_help_history_title, R.string.senior_help_history_text)
        addHelpSection(content, R.string.senior_help_contacts_title, R.string.senior_help_contacts_text)
        addHelpSection(content, R.string.senior_help_setup_title, R.string.senior_help_setup_text)
        addHelpSection(content, R.string.senior_help_emergency_title, R.string.senior_help_emergency_text)
    }

    private fun addHelpSection(content: LinearLayout, titleRes: Int, bodyRes: Int) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(R.color.senior_surface, 18)
            setPadding(dp(18), dp(14), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        card.addView(TextView(this).apply {
            text = getString(titleRes)
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_primary))
        })
        card.addView(TextView(this).apply {
            text = getString(bodyRes)
            textSize = 21f
            setTextColor(getColor(R.color.senior_text))
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(0, dp(6), 0, 0)
        })
        content.addView(card)
    }

    private fun addHelperCard(content: LinearLayout) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBackground(R.color.senior_surface, 18)
            setPadding(dp(18), dp(14), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
        }
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_help_helper_title)
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(R.color.senior_primary))
        })
        val status = TextView(this).apply {
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(8), 0, 0)
        }
        helperNameView = status
        card.addView(status)
        card.addView(TextView(this).apply {
            text = getString(R.string.senior_help_helper_description)
            textSize = 21f
            setTextColor(getColor(R.color.senior_text))
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(0, dp(6), 0, 0)
        })
        val button = MaterialButton(this).apply {
            isAllCaps = false
            textSize = 21f
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(getColor(R.color.senior_primary))
            cornerRadius = dp(18)
            minimumHeight = dp(58)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(7), dp(12), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
            setOnClickListener { showHelperPicker() }
        }
        helperButton = button
        card.addView(button)
        content.addView(card)
    }

    private fun refreshHelperCard() {
        val account = mAccountService.currentAccount
        val contact = account?.let { helperContact(it) }
        val nameView = helperNameView ?: return
        val button = helperButton ?: return
        if (account != null && contact != null) {
            nameView.text = getString(R.string.senior_help_helper_current, helperDisplayName(account, contact))
            nameView.setTextColor(getColor(R.color.senior_green))
            button.text = getString(R.string.senior_help_helper_change)
        } else {
            nameView.text = getString(R.string.senior_help_helper_none)
            nameView.setTextColor(getColor(R.color.senior_orange))
            button.text = getString(R.string.senior_help_helper_choose)
        }
    }

    private fun helperContact(account: Account): Contact? {
        val id = SeniorSecureStore.getString(this, PREFS_SETTINGS, KEY_HELP_CONTACT_ID) ?: return null
        val contact = account.contacts[id] ?: return null
        if (contact.isUser || contact.isBlocked || contact.status != Contact.Status.CONFIRMED) return null
        return contact
    }

    private fun helperDisplayName(account: Account, contact: Contact): String {
        val id = contact.uri.rawRingId
        val saved = SeniorSecureStore.getString(this, PREFS_CONTACT_NAMES, "${account.accountId}:$id")
        if (!saved.isNullOrBlank()) return saved
        val profileName = try {
            contact.profile.blockingFirst().displayName
        } catch (e: Exception) {
            null
        }
        val cleaned = profileName?.replace(Regex("[\\p{Cntrl}]"), " ")?.trim().orEmpty().take(60)
        if (cleaned.isNotEmpty()) return cleaned
        return getString(R.string.senior_contact_fallback, id.takeLast(4).uppercase())
    }

    private fun showHelperPicker() {
        val account = mAccountService.currentAccount
        val contacts = account?.contacts?.values
            ?.filter { !it.isUser && !it.isBlocked && it.status == Contact.Status.CONFIRMED }
            ?.sortedWith(compareBy<Contact> { helperDisplayName(account, it).lowercase() }
                .thenBy { it.uri.rawRingId })
            .orEmpty()
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_help_helper_pick_title))
        if (contacts.isEmpty()) {
            addDialogText(container, getString(R.string.senior_help_helper_no_contacts))
            addDialogButton(container, getString(R.string.senior_ok), R.color.senior_primary, 78f, 25f) {
                dialog?.dismiss()
            }
        } else {
            addDialogText(container, getString(R.string.senior_help_helper_pick_message))
            for (contact in contacts.take(50)) {
                val name = helperDisplayName(account!!, contact)
                addDialogButton(container, name, R.color.senior_primary, 76f, 25f) {
                    SeniorSecureStore.putString(this, PREFS_SETTINGS, KEY_HELP_CONTACT_ID, contact.uri.rawRingId)
                    Toast.makeText(this, R.string.senior_help_helper_saved, Toast.LENGTH_SHORT).show()
                    dialog?.dismiss()
                    refreshHelperCard()
                }
            }
            addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 68f, 22f) {
                dialog?.dismiss()
            }
        }
        dialog = showSeniorDialog(container)
    }

    private fun onHelpRequestClicked() {
        if (sendingHelp) return
        val account = mAccountService.currentAccount
        if (account == null) {
            showMessageDialog(
                getString(R.string.senior_help_no_helper_title),
                getString(R.string.senior_help_no_helper_message),
                R.color.senior_orange
            )
            return
        }
        val contact = helperContact(account)
        if (contact == null) {
            showNoHelperDialog()
            return
        }
        val name = helperDisplayName(account, contact)
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_help_confirm_title))
        addDialogText(container, getString(R.string.senior_help_confirm_message, name))
        addDialogButton(container, getString(R.string.senior_help_confirm_send), R.color.senior_orange, 84f, 26f) {
            dialog?.dismiss()
            sendHelpRequest(account, contact, name)
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 72f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun showNoHelperDialog() {
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_help_no_helper_title))
        addDialogText(container, getString(R.string.senior_help_no_helper_message))
        addDialogButton(container, getString(R.string.senior_help_helper_choose), R.color.senior_primary, 80f, 25f) {
            dialog?.dismiss()
            showHelperPicker()
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 70f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun sendHelpRequest(account: Account, contact: Contact, name: String) {
        if (sendingHelp) return
        sendingHelp = true
        val ownName = SeniorSecureStore.getString(this, PREFS_SETTINGS, KEY_OWN_NAME)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: getString(R.string.senior_help_default_name)
        val body = HelpRequest.encode(ownName)
        val conversationUri = try {
            contact.conversationUri.blockingFirst()
        } catch (e: Exception) {
            contact.uri
        }
        val conversation = account.getByUri(conversationUri)
        val send = if (conversation != null) {
            mConversationFacade.sendTextMessage(conversation, conversationUri, body)
        } else {
            mConversationFacade.startConversation(account.accountId, conversationUri)
                .flatMapCompletable { conv -> mConversationFacade.sendTextMessage(conv, conversationUri, body) }
                .subscribeOn(Schedulers.io())
        }
        send.observeOn(AndroidSchedulers.mainThread()).subscribe({
            sendingHelp = false
            showMessageDialog(
                getString(R.string.senior_help_sent_title),
                getString(R.string.senior_help_sent_message, name),
                R.color.senior_green
            )
            refreshHelperCard()
        }, { e ->
            sendingHelp = false
            Log.w(TAG, "Cannot send help request", e)
            showSendErrorDialog(account, contact, name)
        })
    }

    private fun showSendErrorDialog(account: Account, contact: Contact, name: String) {
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, getString(R.string.senior_help_send_error_title))
        addDialogText(container, getString(R.string.senior_help_send_error_message, name))
        addDialogButton(container, getString(R.string.senior_retry), R.color.senior_orange, 80f, 25f) {
            dialog?.dismiss()
            sendHelpRequest(account, contact, name)
        }
        addDialogButton(container, getString(R.string.senior_add_dialog_cancel), R.color.senior_neutral, 70f, 22f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun showMessageDialog(title: String, message: String, colorRes: Int) {
        if (isFinishing || isDestroyed) return
        val container = dialogContainer()
        var dialog: AlertDialog? = null
        addDialogTitle(container, title, colorRes)
        addDialogText(container, message)
        addDialogButton(container, getString(R.string.senior_ok), R.color.senior_primary, 78f, 25f) {
            dialog?.dismiss()
        }
        dialog = showSeniorDialog(container)
    }

    private fun dialogContainer(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(16), dp(20), dp(16))
        background = roundedBackground(R.color.senior_surface, 24)
    }

    private fun addDialogTitle(container: LinearLayout, text: String, colorRes: Int = R.color.senior_text) {
        container.addView(TextView(this).apply {
            this.text = text
            textSize = 28f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(getColor(colorRes))
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(4))
        })
    }

    private fun addDialogText(container: LinearLayout, text: String, topMarginDp: Int = 10) {
        container.addView(TextView(this).apply {
            this.text = text
            textSize = 22f
            setTextColor(getColor(R.color.senior_text))
            setLineSpacing(dp(3).toFloat(), 1f)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(topMarginDp) })
    }

    private fun addDialogButton(
        container: LinearLayout,
        label: String,
        colorRes: Int,
        heightDp: Float = 76f,
        textSizeSp: Float = 24f,
        onClick: () -> Unit
    ) {
        val effectiveHeight = (heightDp * 0.85f).coerceAtLeast(52f)
        val effectiveTextSize = (textSizeSp * 0.9f).coerceAtLeast(19f)
        val button = MaterialButton(this).apply {
            text = label
            isAllCaps = false
            textSize = effectiveTextSize
            setTextColor(Color.WHITE)
            backgroundTintList = ColorStateList.valueOf(getColor(colorRes))
            cornerRadius = dp(18)
            minimumHeight = dp(effectiveHeight.toInt())
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(7), dp(14), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            setOnClickListener { onClick() }
        }
        container.addView(button)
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
        val maxWidth = (metrics.widthPixels * 0.94f).toInt().coerceAtMost(dp(560))
        val maxHeight = (metrics.heightPixels * 0.82f).toInt()
        scroll.measure(
            View.MeasureSpec.makeMeasureSpec(maxWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST)
        )
        val measuredHeight = scroll.measuredHeight
        dialog.window?.apply {
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(
                maxWidth,
                if (measuredHeight > 0) measuredHeight.coerceAtMost(maxHeight)
                else ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        return dialog
    }

    private fun roundedBackground(colorRes: Int, radiusDp: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(radiusDp).toFloat()
        setColor(ContextCompat.getColor(this@SeniorHelpActivity, colorRes))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "SeniorHelpActivity"
        private const val PREFS_SETTINGS = "ring_settings"
        private const val PREFS_CONTACT_NAMES = "senior_contact_names"
        private const val KEY_OWN_NAME = "senior_own_name"
        private const val KEY_HELP_CONTACT_ID = "senior_help_contact_id"
    }
}
