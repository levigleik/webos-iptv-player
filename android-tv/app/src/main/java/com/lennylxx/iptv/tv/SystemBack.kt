package com.lennylxx.iptv.tv

enum class SystemBack { REVEAL_DRAWER, LEFT_TO_SCREEN }

// The app always takes the system Back: a screen or modal that is showing
// handles the key itself, a section root slides the menu in, and only the
// menu's double Back exits (shell.exitRequested). Left to the platform, an
// unconsumed Back key-down finished the activity from any detail or modal.
fun systemBackAction(hasSubScreenOrModal: Boolean): SystemBack =
    if (hasSubScreenOrModal) SystemBack.LEFT_TO_SCREEN else SystemBack.REVEAL_DRAWER
