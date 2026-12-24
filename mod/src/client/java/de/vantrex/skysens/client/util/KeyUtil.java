package de.vantrex.skysens.client.util;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;
import org.lwjgl.glfw.GLFW;

public final class KeyUtil {

    private KeyUtil() {
    }

    /**
     * The key of the event, with letter keys mapped to the letter the keyboard layout prints on them, so shortcuts like
     * Ctrl+Z are on the right key on a QWERTZ or AZERTY keyboard.
     */
    public static int layoutKey(KeyEvent e) {
        final String name = GLFW.glfwGetKeyName(e.key(), e.scancode());
        if (name != null && name.length() == 1) {
            final char c = Character.toLowerCase(name.charAt(0));
            if (c >= 'a' && c <= 'z') {
                return InputConstants.KEY_A + (c - 'a');
            }
        }
        return e.key();
    }

}
