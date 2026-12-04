package com.goob472.mancala.client;

import com.goob472.mancala.MancalaMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.neoforged.fml.ModList;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Control Flex (controller mod) only acts on its gameplay bindings while no screen is open, and the top-down board
 * view is a screen. So while that view is open, this reads the player's own Control Flex bindings (whatever buttons
 * they set) for pause, which opens the normal pause menu, and for sneak, which switches views (BoardView).
 * Control Flex is optional and reached by reflection; if anything about it changes, this quietly turns itself off.
 */
public final class ControlFlexInput {
    private ControlFlexInput() {}

    private static boolean ready, failed;
    private static Method getBindingRegistry, getEffectiveBinding, isBound, getControllerButtons, getTriggerMode;
    private static Method getLongPressTicks, getTapTicks;
    private static Method getInputProvider, getControllerState, isButtonPressed;
    private static boolean wasPressed, firedThisHold;
    private static int heldTicks;

    public static void tick() {
        if (failed) return;
        if (!ready && !init()) return;
        boolean pressed, fire = false;
        try {
            Object registry = getBindingRegistry.invoke(null);
            Object binding = registry == null ? null : getEffectiveBinding.invoke(registry, "sys_pause", "main");
            pressed = binding != null && bindingHeld(binding);
            if (pressed) heldTicks++;
            if (binding != null) {
                // Follow the binding's own trigger, as Control Flex does in normal play (its default is a long press).
                String mode = String.valueOf(getTriggerMode.invoke(binding));
                switch (mode) {
                    case "LONG_PRESS", "HOLD" -> fire = pressed && !firedThisHold && heldTicks >= (Integer) getLongPressTicks.invoke(registry);
                    case "TAP" -> fire = !pressed && wasPressed && heldTicks <= (Integer) getTapTicks.invoke(registry);
                    case "RELEASE" -> fire = !pressed && wasPressed;
                    default -> fire = pressed && !wasPressed;
                }
            }
        } catch (Throwable t) {
            failed = true;
            MancalaMod.LOGGER.warn("Control Flex pause support turned off", t);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // Only over the board view: everywhere else Control Flex handles its pause button itself.
        if (fire && mc.screen instanceof MancalaScreen) {
            BoardView.hovered = -1;
            mc.setScreen(new PauseScreen(true));
        }
        if (fire) firedThisHold = true;
        if (!pressed) { heldTicks = 0; firedThisHold = false; }
        wasPressed = pressed;
    }

    private static boolean init() {
        if (!ModList.get().isLoaded("controlflex")) { failed = true; return false; }
        try {
            Class<?> cf = Class.forName("com.ifels.controlflex.ControlFlex");
            Class<?> registry = Class.forName("com.ifels.controlflex.binding.BindingRegistry");
            Class<?> binding = Class.forName("com.ifels.controlflex.binding.ActionBinding");
            Class<?> api = Class.forName("com.ifels.controlflex.api.ControlFlexApi");
            Class<?> provider = Class.forName("com.ifels.controlflex.api.IInputProvider");
            Class<?> state = Class.forName("com.ifels.controlflex.api.IControllerState");
            getBindingRegistry = cf.getMethod("getBindingRegistry");
            getEffectiveBinding = registry.getMethod("getEffectiveBinding", String.class, String.class);
            isBound = binding.getMethod("isBound");
            getControllerButtons = binding.getMethod("getControllerButtons");
            getTriggerMode = binding.getMethod("getTriggerMode");
            getLongPressTicks = registry.getMethod("getLongPressThresholdTicks");
            getTapTicks = registry.getMethod("getTapThresholdTicks");
            getInputProvider = api.getMethod("getInputProvider");
            getControllerState = provider.getMethod("getControllerState");
            isButtonPressed = state.getMethod("isButtonPressed", String.class);
            ready = true;
            return true;
        } catch (Throwable t) {
            failed = true;
            MancalaMod.LOGGER.warn("Control Flex found but its bindings couldn't be read; Mancala's controller support for it is off", t);
            return false;
        }
    }

    /** True while every button of the player's Control Flex sneak binding is held (false without Control Flex). */
    public static boolean sneakHeld() {
        if (failed || (!ready && !init())) return false;
        try {
            Object registry = getBindingRegistry.invoke(null);
            Object binding = registry == null ? null : getEffectiveBinding.invoke(registry, "sneak", "main");
            return binding != null && bindingHeld(binding);
        } catch (Throwable t) {
            failed = true;
            MancalaMod.LOGGER.warn("Control Flex support turned off", t);
            return false;
        }
    }

    /** True while every button of a Control Flex binding is held. */
    private static boolean bindingHeld(Object binding) throws Exception {
        if (!(Boolean) isBound.invoke(binding)) return false;
        Object provider = getInputProvider.invoke(null);
        Object state = provider == null ? null : getControllerState.invoke(provider);
        if (state == null) return false;
        List<?> buttons = (List<?>) getControllerButtons.invoke(binding);
        if (buttons == null || buttons.isEmpty()) return false;
        for (Object b : buttons) {
            if (!(Boolean) isButtonPressed.invoke(state, String.valueOf(b))) return false;
        }
        return true;
    }
}
