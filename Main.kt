import java.net.DatagramPacket
import java.net.DatagramSocket
import java.time.Instant
import java.util.concurrent.Executors
import kotlin.random.Random

// SNTP server that replies with a delayed/inaccurate time
// --delay=0 for random delay
fun main(args: Array<String>) {
    println("~~~SNTP server~~~")
    val (delay, port) = get_delay_and_port(args)
    val socket = DatagramSocket(port) // Datagram=UDP
    println("opened a UDP Socket on port $port")

    val threads = Executors.newFixedThreadPool(20)
    while (true) {
        val received_bytes = ByteArray(48) // SNTP packets are 48 bytes long
        val packet = DatagramPacket(received_bytes, 48)
        socket.receive(packet)

        // copy of packet info, to avoid bugs from packet mutating mid-thread
        val address = packet.address
        val host_address = address.hostAddress
        val client_port = packet.port
        println("received packet from $host_address")
        threads.submit {
            val bytes = ByteArray(48)
            val (delayed_time, seconds) = get_delayed_time(delay)
            val time_bytes = time_to_bytes(delayed_time)
            for (i in 0..3) {
                bytes[i + 40] = time_bytes[i] // SNTP timestamp : bytes 40-43 store the server's transmit time in seconds
            }
            for (i in 44..47) { // 44-47 store fractional part of transmit time.
                bytes[i] = 0 // 0d for simplicity
            }
            bytes[0] = (0 shl 6 or 4 shl 3 or 4).toByte() // LI=0 (no warning), VN=4 (SNTP v4), Mode=4 (Server mode)
            bytes[1] = 1 // Stratum=1 (primary reference)
            val response = DatagramPacket(bytes, 48, address, client_port)
            socket.send(response)
            println("packet sent back to $host_address, with time offset by $seconds seconds")
        }
    }
}

fun get_delay_and_port(Args: Array<String>): Pair<Int, Int> {
    var delay = 0
    var port = 123 // standard port for NTP / SNTP
    for (i in Args.indices) {
        when (Args[i]) {
            "-d", "--delay" -> delay = Args[i + 1].toIntOrNull() ?: 0
            "-p", "--port" -> port = Args[i + 1].toIntOrNull() ?: 123
        }
    }
    return delay to port
}

fun get_delayed_time(delay: Int): Pair<Long, Int> {
    val unix_time = Instant.now().epochSecond
    val sntp_time = unix_time + 2208988800 // SNTP uses seconds since 1900-01-01, but UNIX time starts 1970-01-01
    return if (delay != 0) {
        Pair(sntp_time + delay, delay)
    } else {
        val random_delay = ((Random.Default.nextInt(100000) + 100) * Random.Default.nextInt(-1, 2))
        Pair(sntp_time + random_delay, random_delay)
    }
}

// convert SNTP time into 4 bytes
// SNTP time : seconds since 1900-01-01
// SNTP Transmit Timestamp field is 4 bytes
fun time_to_bytes(value: Long): ByteArray {
    val bytes = ByteArray(4)
    bytes[0] = ((value shr 24) and 0xFF).toByte()
    bytes[1] = ((value shr 16) and 0xFF).toByte()
    bytes[2] = ((value shr 8) and 0xFF).toByte()
    bytes[3] = (value and 0xFF).toByte()
    return bytes
}