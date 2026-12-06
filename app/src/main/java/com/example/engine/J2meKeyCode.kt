package com.example.engine

/**
 * Standard J2ME MIDP 2.0 Canvas key codes & game actions.
 * Includes full 8-way joystick mapping (1, 2, 3, 4, 6, 7, 8, 9),
 * diamond action cluster (5, 0, *, #), and softkeys (L=-6, R=-7).
 */
object J2meKeyCode {
    const val KEY_NUM0 = 48
    const val KEY_NUM1 = 49
    const val KEY_NUM2 = 50
    const val KEY_NUM3 = 51
    const val KEY_NUM4 = 52
    const val KEY_NUM5 = 53
    const val KEY_NUM6 = 54
    const val KEY_NUM7 = 55
    const val KEY_NUM8 = 56
    const val KEY_NUM9 = 57
    const val KEY_STAR = 42
    const val KEY_POUND = 35

    // Standard Nokia / Sony Ericsson / MIDP-2.0 softkeys & directional keys
    const val KEY_UP = -1
    const val KEY_DOWN = -2
    const val KEY_LEFT = -3
    const val KEY_RIGHT = -4
    const val KEY_FIRE = -5
    const val KEY_SOFT_LEFT = -6
    const val KEY_SOFT_RIGHT = -7
    const val KEY_CLEAR = -8

    // MIDP Canvas game action constants
    const val ACTION_UP = 1
    const val ACTION_DOWN = 6
    const val ACTION_LEFT = 2
    const val ACTION_RIGHT = 5
    const val ACTION_FIRE = 8
    const val ACTION_GAME_A = 9
    const val ACTION_GAME_B = 10
    const val ACTION_GAME_C = 11
    const val ACTION_GAME_D = 12

    fun toGameAction(keyCode: Int): Int = when (keyCode) {
        KEY_NUM2, KEY_UP -> ACTION_UP
        KEY_NUM8, KEY_DOWN -> ACTION_DOWN
        KEY_NUM4, KEY_LEFT -> ACTION_LEFT
        KEY_NUM6, KEY_RIGHT -> ACTION_RIGHT
        KEY_NUM5, KEY_FIRE -> ACTION_FIRE
        KEY_NUM1 -> ACTION_GAME_A
        KEY_NUM3 -> ACTION_GAME_B
        KEY_NUM7 -> ACTION_GAME_C
        KEY_NUM9 -> ACTION_GAME_D
        else -> 0
    }

    fun labelFor(keyCode: Int): String = when (keyCode) {
        KEY_NUM0 -> "0"
        KEY_NUM1 -> "1"
        KEY_NUM2 -> "2"
        KEY_NUM3 -> "3"
        KEY_NUM4 -> "4"
        KEY_NUM5 -> "5"
        KEY_NUM6 -> "6"
        KEY_NUM7 -> "7"
        KEY_NUM8 -> "8"
        KEY_NUM9 -> "9"
        KEY_STAR -> "*"
        KEY_POUND -> "#"
        KEY_SOFT_LEFT -> "L"
        KEY_SOFT_RIGHT -> "R"
        KEY_CLEAR -> "C"
        else -> "?"
    }
}

enum class JoystickSector(
    val keyCode: Int,
    val label: String,
    val dx: Int,
    val dy: Int,
    val isDiagonal: Boolean
) {
    UP_LEFT(J2meKeyCode.KEY_NUM1, "1", -1, -1, true),
    UP(J2meKeyCode.KEY_NUM2, "2", 0, -1, false),
    UP_RIGHT(J2meKeyCode.KEY_NUM3, "3", 1, -1, true),
    LEFT(J2meKeyCode.KEY_NUM4, "4", -1, 0, false),
    RIGHT(J2meKeyCode.KEY_NUM6, "6", 1, 0, false),
    DOWN_LEFT(J2meKeyCode.KEY_NUM7, "7", -1, 1, true),
    DOWN(J2meKeyCode.KEY_NUM8, "8", 0, 1, false),
    DOWN_RIGHT(J2meKeyCode.KEY_NUM9, "9", 1, 1, true);
}
