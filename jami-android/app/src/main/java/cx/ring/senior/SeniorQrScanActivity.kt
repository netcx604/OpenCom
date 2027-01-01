/*
 * Copyright (C) 2004-2026 Savoir-faire Linux Inc.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 */
package cx.ring.senior

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import cx.ring.R
import cx.ring.databinding.ActivitySeniorQrScanBinding
import net.jami.model.Uri

class SeniorQrScanActivity : AppCompatActivity() {
    private var binding: ActivitySeniorQrScanBinding? = null
    private var lastInvalidTime = 0L
    private var finishedResult = false

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startScanning() else showCameraError()
        }

    private val callback = object : BarcodeCallback {
        override fun barcodeResult(result: BarcodeResult) {
            if (finishedResult) return
            val uri = Uri.fromString(result.text ?: return)
            if (!uri.isEmpty && uri.isJami) {
                val id = uri.rawRingId.lowercase()
                if (Regex("^[0-9a-f]{40}$").matches(id)) {
                    finishedResult = true
                    binding?.seniorQrScanner?.pause()
                    setResult(RESULT_OK, Intent().putExtra(EXTRA_CONTACT_ID, id))
                    finish()
                    return
                }
            }
            val now = System.currentTimeMillis()
            if (now - lastInvalidTime > 2000L) {
                lastInvalidTime = now
                Toast.makeText(this@SeniorQrScanActivity, R.string.senior_qr_scan_invalid, Toast.LENGTH_SHORT).show()
            }
        }

        override fun possibleResultPoints(resultPoints: List<com.google.zxing.ResultPoint>) {}
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(SeniorFontScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        binding = ActivitySeniorQrScanBinding.inflate(layoutInflater)
        setContentView(binding!!.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding!!.seniorQrRoot) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.updatePadding(
                left = bars.left + dp(16),
                top = bars.top + dp(12),
                right = bars.right + dp(16),
                bottom = bars.bottom + dp(16)
            )
            insets
        }
        binding!!.seniorQrCancel.setOnClickListener { finish() }
        binding!!.seniorQrGrantCamera.setOnClickListener {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
        binding!!.seniorQrScanner.barcodeView.decoderFactory =
            DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE))
        ensureCameraPermission()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun ensureCameraPermission() {
        if (hasCameraPermission()) startScanning()
        else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun startScanning() {
        val b = binding ?: return
        b.seniorQrError.isVisible = false
        b.seniorQrGrantCamera.isVisible = false
        b.seniorQrScanner.isVisible = true
        b.seniorQrScanner.decodeContinuous(callback)
        b.seniorQrScanner.resume()
    }

    private fun showCameraError() {
        val b = binding ?: return
        b.seniorQrScanner.isVisible = false
        b.seniorQrError.isVisible = true
        b.seniorQrError.text = getString(R.string.senior_qr_scan_permission)
        b.seniorQrGrantCamera.isVisible = true
    }

    override fun onResume() {
        super.onResume()
        if (hasCameraPermission() && !finishedResult) binding?.seniorQrScanner?.resume()
    }

    override fun onPause() {
        binding?.seniorQrScanner?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        binding = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CONTACT_ID = "senior_contact_id"
    }
}
