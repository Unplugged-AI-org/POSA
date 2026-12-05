package ai.unplugged.posa

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets

abstract class PosaActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            @Suppress("DEPRECATION")
            window.setDecorFitsSystemWindows(false)
        }
    }

    protected fun applyInsets(page: View) {
        page.setOnApplyWindowInsetsListener { view, insets ->
            val edges = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
            )
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            insets
        }
        page.requestApplyInsets()
    }
}
