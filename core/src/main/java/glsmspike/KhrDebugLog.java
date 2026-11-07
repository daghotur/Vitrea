package glsmspike;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.KHRDebug;
import org.lwjgl.opengl.KHRDebugCallback;

/**
 * Метрика ошибок §6 на контексте 3.3: колбэк KHR_debug форка ставится только на GL 4.3+ (журнал R3-05).
 * Одна строка лога на сообщение драйвера, число строк «Type: ERROR» — метрика прогона; стек от места
 * вызова GL — для первых сообщений каждого вида. Вызовы идут мимо GLSM (исключение в SpikeRedirector),
 * чтобы контрольная ошибка при регистрации дошла до драйвера.
 */
public final class KhrDebugLog {

    private static final Logger LOG = LogManager.getLogger("glsmspike");

    private static final int STACKS_PER_KIND = 3;
    private static final int FULL_LOG_LIMIT = 5000; // дальше печатается каждое тысячное: номер в строке — счётчик
    private static final int STACK_DEPTH = 40;

    private static final AtomicInteger total = new AtomicInteger();
    private static final ConcurrentHashMap<String, AtomicInteger> perKind = new ConcurrentHashMap<>();
    private static volatile boolean control;
    private static volatile boolean controlSeen;
    private static KHRDebugCallback callback; // держит обёртку шима, пока драйвер зовёт колбэк

    private KhrDebugLog() {}

    public static void register() {
        try {
            callback = new KHRDebugCallback(KhrDebugLog::handle);
            KHRDebug.glDebugMessageControl(
                    GL11.GL_DONT_CARE, GL11.GL_DONT_CARE, KHRDebug.GL_DEBUG_SEVERITY_NOTIFICATION, null, false);
            KHRDebug.glDebugMessageCallback(callback);
            GL11.glEnable(KHRDebug.GL_DEBUG_OUTPUT);
            GL11.glEnable(KHRDebug.GL_DEBUG_OUTPUT_SYNCHRONOUS);
            // Контроль: заведомая GL_INVALID_ENUM должна прийти через колбэк, иначе метрика слепа.
            // glGetError сразу забирает её, чтобы ванильный checkGLError не насчитал лишнего.
            control = true;
            GL11.glEnable(0);
            final int error = GL11.glGetError();
            control = false;
            LOG.info(
                    "KhrDebugLog: callback registered, control message received={}, glGetError=0x{}",
                    controlSeen,
                    Integer.toHexString(error));
        } catch (Throwable t) {
            control = false;
            LOG.warn("KhrDebugLog: registration failed, error metric is blind: {}", t.toString());
        }
    }

    private static void handle(int source, int type, int id, int severity, String message) {
        if (control) {
            controlSeen = true;
            LOG.info("KhrDebugLog: control message: {}", message);
            return;
        }
        final int n = total.incrementAndGet();
        if (n > FULL_LOG_LIMIT && n % 1000 != 0) {
            return;
        }
        // Some drivers use the GL error enum as ID for unrelated failures. Preserve a
        // stack sample for each diagnostic text, and bound the deduplication map.
        final String kind = source + ":" + type + ":" + id + ":" + message;
        final int kindCount = n <= FULL_LOG_LIMIT
                ? perKind.computeIfAbsent(kind, k -> new AtomicInteger()).incrementAndGet()
                : STACKS_PER_KIND + 1;
        final String line = String.format(
                "KHR_debug #%d Type: %s, Source: %s, ID: 0x%X, Severity: %s, thread %s: %s",
                n,
                typeName(type),
                sourceName(source),
                id,
                severityName(severity),
                Thread.currentThread().getName(),
                message);
        if (kindCount <= STACKS_PER_KIND) {
            LOG.warn(line, callSite());
        } else {
            LOG.warn(line);
        }
    }

    /** Стек от места вызова GL: верхние кадры колбэка и обёрток шима/LWJGL отрезаются. */
    private static Throwable callSite() {
        final Throwable site = new Throwable("GL call site");
        final StackTraceElement[] frames = site.getStackTrace();
        int from = 0;
        while (from < frames.length && isCallbackFrame(frames[from].getClassName())) {
            from++;
        }
        site.setStackTrace(Arrays.copyOfRange(frames, from, Math.min(frames.length, from + STACK_DEPTH)));
        return site;
    }

    private static boolean isCallbackFrame(String cls) {
        return cls.startsWith(KhrDebugLog.class.getName())
                || cls.endsWith("KHRDebugCallback")
                || cls.contains("DebugMessageCallback");
    }

    private static String typeName(int type) {
        return switch (type) {
            case KHRDebug.GL_DEBUG_TYPE_ERROR -> "ERROR";
            case KHRDebug.GL_DEBUG_TYPE_DEPRECATED_BEHAVIOR -> "DEPRECATED BEHAVIOR";
            case KHRDebug.GL_DEBUG_TYPE_UNDEFINED_BEHAVIOR -> "UNDEFINED BEHAVIOR";
            case KHRDebug.GL_DEBUG_TYPE_PORTABILITY -> "PORTABILITY";
            case KHRDebug.GL_DEBUG_TYPE_PERFORMANCE -> "PERFORMANCE";
            case KHRDebug.GL_DEBUG_TYPE_MARKER -> "MARKER";
            case KHRDebug.GL_DEBUG_TYPE_OTHER -> "OTHER";
            default -> String.format("0x%X", type);
        };
    }

    private static String sourceName(int source) {
        return switch (source) {
            case KHRDebug.GL_DEBUG_SOURCE_API -> "API";
            case KHRDebug.GL_DEBUG_SOURCE_WINDOW_SYSTEM -> "WINDOW SYSTEM";
            case KHRDebug.GL_DEBUG_SOURCE_SHADER_COMPILER -> "SHADER COMPILER";
            case KHRDebug.GL_DEBUG_SOURCE_THIRD_PARTY -> "THIRD PARTY";
            case KHRDebug.GL_DEBUG_SOURCE_APPLICATION -> "APPLICATION";
            case KHRDebug.GL_DEBUG_SOURCE_OTHER -> "OTHER";
            default -> String.format("0x%X", source);
        };
    }

    private static String severityName(int severity) {
        return switch (severity) {
            case KHRDebug.GL_DEBUG_SEVERITY_HIGH -> "HIGH";
            case KHRDebug.GL_DEBUG_SEVERITY_MEDIUM -> "MEDIUM";
            case KHRDebug.GL_DEBUG_SEVERITY_LOW -> "LOW";
            case KHRDebug.GL_DEBUG_SEVERITY_NOTIFICATION -> "NOTIFICATION";
            default -> String.format("0x%X", severity);
        };
    }
}
