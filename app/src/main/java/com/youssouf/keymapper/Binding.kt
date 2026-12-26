package com.youssouf.keymapper

/** type: "k" = key, "j" = WASD joystick, "c" = mouse camera */
data class Binding(val type: String, var x: Int, var y: Int, var value: Int) {
    // value: key code for "k", radius for "j", sensitivity (percent) for "c"
    fun encode() = "$type,$x,$y,$value"

    companion object {
        fun decodeAll(text: String): MutableList<Binding> =
            text.lines().mapNotNull { line ->
                val p = line.split(",")
                if (p.size != 4) return@mapNotNull null
                val x = p[1].toIntOrNull() ?: return@mapNotNull null
                val y = p[2].toIntOrNull() ?: return@mapNotNull null
                val v = p[3].toIntOrNull() ?: return@mapNotNull null
                Binding(p[0], x, y, v)
            }.toMutableList()

        fun encodeAll(list: List<Binding>) = list.joinToString("\n") { it.encode() }
    }
}

/** Linux key codes */
object Keys {
    val all: List<Pair<String, Int>> = listOf(
        "Mouse Left" to 272, "Mouse Right" to 273, "Mouse Middle" to 274,
        "Space" to 57, "Shift" to 42, "Ctrl" to 29, "Alt" to 56, "Tab" to 15,
        "Enter" to 28, "Esc" to 1,
        "Q" to 16, "E" to 18, "R" to 19, "T" to 20, "Y" to 21, "U" to 22,
        "I" to 23, "O" to 24, "P" to 25, "F" to 33, "G" to 34, "H" to 35,
        "J" to 36, "K" to 37, "L" to 38, "Z" to 44, "X" to 45, "C" to 46,
        "V" to 47, "B" to 48, "N" to 49, "M" to 50,
        "1" to 2, "2" to 3, "3" to 4, "4" to 5, "5" to 6
    )

    fun name(code: Int) = all.firstOrNull { it.second == code }?.first ?: "?"
}
