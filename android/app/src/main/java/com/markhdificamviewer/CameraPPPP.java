
package com.markhdificamviewer;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;

public class CameraPPPP {

    private static final String TAG = "CamSkatePPPP";
    private static final int PORT = 32108;

    private static final int MCAM = 0xF1;
    private static final int MDRW = 0xD1;

    private static final int MSG_PUNCH = 0x41;
    private static final int MSG_P2P_RDY = 0x42;
    private static final int MSG_DRW = 0xD0;
    private static final int MSG_DRW_ACK = 0xD1;
    private static final int MSG_ALIVE = 0xE0;
    private static final int MSG_ALIVE_ACK = 0xE1;
    private static final int MSG_CLOSE = 0xF0;

    private static final int[] KEY_TABLE = {
        0x7C,0x9C,0xE8,0x4A,0x13,0xDE,0xDC,0xB2,
        0x2F,0x21,0x23,0xE4,0x30,0x7B,0x3D,0x8C,
        0xBC,0x0B,0x27,0x0C,0x3C,0xF7,0x9A,0xE7,
        0x08,0x71,0x96,0x00,0x97,0x85,0xEF,0xC1,
        0x1F,0xC4,0xDB,0xA1,0xC2,0xEB,0xD9,0x01,
        0xFA,0xBA,0x3B,0x05,0xB8,0x15,0x87,0x83,
        0x28,0x72,0xD1,0x8B,0x5A,0xD6,0xDA,0x93,
        0x58,0xFE,0xAA,0xCC,0x6E,0x1B,0xF0,0xA3,
        0x88,0xAB,0x43,0xC0,0x0D,0xB5,0x45,0x38,
        0x4F,0x50,0x22,0x66,0x20,0x7F,0x07,0x5B,
        0x14,0x98,0x1D,0x9B,0xA7,0x2A,0xB9,0xA8,
        0xCB,0xF1,0xFC,0x49,0x47,0x06,0x3E,0xB1,
        0x0E,0x04,0x3A,0x94,0x5E,0xEE,0x54,0x11,
        0x34,0xDD,0x4D,0xF9,0xEC,0xC7,0xC9,0xE3,
        0x78,0x1A,0x6F,0x70,0x6B,0xA4,0xBD,0xA9,
        0x5D,0xD5,0xF8,0xE5,0xBB,0x26,0xAF,0x42,
        0x37,0xD8,0xE1,0x02,0x0A,0xAE,0x5F,0x1C,
        0xC5,0x73,0x09,0x4E,0x69,0x24,0x90,0x6D,
        0x12,0xB3,0x19,0xAD,0x74,0x8A,0x29,0x40,
        0xF5,0x2D,0xBE,0xA5,0x59,0xE0,0xF4,0x79,
        0xD2,0x4B,0xCE,0x89,0x82,0x48,0x84,0x25,
        0xC6,0x91,0x2B,0xA2,0xFB,0x8F,0xE9,0xA6,
        0xB0,0x9E,0x3F,0x65,0xF6,0x03,0x31,0x2E,
        0xAC,0x0F,0x95,0x2C,0x5C,0xED,0x39,0xB7,
        0x33,0x6C,0x56,0x7E,0xB4,0xA0,0xFD,0x7A,
        0x81,0x53,0x51,0x86,0x8D,0x9F,0x77,0xFF,
        0x6A,0x80,0xDF,0xE2,0xBF,0x10,0xD7,0x75,
        0x64,0x57,0x76,0xF3,0x55,0xCD,0xD0,0xC8,
        0x18,0xE6,0x36,0x41,0x62,0xCF,0x99,0xF2,
        0x32,0x4C,0x67,0x60,0x61,0x92,0xCA,0xD3,
        0xEA,0x63,0x7D,0x16,0xB6,0x8E,0xD4,0x68,
        0x35,0xC3,0x52,0x9D,0x46,0x44,0x1E,0x17
    };

    private static final int[] KEY = {
        0x69, 0x97, 0xCC, 0x19
    };

    private static final byte[] VIDEO_MARKER = {
        0x55, (byte) 0xAA, 0x15, (byte) 0xA8, 0x03, 0x00
    };

    public interface Listener {
        void onStatus(String status);
        void onConnected(String address, int port);
        void onVideoFrame(byte[] jpeg);
        void onCommand(String response);
        void onError(String error);
    }

    private final Listener listener;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final Handler mainHandler =
            new Handler(Looper.getMainLooper());

    private DatagramSocket socket;
    private volatile InetAddress cameraAddress;
    private volatile int cameraPort;

    private int punchCount = 0;
    private int packetIndex = 0;
    private int lastVideoFrame = -1;

    private boolean videoOverflow = false;
    private volatile boolean connectionAnnounced = false;

    private final TreeMap<Integer, byte[]> videoPackets =
            new TreeMap<>();

    private final TreeMap<Integer, Boolean> videoBoundaries =
            new TreeMap<>();

    public CameraPPPP(Listener listener) {
        this.listener = listener;
    }

    private void status(String message) {
        Log.i(TAG, message);

        if (listener != null) {
            listener.onStatus(message);
        }
    }

    private byte[] encrypt(byte[] data) {
        byte[] output = new byte[data.length];
        int previousByte = 0;

        for (int i = 0; i < data.length; i++) {
            int index = (KEY[previousByte & 3] + previousByte) & 255;
            int result = (data[i] & 255) ^ KEY_TABLE[index];

            output[i] = (byte) result;
            previousByte = result;
        }

        return output;
    }

    private byte[] decrypt(byte[] data) {
        byte[] output = new byte[data.length];
        int previousByte = 0;

        for (int i = 0; i < data.length; i++) {
            int index = (KEY[previousByte & 3] + previousByte) & 255;
            previousByte = data[i] & 255;
            output[i] = (byte) (previousByte ^ KEY_TABLE[index]);
        }

        return output;
    }

    public void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }

        new Thread(() -> {
            try {
                socket = new DatagramSocket(null);
                socket.setReuseAddress(true);
                socket.setBroadcast(true);
                socket.setSoTimeout(1000);
                socket.bind(new InetSocketAddress(0));

                status("Searching for camera...");

                Thread receiver = new Thread(
                        this::receiveLoop,
                        "CamSkate-PPPP-Receiver"
                );

                receiver.start();

                discoveryLoop();

            } catch (Exception e) {
                running.set(false);
                reportError("Camera connection error: " + e.getMessage());
            }
        }, "CamSkate-PPPP").start();
    }

    private void discoveryLoop() {
        byte[] discovery = {
            0x2C, (byte) 0xBA, 0x5F, 0x5D
        };

        while (running.get() && punchCount == 0) {
            try {
                InetAddress global =
                        InetAddress.getByName("255.255.255.255");

                socket.send(new DatagramPacket(
                        discovery,
                        discovery.length,
                        global,
                        PORT
                ));

                InetAddress local =
                        InetAddress.getByName("192.168.0.255");

                socket.send(new DatagramPacket(
                        discovery,
                        discovery.length,
                        local,
                        PORT
                ));

                Thread.sleep(100);

            } catch (Exception e) {
                if (running.get()) {
                    reportError("Discovery error: " + e.getMessage());
                }
                break;
            }
        }
    }

    private void receiveLoop() {
        byte[] buffer = new byte[65507];

        while (running.get()) {
            try {
                DatagramPacket packet =
                        new DatagramPacket(buffer, buffer.length);

                socket.receive(packet);

                byte[] encrypted = Arrays.copyOfRange(
                        packet.getData(),
                        packet.getOffset(),
                        packet.getOffset() + packet.getLength()
                );

                byte[] decrypted = decrypt(encrypted);

                handlePacket(decrypted, encrypted, packet);

            } catch (SocketTimeoutException ignored) {

            } catch (IOException e) {
                if (running.get()) {
                    reportError("Receive error: " + e.getMessage());
                }
                break;
            } catch (Exception e) {
                if (running.get()) {
                    reportError("Packet error: " + e.getMessage());
                }
            }
        }
    }

    private void handlePacket(
            byte[] data,
            byte[] original,
            DatagramPacket packet) {

        if (data.length < 8) {
            return;
        }

        int type = data[1] & 255;
        int channel = data[5] & 255;
        int index = readUInt16(data, 6);

        // Match HDWiFiCam Pro's P2P punch response.
        if (type == MSG_PUNCH) {
            if (punchCount++ < 5) {
                try {
                    socket.send(new DatagramPacket(
                            original,
                            original.length,
                            packet.getAddress(),
                            packet.getPort()
                    ));
                } catch (IOException e) {
                    reportError("Punch response error: " + e.getMessage());
                }
            }
            return;
        }

        // Match HDWiFiCam Pro's P2P-ready connection sequence.
        if (type == MSG_P2P_RDY) {
            cameraAddress = packet.getAddress();
            cameraPort = packet.getPort();

            if (!connectionAnnounced) {
                connectionAnnounced = true;

                status("Camera found. Establishing P2P connection...");

                mainHandler.postDelayed(() -> {
                    if (!running.get() || cameraAddress == null) {
                        return;
                    }

                    status("Camera connected.");

                    if (listener != null) {
                        listener.onConnected(
                                cameraAddress.getHostAddress(),
                                cameraPort
                        );
                    }

                    // Same command used by HDWiFiCam Pro after connection.
                    requestVideo1();

                }, 500);
            }

            return;
        }

        // Keep the camera connection alive.
        if (type == MSG_ALIVE) {
            byte[] response = {
                (byte) MCAM,
                (byte) MSG_ALIVE_ACK,
                0,
                0
            };

            sendEncrypted(response);
            return;
        }

        if (type != MSG_DRW) {
            return;
        }

        // HDWiFiCam Pro sends the DRW acknowledgement twice.
        sendAcknowledgement(channel, index);

        if (channel == 0) {
            handleCommand(data);
        } else if (channel == 1) {
            handleVideo(data, index);
        }
    }

    private void sendAcknowledgement(int channel, int index) {
        byte[] ack = new byte[10];

        ack[0] = (byte) MCAM;
        ack[1] = (byte) MSG_DRW_ACK;

        writeUInt16(ack, 2, 6);

        ack[4] = (byte) MDRW;
        ack[5] = (byte) channel;

        writeUInt16(ack, 6, 1);
        writeUInt16(ack, 8, index);

        sendEncrypted(ack);
        sendEncrypted(ack);
    }

    private void handleCommand(byte[] data) {
        if (data.length < 8) {
            return;
        }

        if ((data[0] & 255) == 0x06
                && (data[1] & 255) == 0x0A) {

            String response = new String(
                    data,
                    8,
                    data.length - 8,
                    StandardCharsets.US_ASCII
            );

            if (listener != null) {
                listener.onCommand(response);
            }

            Log.i(TAG, "Camera command: " + response);
        }
    }

    private void handleVideo(byte[] data, int index) {
        if (index > 65400) {
            videoOverflow = true;
        }

        if (videoOverflow && index < 65400) {
            lastVideoFrame = -1;
            videoOverflow = false;
            videoBoundaries.clear();
            videoPackets.clear();
        }

        if (data.length < 8) {
            return;
        }

        boolean boundary = startsWith(data, VIDEO_MARKER);

        if (boundary) {
            if (data.length < 32) {
                return;
            }

            videoPackets.put(
                    index,
                    Arrays.copyOfRange(data, 32, data.length)
            );

            videoBoundaries.put(index, true);

        } else {
            videoPackets.put(index, data);
        }

        // Prevent old packet data from growing indefinitely.
        while (videoPackets.size() > 2500) {
            Integer oldest = videoPackets.firstKey();
            videoPackets.remove(oldest);
            videoBoundaries.remove(oldest);
        }

        assembleVideoFrames();
    }

    private void assembleVideoFrames() {
        if (videoBoundaries.size() < 2) {
            return;
        }

        Integer[] boundaries =
                videoBoundaries.keySet().toArray(new Integer[0]);

        int start = boundaries[boundaries.length - 2];
        int end = boundaries[boundaries.length - 1];

        if (start == lastVideoFrame || end <= start) {
            return;
        }

        if (end - start > 2500) {
            return;
        }

        ByteArrayOutputStream output =
                new ByteArrayOutputStream();

        for (int i = start; i < end; i++) {
            byte[] part = videoPackets.get(i);

            if (part == null) {
                return;
            }

            output.write(part, 0, part.length);
        }

        byte[] frame = output.toByteArray();

        if (frame.length == 0) {
            return;
        }

        lastVideoFrame = start;

        if (listener != null) {
            listener.onVideoFrame(frame);
        }

        videoPackets.headMap(start, false).clear();
        videoBoundaries.headMap(start, false).clear();
    }

    private boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) {
            return false;
        }

        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }

        return true;
    }

    // Same video command as HDWiFiCam Pro.
    public void requestVideo1() {
        String command =
                "{\"pro\":\"stream\",\"cmd\":111,\"video\":1,"
                + "\"user\":\"admin\",\"pwd\":\"6666\","
                + "\"devmac\":\"0000\"}";

        sendCommand(command);
    }

    public void sendCommand(String command) {
        byte[] data = command.getBytes(StandardCharsets.US_ASCII);
        byte[] payload = new byte[data.length + 8];

        payload[0] = 0x06;
        payload[1] = 0x0A;
        payload[2] = (byte) 0xA0;
        payload[3] = (byte) 0x80;

        writeUInt32LE(payload, 4, data.length);

        System.arraycopy(data, 0, payload, 8, data.length);

        sendDRWPacket(0, payload);
    }

    private void sendDRWPacket(int channel, byte[] data) {
        byte[] packet = new byte[data.length + 8];

        packet[0] = (byte) MCAM;
        packet[1] = (byte) MSG_DRW;

        writeUInt16(packet, 2, data.length + 4);

        packet[4] = (byte) MDRW;
        packet[5] = (byte) channel;

        writeUInt16(packet, 6, packetIndex++);

        System.arraycopy(data, 0, packet, 8, data.length);

        sendEncrypted(packet);
    }

    private void sendEncrypted(byte[] data) {
        if (socket == null || socket.isClosed()
                || cameraAddress == null) {
            return;
        }

        try {
            byte[] encrypted = encrypt(data);

            socket.send(new DatagramPacket(
                    encrypted,
                    encrypted.length,
                    cameraAddress,
                    cameraPort
            ));

        } catch (IOException e) {
            reportError("Send error: " + e.getMessage());
        }
    }

    private int readUInt16(byte[] data, int offset) {
        return ((data[offset] & 255) << 8)
                | (data[offset + 1] & 255);
    }

    private void writeUInt16(byte[] data, int offset, int value) {
        data[offset] = (byte) ((value >> 8) & 255);
        data[offset + 1] = (byte) (value & 255);
    }

    private void writeUInt32LE(byte[] data, int offset, int value) {
        data[offset] = (byte) value;
        data[offset + 1] = (byte) (value >> 8);
        data[offset + 2] = (byte) (value >> 16);
        data[offset + 3] = (byte) (value >> 24);
    }

    private void reportError(String message) {
        Log.e(TAG, message);

        if (listener != null) {
            listener.onError(message);
        }
    }

    public void stop() {
        if (!running.getAndSet(false)) {
            return;
        }

        mainHandler.removeCallbacksAndMessages(null);

        if (socket != null && !socket.isClosed()) {
            if (cameraAddress != null) {
                byte[] close = {
                    (byte) MCAM,
                    (byte) MSG_CLOSE,
                    0,
                    0
                };

                sendEncrypted(close);
                sendEncrypted(close);
                sendEncrypted(close);
            }

            socket.close();
        }

        cameraAddress = null;
        cameraPort = 0;
        connectionAnnounced = false;

        videoPackets.clear();
        videoBoundaries.clear();

        status("Camera disconnected.");
    }
}
