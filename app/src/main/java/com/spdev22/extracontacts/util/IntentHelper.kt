package com.spdev22.extracontacts.util

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/** Small helpers that fire the standard phone / WhatsApp / SMS intents. */
object IntentHelper {

    private fun Context.safeStart(intent: Intent) {
        runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    /** True when the app may place a call directly (CALL_PHONE granted). */
    fun hasCallPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

    /**
     * Places a call with a SINGLE ACTION_CALL intent. Returns false when
     * CALL_PHONE is not granted — the caller must request it at runtime and
     * retry, or fall back to [dial]. (The old code fired ACTION_CALL twice
     * and never checked the permission at all.)
     */
    fun call(context: Context, number: String): Boolean {
        if (!hasCallPermission(context)) return false
        val uri = Uri.parse("tel:" + Uri.encode(number))
        return runCatching {
            context.safeStart(Intent(Intent.ACTION_CALL, uri))
            true
        }.getOrElse {
            // ACTION_CALL can throw on some devices; the dialer needs no
            // permission and is the safe fallback.
            context.safeStart(Intent(Intent.ACTION_DIAL, uri))
            false
        }
    }

    fun dial(context: Context, number: String) {
        context.safeStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number))))
    }

    fun whatsapp(context: Context, number: String) {
        val digits = number.filter { it.isDigit() }
        context.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits")))
    }

    fun sms(context: Context, number: String) {
        context.safeStart(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))))
    }

    fun share(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            context.startActivity(
                Intent.createChooser(intent, "Share contact").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    private fun contactUri(contactId: Long, lookupKey: String?): Uri =
        if (lookupKey != null) ContactsContract.Contacts.getLookupUri(contactId, lookupKey)
        else ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contactId)

    fun openInContacts(context: Context, contactId: Long, lookupKey: String?) {
        context.safeStart(Intent(Intent.ACTION_VIEW, contactUri(contactId, lookupKey)))
    }

    fun editInContacts(context: Context, contactId: Long, lookupKey: String?) {
        val intent = Intent(Intent.ACTION_EDIT, contactUri(contactId, lookupKey))
            .setType("vnd.android.cursor.item/contact")
            .putExtra("finishActivityOnSaveCompleted", true)
        context.safeStart(intent)
    }

    fun openInsertContact(context: Context) {
        val intent = Intent(Intent.ACTION_INSERT).setType(ContactsContract.Contacts.CONTENT_TYPE)
        context.safeStart(intent)
    }
}
