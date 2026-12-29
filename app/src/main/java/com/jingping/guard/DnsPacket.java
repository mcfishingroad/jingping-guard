package com.jingping.guard;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;

/**
 * Minimal IPv4/UDP and DNS wire-format helpers used by the local DNS filter.
 * This class deliberately has no Android dependencies so it can be unit tested
 * on a normal JVM.
 */
final class DnsPacket {
    static final int DNS_PORT = 53;
    static final int TYPE_A = 1;
    static final int TYPE_AAAA = 28;

    private static final int DNS_HEADER = 12;
    private static final int MAX_QUESTIONS = 16;

    private DnsPacket() {
    }

    static final class UdpView {
        final byte[] raw;
        final int ipHeaderLength;
        final int totalLength;
        final byte[] srcIp;
        final byte[] dstIp;
        final int srcPort;
        final int dstPort;
        final int payloadOffset;
        final int payloadLength;

        UdpView(byte[] raw, int ipHeaderLength, int totalLength, byte[] srcIp, byte[] dstIp,
                int srcPort, int dstPort, int payloadOffset, int payloadLength) {
            this.raw = raw;
            this.ipHeaderLength = ipHeaderLength;
            this.totalLength = totalLength;
            this.srcIp = srcIp;
            this.dstIp = dstIp;
            this.srcPort = srcPort;
            this.dstPort = dstPort;
            this.payloadOffset = payloadOffset;
            this.payloadLength = payloadLength;
        }
    }

    static final class DnsQuery {
        final String name;
        final int qType;
        final int qClass;
        final int qdCount;
        final int queryFlags;
        final int questionEnd;

        DnsQuery(String name, int qType, int qClass, int qdCount, int queryFlags, int questionEnd) {
            this.name = name;
            this.qType = qType;
            this.qClass = qClass;
            this.qdCount = qdCount;
            this.queryFlags = queryFlags;
            this.questionEnd = questionEnd;
        }
    }

    private static final class NameResult {
        final String name;
        final int end;

        NameResult(String name, int end) {
            this.name = name;
            this.end = end;
        }
    }

    static UdpView parseIpv4Udp(byte[] data, int length) {
        if (data == null || length < 28) return null;
        int available = Math.min(length, data.length);
        if ((data[0] & 0xF0) != 0x40) return null;
        int ihl = (data[0] & 0x0F) * 4;
        if (ihl < 20 || available < ihl + 8) return null;
        int totalLength = u16(data, 2);
        if (totalLength < ihl + 8 || totalLength > available) return null;
        if ((data[9] & 0xFF) != 17) return null;
        int fragmentField = u16(data, 6);
        if ((fragmentField & 0x1FFF) != 0) return null;

        int srcPort = u16(data, ihl);
        int dstPort = u16(data, ihl + 2);
        int udpLength = u16(data, ihl + 4);
        if (udpLength < 8 || udpLength > totalLength - ihl) return null;
        int payloadLength = udpLength - 8;
        if (payloadLength <= 0) return null;

        byte[] srcIp = new byte[] {data[12], data[13], data[14], data[15]};
        byte[] dstIp = new byte[] {data[16], data[17], data[18], data[19]};
        return new UdpView(data, ihl, totalLength, srcIp, dstIp, srcPort, dstPort,
                ihl + 8, payloadLength);
    }

    static DnsQuery parseDnsQuery(byte[] packet, int offset, int length) {
        if (packet == null || length < DNS_HEADER) return null;
        if ((packet[offset + 2] & 0x80) != 0) return null; // only queries
        int qdCount = u16(packet, offset + 4);
        if (qdCount < 1 || qdCount > MAX_QUESTIONS) return null;
        int queryFlags = u16(packet, offset + 2);

        int limit = offset + length;
        int pos = offset + DNS_HEADER;
        String firstName = null;
        int firstType = 0;
        int firstClass = 0;
        for (int i = 0; i < qdCount; i++) {
            NameResult nr = readName(packet, pos, limit);
            if (nr == null) return null;
            pos = nr.end;
            if (pos + 4 > limit) return null;
            int type = u16(packet, pos);
            int qclass = u16(packet, pos + 2);
            pos += 4;
            if (i == 0) {
                firstName = nr.name;
                firstType = type;
                firstClass = qclass;
            }
        }
        if (firstName == null || firstName.isEmpty()) return null;
        return new DnsQuery(firstName, firstType, firstClass, qdCount, queryFlags,
                pos - offset);
    }

    private static NameResult readName(byte[] packet, int start, int limit) {
        StringBuilder sb = new StringBuilder();
        int pos = start;
        int end = -1;
        int jumps = 0;
        boolean jumped = false;
        while (true) {
            if (pos < 0 || pos >= limit) return null;
            int len = packet[pos] & 0xFF;
            if (len == 0) {
                pos++;
                if (!jumped) end = pos;
                break;
            }
            if ((len & 0xC0) == 0xC0) {
                if (pos + 1 >= limit) return null;
                int pointer = ((len & 0x3F) << 8) | (packet[pos + 1] & 0xFF);
                if (!jumped) end = pos + 2;
                if (pointer >= limit || ++jumps > 16) return null;
                pos = pointer;
                jumped = true;
                continue;
            }
            if ((len & 0xC0) != 0) return null;
            if (len > 63 || pos + 1 + len > limit) return null;
            if (sb.length() + len + (sb.length() > 0 ? 1 : 0) > 253) return null;
            if (sb.length() > 0) sb.append('.');
            for (int i = 0; i < len; i++) {
                int c = packet[pos + 1 + i] & 0xFF;
                if (c <= 0x20 || c >= 0x7F) return null;
                sb.append((char) c);
            }
            pos += 1 + len;
            if (!jumped) end = pos;
        }
        if (end < 0 || sb.length() == 0) return null;
        return new NameResult(sb.toString().toLowerCase(Locale.ROOT), end);
    }

    /**
     * Returns a NODATA-style response for non-address queries and 0.0.0.0 / ::
     * answers for A / AAAA queries. Returning an answer (instead of NXDOMAIN)
     * stops many ad SDKs from retrying immediately.
     */
    static byte[] buildBlockedDnsResponse(byte[] query, int offset, DnsQuery q) {
        int questionLength = q.questionEnd - DNS_HEADER;
        boolean addressQuery = q.qType == TYPE_A || q.qType == TYPE_AAAA;
        int answerLength = 0;
        if (addressQuery) {
            answerLength = q.qType == TYPE_A ? 16 : 28;
        }
        byte[] out = new byte[DNS_HEADER + questionLength + answerLength];
        out[0] = query[offset];
        out[1] = query[offset + 1];
        int flags = 0x8080 | (q.queryFlags & 0x7900); // QR + RA, preserve opcode/RD
        out[2] = (byte) (flags >>> 8);
        out[3] = (byte) flags;
        out[4] = (byte) (q.qdCount >>> 8);
        out[5] = (byte) q.qdCount;
        if (addressQuery) {
            out[6] = 0;
            out[7] = 1;
        }
        System.arraycopy(query, offset + DNS_HEADER, out, DNS_HEADER, questionLength);

        if (!addressQuery) return out;

        int p = DNS_HEADER + questionLength;
        out[p++] = (byte) 0xC0;
        out[p++] = 0x0C;
        out[p++] = (byte) (q.qType >>> 8);
        out[p++] = (byte) q.qType;
        out[p++] = (byte) (q.qClass >>> 8);
        out[p++] = (byte) q.qClass;
        out[p++] = 0;
        out[p++] = 0;
        out[p++] = 0x02;
        out[p++] = 0x58; // 600 seconds
        out[p++] = 0;
        out[p++] = (byte) (q.qType == TYPE_A ? 4 : 16);
        // The remaining bytes are already zero: 0.0.0.0 or ::.
        return out;
    }

    static byte[] buildServFailResponse(byte[] query, int offset, DnsQuery q) {
        int questionLength = q.questionEnd - DNS_HEADER;
        byte[] out = new byte[DNS_HEADER + questionLength];
        out[0] = query[offset];
        out[1] = query[offset + 1];
        int flags = 0x8080 | (q.queryFlags & 0x7900) | 2;
        out[2] = (byte) (flags >>> 8);
        out[3] = (byte) flags;
        out[4] = (byte) (q.qdCount >>> 8);
        out[5] = (byte) q.qdCount;
        System.arraycopy(query, offset + DNS_HEADER, out, DNS_HEADER, questionLength);
        return out;
    }

    static byte[] buildUdpPacket(byte[] srcIp, int srcPort, byte[] dstIp, int dstPort,
                                 byte[] payload, int payloadOffset, int payloadLength, int ipId) {
        if (srcIp == null || dstIp == null || srcIp.length != 4 || dstIp.length != 4) return null;
        if (payload == null || payloadOffset < 0 || payloadLength < 0
                || payloadOffset + payloadLength > payload.length) {
            return null;
        }
        int totalLength = 20 + 8 + payloadLength;
        if (totalLength > 65535) return null;
        byte[] out = new byte[totalLength];

        out[0] = 0x45;
        out[1] = 0;
        out[2] = (byte) (totalLength >>> 8);
        out[3] = (byte) totalLength;
        out[4] = (byte) (ipId >>> 8);
        out[5] = (byte) ipId;
        out[6] = 0x40; // don't fragment
        out[7] = 0;
        out[8] = 64;
        out[9] = 17;
        // checksum at 10..11 filled in below
        System.arraycopy(srcIp, 0, out, 12, 4);
        System.arraycopy(dstIp, 0, out, 16, 4);
        int checksum = ipv4HeaderChecksum(out);
        out[10] = (byte) (checksum >>> 8);
        out[11] = (byte) checksum;

        int udpLength = 8 + payloadLength;
        out[20] = (byte) (srcPort >>> 8);
        out[21] = (byte) srcPort;
        out[22] = (byte) (dstPort >>> 8);
        out[23] = (byte) dstPort;
        out[24] = (byte) (udpLength >>> 8);
        out[25] = (byte) udpLength;
        out[26] = 0;
        out[27] = 0; // IPv4 UDP checksum 0 means "not computed"
        System.arraycopy(payload, payloadOffset, out, 28, payloadLength);
        return out;
    }

    private static int ipv4HeaderChecksum(byte[] header) {
        int sum = 0;
        for (int i = 0; i < 20; i += 2) {
            sum += u16(header, i);
        }
        while ((sum >>> 16) != 0) {
            sum = (sum & 0xFFFF) + (sum >>> 16);
        }
        return (~sum) & 0xFFFF;
    }

    private static int u16(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    /** Convenience for unit tests / diagnostics; little-endian-safe helper. */
    static byte[] bytes(String csv) {
        String[] parts = csv.split(",");
        byte[] out = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = (byte) Integer.parseInt(parts[i].trim());
        }
        return out;
    }

    static int answerCount(byte[] dns) {
        if (dns == null || dns.length < DNS_HEADER) return -1;
        return u16(dns, 6);
    }

    static ByteBuffer order(byte[] data) {
        return ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);
    }
}
