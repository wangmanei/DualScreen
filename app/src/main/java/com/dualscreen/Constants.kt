package com.dualscreen

object Constants {
    const val PORT = 19999
    const val BUFFER_SIZE = 65536
    const val FRAME_RATE = 30
    const val BIT_RATE = 4_000_000
    const val I_FRAME_INTERVAL = 1

    const val ACTION_START_CAPTURE = "com.dualscreen.START_CAPTURE"
    const val ACTION_STOP_CAPTURE = "com.dualscreen.STOP_CAPTURE"
}
