package dev.span.network;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

public class UdpSender {
    private final DatagramSocket socket;
    private final InetAddress targetAddress;
    private final int targetPort;

    public UdpSender(String ip, int port) throws Exception {
        this.socket = new DatagramSocket();
        this.targetAddress = InetAddress.getByName(ip);
        this.targetPort = port;
    }

    public void send(VideoPacket packet) throws Exception {
        byte[] data = packet.toBytes();
        DatagramPacket dp = new DatagramPacket(data, data.length, targetAddress, targetPort);
        socket.send(dp);
    }

    public void close() {
        socket.close();
    }
}
