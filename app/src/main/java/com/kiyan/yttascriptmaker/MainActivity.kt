package com.kiyan.yttascriptmaker

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.iadb.Iadb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import rikka.shizuku.Shizuku

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var userService: IUserService? = null
    private var activeProvider: String = ""
    private val reqCode = 102

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null && service.pingBinder()) {
                userService = IUserService.Stub.asInterface(service)
                notifyConnection(true, activeProvider)
                logToWeb("Terhubung ke layanan $activeProvider.")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            userService = null
            notifyConnection(false, "")
            logToWeb("Koneksi $activeProvider terputus.")
        }
    }

    private val iadbPermissionListener = Iadb.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            bindIadbService()
        } else {
            logToWeb("Izin iAdb ditolak.")
        }
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            bindShizukuService()
        } else {
            logToWeb("Izin Shizuku ditolak.")
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
        }
        webView.webViewClient = WebViewClient()
        webView.addJavascriptInterface(WebBridge(), "AndroidBridge")
        webView.loadUrl("file:///android_asset/index.html")

        Iadb.addRequestPermissionResultListener(iadbPermissionListener)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
    }

    override fun onDestroy() {
        super.onDestroy()
        Iadb.removeRequestPermissionResultListener(iadbPermissionListener)
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
    }

    private fun connectAuto() {
        if (Iadb.pingBinder()) {
            activeProvider = "iAdb"
            if (Iadb.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindIadbService()
            } else {
                Iadb.requestPermission(reqCode)
            }
            return
        }

        if (Shizuku.pingBinder()) {
            activeProvider = "Shizuku"
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindShizukuService()
            } else {
                Shizuku.requestPermission(reqCode)
            }
            return
        }

        notifyConnection(false, "")
        logToWeb("iAdb & Shizuku belum aktif. Jalankan salah satunya dulu.")
    }

    private fun bindIadbService() {
        try {
            val args = Iadb.UserServiceArgs(
                ComponentName(BuildConfig.APPLICATION_ID, UserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("iadb_maker")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)
            Iadb.bindUserService(args, serviceConnection)
        } catch (e: Throwable) {
            logToWeb("Gagal bind iAdb: ${e.message}")
        }
    }

    private fun bindShizukuService() {
        try {
            val args = Shizuku.UserServiceArgs(
                ComponentName(BuildConfig.APPLICATION_ID, UserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("shizuku_maker")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)
            Shizuku.bindUserService(args, serviceConnection)
        } catch (e: Throwable) {
            logToWeb("Gagal bind Shizuku: ${e.message}")
        }
    }

    private fun logToWeb(msg: String) {
        runOnUiThread {
            webView.evaluateJavascript("addLog(${JSONObject.quote(msg)});", null)
        }
    }

    private fun notifyConnection(connected: Boolean, provider: String) {
        runOnUiThread {
            webView.evaluateJavascript(
                "window.onConnectionChanged($connected, ${JSONObject.quote(provider)});",
                null
            )
        }
    }

    inner class WebBridge {
        @JavascriptInterface
        fun connectAdbService() {
            runOnUiThread { connectAuto() }
        }

        @JavascriptInterface
        fun scanHeroCodes(keyword: String) {
            val service = userService ?: run {
                logToWeb("Hubungkan iAdb atau Shizuku terlebih dahulu!")
                return
            }
            logToWeb("Memindai kode di folder MLBB...")
            lifecycleScope.launch(Dispatchers.IO) {
                val jsonArrayStr = service.scanHeroCodes(keyword)
                runOnUiThread {
                    webView.evaluateJavascript("window.onScanResults($jsonArrayStr);", null)
                    logToWeb("Scan selesai.")
                }
            }
        }

        @JavascriptInterface
        fun scanAssets(srcId: String) {
            val service = userService ?: run {
                logToWeb("Hubungkan iAdb atau Shizuku terlebih dahulu!")
                return
            }
            lifecycleScope.launch(Dispatchers.IO) {
                val res = service.scanAssets(srcId)
                logToWeb(res.removePrefix("OK:").removePrefix("ERR:"))
            }
        }

        @JavascriptInterface
        fun createScriptZip(
            outName: String,
            srcId: String,
            dstId: String,
            incArt: Boolean,
            incAudio: Boolean,
            incUi: Boolean
        ) {
            val service = userService ?: run {
                logToWeb("Hubungkan iAdb atau Shizuku terlebih dahulu!")
                return
            }
            logToWeb("Menyalin & membungkus skrip $srcId -> $dstId...")
            lifecycleScope.launch(Dispatchers.IO) {
                val res = service.createScriptZip(outName, srcId, dstId, incArt, incAudio, incUi)
                logToWeb(res.removePrefix("OK:").removePrefix("ERR:"))
            }
        }
    }
}
