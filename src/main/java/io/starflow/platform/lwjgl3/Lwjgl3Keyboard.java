package io.starflow.platform.lwjgl3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static org.lwjgl.glfw.GLFW.*;

/** Keyboard events adapted to Minecraft's persisted key-code values. */
public final class Lwjgl3Keyboard {
    private static final Map<Integer, Integer> LEGACY_TO_GLFW = new HashMap<>();
    private static final Map<Integer, Integer> GLFW_TO_LEGACY = new HashMap<>();
    private static final boolean[] down = new boolean[256];
    private static final ArrayDeque<Event> events = new ArrayDeque<>();
    private static Event current;
    private static boolean repeatEnabled;

    static {
        int[] legacy = {
                1, 2,3,4,5,6,7,8,9,10,11,12,13,14,15,
                16,17,18,19,20,21,22,23,24,25,26,27,28,29,
                30,31,32,33,34,35,36,37,38,39,40,41,42,43,
                44,45,46,47,48,49,50,51,52,53,54,55,56,57,58,
                59,60,61,62,63,64,65,66,67,68,69,70,71,72,73,
                74,75,76,77,78,79,80,81,82,83,87,88,156,157,
                181,183,184,197,199,200,201,203,205,207,208,209,
                210,211,219,220,221
        };
        int[] glfw = {
                GLFW_KEY_ESCAPE, GLFW_KEY_1,GLFW_KEY_2,GLFW_KEY_3,GLFW_KEY_4,GLFW_KEY_5,GLFW_KEY_6,GLFW_KEY_7,GLFW_KEY_8,GLFW_KEY_9,GLFW_KEY_0,GLFW_KEY_MINUS,GLFW_KEY_EQUAL,GLFW_KEY_BACKSPACE,GLFW_KEY_TAB,
                GLFW_KEY_Q,GLFW_KEY_W,GLFW_KEY_E,GLFW_KEY_R,GLFW_KEY_T,GLFW_KEY_Y,GLFW_KEY_U,GLFW_KEY_I,GLFW_KEY_O,GLFW_KEY_P,GLFW_KEY_LEFT_BRACKET,GLFW_KEY_RIGHT_BRACKET,GLFW_KEY_ENTER,GLFW_KEY_LEFT_CONTROL,
                GLFW_KEY_A,GLFW_KEY_S,GLFW_KEY_D,GLFW_KEY_F,GLFW_KEY_G,GLFW_KEY_H,GLFW_KEY_J,GLFW_KEY_K,GLFW_KEY_L,GLFW_KEY_SEMICOLON,GLFW_KEY_APOSTROPHE,GLFW_KEY_GRAVE_ACCENT,GLFW_KEY_LEFT_SHIFT,GLFW_KEY_BACKSLASH,
                GLFW_KEY_Z,GLFW_KEY_X,GLFW_KEY_C,GLFW_KEY_V,GLFW_KEY_B,GLFW_KEY_N,GLFW_KEY_M,GLFW_KEY_COMMA,GLFW_KEY_PERIOD,GLFW_KEY_SLASH,GLFW_KEY_RIGHT_SHIFT,GLFW_KEY_KP_MULTIPLY,GLFW_KEY_LEFT_ALT,GLFW_KEY_SPACE,GLFW_KEY_CAPS_LOCK,
                GLFW_KEY_F1,GLFW_KEY_F2,GLFW_KEY_F3,GLFW_KEY_F4,GLFW_KEY_F5,GLFW_KEY_F6,GLFW_KEY_F7,GLFW_KEY_F8,GLFW_KEY_F9,GLFW_KEY_F10,GLFW_KEY_NUM_LOCK,GLFW_KEY_SCROLL_LOCK,GLFW_KEY_KP_7,GLFW_KEY_KP_8,GLFW_KEY_KP_9,
                GLFW_KEY_KP_SUBTRACT,GLFW_KEY_KP_4,GLFW_KEY_KP_5,GLFW_KEY_KP_6,GLFW_KEY_KP_ADD,GLFW_KEY_KP_1,GLFW_KEY_KP_2,GLFW_KEY_KP_3,GLFW_KEY_KP_0,GLFW_KEY_KP_DECIMAL,GLFW_KEY_F11,GLFW_KEY_F12,GLFW_KEY_KP_ENTER,GLFW_KEY_RIGHT_CONTROL,
                GLFW_KEY_KP_DIVIDE,GLFW_KEY_PRINT_SCREEN,GLFW_KEY_RIGHT_ALT,GLFW_KEY_PAUSE,GLFW_KEY_HOME,GLFW_KEY_UP,GLFW_KEY_PAGE_UP,GLFW_KEY_LEFT,GLFW_KEY_RIGHT,GLFW_KEY_END,GLFW_KEY_DOWN,GLFW_KEY_PAGE_DOWN,
                GLFW_KEY_INSERT,GLFW_KEY_DELETE,GLFW_KEY_LEFT_SUPER,GLFW_KEY_RIGHT_SUPER,GLFW_KEY_MENU
        };
        for (int i = 0; i < legacy.length; i++) {
            LEGACY_TO_GLFW.put(legacy[i], glfw[i]);
            GLFW_TO_LEGACY.put(glfw[i], legacy[i]);
        }
    }

    private Lwjgl3Keyboard() {
    }

    static void install(long window) {
        glfwSetKeyCallback(window, (handle, key, scanCode, action, mods) -> {
            int legacyKey = GLFW_TO_LEGACY.getOrDefault(key, 0);
            boolean pressed = action != GLFW_RELEASE;
            if (legacyKey > 0 && legacyKey < down.length) down[legacyKey] = pressed;
            if (legacyKey != 0 && (action != GLFW_REPEAT || repeatEnabled)) {
                events.addLast(new Event(legacyKey, '\0', pressed, action == GLFW_REPEAT));
            }
        });
        glfwSetCharCallback(window, (handle, codePoint) -> {
            if (codePoint <= Character.MAX_VALUE) {
                events.addLast(new Event(0, (char) codePoint, true, false));
            } else {
                for (char character : Character.toChars(codePoint)) {
                    events.addLast(new Event(0, character, true, false));
                }
            }
        });
    }

    public static boolean next() {
        current = events.pollFirst();
        return current != null;
    }

    public static int getEventKey() {
        return current == null ? 0 : current.key;
    }

    public static char getEventCharacter() {
        return current == null ? '\0' : current.character;
    }

    public static boolean getEventKeyState() {
        return current != null && current.pressed;
    }

    public static boolean isRepeatEvent() {
        return current != null && current.repeat;
    }

    public static boolean isKeyDown(int legacyKey) {
        Integer glfwKey = LEGACY_TO_GLFW.get(legacyKey);
        return Lwjgl3Window.isCreated() && glfwKey != null && glfwGetKey(Lwjgl3Window.handle(), glfwKey) != GLFW_RELEASE;
    }

    public static boolean isCreated() {
        return Lwjgl3Window.isCreated();
    }

    public static void enableRepeatEvents(boolean enabled) {
        repeatEnabled = enabled;
    }

    public static String getKeyName(int legacyKey) {
        Integer glfwKey = LEGACY_TO_GLFW.get(legacyKey);
        if (glfwKey == null) return "NONE";
        String name = glfwGetKeyName(glfwKey, 0);
        if (name != null) return name.toUpperCase(Locale.ROOT);
        switch (glfwKey) {
            case GLFW_KEY_LEFT_SHIFT: return "LSHIFT";
            case GLFW_KEY_RIGHT_SHIFT: return "RSHIFT";
            case GLFW_KEY_LEFT_CONTROL: return "LCONTROL";
            case GLFW_KEY_RIGHT_CONTROL: return "RCONTROL";
            case GLFW_KEY_LEFT_ALT: return "LMENU";
            case GLFW_KEY_RIGHT_ALT: return "RMENU";
            case GLFW_KEY_LEFT_SUPER: return "LMETA";
            case GLFW_KEY_RIGHT_SUPER: return "RMETA";
            default: return "KEY" + legacyKey;
        }
    }

    private static final class Event {
        private final int key;
        private final char character;
        private final boolean pressed;
        private final boolean repeat;

        private Event(int key, char character, boolean pressed, boolean repeat) {
            this.key = key;
            this.character = character;
            this.pressed = pressed;
            this.repeat = repeat;
        }
    }
}
