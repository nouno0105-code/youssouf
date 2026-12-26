package com.youssouf.keymapper

import android.os.SystemClock
import android.view.InputDevice
import android.view.InputEvent
import android.view.MotionEvent
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.hypot
import kotlin.system.exitProcess

// Runs inside a Shizuku process (adb shell permissions)
class MapperService : IMapperService.Stub() {
    private companion object {
        const val EV_SYN = 0
        const val EV_KEY = 1
        const val EV_REL = 2
        const val KEY_F1 = 59
        const val KEY_W = 17
        const val KEY_A = 30
        const val KEY_S = 31
        const val KEY_D = 32
        const val JOYSTICK_ID = 0
        const val CAMERA_ID = 1
        const val FIRST_KEY_ID = 2
        const val MAX_POINTERS = 10
    }

    private class Point(var x: Float, var y: Float)

    private var bindings: List<Binding> = emptyList()
    private var paused = false
    private var started = false
    private var downTime = 0L
    private var lastMouse = 0L
    private val pointers = LinkedHashMap<Int, Point>()
    private val keyPointers = HashMap<Int, Int>()
    private val directions = HashSet<Int>()
    private val openDevices = HashSet<String>()

    // Android 14+ moved injectInputEvent to InputManagerGlobal
    private val cls: Class<*> = try {
        Class.forName("android.hardware.input.InputManagerGlobal")
    } catch (_: ClassNotFoundException) {
        Class.forName("android.hardware.input.InputManager")
    }
    private val manager = cls.getMethod("getInstance").invoke(null)
    private val inject = cls.getMethod(
        "injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType
    )

    @Synchronized
    override fun start(config: String) {
        releaseAll()
        bindings = Binding.decodeAll(config)
        paused = false
        if (started) return
        started = true
        val timer = Executors.newSingleThreadScheduledExecutor()
        // picks up keyboards and mice plugged in later
        timer.scheduleWithFixedDelay({ scan() }, 0, 2, TimeUnit.SECONDS)
        timer.scheduleWithFixedDelay({ releaseIdleCamera() }, 50, 50, TimeUnit.MILLISECONDS)
    }

    private fun scan() {
        File("/dev/input").listFiles()
            ?.filter { it.name.startsWith("event") }
            ?.forEach { file ->
                val isNew = synchronized(openDevices) { openDevices.add(file.path) }
                if (isNew) thread { listen(file) }
            }
    }

    private fun listen(file: File) {
        var dx = 0
        var dy = 0
        try {
            val size = if (android.os.Process.is64Bit()) 24 else 16
            val bytes = ByteArray(size)
            val data = ByteBuffer.wrap(bytes).order(ByteOrder.nativeOrder())
            FileInputStream(file).use { input ->
                while (input.read(bytes) == size) {
                    val type = data.getShort(size - 8).toInt()
                    val code = data.getShort(size - 6).toInt()
                    val value = data.getInt(size - 4)
                    when (type) {
                        EV_KEY -> if (value != 2) onKey(code, value == 1)
                        EV_REL -> if (code == 0) dx += value else if (code == 1) dy += value
                        EV_SYN -> if (dx != 0 || dy != 0) {
                            onMouse(dx, dy)
                            dx = 0
                            dy = 0
                        }
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            synchronized(openDevices) { openDevices.remove(file.path) }
            // a device was unplugged: never leave a touch stuck
            synchronized(this) { releaseAll() }
        }
    }

    @Synchronized
    private fun onKey(code: Int, down: Boolean) {
        if (code == KEY_F1) {
            if (down) {
                paused = !paused
                releaseAll()
            }
            return
        }
        if (paused) return

        val stick = bindings.firstOrNull { it.type == "j" }
        if (stick != null && (code == KEY_W || code == KEY_A || code == KEY_S || code == KEY_D)) {
            if (down) directions.add(code) else directions.remove(code)
            moveStick(stick)
            return
        }

        if (down) {
            if (code in keyPointers) return
            val b = bindings.firstOrNull { it.type == "k" && it.value == code } ?: return
            val id = (FIRST_KEY_ID until MAX_POINTERS).firstOrNull { it !in pointers } ?: return
            keyPointers[code] = id
            press(id, b.x.toFloat(), b.y.toFloat())
        } else {
            keyPointers.remove(code)?.let { release(it) }
        }
    }

    private fun moveStick(stick: Binding) {
        var vx = 0f
        var vy = 0f
        if (KEY_A in directions) vx -= 1f
        if (KEY_D in directions) vx += 1f
        if (KEY_W in directions) vy -= 1f
        if (KEY_S in directions) vy += 1f
        val length = hypot(vx, vy)
        if (length == 0f) {
            release(JOYSTICK_ID)
            return
        }
        if (JOYSTICK_ID !in pointers) press(JOYSTICK_ID, stick.x.toFloat(), stick.y.toFloat())
        move(
            JOYSTICK_ID,
            stick.x + vx / length * stick.value,
            stick.y + vy / length * stick.value
        )
    }

    @Synchronized
    private fun onMouse(dx: Int, dy: Int) {
        if (paused) return
        val cam = bindings.firstOrNull { it.type == "c" } ?: return
        lastMouse = SystemClock.uptimeMillis()
        val scale = cam.value / 100f
        val limit = 300f
        val current = pointers[CAMERA_ID]
        // lift and start again from the anchor before the finger drifts too far
        if (current != null && hypot(current.x - cam.x, current.y - cam.y) > limit) {
            release(CAMERA_ID)
        }
        if (CAMERA_ID !in pointers) press(CAMERA_ID, cam.x.toFloat(), cam.y.toFloat())
        val p = pointers[CAMERA_ID] ?: return
        move(CAMERA_ID, (p.x + dx * scale).coerceAtLeast(0f), (p.y + dy * scale).coerceAtLeast(0f))
    }

    @Synchronized
    private fun releaseIdleCamera() {
        if (CAMERA_ID in pointers && SystemClock.uptimeMillis() - lastMouse > 120) {
            release(CAMERA_ID)
        }
    }

    private fun press(id: Int, x: Float, y: Float) {
        if (id in pointers) return
        if (pointers.isEmpty()) downTime = SystemClock.uptimeMillis()
        pointers[id] = Point(x, y)
        val index = pointers.keys.indexOf(id)
        send(
            if (pointers.size == 1) MotionEvent.ACTION_DOWN
            else MotionEvent.ACTION_POINTER_DOWN or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        )
    }

    private fun move(id: Int, x: Float, y: Float) {
        val p = pointers[id] ?: return
        p.x = x
        p.y = y
        send(MotionEvent.ACTION_MOVE)
    }

    private fun release(id: Int) {
        if (id !in pointers) return
        val index = pointers.keys.indexOf(id)
        send(
            if (pointers.size == 1) MotionEvent.ACTION_UP
            else MotionEvent.ACTION_POINTER_UP or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
        )
        pointers.remove(id)
    }

    private fun releaseAll() {
        pointers.keys.toList().forEach { release(it) }
        keyPointers.clear()
        directions.clear()
    }

    private fun send(action: Int) {
        val props = pointers.keys.map { key ->
            MotionEvent.PointerProperties().apply {
                id = key
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }.toTypedArray()
        val coords = pointers.values.map { point ->
            MotionEvent.PointerCoords().apply {
                x = point.x
                y = point.y
                pressure = 1f
                size = 1f
            }
        }.toTypedArray()
        val event = MotionEvent.obtain(
            downTime, SystemClock.uptimeMillis(), action, props.size, props, coords,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0
        )
        inject.invoke(manager, event, 0)
        event.recycle()
    }

    override fun destroy() {
        synchronized(this) { releaseAll() }
        exitProcess(0)
    }
}
