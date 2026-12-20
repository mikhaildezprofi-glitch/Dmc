package world.dmc.worker

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val padding = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        val title = TextView(this).apply {
            text = "Distributed Mobile Compute"
            textSize = 24f
        }
        status = TextView(this).apply {
            text = "Worker prototype · not enrolled"
            textSize = 16f
            setPadding(0, padding / 2, 0, padding)
        }
        val keyButton = Button(this).apply {
            text = "Create device identity"
            setOnClickListener { createDeviceIdentity() }
        }
        val note = TextView(this).apply {
            text = "This prototype does not execute remote jobs or connect to a server yet. Device participation remains off."
            textSize = 14f
            setPadding(0, padding, 0, 0)
        }
        root.addView(title)
        root.addView(status)
        root.addView(keyButton)
        root.addView(note)
        setContentView(root)
    }

    private fun createDeviceIdentity() {
        try {
            val publicKey = DeviceKeyManager.createOrLoadPublicKey(this)
            status.text = "Local device key ready\nPublic key: ${publicKey.take(48)}…"
        } catch (error: Exception) {
            status.text = "Key creation failed: ${error.javaClass.simpleName}"
        }
    }
}
