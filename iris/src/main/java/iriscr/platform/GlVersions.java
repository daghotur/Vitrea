package iriscr.platform;

import java.util.Objects;
import java.util.regex.Pattern;

/** Converts driver GL/GLSL strings to the three-digit numbers used by shader macros. */
public final class GlVersions {
    private static final Pattern VERSION = Pattern.compile(
        "(?:OpenGL ES(?: GLSL ES)? )?(\\d+)\\.(\\d{1,2})(?:\\.\\d+)?(?:\\s.*)?");

    public static String parse(String text) {
        var match = VERSION.matcher(Objects.requireNonNull(text).trim());
        if (!match.matches()) throw new IllegalStateException("Could not parse GL/GLSL version from \"" + text + "\"");
        int major = Integer.parseInt(match.group(1));
        String minorText = match.group(2);
        int minor = Integer.parseInt(minorText) * (minorText.length() == 1 ? 10 : 1);
        return Integer.toString(major * 100 + minor);
    }
    private GlVersions() {}
}
