package com.example.keymapper

import android.app.Activity
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Bundle
import android.os.IBinder
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import rikka.shizuku.Shizuku

class MainActivity : Activity() {
    private var fireX = 0
    private var fireY = 0

    private val args by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(packageName, FireService::class.java.name)
        ).daemon(true).processNameSuffix("fire").version(2)
    }

    private val conn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            IFireService.Stub.asInterface(binder).start(fireX, fireY)
            toast("يعمل")
        }

        override fun onServiceDisconnected(name: ComponentName?) {}
    }

    private val onPermission = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) Shizuku.bindUserService(args, conn)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Shizuku.addRequestPermissionResultListener(onPermission)

        val prefs = getSharedPreferences("fire", MODE_PRIVATE)
        val xBox = numberBox("X", prefs.getInt("x", 0))
        val yBox = numberBox("Y", prefs.getInt("y", 0))

        val start = Button(this).apply {
            text = "تشغيل"
            setOnClickListener {
                fireX = xBox.text.toString().toIntOrNull() ?: 0
                fireY = yBox.text.toString().toIntOrNull() ?: 0
                prefs.edit().putInt("x", fireX).putInt("y", fireY).apply()
                when {
                    !Shizuku.pingBinder() -> toast("Shizuku لا يعمل")
                    Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED ->
                        Shizuku.requestPermission(1)
                    else -> Shizuku.bindUserService(args, conn)
                }
            }
        }

        val stop = Button(this).apply {
            text = "إيقاف"
            setOnClickListener {
                if (Shizuku.pingBinder()) {
                    Shizuku.unbindUserService(args, conn, true)
                    toast("توقف")
                }
            }
        }

        val title = TextView(this).apply {
            text = "youssouf"
            textSize = 32f
            gravity = Gravity.CENTER
            setTextColor(Color.GREEN)
        }

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 100, 40, 40)
            listOf(title, xBox, yBox, start, stop).forEach { addView(it) }
        })
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(onPermission)
        super.onDestroy()
    }

    private fun numberBox(label: String, value: Int) = EditText(this).apply {
        hint = label
        inputType = InputType.TYPE_CLASS_NUMBER
        if (value > 0) setText(value.toString())
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
