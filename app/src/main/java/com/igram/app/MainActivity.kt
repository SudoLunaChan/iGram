package com.igram.app

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.WindowInsets
import android.widget.FrameLayout
import com.igram.app.chat.ChatViewController

/**
 * Thin host for the chat screen: the UIKit-like framework (framework package)
 * renders everything; this activity only attaches the controller's view and
 * forwards window insets (status/navigation bars) as layout margins.
 */
class MainActivity : Activity() {

    private lateinit var controller: ChatViewController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = ChatViewController(this)
        controller.loadView()
        controller.viewDidLoad()
        setContentView(controller.view)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.decorView.setOnApplyWindowInsetsListener { view, insets ->
                val sys = insets.getInsets(WindowInsets.Type.systemBars())
                val lp = controller.view.layoutParams as? FrameLayout.LayoutParams
                if (lp != null) {
                    lp.topMargin = sys.top
                    lp.bottomMargin = sys.bottom
                    controller.view.layoutParams = lp
                }
                view.requestLayout()
                insets
            }
            window.decorView.requestApplyInsets()
        }
    }
}
