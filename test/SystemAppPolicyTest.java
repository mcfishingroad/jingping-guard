package com.jingping.guard;

/** Plain-JVM checks for the system/OEM package protection rules. */
public final class SystemAppPolicyTest {
    private static int passed;

    public static void main(String[] args) {
        testVendorPackageNames();
        testDynamicDeviceBrand();
        testSystemPartitionPaths();
        System.out.println("ALL " + passed + " SYSTEM-POLICY TESTS PASSED");
    }

    private static void testVendorPackageNames() {
        check(SystemAppPolicy.isSystemPackageName("com.miui.cleanmaster", "", ""));
        check(SystemAppPolicy.isSystemPackageName("com.miui.securitymanager", "Xiaomi", "Xiaomi"));
        check(SystemAppPolicy.isSystemPackageName("com.xiaomi.scanner", "Xiaomi", "Xiaomi"));
        check(SystemAppPolicy.isSystemPackageName("com.huawei.systemmanager", "HUAWEI", "HUAWEI"));
        check(SystemAppPolicy.isSystemPackageName("com.coloros.phonemanager", "OPPO", "OPPO"));
        check(SystemAppPolicy.isSystemPackageName("com.samsung.android.sm", "samsung", "samsung"));
        check(SystemAppPolicy.isSystemPackageName("com.android.providers.downloads", "", ""));
        check(!SystemAppPolicy.isSystemPackageName("com.example.junkcleaner", "", ""));
        check(!SystemAppPolicy.isSystemPackageName("com.tencent.mm", "", ""));
        check(!SystemAppPolicy.isSystemPackageName(null, "Xiaomi", "Xiaomi"));
    }

    private static void testDynamicDeviceBrand() {
        check(SystemAppPolicy.isSystemPackageName("com.redmi.cleaner", "Xiaomi", "Redmi"));
        check(SystemAppPolicy.isSystemPackageName("com.honor.cleaner", "HONOR", "HONOR"));
        check(!SystemAppPolicy.isSystemPackageName("com.redmi.cleaner", "Xiaomi", "Xiaomi"));
    }

    private static void testSystemPartitionPaths() {
        check(SystemAppPolicy.isSystemPartitionPath("/system/priv-app/Foo/Foo.apk"));
        check(SystemAppPolicy.isSystemPartitionPath("/product/priv-app/Foo/Foo.apk"));
        check(SystemAppPolicy.isSystemPartitionPath("/vendor/app/Foo/Foo.apk"));
        check(SystemAppPolicy.isSystemPartitionPath("/apex/com.android.foo/Foo.apk"));
        check(!SystemAppPolicy.isSystemPartitionPath("/data/app/~~abc/Foo/base.apk"));
        check(!SystemAppPolicy.isSystemPartitionPath("/data/local/tmp/Foo.apk"));
        check(!SystemAppPolicy.isSystemPartitionPath(null));
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("assertion failed");
        passed++;
    }
}
