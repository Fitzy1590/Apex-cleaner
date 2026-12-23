package com.fitzy.apexcleaner.net.spoof

import android.os.ParcelFileDescriptor
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Same surface as [OvpnClient], backed by the OpenVPN 3 engine (native lib `apex_ovpn`, see third_party/openvpn3/apex).
 * Packets cross the native boundary through a socketpair: [write] sends an IPv4 packet into the engine, [onPacket] receives one out.
 * Not yet loaded by the app build (native packaging is a later step), so nothing calls this class yet.
 */
class OvpnEngine(private val text: String) {
    @Volatile var onPacket: (ByteArray) -> Unit = {}
    @Volatile var onClosed: (String) -> Unit = {}
    @Volatile var tunnelIp: ByteArray? = null
    @Volatile var alive = false; private set

    private var handle = 0L
    private var pfd: ParcelFileDescriptor? = null
    private var pipeIn: FileInputStream? = null
    private var pipeOut: FileOutputStream? = null

    /** Blocks until the engine is connected, or throws [OvpnException] with a plain reason. Call off the main thread. */
    fun connect() {
        handle = nativeCreate(text)
        val err = nativeConnect(handle)
        if (err != null) { nativeDestroy(handle); handle = 0L; throw OvpnException(err) }
        val fd = ParcelFileDescriptor.adoptFd(nativeAppFd(handle)).also { pfd = it }
        pipeIn = FileInputStream(fd.fileDescriptor)
        pipeOut = FileOutputStream(fd.fileDescriptor)
        tunnelIp = runCatching { nativeTunnelIp(handle).split('.').map { it.toInt().toByte() }.toByteArray() }.getOrNull()?.takeIf { it.size == 4 }
        alive = true
        Thread({ readLoop() }, "apex-spoof-engine-rx").apply { isDaemon = true }.start()
    }

    /** Sends one IPv4 packet into the tunnel. False when the tunnel is not up. */
    fun send(ip: ByteArray): Boolean {
        if (!alive) return false
        return runCatching { pipeOut!!.write(ip); true }.getOrElse { shut("Relay connection lost"); false }
    }

    @Synchronized fun close() { if (handle != 0L) nativeStop(handle); shut(null) }

    @Synchronized private fun shut(why: String?) {
        if (!alive) return
        alive = false
        runCatching { pipeIn?.close(); pipeOut?.close(); pfd?.close() }
        if (handle != 0L) { nativeDestroy(handle); handle = 0L }
        if (why != null) onClosed(why)
    }

    private fun readLoop() {
        val buf = ByteArray(2048)
        while (alive) {
            val n = runCatching { pipeIn!!.read(buf) }.getOrDefault(-1)
            if (n <= 0) { shut("Relay connection lost"); return }
            onPacket(buf.copyOf(n))
        }
    }

    companion object {
        init { System.loadLibrary("apex_ovpn"); nativeInit() }

        /** Set by the VPN service: asks Android to exclude a socket fd from the tunnel. Must return true for the engine to connect. */
        @Volatile var protectFd: (Int) -> Boolean = { false }

        @JvmStatic fun protectFd(fd: Int): Boolean = protectFd.invoke(fd)

        @JvmStatic private external fun nativeInit()
        @JvmStatic private external fun nativeCreate(profile: String): Long
        @JvmStatic private external fun nativeConnect(ptr: Long): String?
        @JvmStatic private external fun nativeAppFd(ptr: Long): Int
        @JvmStatic private external fun nativeTunnelIp(ptr: Long): String
        @JvmStatic private external fun nativeStop(ptr: Long)
        @JvmStatic private external fun nativeDestroy(ptr: Long)
    }
}
