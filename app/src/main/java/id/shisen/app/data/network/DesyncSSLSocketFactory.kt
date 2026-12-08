package id.shisen.app.data.network

import java.net.InetAddress
import java.net.Socket
import javax.net.SocketFactory
import javax.net.ssl.SSLSocketFactory

class DesyncSSLSocketFactory(
    private val delegate: SSLSocketFactory
) : SSLSocketFactory() {
    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites

    override fun createSocket(): Socket = delegate.createSocket()

    override fun createSocket(s: Socket?, host: String?, port: Int, autoClose: Boolean): Socket {
        val target = if (s != null && DynamicBlockedHosts.isBlocked(host)) {
            DesyncSocketWrapper(s)
        } else {
            s
        }
        return delegate.createSocket(target, host, port, autoClose)
    }

    override fun createSocket(host: String?, port: Int): Socket {
        if (DynamicBlockedHosts.isBlocked(host)) {
            val raw = SocketFactory.getDefault().createSocket(host, port)
            return delegate.createSocket(DesyncSocketWrapper(raw), host, port, true)
        }
        return delegate.createSocket(host, port)
    }

    override fun createSocket(
        host: String?,
        port: Int,
        localHost: InetAddress?,
        localPort: Int
    ): Socket {
        if (DynamicBlockedHosts.isBlocked(host)) {
            val raw = SocketFactory.getDefault().createSocket(host, port, localHost, localPort)
            return delegate.createSocket(DesyncSocketWrapper(raw), host, port, true)
        }
        return delegate.createSocket(host, port, localHost, localPort)
    }

    override fun createSocket(host: InetAddress?, port: Int): Socket =
        delegate.createSocket(host, port)

    override fun createSocket(
        address: InetAddress?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int
    ): Socket = delegate.createSocket(address, port, localAddress, localPort)
}
