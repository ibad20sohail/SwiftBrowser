package com.swiftbrowser.customtabs

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.browser.customtabs.CustomTabsService
import androidx.browser.customtabs.CustomTabsSessionToken
import com.swiftbrowser.SwiftApp
import com.swiftbrowser.adblock.AdBlock
import com.swiftbrowser.core.L
import java.util.Collections

/**
 * 3.2.1: tells other apps that Swift can open their links in a small window over them (a "custom
 * tab", as Chrome and Firefox have): apps look for this service before they ask for one, and open
 * the whole browser when it is missing. The window itself is CustomTabActivity; LinkActivity sends
 * the links there.
 *
 * Swift promises the window and nothing more: it loads no page ahead of time, passes no messages
 * between an app and its page, and isn't a Trusted Web Activity (an app shown as a website without
 * the browser's bar). An app that says a link is coming only gets Swift ready for it.
 */
class SwiftCustomTabsService : CustomTabsService() {
    /** The apps connected now (their sessions): Android says when one has gone ([cleanUpSession]). */
    private val sessions = Collections.synchronizedSet(HashSet<CustomTabsSessionToken>())

    override fun warmup(flags: Long): Boolean {
        getReady()
        return true
    }

    override fun newSession(sessionToken: CustomTabsSessionToken): Boolean {
        if (sessions.add(sessionToken)) L.d("Custom tabs: an app connected (${sessions.size} now)")
        return true
    }

    override fun cleanUpSession(sessionToken: CustomTabsSessionToken): Boolean {
        if (sessions.remove(sessionToken)) L.d("Custom tabs: an app left (${sessions.size} now)")
        return super.cleanUpSession(sessionToken)
    }

    /** A link the app expects to open soon. Swift fetches nothing before it is really opened. */
    override fun mayLaunchUrl(
        sessionToken: CustomTabsSessionToken, url: Uri?, extras: Bundle?, otherLikelyBundles: MutableList<Bundle>?,
    ): Boolean {
        getReady()
        return true
    }

    override fun extraCommand(commandName: String, args: Bundle?): Bundle? = null

    override fun updateVisuals(sessionToken: CustomTabsSessionToken, bundle: Bundle?): Boolean = false

    override fun requestPostMessageChannel(sessionToken: CustomTabsSessionToken, postMessageOrigin: Uri): Boolean = false

    override fun postMessage(sessionToken: CustomTabsSessionToken, message: String, extras: Bundle?): Int = RESULT_FAILURE_DISALLOWED

    override fun validateRelationship(sessionToken: CustomTabsSessionToken, relation: Int, origin: Uri, extras: Bundle?): Boolean = false

    override fun receiveFile(sessionToken: CustomTabsSessionToken, uri: Uri, purpose: Int, extras: Bundle?): Boolean = false

    /**
     * The engine starts with Swift itself (SwiftApp), which Android has just started for this service
     * if it wasn't running. The ad blocker only starts with the first page view, so it is woken here:
     * the app's page then loads filtered, without waiting for it. Apps call from threads of their
     * own; the engine is only spoken to on the main one.
     */
    private fun getReady() {
        if (SwiftApp.instance == null) return
        main.post {
            try {
                AdBlock.wakeUp()
            } catch (e: Exception) {
                L.w("Custom tabs: couldn't wake the ad blocker", e)
            }
        }
    }

    private companion object {
        val main = Handler(Looper.getMainLooper())
    }
}
