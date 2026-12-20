package com.zaid.platinumm50remote.domain

/** Every key on the original Platinum M50 remote, in physical order. */
enum class RemoteButton(val label: String, val repeatable: Boolean = false) {
    POWER("POWER"), MUTE("MUTE"),
    PAIR("PAIR"), INPUT("INPUT"),
    LUM("LUM"), RESET("RESET"),
    REPEAT("REPEAT"), STOP("STOP"),
    VOL_UP("VOL+", true), VOL_DOWN("VOL-", true),
    PREVIOUS("PREV"), PLAY_PAUSE("PLAY/PAUSE"), NEXT("NEXT"),
    MINUS_10("-10"), PLUS_10("+10"),
    TREBLE_DOWN("TREBLE-", true), TREBLE_UP("TREBLE+", true),
    BASS_DOWN("BASS-", true), BASS_UP("BASS+", true),
    MUSIC("MUSIC"), MOVIE("MOVIE"),
    NEWS("NEWS"), THREE_D("3D");

    val defaultCommandId: String get() = "plat_m50_" + name.lowercase()
}
