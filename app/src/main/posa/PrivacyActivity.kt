package ai.unplugged.posa

import android.os.Bundle
import android.widget.Button

class PrivacyActivity : PosaActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.privacy)
        applyInsets(findViewById(R.id.page))
        findViewById<Button>(R.id.close_privacy).setOnClickListener { finish() }
    }
}
