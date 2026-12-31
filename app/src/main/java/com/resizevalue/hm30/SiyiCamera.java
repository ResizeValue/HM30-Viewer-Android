package com.resizevalue.hm30;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

final class SiyiCamera {
    private static final AtomicInteger sequences = new AtomicInteger();
    private final String host;

    SiyiCamera(String host) { this.host = host; }

    static final class Profile {
        final int id, codec, width, height, kbps, fps;

        Profile(int id, int codec, int width, int height, int kbps, int fps) {
            this.id = id;
            this.codec = codec;
            this.width = width;
            this.height = height;
            this.kbps = kbps;
            this.fps = fps;
        }

        boolean matches(Profile p) {
            return p != null && id == p.id && codec == p.codec && width == p.width &&
                height == p.height && kbps == p.kbps;
        }

        byte[] payload() {
            boolean hd = (width == 1280 && height == 720) || (width == 1920 && height == 1080);
            boolean high = (width == 2560 && height == 1440) || (width == 3840 && height == 2160);
            if (id < 0 || id > 2 || codec < 1 || codec > 2 || kbps < 100 || kbps > 65535 ||
                !(hd || (id == 0 && high))) throw new IllegalArgumentException();
            return new byte[]{(byte)id, (byte)codec, (byte)width, (byte)(width >> 8),
                (byte)height, (byte)(height >> 8), (byte)kbps, (byte)(kbps >> 8), 0};
        }
    }

    private static int word(byte[] b, int at) {
        return (b[at] & 255) | ((b[at + 1] & 255) << 8);
    }

    private static int crc(byte[] b, int size) {
        int value = 0;
        for (int i = 0; i < size; i++) {
            value ^= (b[i] & 255) << 8;
            for (int bit = 0; bit < 8; bit++)
                value = ((value << 1) ^ ((value & 0x8000) != 0 ? 0x1021 : 0)) & 65535;
        }
        return value;
    }

    private byte[] request(int command, int reply, byte... payload) throws IOException {
        int seq = sequences.incrementAndGet() & 65535;
        byte[] frame = new byte[10 + payload.length];
        frame[0] = 0x55;
        frame[1] = 0x66;
        frame[2] = 1;
        frame[3] = (byte)payload.length;
        frame[5] = (byte)seq;
        frame[6] = (byte)(seq >> 8);
        frame[7] = (byte)command;
        System.arraycopy(payload, 0, frame, 8, payload.length);
        int check = crc(frame, frame.length - 2);
        frame[frame.length - 2] = (byte)check;
        frame[frame.length - 1] = (byte)(check >> 8);
        try (DatagramSocket udp = new DatagramSocket()) {
            udp.connect(InetAddress.getByName(host), 37260);
            if (Thread.currentThread().isInterrupted()) throw new IOException();
            udp.send(new DatagramPacket(frame, frame.length));
            if (reply < 0) return new byte[0];
            long end = System.nanoTime() + 1_800_000_000L;
            byte[] b = new byte[512];
            while (!Thread.currentThread().isInterrupted()) {
                int remaining = (int)((end - System.nanoTime()) / 1_000_000);
                if (remaining < 1) break;
                udp.setSoTimeout(remaining);
                DatagramPacket packet = new DatagramPacket(b, b.length);
                udp.receive(packet);
                int n = packet.getLength();
                if (n < 10 || b[0] != 0x55 || b[1] != 0x66 || word(b, 3) != n-10 ||
                    (b[7] & 255) != reply || word(b, n-2) != crc(b, n-2)) continue;
                return Arrays.copyOfRange(b, 8, n-2);
            }
            throw new SocketTimeoutException();
        }
    }

    String model() throws IOException {
        byte[] b = request(2, 2);
        if (b.length < 2) return "SIYI";
        return switch (new String(b, 0, 2, StandardCharsets.US_ASCII)) {
            case "73" -> "A8 mini";
            case "75" -> "A2 mini";
            case "6B" -> "ZR10";
            case "78" -> "ZR30";
            case "82" -> "ZT6";
            case "7A" -> "ZT30";
            default -> "SIYI";
        };
    }

    String firmware() throws IOException {
        byte[] b = request(1, 1);
        if (b.length < 4 || (b[0] | b[1] | b[2]) == 0) return "";
        return "v" + (b[2] & 255) + "." + (b[1] & 255) + "." + (b[0] & 255);
    }

    Profile read(int id) throws IOException {
        byte[] b = request(0x20, 0x20, (byte)id);
        if (b.length != 9 || b[0] != id || (b[1] != 1 && b[1] != 2) ||
            word(b, 2) == 0 || word(b, 4) == 0 || word(b, 6) == 0) throw new IOException();
        return new Profile(id, b[1], word(b, 2), word(b, 4), word(b, 6), b[8] & 255);
    }

    boolean write(Profile p) throws IOException {
        byte[] ack = request(0x21, 0x21, p.payload());
        if (ack.length != 2 || ack[0] != p.id) throw new IOException();
        return ack[1] == 1;
    }

    int recordState() throws IOException {
        byte[] b = request(10, 10);
        if (b.length < 4 || b[3] < 0 || b[3] > 3) throw new IOException();
        return b[3];
    }

    int toggle(int expected) throws IOException, InterruptedException {
        int current = recordState();
        if (current != expected || current > 1) return current;
        // Toggle has no ACK. Only retry the status query, never the toggle.
        request(12, -1, (byte)2);
        for (int i = 0; i < 3; i++) {
            Thread.sleep(450);
            current = recordState();
            if (current != expected) return current;
        }
        return -1;
    }

    boolean photo() throws IOException {
        byte[] b = request(12, 11, (byte)0);
        if (b.length != 1 || (b[0] != 0 && b[0] != 1)) throw new IOException();
        return b[0] == 0;
    }
}
