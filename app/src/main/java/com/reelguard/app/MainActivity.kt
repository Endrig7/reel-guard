package com.reelguard.app

import android.Manifest
import android.app.Dialog
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import androidx.appcompat.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.provider.Settings
import android.text.TextUtils
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.switchmaterial.SwitchMaterial
import com.reelguard.app.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private var chartDays = 14

    // Words used to build the random confirmation phrase. Kept deliberately
    // plain so it can't become a muscle-memory phrase you stop reading.
    private val phraseWords = listOf(
        "anchor", "window", "gravel", "copper", "harbor", "cinder", "maple",
        "thistle", "lantern", "quarry", "velvet", "ember", "granite", "willow"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val prefs = Prefs.get(this)

        binding.switchMaster.isChecked = prefs.getBoolean(Prefs.KEY_MASTER_ENABLED, true)
        binding.switchInstagram.isChecked = prefs.getBoolean(Prefs.KEY_INSTAGRAM_ENABLED, true)
        binding.switchYoutube.isChecked = prefs.getBoolean(Prefs.KEY_YOUTUBE_ENABLED, true)
        binding.editInstagramLabel.setText(prefs.getString(Prefs.KEY_INSTAGRAM_LABEL, "Reels"))
        binding.editYoutubeLabel.setText(prefs.getString(Prefs.KEY_YOUTUBE_LABEL, "Shorts"))
        binding.switchExplore.isChecked = prefs.getBoolean(Prefs.KEY_ALLOW_EXPLORE, true)
        binding.switchExplore.setOnCheckedChangeListener { _, c ->
            prefs.edit().putBoolean(Prefs.KEY_ALLOW_EXPLORE, c).apply()
        }
        binding.chartRange.setOnClickListener {
            chartDays = when (chartDays) { 7 -> 14; 14 -> 30; else -> 7 }
            binding.chartRange.text = "$chartDays DAYS"
            refreshChart(true)
        }
        binding.switchDumpMode.isChecked = prefs.getBoolean(Prefs.KEY_DUMP_MODE, false)

        setupGuardedSwitch(binding.switchMaster, Prefs.KEY_MASTER_ENABLED)
        setupGuardedSwitch(binding.switchInstagram, Prefs.KEY_INSTAGRAM_ENABLED)
        setupGuardedSwitch(binding.switchYoutube, Prefs.KEY_YOUTUBE_ENABLED)
        binding.editInstagramLabel.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                prefs.edit().putString(
                    Prefs.KEY_INSTAGRAM_LABEL,
                    binding.editInstagramLabel.text.toString()
                ).apply()
            }
        }
        binding.editYoutubeLabel.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) {
                prefs.edit().putString(
                    Prefs.KEY_YOUTUBE_LABEL,
                    binding.editYoutubeLabel.text.toString()
                ).apply()
            }
        }
        binding.switchDumpMode.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean(Prefs.KEY_DUMP_MODE, checked).apply()
        }

        binding.btnOpenAccessibilitySettings.setOnClickListener { openAccessibilitySettings() }

        binding.btnViewDump.setOnClickListener {
            val dump = prefs.getString(Prefs.KEY_LAST_DUMP, "")
            if (TextUtils.isEmpty(dump)) {
                binding.dumpPreview.text =
                    "No dump captured yet. Turn on \"Dump screen tree\", open Instagram or YouTube, then come back."
            } else {
                binding.dumpPreview.text = dump
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, dump)
                }
                startActivity(Intent.createChooser(shareIntent, "Share screen dump"))
            }
        }

        setupUpdater(prefs)

        binding.btnPreview.setOnClickListener { showPreview() }
        binding.btnBattery.setOnClickListener {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e: ActivityNotFoundException) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
        binding.btnAdvanced.setOnClickListener {
            val open = binding.advancedBody.visibility == View.VISIBLE
            binding.advancedBody.visibility = if (open) View.GONE else View.VISIBLE
            binding.btnAdvanced.text = if (open) "ADVANCED  \u25BE" else "ADVANCED  \u25B4"
        }

        Watchdog.schedule(this)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !prefs.getBoolean(Prefs.KEY_NOTIF_ASKED, false)
        ) {
            prefs.edit().putBoolean(Prefs.KEY_NOTIF_ASKED, true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        animateIn()
        updateStatusText()
    }

    private fun setupUpdater(prefs: android.content.SharedPreferences) {
        binding.versionText.text = "Installed version: ${Updater.currentVersion(this)}"
        binding.btnCheckUpdate.setOnClickListener {
            val token: String? = null
            binding.btnCheckUpdate.isEnabled = false
            binding.updateStatus.text = "Checking..."
            Thread {
                try {
                    val latest = Updater.fetchLatest(token)
                    val current = Updater.currentVersion(this)
                    runOnUiThread {
                        when {
                            latest == null -> finishCheck("No release found.")
                            !Updater.isNewer(latest.version, current) ->
                                finishCheck("You're up to date (v$current).")
                            else -> {
                                finishCheck("Update available: v${latest.version}")
                                confirmUpdate(latest, token)
                            }
                        }
                    }
                } catch (e: Exception) {
                    runOnUiThread { finishCheck("Check failed: ${e.message}") }
                }
            }.start()
        }
    }

    private fun finishCheck(message: String) {
        binding.updateStatus.text = message
        binding.btnCheckUpdate.isEnabled = true
    }

    private fun confirmUpdate(release: Updater.Release, token: String?) {
        AlertDialog.Builder(this)
            .setTitle("Update to v${release.version}?")
            .setMessage(release.notes.ifBlank { "A new version is available." })
            .setPositiveButton("Download & install") { _, _ ->
                binding.btnCheckUpdate.isEnabled = false
                Thread {
                    try {
                        val apk = Updater.download(this, release, token) { pct ->
                            runOnUiThread { binding.updateStatus.text = "Downloading... $pct%" }
                        }
                        runOnUiThread {
                            val started = Updater.install(this, apk)
                            finishCheck(
                                if (started) "Downloaded. Confirm the install prompt."
                                else "Allow installs from ReelGuard, then tap Check again."
                            )
                        }
                    } catch (e: Exception) {
                        runOnUiThread { finishCheck("Download failed: ${e.message}") }
                    }
                }.start()
            }
            .setNegativeButton("Later", null)
            .show()
    }

    override fun onResume() {
        super.onResume()
        updateStatusText()
    }

    /**
     * Turning this switch ON is instant and free, same as before. Turning it
     * OFF reverts the switch immediately and opens a friction dialog; the
     * switch only actually turns off if that dialog is completed.
     */
    private fun setupGuardedSwitch(switch: SwitchMaterial, prefsKey: String) {
        val prefs = Prefs.get(this)
        switch.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                prefs.edit().putBoolean(prefsKey, true).apply()
            } else {
                // Revert visually right away; the dialog decides the real state.
                switch.setOnCheckedChangeListener(null)
                switch.isChecked = true
                setupGuardedSwitch(switch, prefsKey)
                showDisableFrictionDialog {
                    switch.setOnCheckedChangeListener(null)
                    switch.isChecked = false
                    prefs.edit().putBoolean(prefsKey, false).apply()
                    setupGuardedSwitch(switch, prefsKey)
                }
            }
        }
    }

    private fun showDisableFrictionDialog(onConfirmed: () -> Unit) {
        val waitSeconds = 15
        val phrase = "${phraseWords.random()} ${phraseWords.random()}"

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 0)
        }
        val explanation = TextView(this).apply {
            text = "This is the part of you that wants to scroll talking, not the part that set this up. " +
                "Wait it out, then type the phrase below to confirm:\n\n\"$phrase\""
        }
        val input = EditText(this).apply {
            hint = "Type the phrase"
        }
        container.addView(explanation)
        container.addView(input)

        val dialog = AlertDialog.Builder(this)
            .setTitle("Turn off blocking?")
            .setView(container)
            .setPositiveButton("Confirm", null) // set below so it doesn't auto-dismiss
            .setNegativeButton("Never mind", null)
            .create()

        dialog.setOnShowListener {
            val confirmButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            confirmButton.isEnabled = false
            val originalText = confirmButton.text.toString()

            val timer = object : CountDownTimer(waitSeconds * 1000L, 1000L) {
                override fun onTick(millisUntilFinished: Long) {
                    confirmButton.text = "$originalText (${millisUntilFinished / 1000 + 1}s)"
                }
                override fun onFinish() {
                    confirmButton.text = originalText
                    confirmButton.isEnabled = input.text.toString().trim().equals(phrase, ignoreCase = true)
                }
            }
            timer.start()

            input.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    val waitOver = confirmButton.text.toString() == originalText
                    confirmButton.isEnabled = waitOver &&
                        s.toString().trim().equals(phrase, ignoreCase = true)
                    confirmButton.setTextColor(
                        if (confirmButton.isEnabled) Color.RED else confirmButton.currentTextColor
                    )
                }
            })

            confirmButton.setOnClickListener {
                timer.cancel()
                dialog.dismiss()
                onConfirmed()
            }
            dialog.setOnDismissListener { timer.cancel() }
        }

        dialog.show()
    }

    private fun updateStatusText() {
        val on = Watchdog.isServiceEnabled(this)
        val green = getColor(R.color.accent1)
        val red = getColor(R.color.bad)
        binding.statusText.text = if (on) "\u25CF  PROTECTED" else "\u25CF  OFF \u2014 TAP TO FIX"
        binding.statusText.setTextColor(if (on) green else red)
        binding.statusText.setColors(if (on) 0xFF0B2016.toInt() else 0xFF1A0A0D.toInt(), if (on) green else red, 10f * resources.displayMetrics.density)
        binding.statusText.setOnClickListener {
            if (!on) openAccessibilitySettings()
        }
        binding.blockedToday.text = Prefs.blockedToday(this).toString()
        binding.blockedTotal.text = "${Prefs.blockedTotal(this)} all time"
        refreshChart(false)
    }

    private fun refreshChart(animate: Boolean) {
        val pts = Prefs.history(this, chartDays)
        binding.blockChart.setData(pts, animate)
        val all = Prefs.history(this, 14)
        val thisWeek = all.takeLast(7).sumOf { it.second }
        val lastWeek = all.take(7).sumOf { it.second }
        binding.trendText.text = when {
            thisWeek == 0 && lastWeek == 0 -> "No blocks yet. Data appears as ReelGuard catches you."
            lastWeek == 0 -> "$thisWeek blocks this week. Baseline set; next week shows the trend."
            thisWeek < lastWeek -> {
                val pct = (lastWeek - thisWeek) * 100 / lastWeek
                "\u2193 $pct% fewer blocks than last week ($thisWeek vs $lastWeek). You're reaching for it less."
            }
            thisWeek > lastWeek -> {
                val pct = (thisWeek - lastWeek) * 100 / lastWeek
                "\u2191 $pct% more blocks than last week ($thisWeek vs $lastWeek). Getting worse. Fix it."
            }
            else -> "Same as last week ($thisWeek). No progress."
        }
    }

    private fun openAccessibilitySettings() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (e: ActivityNotFoundException) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun showPreview() {
        val dialog = Dialog(this, R.style.Theme_ReelGuard_Preview)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = QuoteView.create(this, Prefs.blockedToday(this) + 1) { dialog.dismiss() }
        dialog.setContentView(view)
        dialog.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog.window?.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        dialog.show()
    }

    private fun animateIn() {
        val cards = listOf<View>(binding.cardHero, binding.cardChart, binding.cardProtection, binding.cardUpdates, binding.cardAdvanced)
        cards.forEachIndexed { i, v ->
            v.alpha = 0f
            v.translationY = 60f
            v.animate().alpha(1f).translationY(0f).setStartDelay(80L * i).setDuration(420).start()
        }
    }

}
