package com.asjath.photodrop

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {

    private val navy = Color.rgb(30, 58, 95)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        show()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun show() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(40), dp(24), dp(24))
        }
        box.addView(TextView(this).apply {
            text = "📷 PhotoDrop"; textSize = 30f; setTextColor(navy)
        })
        box.addView(TextView(this).apply {
            text = "Phone photos → your laptop, by date"; textSize = 15f; setPadding(0, 0, 0, dp(24))
        })
        if (Cloud.loggedIn(this)) loggedInView(box) else loginView(box)
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.WHITE); addView(box) })
    }

    private fun button(label: String, primary: Boolean, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 16f
        if (primary) { setBackgroundColor(navy); setTextColor(Color.WHITE) }
        setOnClickListener { onClick() }
    }

    private fun loginView(box: LinearLayout) {
        box.addView(TextView(this).apply { text = "Log in with your ADCC QS username and password"; textSize = 15f })
        val user = EditText(this).apply { hint = "Username"; inputType = InputType.TYPE_CLASS_TEXT }
        val pass = EditText(this).apply {
            hint = "Password"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val msg = TextView(this).apply { setTextColor(Color.RED); textSize = 15f; gravity = Gravity.CENTER_HORIZONTAL }
        box.addView(user); box.addView(pass)
        box.addView(button("Log in", true) {
            msg.setTextColor(Color.DKGRAY); msg.text = "Logging in…"
            val u = user.text.toString(); val p = pass.text.toString()
            Thread {
                val err = Cloud.login(this, u, p)
                runOnUiThread { if (err == null) show() else { msg.setTextColor(Color.RED); msg.text = err } }
            }.start()
        })
        box.addView(msg)
    }

    private fun loggedInView(box: LinearLayout) {
        box.addView(TextView(this).apply {
            text = "✓ Logged in as ${Cloud.username(this@MainActivity)}"
            textSize = 17f; setTextColor(Color.rgb(22, 128, 61))
        })
        box.addView(TextView(this).apply {
            textSize = 16f; setTextColor(Color.BLACK)
            text = "\nHow to send photos:\n\n" +
                "1.  Open Gallery and select photos\n" +
                "2.  Tap Share → PhotoDrop\n" +
                "3.  Pick the date → Send\n\n" +
                "On your laptop open:\n${Cloud.WEBSITE}\n" +
                "Photos are there, date by date. Select them and Copy, Copy to folder or Download.\n"
        })
        box.addView(button("Open laptop website", true) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Cloud.WEBSITE)))
        })
        box.addView(button("Log out", false) { Cloud.logout(this); show() })
    }
}
