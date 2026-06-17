package com.manus.agent

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage

class ConfigActivity : AppCompatActivity() {

    private lateinit var apiKeyInput: TextInputEditText
    private lateinit var startBtn: MaterialButton
    private lateinit var scanQrBtn: MaterialButton

    private val qrLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val uri = result.data?.data ?: return@registerForActivityResult
            try {
                val bitmap = contentResolver.loadThumbnail(uri, android.util.Size(1024, 1024), null)
                val image = InputImage.fromBitmap(bitmap, 0)
                val scanner = BarcodeScanning.getClient()
                scanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        for (barcode in barcodes) {
                            val value = barcode.rawValue ?: continue
                            if (value.startsWith("nvapi-")) {
                                apiKeyInput.setText(value)
                                Toast.makeText(this, "API key scanned", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(this, "Not a valid API key", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    .addOnFailureListener {
                        Toast.makeText(this, "Failed to scan QR", Toast.LENGTH_SHORT).show()
                    }
            } catch (e: Exception) {
                Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_config)

        apiKeyInput = findViewById(R.id.apiKeyInput)
        startBtn = findViewById(R.id.startBtn)
        scanQrBtn = findViewById(R.id.scanQrBtn)

        val prefs = getEncryptedPrefs()
        val savedKey = prefs.getString("nvidia_api_key", null)
        if (savedKey != null) {
            apiKeyInput.setText(savedKey)
        }

        scanQrBtn.setOnClickListener {
            val intent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
            if (intent.resolveActivity(packageManager) != null) {
                qrLauncher.launch(intent)
            } else {
                val pickIntent = Intent(Intent.ACTION_PICK)
                pickIntent.type = "image/*"
                qrLauncher.launch(pickIntent)
            }
        }

        startBtn.setOnClickListener {
            val key = apiKeyInput.text?.toString()?.trim()
            if (key.isNullOrBlank()) {
                Toast.makeText(this, "Please enter an API key", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            prefs.edit().putString("nvidia_api_key", key).apply()
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
    }

    private fun getEncryptedPrefs() =
        EncryptedSharedPreferences.create(
            "manus_secure_prefs",
            MasterKey.Builder(this).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            this,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
}
