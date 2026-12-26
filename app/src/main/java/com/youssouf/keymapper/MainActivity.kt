package com.youssouf.keymapper

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.IBinder
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private val args by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(packageName, MapperService::class.java.name)
        ).daemon(true).processNameSuffix("mapper").version(1)
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            try {
                IMapperService.Stub.asInterface(binder).start(config())
                toast("يعمل ✔")
            } catch (e: Exception) {
                toast("خطأ: ${e.message}")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {}
    }

    private val onPermission = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) Shizuku.bindUserService(args, conn)
        else toast("تم رفض الإذن")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(onPermission)

        val title = TextView(this).apply {
            text = "youssouf"
            textSize = 36f
            gravity = Gravity.CENTER
            setTextColor(Color.GREEN)
        }
        val help = TextView(this).apply {
            text = "1. شغّل Shizuku\n2. خذ لقطة شاشة من داخل اللعبة\n" +
                "3. افتح المحرر وضع الأزرار\n4. اضغط تشغيل وارجع للعبة\n\nF1 = إيقاف مؤقت / متابعة"
            textSize = 16f
            setPadding(0, 40, 0, 40)
        }
        val edit = button("محرر الأزرار") {
            startActivity(Intent(this, EditorActivity::class.java))
        }
        val start = button("تشغيل") { startMapper() }
        val stop = button("إيقاف") { stopMapper() }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 80, 40, 40)
            listOf(title, help, edit, start, stop).forEach { addView(it) }
        }
        setContentView(ScrollView(this).apply { addView(column) })
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(onPermission)
        super.onDestroy()
    }

    private fun config() = getSharedPreferences("mapper", MODE_PRIVATE).getString("config", "") ?: ""

    private fun startMapper() {
        when {
            config().isBlank() -> toast("أضف الأزرار من المحرر أولًا")
            !Shizuku.pingBinder() -> toast("Shizuku لا يعمل")
            Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                Shizuku.requestPermission(1)
            else -> Shizuku.bindUserService(args, conn)
        }
    }

    private fun stopMapper() {
        if (!Shizuku.pingBinder()) {
            toast("Shizuku لا يعمل")
            return
        }
        Shizuku.unbindUserService(args, conn, true)
        toast("توقف")
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { action() }
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
