package com.jingping.guard;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Plain-JVM checks for the DNS wire parser and blocklist suffix matching. */
public final class DnsPacketTest {
    private static int passed;

    public static void main(String[] args) throws Exception {
        testQueryRoundTrip();
        testSinkholeAnswer();
        testNoDataForHttps();
        testServFail();
        testMalformedInputs();
        testBlockListMatching();
        testAdClassMatching();
        System.out.println("ALL " + passed + " DNS/BLOCKLIST/AD-CLASS TESTS PASSED");
    }

    private static void testQueryRoundTrip() throws Exception {
        byte[] query = buildQuery("Ad.DoubleClick.Net", 1);
        byte[] packet = DnsPacket.buildUdpPacket(
                bytes(10, 111, 222, 1), 54321, bytes(10, 111, 222, 2), 53,
                query, 0, query.length, 7);
        assertTrue(packet != null, "packet built");
        DnsPacket.UdpView udp = DnsPacket.parseIpv4Udp(packet, packet.length);
        assertTrue(udp != null, "IPv4 UDP parsed");
        assertTrue(udp.srcPort == 54321 && udp.dstPort == 53, "ports");
        assertTrue(udp.srcIp[0] == 10 && udp.dstIp[0] == 10, "addresses");
        DnsPacket.DnsQuery parsed = DnsPacket.parseDnsQuery(query, 0, query.length);
        assertTrue(parsed != null, "DNS query parsed");
        assertTrue("ad.doubleclick.net".equals(parsed.name), "name lowercased: " + parsed.name);
        assertTrue(parsed.qType == 1 && parsed.qClass == 1, "type/class");
        assertTrue(parsed.qdCount == 1, "qdcount");
        assertTrue(ipv4ChecksumValid(packet), "IPv4 checksum");
        assertTrue(udp.payloadLength == query.length, "payload length");
        assertTrue(udp.payloadOffset == 28, "payload offset");
    }

    private static void testSinkholeAnswer() throws Exception {
        byte[] query = buildQuery("gdt.qq.com", DnsPacket.TYPE_A);
        DnsPacket.DnsQuery q = DnsPacket.parseDnsQuery(query, 0, query.length);
        byte[] response = DnsPacket.buildBlockedDnsResponse(query, 0, q);
        assertTrue(DnsPacket.answerCount(response) == 1, "A answer count");
        int qlen = q.questionEnd - 12;
        int p = 12 + qlen;
        assertTrue((response[p] & 0xFF) == 0xC0 && (response[p + 1] & 0xFF) == 0x0C, "name pointer");
        assertTrue(u16(response, p + 2) == 1, "answer type A");
        assertTrue(u16(response, p + 4) == 1, "answer class IN");
        assertTrue((response[p + 6] & 0xFF) == 0 && (response[p + 9] & 0xFF) == 0x58, "TTL 600");
        assertTrue(u16(response, p + 10) == 4, "A rdlength");
        for (int i = 0; i < 4; i++) assertTrue(response[p + 12 + i] == 0, "A rdata zero");
        assertTrue((response[2] & 0xFF) == 0x81 && (response[3] & 0xFF) == 0x80, "flags QR/RD/RA");

        byte[] aaaa = buildQuery("gdt.qq.com", DnsPacket.TYPE_AAAA);
        DnsPacket.DnsQuery q6 = DnsPacket.parseDnsQuery(aaaa, 0, aaaa.length);
        byte[] r6 = DnsPacket.buildBlockedDnsResponse(aaaa, 0, q6);
        int p6 = 12 + (q6.questionEnd - 12);
        assertTrue(DnsPacket.answerCount(r6) == 1, "AAAA answer count");
        assertTrue(u16(r6, p6 + 10) == 16, "AAAA rdlength");
        for (int i = 0; i < 16; i++) assertTrue(r6[p6 + 12 + i] == 0, "AAAA rdata zero");
    }

    private static void testNoDataForHttps() throws Exception {
        byte[] query = buildQuery("gdt.qq.com", 65);
        DnsPacket.DnsQuery q = DnsPacket.parseDnsQuery(query, 0, query.length);
        byte[] response = DnsPacket.buildBlockedDnsResponse(query, 0, q);
        assertTrue(DnsPacket.answerCount(response) == 0, "HTTPS no answer");
        assertTrue((response[2] & 0xFF) == 0x81 && (response[3] & 0xFF) == 0x80, "HTTPS RCODE 0");
        assertTrue(response.length == 12 + q.questionEnd - 12, "HTTPS response length");
    }

    private static void testServFail() throws Exception {
        byte[] query = buildQuery("safe.example", DnsPacket.TYPE_A);
        DnsPacket.DnsQuery q = DnsPacket.parseDnsQuery(query, 0, query.length);
        byte[] response = DnsPacket.buildServFailResponse(query, 0, q);
        assertTrue((response[3] & 0x0F) == 2, "SERVFAIL rcode");
        assertTrue(DnsPacket.answerCount(response) == 0, "SERVFAIL no answers");
        assertTrue(response.length == 12 + q.questionEnd - 12, "SERVFAIL length");
    }

    private static void testMalformedInputs() throws Exception {
        byte[] empty = new byte[0];
        assertTrue(DnsPacket.parseIpv4Udp(empty, 0) == null, "empty IPv4 is rejected");
        byte[] shortDns = new byte[8];
        assertTrue(DnsPacket.parseDnsQuery(shortDns, 0, shortDns.length) == null, "short DNS rejected");
        byte[] badMagic = new byte[40];
        badMagic[0] = 0x60;
        assertTrue(DnsPacket.parseIpv4Udp(badMagic, badMagic.length) == null, "IPv6 rejected");
        byte[] truncated = bytes(0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0,
                3, 'a', 'd', 's');
        assertTrue(DnsPacket.parseDnsQuery(truncated, 0, truncated.length) == null,
                "truncated question rejected");
        byte[] query = buildQuery("example.com", 1);
        byte[] responseLike = Arrays.copyOf(query, query.length);
        responseLike[2] = (byte) 0x81;
        assertTrue(DnsPacket.parseDnsQuery(responseLike, 0, responseLike.length) == null,
                "DNS responses ignored");
    }

    @SuppressWarnings("unchecked")
    private static void testBlockListMatching() throws Exception {
        Set<String> blocked = new HashSet<>(Arrays.asList("doubleclick.net", "ads.example.com"));
        Set<String> allowed = new HashSet<>(Arrays.asList("safe.example.com", "weixin.qq.com"));
        Constructor<BlockList> ctor = BlockList.class.getDeclaredConstructor(Set.class, Set.class);
        ctor.setAccessible(true);
        BlockList list = ctor.newInstance(blocked, allowed);
        assertTrue(list.isBlocked("ad.doubleclick.net"), "child of blocked domain");
        assertTrue(list.isBlocked("doubleclick.net"), "blocked root");
        assertTrue(!list.isBlocked("notdoubleclick.net"), "suffix spoof is not blocked");
        assertTrue(list.isBlocked("ads.example.com"), "explicit blocked child");
        assertTrue(!list.isBlocked("safe.example.com"), "allowlisted exact");
        assertTrue(!list.isBlocked("x.safe.example.com"), "allowlist covers subdomains");
        assertTrue(!list.isBlocked("weixin.qq.com"), "WeChat allowed");
        assertTrue(BlockList.normalize("Ad.Example.COM.").equals("ad.example.com"), "normalize");
    }

    private static void testAdClassMatching() {
        assertTrue(AdClassMatcher.isAdActivity("com.qq.e.ads.ADActivity"), "GDT ADActivity");
        assertTrue(AdClassMatcher.isAdActivity("com.bytedance.sdk.openadsdk.activity.TTRewardVideoAdActivity"), "Pangle reward activity");
        assertTrue(AdClassMatcher.isAdActivity("com.example.adtest.AdActivity"), "fixture AdActivity");
        assertTrue(AdClassMatcher.isAdActivity("com.baidu.mobads.sdk.api.MobRewardVideoActivity"), "Baidu reward activity");
        assertTrue(AdClassMatcher.isAdActivity("com.example.InterstitialAdActivity"), "interstitial activity");
        assertTrue(AdClassMatcher.isAdActivity("com.example.AdLandingPageActivity"), "ad landing activity");
        assertTrue(AdClassMatcher.isAdActivity("com.applovin.mediation.ads.MaxInterstitialAdActivity"), "AppLovin activity");
        assertTrue(AdClassMatcher.isAdActivity("AdActivity"), "simple AdActivity");
        assertTrue(AdClassMatcher.isAdActivity("ADActivity"), "simple ADActivity");
        assertTrue(!AdClassMatcher.isAdActivity("com.example.DownloadActivity"), "DownloadActivity is not an ad");
        assertTrue(!AdClassMatcher.isAdActivity("com.example.DownloadLandingActivity"), "download landing is not an ad");
        assertTrue(!AdClassMatcher.isAdActivity("com.example.loadWebViewActivity"), "loadWebView is not an ad");
        assertTrue(!AdClassMatcher.isAdActivity("com.example.LoadDetailActivity"), "loadDetail is not an ad");
        assertTrue(!AdClassMatcher.isAdActivity("com.example.TasksAdapter"), "TasksAdapter is not an ad");
        assertTrue(!AdClassMatcher.isAdActivity("com.example.HeadActivity"), "HeadActivity is not an ad");
        assertTrue(!AdClassMatcher.isAdActivity("com.example.ThreadActivity"), "ThreadActivity is not an ad");
        assertTrue(!AdClassMatcher.isAdActivity("com.example.NormalActivity"), "normal activity is not an ad");
        assertTrue(!AdClassMatcher.isAdActivity(null), "null is not an ad");
    }

    private static byte[] buildQuery(String name, int type) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeShort(0x1234);
        out.writeShort(0x0100);
        out.writeShort(1);
        out.writeShort(0);
        out.writeShort(0);
        out.writeShort(0);
        for (String label : name.split("\\.")) {
            out.writeByte(label.length());
            out.writeBytes(label);
        }
        out.writeByte(0);
        out.writeShort(type);
        out.writeShort(1);
        out.flush();
        return bytes.toByteArray();
    }

    private static byte[] bytes(int... values) {
        byte[] out = new byte[values.length];
        for (int i = 0; i < values.length; i++) out[i] = (byte) values[i];
        return out;
    }

    private static int u16(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    private static boolean ipv4ChecksumValid(byte[] packet) {
        int sum = 0;
        for (int i = 0; i < 20; i += 2) sum += u16(packet, i);
        while ((sum >>> 16) != 0) sum = (sum & 0xFFFF) + (sum >>> 16);
        return (sum & 0xFFFF) == 0xFFFF;
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) throw new AssertionError("FAILED: " + message);
        passed++;
    }
}
