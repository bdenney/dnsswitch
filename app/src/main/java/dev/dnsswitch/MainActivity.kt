package dev.dnsswitch

import android.app.Activity
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Status screen: shows the current DNS, a toggle, and handles the one-time VPN prompt. */
class MainActivity : Activity() {

    companion object {
        const val EXTRA_START = "start"
        private const val REQUEST_VPN = 1
        private const val PRIVACY_URL = "https://bdenney.github.io/dnsswitch-privacy-policy/"
    }

    private lateinit var status: TextView
    private lateinit var toggle: Button
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = dp(24)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pad, pad * 2, pad, pad)
        }

        root.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
        })

        status = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            gravity = Gravity.CENTER
            setPadding(0, pad, 0, pad)
        }
        root.addView(status)

        toggle = Button(this).apply {
            setOnClickListener {
                if (DnsVpnService.isRunning) {
                    DnsVpnService.stop(this@MainActivity)
                    renderSoon()
                } else {
                    startWithConsent()
                }
            }
        }
        root.addView(toggle)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            root.addView(Button(this).apply {
                text = getString(R.string.add_tile)
                setOnClickListener { requestAddTile() }
            })
        }

        root.addView(TextView(this).apply {
            text = getString(R.string.about)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(0, pad, 0, 0)
        })

        root.addView(Button(this, null, android.R.attr.borderlessButtonStyle).apply {
            text = getString(R.string.privacy_policy)
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL)))
            }
        })

        // Android 15 draws apps edge-to-edge; keep content clear of the status/nav bars.
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(root)
        })

        if (savedInstanceState == null) handleStartExtra(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleStartExtra(intent)
    }

    private fun handleStartExtra(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_START, false) == true) {
            intent.removeExtra(EXTRA_START)
            startWithConsent()
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun startWithConsent() {
        val consent = VpnService.prepare(this)
        if (consent != null) {
            startActivityForResult(consent, REQUEST_VPN)
        } else {
            onActivityResult(REQUEST_VPN, RESULT_OK, null)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_VPN && resultCode == RESULT_OK) {
            DnsVpnService.start(this)
            renderSoon()
        }
    }

    private fun render() {
        val on = DnsVpnService.isRunning
        status.text = getString(if (on) R.string.status_cloudflare else R.string.status_default)
        toggle.text = getString(if (on) R.string.switch_to_default else R.string.switch_to_cloudflare)
    }

    /** The service starts/stops asynchronously; re-render shortly after. */
    private fun renderSoon() {
        handler.postDelayed({ render() }, 300)
    }

    private fun requestAddTile() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        getSystemService(StatusBarManager::class.java).requestAddTileService(
            ComponentName(this, DnsTileService::class.java),
            getString(R.string.tile_label),
            Icon.createWithResource(this, R.drawable.ic_dns),
            mainExecutor,
        ) { }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
