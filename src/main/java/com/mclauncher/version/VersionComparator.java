package com.mclauncher.version;

import java.io.Serializable;
import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 3.4 版本语义比较器：数字段比较 + 正式版/快照判断。
 * PCL 的 VersionHelper.CompareVersion 对版本号分段比较（数字段按数值、非数字段按字符串），
 * 并支持 pre/rc/snapshot 后缀语义。
 * 用于版本列表排序与游戏版本合法性判断。
 */
public class VersionComparator implements Comparator<String>, Serializable {

    private static final long serialVersionUID = 1L;

    public static final VersionComparator INSTANCE = new VersionComparator();

    /** 识别版本号尾部预发布/快照后缀：1.20-pre1、1.20.1-rc2、23w14a 等。 */
    private static final Pattern TAIL = Pattern.compile(
            "(?i)(?:-(pre|rc|snapshot|beta|alpha)\\s*(\\d*))?$");
    private static final Pattern PART = Pattern.compile("(\\d+)|([^\\d.]+)");

    private VersionComparator() {
    }

    /** 是否为正式版（无 pre/rc/snapshot 后缀）。 */
    public static boolean isRelease(String id) {
        return id != null && !TAIL.matcher(id).find();
    }

    public static boolean isSnapshot(String id) {
        return id != null && TAIL.matcher(id).find();
    }

    @Override
    public int compare(String a, String b) {
        if (a == null || b == null) {
            return a == null ? (b == null ? 0 : -1) : 1;
        }
        if (a.equals(b)) {
            return 0;
        }
        int seg = compareSegments(a, b);
        if (seg != 0) {
            return seg;
        }
        // 数字段完全一致时：正式版 > 快照/预发布
        boolean ra = isRelease(a);
        boolean rb = isRelease(b);
        if (ra != rb) {
            return ra ? 1 : -1;
        }
        return compareTail(a, b);
    }

    private int compareSegments(String a, String b) {
        Matcher ma = PART.matcher(a);
        Matcher mb = PART.matcher(b);
        while (true) {
            boolean ha = ma.find();
            boolean hb = mb.find();
            if (!ha || !hb) {
                return Boolean.compare(ha, hb);
            }
            String da = ma.group(1);
            String db = mb.group(1);
            int cmp;
            if (da != null && db != null) {
                cmp = Long.compare(Long.parseLong(da), Long.parseLong(db));
            } else {
                cmp = (da != null ? da : ma.group(2))
                        .compareToIgnoreCase(db != null ? db : mb.group(2));
            }
            if (cmp != 0) {
                return cmp;
            }
        }
    }

    private int compareTail(String a, String b) {
        String ta = tailOf(a);
        String tb = tailOf(b);
        return ta.compareToIgnoreCase(tb);
    }

    private String tailOf(String id) {
        Matcher m = TAIL.matcher(id);
        if (m.find()) {
            return m.group(1) == null ? "" : m.group(1) + (m.group(2) == null ? "" : m.group(2));
        }
        return "";
    }
}
