package dev.span.network;

public class ProtocolConstants {
    public static final int MAGIC = 0x5350414E; // 'SPAN'
    public static final int MAX_UDP_PACKET_SIZE = 1200; // bytes

    public static final int FLAG_KEYFRAME = 0x01;
    public static final int FLAG_DELTA    = 0x02;
    public static final int FLAG_LAST     = 0x04;
}
