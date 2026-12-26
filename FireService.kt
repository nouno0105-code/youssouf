package com.example.keymapper

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.system.exitProcess

// Runs inside a Shizuku process (adb shell permissions)
class FireService : IFireService.Stub() {
    @Volatile private var x = 0f
    @Volatile private var y = 0f
    private var started = false
    private var downTime = 0L

    private val cls = Class.forName("android.hardware.input.InputManager")
    private val manager = cls.getMethod("getInstance").invoke(null)
    private val inject = cls.getMethod(
        "injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType
    )

    override fun start(px: Int, py: Int) {
        x = px.toFloat()
        y = py.toFloat()
        if (started) return
        started = true
        File("/dev/input").listFiles()
            ?.filter { it.name.startsWith("event") }
            ?.forEach { thread { listen(it) } }
    }

    private fun listen(file: File) {
        try {
            val size = if (android.os.Process.is64Bit()) 24 else 16
            val bytes = ByteArray(size)
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
            FileInputStream(file).use { input ->
                while (input.read(bytes) == size) {
                    val type = data.getShort(size - 8).toInt()
                    val code = data.getShort(size - 6).toInt()
                    val value = data.getInt(size - 4)
                    // type 1 = key, 272 = left mouse button, 28 = Enter (test)
                    if (type == 1 && (code == 272 || code == 28) && value != 2) touch(value == 1)
                }
            }
        } catch (_: Exception) {
        }
    }

    @Synchronized
    private fun touch(down: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (down) downTime = now
        val action = if (down) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_UP
        val event = MotionEvent.obtain(downTime, now, action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        inject.invoke(manager, event, 0)
        event.recycle()
    }

    override fun destroy() {
        exitProcess(0)
    }
}
