package com.sekolah.exambrowser

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

class MainActivity : AppCompatActivity() {

    private lateinit var rootLayout: RelativeLayout
    private lateinit var layoutPersiapan: LinearLayout
    private lateinit var layoutUjian: RelativeLayout
    private lateinit var webView: WebView

    private var mediaPlayer: MediaPlayer? = null
    private var isUjianBerlangsung = false
    private var isSedangScanKeluar = false

    private var domainDiizinkan = ""
    private var passwordKeluar = "12345"

    private val requestCameraPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            bukaKameraQr(untukKeluar = false)
        } else {
            Toast.makeText(this, "Izin kamera wajib diaktifkan untuk memindai QR Code.", Toast.LENGTH_LONG).show()
        }
    }

    private val qrMasukLauncher = registerForActivityResult(ScanContract()) { result ->
        if (result.contents != null) {
            prosesDataQrMasuk(result.contents)
        } else {
            Toast.makeText(this, "Pemindaian QR dibatalkan.", Toast.LENGTH_SHORT).show()
        }
    }

    private val qrKeluarLauncher = registerForActivityResult(ScanContract()) { result ->
        isSedangScanKeluar = false
        if (result.contents != null) {
            if (result.contents.trim() == passwordKeluar) {
                akhiriSesiUjian()
            } else {
                Toast.makeText(this, "QR Token Keluar tidak valid!", Toast.LENGTH_SHORT).show()
                nyalakanAlarm()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.setFlags(
            WindowManager.LayoutParams.FLAG_SECURE,
            WindowManager.LayoutParams.FLAG_SECURE
        )
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setHideOverlayWindows(true)
        }

        setContentView(R.layout.activity_main)

        rootLayout = findViewById(R.id.rootLayout)
        layoutPersiapan = findViewById(R.id.layoutPersiapan)
        layoutUjian = findViewById(R.id.layoutUjian)
        webView = findViewById(R.id.webViewUjian)

        konfigurasiWebView()
        pasangFilterSentuhanOverlay()
        tanganiTombolBack()

        findViewById<Button>(R.id.btnScanQr).setOnClickListener {
            if (cekKeamananSebelumUjian()) {
                cekIzinDanScan()
            }
        }

        findViewById<Button>(R.id.btnSelesai).setOnClickListener {
            tampilkanDialogKeluar()
        }
    }

    private fun cekKeamananSebelumUjian(): Boolean {
        if (!isInternetTersedia()) {
            tampilkanPeringatanBlokir(
                "Tidak Ada Koneksi Internet",
                "Pastikan perangkat terhubung ke Wi-Fi atau data seluler sebelum memindai soal ujian."
            )
            return false
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            if (isInMultiWindowMode || isInPictureInPictureMode) {
                tampilkanPeringatanBlokir(
                    "Jendela Mengambang / Split-Screen Aktif",
                    "Tutup mode Layar Terbagi (Split-Screen) atau Jendela Mengambang sebelum memulai ujian."
                )
                return false
            }
        }

        if (!hasWindowFocus()) {
            tampilkanPeringatanBlokir(
                "Aplikasi Mengambang Terdeteksi",
                "Tutup semua gelembung chat (Chat Heads), bilah sisi (Sidebar), atau jendela melayang lainnya."
            )
            return false
        }

        val aplikasiMencurigakan = cariAplikasiFloatingTerinstal()
        if (aplikasiMencurigakan.isNotEmpty()) {
            tampilkanPeringatanBlokir(
                "Aplikasi Floating Terdeteksi",
                "Ditemukan aplikasi yang mendukung jendela mengambang di perangkat ini:\n\n• ${aplikasiMencurigakan.joinToString("\n• ")}\n\nHapus atau nonaktifkan fitur mengambang aplikasi tersebut untuk melanjutkan."
            )
            return false
        }

        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun pasangFilterSentuhanOverlay() {
        rootLayout.setOnTouchListener { _, event ->
            val isObscured = (event.flags and MotionEvent.FLAG_WINDOW_IS_OBSCURED) != 0
            val isPartiallyObscured = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                (event.flags and MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED) != 0
            } else {
                false
            }

            if (isObscured || isPartiallyObscured) {
                if (isUjianBerlangsung) {
                    nyalakanAlarm()
                } else {
                    tampilkanPeringatanBlokir(
                        "Layar Tertutup Overlay!",
                        "Terdeteksi ada jendela aplikasi lain yang melayang di atas layar ujian."
                    )
                }
                return@setOnTouchListener true
            }
            false
        }
    }

    private fun cariAplikasiFloatingTerinstal(): List<String> {
        val hasil = mutableListOf<String>()
        val pm = packageManager
        val kataKunciFloating = listOf("floating", "overlay", "popup", "chathead", "assistive")

        val packages = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        }

        for (pkg in packages) {
            val appInfo = pkg.applicationInfo ?: continue
            val isSystemApp = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystemApp || pkg.packageName == packageName) continue

            val permissions = pkg.requestedPermissions ?: continue
            val punyaIzinOverlay = permissions.contains(Manifest.permission.SYSTEM_ALERT_WINDOW)

            if (punyaIzinOverlay && kataKunciFloating.any { pkg.packageName.contains(it, ignoreCase = true) }) {
                hasil.add(appInfo.loadLabel(pm).toString())
            }
        }
        return hasil
    }

    private fun isInternetTersedia(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return false
        val capabilities = cm.getNetworkCapabilities(network) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun cekIzinDanScan() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            bukaKameraQr(untukKeluar = false)
        } else {
            requestCameraPermission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun bukaKameraQr(untukKeluar: Boolean) {
        val options = ScanOptions().apply {
            setDesiredBarcodeFormats(ScanOptions.QR_CODE)
            setPrompt(if (untukKeluar) "Pindai QR Token Keluar dari Pengawas" else "Pindai QR Code Soal Ujian")
            setCameraId(0)
            setBeepEnabled(true)
            setOrientationLocked(true)
        }

        if (untukKeluar) {
            isSedangScanKeluar = true
            qrKeluarLauncher.launch(options)
        } else {
            qrMasukLauncher.launch(options)
        }
    }

    private fun prosesDataQrMasuk(isiQr: String) {
        val bagian = isiQr.trim().split("|")
        val urlUjian = bagian[0].trim()

        if (!urlUjian.startsWith("http://") && !urlUjian.startsWith("https://")) {
            Toast.makeText(this, "QR Code tidak berisi alamat URL ujian yang valid!", Toast.LENGTH_LONG).show()
            return
        }

        if (bagian.size > 1 && bagian[1].isNotBlank()) {
            passwordKeluar = bagian[1].trim()
        }

        domainDiizinkan = Uri.parse(urlUjian).host ?: ""

        layoutPersiapan.visibility = View.GONE
        layoutUjian.visibility = View.VISIBLE
        isUjianBerlangsung = true

        mulaiKunciLayar()
        webView.loadUrl(urlUjian)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun konfigurasiWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            setSupportMultipleWindows(false)
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val urlTujuan = request?.url?.toString() ?: return true
                return if (domainDiizinkan.isNotEmpty() && urlTujuan.contains(domainDiizinkan)) {
                    false
                } else {
                    Toast.makeText(this@MainActivity, "Akses ke luar halaman ujian diblokir!", Toast.LENGTH_SHORT).show()
                    true
                }
            }
        }
    }

    private fun mulaiKunciLayar() {
        try {
            startLockTask()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus && isUjianBerlangsung && !isSedangScanKeluar) {
            nyalakanAlarm()
            @Suppress("DEPRECATION")
            sendBroadcast(Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS))
        }
    }

    override fun onPause() {
        super.onPause()
        if (isUjianBerlangsung && !isSedangScanKeluar) {
            nyalakanAlarm()
        }
    }

    override fun onResume() {
        super.onResume()
        if (isUjianBerlangsung && !isSedangScanKeluar) {
            val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            if (activityManager.lockTaskModeState == ActivityManager.LOCK_TASK_MODE_NONE) {
                nyalakanAlarm()
                mulaiKunciLayar()
            }
        }
    }

    private fun nyalakanAlarm() {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_ALARM)
        audioManager.setStreamVolume(AudioManager.STREAM_ALARM, maxVolume, 0)

        if (mediaPlayer == null) {
            val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(applicationContext, alarmUri)
                isLooping = true
                prepare()
                start()
            }
        } else if (mediaPlayer?.isPlaying == false) {
            mediaPlayer?.start()
        }
    }

    private fun matikanAlarm() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            mediaPlayer = null
        }
    }

    private fun tanganiTombolBack() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isUjianBerlangsung) {
                    Toast.makeText(this@MainActivity, "Tombol kembali dinonaktifkan selama ujian!", Toast.LENGTH_SHORT).show()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (isUjianBerlangsung && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun tampilkanDialogKeluar() {
        val inputPassword = EditText(this).apply {
            hint = "Ketik Token Keluar"
        }

        AlertDialog.Builder(this)
            .setTitle("Konfirmasi Keluar Ujian")
            .setMessage("Masukkan token dari pengawas atau pindai QR Token Keluar untuk mengakhiri sesi.")
            .setView(inputPassword)
            .setCancelable(false)
            .setPositiveButton("Verifikasi") { _, _ ->
                if (inputPassword.text.toString().trim() == passwordKeluar) {
                    akhiriSesiUjian()
                } else {
                    Toast.makeText(this, "Token salah!", Toast.LENGTH_SHORT).show()
                }
            }
            .setNeutralButton("Scan QR Keluar") { _, _ ->
                bukaKameraQr(untukKeluar = true)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun akhiriSesiUjian() {
        isUjianBerlangsung = false
        matikanAlarm()
        try {
            stopLockTask()
        } catch (e: Exception) {
            e.printStackTrace()
        }
        finish()
    }

    private fun tampilkanPeringatanBlokir(judul: String, pesan: String) {
        AlertDialog.Builder(this)
            .setTitle(judul)
            .setMessage(pesan)
            .setIcon(android.R.drawable.ic_dialog_alert)
            .setPositiveButton("Mengerti", null)
            .show()
    }

    override fun onDestroy() {
        super.onDestroy()
        matikanAlarm()
    }
}
