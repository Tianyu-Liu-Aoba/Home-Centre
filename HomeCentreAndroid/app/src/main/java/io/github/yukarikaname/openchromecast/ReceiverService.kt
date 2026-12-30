package io.github.yukarikaname.openchromecast

// JNI entry points from OpenChromecast 1.2.1. ReceiverActivity owns the session.
object ReceiverService {
    @JvmStatic external fun nativeStart(port: Int, name: String, player: Any): Boolean
    @JvmStatic external fun nativeStop(): Boolean
}
