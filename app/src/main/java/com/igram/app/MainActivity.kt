package com.igram.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.igram.app.chat.ChatExport
import com.igram.app.chat.ChatViewController

/**
 * Thin host for the chat screen: the UIKit-like framework renders everything; this
 * activity only attaches the controller's view, supplies the window insets, and imports
 * the chat export the screen is drawn from.
 */
class MainActivity : Activity() {

    private companion object {
        const val REQ_PICK_EXPORT = ChatExport.PICK_REQUEST
        const val BUNDLED_CHAT = "chats/chat.json"
    }

    private var controller: ChatViewController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // iOS does not resize the screen for the keyboard: the input panel and the list
        // move up by the IME's height. Keep the window at full size (adjustNothing) and
        // let ChatViewController place everything from the insets — with adjustResize the
        // list is resized first and then moved, which is the jump (and the blank field)
        // this screen used to show.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED
        )

        val cached = ChatExport.cachedFile(this).exists()
        if (savedInstanceState == null && !cached && !hasBundledChat()) {
            launchPicker()
        } else {
            install()
        }
    }

    private fun hasBundledChat(): Boolean =
        runCatching { assets.open(BUNDLED_CHAT).close() }.isSuccess

    /** One-time import: the export never becomes a build input. */
    private fun launchPicker() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(ChatExport.pickerIntent(), REQ_PICK_EXPORT)
        } catch (t: Throwable) {
            install()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK_EXPORT) return
        val uri: Uri? = data?.data
        if (resultCode == RESULT_OK && uri != null) {
            val imported = ChatExport.importFrom(this, uri)
            if (imported == null) {
                Toast.makeText(this, "Could not read that export", Toast.LENGTH_LONG).show()
                install()
            } else {
                Toast.makeText(this, "\"${imported.title}\": ${imported.messages.size} messages", Toast.LENGTH_SHORT).show()
                // The screen is built from the export at construction, so the cheapest
                // correct reload is a fresh activity rather than a half-updated tree.
                if (controller != null) recreate() else install()
            }
            return
        }
        install()
    }

    private fun install() {
        if (controller != null) return
        val chat = ChatViewController(this)
        chat.loadView()
        chat.viewDidLoad()
        setContentView(chat.view)
        controller = chat

        ViewCompat.setOnApplyWindowInsetsListener(window.decorView) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())

            val lp = chat.view.layoutParams as? FrameLayout.LayoutParams
            if (lp != null && lp.topMargin != bars.top) {
                lp.topMargin = bars.top
                chat.view.layoutParams = lp
            }

            chat.setBottomInsets(bars.bottom, ime.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(window.decorView)
    }
}
