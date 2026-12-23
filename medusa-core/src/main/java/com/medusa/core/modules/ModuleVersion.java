package com.medusa.core.modules;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A module version such as {@code 1.2.0} or {@code 1.2.0-rc.1}. A pre-release comes before the
 * release with the same numbers.
 */
public record ModuleVersion(int major, int minor, int patch, String preRelease)
        implements Comparable<ModuleVersion> {

    private static final Pattern FORMAT = Pattern.compile("(\\d+)\\.(\\d+)\\.(\\d+)(?:-([0-9A-Za-z.-]+))?");

    public static ModuleVersion parse(String text) {
        Matcher matcher = FORMAT.matcher(text == null ? "" : text);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Not a version such as 1.2.0: " + text);
        }
        return new ModuleVersion(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3)), matcher.group(4));
    }

    /** Whether a module of this version can serve one that needs {@code minimum} or later. */
    public boolean fits(ModuleVersion minimum) {
        return major == minimum.major && compareTo(minimum) >= 0;
    }

    @Override
    public int compareTo(ModuleVersion other) {
        int byNumbers = major != other.major ? Integer.compare(major, other.major)
                : minor != other.minor ? Integer.compare(minor, other.minor)
                : Integer.compare(patch, other.patch);
        if (byNumbers != 0) {
            return byNumbers;
        }
        if (preRelease == null || other.preRelease == null) {
            return preRelease == null ? (other.preRelease == null ? 0 : 1) : -1;
        }
        return preRelease.compareTo(other.preRelease);
    }

    /** How a minimum version reads to people: "1.2.0 or a later 1.x version". */
    public static String describeMinimum(String minimum) {
        return minimum + " or a later " + parse(minimum).major() + ".x version";
    }
}
