package com.asjath.photodrop

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.util.Calendar
import java.util.Locale

/** Opened from the gallery Share menu: ask the date, then send everything. */
class ShareActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var bar: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setFinishOnTouchOutside(false)

        val uris = sharedUris()
        if (uris.isEmpty()) { toast("No photos received"); finish(); return }
        if (!Cloud.loggedIn(this)) {
            toast("Log in to PhotoDrop first, then share again")
            startActivity(Intent(this, MainActivity::class.java)); finish(); return
        }

        val pad = (24 * resources.displayMetrics.density).toInt()
        status = TextView(this).apply { textSize = 17f; text = "Choose the date…" }
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = uris.size }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            addView(status); addView(bar)
        })

        val c = Calendar.getInstance()
        val picker = DatePickerDialog(this, { _, y, m, d ->
            send(uris, String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d))
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH))
        picker.setTitle("Send ${uris.size} to which date?")
        picker.setOnCancelListener { finish() }
        picker.show()
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    private fun send(uris: List<Uri>, date: String) {
        Thread {
            var ok = 0
            uris.forEachIndexed { i, uri ->
                runOnUiThread { status.text = "Sending ${i + 1} of ${uris.size}  →  $date"; bar.progress = i }
                if (Cloud.upload(this, uri, date)) ok++
            }
            runOnUiThread {
                bar.progress = uris.size
                toast(if (ok == uris.size) "✓ $ok sent to $date" else "Sent $ok of ${uris.size}. Check internet and try again.")
                finish()
            }
        }.start()
    }

    @Suppress("DEPRECATION")
    private fun sharedUris(): List<Uri> {
        val list = mutableListOf<Uri>()
        when (intent?.action) {
            Intent.ACTION_SEND -> intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { list.add(it) }
            Intent.ACTION_SEND_MULTIPLE ->
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.let { list.addAll(it) }
        }
        if (list.isEmpty()) intent?.clipData?.let { cd -> for (i in 0 until cd.itemCount) cd.getItemAt(i).uri?.let { list.add(it) } }
        return list
    }
}
